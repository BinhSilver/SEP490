/* [JLAS-W0108] jpath-shinkansen.js — shared pieces of the Shinkansen look (design 09/12/2026).
 *
 * window.JpathShinkansen:
 *   stationJa(level)      KANA → 東京, N5 → 名古屋, N4 → 京都, N3 → 新大阪, N2 → 広島, N1 → 博多; else ''
 *   ticketHtml(t)         the 特急券 ticket: {brand, fromJa, fromSub, toJa, toSub, mid, depart, exam?, arrive}
 *   stampHtml(textJa)     round red stamp (済, 合格, 修了)
 *   petals(rootEl, opt?)  falling sakura petals once per root; none when the user asks for reduced motion
 * Every text goes through JpathDisplay.esc. Styles: css/pages/jpath-shinkansen.css.
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathShinkansen = api;
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var STATIONS = Object.freeze({ KANA: '東京', N5: '名古屋', N4: '京都', N3: '新大阪', N2: '広島', N1: '博多' });
  var PETALS = 12;

  var ESC = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };
  function esc(v) {
    var d = root && root.JpathDisplay;
    if (d && d.esc) return d.esc(v == null ? '' : v);
    return String(v == null ? '' : v).replace(/[&<>"']/g, function (c) { return ESC[c]; });
  }

  function stationJa(level) { return STATIONS[String(level || '').toUpperCase()] || ''; }

  function cell(label, value) { return '<span>' + esc(label) + '<b>' + esc(value) + '</b></span>'; }

  function ticketHtml(t) {
    t = t || {};
    var info = cell('Khởi hành', t.depart) + (t.exam ? cell('Ngày thi', t.exam) : '') + cell('Đến nơi', t.arrive);
    return '<div class="jp-sk-ticket">'
      + '<div class="jp-sk-ticket__top"><b lang="ja">特急券</b><span>' + esc(t.brand) + '</span></div>'
      + '<div class="jp-sk-ticket__route">'
      + '<div class="jp-sk-ticket__st" lang="ja">' + esc(t.fromJa) + '<small>' + esc(t.fromSub) + '</small></div>'
      + '<div class="jp-sk-ticket__mid" data-part="ticket-mid">' + esc(t.mid) + '</div>'
      + '<div class="jp-sk-ticket__st" lang="ja">' + esc(t.toJa) + '<small>' + esc(t.toSub) + '</small></div></div>'
      + '<div class="jp-sk-ticket__perf" aria-hidden="true"></div>'
      + '<div class="jp-sk-ticket__info">' + info + '</div></div>';
  }

  function stampHtml(textJa) { return '<span class="jp-sk-stamp" aria-hidden="true" lang="ja">' + esc(textJa) + '</span>'; }

  function petals(rootEl, opt) {
    opt = opt || {};
    if (!rootEl || rootEl.querySelector('.jp-sk-petals')) return;
    var reduce = opt.reduce != null ? opt.reduce
      : !!(root.matchMedia && root.matchMedia('(prefers-reduced-motion: reduce)').matches);
    if (reduce) return;
    var doc = opt.doc || root.document;
    var box = doc.createElement('div');
    box.className = 'jp-sk-petals';
    box.setAttribute && box.setAttribute('aria-hidden', 'true');
    for (var k = 0; k < PETALS; k++) {
      var p = doc.createElement('i');
      p.style.left = (Math.random() * 110) + '%';
      p.style.animationDuration = (9 + Math.random() * 9) + 's';
      p.style.animationDelay = (-Math.random() * 15) + 's';
      box.appendChild(p);
    }
    rootEl.appendChild(box);
  }


  // [JLAS-W0108] owner 09–10/12: navigation links/buttons get the fox-pulling-fox look (CSS .jp-sk-back/.jp-sk-prev/.jp-sk-next).
  // Text only decides the class; behaviour and handlers are untouched.
  var BACK_RE = /^(‹\s*)?(Về\s|Quay (lại|về)(\s|$))/;
  var PREV_RE = /^(‹\s*)?(Câu trước|Trang trước|Hôm trước)$/;
  var NEXT_RE = /^(Câu tiếp( theo)?|Hôm sau|Trang tiếp)(\s*›)?$/;
  function navKind(text) {
    var t = String(text || '').replace(/\s+/g, ' ').trim();
    if (BACK_RE.test(t)) return 'back';
    if (PREV_RE.test(t)) return 'prev';
    if (NEXT_RE.test(t)) return 'next';
    return null;
  }
  function decorateNav(rootEl) {
    if (!rootEl || !rootEl.querySelectorAll) return 0;
    var n = 0;
    rootEl.querySelectorAll('a, button').forEach(function (el) {
      if (el.classList.contains('jp-sk-back') || el.classList.contains('jp-sk-prev') || el.classList.contains('jp-sk-next')) return;
      if (el.querySelector('img') || el.closest('.jp-sk-nonav, nav.jlab-nav, header, footer')) return;
      var kind = navKind(el.textContent);
      if (!kind) return;
      el.classList.add('jp-sk-' + kind);
      n++;
    });
    return n;
  }
  if (root.document && root.MutationObserver) {
    var start = function () {
      var main = root.document.querySelector('main') || root.document.body;
      decorateNav(main);
      var pending = false;
      new root.MutationObserver(function () {
        if (pending) return; pending = true;
        (root.requestAnimationFrame || setTimeout)(function () { pending = false; decorateNav(main); });
      }).observe(main, { childList: true, subtree: true });
    };
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', start); else start();
  }

  return { stationJa: stationJa, ticketHtml: ticketHtml, stampHtml: stampHtml, petals: petals, STATIONS: STATIONS, navKind: navKind, decorateNav: decorateNav };
});

/* owner 15/12: the sakura burst on buttons lives in jpath-sakura.js (pages without these scripts load it too) */

/* owner 15/12: a button right under a card never touches it, whichever page drew it */
(function (root) {
  'use strict';
  var doc = root && root.document;
  if (!doc || !root.MutationObserver || root.__skGap) return;
  root.__skGap = true;
  var pending = false;
  // 15/12 owner "lệch nút": a heading with only a line under it ("5 ngày trong danh sách") counted as a card, so the
  // first of the "14 ngày / 30 ngày" buttons moved down alone and its neighbour stretched. A card has a whole box.
  function boxed(el) {
    if (el.matches && el.matches('a, button')) return false;
    var cs = root.getComputedStyle(el);
    return cs.boxShadow !== 'none' || (parseFloat(cs.borderBottomWidth) > 0 && parseFloat(cs.borderTopWidth) > 0);
  }
  function run() {
    pending = false;
    var main = doc.getElementById('jlabBaseContent');
    if (!main) return;
    Array.prototype.forEach.call(main.querySelectorAll('a[class*="btn"], button[class*="btn"], a.jp-back'), function (el) {
      var n = el, prev = null;
      while (n && n !== main && !(prev = n.previousElementSibling)) n = n.parentElement;
      if (!prev || n === main || !boxed(prev)) return;
      // the element right under the card moves: the button itself, or the whole row that holds it
      var a = prev.getBoundingClientRect(), b = n.getBoundingClientRect();
      var gap = b.top - a.bottom;
      if (a.width < 200 || !b.width || gap < -4 || gap >= 12) return;
      if (root.getComputedStyle(n).display === 'inline') n.style.display = 'inline-block';
      n.style.setProperty('margin-top', (16 - gap + (parseFloat(root.getComputedStyle(n).marginTop) || 0)) + 'px', 'important');
    });
  }
  function ask() { if (!pending) { pending = true; root.setTimeout(run, 120); } }
  // the hover flowers come and go on <body>; they move nothing, so they never ask for a new pass
  function onlyFlowers(list) {
    return list.every(function (m) {
      var nodes = Array.prototype.slice.call(m.addedNodes).concat(Array.prototype.slice.call(m.removedNodes));
      return nodes.length > 0 && nodes.every(function (x) { return x.classList && x.classList.contains('sk-burst'); });
    });
  }
  function start() {
    new root.MutationObserver(function (list) { if (!onlyFlowers(list)) ask(); })
      .observe(doc.body, { childList: true, subtree: true });
    ask();
  }
  if (doc.readyState === 'loading') doc.addEventListener('DOMContentLoaded', start); else start();
})(typeof window !== 'undefined' ? window : null);

/* owner 18/12: every Learning page on the dotted background gets the falling sakura petals, not only the maps,
   My paths and confirm. The maps draw their own petals on a canvas (.skm-fx), so they are skipped. */
(function (root) {
  'use strict';
  var doc = root && root.document;
  if (!doc || !root.setTimeout) return;
  function go() {
    root.setTimeout(function () {
      if (!doc.body || doc.querySelector('.skm-fx, .jp-sk-petals')) return;
      if (doc.body.id !== 'jlabBasePage') return;
      if (root.JpathShinkansen && root.JpathShinkansen.petals) root.JpathShinkansen.petals(doc.body);
    }, 1500);
  }
  if (doc.readyState === 'loading') doc.addEventListener('DOMContentLoaded', go); else go();
})(typeof window !== 'undefined' ? window : null);
