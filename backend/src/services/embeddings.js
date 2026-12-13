// Embedding providers. All return L2-normalised vectors of length EMBEDDING_DIM.
import { env } from '../config/env.js';
import { HttpError } from '../utils/errors.js';
import { openai } from './llm.js';

const BATCH = 64;

function normalize(vec) {
  const norm = Math.sqrt(vec.reduce((s, v) => s + v * v, 0)) || 1;
  return vec.map((v) => v / norm);
}

async function openaiEmbed(texts) {
  const out = [];
  const supportsDims = env.embeddingModel.startsWith('text-embedding-3');
  for (let i = 0; i < texts.length; i += BATCH) {
    const res = await openai().embeddings.create({
      model: env.embeddingModel,
      input: texts.slice(i, i + BATCH),
      ...(supportsDims ? { dimensions: env.embeddingDim } : {}),
    });
    out.push(...res.data.map((d) => d.embedding));
  }
  return out;
}

async function voyageEmbed(texts, inputType) {
  if (!env.voyageKey) throw new HttpError(503, 'VOYAGE_API_KEY is not configured.');
  const out = [];
  for (let i = 0; i < texts.length; i += BATCH) {
    const res = await fetch('https://api.voyageai.com/v1/embeddings', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${env.voyageKey}` },
      body: JSON.stringify({ model: env.embeddingModel, input: texts.slice(i, i + BATCH), input_type: inputType }),
    });
    if (!res.ok) throw new Error(`Voyage embeddings failed: ${res.status} ${await res.text()}`);
    const json = await res.json();
    out.push(...json.data.map((d) => d.embedding));
  }
  return out;
}

/**
 * Offline baseline: feature-hashed bag of words + character trigrams.
 * No API key required. Useful for development and as an evaluation baseline
 * against neural embeddings in the report.
 */
function fnv1a(str) {
  let h = 0x811c9dc5;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 0x01000193);
  }
  return h >>> 0;
}

function hashEmbed(texts) {
  const dim = env.embeddingDim;
  return texts.map((text) => {
    const vec = new Array(dim).fill(0);
    const words = text.toLowerCase().normalize('NFC').match(/[\p{L}\p{N}]+/gu) || [];
    for (const w of words) {
      const features = [w];
      const padded = `#${w}#`;
      for (let i = 0; i < padded.length - 2; i++) features.push(padded.slice(i, i + 3));
      for (const f of features) {
        const h = fnv1a(f);
        vec[h % dim] += (h & 1 ? 1 : -1) * (f === w ? 2 : 1);
      }
    }
    return vec;
  });
}

/** @param {string[]} texts @param {{inputType?: 'document'|'query'}} opts */
export async function embed(texts, { inputType = 'document' } = {}) {
  if (!texts.length) return [];
  let vectors;
  switch (env.embeddingProvider) {
    case 'openai': vectors = await openaiEmbed(texts); break;
    case 'voyage': vectors = await voyageEmbed(texts, inputType); break;
    case 'hash': vectors = hashEmbed(texts); break;
    default: throw new Error(`Unknown EMBEDDING_PROVIDER: ${env.embeddingProvider}`);
  }
  if (vectors[0]?.length !== env.embeddingDim) {
    throw new Error(
      `Embedding size ${vectors[0]?.length} != EMBEDDING_DIM ${env.embeddingDim}. ` +
      'Update EMBEDDING_DIM and re-run the migration on a fresh database.'
    );
  }
  return vectors.map(normalize);
}

export const embedOne = async (text, opts) => (await embed([text], opts))[0];
