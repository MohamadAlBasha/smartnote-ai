"""
Self-hosted handwriting OCR with Microsoft TrOCR.

TrOCR is a *line-level* model: it reads one line of text at a time.
To read a full notebook page we first segment the page into lines with
classic computer vision (binarisation + horizontal projection profile),
then run TrOCR on each line in a batch.
"""
import io
import os

import cv2
import numpy as np
import torch
from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from PIL import Image
from transformers import TrOCRProcessor, VisionEncoderDecoderModel

MODEL_EN = os.getenv("TROCR_MODEL", "microsoft/trocr-base-handwritten")
# Optional: a TrOCR-architecture checkpoint fine-tuned on Arabic handwriting.
MODEL_AR = os.getenv("TROCR_MODEL_AR")
DEVICE = "cuda" if torch.cuda.is_available() else "cpu"

app = FastAPI(title="SmartNote TrOCR service")
_models = {}


def load(name):
    if name not in _models:
        processor = TrOCRProcessor.from_pretrained(name)
        model = VisionEncoderDecoderModel.from_pretrained(name).to(DEVICE).eval()
        _models[name] = (processor, model)
    return _models[name]


def segment_lines(gray: np.ndarray):
    """Return bounding boxes (y0, y1, x0, x1) of text lines, top to bottom."""
    h, w = gray.shape
    blur = cv2.GaussianBlur(gray, (5, 5), 0)
    _, bw = cv2.threshold(blur, 0, 255, cv2.THRESH_BINARY_INV + cv2.THRESH_OTSU)
    # Remove ruled notebook lines: long thin horizontal strokes.
    horizontal = cv2.morphologyEx(bw, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_RECT, (max(40, w // 4), 1)))
    bw = cv2.subtract(bw, horizontal)
    # Smear words together horizontally so each line becomes one blob.
    smeared = cv2.dilate(bw, cv2.getStructuringElement(cv2.MORPH_RECT, (max(15, w // 30), 3)))
    profile = smeared.sum(axis=1) / 255
    threshold = max(3, 0.015 * w)

    boxes, start = [], None
    for y, value in enumerate(profile):
        if value > threshold and start is None:
            start = y
        elif value <= threshold and start is not None:
            if y - start > 10:
                boxes.append((start, y))
            start = None
    if start is not None and h - start > 10:
        boxes.append((start, h))

    crops = []
    for y0, y1 in boxes:
        y0, y1 = max(0, y0 - 8), min(h, y1 + 8)
        cols = np.where(bw[y0:y1].sum(axis=0) > 0)[0]
        if len(cols) == 0:
            continue
        crops.append((y0, y1, max(0, cols[0] - 8), min(w, cols[-1] + 8)))
    return crops


@app.get("/health")
def health():
    return {"ok": True, "device": DEVICE, "model": MODEL_EN, "arabic_model": MODEL_AR}


@app.post("/ocr")
async def ocr(file: UploadFile = File(...), language: str = Form("en")):
    if language == "ar" and not MODEL_AR:
        raise HTTPException(400, "No Arabic TrOCR model configured. Set TROCR_MODEL_AR or use the llm/google provider.")
    processor, model = load(MODEL_AR if language == "ar" else MODEL_EN)

    image = Image.open(io.BytesIO(await file.read())).convert("RGB")
    gray = cv2.cvtColor(np.array(image), cv2.COLOR_RGB2GRAY)
    boxes = segment_lines(gray) or [(0, gray.shape[0], 0, gray.shape[1])]
    crops = [image.crop((x0, y0, x1, y1)) for (y0, y1, x0, x1) in boxes]

    lines, confidences = [], []
    batch_size = 8
    for i in range(0, len(crops), batch_size):
        pixel_values = processor(images=crops[i:i + batch_size], return_tensors="pt").pixel_values.to(DEVICE)
        with torch.no_grad():
            out = model.generate(pixel_values, max_new_tokens=96, num_beams=4,
                                 output_scores=True, return_dict_in_generate=True)
        texts = processor.batch_decode(out.sequences, skip_special_tokens=True)
        try:
            scores = model.compute_transition_scores(out.sequences, out.scores, out.beam_indices, normalize_logits=False)
            probs = torch.exp(scores).nan_to_num(0)
            mask = (scores != 0).float()
            conf = ((probs * mask).sum(1) / mask.sum(1).clamp(min=1)).tolist()
        except Exception:
            conf = [None] * len(texts)
        lines.extend(t.strip() for t in texts)
        confidences.extend(conf)

    valid = [c for c in confidences if c is not None]
    return {
        "text": "\n".join(l for l in lines if l),
        "confidence": float(np.mean(valid)) if valid else None,
        "lines": [{"text": t, "box": b, "confidence": c} for t, b, c in zip(lines, boxes, confidences)],
    }
