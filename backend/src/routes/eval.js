// Research endpoints used by the Evaluation page and for the project report.
import { Router } from 'express';
import { z } from 'zod';
import { query } from '../config/db.js';
import { upload } from '../middleware/upload.js';
import { compareOcr, evaluateSummary } from '../services/evaluation.js';
import { OCR_PROVIDERS } from '../services/ocr.js';
import { cer, wer } from '../utils/text.js';
import { asyncHandler, HttpError } from '../utils/errors.js';

const router = Router();

const metaSchema = z.object({
  groundTruth: z.string().trim().min(1, 'Type the exact text on the page as ground truth'),
  writingStyle: z.string().trim().max(40).optional(),
  language: z.enum(['en', 'ar']).optional(),
});

// Upload one image + its true text; run every selected OCR provider on it.
router.post('/ocr/compare', upload.single('file'), asyncHandler(async (req, res) => {
  if (!req.file || req.file.mimetype === 'application/pdf') throw new HttpError(400, 'Upload one photo of handwriting.');
  const meta = metaSchema.parse(req.body);
  const providers = String(req.body.providers || OCR_PROVIDERS.join(','))
    .split(',').map((p) => p.trim()).filter((p) => OCR_PROVIDERS.includes(p));
  if (!providers.length) throw new HttpError(400, 'Choose at least one OCR engine.');

  const results = await compareOcr(req.file.buffer, meta.groundTruth, { providers, languageHint: meta.language });
  for (const r of results.filter((x) => !x.error)) {
    await query(
      `INSERT INTO ocr_evaluations (user_id, provider, writing_style, language, cer, wer, latency_ms)
       VALUES ($1, $2, $3, $4, $5, $6, $7)`,
      [req.user.id, r.provider, meta.writingStyle || null, meta.language || null, r.cer, r.wer, r.latencyMs]
    );
  }
  res.json({ results });
}));

// Score an existing note's OCR output against a corrected transcription.
router.post('/ocr/note/:id', asyncHandler(async (req, res) => {
  const meta = metaSchema.parse(req.body);
  const { rows } = await query('SELECT * FROM notes WHERE id = $1 AND user_id = $2', [req.params.id, req.user.id]);
  const note = rows[0];
  if (!note?.raw_text) throw new HttpError(404, 'Note has no OCR output to evaluate.');
  const result = { provider: note.ocr_provider, cer: cer(meta.groundTruth, note.raw_text), wer: wer(meta.groundTruth, note.raw_text) };
  await query(
    `INSERT INTO ocr_evaluations (user_id, note_id, provider, writing_style, language, cer, wer, latency_ms)
     VALUES ($1, $2, $3, $4, $5, $6, $7, $8)`,
    [req.user.id, note.id, result.provider, meta.writingStyle || null, meta.language || note.language, result.cer, result.wer, note.ocr_ms]
  );
  res.json(result);
}));

// Aggregated accuracy by engine x writing style x language
router.get('/ocr/stats', asyncHandler(async (req, res) => {
  const { rows } = await query(
    `SELECT provider, coalesce(writing_style, 'unspecified') AS writing_style, coalesce(language, '?') AS language,
            count(*)::int AS samples,
            round(avg(cer)::numeric, 4) AS avg_cer, round(avg(wer)::numeric, 4) AS avg_wer,
            round(avg(latency_ms))::int AS avg_latency_ms
       FROM ocr_evaluations WHERE user_id = $1
      GROUP BY 1, 2, 3 ORDER BY 1, 2, 3`,
    [req.user.id]
  );
  res.json({ stats: rows });
}));

router.post('/summary/:noteId', asyncHandler(async (req, res) => {
  const { referenceSummary } = z.object({ referenceSummary: z.string().optional() }).parse(req.body || {});
  const { rows } = await query('SELECT * FROM notes WHERE id = $1 AND user_id = $2', [req.params.noteId, req.user.id]);
  const note = rows[0];
  if (!note?.summary) throw new HttpError(400, 'Generate a summary for this note first.');
  const report = await evaluateSummary(note.content, note.summary, referenceSummary);
  await query(
    `INSERT INTO summary_evaluations (user_id, note_id, rouge_l, faithfulness, coverage, details)
     VALUES ($1, $2, $3, $4, $5, $6)`,
    [req.user.id, note.id, report.rougeL, report.faithfulness, report.coverage, report.details]
  );
  res.json(report);
}));

router.get('/summary/stats', asyncHandler(async (req, res) => {
  const { rows } = await query(
    `SELECT count(*)::int AS samples, round(avg(rouge_l)::numeric, 4) AS avg_rouge_l,
            round(avg(faithfulness)::numeric, 4) AS avg_faithfulness, round(avg(coverage)::numeric, 4) AS avg_coverage
       FROM summary_evaluations WHERE user_id = $1`,
    [req.user.id]
  );
  res.json({ stats: rows[0] });
}));

router.get('/quiz/stats', asyncHandler(async (req, res) => {
  const { rows } = await query(
    `SELECT difficulty, count(*)::int AS quizzes,
            round(avg((quality->>'groundedRate')::numeric), 4) AS avg_grounded,
            round(avg((quality->>'keyAgreementRate')::numeric), 4) AS avg_key_agreement,
            round(avg((quality->>'ambiguityRate')::numeric), 4) AS avg_ambiguity
       FROM quizzes WHERE user_id = $1 GROUP BY difficulty ORDER BY difficulty`,
    [req.user.id]
  );
  res.json({ stats: rows });
}));

export default router;
