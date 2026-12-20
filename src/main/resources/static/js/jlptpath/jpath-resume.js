/*
 * [JLAS-W0108] owner 10/12 (mockup trang-17): the paused-path page shows the paused ticket (from where to the target)
 * and where "Học tiếp" goes on. Data: GET /api/learning/my-paths (the JLPT entry). The form POST is unchanged.
 */
(function (root) {
  'use strict';
  function run() {
    var doc = root.document, slot = doc.querySelector('[data-jpath-pause-ticket]');
    var K = root.JpathShinkansen, api = root.JpathApi;
    if (!slot || !K || !api) return;
    api.get('/api/learning/my-paths').then(function (v) {
      var p = (v && v.paths || []).filter(function (x) { return x.kind === 'JLPT'; })[0];
      if (!p) return;
      var at = p.openLevel || '', target = p.targetLevel || at;
      var fromJa = K.stationJa(p.focusTopic === 'Nhập môn' ? 'KANA' : at) || K.stationJa('KANA');
      slot.innerHTML = K.ticketHtml({ brand: 'Tạm dừng', fromJa: fromJa, fromSub: p.focusTopic === 'Nhập môn' ? 'Nhập môn' : at,
        mid: (p.percent || 0) + '%', toJa: K.stationJa(target), toSub: target, depart: '', arrive: '' });
      var where = doc.querySelector('[data-jpath-pause-where]');
      if (where) where.textContent = (p.focusTopic || at) + (at && p.focusTopic !== at ? ' · ' + at : '');
    }, function () { /* the page still works without the ticket */ });
  }
  if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', run); else run();
})(window);
