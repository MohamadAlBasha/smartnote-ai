import { test } from 'node:test';
import assert from 'node:assert/strict';
import { cleanText, cer, wer, rougeL, chunkText, detectLanguage, parseJsonLoose, isGrounded } from './text.js';

test('CER is 0 for identical text and ignores case/whitespace', () => {
  assert.equal(cer('Hello  World', 'hello world'), 0);
});

test('CER counts character edits', () => {
  assert.equal(cer('abcd', 'abed'), 0.25);
});

test('WER counts word edits', () => {
  assert.equal(wer('the cell membrane is thin', 'the cell membrane thin'), 0.2);
});

test('Arabic normalisation removes diacritics and unifies alef', () => {
  assert.equal(cer('الْخَلِيَّة', 'الخلية'), 0);
  assert.equal(cer('أحمد', 'احمد'), 0);
});

test('ROUGE-L F1', () => {
  const { f1 } = rougeL('the cat sat on the mat', 'the cat sat on the mat');
  assert.equal(f1, 1);
});

test('chunkText splits long text with overlap', () => {
  const text = Array.from({ length: 50 }, (_, i) => `Sentence number ${i} talks about photosynthesis.`).join(' ');
  const chunks = chunkText(text, { maxChars: 300, overlapChars: 50 });
  assert.ok(chunks.length > 3);
  assert.ok(chunks.every((c) => c.length <= 360));
});

test('detectLanguage', () => {
  assert.equal(detectLanguage('Mitochondria is the powerhouse'), 'en');
  assert.equal(detectLanguage('الميتوكوندريا هي مصنع الطاقة'), 'ar');
});

test('parseJsonLoose handles fenced output', () => {
  assert.deepEqual(parseJsonLoose('```json\n{"a":1}\n```'), { a: 1 });
  assert.deepEqual(parseJsonLoose('Here you go: [1,2] done'), [1, 2]);
});

test('isGrounded', () => {
  assert.ok(isGrounded('ATP is produced in mitochondria', 'Most ATP is produced in the mitochondria of the cell.'));
  assert.ok(!isGrounded('Quantum chromodynamics explains gluons', 'Most ATP is produced in the mitochondria.'));
});

test('cleanText removes NUL and control characters but keeps line breaks', () => {
  assert.equal(cleanText('a\u0000b\u0007c\r\nd\te'), 'abc\nd\te');
});
