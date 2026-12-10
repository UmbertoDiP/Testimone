// Etichetta di contatto per il pannello: stessa regola dell'app.
// Precedenza: nome dalla rubrica, numero di telefono, titolo del thread. Un'etichetta generica
// ("WhatsApp", "Chiamata", "Sconosciuto") non e' un nome: se esiste un numero vince il numero.

export const UNKNOWN_CONTACT = 'Numero sconosciuto';

const GENERIC = new Set([
  'whatsapp', 'whatsapp business', 'chat', 'contatto', 'contact',
  'chiamata', 'chiamata registrata', 'call', 'recorded call',
  'sconosciuto', 'sconosciuta', 'sconosciuti', 'unknown', 'unknown number',
  'numero sconosciuto', 'sim', 'voip', 'rec', 'messaggio', 'message',
]);

function keyOf(value) {
  if (typeof value !== 'string') return '';
  return value
    .trim()
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim();
}

export function isGenericContactLabel(value) {
  const key = keyOf(value);
  if (!key) return true;
  if (GENERIC.has(key)) return true;
  return key.startsWith('com ') || key.startsWith('org ');
}

function useful(value) {
  if (typeof value !== 'string') return null;
  const clean = value.trim();
  if (!clean || isGenericContactLabel(clean)) return null;
  return clean;
}

export function contactLabel({ contactName, phoneNumber, thread, sender, fallback = UNKNOWN_CONTACT } = {}) {
  return useful(contactName) || useful(phoneNumber) || useful(thread) || useful(sender) || fallback;
}
