#!/usr/bin/env node
// Testimone — registra la versione DAVVERO servita dal pannello nella tabella D1 `versions` del Worker.
//
// Perche' esiste (R-897): la tabella restava vuota e il pannello mostrava "Versioni 0" mentre la
// produzione serviva la 0.1.3. Questo e' il percorso REALE di registrazione: lo lancia la release CI
// (dopo il build) e lo lancia l'admin dopo un deploy del pannello fatto a mano.
//
// Sorgente unica della versione = cloud/admin/version.json (mai un numero scritto qui).
// Token admin: SOLO da env TESTIMONE_ADMIN_TOKEN (mai nel repo, mai in un argomento, mai stampato).
//
// Uso:
//   TESTIMONE_ADMIN_TOKEN=<sessione admin> node scripts/register-version.mjs
//   TESTIMONE_ADMIN_TOKEN=<sessione admin> node scripts/register-version.mjs --dry-run
//   node scripts/register-version.mjs --file <path> --api <url> [--channel production]
//
// Exit: 0 = registrata/aggiornata e verificata (idempotente), 1 = rifiuto o verifica fallita,
//       2 = uso errato / file non leggibile.

import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const DEFAULT_API = "https://testimone-api.dipuortoumberto.workers.dev";
const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");

// version.json descrive la SUPERFICIE ('cloud-panel'); la tabella parla di CANALE di distribuzione.
// La mappa e' l'unico posto che cambia: un canale nuovo = una voce, mai un ramo nel motore.
const CHANNEL_MAP = { "cloud-panel": "production", production: "production", stable: "stable", beta: "beta" };

function parseArgs(argv) {
  const out = { dryRun: false, file: path.join(ROOT, "cloud", "admin", "version.json"), api: DEFAULT_API, channel: null };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === "--dry-run") out.dryRun = true;
    else if (a === "--file") out.file = path.resolve(argv[++i] || "");
    else if (a === "--api") out.api = String(argv[++i] || "").trim();
    else if (a === "--channel") out.channel = String(argv[++i] || "").trim();
    else if (a === "--help" || a === "-h") out.help = true;
    else {
      console.error("argomento non riconosciuto: " + a);
      process.exit(2);
    }
  }
  return out;
}

// Stesso codice-version della CI (0.1.3 -> 103) e del Worker: un unico modo di derivare il build.
function buildFromVersion(version) {
  const m = /^(\d+)\.(\d+)\.(\d+)/.exec(String(version || ""));
  if (!m) return 0;
  return Number(m[1]) * 10000 + Number(m[2]) * 100 + Number(m[3]);
}

function resolveChannel(explicit, source) {
  if (explicit) return explicit;
  const mapped = CHANNEL_MAP[String(source || "").trim()];
  return mapped || "production";
}

async function main() {
  const args = parseArgs(process.argv.slice(2));
  if (args.help) {
    console.log("node scripts/register-version.mjs [--dry-run] [--file <version.json>] [--api <url>] [--channel <canale>]");
    return 0;
  }
  if (!args.api) {
    console.error("--api vuoto: serve l'URL del Worker");
    return 2;
  }

  let doc;
  try {
    doc = JSON.parse(fs.readFileSync(args.file, "utf8"));
  } catch (e) {
    console.error("version.json non leggibile: " + args.file + " (" + String((e && e.message) || e) + ")");
    return 2;
  }
  if (!doc || typeof doc.version !== "string" || !doc.version.trim()) {
    console.error("version.json senza 'version'");
    return 2;
  }

  const body = {
    channel: resolveChannel(args.channel, doc.channel),
    version: doc.version.trim(),
    build: buildFromVersion(doc.version),
    publishedAt: doc.builtAt || new Date().toISOString(),
    minSupported: doc.minSupported || null,
  };

  const url = String(args.api).replace(/\/+$/, "") + "/api/versions";
  console.log("versione da registrare: " + body.channel + " " + body.version + " (build " + body.build + ")");

  if (args.dryRun) {
    console.log("dry-run: nessun POST eseguito verso " + url);
    console.log(JSON.stringify(body, null, 2));
    return 0;
  }

  const token = String(process.env.TESTIMONE_ADMIN_TOKEN || "").trim();
  if (!token) {
    console.error("TESTIMONE_ADMIN_TOKEN assente: la versione non viene registrata (fail-closed)");
    return 1;
  }

  let res;
  try {
    res = await fetch(url, {
      method: "POST",
      headers: { "content-type": "application/json", authorization: "Bearer " + token },
      body: JSON.stringify(body),
    });
  } catch (e) {
    console.error("POST fallito: " + String((e && e.message) || e));
    return 1;
  }
  // Il token non si stampa mai: solo lo stato HTTP e la versione.
  if (!res.ok) {
    console.error("registrazione rifiutata: HTTP " + res.status);
    return 1;
  }
  const saved = await res.json().catch(() => ({}));
  console.log("registrata: " + body.channel + " " + body.version + " (HTTP " + res.status
    + ", duplicate=" + Boolean(saved && saved.duplicate) + ")");

  // Verifica a 2 segnali: POST accettato + GET che riflette la riga.
  let check;
  try {
    check = await fetch(url, { headers: { authorization: "Bearer " + token } });
  } catch (e) {
    console.error("verifica GET fallita: " + String((e && e.message) || e));
    return 1;
  }
  if (!check.ok) {
    console.error("verifica GET rifiutata: HTTP " + check.status);
    return 1;
  }
  const list = await check.json().catch(() => ({}));
  const found = (list && Array.isArray(list.rows) ? list.rows : [])
    .some((r) => r && r.channel === body.channel && r.version === body.version);
  if (!found) {
    console.error("verifica fallita: la versione " + body.version + " non risulta in GET /api/versions");
    return 1;
  }
  console.log("verifica OK: " + body.version + " presente in /api/versions (totale " + list.total + ")");
  return 0;
}

main().then((code) => process.exit(code)).catch((e) => {
  console.error("errore inatteso: " + String((e && e.message) || e));
  process.exit(1);
});
