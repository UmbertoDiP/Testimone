
// Architettura informativa unificata tra pannello web e schermate dell'app Android: pura, senza DOM.

export const GROUPS = Object.freeze([
  Object.freeze({ id: 'mine', label: 'I miei dati' }),
  Object.freeze({ id: 'platform', label: 'Piattaforma' }),
]);

// I nomi icona corrispondono alle voci censite in C:\Users\umber\Documents\MyProjects\08-mobile-apps\Testimone\cloud\admin\shared\icons.mjs.
export const LAYOUT_TABS = Object.freeze([
  Object.freeze({ id: 'calendario', group: 'mine', label: 'Calendario', icon: 'calendar', roles: Object.freeze(['user', 'admin']), app: 'VaultScreen' }),
  Object.freeze({ id: 'messaggi', group: 'mine', label: 'Messaggi', icon: 'message-square', roles: Object.freeze(['user', 'admin']), app: 'MessagesScreen' }),
  Object.freeze({ id: 'archivio', group: 'mine', label: 'Archivio', icon: 'archive', roles: Object.freeze(['user', 'admin']), app: 'ArchiveScreen' }),
  Object.freeze({ id: 'persone', group: 'mine', label: 'Persone', icon: 'users', roles: Object.freeze(['user', 'admin']), app: 'FoldersScreen' }),
  Object.freeze({ id: 'dispositivi', group: 'mine', label: 'Dispositivi', icon: 'server', roles: Object.freeze(['user', 'admin']), app: 'DevicesScreen' }),
  Object.freeze({ id: 'premium', group: 'mine', label: 'Premium', icon: 'credit-card', roles: Object.freeze(['user', 'admin']), app: 'PremiumSheet' }),
  Object.freeze({ id: 'guida', group: 'mine', label: 'Guida', icon: 'circle-help', roles: Object.freeze(['user', 'admin']), app: 'GuideScreen' }),
  Object.freeze({ id: 'panoramica', group: 'platform', label: 'Panoramica', icon: 'layout-dashboard', roles: Object.freeze(['admin']), app: 'AdminOverviewScreen' }),
  Object.freeze({ id: 'account', group: 'platform', label: 'Account', icon: 'users', roles: Object.freeze(['admin']), app: 'AdminAccountsScreen' }),
  Object.freeze({ id: 'backup', group: 'platform', label: 'Backup', icon: 'database', roles: Object.freeze(['admin']), app: 'AdminBackupScreen' }),
  Object.freeze({ id: 'versioni', group: 'platform', label: 'Versioni', icon: 'folder-git-2', roles: Object.freeze(['admin']), app: 'AdminVersionsScreen' }),
  Object.freeze({ id: 'incidenti', group: 'platform', label: 'Incidenti', icon: 'triangle-alert', roles: Object.freeze(['admin']), app: 'AdminIncidentsScreen' }),
]);

const DEFAULT_TAB = 'calendario';

function normalizeRole(role) {
  return role === 'admin' ? 'admin' : 'user';
}

export function tabsForRole(role = 'user') {
  const r = normalizeRole(role);
  return LAYOUT_TABS
    .filter((tab) => tab.roles.includes(r))
    .map((tab) => ({ ...tab, roles: [...tab.roles] }));
}

export function groupOf(tabId) {
  if (typeof tabId !== 'string') return null;
  const key = tabId.trim();
  const found = LAYOUT_TABS.find((tab) => tab.id === key);
  return found ? found.group : null;
}

// Una voce riservata o sconosciuta ripiega sempre sulla vista principale visibile a tutti.
export function normalizeTab(tabId, role = 'user') {
  if (typeof tabId !== 'string') return DEFAULT_TAB;
  const key = tabId.trim();
  const visible = tabsForRole(role);
  return visible.some((tab) => tab.id === key) ? key : DEFAULT_TAB;
}

export function groupTabs(role = 'user') {
  const visible = tabsForRole(role);
  return GROUPS
    .map((g) => ({
      group: g.id,
      label: g.label,
      tabs: visible.filter((tab) => tab.group === g.id),
    }))
    .filter((section) => section.tabs.length > 0);
}
