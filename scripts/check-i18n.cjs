// Gate di parita' delle traduzioni: ogni locale deve avere le stesse chiavi dell'italiano e gli
// stessi segnaposto. Gira in CI prima della build, cosi' una lingua a meta' non arriva in release.
const fs = require("node:fs");
const path = require("node:path");

const RES = path.join(__dirname, "..", "app", "src", "main", "res");
const ENTRY = /<string name="([^"]+)"([^>]*)>([\s\S]*?)<\/string>/g;
const PLACEHOLDER = /%(\d+)\$[sd]|%[sd]/g;

function read(file) {
  const text = fs.readFileSync(file, "utf8");
  const out = new Map();
  for (const m of text.matchAll(ENTRY)) out.set(m[1], m[3]);
  return out;
}

function placeholders(value) {
  return [...value.matchAll(PLACEHOLDER)].map((m) => m[0]).sort().join(",");
}

const base = read(path.join(RES, "values", "strings.xml"));
const folders = fs
  .readdirSync(RES)
  .filter((d) => d.startsWith("values-"))
  .sort();

const problems = [];
for (const folder of folders) {
  const file = path.join(RES, folder, "strings.xml");
  if (!fs.existsSync(file)) continue;
  const locale = read(file);
  for (const key of base.keys()) {
    if (!locale.has(key)) {
      problems.push(`${folder}: manca ${key}`);
      continue;
    }
    if (!locale.get(key).trim()) problems.push(`${folder}: ${key} vuoto`);
    if (placeholders(base.get(key)) !== placeholders(locale.get(key))) {
      problems.push(`${folder}: ${key} segnaposto diversi`);
    }
  }
  for (const key of locale.keys()) {
    if (!base.has(key)) problems.push(`${folder}: chiave estranea ${key}`);
  }
}

if (problems.length) {
  console.error(`i18n: ${problems.length} problemi`);
  for (const p of problems.slice(0, 20)) console.error("  " + p);
  process.exit(1);
}
console.log(`i18n: ${folders.length} locale, ${base.size} chiavi, parita' e segnaposto OK`);
