import { Router } from 'express';
import { z } from 'zod';
import { query } from '../config/db.js';
import { upload } from '../middleware/upload.js';
import { saveFile } from '../services/storage.js';
import { enqueueProcessing, reindexNote } from '../services/pipeline.js';
import { summarize, SUMMARY_STYLES } from '../services/summarize.js';
import { upsertSubject } from '../services/organize.js';
import { OCR_PROVIDERS } from '../services/ocr.js';
import { asyncHandler, HttpError } from '../utils/errors.js';
import { cleanText, detectLanguage } from '../utils/text.js';

const router = Router();

const NOTE_SELECT = `
  SELECT n.*, s.name AS subject_name, s.color AS subject_color
    FROM notes n LEFT JOIN subjects s ON s.id = n.subject_id`;

async function getOwnedNote(id, userId) {
  const { rows } = await query(`${NOTE_SELECT} WHERE n.id = $1 AND n.user_id = $2`, [id, userId]);
  if (!rows[0]) throw new HttpError(404, 'Note not found.');
  const { search_tsv, ...note } = rows[0];
  return note;
}

// List notes (optionally filtered by subject)
router.get('/', asyncHandler(async (req, res) => {
  const subjectId = req.query.subjectId || null;
  const { rows } = await query(
    `SELECT n.id, n.title, n.topic, n.tags, n.language, n.source_type, n.status, n.error,
            n.image_urls[1] AS thumbnail, left(n.content, 240) AS preview,
            n.created_at, n.updated_at, n.subject_id, s.name AS subject_name, s.color AS subject_color
       FROM notes n LEFT JOIN subjects s ON s.id = n.subject_id
      WHERE n.user_id = $1 AND ($2::uuid IS NULL OR n.subject_id = $2)
      ORDER BY n.updated_at DESC`,
    [req.user.id, subjectId]
  );
  res.json({ notes: rows });
}));

// Upload scanned pages -> OCR pipeline
router.post('/', upload.array('files', 20), asyncHandler(async (req, res) => {
  const files = req.files || [];
  if (!files.length) throw new HttpError(400, 'Add at least one photo or PDF of your notes.');
  const ocrProvider = req.body.ocrProvider || undefined;
  if (ocrProvider && !OCR_PROVIDERS.includes(ocrProvider)) throw new HttpError(400, 'Unknown OCR provider.');
  const languageHint = ['en', 'ar'].includes(req.body.languageHint) ? req.body.languageHint : undefined;

  const urls = [];
  for (const f of files) urls.push(await saveFile(f, req.user.id));

  const isImage = (f) => f.mimetype.startsWith('image/');
  const sourceType = files.every(isImage) ? 'handwritten'
    : files.every((f) => f.mimetype === 'application/pdf') ? 'pdf'
    : files.some(isImage) ? 'handwritten' : 'document';
  const { rows } = await query(
    `INSERT INTO notes (user_id, title, subject_id, source_type, image_urls, status)
     VALUES ($1, coalesce(nullif($2, ''), 'Untitled note'), $3, $4, $5, 'processing') RETURNING id`,
    [req.user.id, req.body.title || '', req.body.subjectId || null, sourceType, urls]
  );
  const id = rows[0].id;
  enqueueProcessing(id, { files, ocrProvider, languageHint, keepSubject: Boolean(req.body.subjectId) });
  res.status(202).json({ note: await getOwnedNote(id, req.user.id) });
}));

// Create a typed note (no OCR)
const textSchema = z.object({
  title: z.string().transform(cleanText).pipe(z.string().trim().max(120)).optional(),
  content: z.string().transform(cleanText).pipe(z.string().trim().min(1, 'Write something first').max(200000)),
  subjectId: z.string().uuid().optional().nullable(),
});

router.post('/text', asyncHandler(async (req, res) => {
  const body = textSchema.parse(req.body);
  const { rows } = await query(
    `INSERT INTO notes (user_id, title, subject_id, source_type, content, raw_text, language, status)
     VALUES ($1, coalesce(nullif($2, ''), 'Untitled note'), $3, 'typed', $4, $4, $5, 'processing') RETURNING id`,
    [req.user.id, body.title || '', body.subjectId || null, body.content, detectLanguage(body.content)]
  );
  enqueueProcessing(rows[0].id, { skipOcr: true, keepSubject: Boolean(body.subjectId) });
  res.status(202).json({ note: await getOwnedNote(rows[0].id, req.user.id) });
}));

router.get('/:id', asyncHandler(async (req, res) => {
  res.json({ note: await getOwnedNote(req.params.id, req.user.id) });
}));

const updateSchema = z.object({
  title: z.string().trim().min(1).max(120).optional(),
  content: z.string().max(200000).transform(cleanText).optional(),
  subjectId: z.string().uuid().nullable().optional(),
  subjectName: z.string().trim().min(1).max(60).optional(),
  topic: z.string().trim().max(120).nullable().optional(),
  tags: z.array(z.string().trim().max(40)).max(12).optional(),
});

router.put('/:id', asyncHandler(async (req, res) => {
  const body = updateSchema.parse(req.body);
  const note = await getOwnedNote(req.params.id, req.user.id);

  let subjectId = body.subjectId !== undefined ? body.subjectId : note.subject_id;
  if (body.subjectName) subjectId = await upsertSubject(req.user.id, body.subjectName);

  const contentChanged = body.content !== undefined && body.content !== note.content;
  await query(
    `UPDATE notes SET title = $3, content = $4, subject_id = $5, topic = $6, tags = $7, language = $8,
                      status = CASE WHEN $9::boolean THEN 'processing' ELSE status END, updated_at = now()
      WHERE id = $1 AND user_id = $2`,
    [
      note.id, req.user.id,
      body.title ?? note.title,
      body.content ?? note.content,
      subjectId,
      body.topic !== undefined ? body.topic : note.topic,
      body.tags ?? note.tags,
      contentChanged ? detectLanguage(body.content) : note.language,
      contentChanged,
    ]
  );
  if (contentChanged) setImmediate(() => reindexNote(note.id));
  res.json({ note: await getOwnedNote(note.id, req.user.id) });
}));

router.delete('/:id', asyncHandler(async (req, res) => {
  const r = await query('DELETE FROM notes WHERE id = $1 AND user_id = $2', [req.params.id, req.user.id]);
  if (!r.rowCount) throw new HttpError(404, 'Note not found.');
  res.status(204).end();
}));

// Re-run OCR (e.g. with a different provider)
router.post('/:id/reprocess', asyncHandler(async (req, res) => {
  const note = await getOwnedNote(req.params.id, req.user.id);
  if (!note.image_urls.length) throw new HttpError(400, 'This note has no scanned pages to read again.');
  const { ocrProvider, languageHint } = req.body || {};
  if (ocrProvider && !OCR_PROVIDERS.includes(ocrProvider)) throw new HttpError(400, 'Unknown OCR provider.');
  await query(`UPDATE notes SET status = 'processing', error = NULL WHERE id = $1`, [note.id]);
  enqueueProcessing(note.id, { ocrProvider, languageHint, keepSubject: true });
  res.status(202).json({ note: await getOwnedNote(note.id, req.user.id) });
}));

// Regenerate summary in a chosen style
router.post('/:id/summary', asyncHandler(async (req, res) => {
  const style = SUMMARY_STYLES[req.body?.style] ? req.body.style : 'bullets';
  const note = await getOwnedNote(req.params.id, req.user.id);
  if (!note.content?.trim()) throw new HttpError(400, 'This note has no text to summarise yet.');
  const summary = await summarize(note.content, style);
  await query('UPDATE notes SET summary = $2, summary_style = $3 WHERE id = $1', [note.id, summary, style]);
  res.json({ summary, style });
}));

export default router;
