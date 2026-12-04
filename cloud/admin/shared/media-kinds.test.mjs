import test from 'node:test';
import assert from 'node:assert/strict';
import {
  MEDIA_KINDS,
  mediaFromName,
  kindOfMime,
  resolveMediaDescriptor,
  isSafeDocumentMime,
  checkBrowserMediaSupport,
} from './media-kinds.mjs';

test('mediaFromName: risolve estensioni audio, video, immagini e documenti come MediaKinds.kt', () => {
  assert.deepEqual(mediaFromName('PTT-20261204-WA0001.opus'), { kind: MEDIA_KINDS.AUDIO, mime: 'audio/ogg' });
  assert.deepEqual(mediaFromName('AUD-2026.m4a'), { kind: MEDIA_KINDS.AUDIO, mime: 'audio/mp4' });
  assert.deepEqual(mediaFromName('VID-2026.mp4'), { kind: MEDIA_KINDS.VIDEO, mime: 'video/mp4' });
  assert.deepEqual(mediaFromName('VID-2026.3gp'), { kind: MEDIA_KINDS.VIDEO, mime: 'video/3gpp' });
  assert.deepEqual(mediaFromName('IMG-2026.webp'), { kind: MEDIA_KINDS.IMAGE, mime: 'image/webp' });
  assert.deepEqual(mediaFromName('IMG-2026.heic'), { kind: MEDIA_KINDS.IMAGE, mime: 'image/heic' });
  assert.deepEqual(mediaFromName('DOC-2026.pdf'), { kind: MEDIA_KINDS.DOCUMENT, mime: 'application/pdf' });
  assert.deepEqual(mediaFromName('CONTATTO.vcf'), { kind: MEDIA_KINDS.DOCUMENT, mime: 'text/vcard' });
  assert.equal(mediaFromName('senza_estensione'), null);
});

test('kindOfMime e resolveMediaDescriptor: priorita a media_mime con fallback su estensione', () => {
  assert.equal(kindOfMime('audio/ogg; codecs=opus'), MEDIA_KINDS.AUDIO);
  assert.equal(kindOfMime('video/mp4'), MEDIA_KINDS.VIDEO);
  assert.equal(kindOfMime('image/webp'), MEDIA_KINDS.IMAGE);
  assert.equal(kindOfMime('application/pdf'), MEDIA_KINDS.DOCUMENT);

  assert.deepEqual(
    resolveMediaDescriptor({ media: false }),
    { kind: MEDIA_KINDS.TEXT, mime: null },
  );
  assert.deepEqual(
    resolveMediaDescriptor({ media: true, mediaKind: 'audio', mediaMime: 'audio/ogg', mediaName: 'voice.opus' }),
    { kind: MEDIA_KINDS.AUDIO, mime: 'audio/ogg' },
  );
  assert.deepEqual(
    resolveMediaDescriptor({ media: true, mediaName: 'clip.mp4' }),
    { kind: MEDIA_KINDS.VIDEO, mime: 'video/mp4' },
  );
});

test('isSafeDocumentMime e checkBrowserMediaSupport: blocca eseguibili e segnala formati non supportati', () => {
  assert.equal(isSafeDocumentMime('application/pdf'), true);
  assert.equal(isSafeDocumentMime('text/plain; charset=utf-8'), true);
  assert.equal(isSafeDocumentMime('text/vcard'), true);
  assert.equal(isSafeDocumentMime('application/vnd.android.package-archive'), false);
  assert.equal(isSafeDocumentMime('application/x-msdownload'), false);

  assert.equal(checkBrowserMediaSupport(MEDIA_KINDS.IMAGE, 'image/webp').supported, true);
  assert.equal(checkBrowserMediaSupport(MEDIA_KINDS.IMAGE, 'image/heic').supported, false);
  assert.equal(checkBrowserMediaSupport(MEDIA_KINDS.VIDEO, 'video/mp4').supported, true);
  assert.equal(checkBrowserMediaSupport(MEDIA_KINDS.VIDEO, 'video/3gpp').supported, false);
});

