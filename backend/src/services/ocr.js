// Handwriting recognition with three interchangeable providers so they can be compared:
//   llm    - multimodal LLM (Claude / GPT) — strong on messy handwriting and Arabic
//   google - Google Cloud Vision DOCUMENT_TEXT_DETECTION — classic cloud OCR, supports Arabic
//   trocr  - self-hosted Microsoft TrOCR (see /ocr-service) — open-source, English
import sharp from 'sharp';
import pdf from 'pdf-parse/lib/pdf-parse.js';
import { env } from '../config/env.js';
import { HttpError } from '../utils/errors.js';
import { transcribeWithVision } from './llm.js';
import { cleanText } from '../utils/text.js';

export const OCR_PROVIDERS = ['llm', 'google', 'trocr'];

/** Fix rotation from EXIF, cap size, boost contrast. Returns JPEG. */
export async function preprocessImage(buffer, { grayscale = false } = {}) {
  let img = sharp(buffer, { failOn: 'none' })
    .rotate()
    .resize({ width: 2200, height: 2200, fit: 'inside', withoutEnlargement: true });
  if (grayscale) img = img.grayscale().normalize();
  return img.jpeg({ quality: 88 }).toBuffer();
}

async function googleVision(buffer, languageHint) {
  if (!env.googleVisionKey) throw new HttpError(503, 'GOOGLE_VISION_API_KEY is not configured.');
  const res = await fetch(`https://vision.googleapis.com/v1/images:annotate?key=${env.googleVisionKey}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      requests: [{
        image: { content: buffer.toString('base64') },
        features: [{ type: 'DOCUMENT_TEXT_DETECTION' }],
        imageContext: { languageHints: languageHint ? [languageHint] : ['en', 'ar'] },
      }],
    }),
  });
  if (!res.ok) throw new Error(`Google Vision failed: ${res.status} ${await res.text()}`);
  const json = await res.json();
  const r = json.responses?.[0];
  if (r?.error) throw new Error(`Google Vision: ${r.error.message}`);
  const pages = r?.fullTextAnnotation?.pages || [];
  const confidence = pages.length ? pages.reduce((s, p) => s + (p.confidence || 0), 0) / pages.length : null;
  return { text: r?.fullTextAnnotation?.text || '', confidence };
}

async function trocr(buffer, languageHint) {
  const form = new FormData();
  form.append('file', new Blob([buffer], { type: 'image/jpeg' }), 'page.jpg');
  form.append('language', languageHint || 'en');
  let res;
  try {
    res = await fetch(`${env.trocrUrl}/ocr`, { method: 'POST', body: form });
  } catch {
    throw new HttpError(503, `TrOCR service is not reachable at ${env.trocrUrl}. Start it with: docker compose --profile trocr up`);
  }
  if (!res.ok) throw new Error(`TrOCR failed: ${res.status} ${await res.text()}`);
  const json = await res.json();
  return { text: json.text || '', confidence: json.confidence ?? null };
}

/** OCR a single image buffer with a chosen provider. */
export async function ocrImage(buffer, { provider = env.ocrProvider, languageHint } = {}) {
  const started = Date.now();
  let result;
  switch (provider) {
    case 'llm': {
      const img = await preprocessImage(buffer);
      result = { text: await transcribeWithVision({ buffer: img, mime: 'image/jpeg', languageHint }), confidence: null };
      break;
    }
    case 'google':
      result = await googleVision(await preprocessImage(buffer), languageHint);
      break;
    case 'trocr':
      result = await trocr(await preprocessImage(buffer, { grayscale: true }), languageHint);
      break;
    default:
      throw new HttpError(400, `Unknown OCR provider "${provider}". Use one of: ${OCR_PROVIDERS.join(', ')}`);
  }
  return { ...result, provider, ms: Date.now() - started };
}

/** Typed PDFs: extract embedded text. Scanned PDFs: fall back to the vision LLM. */
async function ocrPdf(buffer, { languageHint }) {
  const started = Date.now();
  const parsed = await pdf(buffer);
  if (parsed.text && parsed.text.trim().length > 40) {
    return { text: parsed.text.trim(), confidence: 1, provider: 'pdf-text', ms: Date.now() - started };
  }
  const text = await transcribeWithVision({ buffer, mime: 'application/pdf', languageHint });
  return { text, confidence: null, provider: 'llm', ms: Date.now() - started };
}

export const DOCX_MIME = 'application/vnd.openxmlformats-officedocument.wordprocessingml.document';

/** Word documents already contain typed text, so no OCR is needed. */
async function readDocx(buffer) {
  const started = Date.now();
  const { default: mammoth } = await import('mammoth');
  const { value } = await mammoth.extractRawText({ buffer });
  return { text: (value || '').trim(), confidence: 1, provider: 'docx-text', ms: Date.now() - started };
}

/**
 * OCR a list of uploaded files (one note can have several pages).
 * @param {{buffer: Buffer, mimetype: string}[]} files
 */
export async function ocrFiles(files, { provider, languageHint } = {}) {
  const pages = [];
  for (const file of files) {
    if (file.mimetype === DOCX_MIME) pages.push(await readDocx(file.buffer));
    else if (file.mimetype === 'application/pdf') pages.push(await ocrPdf(file.buffer, { languageHint }));
    else pages.push(await ocrImage(file.buffer, { provider, languageHint }));
  }
  const confidences = pages.map((p) => p.confidence).filter((c) => typeof c === 'number');
  return {
    text: pages.map((p) => cleanText(p.text).trim()).filter(Boolean).join('\n\n'),
    provider: pages[0]?.provider || provider,
    confidence: confidences.length ? confidences.reduce((a, b) => a + b, 0) / confidences.length : null,
    ms: pages.reduce((s, p) => s + p.ms, 0),
    pages,
  };
}
