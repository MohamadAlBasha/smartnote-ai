import fs from 'node:fs';
import path from 'node:path';
import express from 'express';
import cors from 'cors';
import helmet from 'helmet';
import morgan from 'morgan';
import rateLimit from 'express-rate-limit';
import { env } from './config/env.js';
import { pool } from './config/db.js';
import { requireAuth } from './middleware/auth.js';
import { errorHandler } from './middleware/error.js';
import { LOCAL_DIR } from './services/storage.js';
import authRoutes from './routes/auth.js';
import noteRoutes from './routes/notes.js';
import subjectRoutes from './routes/subjects.js';
import quizRoutes from './routes/quizzes.js';
import chatRoutes from './routes/chat.js';
import searchRoutes from './routes/search.js';
import evalRoutes from './routes/eval.js';

const app = express();

app.use(helmet({ crossOriginResourcePolicy: { policy: 'cross-origin' }, contentSecurityPolicy: false }));
app.use(cors({ origin: env.clientUrl.split(','), credentials: true }));
app.use(express.json({ limit: '2mb' }));
app.use(morgan('dev'));

const authLimiter = rateLimit({
  windowMs: 15 * 60 * 1000,
  limit: 30,
  message: { error: 'Too many sign-in attempts. Wait a few minutes and try again.' },
});

app.get('/api/health', async (req, res) => {
  try {
    await pool.query('SELECT 1');
    res.json({ ok: true, llm: env.llmProvider, embeddings: env.embeddingProvider, ocr: env.ocrProvider, storage: env.storageProvider });
  } catch (err) {
    res.status(503).json({ ok: false, error: err.message });
  }
});

app.use('/uploads', express.static(LOCAL_DIR));
app.use('/api/auth', authLimiter, authRoutes);
app.use('/api/notes', requireAuth, noteRoutes);
app.use('/api/subjects', requireAuth, subjectRoutes);
app.use('/api/chat', requireAuth, chatRoutes);
app.use('/api/search', requireAuth, searchRoutes);
app.use('/api/eval', requireAuth, evalRoutes);
// Quiz routes live under /api/notes/:id/quizzes and /api/quizzes, so they are mounted last.
app.use('/api', requireAuth, quizRoutes);
app.use('/api', (req, res) => res.status(404).json({ error: 'Not found.' }));

// In production, serve the built React app from the same server.
const dist = path.resolve('../frontend/dist');
if (fs.existsSync(dist)) {
  app.use(express.static(dist));
  app.get('*', (req, res) => res.sendFile(path.join(dist, 'index.html')));
}

app.use(errorHandler);

app.listen(env.port, () => {
  console.log(`SmartNote API on http://localhost:${env.port}  (LLM: ${env.llmProvider}, OCR: ${env.ocrProvider}, embeddings: ${env.embeddingProvider})`);
});
