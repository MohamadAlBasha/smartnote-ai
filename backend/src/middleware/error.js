import { ZodError } from 'zod';
import { HttpError } from '../utils/errors.js';

// eslint-disable-next-line no-unused-vars
export function errorHandler(err, req, res, next) {
  if (err instanceof ZodError) {
    return res.status(400).json({ error: err.errors.map((e) => `${e.path.join('.')}: ${e.message}`).join('; ') });
  }
  if (err.code === 'LIMIT_FILE_SIZE') return res.status(400).json({ error: 'Each file must be under 15 MB.' });
  if (err.code === '22P02') return res.status(400).json({ error: 'Invalid id.' }); // bad uuid
  // AI provider busy or rate-limited: tell the student plainly instead of showing a raw status code.
  if (!(err instanceof HttpError) && [429, 500, 502, 503, 504].includes(err.status) && /status code|overloaded|unavailable|quota|rate/i.test(err.message || '')) {
    console.error('[AI provider]', err.status, err.message);
    return res.status(503).json({
      error: err.status === 429
        ? 'The AI service limit was reached. Wait a minute and try again.'
        : 'The AI service is busy right now. Wait a moment and try again.',
    });
  }
  const status = err.status || 500;
  if (status >= 500) console.error(err);
  res.status(status).json({ error: status >= 500 && !err.status ? 'Something went wrong on the server.' : err.message });
}
