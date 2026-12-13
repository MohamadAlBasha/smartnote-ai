import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { pool } from '../config/db.js';
import { env } from '../config/env.js';

const dir = path.dirname(fileURLToPath(import.meta.url));

async function main() {
  const raw = await fs.readFile(path.join(dir, 'schema.sql'), 'utf8');
  const sql = raw.replaceAll('{{EMBEDDING_DIM}}', String(env.embeddingDim));
  await pool.query(sql);
  console.log(`Migration complete (embedding dimension = ${env.embeddingDim}).`);
  await pool.end();
}

main().catch((err) => {
  console.error('Migration failed:', err.message);
  process.exit(1);
});
