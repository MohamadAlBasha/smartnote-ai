// Which language the AI writes in (summaries, quizzes, chat answers, titles).
// OUTPUT_LANGUAGE=english (default) -> always English, even for Arabic notes.
// OUTPUT_LANGUAGE=auto             -> match the notes / the student's question.
// Handwriting transcription is never translated: it always copies the page exactly.
import { env } from '../config/env.js';

export const englishOnly = env.outputLanguage !== 'auto';

/** Rule for text generated from notes. */
export const WRITE_RULE = englishOnly
  ? 'Always write in English, even if the notes are in Arabic or another language (translate the content).'
  : 'Write in the same language as the notes (Arabic notes -> Arabic output).';

/** Rule for chat replies. */
export const REPLY_RULE = englishOnly
  ? 'Always reply in English, even if the question or the notes are in Arabic.'
  : 'Reply in the language the student used for the question.';

/** Plain-text maths: the app does not render LaTeX. */
export const MATH_RULE = 'Write formulas and numbers in plain text (for example: 28 x 28, y = mx + b, x^2). Never use LaTeX, backslashes or $ signs.';
