// Testimone — conservazione temporanea della VMK SOLO in memoria (mai su disco / localStorage).
// Al logout o chiusura tab la chiave viene azzerata (wipe).

let activeSession = null;

export function setVaultKey({ vmk, epoch }) {
  clearVaultKey();
  if (!(vmk instanceof Uint8Array) || vmk.length !== 32) {
    throw new Error('VMK non valida');
  }
  activeSession = {
    vmk: new Uint8Array(vmk),
    epoch: Number(epoch) || 1,
    unlockedAt: Date.now(),
  };
}

export function getVaultKey() {
  return activeSession ? { vmk: activeSession.vmk, epoch: activeSession.epoch } : null;
}

export function isVaultUnlocked() {
  return Boolean(activeSession && activeSession.vmk);
}

/** Wipe deterministico della VMK in memoria. */
export function clearVaultKey() {
  if (activeSession && activeSession.vmk instanceof Uint8Array) {
    activeSession.vmk.fill(0);
  }
  activeSession = null;
}

