// Provider-agnostic LLM layer. Switch with LLM_PROVIDER=anthropic|openai|gemini.
// Gemini is reached through Google's OpenAI-compatible endpoint, so it shares the OpenAI code path.
import Anthropic from '@anthropic-ai/sdk';
import OpenAI from 'openai';
import { env } from '../config/env.js';
import { HttpError } from '../utils/errors.js';
import { parseJsonLoose } from '../utils/text.js';

let anthropicClient;
let openaiClient;
let geminiClient;

const GEMINI_BASE_URL = 'https://generativelanguage.googleapis.com/v1beta/openai/';

function anthropic() {
  if (!env.anthropicKey) throw new HttpError(503, 'ANTHROPIC_API_KEY is not configured on the server.');
  return (anthropicClient ??= new Anthropic({ apiKey: env.anthropicKey }));
}

export function openai() {
  if (!env.openaiKey) throw new HttpError(503, 'OPENAI_API_KEY is not configured on the server.');
  return (openaiClient ??= new OpenAI({ apiKey: env.openaiKey }));
}

function gemini() {
  if (!env.geminiKey) throw new HttpError(503, 'GEMINI_API_KEY is not configured on the server.');
  // The free tier is sometimes busy (503) or briefly rate-limited (429): retry with growing waits.
  return (geminiClient ??= new OpenAI({ apiKey: env.geminiKey, baseURL: GEMINI_BASE_URL, maxRetries: 4 }));
}

/** Errors that mean "the AI service is busy, try later" rather than "your request is wrong". */
const isBusy = (err) => [429, 500, 502, 503, 504].includes(err?.status);

/** Models to try in order: the main one, then a lighter fallback when Google is overloaded. */
const geminiModels = () => [...new Set([env.geminiModel, env.geminiFallbackModel].filter(Boolean))];

/** Chat completion that falls back to the lighter Gemini model when the main one is busy. */
async function createChat(client, params) {
  if (env.llmProvider !== 'gemini') return client.chat.completions.create(params);
  let lastError;
  for (const model of geminiModels()) {
    try {
      return await client.chat.completions.create({ ...params, model });
    } catch (err) {
      lastError = err;
      if (!isBusy(err)) throw err;
      console.warn(`[gemini] ${model} is busy (${err.status}); trying the next model`);
    }
  }
  throw lastError;
}

const usesOpenAiApi = () => env.llmProvider === 'openai' || env.llmProvider === 'gemini';

/** Client, model and token setting for OpenAI-style providers. */
function chatTarget(maxTokens) {
  if (env.llmProvider === 'gemini') {
    // Gemini counts its internal "thinking" against the output limit, so a tight
    // max_tokens can cut answers short. Leave the limit to Gemini's default.
    return { client: gemini(), model: env.geminiModel, limit: {} };
  }
  return { client: openai(), model: env.openaiModel, limit: { max_tokens: maxTokens } };
}

/**
 * Plain text completion.
 * messages: [{ role: 'user'|'assistant', content: string | contentBlocks }]
 */
export async function complete({ system, messages, maxTokens = 2000 }) {
  if (usesOpenAiApi()) {
    const { client, model, limit } = chatTarget(maxTokens);
    const res = await createChat(client, {
      model,
      ...limit,
      messages: [{ role: 'system', content: system }, ...messages],
    });
    return res.choices[0]?.message?.content ?? '';
  }

  const res = await anthropic().messages.create({
    model: env.anthropicModel,
    max_tokens: maxTokens,
    system,
    messages,
  });
  return res.content.filter((b) => b.type === 'text').map((b) => b.text).join('');
}

/** Completion that must return JSON. Retries once with the parse error if needed. */
export async function completeJson({ system, messages, maxTokens = 2000 }) {
  const jsonSystem = `${system}\n\nRespond with valid JSON only. No markdown fences, no commentary.`;
  const first = await complete({ system: jsonSystem, messages, maxTokens });
  try {
    return parseJsonLoose(first);
  } catch (err) {
    const retry = await complete({
      system: jsonSystem,
      maxTokens,
      messages: [
        ...messages,
        { role: 'assistant', content: first },
        { role: 'user', content: `That was not valid JSON (${err.message}). Return only the corrected JSON.` },
      ],
    });
    return parseJsonLoose(retry);
  }
}

const OCR_PROMPT = (languageHint) => `You are a handwriting transcription engine for student notes.
Transcribe ALL text in this page exactly as written.
Rules:
- Preserve line breaks, bullet points, numbering and headings.
- Write maths in plain text (e.g. x^2 + 3x = 0) and keep arrows as -> .
- Do NOT correct spelling, summarise, translate or add explanations.
- If a word is unreadable write [illegible].
- ${languageHint === 'ar' ? 'The page is mostly Arabic; keep Arabic in Arabic script.' : languageHint === 'en' ? 'The page is mostly English.' : 'The page may mix English and Arabic; keep each in its original script.'}
Output only the transcription.`;

/** Vision-LLM OCR. Accepts images (jpeg/png/webp/gif) and, with Anthropic, PDFs. */
export async function transcribeWithVision({ buffer, mime, languageHint }) {
  const data = buffer.toString('base64');
  const prompt = OCR_PROMPT(languageHint);

  // Gemini reads PDFs directly through its native API (the OpenAI-compatible one takes images only).
  if (env.llmProvider === 'gemini' && mime === 'application/pdf') {
    return geminiNative({ data, mime, prompt });
  }

  if (usesOpenAiApi()) {
    if (mime === 'application/pdf') {
      throw new HttpError(400, 'Scanned PDFs need LLM_PROVIDER=gemini or anthropic. Upload photos of the pages instead.');
    }
    const { client, model, limit } = chatTarget(4000);
    const image = env.llmProvider === 'gemini'
      ? { url: `data:${mime};base64,${data}` }
      : { url: `data:${mime};base64,${data}`, detail: 'high' };
    const res = await createChat(client, {
      model,
      ...limit,
      messages: [{
        role: 'user',
        content: [
          { type: 'image_url', image_url: image },
          { type: 'text', text: prompt },
        ],
      }],
    });
    return res.choices[0]?.message?.content?.trim() ?? '';
  }

  const block = mime === 'application/pdf'
    ? { type: 'document', source: { type: 'base64', media_type: 'application/pdf', data } }
    : { type: 'image', source: { type: 'base64', media_type: mime, data } };

  const res = await anthropic().messages.create({
    model: env.anthropicModel,
    max_tokens: 4000,
    messages: [{ role: 'user', content: [block, { type: 'text', text: prompt }] }],
  });
  return res.content.filter((b) => b.type === 'text').map((b) => b.text).join('').trim();
}

/** Gemini's own generateContent endpoint, used for PDF documents. */
async function geminiNative({ data, mime, prompt }) {
  if (!env.geminiKey) throw new HttpError(503, 'GEMINI_API_KEY is not configured on the server.');
  const body = JSON.stringify({
    contents: [{ parts: [{ inline_data: { mime_type: mime, data } }, { text: prompt }] }],
  });
  let lastError;
  for (const model of geminiModels()) {
    for (let attempt = 0; attempt < 3; attempt++) {
      const res = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'x-goog-api-key': env.geminiKey },
        body,
      });
      const json = await res.json().catch(() => ({}));
      if (res.ok) {
        const parts = json.candidates?.[0]?.content?.parts || [];
        return parts.map((p) => p.text || '').join('').trim();
      }
      lastError = Object.assign(new Error(`Gemini could not read the PDF: ${json.error?.message || res.status}`), { status: res.status });
      if (!isBusy(lastError)) throw lastError;
      await new Promise((r) => setTimeout(r, 2000 * 2 ** attempt)); // 2 s, 4 s, 8 s
    }
  }
  throw lastError;
}
