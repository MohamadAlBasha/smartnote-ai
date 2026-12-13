// Evaluation tools that turn the app into a measurable research system.
import { completeJson } from './llm.js';
import { ocrImage, OCR_PROVIDERS } from './ocr.js';
import { cer, wer, rougeL, truncate } from '../utils/text.js';

/** Run several OCR providers on the same image and score each against ground truth. */
export async function compareOcr(buffer, groundTruth, { providers = OCR_PROVIDERS, languageHint } = {}) {
  const results = [];
  for (const provider of providers) {
    try {
      const r = await ocrImage(buffer, { provider, languageHint });
      results.push({
        provider,
        text: r.text,
        cer: cer(groundTruth, r.text),
        wer: wer(groundTruth, r.text),
        latencyMs: r.ms,
        confidence: r.confidence,
      });
    } catch (err) {
      results.push({ provider, error: err.message });
    }
  }
  return results;
}

/**
 * Summary quality:
 *  - ROUGE-L against a human reference summary (if provided)
 *  - Faithfulness: share of summary claims supported by the notes (LLM judge)
 *  - Coverage: share of the notes' key points that appear in the summary (LLM judge)
 */
export async function evaluateSummary(sourceText, summary, referenceSummary) {
  const judge = await completeJson({
    maxTokens: 2500,
    system: `You are a strict evaluator of study-note summaries.
Return {"claims":[{"claim": string, "supported": boolean}], "keyPoints":[{"point": string, "covered": boolean}]}.
- claims: split the SUMMARY into atomic factual claims; supported=true only if the SOURCE states or directly implies it.
- keyPoints: list the 5-10 most important points of the SOURCE; covered=true if the SUMMARY conveys it.`,
    messages: [{ role: 'user', content: `SOURCE:\n${truncate(sourceText, 12000)}\n\nSUMMARY:\n${summary}` }],
  });

  const claims = judge.claims || [];
  const keyPoints = judge.keyPoints || [];
  return {
    rougeL: referenceSummary ? rougeL(referenceSummary, summary).f1 : null,
    faithfulness: claims.length ? claims.filter((c) => c.supported).length / claims.length : null,
    coverage: keyPoints.length ? keyPoints.filter((k) => k.covered).length / keyPoints.length : null,
    details: { claims, keyPoints },
  };
}

/**
 * Quiz quality: an independent LLM pass answers each question using only the notes.
 * If it agrees with the answer key, the question is unambiguous and answerable.
 */
export async function evaluateQuiz(sourceText, questions) {
  const judged = await completeJson({
    maxTokens: 300 + questions.length * 120,
    system: `Answer each multiple-choice question using ONLY the SOURCE.
Return {"answers":[{"index": number, "choice": 0-3 or -1 if not answerable from the source, "ambiguous": boolean}]}.`,
    messages: [{
      role: 'user',
      content: `SOURCE:\n${truncate(sourceText, 12000)}\n\nQUESTIONS:\n${questions
        .map((q, i) => `${i}. ${q.question}\n${q.options.map((o, j) => `   ${j}) ${o}`).join('\n')}`)
        .join('\n')}`,
    }],
  });

  const answers = judged.answers || [];
  const perQuestion = questions.map((q, i) => {
    const a = answers.find((x) => Number(x.index) === i) || {};
    return {
      question: q.question,
      keyAgreement: Number(a.choice) === q.answerIndex,
      answerable: Number(a.choice) !== -1,
      ambiguous: Boolean(a.ambiguous),
      grounded: q.grounded,
    };
  });
  const rate = (f) => (perQuestion.length ? perQuestion.filter(f).length / perQuestion.length : 0);
  return {
    keyAgreementRate: rate((q) => q.keyAgreement),
    answerableRate: rate((q) => q.answerable),
    ambiguityRate: rate((q) => q.ambiguous),
    groundedRate: rate((q) => q.grounded),
    perQuestion,
  };
}
