import { Router } from 'express';
import { z } from 'zod';
import { query } from '../config/db.js';
import { retrieve } from '../services/rag.js';
import { asyncHandler } from '../utils/errors.js';

const router = Router();
const MARK_START = '\u0001';
const MARK_END = '\u0002';

/**
 * GET /api/search?q=...&mode=keyword|semantic|hybrid&subjectId=
 * keyword  - Postgres full-text + trigram word similarity (tolerates OCR typos)
 * semantic - meaning-based search with pgvector embeddings
 * hybrid   - both, fused with Reciprocal Rank Fusion (default)
 * Snippets mark matches with \u0001 ... \u0002 so the client can highlight safely.
 */
router.get('/', asyncHandler(async (req, res) => {
  const { q, mode, subjectId } = z.object({
    q: z.string().trim().min(1).max(300),
    mode: z.enum(['keyword', 'semantic', 'hybrid']).default('hybrid'),
    subjectId: z.string().uuid().optional(),
  }).parse(req.query);

  if (mode === 'keyword') {
    const { rows } = await query(
      `WITH q AS (SELECT websearch_to_tsquery('simple', $2) AS tsq)
       SELECT n.id AS note_id, n.title, n.topic, s.name AS subject_name, s.color AS subject_color,
              ts_rank(n.search_tsv, q.tsq) + word_similarity($2, coalesce(n.content, '')) * 0.1 AS score,
              ts_headline('simple', coalesce(n.content, ''), q.tsq,
                'StartSel=${MARK_START}, StopSel=${MARK_END}, MaxFragments=2, MaxWords=28, MinWords=10') AS snippet
         FROM notes n LEFT JOIN subjects s ON s.id = n.subject_id, q
        WHERE n.user_id = $1 AND ($3::uuid IS NULL OR n.subject_id = $3)
          AND (n.search_tsv @@ q.tsq OR $2 <% coalesce(n.content, '') OR n.title ILIKE '%' || $2 || '%')
        ORDER BY score DESC LIMIT 25`,
      [req.user.id, q, subjectId || null]
    );
    return res.json({ mode, results: rows });
  }

  const chunks = await retrieve(req.user.id, q, { k: 15, mode });
  const byNote = new Map();
  for (const c of chunks) {
    if (!byNote.has(c.note_id)) byNote.set(c.note_id, { note_id: c.note_id, title: c.title, score: c.score, snippet: c.content.slice(0, 260) });
  }
  let results = [...byNote.values()];
  if (results.length) {
    const meta = await query(
      `SELECT n.id, n.topic, n.subject_id, s.name AS subject_name, s.color AS subject_color
         FROM notes n LEFT JOIN subjects s ON s.id = n.subject_id WHERE n.id = ANY($1)`,
      [results.map((r) => r.note_id)]
    );
    const m = new Map(meta.rows.map((r) => [r.id, r]));
    results = results
      .map((r) => ({ ...r, ...m.get(r.note_id) }))
      .filter((r) => !subjectId || r.subject_id === subjectId);
  }
  res.json({ mode, results });
}));

export default router;
