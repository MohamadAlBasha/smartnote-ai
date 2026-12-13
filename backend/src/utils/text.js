// Text helpers shared by OCR, RAG and evaluation. Arabic-aware.

const ARABIC_RE = /[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF]/g;
const LATIN_RE = /[A-Za-z]/g;
const TASHKEEL_RE = /[\u064B-\u0652\u0670\u0640]/g; // harakat + tatweel

/**
 * Removes characters PostgreSQL cannot store (the NUL byte 0x00) and other invisible
 * control characters that some PDFs and Word files contain. Keeps tabs and line breaks.
 */
export function cleanText(text = '') {
  return String(text ?? '')
    .replace(/\u0000/g, '')
    .replace(/[\u0001-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, '')
    .replace(/\r\n?/g, '\n');
}

/** Returns 'ar', 'en', 'mixed' or null based on script ratio. */
export function detectLanguage(text = '') {
  const ar = (text.match(ARABIC_RE) || []).length;
  const en = (text.match(LATIN_RE) || []).length;
  const total = ar + en;
  if (total === 0) return null;
  const ratio = ar / total;
  if (ratio > 0.8) return 'ar';
  if (ratio < 0.2) return 'en';
  return 'mixed';
}

/**
 * Normalisation used before computing CER/WER so that metrics measure
 * recognition errors rather than formatting differences.
 */
export function normalizeForEval(text = '', { lowercase = true, stripArabicDiacritics = true } = {}) {
  let t = text.normalize('NFC');
  if (stripArabicDiacritics) {
    t = t
      .replace(TASHKEEL_RE, '')
      .replace(/[إأآا]/g, 'ا')
      .replace(/ى/g, 'ي')
      .replace(/ة/g, 'ه');
  }
  if (lowercase) t = t.toLowerCase();
  return t.replace(/\s+/g, ' ').trim();
}

/** Generic Levenshtein distance over arrays (chars or words), O(n*m) time, O(m) memory. */
export function levenshtein(a, b) {
  if (a.length === 0) return b.length;
  if (b.length === 0) return a.length;
  let prev = Array.from({ length: b.length + 1 }, (_, i) => i);
  let curr = new Array(b.length + 1);
  for (let i = 1; i <= a.length; i++) {
    curr[0] = i;
    for (let j = 1; j <= b.length; j++) {
      const cost = a[i - 1] === b[j - 1] ? 0 : 1;
      curr[j] = Math.min(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost);
    }
    [prev, curr] = [curr, prev];
  }
  return prev[b.length];
}

/** Character Error Rate = edit distance / reference length. */
export function cer(reference, hypothesis, opts) {
  const r = [...normalizeForEval(reference, opts)];
  const h = [...normalizeForEval(hypothesis, opts)];
  if (r.length === 0) return h.length === 0 ? 0 : 1;
  return levenshtein(r, h) / r.length;
}

/** Word Error Rate = word-level edit distance / reference word count. */
export function wer(reference, hypothesis, opts) {
  const r = normalizeForEval(reference, opts).split(' ').filter(Boolean);
  const h = normalizeForEval(hypothesis, opts).split(' ').filter(Boolean);
  if (r.length === 0) return h.length === 0 ? 0 : 1;
  return levenshtein(r, h) / r.length;
}

function lcsLength(a, b) {
  const dp = new Array(b.length + 1).fill(0);
  for (let i = 1; i <= a.length; i++) {
    let prevDiag = 0;
    for (let j = 1; j <= b.length; j++) {
      const temp = dp[j];
      dp[j] = a[i - 1] === b[j - 1] ? prevDiag + 1 : Math.max(dp[j], dp[j - 1]);
      prevDiag = temp;
    }
  }
  return dp[b.length];
}

/** ROUGE-L F1 between a reference summary and a candidate summary. */
export function rougeL(reference, candidate) {
  const r = normalizeForEval(reference).split(' ').filter(Boolean);
  const c = normalizeForEval(candidate).split(' ').filter(Boolean);
  if (!r.length || !c.length) return { precision: 0, recall: 0, f1: 0 };
  const lcs = lcsLength(r, c);
  const precision = lcs / c.length;
  const recall = lcs / r.length;
  const f1 = precision + recall === 0 ? 0 : (2 * precision * recall) / (precision + recall);
  return { precision, recall, f1 };
}

/**
 * Split text into overlapping chunks on sentence boundaries.
 * Handles Latin and Arabic sentence punctuation.
 */
export function chunkText(text = '', { maxChars = 900, overlapChars = 150 } = {}) {
  const clean = text.replace(/\r/g, '').trim();
  if (!clean) return [];
  const sentences = clean
    .split(/(?<=[.!?؟۔])\s+|\n{2,}/u)
    .map((s) => s.trim())
    .filter(Boolean);

  const chunks = [];
  let current = '';
  for (const sentence of sentences) {
    // Very long "sentences" (e.g. OCR output without punctuation) are hard-split.
    const pieces = sentence.length > maxChars
      ? sentence.match(new RegExp(`.{1,${maxChars}}(\\s|$)`, 'gsu')) || [sentence]
      : [sentence];
    for (const piece of pieces) {
      if ((current + ' ' + piece).trim().length > maxChars && current) {
        chunks.push(current.trim());
        current = current.slice(-overlapChars) + ' ' + piece;
      } else {
        current = (current + ' ' + piece).trim();
      }
    }
  }
  if (current.trim()) chunks.push(current.trim());
  return chunks;
}

/** Extract the first JSON object/array from an LLM response (tolerates ```json fences). */
export function parseJsonLoose(text) {
  const cleaned = text.replace(/```(?:json)?/gi, '').trim();
  try {
    return JSON.parse(cleaned);
  } catch {
    const start = cleaned.search(/[[{]/);
    if (start === -1) throw new Error('No JSON found in model output');
    const open = cleaned[start];
    const close = open === '{' ? '}' : ']';
    const end = cleaned.lastIndexOf(close);
    return JSON.parse(cleaned.slice(start, end + 1));
  }
}

/** Fuzzy check: does `quote` (roughly) appear in `source`? Used for quiz grounding. */
export function isGrounded(quote, source, threshold = 0.75) {
  if (!quote) return false;
  const q = normalizeForEval(quote).split(' ').filter((w) => w.length > 2);
  if (!q.length) return false;
  const s = new Set(normalizeForEval(source).split(' '));
  const hits = q.filter((w) => s.has(w)).length;
  return hits / q.length >= threshold;
}

export function truncate(text = '', max = 12000) {
  return text.length <= max ? text : text.slice(0, max) + '\n[...truncated]';
}
