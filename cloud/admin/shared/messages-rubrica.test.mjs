import test from 'node:test';
import assert from 'node:assert/strict';
import { SECTIONS_MAP } from './sections.mjs';
import { messagesDynamicHtml } from './render.mjs';

test('canale Rubrica: tab con conteggio e righe nome + numero', () => {
  const data = {
    calls: [],
    whatsapp: [],
    contacts: [
      { id: 'contact-0', channel: 'contacts', thread: 'Mario Rossi', sender: '+393331112222', body: 'Cantiere Nord', mediaKind: 'text', sizeBytes: 0, hasBlob: false },
      { id: 'contact-1', channel: 'contacts', thread: 'Luca Bianchi', sender: '+393334445555', body: '', mediaKind: 'text', sizeBytes: 0, hasBlob: false },
    ],
  };
  const html = messagesDynamicHtml(data, SECTIONS_MAP, { unlocked: true, channel: 'contacts', filters: { contacts: 'all' }, activePlayer: null });
  assert.match(html, /data-msg-channel="contacts"/);
  assert.match(html, /Rubrica/);
  assert.match(html, /Mario Rossi/);
  assert.match(html, /\+393331112222/);
  assert.match(html, /Cantiere Nord/);
  assert.match(html, /Luca Bianchi/);
});

test('canale Rubrica vuoto: messaggio esplicito, nessuna riga inventata', () => {
  const html = messagesDynamicHtml(
    { calls: [], whatsapp: [], contacts: [] },
    SECTIONS_MAP,
    { unlocked: true, channel: 'contacts', filters: { contacts: 'all' }, activePlayer: null },
  );
  assert.match(html, /nessun contatto nel backup/);
  assert.doesNotMatch(html, /data-msg-row=/);
});
