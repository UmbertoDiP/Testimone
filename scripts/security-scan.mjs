#!/usr/bin/env node
// Presidio di pubblicazione (regola 189): segreti e PII fuori dal repo pubblico e dall'APK.
// Scansiona file tracciati, storia git e (opzionale) l'artefatto pubblicato.
// Zero dipendenze. Uso: node scripts/security-scan.mjs [--ref <ref>] [--apk <file>] [--json] [--self-test]
// Exit: 0 = pulito, 1 = rilievi, 2 = errore (fonte non interrogabile).

import { execFileSync } from 'node:child_process'
import { readFileSync, existsSync } from 'node:fs'
import { userInfo } from 'node:os'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const ROOT = resolve(HERE, '..')

// Mappa dei pattern: una voce per classe di segreto. I valori veri non vivono qui.
const SECRETS = [
  { id: 'private_key', re: /BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY/g },
  { id: 'google_api_key', re: /AIza[0-9A-Za-z_-]{35}/g },
  { id: 'stripe_live', re: /sk_live_[0-9A-Za-z]{16,}/g },
  { id: 'stripe_webhook', re: /whsec_[0-9A-Za-z]{16,}/g },
  { id: 'github_token', re: /ghp_[0-9A-Za-z]{20,}/g },
  { id: 'slack_token', re: /xox[baprs]-[0-9A-Za-z-]{10,}/g },
  { id: 'aws_key', re: /AKIA[0-9A-Z]{16}/g },
]

// File che non devono mai essere tracciati in un repo pubblico.
const SENSITIVE_FILE = /(?:^|\/)(?:\.env(?:\.(?!example$).+)?|id_rsa|google-services\.json|.+\.(?:jks|keystore|p12|pem|pfx))$/i

function git(args, opts = {}) {
  return execFileSync('git', args, { cwd: ROOT, encoding: 'utf8', maxBuffer: 256 * 1024 * 1024, ...opts })
}

function mask(value) {
  const s = String(value)
  return s.length <= 8 ? s[0] + '***' : s.slice(0, 4) + '***' + s.slice(-2)
}

function ownerIdentities() {
  const out = []
  for (const key of ['user.email', 'user.name']) {
    try {
      const v = git(['config', '--get', key]).trim()
      if (v) out.push({ id: key === 'user.email' ? 'owner_email' : 'owner_name', value: v })
    } catch {
      // Nessuna identita' configurata: si scansionano solo i segreti.
    }
  }
  // In CI il git config e' generico: l'autore dell'ultimo commit e' comunque il titolare.
  try {
    const email = git(['log', '-1', '--format=%ae']).trim()
    const name = git(['log', '-1', '--format=%an']).trim()
    if (email) out.push({ id: 'owner_email', value: email })
    if (name) out.push({ id: 'owner_name', value: name })
  } catch {
    // Repository senza commit: nessuna identita' da aggiungere.
  }
  const seen = new Set()
  return out.filter((o) => (seen.has(o.id + o.value) ? false : (seen.add(o.id + o.value), true)))
}

function authorizedNumbers() {
  const p = join(ROOT, '.secrets', 'testimone-test-numbers.txt')
  if (!existsSync(p)) return []
  return readFileSync(p, 'utf8')
    .split(/\r?\n/)
    .map((l) => l.replace(/[^0-9]/g, ''))
    .filter((l) => l.length >= 8)
    .map((n) => ({ id: 'test_number', value: n }))
}

function scanText(text, labels = []) {
  const hits = []
  const lines = String(text).split(/\r?\n/)
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i]
    for (const p of SECRETS) {
      p.re.lastIndex = 0
      let m
      while ((m = p.re.exec(line)) !== null) {
        hits.push({ id: p.id, line: i + 1, match: mask(m[0]) })
        if (hits.length > 5000) return hits
      }
    }
    for (const l of labels) {
      if (line.includes(l.value)) {
        hits.push({ id: l.id, line: i + 1, match: mask(l.value) })
      }
    }
  }
  return hits
}

function trackedFiles() {
  return git(['ls-files', '-z']).split('\0').filter(Boolean)
}

function scanHead(labels) {
  const hits = []
  const files = trackedFiles()
  for (const file of files) {
    if (SENSITIVE_FILE.test(file)) hits.push({ id: 'sensitive_file', file, line: 0, match: mask(file) })
    let buf
    try {
      buf = readFileSync(join(ROOT, file))
    } catch {
      continue
    }
    if (buf.length > 2 * 1024 * 1024) continue
    if (buf.includes(0)) continue
    for (const h of scanText(buf.toString('utf8'), labels)) hits.push({ ...h, source: 'head', file })
  }
  return { hits, files: files.length }
}

function scanHistory(ref, labels) {
  const text = git(['log', '-p', '--format=', ref, '--', '.'])
  const hits = scanText(text, labels).map((h) => ({ ...h, source: 'history' }))
  return { hits, commits: git(['rev-list', '--count', ref]).trim() }
}

function unzip(args) {
  return execFileSync('unzip', args, { encoding: 'latin1', maxBuffer: 256 * 1024 * 1024 })
}

function scanApk(path, labels) {
  const entries = unzip(['-Z1', path]).split(/\r?\n/).filter(Boolean)
  const hits = []
  let scanned = 0
  for (const entry of entries) {
    if (!/^classes.*\.dex$/.test(entry) && !entry.startsWith('assets/') && !entry.startsWith('res/raw/')) continue
    const data = unzip(['-p', path, entry])
    scanned++
    for (const h of scanText(data, labels)) hits.push({ ...h, source: 'apk', file: entry })
  }
  return { hits, entries: scanned }
}

function runSelfTest() {
  const fakeApiKey = 'AI' + 'za' + 'A'.repeat(35)
  const fakePem = '-----BEGIN ' + 'PRIVATE KEY-----'
  const fixture = `ok\nchiave ${fakeApiKey}\n${fakePem}\n`
  const labels = [{ id: 'test_number', value: '3331234567' }]
  const hits = scanText(fixture + 'numero 3331234567\n', labels)
  const ids = new Set(hits.map((h) => h.id))
  const clean = scanText('solo testo normale, nessun segreto\n', labels)
  const checks = [
    [ids.has('google_api_key'), 'google_api_key rilevata'],
    [ids.has('private_key'), 'private_key rilevata'],
    [ids.has('test_number'), 'numero autorizzato rilevato'],
    [clean.length === 0, 'testo pulito senza rilievi'],
    [SENSITIVE_FILE.test('.env.local'), '.env.local e sensibile'],
    [SENSITIVE_FILE.test('gradle.properties') === false, 'gradle.properties non e sensibile'],
    [SENSITIVE_FILE.test('docs/.env.example') === false, '.env.example non e sensibile'],
  ]
  let failed = 0
  for (const [ok, label] of checks) {
    console.log(`${ok ? 'PASS' : 'FAIL'}: ${label}`)
    if (!ok) failed++
  }
  if (failed) process.exit(1)
  console.log(`self-test: ${checks.length}/${checks.length} PASS`)
  process.exit(0)
}

function main() {
  const argv = process.argv.slice(2)
  if (argv.includes('--self-test')) return runSelfTest()
  const json = argv.includes('--json')
  const refIndex = argv.indexOf('--ref')
  const ref = refIndex >= 0 ? (argv[refIndex + 1] || 'HEAD') : 'HEAD'
  const apkIndex = argv.indexOf('--apk')
  const apk = apkIndex >= 0 ? resolve(argv[apkIndex + 1] || '') : null
  if (apkIndex >= 0 && (!argv[apkIndex + 1] || !existsSync(apk))) {
    console.error(`[ERRORE] APK non trovato: ${argv[apkIndex + 1] || '(mancante)'}`)
    process.exit(2)
  }

  const labels = ownerIdentities().concat(authorizedNumbers())
  const head = scanHead(labels)
  const history = scanHistory(ref, labels)
  const artifact = apk ? scanApk(apk, labels) : { hits: [], entries: 0 }
  const hits = [...head.hits, ...history.hits, ...artifact.hits]

  if (json) {
    console.log(JSON.stringify({
      ok: hits.length === 0,
      ref,
      files: head.files,
      commits: history.commits,
      apkEntries: artifact.entries,
      hits,
    }, null, 2))
  } else {
    for (const h of hits.slice(0, 50)) {
      console.log(`[${h.id}] ${h.source}${h.file ? ' ' + h.file : ''}${h.line ? ':' + h.line : ''} -> ${h.match}`)
    }
    console.log(`security-scan: ${hits.length} rilievi (HEAD ${head.files} file, storia ${ref} ${history.commits} commit${apk ? `, APK ${artifact.entries} entry` : ''})`)
  }
  if (hits.length) process.exit(1)
  console.log('OK: nessun segreto e nessuna PII')
}

main()
