import { Router } from 'express';
import { z } from 'zod';
import { query } from '../config/db.js';
import { generateQuiz, gradeQuiz } from '../services/quiz.js';
import { evaluateQuiz } from '../services/evaluation.js';
import { asyncHandler, HttpError } from '../utils/errors.js';

const router = Router();

// Questions are sent without answers; grading happens on the server.
const publicQuiz = (quiz) => ({
  ...quiz,
  questions: quiz.questions.map(({ question, options }) => ({ question, options })),
});

async function ownedQuiz(id, userId) {
  const { rows } = await query('SELECT * FROM quizzes WHERE id = $1 AND user_id = $2', [id, userId]);
  if (!rows[0]) throw new HttpError(404, 'Quiz not found.');
  return rows[0];
}

const createSchema = z.object({
  numQuestions: z.coerce.number().int().min(1).max(20).default(5),
  difficulty: z.enum(['easy', 'medium', 'hard']).default('medium'),
});

router.post('/notes/:noteId/quizzes', asyncHandler(async (req, res) => {
  const opts = createSchema.parse(req.body || {});
  const { rows } = await query('SELECT content FROM notes WHERE id = $1 AND user_id = $2', [req.params.noteId, req.user.id]);
  if (!rows[0]) throw new HttpError(404, 'Note not found.');
  if (!rows[0].content || rows[0].content.length < 80) throw new HttpError(400, 'This note is too short to make a quiz from.');

  const { questions, quality, difficulty } = await generateQuiz(rows[0].content, opts);
  if (!questions.length) throw new HttpError(502, 'The AI could not write valid questions for this note. Try again.');

  const inserted = await query(
    `INSERT INTO quizzes (note_id, user_id, difficulty, questions, quality) VALUES ($1, $2, $3, $4, $5) RETURNING *`,
    [req.params.noteId, req.user.id, difficulty, JSON.stringify(questions), quality]
  );
  res.status(201).json({ quiz: publicQuiz(inserted.rows[0]) });
}));

router.get('/notes/:noteId/quizzes', asyncHandler(async (req, res) => {
  const { rows } = await query(
    `SELECT q.id, q.difficulty, q.created_at, jsonb_array_length(q.questions) AS question_count, q.quality,
            (SELECT max(score) FROM quiz_attempts a WHERE a.quiz_id = q.id) AS best_score
       FROM quizzes q WHERE q.note_id = $1 AND q.user_id = $2 ORDER BY q.created_at DESC`,
    [req.params.noteId, req.user.id]
  );
  res.json({ quizzes: rows });
}));

router.get('/quizzes/:id', asyncHandler(async (req, res) => {
  res.json({ quiz: publicQuiz(await ownedQuiz(req.params.id, req.user.id)) });
}));

router.post('/quizzes/:id/attempts', asyncHandler(async (req, res) => {
  const { answers } = z.object({ answers: z.array(z.number().int().min(-1).max(3)) }).parse(req.body);
  const quiz = await ownedQuiz(req.params.id, req.user.id);
  if (answers.length !== quiz.questions.length) throw new HttpError(400, 'Answer every question (or skip with -1).');
  const graded = gradeQuiz(quiz.questions, answers);
  await query(
    'INSERT INTO quiz_attempts (quiz_id, user_id, answers, score, total) VALUES ($1, $2, $3, $4, $5)',
    [quiz.id, req.user.id, JSON.stringify(answers), graded.score, graded.total]
  );
  res.json(graded);
}));

// Research: automatic quiz quality evaluation
router.post('/quizzes/:id/evaluate', asyncHandler(async (req, res) => {
  const quiz = await ownedQuiz(req.params.id, req.user.id);
  const { rows } = await query('SELECT content FROM notes WHERE id = $1', [quiz.note_id]);
  const report = await evaluateQuiz(rows[0].content, quiz.questions);
  await query(`UPDATE quizzes SET quality = coalesce(quality, '{}'::jsonb) || $2::jsonb WHERE id = $1`, [
    quiz.id,
    JSON.stringify({ keyAgreementRate: report.keyAgreementRate, answerableRate: report.answerableRate, ambiguityRate: report.ambiguityRate }),
  ]);
  res.json(report);
}));

export default router;
