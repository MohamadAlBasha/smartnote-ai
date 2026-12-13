// AI summarisation with map-reduce for long notes.
import { complete } from './llm.js';
import { chunkText } from '../utils/text.js';
import { MATH_RULE, WRITE_RULE } from './language.js';

export const SUMMARY_STYLES = {
  brief: 'Write a concise summary of 3-5 sentences capturing the main ideas.',
  bullets: 'Write 5-10 bullet points ("- ") covering the key ideas, definitions and facts.',
  detailed: 'Write a structured study summary with short markdown headings (##) per theme, explaining each concept clearly.',
  exam: 'Write an exam revision sheet: key definitions, formulas, processes (as steps) and likely exam points. Use markdown headings and bullets.',
};

const SYSTEM = `You summarise students' study notes.
Rules:
- Use ONLY information present in the notes. Never add outside facts.
- ${WRITE_RULE}
- ${MATH_RULE}
- If the notes contain OCR noise or [illegible] marks, ignore them rather than guessing.`;

export async function summarize(text, style = 'bullets') {
  const instruction = SUMMARY_STYLES[style] || SUMMARY_STYLES.bullets;

  // Short notes: single pass.
  if (text.length <= 12000) {
    return (await complete({
      system: SYSTEM,
      maxTokens: 1500,
      messages: [{ role: 'user', content: `${instruction}\n\nNOTES:\n${text}` }],
    })).trim();
  }

  // Long notes: summarise sections (map), then combine (reduce).
  const sections = chunkText(text, { maxChars: 8000, overlapChars: 300 });
  const partials = [];
  for (const section of sections) {
    partials.push(await complete({
      system: SYSTEM,
      maxTokens: 700,
      messages: [{ role: 'user', content: `Summarise this section as dense bullet points, keeping every key fact.\n\nSECTION:\n${section}` }],
    }));
  }
  return (await complete({
    system: SYSTEM,
    maxTokens: 1800,
    messages: [{
      role: 'user',
      content: `These are summaries of consecutive sections of one set of notes. ${instruction}\n\nSECTION SUMMARIES:\n${partials.join('\n\n')}`,
    }],
  })).trim();
}
