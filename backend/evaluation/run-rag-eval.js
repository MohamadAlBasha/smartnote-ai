// Retrieval evaluation: Hit@k and MRR for keyword vs semantic vs hybrid retrieval.
// Usage (from /backend):  npm run eval:rag -- --email=student@uni.edu --k=5
// Questions file: evaluation/rag-questions.json
//   [{ "question": "...", "expectedNoteTitle": "Cell respiration" }]
import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { query, pool } from '../src/config/db.js';
import { retrieve } from '../src/services/rag.js';

const dir = path.dirname(fileURLToPath(import.meta.url));
const arg = (name, fallback) => process.argv.find((a) => a.startsWith(`--${name}=`))?.split('=')[1] ?? fallback;

async function main() {
  const email = arg('email');
  const k = Number(arg('k', 5));
  if (!email) throw new Error('Pass --email=<the account whose notes to search>');
  const { rows } = await query('SELECT id FROM users WHERE email = $1', [email]);
  if (!rows[0]) throw new Error(`No user ${email}`);
  const userId = rows[0].id;

  const questions = JSON.parse(await fs.readFile(path.join(dir, arg('file', 'rag-questions.json')), 'utf8'));
  const table = [];

  for (const mode of ['keyword', 'semantic', 'hybrid']) {
    let hits = 0;
    let rrSum = 0;
    for (const q of questions) {
      const chunks = await retrieve(userId, q.question, { k, mode });
      const titles = [...new Set(chunks.map((c) => c.title.toLowerCase()))];
      const rank = titles.indexOf(q.expectedNoteTitle.toLowerCase()) + 1;
      if (rank > 0) { hits++; rrSum += 1 / rank; }
    }
    table.push({ mode, questions: questions.length, [`Hit@${k}`]: (hits / questions.length).toFixed(3), MRR: (rrSum / questions.length).toFixed(3) });
  }
  console.table(table);
  await pool.end();
}

main().catch((err) => { console.error(err.message); process.exit(1); });
