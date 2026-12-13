# OCR evaluation dataset

Build a small, balanced dataset so the comparison in your report is meaningful.

Suggested design (≈ 60 pages):

| Language | Writing style | Writers | Pages |
|---|---|---|---|
| English | neat-print | 5 | 10 |
| English | cursive | 5 | 10 |
| English | messy / fast | 5 | 10 |
| Arabic | neat (naskh) | 5 | 10 |
| Arabic | ruq'ah / fast | 5 | 10 |
| Mixed | English terms inside Arabic notes | 5 | 10 |

Steps:

1. Ask classmates (with consent) to copy the same short paragraph from a textbook, so ground truth is easy to type.
2. Photograph each page with a phone in normal lighting. Save as `samples/<lang>_<style>_<n>.jpg`.
3. Type the exact text into `samples/<lang>_<style>_<n>.txt` (keep line breaks; spelling mistakes the writer made stay in).
4. Copy `manifest.example.json` to `manifest.json` and list every page.
5. From `/backend`: `npm run eval:ocr -- --providers=llm,google,trocr`

Results (CSV + JSON summary) are written to `evaluation/results/`.

Metrics: CER and WER use Levenshtein distance after normalisation (Unicode NFC, lowercase, collapsed whitespace,
Arabic diacritics removed and alef/yaa/taa-marbuta unified). Report mean and standard deviation per group.
