-- SmartNote AI schema. {{EMBEDDING_DIM}} is replaced by migrate.js from EMBEDDING_DIM.
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE IF NOT EXISTS users (
  id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  name          TEXT NOT NULL,
  email         TEXT NOT NULL UNIQUE,
  password_hash TEXT NOT NULL,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS subjects (
  id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  name       TEXT NOT NULL,
  color      TEXT NOT NULL DEFAULT '#3B5BDB',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (user_id, name)
);

CREATE TABLE IF NOT EXISTS notes (
  id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id            UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  subject_id         UUID REFERENCES subjects(id) ON DELETE SET NULL,
  title              TEXT NOT NULL DEFAULT 'Untitled note',
  topic              TEXT,
  tags               TEXT[] NOT NULL DEFAULT '{}',
  language           TEXT,                       -- en | ar | mixed
  source_type        TEXT NOT NULL DEFAULT 'handwritten', -- handwritten | typed | pdf
  image_urls         TEXT[] NOT NULL DEFAULT '{}',
  raw_text           TEXT,                       -- untouched OCR output (used for evaluation)
  content            TEXT,                       -- student-edited text (used for AI features)
  ocr_provider       TEXT,
  ocr_confidence     REAL,
  ocr_ms             INTEGER,
  summary            TEXT,
  summary_style      TEXT,
  status             TEXT NOT NULL DEFAULT 'processing', -- processing | ready | failed
  error              TEXT,
  search_tsv         TSVECTOR GENERATED ALWAYS AS (
                       setweight(to_tsvector('simple', coalesce(title, '')), 'A') ||
                       setweight(to_tsvector('simple', coalesce(topic, '')), 'B') ||
                       setweight(to_tsvector('simple', coalesce(content, '')), 'C')
                     ) STORED,
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS notes_user_idx     ON notes (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS notes_tsv_idx      ON notes USING GIN (search_tsv);
CREATE INDEX IF NOT EXISTS notes_content_trgm ON notes USING GIN (content gin_trgm_ops);

-- Chunks for retrieval-augmented generation (RAG)
CREATE TABLE IF NOT EXISTS note_chunks (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  note_id     UUID NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
  user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  chunk_index INTEGER NOT NULL,
  content     TEXT NOT NULL,
  embedding   VECTOR({{EMBEDDING_DIM}}),
  tsv         TSVECTOR GENERATED ALWAYS AS (to_tsvector('simple', content)) STORED
);
CREATE INDEX IF NOT EXISTS chunks_note_idx ON note_chunks (note_id);
CREATE INDEX IF NOT EXISTS chunks_user_idx ON note_chunks (user_id);
CREATE INDEX IF NOT EXISTS chunks_tsv_idx  ON note_chunks USING GIN (tsv);
CREATE INDEX IF NOT EXISTS chunks_embedding_idx ON note_chunks USING hnsw (embedding vector_cosine_ops);

CREATE TABLE IF NOT EXISTS quizzes (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  note_id     UUID NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
  user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  difficulty  TEXT NOT NULL DEFAULT 'medium',
  questions   JSONB NOT NULL,
  quality     JSONB,                 -- automatic quality metrics
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS quiz_attempts (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  quiz_id     UUID NOT NULL REFERENCES quizzes(id) ON DELETE CASCADE,
  user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  answers     JSONB NOT NULL,
  score       INTEGER NOT NULL,
  total       INTEGER NOT NULL,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS chat_sessions (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  note_id     UUID REFERENCES notes(id) ON DELETE CASCADE,  -- NULL = chat across all notes
  title       TEXT NOT NULL DEFAULT 'New chat',
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS chat_messages (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  session_id  UUID NOT NULL REFERENCES chat_sessions(id) ON DELETE CASCADE,
  role        TEXT NOT NULL CHECK (role IN ('user', 'assistant')),
  content     TEXT NOT NULL,
  sources     JSONB,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS chat_messages_session_idx ON chat_messages (session_id, created_at);

-- Research / evaluation records
CREATE TABLE IF NOT EXISTS ocr_evaluations (
  id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id       UUID REFERENCES users(id) ON DELETE CASCADE,
  note_id       UUID REFERENCES notes(id) ON DELETE SET NULL,
  provider      TEXT NOT NULL,
  writing_style TEXT,              -- neat-print | cursive | messy | mixed
  language      TEXT,              -- en | ar
  cer           REAL NOT NULL,
  wer           REAL NOT NULL,
  latency_ms    INTEGER,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS summary_evaluations (
  id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id       UUID REFERENCES users(id) ON DELETE CASCADE,
  note_id       UUID REFERENCES notes(id) ON DELETE CASCADE,
  rouge_l       REAL,
  faithfulness  REAL,
  coverage      REAL,
  details       JSONB,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
