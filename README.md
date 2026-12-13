# SmartNote AI

An Android app that reads handwritten notes and turns them into a study assistant. Students photograph a page (English or Arabic); SmartNote transcribes it, files it by subject and topic, and turns it into summaries, multiple-choice quizzes and a chatbot whose answers come only from the student's own notes, with sources.

Built as a final-year project, so it also ships an **evaluation toolkit**: OCR engine comparison (CER/WER by writing style and language), retrieval benchmarks (Hit@k, MRR), summary faithfulness/coverage, and quiz quality metrics.

## What's in the repository

| Part | Technology | Folder |
|---|---|---|
| Android app | Kotlin + Jetpack Compose (Material 3) | `app/` (open the repository root in Android Studio) |
| API server | Node.js + Express, JWT auth | `backend/` |
| Database | PostgreSQL + pgvector | `docker-compose.yml` |
| Handwriting recognition | Vision LLM, Google Vision, or self-hosted TrOCR | `backend/src/services/ocr.js`, `ocr-service/` |
| Evaluation | CER/WER/ROUGE-L, retrieval and quiz metrics | `backend/evaluation/`, Evaluation tab in the app |

## Features

| Requirement | Where it lives |
|---|---|
| Handwriting recognition (OCR) with 3 swappable engines | `backend/src/services/ocr.js`, `ocr-service/` |
| Camera capture, gallery, PDF and Word (.docx) import | `app/.../ui/notes/AddNoteScreen.kt` |
| AI summarisation (4 styles, map-reduce for long notes) | `backend/src/services/summarize.js`, Summary tab |
| AI quiz generator with grounding checks and answer shuffling | `backend/src/services/quiz.js`, Quiz tab |
| RAG chatbot with source citations | `backend/src/services/rag.js`, Ask tab |
| Smart organisation (subject, topic, tags) | `backend/src/services/organize.js` |
| Cloud storage (Cloudinary / Supabase / local) | `backend/src/services/storage.js` |
| Search: exact words, by meaning, hybrid (RRF) | `backend/src/routes/search.js`, Search tab |
| JWT authentication | `backend/src/middleware/auth.js`, sign-in screen |
| English + Arabic (OCR, right-to-left text, normalised metrics) | throughout |

## Run it: two steps

You need [Android Studio](https://developer.android.com/studio), [Docker Desktop](https://www.docker.com/products/docker-desktop/), and an AI key. A free Google Gemini key works ([get one here](https://aistudio.google.com/apikey)); Anthropic and OpenAI keys work too.

### Step 1: start the backend

1. Copy `backend/.env.example` to `backend/.env` and fill in:
   - `JWT_SECRET`: any long random text
   - `GEMINI_API_KEY` (free), or set `LLM_PROVIDER=anthropic` / `openai` and fill that key instead
   - Search uses `EMBEDDING_PROVIDER=hash` by default (no key needed). With an OpenAI key, set it to `openai` for better meaning-based search
2. Open Docker Desktop, then in a terminal at the repository root:

   ```bash
   docker compose up -d --build
   ```

   This starts PostgreSQL and the API, creates the tables, and listens on port 4000. Check http://localhost:4000/api/health in a browser: you should see `"ok": true`. Logs: `docker compose logs -f api`.

### Step 2: run the app in Android Studio

1. **File → Open** and choose the repository root folder (the one containing `settings.gradle.kts`).
2. Wait for **Gradle sync** to finish. The first time downloads Gradle and libraries; accept any SDK installs it offers.
3. In **Device Manager**, start an emulator (e.g. Pixel 8, API 34 or newer).
4. Choose the **app** configuration at the top and press **Run ▶**.

Create an account on the sign-in screen. The app talks to `http://10.0.2.2:4000`, which is how the emulator reaches your computer.

**On a real phone:** connect it to the same Wi-Fi as your computer and enable USB debugging, then run the app on it. On the sign-in screen tap **Server** and enter `http://<your computer's Wi-Fi IP>:4000` (find the IP with `ipconfig` on Windows). Allow Docker through the Windows firewall if asked.

**Emulator camera:** the emulator's camera shows a virtual room. Set the device's back camera to *Webcam0* (Device Manager → Edit → Advanced settings), or drag an image file onto the emulator and use **Choose files**.

### Optional: self-hosted TrOCR engine

```bash
docker compose --profile trocr up -d --build    # first build downloads a ~1.3 GB model
```

TrOCR reads one line at a time, so `ocr-service/app.py` first segments the page into lines (Otsu binarisation, ruled-line removal, horizontal projection profile) and then batch-decodes each line with beam search. The public checkpoint is English-only; set `TROCR_MODEL_AR` to an Arabic TrOCR checkpoint to enable Arabic.

## Architecture

```mermaid
flowchart LR
  A[Android app<br/>Kotlin + Compose<br/>camera / gallery] -->|HTTP + JWT| B[Express API]
  B --> S[(Cloudinary / Supabase<br/>file storage)]
  B --> P[Processing pipeline]
  P --> O{OCR engine}
  O --> O1[Vision LLM]
  O --> O2[Google Vision]
  O --> O3[TrOCR service<br/>Python + line segmentation]
  P --> C[Classify subject/topic]
  P --> E[Chunk + embed]
  P --> M[Auto summary]
  E --> D[(PostgreSQL<br/>pgvector + full-text)]
  B --> R[RAG: hybrid retrieval<br/>vector + keyword + RRF]
  R --> D
  R --> L[LLM answer with citations]
```

**Pipeline** (runs in the background after upload; the app polls the note's status):
`upload → OCR → language detection → classification → chunking + embeddings → summary → ready`

**Hybrid retrieval**: each question is run through pgvector cosine search *and* Postgres full-text search over the same chunks; results are fused with Reciprocal Rank Fusion (`score = Σ 1/(60 + rank)`). Keyword search catches exact terms (formulas, names); vector search catches paraphrases and cross-language matches.

### Android app structure

```
app/src/main/java/com/smartnote/app/
├── MainActivity.kt, SmartNoteApplication.kt
├── data/            Retrofit API (SmartNoteApi), models, token + server address (Session)
└── ui/
    ├── AppNav.kt    navigation + bottom bar (Notes, Search, Ask, Evaluation)
    ├── theme/       notebook palette: ink, paper, ruled lines, highlighter
    ├── components/  ruled editor, highlighter, Markdown renderer, chips, dropdowns
    ├── auth/        sign in / create account
    ├── notes/       notes list, add notes (camera, gallery, PDF, typed)
    ├── note/        note detail: Text, Summary, Quiz, Ask tabs
    ├── chat/        RAG chat panel and conversation list
    ├── search/      keyword / meaning / hybrid search
    └── eval/        OCR engine comparison and quality statistics
```

Each screen has a ViewModel holding Compose state. Network calls go through `apiCall {}`, which turns errors into readable messages and signs the student out when the token expires. Build setup: Android Gradle Plugin 9.0 (built-in Kotlin), Gradle 9.1, compileSdk 36, minSdk 26.

## Configuration

All settings are in `backend/.env` (see `.env.example`).

| Setting | Options | Notes |
|---|---|---|
| `LLM_PROVIDER` | `gemini`, `anthropic`, `openai` | Used for vision OCR, classification, summaries, quizzes, chat. Gemini goes through Google's OpenAI-compatible endpoint |
| `ANTHROPIC_MODEL` / `OPENAI_MODEL` | model id | Check your provider's docs for current model names |
| `EMBEDDING_PROVIDER` | `openai`, `voyage`, `hash` | |
| `EMBEDDING_DIM` | e.g. `1536`, `1024` | **Must match the model.** Changing it requires a fresh database (`docker compose down -v`) and `npm run migrate` |
| `OCR_PROVIDER` | `llm`, `google`, `trocr` | Default engine; students can pick per upload |
| `STORAGE_PROVIDER` | `local`, `cloudinary`, `supabase` | `local` keeps files in a Docker volume (development only) |

## API reference

The Android app calls these routes (see `data/SmartNoteApi.kt`). All routes except `/api/auth/*` and `/api/health` need `Authorization: Bearer <token>`.

| Method | Route | Purpose |
|---|---|---|
| POST | `/api/auth/register` | `{name, email, password}` → `{user, token}` |
| POST | `/api/auth/login` | `{email, password}` → `{user, token}` |
| GET | `/api/auth/me` | Current user |
| GET | `/api/notes?subjectId=` | List notes |
| POST | `/api/notes` | Multipart: `files[]`, `title?`, `subjectId?`, `ocrProvider?`, `languageHint?` (`en`/`ar`) → 202, processing starts |
| POST | `/api/notes/text` | `{title?, content, subjectId?}` typed note |
| GET/PUT/DELETE | `/api/notes/:id` | Read / edit (text edits re-index automatically) / delete |
| POST | `/api/notes/:id/reprocess` | `{ocrProvider?, languageHint?}` re-run OCR |
| POST | `/api/notes/:id/summary` | `{style: bullets\|brief\|detailed\|exam}` |
| GET/POST/PATCH/DELETE | `/api/subjects[/:id]` | Manage subjects |
| POST | `/api/notes/:id/quizzes` | `{numQuestions, difficulty: easy\|medium\|hard}` |
| GET | `/api/notes/:id/quizzes` | Quiz history with best scores |
| GET | `/api/quizzes/:id` | Quiz without answers |
| POST | `/api/quizzes/:id/attempts` | `{answers: number[]}` → graded results |
| POST | `/api/quizzes/:id/evaluate` | LLM-judge quality report |
| GET/POST | `/api/chat/sessions` | List / create (`{noteId?}`; null = all notes) |
| GET/DELETE | `/api/chat/sessions/:id` | Messages / delete |
| POST | `/api/chat/sessions/:id/messages` | `{content}` → answer + sources |
| GET | `/api/search?q=&mode=keyword\|semantic\|hybrid` | Search |
| POST | `/api/eval/ocr/compare` | Multipart `file`, `groundTruth`, `providers`, `writingStyle`, `language` |
| POST | `/api/eval/ocr/note/:id` | `{groundTruth}` score a note's OCR |
| GET | `/api/eval/ocr/stats` | Avg CER/WER by engine × style × language |
| POST | `/api/eval/summary/:noteId` | `{referenceSummary?}` → ROUGE-L, faithfulness, coverage |
| GET | `/api/eval/summary/stats`, `/api/eval/quiz/stats` | Aggregates |

## Evaluation

See `docs/REPORT_GUIDE.md` for the full experiment design. The benchmark scripts need Node 20+ on your computer and `DATABASE_URL=postgres://smartnote:smartnote@localhost:5432/smartnote` in `backend/.env`:

```bash
cd backend
npm install
npm test                                              # unit tests for CER/WER/ROUGE-L/chunking
npm run eval:ocr -- --providers=llm,google,trocr      # needs evaluation/dataset/manifest.json
npm run eval:rag -- --email=you@uni.edu --k=5         # needs evaluation/rag-questions.json
```

In the app, the **Evaluation** tab runs single-image engine comparisons and keeps a running results table; a note's Summary tab has *Check accuracy* and its Quiz tab has *Review question quality*.

## Troubleshooting

| Problem | Fix |
|---|---|
| App says it can't reach the server | `docker compose ps` should show `api` running. On a phone, use your computer's IP, not 10.0.2.2 |
| `env file ... backend/.env not found` | Create `backend/.env` from `.env.example` |
| API container keeps exiting | `docker compose logs api`; usually a missing `JWT_SECRET` |
| Note stays "Reading…" then fails | `docker compose logs api` shows the AI provider's error (key, quota or model name) |
| Gradle sync asks to upgrade AGP | Run the app once first; upgrading is optional |

## Deployment

- **Database**: Supabase Postgres or Neon (both support `pgvector`).
- **API**: Render, Railway or Fly.io using `backend/Dockerfile`, with the same env vars and `STORAGE_PROVIDER=cloudinary` or `supabase`.
- **App**: point the server address at the deployed API (sign-in screen → Server), or change `Session.DEFAULT_SERVER`. Build an APK with **Build → Generate App Bundles or APKs**. For production use HTTPS and remove the cleartext setting in `res/xml/network_security_config.xml`.

## Project structure

```
smartnote-ai/
├── settings.gradle.kts, build.gradle.kts, gradlew   Android project (open this folder in Android Studio)
├── app/                    Android app (Kotlin, Jetpack Compose)
├── docker-compose.yml      PostgreSQL + pgvector, API, optional TrOCR
├── backend/
│   ├── Dockerfile
│   ├── src/
│   │   ├── index.js        Express app
│   │   ├── config/         env + db pool
│   │   ├── db/             schema.sql + migrate.js
│   │   ├── middleware/     JWT auth, uploads, errors
│   │   ├── routes/         auth, notes, subjects, quizzes, chat, search, eval
│   │   ├── services/       ocr, llm, embeddings, rag, pipeline, summarize, quiz, organize, storage, evaluation
│   │   └── utils/          text metrics (CER/WER/ROUGE-L), chunking, language detection (+ tests)
│   └── evaluation/         benchmark scripts + dataset guide
├── ocr-service/            Python FastAPI TrOCR with line segmentation
└── docs/REPORT_GUIDE.md    Experiments and report outline
```

## Known limitations and future work

- Background processing uses an in-process queue (`setImmediate`). For production, move to BullMQ/Redis so jobs survive restarts.
- Uploaded files use public URLs; switch to signed URLs for private notes.
- The app uses plain HTTP to reach the local development server; deploy behind HTTPS for real use.
- Mathematical notation is transcribed as plain text; LaTeX rendering and diagram understanding are natural extensions.
- Offline mode: cache notes on the device (Room) so they can be read without a connection.
