import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  classifyMedia, summarizeVerdicts, describeVerdict, isVerified, isPlayableVerdict,
  MEDIA_VERDICTS, MIN_BYTES, MIN_DURATION_MS, SILENCE_RMS,
} from './media-authenticity.mjs';

test('file assente: mai "ok"', () => {
  assert.equal(classifyMedia({ bytes: 0 }).verdict, MEDIA_VERDICTS.MISSING);
  assert.equal(classifyMedia({}).verdict, MEDIA_VERDICTS.MISSING);
});

test('file troppo piccolo per essere una registrazione', () => {
  const r = classifyMedia({ bytes: MIN_BYTES - 1, durationMs: 5000, rms: 0.2, probed: true });
  assert.equal(r.verdict, MEDIA_VERDICTS.TOO_SMALL);
});

test('durata troppo breve', () => {
  const r = classifyMedia({ bytes: 50000, durationMs: MIN_DURATION_MS - 1, rms: 0.2, probed: true });
  assert.equal(r.verdict, MEDIA_VERDICTS.TOO_SHORT);
});

test('silenzio digitale dichiarato, non spacciato per registrazione', () => {
  const r = classifyMedia({ bytes: 200000, durationMs: 12000, rms: SILENCE_RMS / 2, nearEmptyRatio: 0.99, probed: true });
  assert.equal(r.verdict, MEDIA_VERDICTS.SILENT);
  assert.equal(isVerified(r.verdict), false);
  assert.equal(isPlayableVerdict(r.verdict), true);
});

test('traccia quasi vuota con livello basso resta silenzio', () => {
  const r = classifyMedia({ bytes: 200000, durationMs: 12000, rms: SILENCE_RMS * 2, nearEmptyRatio: 0.8, probed: true });
  assert.equal(r.verdict, MEDIA_VERDICTS.SILENT);
});

test('audio con segnale reale: verificato', () => {
  const r = classifyMedia({ bytes: 200000, durationMs: 12000, rms: 0.08, nearEmptyRatio: 0.01, probed: true });
  assert.equal(r.verdict, MEDIA_VERDICTS.OK);
  assert.equal(isVerified(r.verdict), true);
});

test('senza sonda il verdetto e unknown, mai ok', () => {
  const r = classifyMedia({ bytes: 200000, durationMs: 12000 });
  assert.equal(r.verdict, MEDIA_VERDICTS.UNKNOWN);
  assert.equal(isVerified(r.verdict), false);
});

test('formato non decodificabile: undecodable', () => {
  const r = classifyMedia({ bytes: 200000, durationMs: 12000, decodable: false });
  assert.equal(r.verdict, MEDIA_VERDICTS.UNDECODABLE);
});

test('immagine e documento: la dimensione basta', () => {
  assert.equal(classifyMedia({ bytes: 40000, kind: 'image' }).verdict, MEDIA_VERDICTS.OK);
  assert.equal(classifyMedia({ bytes: 40000, kind: 'document' }).verdict, MEDIA_VERDICTS.OK);
});

test('riepilogo conta i non verificati', () => {
  const s = summarizeVerdicts(['ok', 'ok', 'silent', 'too_small']);
  assert.equal(s.total, 4);
  assert.equal(s.verified, 2);
  assert.equal(s.failed, 2);
  assert.equal(s.label, '2/4 verificati');
  assert.equal(summarizeVerdicts([]).label, 'nessun media da verificare');
});

test('ogni verdetto ha un testo in chiaro', () => {
  for (const v of Object.values(MEDIA_VERDICTS)) {
    assert.ok(describeVerdict(v).length > 3, `manca il testo per ${v}`);
  }
});
