/* owner 18/12: falling sakura petals and the sakura burst on buttons on every learner page (team style).
 * Loaded by jlab-base-shell.js. Skips admin views, pages that already draw their own petals, touch-only
 * hover, reduced motion and print. The burst itself lives in jlptpath/jpath-sakura.js. */
(function (root) {
  'use strict';
  var doc = root.document;
  if (!doc || root.__learnerSakura) return;
  root.__learnerSakura = true;
  var PETALS = 14;
  function learner(body) {
    return body && (body.id === 'jlabBasePage' || body.id === 'arenaGamePage')
      && !/\b(admin-portal|page-admin|jpta-body)\b/.test(body.className);
  }
  function reduced() { return !!(root.matchMedia && root.matchMedia('(prefers-reduced-motion: reduce)').matches); }
  function css() {
    if (doc.getElementById('learnerSakuraCss')) return;
    var st = doc.createElement('style');
    st.id = 'learnerSakuraCss';
    st.textContent = '.ls-petals{position:fixed;inset:0;pointer-events:none;z-index:0;overflow:hidden}'
      + '.ls-petals i{position:absolute;top:-20px;width:12px;height:9px;background:#f2bbf0;border-radius:80% 0 80% 0;'
      + 'opacity:.7;animation:ls-fall linear infinite}'
      + 'html.dark .ls-petals i,html[data-theme="dark"] .ls-petals i{opacity:.45}'
      + '@keyframes ls-fall{to{transform:translate(-120px,110vh) rotate(540deg)}}'
      + '@media (prefers-reduced-motion:reduce),print{.ls-petals{display:none}}';
    doc.head.appendChild(st);
  }
  function petals() {
    if (reduced() || doc.querySelector('.jp-sk-petals, .sk-petals, .skm-fx, .ls-petals')) return;
    // the path pages draw their own petals (sometimes after the data loads): never add a second layer there
    if (doc.querySelector('script[src*="/js/jlptpath/jpath-shinkansen"], script[src*="/js/jlptpath/jpath-sk-map"]')) return;
    css();
    var box = doc.createElement('div');
    box.className = 'ls-petals';
    box.setAttribute('aria-hidden', 'true');
    for (var k = 0; k < PETALS; k++) {
      var p = doc.createElement('i');
      p.style.left = (Math.random() * 110) + '%';
      p.style.animationDuration = (10 + Math.random() * 10) + 's';
      p.style.animationDelay = (-Math.random() * 20) + 's';
      box.appendChild(p);
    }
    doc.body.insertBefore(box, doc.body.firstChild);
  }
  function burst() {
    if (root.__skBurst || doc.querySelector('script[src*="jpath-sakura.js"]')) return;
    var s = doc.createElement('script');
    s.src = '/js/jlptpath/jpath-sakura.js?v=20261218';
    doc.head.appendChild(s);
  }
  function start() {
    if (!learner(doc.body)) return;
    burst();
    // path pages add their own petals a little later; wait so they are not doubled
    root.setTimeout(petals, 1200);
  }
  if (doc.readyState === 'loading') doc.addEventListener('DOMContentLoaded', start); else start();
})(window);
