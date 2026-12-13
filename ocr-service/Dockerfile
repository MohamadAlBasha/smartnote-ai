FROM python:3.11-slim
WORKDIR /app
RUN pip install --no-cache-dir torch==2.4.1 --index-url https://download.pytorch.org/whl/cpu
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
# Download model weights at build time so the first request is fast
RUN python -c "from transformers import TrOCRProcessor, VisionEncoderDecoderModel as M; n='microsoft/trocr-base-handwritten'; TrOCRProcessor.from_pretrained(n); M.from_pretrained(n)"
COPY app.py .
EXPOSE 8000
CMD ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8000"]
