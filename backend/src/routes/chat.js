import { Router } from 'express';
import { z } from 'zod';
import { query } from '../config/db.js';
import { answerQuestion } from '../services/rag.js';
import { asyncHandler, HttpError } from '../utils/errors.js';

const router = Router();

async function ownedSession(id, userId) {
  const { rows } = await query('SELECT * FROM chat_sessions WHERE id = $1 AND user_id = $2', [id, userId]);
  if (!rows[0]) throw new HttpError(404, 'Chat not found.');
  return rows[0];
}

router.get('/sessions', asyncHandler(async (req, res) => {
  const noteId = req.query.noteId || null;
  const { rows } = await query(
    `SELECT c.*, n.title AS note_title
       FROM chat_sessions c LEFT JOIN notes n ON n.id = c.note_id
      WHERE c.user_id = $1 AND ($2::uuid IS NULL OR c.note_id = $2)
      ORDER BY c.created_at DESC`,
    [req.user.id, noteId]
  );
  res.json({ sessions: rows });
}));

router.post('/sessions', asyncHandler(async (req, res) => {
  const { noteId } = z.object({ noteId: z.string().uuid().nullable().optional() }).parse(req.body || {});
  if (noteId) {
    const n = await query('SELECT 1 FROM notes WHERE id = $1 AND user_id = $2', [noteId, req.user.id]);
    if (!n.rowCount) throw new HttpError(404, 'Note not found.');
  }
  const { rows } = await query(
    'INSERT INTO chat_sessions (user_id, note_id) VALUES ($1, $2) RETURNING *',
    [req.user.id, noteId || null]
  );
  res.status(201).json({ session: rows[0] });
}));

router.get('/sessions/:id', asyncHandler(async (req, res) => {
  const session = await ownedSession(req.params.id, req.user.id);
  const { rows } = await query('SELECT * FROM chat_messages WHERE session_id = $1 ORDER BY created_at', [session.id]);
  res.json({ session, messages: rows });
}));

router.post('/sessions/:id/messages', asyncHandler(async (req, res) => {
  const { content } = z.object({ content: z.string().trim().min(1).max(4000) }).parse(req.body);
  const session = await ownedSession(req.params.id, req.user.id);
  const history = (await query(
    'SELECT role, content FROM chat_messages WHERE session_id = $1 ORDER BY created_at', [session.id]
  )).rows;

  const { answer, sources } = await answerQuestion({
    userId: req.user.id, question: content, noteId: session.note_id, history,
  });

  const userMsg = await query(
    `INSERT INTO chat_messages (session_id, role, content) VALUES ($1, 'user', $2) RETURNING *`,
    [session.id, content]
  );
  const botMsg = await query(
    `INSERT INTO chat_messages (session_id, role, content, sources) VALUES ($1, 'assistant', $2, $3) RETURNING *`,
    [session.id, answer, JSON.stringify(sources)]
  );
  if (session.title === 'New chat') {
    await query('UPDATE chat_sessions SET title = $2 WHERE id = $1', [session.id, content.slice(0, 60)]);
  }
  res.json({ messages: [userMsg.rows[0], botMsg.rows[0]] });
}));

router.delete('/sessions/:id', asyncHandler(async (req, res) => {
  await query('DELETE FROM chat_sessions WHERE id = $1 AND user_id = $2', [req.params.id, req.user.id]);
  res.status(204).end();
}));

export default router;
