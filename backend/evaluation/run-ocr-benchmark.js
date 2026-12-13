// Batch OCR benchmark: compares engines across writing styles and languages.
// Usage (from /backend):  npm run eval:ocr -- --providers=llm,google,trocr
// Dataset: evaluation/dataset/manifest.json (see dataset/README.md)
import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { ocrImage, OCR_PROVIDERS } from '../src/services/ocr.js';
import { cer, wer } from '../src/utils/text.js';

const dir = path.dirname(fileURLToPath(import.meta.url));
const arg = (name, fallback) => process.argv.find((a) => a.startsWith(`--${name}=`))?.split('=')[1] ?? fallback;

const providers = arg('providers', OCR_PROVIDERS.join(',')).split(',');
const manifestPath = path.join(dir, 'dataset', arg('manifest', 'manifest.json'));

const mean = (xs) => (xs.length ? xs.reduce((a, b) => a + b, 0) / xs.length : NaN);
const std = (xs) => { const m = mean(xs); return Math.sqrt(mean(xs.map((x) => (x - m) ** 2))); };

async function main() {
  const manifest = JSON.parse(await fs.readFile(manifestPath, 'utf8'));
  const rows = [];

  for (const item of manifest) {
    const image = await fs.readFile(path.join(dir, 'dataset', item.image));
    const truth = item.groundTruth ?? (await fs.readFile(path.join(dir, 'dataset', item.groundTruthFile), 'utf8'));
    for (const provider of providers) {
      process.stdout.write(`${item.image} [${provider}] ... `);
      try {
        const r = await ocrImage(image, { provider, languageHint: item.language });
        const row = { image: item.image, style: item.style, language: item.language, provider,
          cer: cer(truth, r.text), wer: wer(truth, r.text), ms: r.ms };
        rows.push(row);
        console.log(`CER ${(row.cer * 100).toFixed(1)}%  WER ${(row.wer * 100).toFixed(1)}%  ${r.ms}ms`);
      } catch (err) {
        console.log(`ERROR ${err.message}`);
        rows.push({ image: item.image, style: item.style, language: item.language, provider, error: err.message });
      }
    }
  }

  // Aggregate: provider x style x language
  const groups = new Map();
  for (const r of rows.filter((r) => !r.error)) {
    const key = `${r.provider}|${r.style}|${r.language}`;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(r);
  }
  const summary = [...groups.entries()].map(([key, rs]) => {
    const [provider, style, language] = key.split('|');
    return {
      provider, style, language, n: rs.length,
      'CER %': (mean(rs.map((r) => r.cer)) * 100).toFixed(2),
      'CER sd': (std(rs.map((r) => r.cer)) * 100).toFixed(2),
      'WER %': (mean(rs.map((r) => r.wer)) * 100).toFixed(2),
      'ms': Math.round(mean(rs.map((r) => r.ms))),
    };
  });
  console.log('\nSummary');
  console.table(summary);

  const outDir = path.join(dir, 'results');
  await fs.mkdir(outDir, { recursive: true });
  const stamp = new Date().toISOString().replace(/[:.]/g, '-');
  const header = 'image,style,language,provider,cer,wer,ms,error';
  const csv = [header, ...rows.map((r) =>
    [r.image, r.style, r.language, r.provider, r.cer ?? '', r.wer ?? '', r.ms ?? '', JSON.stringify(r.error ?? '')].join(','))].join('\n');
  await fs.writeFile(path.join(outDir, `ocr-${stamp}.csv`), csv);
  await fs.writeFile(path.join(outDir, `ocr-summary-${stamp}.json`), JSON.stringify(summary, null, 2));
  console.log(`\nSaved results to evaluation/results/ocr-${stamp}.csv`);
  process.exit(0);
}

main().catch((err) => { console.error(err); process.exit(1); });
