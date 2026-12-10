// Testimone — ZIP lato browser, ZERO dipendenze (regola 48: mappa + motore + test).
//
// Perche' esiste: l'export "gruppo" deve impacchettare i file ORIGINALI gia' decifrati in RAM
// (metodo STORE = nessuna compressione = byte identici, "zero conversioni") con un manifest
// SHA-256, senza servizi esterni e senza scrivere plaintext su disco. CRC-32 e header ZIP sono
// implementati qui: deterministici, testabili in Node senza DOM.
//
// Onesta': un file senza byte non si inventa. `safeName` non nasconde nulla, rende solo il nome
// salvabile su Windows/macOS/Linux (separatori, riservati DOS, dot/spazio finali, lunghezza).

const CRC_TABLE = (() => {
  const t = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    t[n] = c >>> 0;
  }
  return t;
})();

/** CRC-32 (IEEE 802.3) di un buffer. Puro. */
export function crc32(bytes) {
  const b = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes || []);
  let c = 0xffffffff;
  for (let i = 0; i < b.length; i++) c = CRC_TABLE[(c ^ b[i]) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

/**
 * CRC-32 INCREMENTALE (T-220): permette di verificare un archivio mentre lo si scrive, senza
 * tenerlo in RAM. `crc32FlowStart` -> `crc32FlowUpdate` sui pezzi -> `crc32FlowValue`.
 */
export const CRC_FLOW_START = 0xffffffff;

export function crc32FlowUpdate(state, bytes) {
  const b = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes || []);
  let c = Number.isFinite(state) ? state >>> 0 : CRC_FLOW_START;
  for (let i = 0; i < b.length; i++) c = CRC_TABLE[(c ^ b[i]) & 0xff] ^ (c >>> 8);
  return c >>> 0;
}

export function crc32FlowValue(state) {
  return ((Number.isFinite(state) ? state >>> 0 : CRC_FLOW_START) ^ 0xffffffff) >>> 0;
}

const RESERVED_DOS = /^(con|prn|aux|nul|com[1-9]|lpt[1-9])(\..*)?$/i;

/**
 * Nome file sicuro per Windows/macOS/Linux. Non e' una sanificazione "di sicurezza": e' cio' che
 * permette all'utente di salvare lo ZIP senza errori del filesystem.
 * - toglie i separatori (prende l'ultimo segmento)
 * - sostituisce i caratteri vietati e di controllo
 * - niente dot/spazio finali, niente nomi riservati DOS
 * - lunghezza limitata preservando l'estensione
 */
export function safeName(name, maxLength = 120) {
  let s = String(name == null ? '' : name).replace(/[\\/]+/g, '/');
  s = s.split('/').pop() || '';
  s = s.replace(/[<>:"|?*\x00-\x1f]/g, '_').replace(/\s+/g, ' ').trim();
  s = s.replace(/[. ]+$/g, '');
  if (!s || s === '.' || s === '..') s = 'file';
  if (RESERVED_DOS.test(s)) s = '_' + s;
  const max = Math.max(8, Number(maxLength) || 120);
  if (s.length > max) {
    const dot = s.lastIndexOf('.');
    const ext = dot > 0 && s.length - dot <= 10 ? s.slice(dot) : '';
    const base = ext ? s.slice(0, dot) : s;
    s = base.slice(0, Math.max(1, max - ext.length)) + ext;
  }
  return s;
}

function bytesOf(value) {
  if (value instanceof Uint8Array) return value;
  if (value instanceof ArrayBuffer) return new Uint8Array(value);
  if (value && value.buffer instanceof ArrayBuffer) {
    return new Uint8Array(value.buffer, value.byteOffset || 0, value.byteLength);
  }
  if (typeof value === 'string') return new TextEncoder().encode(value);
  return new Uint8Array(0);
}

function dosDateTime(ms) {
  const d = ms instanceof Date ? ms : new Date(ms == null ? 0 : ms);
  const ok = Number.isFinite(d.getTime());
  const year = ok ? Math.max(1980, d.getFullYear()) : 1980;
  const month = ok ? d.getMonth() + 1 : 1;
  const day = ok ? d.getDate() : 1;
  const h = ok ? d.getHours() : 0;
  const m = ok ? d.getMinutes() : 0;
  const sec = ok ? Math.floor(d.getSeconds() / 2) : 0;
  return {
    time: ((h & 0x1f) << 11) | ((m & 0x3f) << 5) | (sec & 0x1f),
    date: (((year - 1980) & 0x7f) << 9) | ((month & 0x0f) << 5) | (day & 0x1f),
  };
}

function u16(arr, v) {
  arr.push(v & 0xff, (v >>> 8) & 0xff);
}

function u32(arr, v) {
  arr.push(v & 0xff, (v >>> 8) & 0xff, (v >>> 16) & 0xff, (v >>> 24) & 0xff);
}

function concat(chunks) {
  let total = 0;
  for (const c of chunks) total += c.length;
  const out = new Uint8Array(total);
  let at = 0;
  for (const c of chunks) { out.set(c, at); at += c.length; }
  return out;
}

/**
 * ZIP STORE (nessuna compressione = byte originali). `files` = [{ name, bytes, mtime }].
 * Ritorna Uint8Array. Deterministico a parita' di input (stesso ordine, stessi byte).
 * UTF-8 flag impostato: i nomi con caratteri non ASCII restano leggibili.
 */
export function zipStore(files) {
  const list = (Array.isArray(files) ? files : []).filter((f) => f && f.name != null);
  const enc = new TextEncoder();
  const body = [];
  const central = [];
  let offset = 0;

  for (const f of list) {
    const nameBytes = enc.encode(String(f.name));
    const data = bytesOf(f.bytes);
    const crc = crc32(data);
    const { time, date } = dosDateTime(f.mtime);

    const local = [];
    u32(local, 0x04034b50);
    u16(local, 20);        // version needed
    u16(local, 0x0800);    // UTF-8
    u16(local, 0);         // method: store
    u16(local, time);
    u16(local, date);
    u32(local, crc);
    u32(local, data.length); // compressed
    u32(local, data.length); // uncompressed
    u16(local, nameBytes.length);
    u16(local, 0);         // extra len
    const localHeader = new Uint8Array(local);
    body.push(localHeader, nameBytes, data);

    const cd = [];
    u32(cd, 0x02014b50);
    u16(cd, 20);           // version made by
    u16(cd, 20);           // version needed
    u16(cd, 0x0800);
    u16(cd, 0);
    u16(cd, time);
    u16(cd, date);
    u32(cd, crc);
    u32(cd, data.length);
    u32(cd, data.length);
    u16(cd, nameBytes.length);
    u16(cd, 0);            // extra
    u16(cd, 0);            // comment
    u16(cd, 0);            // disk
    u16(cd, 0);            // internal attrs
    u32(cd, 0);            // external attrs
    u32(cd, offset);       // local header offset
    central.push(new Uint8Array(cd), nameBytes);

    offset += localHeader.length + nameBytes.length + data.length;
  }

  const cdOffset = offset;
  const cdBytes = concat(central);
  const eocd = [];
  u32(eocd, 0x06054b50);
  u16(eocd, 0);
  u16(eocd, 0);
  u16(eocd, list.length);
  u16(eocd, list.length);
  u32(eocd, cdBytes.length);
  u32(eocd, cdOffset);
  u16(eocd, 0);
  return concat([...body, cdBytes, new Uint8Array(eocd)]);
}

/**
 * Manifest dell'export (schema stabile, compatibile con `verifyExportZip` del pannello):
 * ogni voce dichiara file, byte e SHA-256, cosi' chi riceve lo ZIP puo' verificarlo senza fidarsi.
 */
export function buildManifest({ from, to, filter, entries, generatedAt } = {}) {
  return {
    schema: 'testimone.export.v1',
    from: from || null,
    to: to || null,
    filter: filter || { source: 'all', type: 'all' },
    generatedAt: generatedAt || new Date().toISOString(),
    entries: (Array.isArray(entries) ? entries : []).map((e) => ({
      id: e && e.id != null ? String(e.id) : null,
      file: e && e.file ? String(e.file) : null,
      bytes: Number(e && e.bytes) || 0,
      sha256: e && e.sha256 ? String(e.sha256) : null,
      status: e && e.status ? String(e.status) : 'verified',
    })),
  };
}

/** Parser minimale (STORE) per la verifica nei test: [{ name, bytes }]. */
export function parseStoredZip(input) {
  const bytes = bytesOf(input);
  if (bytes.length < 30) return [];
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const dec = new TextDecoder();
  const entries = [];
  let off = 0;
  while (off + 30 <= bytes.length && view.getUint32(off, true) === 0x04034b50) {
    const method = view.getUint16(off + 8, true);
    const size = view.getUint32(off + 18, true);
    const nameLen = view.getUint16(off + 26, true);
    const extraLen = view.getUint16(off + 28, true);
    const nameStart = off + 30;
    const dataStart = nameStart + nameLen + extraLen;
    const dataEnd = dataStart + size;
    if (method !== 0 || dataEnd > bytes.length) break;
    entries.push({
      name: dec.decode(bytes.subarray(nameStart, nameStart + nameLen)),
      bytes: bytes.subarray(dataStart, dataEnd),
    });
    off = dataEnd;
  }
  return entries;
}

/**
 * ZIP STORE in STREAMING (T-220): stesso formato di `zipStore`, ma i byte escono a pezzi e un file
 * alla volta. `f.bytes` puo' essere un Uint8Array oppure una funzione (anche async) che li produce:
 * cosi' chi chiama decifra un file, lo scrive e lo lascia andare, invece di tenere in RAM l'intero
 * archivio (5.000 voci da 1 MB erano 2 GB: fonte + copia).
 */
export async function* zipStream(files, { onEntry = null } = {}) {
  const list = (Array.isArray(files) ? files : []).filter((f) => f && f.name != null);
  const enc = new TextEncoder();
  const central = [];
  let offset = 0;

  for (const f of list) {
    const nameBytes = enc.encode(String(f.name));
    const src = typeof f.bytes === 'function' ? await f.bytes() : f.bytes;
    const data = bytesOf(src);
    const crc = crc32(data);
    const { time, date } = dosDateTime(f.mtime);
    // Chi verifica a valle riceve la voce un attimo PRIMA che i suoi byte arrivino.
    if (typeof onEntry === 'function') onEntry({ file: String(f.name), bytes: data.length, crc });

    const local = [];
    u32(local, 0x04034b50);
    u16(local, 20);
    u16(local, 0x0800);
    u16(local, 0);
    u16(local, time);
    u16(local, date);
    u32(local, crc);
    u32(local, data.length);
    u32(local, data.length);
    u16(local, nameBytes.length);
    u16(local, 0);
    const localHeader = new Uint8Array(local);

    yield localHeader;
    yield nameBytes;
    if (data.length) yield data;

    const cd = [];
    u32(cd, 0x02014b50);
    u16(cd, 20);
    u16(cd, 20);
    u16(cd, 0x0800);
    u16(cd, 0);
    u16(cd, time);
    u16(cd, date);
    u32(cd, crc);
    u32(cd, data.length);
    u32(cd, data.length);
    u16(cd, nameBytes.length);
    u16(cd, 0);
    u16(cd, 0);
    u16(cd, 0);
    u16(cd, 0);
    u32(cd, 0);
    u32(cd, offset);
    central.push(new Uint8Array(cd), nameBytes);

    offset += localHeader.length + nameBytes.length + data.length;
  }

  const cdBytes = concat(central);
  yield cdBytes;
  const eocd = [];
  u32(eocd, 0x06054b50);
  u16(eocd, 0);
  u16(eocd, 0);
  u16(eocd, list.length);
  u16(eocd, list.length);
  u32(eocd, cdBytes.length);
  u32(eocd, offset);
  u16(eocd, 0);
  yield new Uint8Array(eocd);
}

/**
 * Consuma `zipStream` in un Blob (il browser lo appoggia su disco invece di gonfiare la RAM) e
 * restituisce anche il verdetto. Dove `Blob` non esiste (Node nei test) restituisce i byte.
 */
export async function zipBlob(files, { BlobCtor = globalThis.Blob, declared = null } = {}) {
  const chunks = [];
  const list = Array.isArray(files) ? files : [];
  const requiresManifest = list.some((f) => f && f.name === 'manifest.json');
  const verifier = createZipVerifier(declared || [], {
    allow: ['manifest.json'],
    required: requiresManifest ? ['manifest.json'] : [],
  });
  const onEntry = declared ? null : (info) => verifier.expect(info);
  let total = 0;
  for await (const chunk of zipStream(files, { onEntry })) {
    chunks.push(chunk);
    total += chunk.length;
    verifier.feed(chunk);
  }
  const check = verifier.finish();
  const out = BlobCtor ? new BlobCtor(chunks, { type: 'application/zip' }) : concat(chunks);
  return { out, bytes: total, check };
}

/**
 * Verifica INCREMENTALE di un archivio STORE: legge gli header locali man mano che arrivano e
 * controlla nome, dimensione e CRC-32 di ogni voce contro cio' che doveva essere scritto. Non tiene
 * in RAM l'archivio (un pezzo alla volta), quindi vale anche per export da centinaia di MB.
 * `declared` = [{ file, bytes, crc }] (crc calcolato sui byte originali).
 */
export function createZipVerifier(declared = [], { allow = ['manifest.json'], required = ['manifest.json'] } = {}) {
  const allowed = new Set(allow);
  const needed = new Set(required);
  const expected = new Map();
  for (const d of Array.isArray(declared) ? declared : []) {
    if (!d || d.file == null) continue;
    expected.set(String(d.file), { size: Number(d.bytes) || 0, crc: Number(d.crc) >>> 0, seen: false });
  }
  const dec = new TextDecoder();
  const problems = [];
  let buf = new Uint8Array(0);
  let phase = 'header';
  let cur = null;
  let verified = 0;
  let extra = 0;
  let bytesSeen = 0;
  const seenNames = new Set();

  const need = (n) => buf.length >= n;
  const take = (n) => {
    const out = buf.subarray(0, n);
    buf = buf.subarray(n);
    bytesSeen += n;
    return out;
  };

  function feed(chunk) {
    if (phase === 'central' || phase === 'done') return;
    const add = chunk instanceof Uint8Array ? chunk : new Uint8Array(chunk || []);
    if (add.length) {
      const next = new Uint8Array(buf.length + add.length);
      next.set(buf, 0);
      next.set(add, buf.length);
      buf = next;
    }
    let guard = 0;
    while (guard < 1e6) {
      guard += 1;
      if (phase === 'header') {
        if (!need(4)) return;
        const magic = new DataView(buf.buffer, buf.byteOffset, 4).getUint32(0, true);
        if (magic === 0x02014b50 || magic === 0x06054b50) { phase = 'central'; return; }
        if (magic !== 0x04034b50) { problems.push('header non valido vicino al byte ' + bytesSeen); phase = 'done'; return; }
        if (!need(30)) return;
        const view = new DataView(buf.buffer, buf.byteOffset, 30);
        const method = view.getUint16(8, true);
        const crc = view.getUint32(14, true);
        const size = view.getUint32(18, true);
        cur = { crc, size, nameLen: view.getUint16(26, true), extraLen: view.getUint16(28, true), method };
        if (method !== 0) { problems.push('voce compressa: atteso STORE'); phase = 'done'; return; }
        phase = 'name';
        continue;
      }
      if (phase === 'name') {
        if (!need(30 + cur.nameLen + cur.extraLen)) return;
        take(30);
        cur.name = dec.decode(take(cur.nameLen));
        take(cur.extraLen);
        cur.crcState = CRC_FLOW_START;
        cur.left = cur.size;
        phase = 'data';
        continue;
      }
      if (phase === 'data') {
        if (cur.left > 0) {
          if (!buf.length) return;
          const n = Math.min(buf.length, cur.left);
          cur.crcState = crc32FlowUpdate(cur.crcState, take(n));
          cur.left -= n;
          if (cur.left > 0) return;
        }
        const actual = crc32FlowValue(cur.crcState);
        seenNames.add(cur.name);
        const exp = expected.get(cur.name);
        if (!exp && allowed.has(cur.name)) { /* dichiarato dal formato, non dai dati */ }
        else if (!exp) extra += 1;
        else if (exp.seen) problems.push('voce duplicata: ' + cur.name);
        else if (exp.size !== cur.size) problems.push(`${cur.name}: ${cur.size} byte invece di ${exp.size}`);
        else if (exp.crc !== actual) problems.push(`${cur.name}: CRC diverso (byte alterati o nome sbagliato)`);
        else { verified += 1; exp.seen = true; }
        cur = null;
        phase = 'header';
        continue;
      }
      return;
    }
    problems.push('troppi header: archivio sospetto');
    phase = 'done';
  }

  function finish() {
    const missing = [...expected.values()].filter((e) => !e.seen).length;
    const absent = [...needed].filter((n) => !seenNames.has(n));
    const ok = problems.length === 0 && missing === 0 && extra === 0 && absent.length === 0;
    return {
      ok,
      declaredTotal: expected.size,
      verifiedCount: verified,
      missingCount: missing,
      extraFiles: extra,
      mismatches: problems.length,
      problems,
      reason: ok ? null : (problems[0]
        || (absent.length ? 'manca ' + absent.join(', ') : null)
        || (missing ? 'voci dichiarate assenti: ' + missing : 'file non dichiarati: ' + extra)),
    };
  }

  function expect(info) {
    if (!info || info.file == null || expected.has(String(info.file))) return;
    expected.set(String(info.file), { size: Number(info.bytes) || 0, crc: Number(info.crc) >>> 0, seen: false });
  }

  return { feed, expect, finish, get bytesSeen() { return bytesSeen; } };
}
