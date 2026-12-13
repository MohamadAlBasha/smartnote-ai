import { Router } from 'express';
import { z } from 'zod';
import { query } from '../config/db.js';
import { asyncHandler, HttpError } from '../utils/errors.js';

const router = Router();

router.get('/', asyncHandler(async (req, res) => {
  const { rows } = await query(
    `SELECT s.id, s.name, s.color, count(n.id)::int AS note_count
       FROM subjects s LEFT JOIN notes n ON n.subject_id = s.id
      WHERE s.user_id = $1 GROUP BY s.id ORDER BY s.name`,
    [req.user.id]
  );
  res.json({ subjects: rows });
}));

const schema = z.object({
  name: z.string().trim().min(1).max(60),
  color: z.string().regex(/^#[0-9a-fA-F]{6}$/).optional(),
});

router.post('/', asyncHandler(async (req, res) => {
  const { name, color } = schema.parse(req.body);
  const { rows } = await query(
    `INSERT INTO subjects (user_id, name, color) VALUES ($1, $2, coalesce($3, '#3B5BDB'))
     ON CONFLICT (user_id, name) DO UPDATE SET name = EXCLUDED.name RETURNING *`,
    [req.user.id, name, color]
  );
  res.status(201).json({ subject: rows[0] });
}));

router.patch('/:id', asyncHandler(async (req, res) => {
  const { name, color } = schema.partial().parse(req.body);
  const { rows } = await query(
    `UPDATE subjects SET name = coalesce($3, name), color = coalesce($4, color)
      WHERE id = $1 AND user_id = $2 RETURNING *`,
    [req.params.id, req.user.id, name, color]
  );
  if (!rows[0]) throw new HttpError(404, 'Subject not found.');
  res.json({ subject: rows[0] });
}));

router.delete('/:id', asyncHandler(async (req, res) => {
  await query('DELETE FROM subjects WHERE id = $1 AND user_id = $2', [req.params.id, req.user.id]);
  res.status(204).end();
}));

export default router;
