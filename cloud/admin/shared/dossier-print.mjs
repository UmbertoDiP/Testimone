
// Testimone A16 — Vista stampabile del fascicolo (motore puro, zero dipendenze DOM/rete).
// Produce l'HTML completo per `about:blank` + `window.print()` con copertina, indice numerato,
// timeline con SHA-256 abbreviato (12 char) e nota di verifica / chainRoot del manifest.

function esc(v) {
  return String(v == null ? '' : v)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

export function shortHash(hash, len = 12) {
  const s = String(hash == null ? '' : hash).trim();
  if (!s) return 'n/d';
  return s.slice(0, Math.max(1, Number(len) || 12));
}

function fmtBytes(bytes) {
  const n = Number(bytes);
  if (!Number.isFinite(n) || n < 0) return 'n/d';
  if (n < 1024) return n + ' B';
  if (n < 1024 * 1024) return (n / 1024).toFixed(1) + ' KB';
  return (n / (1024 * 1024)).toFixed(2) + ' MB';
}

function fmtTimestamp(at) {
  if (at == null || at === '') return 'n/d';
  const d = new Date(typeof at === 'number' ? at : String(at).replace(' ', 'T'));
  if (Number.isNaN(d.getTime())) return String(at);
  return d.toISOString().replace('T', ' ').slice(0, 19) + ' UTC';
}

function defaultPeriod(items, range) {
  if (range && range.from && range.to) return `${range.from} -> ${range.to}`;
  const days = items.map((it) => it && it.day).filter(Boolean).sort();
  if (!days.length) return 'n/d';
  return `${days[0]} -> ${days[days.length - 1]}`;
}

export function buildDossierPrintHtml({
  subject = 'Fascicolo probatorio Testimone',
  counterparty = 'Non specificata',
  period = null,
  range = null,
  items = [],
  manifest = null,
  generatedAt = null,
  labels = {},
} = {}) {
  const L = {
    emptyText: labels.printEmpty || 'nessun elemento nel periodo',
    coverTag: labels.printCoverTag || 'ESTRATTO FASCICOLO DIGITALE — VERIFICA INTEGRITÀ',
    subjectLabel: labels.printSubjectLabel || 'Oggetto',
    counterpartyLabel: labels.printCounterpartyLabel || 'Controparte',
    periodLabel: labels.printPeriodLabel || 'Periodo di riferimento',
    totalLabel: labels.printTotalLabel || 'Totale elementi',
    dateLabel: labels.printDateLabel || 'Data estrazione',
    indexTitle: labels.printIndexTitle || 'Indice numerato degli allegati',
    timelineTitle: labels.printTimelineTitle || 'Timeline cronologica e impronte SHA-256',
    verifyNote:
      labels.printVerifyNote ||
      'Nota di verifica: ogni impronta SHA-256 (abbreviata a 12 caratteri esadecimali) corrisponde all’impronta integrale registrata nel manifest.json del pacchetto cifrato originale.',
  };

  const list = Array.isArray(items) ? items.filter(Boolean).slice() : [];
  list.sort((a, b) => {
    const ta = new Date(a.at || a.day || 0).getTime() || 0;
    const tb = new Date(b.at || b.day || 0).getTime() || 0;
    return ta - tb;
  });

  const resolvedPeriod = period || defaultPeriod(list, range);
  const generatedStr = fmtTimestamp(generatedAt || new Date().toISOString());
  const chainRoot =
    (manifest && (manifest.chainRoot || manifest.rootHash || manifest.manifestSha256 || manifest.sha256)) || null;

  const indexRows = list
    .map((it, idx) => {
      const num = idx + 1;
      const title = it.mediaName || it.thread || it.id || `Elemento #${num}`;
      const type = it.mediaKind || it.kind || it.channel || 'elemento';
      const origin = it.channel || it.source || 'vault';
      const hash = it.sha256 || (it.manifestEntry && it.manifestEntry.sha256) || null;
      return `<tr>
        <td class="num">${num}</td>
        <td>${esc(title)}</td>
        <td>${esc(type)}</td>
        <td>${esc(origin)}</td>
        <td class="mono">${esc(shortHash(hash, 12))}</td>
      </tr>`;
    })
    .join('');

  const timelineRows = list
    .map((it, idx) => {
      const num = idx + 1;
      const when = fmtTimestamp(it.at || it.day);
      const type = it.mediaKind || it.kind || 'elemento';
      const origin = `${it.channel || 'vault'}${it.thread ? ' — ' + it.thread : ''}`;
      const size = fmtBytes(it.sizeBytes);
      const hash = it.sha256 || (it.manifestEntry && it.manifestEntry.sha256) || null;
      const hash12 = shortHash(hash, 12);
      return `<tr>
        <td class="num">${num}</td>
        <td class="nowrap">${esc(when)}</td>
        <td>${esc(type)}</td>
        <td>${esc(origin)}</td>
        <td class="num nowrap">${esc(size)}</td>
        <td class="mono">${esc(hash12)}</td>
      </tr>`;
    })
    .join('');

  const bodyContent =
    list.length === 0
      ? `<section class="empty-box" role="status">
          <h2>Stato del fascicolo</h2>
          <p class="empty-msg">${esc(L.emptyText)}</p>
        </section>`
      : `<section class="section-block">
          <h2>1. ${esc(L.indexTitle)}</h2>
          <table class="dossier-table" data-dossier-index>
            <thead>
              <tr>
                <th class="num">#</th>
                <th>Elemento / File</th>
                <th>Tipo</th>
                <th>Origine</th>
                <th>SHA-256 (12)</th>
              </tr>
            </thead>
            <tbody>${indexRows}</tbody>
          </table>
        </section>
        <section class="section-block page-break">
          <h2>2. ${esc(L.timelineTitle)}</h2>
          <table class="dossier-table" data-dossier-timeline>
            <thead>
              <tr>
                <th class="num">#</th>
                <th>Data / Ora</th>
                <th>Tipo</th>
                <th>Origine</th>
                <th class="num">Dimensione</th>
                <th>SHA-256 (12)</th>
              </tr>
            </thead>
            <tbody>${timelineRows}</tbody>
          </table>
        </section>`;

  const footerHashHtml = chainRoot
    ? `<div class="chain-root"><strong>ChainRoot / Manifest SHA-256:</strong> <span class="mono">${esc(chainRoot)}</span></div>`
    : `<div class="chain-root"><strong>ChainRoot / Manifest SHA-256:</strong> <span>non presente nel manifest</span></div>`;

  return `<!doctype html>
<html lang="it">
<head>
<meta charset="utf-8">
<title>${esc(subject)} — Report Stampa</title>
<style>
  @page { size: A4; margin: 14mm; }
  * { box-sizing: border-box; }
  html, body {
    margin: 0; padding: 0;
    background: #ffffff; color: #000000;
    font: 11pt/1.45 "Segoe UI", Arial, sans-serif;
  }
  .print-header, .print-footer { display: none; }
  @media print {
    .print-header {
      display: flex; justify-content: space-between;
      font-size: 8.5pt; color: #333333;
      border-bottom: 1px solid #000000; padding-bottom: 4mm; margin-bottom: 6mm;
    }
    .print-footer {
      display: block;
      margin-top: 8mm; padding-top: 4mm;
      border-top: 1px solid #000000;
      font-size: 8.5pt; color: #111111;
    }
    .page-break { break-before: page; page-break-before: always; }
  }
  .cover {
    border: 1.5pt solid #000000;
    padding: 8mm;
    margin-bottom: 8mm;
  }
  .cover-tag {
    font-size: 8.5pt; font-weight: 700; letter-spacing: 0.6pt;
    text-transform: uppercase; margin: 0 0 3mm;
  }
  .cover h1 {
    font-size: 18pt; line-height: 1.2; margin: 0 0 5mm;
  }
  .meta-grid {
    width: 100%; border-collapse: collapse;
  }
  .meta-grid th, .meta-grid td {
    text-align: left; padding: 2.5mm 3mm;
    border: 0.5pt solid #444444; font-size: 10pt;
  }
  .meta-grid th { width: 34%; background: #f2f2f2; font-weight: 700; }
  .section-block { margin-bottom: 8mm; }
  h2 {
    font-size: 13pt; margin: 0 0 3mm;
    border-bottom: 1pt solid #000000; padding-bottom: 1.5mm;
  }
  .dossier-table {
    width: 100%; border-collapse: collapse; font-size: 9.5pt;
  }
  .dossier-table th, .dossier-table td {
    border: 0.5pt solid #333333; padding: 2mm 2.5mm;
    text-align: left; vertical-align: top; overflow-wrap: anywhere;
  }
  .dossier-table th { background: #eeeeee; font-weight: 700; }
  .num { text-align: right; font-variant-numeric: tabular-nums; white-space: nowrap; }
  .nowrap { white-space: nowrap; }
  .mono { font-family: ui-monospace, Consolas, monospace; font-size: 9pt; }
  .empty-box {
    border: 1pt solid #000000; padding: 8mm; text-align: center; margin: 6mm 0;
  }
  .empty-msg { font-size: 12pt; font-weight: 700; margin: 2mm 0 0; }
  .verify-box {
    margin-top: 6mm; padding: 3mm 4mm;
    border: 0.75pt solid #000000; background: #f9f9f9; font-size: 9pt;
  }
  .chain-root { margin-top: 2mm; word-break: break-all; }
</style>
</head>
<body>
  <header class="print-header">
    <span>Testimone — Report Fascicolo</span>
    <span>${esc(generatedStr)}</span>
  </header>

  <section class="cover">
    <p class="cover-tag">${esc(L.coverTag)}</p>
    <h1>${esc(subject)}</h1>
    <table class="meta-grid">
      <tr><th>${esc(L.subjectLabel)}</th><td>${esc(subject)}</td></tr>
      <tr><th>${esc(L.counterpartyLabel)}</th><td>${esc(counterparty)}</td></tr>
      <tr><th>${esc(L.periodLabel)}</th><td>${esc(resolvedPeriod)}</td></tr>
      <tr><th>${esc(L.totalLabel)}</th><td>${list.length}</td></tr>
      <tr><th>${esc(L.dateLabel)}</th><td>${esc(generatedStr)}</td></tr>
    </table>
  </section>

  ${bodyContent}

  <aside class="verify-box">
    <div>${esc(L.verifyNote)}</div>
    ${footerHashHtml}
  </aside>

  <footer class="print-footer">
    <div>Documento generato localmente dal pannello Testimone senza trasmissione esterna.</div>
    ${footerHashHtml}
  </footer>
</body>
</html>`;
}
