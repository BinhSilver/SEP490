/* [JLAS-W0108] learning-back.js — owner 01/12: a learning page's "Quay về" goes back to the page the learner came
 * from, never to a fixed path page. Order: ?return= (a local path) → the last hub page this tab opened → the default
 * href of the link. The label names that page. Links: .jp-back (shared back fragment) and [data-back-auto].
 *
 * Hub pages (where a learner starts a study) are remembered per tab in sessionStorage, so a check / lesson / quiz in
 * between never becomes the target.
 *
 * window.LearningBack = { HUBS, hubOf(url), pick(search, remembered, current), labelFor(url), apply(doc) }
 */
(function (root, factory) {
  'use strict';
  var api = (root && root.LearningBack && typeof module === 'undefined') ? root.LearningBack : factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.LearningBack = api;
  if (root && root.document && typeof module === 'undefined' && !root.__learningBackBound) {
    root.__learningBackBound = true;
    var run = function () { api.apply(root.document); };
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', run);
    else run();
  }
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var KEY = 'jlas.learning.lastHub';
  // [path regex, label after "Quay về"]
  var HUBS = [
    [/^\/learning\/my(\?|$)/, 'Lộ trình của tôi'],
    [/^\/learning\/today(\?|$)/, 'Học hôm nay'],
    [/^\/learning\/comm\/path(\?|$)/, 'Lộ trình giao tiếp'],
    [/^\/learning\/comm\/day(\?|$)/, 'ngày học'],
    [/^\/learning\/jlpt\/day(\?|$)/, 'ngày học'],
    [/^\/learning(\?|$)/, 'Lộ trình JLPT']
  ];

  function safeLocal(u) {
    var s = String(u == null ? '' : u);
    return /^\/(?![\/\\])/.test(s) ? s : null;
  }

  function hubOf(url) {
    var u = safeLocal(url);
    if (!u) return null;
    for (var i = 0; i < HUBS.length; i++) if (HUBS[i][0].test(u)) return HUBS[i][1];
    return null;
  }

  function isTop(url) {
    return /^\/learning\/(my|comm\/path)(\?|$)/.test(url) || /^\/learning(\?|$)/.test(url);
  }

  function labelFor(url) {
    if (/^\/learning\/jlpt\/study/.test(String(url || ''))) return 'buổi học';
    if (/^\/learning\/jlpt\/check\//.test(String(url || ''))) return 'bài kiểm tra';
    return hubOf(url) || 'trang trước';
  }

  function param(search, name) {
    var m = new RegExp('[?&]' + name + '=([^&]*)').exec(String(search || ''));
    if (!m) return null;
    try { return decodeURIComponent(m[1].replace(/\+/g, ' ')); } catch (e) { return null; }
  }

  function sameFamily(hub, page) {
    if (/^\/learning\/(my|today)(\?|$)/.test(hub)) return true;
    var hubComm = /^\/learning\/comm(\/|\?|$)/.test(hub);
    var pageComm = /^\/learning\/comm(\/|\?|$)/.test(page);
    return hubComm === pageComm;
  }

  /** The back target, or null to keep the link's own href. A hub never points back to itself. */
  function pick(search, remembered, current) {
    var r = safeLocal(param(search, 'return'));
    if (r) return r;
    var h = safeLocal(remembered);
    var here = String(current || '').split('#')[0];
    if (h && h !== here && h.split('?')[0] !== here.split('?')[0] && sameFamily(h, here)) return h;
    return null;
  }

  function store() { try { return root.sessionStorage; } catch (e) { return null; } }

  var pageTarget; // computed once per page load: a later apply() (content drawn after a fetch) reuses it

  function apply(doc) {
    if (!doc || !root.location) return;
    var loc = root.location;
    var here = loc.pathname + (loc.search || '');
    var st = store();
    if (pageTarget === undefined) {
      var remembered = null;
      try { remembered = st && st.getItem(KEY); } catch (e) { remembered = null; }
      // a top page (Lộ trình của tôi / a path page) keeps its own back link unless ?return= says otherwise
      pageTarget = isTop(here) && !param(loc.search, 'return') ? null : pick(loc.search, remembered, here);
    }
    var target = pageTarget;
    var links = doc.querySelectorAll ? doc.querySelectorAll('a.jp-back, a[data-back-auto]') : [];
    for (var i = 0; i < links.length; i++) {
      var a = links[i];
      if (a.hasAttribute('data-back-fixed')) continue;
      if (target) a.setAttribute('href', target);
      var label = labelFor(target || a.getAttribute('href'));
      if (a.classList && a.classList.contains('jp-back')) {
        var span = a.querySelector('span');
        if (span) span.textContent = (/^(buổi học|bài kiểm tra)$/.test(label) ? 'Quay lại ' : 'Quay về ') + label;
      } else {
        a.textContent = (/^(buổi học|bài kiểm tra)$/.test(label) ? 'Quay lại ' : 'Về ') + label;
      }
    }
    // this page is a hub: later pages come back here
    if (hubOf(here)) { try { if (st) st.setItem(KEY, here); } catch (e) { /* private mode */ } }
  }

  return { HUBS: HUBS, isTop: isTop, hubOf: hubOf, pick: pick, labelFor: labelFor, apply: apply };
});
