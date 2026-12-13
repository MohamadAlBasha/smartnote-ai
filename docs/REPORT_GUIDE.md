# Report guide: turning SmartNote into a strong graduation project

The examiners will care less that the app calls an AI API and more that you **measured** what the system does. This guide gives you experiments, metrics and a chapter outline that match the code.

## Research questions

1. **RQ1 (OCR):** How does recognition accuracy differ between a vision LLM, a classic cloud OCR (Google Vision) and an open-source model (TrOCR) across writing styles and between English and Arabic?
2. **RQ2 (Retrieval):** Does hybrid retrieval (vector + keyword, fused with RRF) find the right note more often than either method alone, especially when OCR introduces errors?
3. **RQ3 (Generation quality):** How faithful and complete are generated summaries, and how valid and unambiguous are generated quiz questions?
4. **RQ4 (Usability, optional):** Do students find the tool useful? (SUS questionnaire with 10–20 classmates.)

## Experiment 1: OCR comparison (RQ1)

- **Dataset**: follow `backend/evaluation/dataset/README.md` (≈ 60 pages: 3 English styles, 2 Arabic styles, mixed).
- **Run**: `npm run eval:ocr -- --providers=llm,google,trocr`
- **Metrics**: CER and WER (Levenshtein distance ÷ reference length) after normalisation, mean ± standard deviation, plus latency.
- **Normalisation matters for Arabic**: diacritics (tashkeel) are removed and أ/إ/آ → ا, ى → ي, ة → ه are unified, otherwise metrics punish spelling variants rather than recognition errors. Report results with and without this normalisation to show why.
- **Present**: a table engine × style × language, and a grouped bar chart of CER. Discuss *why*: TrOCR depends on correct line segmentation (show a failure where ruled lines or slanted writing broke segmentation); LLMs sometimes "correct" student spelling (a hallucination risk measured as a CER penalty).
- **Ablation**: run the LLM engine with and without image preprocessing (`preprocessImage` grayscale/normalise) to measure its effect.

## Experiment 2: Retrieval (RQ2)

- Write 30–50 questions over your test notes, each labelled with the note that answers it (`evaluation/rag-questions.json`). Include Arabic questions and paraphrased questions that share few words with the note.
- **Run**: `npm run eval:rag -- --email=<account> --k=5`
- **Metrics**: Hit@k (correct note in top-k) and MRR, for `keyword`, `semantic`, `hybrid`.
- **Robustness to OCR noise**: index the *raw* OCR text versus the *corrected* text and compare. This connects RQ1 and RQ2: does worse handwriting recognition hurt retrieval, and does hybrid search soften the impact? (Keyword search with trigram similarity also tolerates small typos.)
- **Baseline**: repeat with `EMBEDDING_PROVIDER=hash` to show the value of neural embeddings.

## Experiment 3: Summaries and quizzes (RQ3)

**Summaries** (`POST /api/eval/summary/:noteId`, or *Check accuracy* in the app):
- *Faithfulness*: share of atomic claims in the summary supported by the note (LLM judge).
- *Coverage*: share of the note's key points included in the summary.
- *ROUGE-L*: against a human-written reference summary for 10–15 notes.
- **Validate the judge**: manually label claims for 10 summaries and report agreement with the LLM judge (percentage agreement or Cohen's kappa). This is what makes LLM-as-judge credible.

**Quizzes** (*Review question quality* in the app):
- *Grounded rate*: the model's quoted source sentence actually appears in the notes (string check, no LLM).
- *Key agreement*: an independent LLM pass answers each question from the notes alone; agreement with the answer key indicates an unambiguous, correct question.
- *Human rating*: have 2 classmates rate 30 questions for correctness and usefulness (1–5).
- Compare difficulty levels (recall / understand / apply) and answer-position distribution (the generator shuffles options to remove the LLM bias toward B/C).

## Suggested chapter outline

1. **Introduction**: problem (handwritten notes are unsearchable), objectives, research questions.
2. **Literature review**: HTR/OCR (CRNN, TrOCR, vision LLMs), Arabic handwriting challenges (cursive connections, dots, diacritics), RAG, automatic question generation, evaluation metrics.
3. **Requirements and design**: use cases, architecture diagram (README), database schema (`schema.sql`), pipeline sequence diagram.
4. **Implementation**: OCR providers and line segmentation, chunking, hybrid retrieval with RRF, prompt design for grounding and citations, quiz validation, security (JWT, bcrypt, per-user data isolation in every query).
5. **Evaluation**: Experiments 1–3 (+ usability).
6. **Discussion**: trade-offs (accuracy vs cost vs privacy for each OCR engine), limitations, ethics (student data, hallucination).
7. **Conclusion and future work**.

## Demo script (5 minutes)

1. Photograph a messy handwritten page live on a phone.
2. Show the transcription next to the photo; fix one misread word.
3. Show auto-filed subject/topic and the summary; run *Check accuracy*.
4. Generate a quiz, answer it, show explanations.
5. Ask a question in Arabic about English notes; show the cited sources.
6. Open the Evaluation page with your results table.
