/* [JLAS-W0108] jpath-level-summary.js — the level summary page (Plan 3 Task 23).
 *
 * window.JpathLevelSummary = { summaryHtml(s), mount() }
 *   - GET /api/learning/jlpt/levels/{L}/summary: known / learned, micro-check accuracy, study days, the 10 weakest
 *     items, the mock score and the day it was passed; "Xem chứng nhận" once passed; "Học tiếp {next}" or "Cấp sau sắp
 *     có"; "Bạn đã đạt mục tiêu" (with a pointer to Cài đặt) when the target level is passed. The "Luyện thêm" strip
 *     below is drawn by jpath-extra-links.js.
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathLevelSummary = api;
  if (root && root.document && typeof root.document.addEventListener === 'function') {
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', api.mount, { once: true });
    else api.mount();
  }
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var BASE = '/api/learning/jlpt/levels/';
  var TYPE = { VOCAB: 'Từ vựng', KANJI: 'Kanji', GRAMMAR: 'Ngữ pháp', KANA: 'Chữ cái' };

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  function list(x) { return Array.isArray(x) ? x : []; }

  function day(iso) {
    var m = /^(\d{4})-(\d{2})-(\d{2})/.exec(String(iso || ''));
    return m ? m[3] + '/' + m[2] + '/' + m[1] : '';
  }

  function tile(value, label) {
    return '<div class="jp-side-tile"><strong>' + esc(value) + '</strong><span>' + esc(label) + '</span></div>';
  }

  // owner 18/11: before the level test, one round of every verb form the level has taught (optional)
  function verbReview(level, passed) {
    var V = root && root.JpathVerbs;
    var forms = V && V.LEVEL_REVIEW[String(level || '').toUpperCase()];
    if (passed || !forms || !forms.length) return '';
    var back = root.location ? root.location.pathname + root.location.search : '/learning';
    return '<div class="lv-verbs" aria-label="Ôn chia động từ"><b>Ôn chia động từ trước bài kiểm tra cấp</b>'
      + '<span>Một vòng trộn mọi thể đã học ở ' + esc(level) + '. Không bắt buộc.</span>'
      + '<a class="link" href="' + esc(V.practiceUrl(level, forms, back, 'Tổng kết ' + level)) + '">Ôn các thể</a></div>';
  }

  var KANA_READ = { N5: 'なごや', N4: 'きょうと', N3: 'しんおおさか', N2: 'ひろしま', N1: 'はかた' };
  var TRAIN_SVG = '<svg class="train" viewBox="0 0 150 36" aria-hidden="true"><path d="M4 6h86c28 0 48 10 56 26v2H4z" fill="#fff" stroke="#9aa3b8" stroke-width="1.4"/>'
    + '<path d="M4 22h138" stroke="#9a4a95" stroke-width="3"/><path d="M14 11h12v7H14zM32 11h12v7H32zM50 11h12v7H50zM68 11h12v7H68z" fill="#d6e4f0"/></svg>';

  // owner 10/12 (mockup trang-7): arrival sign + train, KPI chips, the extras, then the next leg; same data and links
  function summaryHtml(s) {
    if (!s) return '';
    var selected = root.location && new URLSearchParams(root.location.search || '').get('pathId');
    var pathQuery = selected && /^[1-9]\d*$/.test(selected) ? '?pathId=' + selected : '';
    var lvl = esc(s.level);
    var up = String(s.level || '').toUpperCase();
    var passed = !!s.passedOn;
    var acc = s.accuracyPct == null ? '—' : Math.round(Number(s.accuracyPct)) + '%';
    var K = root && root.JpathShinkansen;
    var ja = K && K.stationJa ? K.stationJa(up) : '';
    var chip = function (v, l) { return '<span><b>' + esc(v) + '</b> ' + esc(l) + '</span>'; };
    var html = '<section class="lv-arrive">'
      + (ja ? '<div class="lv-platform" aria-hidden="true"><div class="lv-sign"><div class="lv-sign__kanji" lang="ja">' + esc(ja)
        + '</div><div class="lv-sign__kana" lang="ja">' + esc((KANA_READ[up] || '') + ' · ' + up) + '</div></div>' + TRAIN_SVG + '</div>' : '')
      + '<h1>Tổng kết cấp ' + lvl + '</h1>'
      + '<div class="lv-kpi" aria-label="Kết quả ' + lvl + '">' + chip(s.learned || 0, 'Đã học') + chip(s.known || 0, 'Đã biết')
      + chip(acc, 'Độ chính xác') + chip((s.studyDays || 0) + ' ngày', 'Ngày học xong') + '</div>'
      + (passed ? '<p class="lv-sum">Bạn đã đậu ' + lvl + ' ngày ' + esc(day(s.passedOn))
        + (s.mockScore != null ? ' · Thi thử ' + esc(s.mockScore) + '%' : '') + '.</p>' : '')
      + '</section>';
    var weak = list(s.weak).length ? '<details><summary>' + list(s.weak).length + ' mục hay quên</summary><ul>'
      + list(s.weak).map(function (w) {
        return '<li>' + esc(TYPE[w.type] || w.type) + ' · <span lang="ja">' + esc(w.label || w.code) + '</span> · quên '
          + esc(w.forgetCount) + ' lần</li>';
      }).join('') + '</ul></details>' : '';
    var verbs = verbReview(s.level, passed);
    if (weak || verbs) html += '<section class="lv-extra">' + weak + verbs + '</section>';
    var next = '';
    if (s.targetReached) {
      next = '<p class="lv-sum"><strong>Bạn đã đạt mục tiêu.</strong> Muốn học tiếp, hãy đổi cấp mục tiêu trong '
        + '<a class="link" href="/learning/jlpt/settings' + pathQuery + '">Cài đặt</a>.</p>';
    } else if (s.nextLevel) {
      var nja = K && K.stationJa ? K.stationJa(s.nextLevel) : '';
      next = '<a class="tkbtn" href="/learning?view=jlpt' + (pathQuery ? '&pathId=' + selected : '') + '"><span class="tkbtn__l"><small>発車'
        + (nja ? ' · ' + esc(nja) : '') + '</small>' + esc(s.nextLevel) + '</span><span class="tkbtn__r">Học tiếp ' + esc(s.nextLevel) + '</span></a>';
    } else if (s.nextLevelComing) {
      next = '<p class="lv-sum">Cấp sau sắp có.</p>';
    }
    var cert = passed ? '<a class="link" href="/learning/jlpt/levels/' + encodeURIComponent(s.level) + '/certificate' + pathQuery + '">Xem chứng nhận</a>' : '';
    if (next || cert) html += '<section class="lv-next"><div class="acts">' + next + cert + '</div></section>';
    return html;
  }

  var mounted = false;

  function mount() {
    var doc = root && root.document;
    var main = doc && doc.querySelector && doc.querySelector('[data-jpath-level-summary]');
    if (mounted || !main || !root.JpathApi) return;
    mounted = true;
    var level = main.getAttribute('data-level');
    var status = main.querySelector('[data-role="status"]');
    var titleEl = main.querySelector('[data-role="title"]');
    if (titleEl) titleEl.textContent = 'Tổng kết cấp ' + level;
    root.JpathApi.get(BASE + encodeURIComponent(level) + '/summary').then(function (s) {
      status.textContent = '';
      main.querySelector('[data-role="body"]').innerHTML = summaryHtml(s);
    }, function (e) { status.textContent = (e && (e.code || e.status) && e.message) || 'Không tải được tổng kết.'; });
  }

  return { summaryHtml: summaryHtml, mount: mount };
});
