// OpenTimestamps (OTS) — prova gratuita di esistenza basata su calendari pubblici + verifica offline.
//
// Zero-Knowledge / Zero PII:
// - Sul calendario pubblico viene inviato ESCLUSIVAMENTE il digest SHA-256 (32 byte grezzi) del file
//   `manifest.json`. Nessun contenuto, nome file, email o identificativo viene mai trasmesso.
// - Se i calendari non rispondono o vanno in timeout, il proof resta opzionale e l'export NON si blocca.
// - La verifica del file `.ots` contro `manifest.json` e' 100% locale e deterministica (WebCrypto SHA-256).

export const DEFAULT_OTS_CALENDARS = [
  'https://a.pool.opentimestamps.org/digest',
  'https://b.pool.opentimestamps.org/digest',
  'https://finney.calendar.eternitywall.com/digest',
];

export const OTS_HEADER_MAGIC = new Uint8Array([
  0x00, 0x4f, 0x70, 0x65, 0x6e, 0x54, 0x69, 0x6d, 0x65, 0x73, 0x74, 0x61, 0x6d, 0x70, 0x73,
  0x00, 0x00, 0x50, 0x72, 0x6f, 0x6f, 0x66, 0x00,
  0xbf, 0x89, 0xe2, 0xe8, 0x84, 0xe8, 0x92, 0x94,
]);

export const OTS_HASH_OP_SHA256 = 0x08;
const OP_APPEND = 0xf0;
const OP_PREPEND = 0xf1;
const OP_SHA256 = 0x08;
const OP_SHA1 = 0x02;
const OP_ATTESTATION = 0x00;
const OP_FORK = 0xff;

const BITCOIN_ATTESTATION_TAG = new Uint8Array([0x05, 0x88, 0x96, 0x0d, 0x73, 0xd7, 0x19, 0x01]);
const PENDING_ATTESTATION_TAG = new Uint8Array([0x83, 0xdf, 0xe3, 0x0d, 0x2e, 0xf9, 0x0c, 0x8e]);

export function bytesToHex(bytes) {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let out = '';
  for (let i = 0; i < arr.length; i++) {
    out += arr[i].toString(16).padStart(2, '0');
  }
  return out;
}

export function hexToBytes(hex) {
  const clean = String(hex || '').trim().toLowerCase();
  if (!/^[0-9a-f]+$/.test(clean) || clean.length % 2 !== 0) {
    throw new Error('Digest esadecimale non valido');
  }
  const out = new Uint8Array(clean.length / 2);
  for (let i = 0; i < out.length; i++) {
    out[i] = parseInt(clean.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

function concatBytes(...arrays) {
  const total = arrays.reduce((sum, a) => sum + a.length, 0);
  const out = new Uint8Array(total);
  let offset = 0;
  for (const a of arrays) {
    out.set(a, offset);
    offset += a.length;
  }
  return out;
}

function bytesEqual(a, b) {
  if (!a || !b || a.length !== b.length) return false;
  for (let i = 0; i < a.length; i++) {
    if (a[i] !== b[i]) return false;
  }
  return true;
}

export async function sha256Bytes(data) {
  const input = data instanceof Uint8Array ? data : new TextEncoder().encode(String(data ?? ''));
  const buf = await crypto.subtle.digest('SHA-256', input);
  return new Uint8Array(buf);
}

export async function sha256Hex(data) {
  return bytesToHex(await sha256Bytes(data));
}

/**
 * Costruisce i byte completi di un file `.ots` v1 da digest SHA-256 (32 byte) e risposta del calendario.
 */
export function buildOtsProof(digest32, calendarResponse) {
  if (!(digest32 instanceof Uint8Array) || digest32.length !== 32) {
    throw new Error('SHA-256 digest deve essere di 32 byte');
  }
  const resp = calendarResponse instanceof Uint8Array ? calendarResponse : new Uint8Array(calendarResponse || []);
  if (resp.length === 0) {
    throw new Error('Risposta calendario OTS vuota');
  }
  const header = new Uint8Array([0x01, OTS_HASH_OP_SHA256]);
  return concatBytes(OTS_HEADER_MAGIC, header, digest32, resp);
}

function readVarUint(buf, state) {
  let value = 0n;
  let shift = 0n;
  while (true) {
    if (state.offset >= buf.length) throw new Error('varuint OTS troncato');
    const b = buf[state.offset++];
    value |= BigInt(b & 0x7f) << shift;
    if ((b & 0x80) === 0) break;
    shift += 7n;
    if (shift > 56n) throw new Error('varuint OTS overflow');
  }
  return value;
}

function readVarBytes(buf, state) {
  const len = Number(readVarUint(buf, state));
  if (!Number.isFinite(len) || len < 0 || state.offset + len > buf.length) {
    throw new Error('payload OTS fuori limite');
  }
  const slice = buf.slice(state.offset, state.offset + len);
  state.offset += len;
  return slice;
}

async function walkTimestampOps(buf, startOffset, initialMsg) {
  const state = { offset: startOffset };
  let current = initialMsg;

  while (state.offset < buf.length) {
    const op = buf[state.offset++];
    if (op === OP_FORK) {
      const sub = await walkTimestampOps(buf, state.offset, current);
      if (sub.ok) return sub;
      throw new Error(sub.reason || 'ramo OTS non valido');
    }
    if (op === OP_APPEND) {
      const arg = readVarBytes(buf, state);
      current = concatBytes(current, arg);
      continue;
    }
    if (op === OP_PREPEND) {
      const arg = readVarBytes(buf, state);
      current = concatBytes(arg, current);
      continue;
    }
    if (op === OP_SHA256) {
      current = new Uint8Array(await crypto.subtle.digest('SHA-256', current));
      continue;
    }
    if (op === OP_SHA1) {
      current = new Uint8Array(await crypto.subtle.digest('SHA-1', current));
      continue;
    }
    if (op === OP_ATTESTATION) {
      if (state.offset + 8 > buf.length) throw new Error('tag attestazione OTS troncato');
      const tag = buf.slice(state.offset, state.offset + 8);
      state.offset += 8;
      const payload = readVarBytes(buf, state);
      const merkleRootHex = bytesToHex(current);
      if (bytesEqual(tag, PENDING_ATTESTATION_TAG)) {
        // Il payload dell'attestazione e' gia' la stringa URI (varbytes letta sopra).
        const calendarUri = new TextDecoder().decode(payload);
        return {
          ok: true,
          attestationType: 'pending',
          calendarUri,
          merkleRootHex,
        };
      }
      if (bytesEqual(tag, BITCOIN_ATTESTATION_TAG)) {
        const hState = { offset: 0 };
        const height = Number(readVarUint(payload, hState));
        return {
          ok: true,
          attestationType: 'bitcoin',
          bitcoinBlockHeight: height,
          merkleRootHex,
        };
      }
      return {
        ok: true,
        attestationType: 'unknown_attestation',
        merkleRootHex,
      };
    }
    throw new Error(`opcode OTS sconosciuto: 0x${op.toString(16).padStart(2, '0')}`);
  }
  throw new Error('nessuna attestazione raggiunta nel proof OTS');
}

/**
 * Verifica completamente OFFLINE di un file `.ots` rispetto ai byte del manifest (o al suo digest).
 */
export async function verifyOtsOffline(otsBytes, manifestBytes) {
  const expectedDigest = await sha256Bytes(manifestBytes);
  return verifyOtsOfflineDigest(otsBytes, expectedDigest);
}

export async function verifyOtsOfflineDigest(otsBytes, expectedDigest32) {
  if (!(expectedDigest32 instanceof Uint8Array) || expectedDigest32.length !== 32) {
    return { ok: false, reason: 'digest atteso non di 32 byte' };
  }
  const expectedHex = bytesToHex(expectedDigest32);
  const minLen = OTS_HEADER_MAGIC.length + 2 + 32 + 1;
  if (!(otsBytes instanceof Uint8Array) || otsBytes.length < minLen) {
    return { ok: false, digestHex: expectedHex, reason: 'file .ots troppo corto' };
  }
  if (!bytesEqual(otsBytes.slice(0, OTS_HEADER_MAGIC.length), OTS_HEADER_MAGIC)) {
    return { ok: false, digestHex: expectedHex, reason: 'header magico OTS non valido' };
  }
  let pos = OTS_HEADER_MAGIC.length;
  const version = otsBytes[pos++];
  if (version !== 1) {
    return { ok: false, digestHex: expectedHex, reason: `versione OTS non supportata: ${version}` };
  }
  const hashOp = otsBytes[pos++];
  if (hashOp !== OTS_HASH_OP_SHA256) {
    return { ok: false, digestHex: expectedHex, reason: 'hash op OTS non SHA-256' };
  }
  const embeddedDigest = otsBytes.slice(pos, pos + 32);
  pos += 32;
  const embeddedHex = bytesToHex(embeddedDigest);
  if (!bytesEqual(embeddedDigest, expectedDigest32)) {
    return {
      ok: false,
      digestHex: embeddedHex,
      reason: `digest nel proof (${embeddedHex}) diverso dal manifest (${expectedHex})`,
    };
  }
  try {
    const branch = await walkTimestampOps(otsBytes, pos, embeddedDigest);
    return { ...branch, digestHex: embeddedHex };
  } catch (e) {
    return { ok: false, digestHex: embeddedHex, reason: String((e && e.message) || e) };
  }
}

function parseCalendarList(env = {}) {
  if (String(env.OTS_ENABLED || '').trim().toLowerCase() === 'false') return [];
  const raw = String(env.OTS_CALENDARS || '').trim();
  if (!raw) return DEFAULT_OTS_CALENDARS;
  return raw
    .split(',')
    .map((s) => s.trim())
    .filter((s) => /^https?:\/\//i.test(s));
}

async function postDigestToCalendar(calendarUrl, digest32, fetchImpl, timeoutMs) {
  const controller = typeof AbortController !== 'undefined' ? new AbortController() : null;
  const timer = controller ? setTimeout(() => controller.abort(), timeoutMs) : null;
  try {
    const res = await fetchImpl(calendarUrl, {
      method: 'POST',
      headers: {
        accept: 'application/vnd.opentimestamps.v1',
        'content-type': 'application/x-www-form-urlencoded',
      },
      body: digest32,
      ...(controller ? { signal: controller.signal } : {}),
    });
    if (!res || !res.ok) return null;
    const buf = await res.arrayBuffer();
    return new Uint8Array(buf);
  } finally {
    if (timer) clearTimeout(timer);
  }
}

/**
 * Richiede la prova OpenTimestamps ai calendari pubblici inviando SOLO i 32 byte del digest SHA-256.
 * Se tutti i calendari falliscono o il servizio e' offline, restituisce `{ ok: false, ... }` senza mai
 * bloccare l'export.
 */
export async function stampManifestOts(manifestBytes, env = {}, opts = {}) {
  const digest32 = await sha256Bytes(manifestBytes);
  const digestHex = bytesToHex(digest32);
  const calendars = Array.isArray(opts.calendars) ? opts.calendars : parseCalendarList(env);
  if (calendars.length === 0) {
    return {
      ok: false,
      digestHex,
      otsBytes: null,
      calendarUrl: null,
      status: 'disabled',
      reason: 'opentimestamps disabilitato o nessun calendario configurato',
    };
  }
  const fetchImpl = opts.fetch || env.OTS_FETCH || (typeof fetch === 'function' ? fetch : null);
  if (typeof fetchImpl !== 'function') {
    return {
      ok: false,
      digestHex,
      otsBytes: null,
      calendarUrl: null,
      status: 'unavailable',
      reason: 'fetch non disponibile nel runtime',
    };
  }
  const timeoutMs = Number(env.OTS_TIMEOUT_MS) > 0 ? Number(env.OTS_TIMEOUT_MS) : 3500;
  let lastError = null;
  for (const cal of calendars) {
    try {
      const calResp = await postDigestToCalendar(cal, digest32, fetchImpl, timeoutMs);
      if (!calResp || calResp.length === 0) {
        lastError = `risposta vuota o HTTP non-2xx da ${cal}`;
        continue;
      }
      const otsBytes = buildOtsProof(digest32, calResp);
      const check = await verifyOtsOfflineDigest(otsBytes, digest32);
      if (!check.ok) {
        lastError = `proof non valido da ${cal}: ${check.reason}`;
        continue;
      }
      return {
        ok: true,
        digestHex,
        otsBytes,
        calendarUrl: cal,
        status: check.attestationType || 'pending',
        reason: null,
      };
    } catch (e) {
      lastError = String((e && e.message) || e);
    }
  }
  return {
    ok: false,
    digestHex,
    otsBytes: null,
    calendarUrl: null,
    status: 'unavailable',
    reason: lastError || 'calendari OTS non raggiungibili',
  };
}

export function buildOtsVerificationReadme({
  manifestEntry = 'manifest.json',
  otsEntry = 'manifest.json.ots',
  digestHex,
  status,
  calendarUrl = null,
}) {
  const lines = [
    'VERIFICA CRIPTOGRAFICA OPENTIMESTAMPS (OFFLINE / PUBBLICA)',
    '========================================================',
    '',
    `1. Impronta SHA-256 di ${manifestEntry}:`,
    `   ${digestHex}`,
    '',
    `2. Stato timestamp al momento dell'export: ${status}`,
  ];
  if (calendarUrl) {
    lines.push(`   Calendario pubblico interrogato (solo digest 32 byte, zero PII): ${calendarUrl}`);
  }
  lines.push(
    '',
    '3. Verifica locale SHA-256 (senza rete):',
    `   - Linux/macOS: sha256sum ${manifestEntry}`,
    `   - Windows:     certutil -hashfile ${manifestEntry} SHA256`,
    "   L'hash deve coincidere al 100% con il valore al punto 1.",
    '',
    `4. Verifica prova OpenTimestamps (${otsEntry}):`,
    `   - CLI ufficiale: ots verify ${otsEntry}`,
    `   - Aggiornamento attestazione Bitcoin (se 'pending'): ots upgrade ${otsEntry}`,
    '   - Verifica web (solo hash locale nel browser): https://opentimestamps.org',
    '',
    '5. Privacy / Zero-Knowledge:',
    '   Nessun contenuto cifrato, nome file, email o identificativo viene mai inviato',
    '   ai server OpenTimestamps: viene trasmesso esclusivamente il digest SHA-256 (32 byte).',
    '',
  );
  return lines.join('\n');
}
