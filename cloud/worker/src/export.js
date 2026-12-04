// EXPORT PERIODO — ZIP (store, nessuna compressione) dei backup CIFRATI in un intervallo + manifest
// SHA-256. Questo modulo non decifra nulla: i byte restano ciphertext (zero-knowledge, regole 36/39/94).
//
// Perche' esiste: la toolbar del calendario ha "Esporta periodo" (giorno/settimana/mese/anno/
// intervallo). Il pannello chiama `GET /api/export?from&to` (admin) e riceve l'archivio.
//
// ZIP "store": nessuna dipendenza, nessun livello di compressione (i ciphertext sono gia' casuali e non
// comprimibili). CRC32 obbligatorio per contratto ZIP; SHA-256 nel manifest preso dal metadato D1
// (mai ricalcolato sui byte se il D1 lo dichiara: e' la stessa impronta salvata all'upload).

const DAY_RE = /^\d{4}-\d{2}-\d{2}$/;
const DEFAULT_MAX_BYTES = 64 * 1024 * 1024;

function isValidDay(day) {
  if (typeof day !== 'string' || !DAY_RE.test(day)) return false;
  const parsed = Date.parse(`${day}T00:00:00.000Z`);
  return Number.isFinite(parsed);
}

// CRC32 IEEE 802.3 (tabella costruita una volta). Necessario nell'header locale e centrale dello ZIP.
const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = (c & 1) ? (0xEDB88320 ^ (c >>> 1)) : (c >>> 1);
    table[n] = c >>> 0;
  }
  return table;
})();

export function crc32(bytes) {
  let c = 0xFFFFFFFF;
  for (let i = 0; i < bytes.length; i++) {
    c = CRC_TABLE[(c ^ bytes[i]) & 0xFF] ^ (c >>> 8);
  }
  return (c ^ 0xFFFFFFFF) >>> 0;
}

// Concatena in un unico Uint8Array (nessun Buffer: gira anche nel runtime Workers).
function concat(chunks) {
  const total = chunks.reduce((n, c) => n + c.length, 0);
  const out = new Uint8Array(total);
  let offset = 0;
  for (const c of chunks) { out.set(c, offset); offset += c.length; }
  return out;
}

/**
 * ZIP store da `entries: [{ name, data: Uint8Array, date?: Date }]`.
 * PURA: nessun I/O. Esposta per i test.
 */
export function zipStore(entries, date = new Date()) {
  const enc = new TextEncoder();
  const chunks = [];
  const central = [];
  let offset = 0;

  // Data/ora DOS (2 secondi di risoluzione). Un timestamp stabile rende l'archivio riproducibile.
  const dosTime = ((date.getHours() << 11) | (date.getMinutes() << 5) | Math.floor(date.getSeconds() / 2)) & 0xFFFF;
  const dosDate = (((date.getFullYear() - 1980) << 9) | ((date.getMonth() + 1) << 5) | date.getDate()) & 0xFFFF;

  for (const e of entries) {
    const name = enc.encode(String(e.name || 'file'));
    const data = e.data instanceof Uint8Array ? e.data : new Uint8Array(e.data || []);
    const crc = crc32(data);
    const size = data.length;

    const local = new Uint8Array(30 + name.length);
    const lv = new DataView(local.buffer);
    lv.setUint32(0, 0x04034b50, true);
    lv.setUint16(4, 20, true);       // version needed
    lv.setUint16(6, 0x0800, true);   // bit 11: nomi UTF-8
    lv.setUint16(8, 0, true);        // method: store
    lv.setUint16(10, dosTime, true);
    lv.setUint16(12, dosDate, true);
    lv.setUint32(14, crc, true);
    lv.setUint32(18, size, true);
    lv.setUint32(22, size, true);
    lv.setUint16(26, name.length, true);
    lv.setUint16(28, 0, true);
    local.set(name, 30);
    chunks.push(local, data);

    const cent = new Uint8Array(46 + name.length);
    const cv = new DataView(cent.buffer);
    cv.setUint32(0, 0x02014b50, true);
    cv.setUint16(4, 20, true);       // version made by
    cv.setUint16(6, 20, true);       // version needed
    cv.setUint16(8, 0x0800, true);
    cv.setUint16(10, 0, true);
    cv.setUint16(12, dosTime, true);
    cv.setUint16(14, dosDate, true);
    cv.setUint32(16, crc, true);
    cv.setUint32(20, size, true);
    cv.setUint32(24, size, true);
    cv.setUint16(28, name.length, true);
    // 30..41 restano 0 (extra, comment, disk, attrs)
    cv.setUint32(42, offset, true);  // offset dell'header locale
    cent.set(name, 46);
    central.push(cent);

    offset += local.length + size;
  }

  const centralStart = offset;
  let centralSize = 0;
  for (const c of central) { chunks.push(c); centralSize += c.length; }

  const eocd = new Uint8Array(22);
  const ev = new DataView(eocd.buffer);
  ev.setUint32(0, 0x06054b50, true);
  ev.setUint16(8, entries.length, true);
  ev.setUint16(10, entries.length, true);
  ev.setUint32(12, centralSize, true);
  ev.setUint32(16, centralStart, true);
  chunks.push(eocd);

  return concat(chunks);
}

async function blobBytes(obj) {
  if (!obj) return null;
  try {
    if (typeof obj.arrayBuffer === 'function') return new Uint8Array(await obj.arrayBuffer());
    if (obj.body instanceof Uint8Array) return obj.body;
    if (obj.body && typeof obj.body.arrayBuffer === 'function') return new Uint8Array(await obj.body.arrayBuffer());
    if (typeof Response !== 'undefined' && obj.body) {
      return new Uint8Array(await new Response(obj.body).arrayBuffer());
    }
  } catch { return null; }
  return null;
}

function defaultMask(v) {
  const s = String(v == null ? '' : v);
  const at = s.indexOf('@');
  if (at <= 0) return s ? s.slice(0, 1) + '***' : '';
  const local = s.slice(0, at);
  const domain = s.slice(at + 1);
  const dot = domain.lastIndexOf('.');
  const tld = dot > 0 ? domain.slice(dot) : '';
  return (local.slice(0, 1) || 'x') + '***@' + (domain.slice(0, 1) || 'x') + '***' + tld;
}

/**
 * Costruisce lo ZIP del periodo. Non decifra nulla (ciphertext). Un blob assente viene DICHIARATO nel
 * manifest (`status: 'missing'`) invece di far fallire tutto l'archivio.
 * @returns {{ok:true, status:number, raw:Uint8Array, headers:object} | {ok:false, status:number, code:string, reason:string}}
 */
export async function myExport(env = {}, accountId, { from, to } = {}, mask = defaultMask) {
  if (!accountId) {
    return { ok: false, status: 401, code: 'missing_account', reason: 'account assente' };
  }
  return panelExport(env, { from, to, accountId }, mask);
}

export async function panelExport(env = {}, { from, to, accountId = null } = {}, mask = defaultMask) {
  if (!env.DB || typeof env.DB.prepare !== 'function') {
    return { ok: false, status: 503, code: 'db_missing', reason: 'binding D1 assente' };
  }
  if (!env.BACKUPS || typeof env.BACKUPS.get !== 'function') {
    return { ok: false, status: 503, code: 'r2_missing', reason: 'binding BACKUPS assente' };
  }
  const a = String(from == null ? '' : from);
  const b = String(to == null ? '' : to);
  if (!isValidDay(a) || !isValidDay(b) || a > b) {
    return { ok: false, status: 400, code: 'invalid_range', reason: 'servono from/to YYYY-MM-DD con from <= to' };
  }
  const maxBytes = Number(env.EXPORT_MAX_BYTES) > 0 ? Number(env.EXPORT_MAX_BYTES) : DEFAULT_MAX_BYTES;

  let rows = [];
  try {
    const sql = accountId
      ? "SELECT b.id, b.account_id, b.created_at, b.bytes, b.sha256, b.cipher, b.r2_key, b.status, a.email "
        + 'FROM backups b LEFT JOIN accounts a ON a.id = b.account_id '
        + 'WHERE b.deleted_at IS NULL AND b.account_id = ?1 AND substr(b.created_at, 1, 10) >= ?2 AND substr(b.created_at, 1, 10) <= ?3 '
        + 'ORDER BY b.created_at ASC'
      : "SELECT b.id, b.account_id, b.created_at, b.bytes, b.sha256, b.cipher, b.r2_key, b.status, a.email "
        + 'FROM backups b LEFT JOIN accounts a ON a.id = b.account_id '
        + 'WHERE b.deleted_at IS NULL AND substr(b.created_at, 1, 10) >= ?1 AND substr(b.created_at, 1, 10) <= ?2 '
        + 'ORDER BY b.created_at ASC';
    const stmt = env.DB.prepare(sql);
    const res = await (accountId ? stmt.bind(accountId, a, b) : stmt.bind(a, b)).all();
    rows = Array.isArray(res && res.results) ? res.results : [];
  } catch (e) {
    return { ok: false, status: 502, code: 'export_query_failed', reason: String((e && e.message) || e) };
  }

  const files = [];
  const manifest = [];
  let total = 0;
  for (const r of rows) {
    const id = String(r.id || '');
    const key = r.r2_key ? String(r.r2_key) : ('backups/' + String(r.account_id || '') + '/' + id + '.bin');
    const bytes = Number(r.bytes) || 0;
    // Tetto: un archivio enorme non deve saturare memoria/durata del Worker. Si tronca e lo si DICE.
    if (total + bytes > maxBytes) {
      manifest.push({
        id, account: mask(r.email), created_at: r.created_at || null, bytes,
        sha256: r.sha256 || null, cipher: r.cipher || 'AES-256-GCM',
        file: null, status: 'skipped_over_limit',
      });
      continue;
    }
    let obj = null;
    try { obj = await env.BACKUPS.get(key); } catch { obj = null; }
    const data = await blobBytes(obj);
    if (!data) {
      manifest.push({
        id, account: mask(r.email), created_at: r.created_at || null, bytes,
        sha256: r.sha256 || null, cipher: r.cipher || 'AES-256-GCM',
        file: null, status: 'missing',
      });
      continue;
    }
    const file = 'backups/' + id + '.bin';
    files.push({ name: file, data });
    total += data.length;
    manifest.push({
      id,
      account: mask(r.email),
      created_at: r.created_at || null,
      bytes: data.length,
      sha256: r.sha256 || null,
      cipher: r.cipher || 'AES-256-GCM',
      file,
      status: r.status || 'unknown',
    });
  }

  const doc = {
    product: 'testimone',
    from: a,
    to: b,
    generatedAt: new Date().toISOString(),
    encryption: 'AES-256-GCM lato client: il server conserva solo il ciphertext (zero-knowledge)',
    note: 'la decifratura resta nell app con il codice di recupero; il pannello non legge i backup',
    count: manifest.length,
    totalBytes: total,
    entries: manifest,
  };
  files.push({ name: 'manifest.json', data: new TextEncoder().encode(JSON.stringify(doc, null, 2)) });

  const raw = zipStore(files, new Date());
  return {
    ok: true,
    status: 200,
    raw,
    headers: {
      'content-type': 'application/zip',
      'content-disposition': `attachment; filename="testimone-backup-${a}_${b}.zip"`,
      'cache-control': 'no-store',
      'access-control-allow-origin': '*',
      'access-control-allow-headers': 'authorization,content-type',
    },
  };
}
