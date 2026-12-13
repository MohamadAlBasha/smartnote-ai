// Retrieval-augmented generation over a student's own notes.
// Hybrid retrieval = pgvector cosine similarity + Postgres full-text,
// fused with Reciprocal Rank Fusion (RRF).
import { query, toVector } from '../config/db.js';
import { embed, embedOne } from './embeddings.js';
import { complete } from './llm.js';
import { chunkText, detectLanguage } from '../utils/text.js';
import { englishOnly, MATH_RULE, REPLY_RULE } from './language.js';

const STOPWORDS = new Set((
  'a an the is are was were be been of to in on for and or but with what which who whom how why when where ' +
  'does do did can could should would this that these those it its from by as at about into than then explain ' +
  'describe define tell me my notes please في من على إلى الى عن ما ماذا كيف لماذا هل هي هو التي الذي ان أن مع'
).split(' '));

/** (Re)build the chunk index for a note. */
export async function indexNote(note) {
  await query('DELETE FROM note_chunks WHERE note_id = $1', [note.id]);
  const text = [note.title, note.content].filter(Boolean).join('\n\n');
  const chunks = chunkText(text);
  if (!chunks.length) return 0;
  const vectors = await embed(chunks, { inputType: 'document' });

  const values = [];
  const params = [];
  chunks.forEach((content, i) => {
    const b = i * 5;
    values.push(`($${b + 1}, $${b + 2}, $${b + 3}, $${b + 4}, $${b + 5}::vector)`);
    params.push(note.id, note.user_id, i, content, toVector(vectors[i]));
  });
  await query(
    `INSERT INTO note_chunks (note_id, user_id, chunk_index, content, embedding) VALUES ${values.join(',')}`,
    params
  );
  return chunks.length;
}

function keywordQuery(text) {
  const terms = (text.toLowerCase().match(/[\p{L}\p{N}]+/gu) || [])
    .filter((t) => t.length > 1 && !STOPWORDS.has(t));
  return [...new Set(terms)].slice(0, 12).join(' | ');
}

async function semanticSearch(userId, vector, noteId, limit) {
  const { rows } = await query(
    `SELECT c.id, c.note_id, c.chunk_index, c.content, n.title,
            1 - (c.embedding <=> $1::vector) AS similarity
       FROM note_chunks c JOIN notes n ON n.id = c.note_id
      WHERE c.user_id = $2 AND ($3::uuid IS NULL OR c.note_id = $3) AND c.embedding IS NOT NULL
      ORDER BY c.embedding <=> $1::vector
      LIMIT $4`,
    [toVector(vector), userId, noteId, limit]
  );
  return rows;
}

async function keywordSearch(userId, text, noteId, limit) {
  const tsq = keywordQuery(text);
  if (!tsq) return [];
  const { rows } = await query(
    `SELECT c.id, c.note_id, c.chunk_index, c.content, n.title, ts_rank(c.tsv, q) AS rank
       FROM note_chunks c JOIN notes n ON n.id = c.note_id, to_tsquery('simple', $1) q
      WHERE c.user_id = $2 AND ($3::uuid IS NULL OR c.note_id = $3) AND c.tsv @@ q
      ORDER BY rank DESC
      LIMIT $4`,
    [tsq, userId, noteId, limit]
  );
  return rows;
}

/**
 * @param {'semantic'|'keyword'|'hybrid'} mode  (exposed so the modes can be compared in evaluation)
 */
export async function retrieve(userId, text, { noteId = null, k = 6, mode = 'hybrid' } = {}) {
  const pool = k * 3;
  const [sem, kw] = await Promise.all([
    mode === 'keyword' ? [] : embedOne(text, { inputType: 'query' }).then((v) => semanticSearch(userId, v, noteId, pool)),
    mode === 'semantic' ? [] : keywordSearch(userId, text, noteId, pool),
  ]);

  const RRF_K = 60;
  const fused = new Map();
  const add = (rows, field) => rows.forEach((row, rank) => {
    const entry = fused.get(row.id) || { ...row, score: 0 };
    entry.score += 1 / (RRF_K + rank + 1);
    entry[field] = rank + 1;
    fused.set(row.id, entry);
  });
  add(sem, 'semanticRank');
  add(kw, 'keywordRank');

  return [...fused.values()].sort((a, b) => b.score - a.score).slice(0, k);
}

const SYSTEM = `You are SmartNote, a study assistant that answers questions using ONLY the student's notes provided as numbered sources.
Rules:
- Base every statement on the sources. Cite them inline like [S1] or [S2][S3].
- If the sources do not contain the answer, say clearly that it is not in their notes, then (optionally) give a one-line hint labelled "Outside your notes:".
- Notes may contain OCR mistakes; interpret obvious typos sensibly but do not invent content.
- ${REPLY_RULE}
- ${MATH_RULE}
- Be clear and concise, like a good tutor.`;

export async function answerQuestion({ userId, question, noteId = null, history = [] }) {
  const chunks = await retrieve(userId, question, { noteId, k: 6 });
  const sources = chunks.map((c, i) => ({
    id: `S${i + 1}`,
    noteId: c.note_id,
    chunkId: c.id,
    title: c.title,
    snippet: c.content.slice(0, 280),
    score: Number(c.score.toFixed(4)),
  }));

  if (!chunks.length) {
    const ar = !englishOnly && detectLanguage(question) === 'ar';
    return {
      answer: ar
        ? 'لم أجد معلومات عن هذا في ملاحظاتك. حاول رفع ملاحظات حول هذا الموضوع.'
        : "I couldn't find anything about this in your notes. Try uploading notes on this topic first.",
      sources: [],
    };
  }

  const context = chunks.map((c, i) => `[S${i + 1}] (from "${c.title}")\n${c.content}`).join('\n\n');
  const recent = history.slice(-6).map((m) => ({ role: m.role, content: m.content }));
  while (recent[0]?.role === 'assistant') recent.shift(); // conversation must start with the user

  const answer = await complete({
    system: SYSTEM,
    maxTokens: 1200,
    messages: [
      ...recent,
      { role: 'user', content: `SOURCES:\n${context}\n\nQUESTION: ${question}` },
    ],
  });
  return { answer: answer.trim(), sources };
}
