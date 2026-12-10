import test from 'node:test';
import assert from 'node:assert/strict';
import { contactLabel, isGenericContactLabel, UNKNOWN_CONTACT } from './contact-label.mjs';

test('contactLabel: nome + numero, vince il nome', () => {
  assert.equal(
    contactLabel({ contactName: 'Luca Bianchi', phoneNumber: '+39 333 123 4567' }),
    'Luca Bianchi',
  );
});

test('contactLabel: solo numero, il numero fa da nome', () => {
  assert.equal(contactLabel({ phoneNumber: '+39 333 123 4567' }), '+39 333 123 4567');
});

test('contactLabel: etichetta generica non batte il numero', () => {
  for (const generic of ['WhatsApp', 'Chiamata', 'Sconosciuto', 'Chiamata registrata', 'SIM', 'VOIP', 'com.whatsapp']) {
    assert.equal(isGenericContactLabel(generic), true, `atteso generico: ${generic}`);
    assert.equal(
      contactLabel({ contactName: generic, phoneNumber: '+39 333 123 4567', thread: generic }),
      '+39 333 123 4567',
    );
  }
});

test('contactLabel: thread WhatsApp quando manca il numero', () => {
  assert.equal(contactLabel({ thread: 'Cantiere Nord' }), 'Cantiere Nord');
});

test('contactLabel: niente di niente, ultima risorsa', () => {
  assert.equal(contactLabel({}), UNKNOWN_CONTACT);
  assert.equal(contactLabel({ contactName: '  ', phoneNumber: null, thread: '' }), UNKNOWN_CONTACT);
});

test('contactLabel: nomi veri non sono generici', () => {
  assert.equal(isGenericContactLabel('Luca Bianchi'), false);
  assert.equal(isGenericContactLabel('Mamma'), false);
});
