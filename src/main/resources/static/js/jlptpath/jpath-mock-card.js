/* [JLAS-W0108] jpath-mock-card.js — the Thi thử card (Plan 3 Task 23).
 *
 * window.JpathMockCard = { cardHtml(status, readiness), adviceHref(action), retakeText(iso), mount(el, deps) }
 *   - "Thi thử JLPT {L}" links to destination.url exactly as the server gives it (never built here) while
 *     destination.available; otherwise "Thi thử chưa sẵn sàng" with no link. Readiness (#41) adds "Bạn đã sẵn sàng thi
 *     thử" (a suggestion, never a lock).
 *   - Back on the page (visibilitychange → visible, focus) → POST /mock/sync once, then redraw.
 *   - A failed attempt shows the three parts, the advice links (#43) and "Thi lại sau HH:MM"; a pass sends the learner to
 *     /learning/jlpt/levels/{L}/summary when that pass arrives with a sync (a later visit shows the summary link).
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathMockCard = api;
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var BASE = '/api/learning/jlpt/mock';
  var ADVICE = { NOTEBOOK_REVIEW: '/learning/jlpt/notebook', FREE_QUIZ_VOCAB_KANJI: '/learning/jlpt/notebook',
    FREE_QUIZ_GRAMMAR: '/learning/jlpt/notebook', SKILL_READING: '/learning/jlpt/skills', SKILL_LISTENING: '/learning/jlpt/skills' };

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  function list(x) { return Array.isArray(x) ? x : []; }
  function icon(name) {
    var nav = (root && root.JpathNav) || (typeof require === 'function' ? require('./jpath-nav.js') : null);
    return nav && nav.iconHtml ? nav.iconHtml(name) : '';
  }

  function safeUrl(u) {
    var s = String(u || '');
    return /^\/(?!\/)/.test(s) || /^https:\/\//i.test(s) ? s : null;
  }

  function adviceHref(action) { return ADVICE[action] || '/learning?view=jlpt'; }

  /** "HH:MM" (and the date when it is not today) of a server-local ISO time. */
  function retakeText(iso, today) {
    var m = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/.exec(String(iso || ''));
    if (!m) return '';
    var hm = m[4] + ':' + m[5];
    return today && today === m[1] + '-' + m[2] + '-' + m[3] ? hm : hm + ' ' + m[3] + '/' + m[2];
  }

  /* owner 15/12: the learner picks the exam of the path's level; the path id goes along so a pass counts for it */
  function examListHtml(st, exams) {
    var pid = /[?&]pathId=(\d+)/.exec(String((st.destination || {}).url || ''));
    var rows = list(exams).filter(function (e) { return e && e.level === st.level && e.questionCount > 0; }).slice(0, 3);
    return (rows.length ? '<ul class="jp-mock-exams">' + rows.map(function (e) {
      return '<li><a class="jp-btn" href="/jlpt/exam?code=' + encodeURIComponent(e.code) + '&amp;mode=exam'
        + (pid ? '&amp;pathId=' + pid[1] + '&amp;restart=1' : '') + '">' + esc(e.title || e.code) + '</a></li>';
    }).join('') + '</ul>' : '') + '<a class="jp-link-btn" href="/jlpt">Xem trang Luyện đề JLPT</a>';
  }

  function cardHtml(st, readiness, today, exams) {
    if (!st) return '';
    var dest = st.destination || {};
    var href = dest.available ? safeUrl(dest.url) : null;
    var head = '<h3 class="jp-skills__sub">Luyện đề JLPT ' + esc(st.level) + '</h3>';
    var body = '';
    if (st.lastOutcome === 'FAILED' && !st.levelPassed) {
      body += '<p>Lần gần nhất: chưa đạt' + (st.lastScore != null ? ' (' + esc(st.lastScore) + '%)' : '')
        + (st.retakeAt ? ' · Thi lại sau ' + esc(retakeText(st.retakeAt, today)) : '') + '.</p>'
        + '<details class="jp-mock-details"><summary>Chi tiết</summary>'
        + '<ul class="jp-mock-sections">' + list(st.sections).map(function (s) {
          return '<li' + (s.weak ? ' class="is-weak"' : '') + '>' + esc(s.title) + ': ' + esc(s.scorePct) + '%'
            + (s.passed ? ' ' + icon('check') : '') + (s.weak ? ' · cần luyện thêm' : '') + '</li>';
        }).join('') + '</ul>'
        + (list(st.advice).length ? '<p>Gợi ý:</p><ul class="jp-mock-advice">' + list(st.advice).map(function (a) {
          return '<li><a href="' + esc(adviceHref(a.action)) + '">' + esc(a.labelVi) + '</a></li>';
        }).join('') + '</ul>' : '')
        + '</details>';
    }
    if (st.levelPassed) {
      body += '<p>Bạn đã đậu ' + esc(st.level) + '. <a href="/learning/jlpt/levels/' + encodeURIComponent(st.level)
        + '/summary">Xem tổng kết cấp</a></p>';
    }
    if (st.notice && !(st.levelPassed && /đã đậu/i.test(st.notice))) {
      body += '<p class="jp-muted">' + esc(st.notice) + '</p>';
    }
    // a failed final exam waits 24 hours: no path exam buttons until then, the free practice room stays open
    var waiting = st.retakeAt && !st.levelPassed && new Date(st.retakeAt) > new Date();
    var action = href && waiting
      ? '<a class="jp-link-btn" href="/jlpt">Xem trang Luyện đề JLPT</a>'
      : href
      ? examListHtml(st, exams)
      : '<span class="jp-muted">Thi thử chưa sẵn sàng.</span>';
    if (st.resultState === 'PENDING') {
      action += ' <button type="button" class="jp-link-btn" data-mock-sync>Cập nhật kết quả</button>';
    }
    return '<section class="jp-skill-block jp-mock-card">' + head + body + action + '</section>';
  }

  /** Fills {@code el}; deps = {api, location, document, window, readiness, today}. */
  function mount(el, deps) {
    var d = deps || {};
    var apiClient = d.api || root.JpathApi;
    var loc = d.location || root.location;
    var doc = d.document || root.document;
    var win = d.window || root;
    if (!el || !apiClient) return Promise.resolve(null);
    var syncing = false;
    var wasPassed = null; // the level state when the card was first drawn

    var exams = null, scrolled = false;
    function paint(st) {
      el.innerHTML = cardHtml(st, d.readiness, d.today, exams);
      if (!scrolled && loc && loc.hash === '#luyen-de' && el.scrollIntoView) { scrolled = true; el.scrollIntoView({ block: 'start' }); }
    }
    function show(st) {
      paint(st);
      if (exams === null && st && st.destination && st.destination.available && st.level) {
        exams = [];
        apiClient.get('/api/jlpt/exams?level=' + encodeURIComponent(st.level)).then(function (rows) {
          exams = list(rows);
          paint(st);
        }, function () { exams = null; });
      }
      return st;
    }

    // only a pass that arrives with this sync (back from the mock test) moves on to the level summary
    function sync() {
      if (syncing) return Promise.resolve(null);
      syncing = true;
      return apiClient.send('POST', BASE + '/sync').then(function (st) {
        syncing = false;
        if (st && st.levelPassed && wasPassed === false && st.level) {
          loc.assign('/learning/jlpt/levels/' + encodeURIComponent(st.level) + '/summary');
          return st;
        }
        return show(st);
      }, function () { syncing = false; return null; });
    }

    if (!el.getAttribute('data-mock-bound')) {
      el.setAttribute('data-mock-bound', '1');
      el.addEventListener('click', function (ev) { if (ev.target.closest('[data-mock-sync]')) sync(); });
      if (doc && typeof doc.addEventListener === 'function') {
        doc.addEventListener('visibilitychange', function () { if (doc.visibilityState === 'visible') sync(); });
      }
      if (win && typeof win.addEventListener === 'function') win.addEventListener('focus', sync);
    }
    return apiClient.get(BASE + '/status').then(function (st) {
      wasPassed = !!(st && st.levelPassed);
      return show(st);
    }, function () { el.innerHTML = ''; return null; });
  }

  return { cardHtml: cardHtml, adviceHref: adviceHref, retakeText: retakeText, mount: mount };
});
