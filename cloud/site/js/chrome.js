/* Chrome condiviso Testimone: tema, i18n (solo IT attivo), menu mobile, lingua, drawer supporto,
   sezione recensioni condizionale (Regola 162) e bottone Torna su (Regola 122.7). */
(function () {
  'use strict';

  var THEME_KEY = 'testimone-theme';
  var LEGACY_THEME_KEY = 'testimone.theme';
  var LANG_KEY = 'testimone.lang';
  var root = document.documentElement;
  var dict = null;

  function lookup(obj, path) {
    if (!obj || !path) return null;
    var parts = String(path).split('.');
    var cur = obj;
    for (var i = 0; i < parts.length; i += 1) {
      if (cur && Object.prototype.hasOwnProperty.call(cur, parts[i])) {
        cur = cur[parts[i]];
      } else {
        return null;
      }
    }
    return typeof cur === 'string' ? cur : null;
  }

  function applyI18n(data) {
    dict = data;
    if (!dict) return;
    document.querySelectorAll('[data-i18n]').forEach(function (el) {
      var val = lookup(dict, el.getAttribute('data-i18n'));
      if (val !== null) el.textContent = val;
    });
    document.querySelectorAll('[data-i18n-aria]').forEach(function (el) {
      var val = lookup(dict, el.getAttribute('data-i18n-aria'));
      if (val !== null) el.setAttribute('aria-label', val);
    });
    document.querySelectorAll('[data-i18n-alt]').forEach(function (el) {
      var val = lookup(dict, el.getAttribute('data-i18n-alt'));
      if (val !== null) el.setAttribute('alt', val);
    });
    root.lang = 'it';
    try {
      localStorage.setItem(LANG_KEY, 'it');
    } catch (e) {}
  }

  function loadDictionary() {
    var base = document.body && document.body.getAttribute('data-i18n-src');
    if (!base) return;
    fetch(base, { cache: 'no-cache' })
      .then(function (res) {
        return res.ok ? res.json() : null;
      })
      .then(function (json) {
        if (json) applyI18n(json);
      })
      .catch(function () {});
  }

  // --- Tema chiaro / scuro -----------------------------------------------------------------
  function resolveTheme(saved) {
    if (saved === 'light' || saved === 'dark') return saved;
    return window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches
      ? 'light'
      : 'dark';
  }

  function themeFromQuery() {
    try {
      var q = new URLSearchParams(window.location.search).get('theme');
      return q === 'light' || q === 'dark' ? q : null;
    } catch (e) {
      return null;
    }
  }

  function applyTheme(theme) {
    root.setAttribute('data-theme', theme);
    var meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', theme === 'light' ? '#f8fafc' : '#080b10');
    var label = theme === 'light'
      ? (lookup(dict, 'header.themeToDark') || 'Passa al tema scuro')
      : (lookup(dict, 'header.themeToLight') || 'Passa al tema chiaro');
    document.querySelectorAll('[data-theme-toggle]').forEach(function (btn) {
      btn.setAttribute('aria-label', label);
      btn.setAttribute('title', label);
    });
  }

  function initTheme() {
    var saved = null;
    try {
      saved = localStorage.getItem(THEME_KEY) || localStorage.getItem(LEGACY_THEME_KEY);
      // Migrazione una tantum: la preferenza legacy resta valida, la chiave canonica vince.
      if (saved) localStorage.setItem(THEME_KEY, saved);
    } catch (e) {}
    var fromQuery = themeFromQuery();
    if (fromQuery) {
      saved = fromQuery;
      try { localStorage.setItem(THEME_KEY, fromQuery); } catch (e) {}
    }
    applyTheme(resolveTheme(saved));
    document.querySelectorAll('[data-theme-toggle]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var next = root.getAttribute('data-theme') === 'light' ? 'dark' : 'light';
        try {
          localStorage.setItem(THEME_KEY, next);
        } catch (e) {}
        applyTheme(next);
      });
    });
  }

  // --- Popover lingua (solo italiano attivo; pipeline @genoma/i18n per le altre) -----------
  function initLangMenu() {
    var btn = document.querySelector('[data-lang-toggle]');
    var popover = document.getElementById('lang-popover');
    if (!btn || !popover) return;

    function close() {
      popover.hidden = true;
      btn.setAttribute('aria-expanded', 'false');
    }

    function open() {
      popover.hidden = false;
      btn.setAttribute('aria-expanded', 'true');
    }

    btn.addEventListener('click', function (e) {
      e.stopPropagation();
      if (popover.hidden) open();
      else close();
    });

    popover.querySelectorAll('[data-lang-choice]').forEach(function (opt) {
      opt.addEventListener('click', function () {
        if (dict) applyI18n(dict);
        close();
      });
    });

    document.addEventListener('pointerdown', function (e) {
      if (popover.hidden) return;
      if (popover.contains(e.target) || btn.contains(e.target)) return;
      close();
    });

    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape' && !popover.hidden) {
        close();
        btn.focus();
      }
    });
  }

  // --- Menu mobile (Regole 106 e 172) ------------------------------------------------------
  function initMobileMenu() {
    var toggle = document.querySelector('[data-site-header-toggle]');
    var panel = document.getElementById('site-mobile-menu');
    if (!toggle || !panel) return;

    function close() {
      panel.hidden = true;
      toggle.setAttribute('aria-expanded', 'false');
      toggle.setAttribute('aria-label', lookup(dict, 'header.menuOpen') || 'Apri il menu');
      document.body.style.removeProperty('overflow');
    }

    function open() {
      panel.hidden = false;
      toggle.setAttribute('aria-expanded', 'true');
      toggle.setAttribute('aria-label', lookup(dict, 'header.menuClose') || 'Chiudi il menu');
      document.body.style.overflow = 'hidden';
    }

    toggle.addEventListener('click', function () {
      if (panel.hidden) open();
      else close();
    });

    panel.querySelectorAll('a').forEach(function (link) {
      link.addEventListener('click', close);
    });

    document.addEventListener('pointerdown', function (e) {
      if (panel.hidden) return;
      if (panel.contains(e.target) || toggle.contains(e.target)) return;
      close();
    });

    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape' && !panel.hidden) {
        close();
        toggle.focus();
      }
    });
  }

  // --- Drawer supporto "?" -----------------------------------------------------------------
  function initSupportDrawer() {
    var backdrop = document.getElementById('support-drawer');
    if (!backdrop) return;
    var lastTrigger = null;

    function close() {
      backdrop.hidden = true;
      document.body.style.removeProperty('overflow');
      if (lastTrigger && typeof lastTrigger.focus === 'function') lastTrigger.focus();
    }

    function open(trigger) {
      lastTrigger = trigger || null;
      var mobile = document.getElementById('site-mobile-menu');
      var toggle = document.querySelector('[data-site-header-toggle]');
      if (mobile && !mobile.hidden) {
        mobile.hidden = true;
        if (toggle) toggle.setAttribute('aria-expanded', 'false');
      }
      backdrop.hidden = false;
      document.body.style.overflow = 'hidden';
      var closeBtn = backdrop.querySelector('[data-support-close]');
      if (closeBtn) closeBtn.focus();
    }

    document.querySelectorAll('[data-support-open]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        open(btn);
      });
    });

    backdrop.querySelectorAll('[data-support-close]').forEach(function (btn) {
      btn.addEventListener('click', close);
    });

    backdrop.addEventListener('pointerdown', function (e) {
      if (e.target === backdrop) close();
    });

    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape' && !backdrop.hidden) {
        close();
      }
    });
  }

  // --- Sezione recensioni (Regola 162: assente dal DOM finche' il conteggio e' 0) -----------
  function initReviews() {
    var cfg = window.TESTIMONE_REVIEWS;
    var anchor = document.getElementById('reviews-anchor');
    if (!anchor || !cfg || !Array.isArray(cfg.items) || cfg.items.length === 0) return;

    var section = document.createElement('section');
    section.id = 'recensioni';
    section.className = 'section section-alt';
    section.setAttribute('aria-labelledby', 'reviews-heading');

    var wrap = document.createElement('div');
    wrap.className = 'wrap';

    var kicker = document.createElement('p');
    kicker.className = 'kicker';
    kicker.textContent = lookup(dict, 'reviews.kicker') || 'Recensioni';

    var h2 = document.createElement('h2');
    h2.id = 'reviews-heading';
    h2.textContent = lookup(dict, 'reviews.title') || 'Cosa dice chi usa Testimone';

    var grid = document.createElement('div');
    grid.className = 'grid g3';

    cfg.items.forEach(function (item) {
      if (!item || !item.text) return;
      var card = document.createElement('article');
      card.className = 'card';
      var p = document.createElement('p');
      p.textContent = String(item.text);
      card.appendChild(p);
      if (item.role) {
        var meta = document.createElement('p');
        meta.className = 'micro';
        meta.style.marginTop = '12px';
        meta.textContent = String(item.role);
        card.appendChild(meta);
      }
      grid.appendChild(card);
    });

    if (!grid.children.length) return;
    wrap.appendChild(kicker);
    wrap.appendChild(h2);
    wrap.appendChild(grid);
    section.appendChild(wrap);
    anchor.replaceWith(section);
  }

  // --- Ombra header + Torna su (Regola 122.7) ----------------------------------------------
  function initScrollChrome() {
    var headerRoot = document.querySelector('[data-slot="site-header-root"]');
    var backBtn = document.querySelector('[data-testid="back-to-top"]');

    function onScroll() {
      var y = window.scrollY || window.pageYOffset || 0;
      if (headerRoot) {
        headerRoot.classList.toggle('is-scrolled', y > 8);
      }
      if (backBtn) {
        backBtn.classList.toggle('is-visible', y > 400);
      }
    }

    if (backBtn) {
      backBtn.addEventListener('click', function () {
        var reduced = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
        window.scrollTo({ top: 0, behavior: reduced ? 'auto' : 'smooth' });
      });
    }

    onScroll();
    window.addEventListener('scroll', onScroll, { passive: true });
  }

  document.addEventListener('DOMContentLoaded', function () {
    initTheme();
    initLangMenu();
    initMobileMenu();
    initSupportDrawer();
    initReviews();
    initScrollChrome();
    loadDictionary();
    var year = document.getElementById('year');
    if (year) year.textContent = String(new Date().getFullYear());
  });
})();

