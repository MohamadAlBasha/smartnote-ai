// Smart organisation: classify a note into subject / topic / tags with the LLM,
// reusing the student's existing subjects where possible.
import { query } from '../config/db.js';
import { completeJson } from './llm.js';
import { truncate } from '../utils/text.js';
import { englishOnly } from './language.js';

const PALETTE = ['#3B5BDB', '#0CA678', '#E8590C', '#AE3EC9', '#1098AD', '#D6336C', '#5C940D', '#F08C00'];

export async function classifyNote(userId, text) {
  const { rows } = await query('SELECT name FROM subjects WHERE user_id = $1 ORDER BY name', [userId]);
  const existing = rows.map((r) => r.name);

  const result = await completeJson({
    maxTokens: 400,
    system: `You organise university students' study notes.
Given a note, return {"title": string, "subject": string, "topic": string, "tags": string[]}.
- title: short descriptive title (max 8 words) ${englishOnly ? 'in English' : "in the note's language"}.
- subject: the academic subject (e.g. "Biology", "Calculus", "Data Structures"). If one of the EXISTING subjects fits, return it exactly as written.
- topic: the specific topic inside the subject (e.g. "Cell respiration").
- tags: 3-6 lowercase keywords.`,
    messages: [{
      role: 'user',
      content: `EXISTING subjects: ${existing.length ? existing.join(', ') : '(none yet)'}\n\nNOTE:\n${truncate(text, 6000)}`,
    }],
  });

  return {
    title: String(result.title || '').slice(0, 120) || null,
    subject: String(result.subject || '').trim().slice(0, 60) || null,
    topic: String(result.topic || '').trim().slice(0, 120) || null,
    tags: Array.isArray(result.tags) ? result.tags.map(String).slice(0, 8) : [],
  };
}

/** Find a subject case-insensitively, or create it with the next palette colour. */
export async function upsertSubject(userId, name, db = { query }) {
  if (!name) return null;
  const found = await db.query('SELECT id FROM subjects WHERE user_id = $1 AND lower(name) = lower($2)', [userId, name]);
  if (found.rows[0]) return found.rows[0].id;
  const count = await db.query('SELECT count(*)::int AS n FROM subjects WHERE user_id = $1', [userId]);
  const color = PALETTE[count.rows[0].n % PALETTE.length];
  const { rows } = await db.query(
    `INSERT INTO subjects (user_id, name, color) VALUES ($1, $2, $3)
     ON CONFLICT (user_id, name) DO UPDATE SET name = EXCLUDED.name RETURNING id`,
    [userId, name, color]
  );
  return rows[0].id;
}
