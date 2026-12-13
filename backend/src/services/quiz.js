// AI multiple-choice quiz generation with automatic quality checks.
import { completeJson } from './llm.js';
import { isGrounded, truncate } from '../utils/text.js';
import { MATH_RULE, WRITE_RULE } from './language.js';

const DIFFICULTY = {
  easy: 'recall of definitions and facts stated directly in the notes',
  medium: 'understanding: explain, compare or classify ideas from the notes',
  hard: 'application and analysis: apply concepts from the notes to a new situation',
};

function shuffle(arr) {
  const a = [...arr];
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

export async function generateQuiz(text, { numQuestions = 5, difficulty = 'medium' } = {}) {
  const n = Math.min(Math.max(Number(numQuestions) || 5, 1), 20);
  const level = DIFFICULTY[difficulty] ? difficulty : 'medium';

  const result = await completeJson({
    maxTokens: 300 + n * 350,
    system: `You write multiple-choice exam questions from a student's notes.
Return {"questions":[{"question": string, "options": [4 strings], "answerIndex": 0-3, "explanation": string, "sourceQuote": string}]}.
Rules:
- Every question must be answerable from the notes alone.
- Exactly 4 options, one correct, three plausible distractors of similar length.
- No "all of the above" / "none of the above".
- sourceQuote: copy the exact sentence from the notes that supports the answer.
- explanation: 1-2 sentences on why the answer is correct.
- ${WRITE_RULE}
- ${MATH_RULE}
- sourceQuote stays exactly as written in the notes (do not translate it).
- Target level: ${DIFFICULTY[level]}.`,
    messages: [{ role: 'user', content: `Write ${n} questions.\n\nNOTES:\n${truncate(text, 14000)}` }],
  });

  const raw = Array.isArray(result) ? result : result.questions || [];
  const seen = new Set();
  const questions = [];
  for (const q of raw) {
    const options = Array.isArray(q.options) ? q.options.map(String) : [];
    const answerIndex = Number(q.answerIndex);
    const key = String(q.question || '').toLowerCase().trim();
    if (!key || seen.has(key) || options.length !== 4 || !(answerIndex >= 0 && answerIndex < 4)) continue;
    if (new Set(options).size !== 4) continue;
    seen.add(key);

    // LLMs over-place correct answers in B/C; shuffle and remap.
    const correct = options[answerIndex];
    const shuffled = shuffle(options);
    questions.push({
      question: String(q.question).trim(),
      options: shuffled,
      answerIndex: shuffled.indexOf(correct),
      explanation: String(q.explanation || ''),
      sourceQuote: String(q.sourceQuote || ''),
      grounded: isGrounded(q.sourceQuote, text),
    });
  }

  const quality = {
    requested: n,
    valid: questions.length,
    validRate: raw.length ? questions.length / raw.length : 0,
    groundedRate: questions.length ? questions.filter((q) => q.grounded).length / questions.length : 0,
  };
  return { questions, quality, difficulty: level };
}

/** Grade an attempt. answers: number[] (selected option per question, -1 for skipped). */
export function gradeQuiz(questions, answers) {
  let score = 0;
  const results = questions.map((q, i) => {
    const correct = answers[i] === q.answerIndex;
    if (correct) score++;
    return { selected: answers[i], correct, answerIndex: q.answerIndex, explanation: q.explanation };
  });
  return { score, total: questions.length, results };
}
