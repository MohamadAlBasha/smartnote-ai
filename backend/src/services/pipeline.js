// The note-processing pipeline:
//   upload -> OCR -> language detection -> classification -> chunk + embed -> summary
// Runs in the background after the upload request returns; the client polls note.status.
import { query } from '../config/db.js';
import { ocrFiles } from './ocr.js';
import { loadFile } from './storage.js';
import { classifyNote, upsertSubject } from './organize.js';
import { indexNote } from './rag.js';
import { summarize } from './summarize.js';
import { detectLanguage } from '../utils/text.js';

const log = (noteId, msg) => console.log(`[pipeline ${noteId.slice(0, 8)}] ${msg}`);

async function getNote(id) {
  const { rows } = await query('SELECT * FROM notes WHERE id = $1', [id]);
  return rows[0];
}

/**
 * @param {string} noteId
 * @param {{files?: {buffer: Buffer, mimetype: string}[], ocrProvider?: string, languageHint?: string,
 *          skipOcr?: boolean, keepSubject?: boolean}} opts
 */
export async function processNote(noteId, opts = {}) {
  try {
    let note = await getNote(noteId);
    if (!note) return;

    // 1. OCR
    if (!opts.skipOcr && note.image_urls.length) {
      const files = opts.files?.length ? opts.files : await Promise.all(note.image_urls.map(loadFile));
      log(noteId, `OCR ${files.length} page(s) with ${opts.ocrProvider || 'default provider'}`);
      const ocr = await ocrFiles(files, { provider: opts.ocrProvider, languageHint: opts.languageHint });
      await query(
        `UPDATE notes SET raw_text = $2, content = $2, ocr_provider = $3, ocr_confidence = $4, ocr_ms = $5,
                          language = $6, updated_at = now()
          WHERE id = $1`,
        [noteId, ocr.text, ocr.provider, ocr.confidence, ocr.ms, detectLanguage(ocr.text)]
      );
      note = await getNote(noteId);
    }

    if (!note.content?.trim()) throw new Error('No text could be read from this note. Try a clearer photo with good lighting.');

    // 2. Smart organisation (non-fatal)
    try {
      const c = await classifyNote(note.user_id, note.content);
      const subjectId = opts.keepSubject && note.subject_id ? note.subject_id : await upsertSubject(note.user_id, c.subject);
      const keepTitle = note.title && note.title !== 'Untitled note';
      await query(
        `UPDATE notes SET title = $2, subject_id = $3, topic = $4, tags = $5, updated_at = now() WHERE id = $1`,
        [noteId, keepTitle ? note.title : c.title || note.title, subjectId, c.topic, c.tags]
      );
      log(noteId, `classified as ${c.subject} / ${c.topic}`);
    } catch (err) {
      log(noteId, `classification skipped: ${err.message}`);
    }

    // 3. Chunk + embed for RAG and semantic search (fatal: chat depends on it)
    note = await getNote(noteId);
    const n = await indexNote(note);
    log(noteId, `indexed ${n} chunk(s)`);

    // 4. Automatic summary (non-fatal)
    try {
      const summary = await summarize(note.content, 'bullets');
      await query(`UPDATE notes SET summary = $2, summary_style = 'bullets' WHERE id = $1`, [noteId, summary]);
    } catch (err) {
      log(noteId, `summary skipped: ${err.message}`);
    }

    await query(`UPDATE notes SET status = 'ready', error = NULL, updated_at = now() WHERE id = $1`, [noteId]);
    log(noteId, 'ready');
  } catch (err) {
    console.error(`[pipeline ${noteId}]`, err);
    await query(`UPDATE notes SET status = 'failed', error = $2, updated_at = now() WHERE id = $1`, [noteId, err.message]);
  }
}

/** Fire-and-forget wrapper. In production, replace with a job queue (e.g. BullMQ). */
export function enqueueProcessing(noteId, opts) {
  setImmediate(() => processNote(noteId, opts));
}

/** Lightweight path after a student edits the text: only rebuild the search index. */
export async function reindexNote(noteId) {
  try {
    const note = await getNote(noteId);
    await indexNote(note);
    await query(`UPDATE notes SET status = 'ready', error = NULL WHERE id = $1`, [noteId]);
  } catch (err) {
    console.error(`[reindex ${noteId}]`, err);
    await query(`UPDATE notes SET status = 'failed', error = $2 WHERE id = $1`, [noteId, err.message]);
  }
}
