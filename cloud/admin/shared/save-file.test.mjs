import test from 'node:test';
import assert from 'node:assert/strict';
import {
  pickSaveTarget, writeBlobToHandle, saveBlob, supportsDiskSave, SAVE_CHUNK_BYTES,
} from './save-file.mjs';

const blobOf = (size) => new Blob([new Uint8Array(size)], { type: 'application/zip' });

function fakeHandle(initial = []) {
  const written = initial;
  const state = { closed: false, aborted: false };
  return {
    state,
    written,
    async createWritable() {
      return {
        write: async (part) => {
          const bytes = part instanceof ArrayBuffer ? new Uint8Array(part) : part;
          for (const b of bytes) written.push(b);
        },
        close: async () => { state.closed = true; },
        abort: async () => { state.aborted = true; },
      };
    },
  };
}

test('browser senza picker: si resta sul download classico', async () => {
  assert.equal(supportsDiskSave({}), false);
  const target = await pickSaveTarget('a.zip', { win: {} });
  assert.equal(target.handle, null);
  assert.equal(target.cancelled, undefined);
});

test('sotto automazione il picker non si apre: download classico', async () => {
  const target = await pickSaveTarget('a.zip', {
    win: { navigator: { webdriver: true }, showSaveFilePicker: async () => ({}) },
  });
  assert.equal(target.handle, null);
  assert.match(target.reason, /automazione/);
});

test('utennte annulla il picker: export fermo, nulla decifrato', async () => {
  const err = new Error('annullato');
  err.name = 'AbortError';
  const target = await pickSaveTarget('a.zip', { win: {}, picker: async () => { throw err; } });
  assert.equal(target.cancelled, true);
});

test("picker negato dall'ambiente (headless, iframe): si continua col download classico", async () => {
  const err = new Error('Must be handling a user gesture');
  err.name = 'NotAllowedError';
  const target = await pickSaveTarget('a.zip', { win: {}, picker: async () => { throw err; } });
  assert.equal(target.cancelled, undefined);
  assert.equal(target.handle, null);
  assert.match(target.reason, /gesture/);
});

test('picker che esplode per altro motivo: si continua col download classico', async () => {
  const target = await pickSaveTarget('a.zip', {
    win: {},
    picker: async () => { throw new Error('SecurityError: gesture'); },
  });
  assert.equal(target.handle, null);
  assert.match(target.reason, /gesture/);
});

test('scrittura a blocchi: il file arriva intero e in piu\' write', async () => {
  const handle = fakeHandle();
  const size = SAVE_CHUNK_BYTES + 4096; // forza due blocchi
  const { bytes } = await writeBlobToHandle(handle, blobOf(size));
  assert.equal(bytes, size);
  assert.equal(handle.written.length, size);
  assert.equal(handle.state.closed, true);
  assert.equal(handle.state.aborted, false);
});

test('nessuna copia in RAM oltre il blocco: il blob resta l\'unico contenitore', async () => {
  const handle = fakeHandle();
  const blob = blobOf(1024);
  let maxPart = 0;
  const realCreate = handle.createWritable;
  handle.createWritable = async () => {
    const w = await realCreate();
    return {
      write: async (part) => { maxPart = Math.max(maxPart, part.byteLength || 0); return w.write(part); },
      close: w.close,
      abort: w.abort,
    };
  };
  await writeBlobToHandle(handle, blob, { chunkBytes: 256 * 1024 });
  assert.ok(maxPart <= 512 * 1024, 'un blocco per volta, mai il file intero: ' + maxPart);
});

test('saveBlob su handle: modo "disk" e byte corretti', async () => {
  const handle = fakeHandle();
  const res = await saveBlob(blobOf(300_000), 'x.zip', { handle });
  assert.equal(res.mode, 'disk');
  assert.equal(res.bytes, 300_000);
});

test('saveBlob senza handle: modo "ram" tramite anchor', async () => {
  const clicked = [];
  const doc = {
    body: { appendChild: () => {} },
    createElement: () => ({ click: () => clicked.push(true), remove: () => {} }),
  };
  const res = await saveBlob(blobOf(10), 'x.zip', { handle: null }, {
    document: doc,
    createObjectURL: () => 'blob:fake',
    revokeObjectURL: () => {},
    revokeLater: (fn) => fn(),
  });
  assert.equal(res.mode, 'ram');
  assert.equal(clicked.length, 1);
});

test('saveBlob dopo la cancellazione non fa nulla', async () => {
  const res = await saveBlob(blobOf(10), 'x.zip', { cancelled: true });
  assert.equal(res.mode, 'cancelled');
  assert.equal(res.bytes, 0);
});
