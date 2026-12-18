/* cpath-day.js — Trang Chi tiết Ngày học Lộ trình Giao tiếp (day.html).
 * Dạng UMD: window.CpathDay, gọi GET /api/learning/comm/day?d=YYYY-MM-DD -> {day, situations:[...], scores:[...], cp}.
 * Dùng chung phong cách với trang chi tiết ngày của lộ trình JLPT (jpath-day.js + jpath-side.css).
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.CpathDay = api;
  if (root && root.document && typeof module === 'undefined') {
    if (root.document.readyState === 'loading') {
      root.document.addEventListener('DOMContentLoaded', function () { api.mount(); });
    } else {
      api.mount();
    }
  }
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var WEEKDAY = ['Chủ nhật', 'Thứ hai', 'Thứ ba', 'Thứ tư', 'Thứ năm', 'Thứ sáu', 'Thứ bảy'];
  var WEEKDAY_SHORT = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7'];

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  function list(v) { return Array.isArray(v) ? v : []; }

  function kitsuSrc(file) {
    return '/images/mascots/fox/' + file;
  }

  // QA 16/12: two comm paths run at once, so every link keeps the page's ?goal= (else the next load reads the main path)
  function currentGoal() {
    var m = /[?&]goal=([A-Z_]{1,40})(?:&|$)/.exec(String(root && root.location && root.location.search || ''));
    return m ? m[1] : '';
  }

  function pageUrl(page, params) {
    var base = '/learning/comm/' + page;
    var q = [];
    var goal = currentGoal();
    if (goal && !(params && params.goal)) params = Object.assign({}, params || {}, { goal: goal });
    if (params) {
      Object.keys(params).forEach(function (k) {
        if (params[k] != null && params[k] !== '') q.push(encodeURIComponent(k) + '=' + encodeURIComponent(params[k]));
      });
    }
    return q.length ? (base + '?' + q.join('&')) : base;
  }

  function parseIso(iso) {
    var m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(iso || ''));
    return m ? new Date(Date.UTC(+m[1], +m[2] - 1, +m[3])) : null;
  }

  function toIso(d) { return d.toISOString().slice(0, 10); }

  function shift(day, n) {
    var d = parseIso(day);
    if (!d) return day;
    d.setUTCDate(d.getUTCDate() + n);
    return toIso(d);
  }

  function shortDate(day) {
    var d = parseIso(day);
    if (!d) return esc(day);
    return String(d.getUTCDate()).padStart(2, '0') + '/' + String(d.getUTCMonth() + 1).padStart(2, '0');
  }

  function title(day) {
    var d = parseIso(day);
    if (!d) return esc(day);
    return WEEKDAY[d.getUTCDay()] + ' ' + shortDate(day);
  }
  // 15/12: the weekday over a large date, as on the JLPT day
  function titleHtml(day) {
    var d = parseIso(day);
    if (!d) return esc(day);
    return '<span class="jp-dayd__wday">' + WEEKDAY[d.getUTCDay()] + '</span> <span class="jp-dayd__date">' + esc(shortDate(day)) + '</span>';
  }

  function weekDays(day) {
    var d = parseIso(day);
    if (!d) return [];
    var wd = d.getUTCDay();
    var offset = (wd + 6) % 7;
    var mon = shift(day, -offset);
    var out = [];
    for (var i = 0; i < 7; i++) out.push(shift(mon, i));
    return out;
  }

  function weekStripHtml(day, today, isDone, weekStatus) {
    var days = weekDays(day);
    if (!days.length) return '';
    var cells = days.map(function (di, idx) {
      var dt = parseIso(di);
      var wdShort = dt ? WEEKDAY_SHORT[dt.getUTCDay()] : '';
      var dm = shortDate(di);
      var isCurrent = di === day;
      var isToday = di === today;
      var isFuture = today && di > today;
      // F176: a past day is ticked only when the server says all its situations were finished (empty days too before)
      var st = weekStatus && weekStatus[di];
      var isPastDone = st ? (!isFuture && st === 'DONE') : ((!isFuture && !isCurrent) || (isCurrent && isDone));
      var cls = 'jp-dayd__node'
        + (isCurrent ? ' is-current' : '')
        + (isToday ? ' is-today' : '')
        + (isFuture ? ' is-future' : ' is-past')
        + (isPastDone ? ' is-done' : '');
      // owner 15/12: same rail as the JLPT day — the 済 seal on the days studied, no check mark, no lock glyph
      var badge = isPastDone ? '<span class="jp-dayd__node-tick" title="Đã học" lang="ja">済</span>' : '';
      var inner = '<span class="jp-dayd__circle">'
        + '<span class="jp-dayd__wd">' + esc(wdShort) + '</span>'
        + '<span class="jp-dayd__dm">' + esc(dm) + '</span>'
        + badge
        + '</span>'
        + (isToday ? '<span class="jp-dayd__today-tag">Hôm nay</span>' : '');
      var stepCls = 'jp-dayd__step' + (isFuture ? ' is-future' : ' is-past') + (isCurrent ? ' is-current' : '') + (isPastDone ? ' is-done' : '');
      if (isFuture) {
        return '<li class="' + stepCls + '" style="--jp-step-idx:' + idx + '"><span class="' + cls + '" aria-disabled="true" title="'
          + esc(title(di) + ' (Chưa tới)') + '">' + inner + '</span></li>';
      }
      return '<li class="' + stepCls + '" style="--jp-step-idx:' + idx + '"><a class="' + cls + '" href="'
        + esc(pageUrl('day', { d: di })) + '"' + (isCurrent ? ' aria-current="date"' : '') + '>' + inner + '</a></li>';
    });
    return '<div class="jp-dayd__banner">'
      + '<nav class="jp-dayd__week" aria-label="Các ngày trong tuần"><ol class="jp-dayd__week-list">'
      + cells.join('') + '</ol></nav>'
      + '</div>';
  }

  function dayHtml(data, day, today) {
    var x = data || {};
    var situations = list(x.situations);
    var scores = list(x.scores);
    var allDone = situations.length > 0 && situations.every(function (s) { return s.status === 'DONE' || s.status === 'TODAY_DONE'; });

    var strip = weekStripHtml(day, today, allDone, x.weekStatus);
    // owner 18/12: the latest finished day before this one, for the redo link of an empty day
    var lastDoneDay = Object.keys(x.weekStatus || {}).filter(function (k) { return k < day && x.weekStatus[k] === 'DONE'; }).sort().pop() || '';
    var nav = '<nav class="jp-dayd__nav" aria-label="Ngày khác">'
      + '<a class="jp-btn jp-dayd__nav-btn" href="' + esc(pageUrl('day', { d: shift(day, -1) })) + '">‹ Hôm trước</a>'
      + (day < today ? '<a class="jp-btn jp-dayd__nav-btn" href="' + esc(pageUrl('day', { d: shift(day, 1) })) + '">Hôm sau ›</a>' : '')
      + '</nav>';

    var restEmpty = !situations.length && x.restDay === true; // F116
    var statusText = allDone ? 'Đã xong ngày' : (situations.length ? 'Đang học trong ngày' : (restEmpty ? 'Ngày nghỉ' : 'Ngày này chưa có bài'));
    var statusCls = allDone ? 'jp-dayd__badge jp-dayd__badge--done' : 'jp-dayd__badge jp-dayd__badge--pending';
    var seal = '<span class="jp-dayd__seal" lang="ja" aria-hidden="true">済</span>';
    var cpBadge = Number(x.cp) > 0
      ? ' <span class="jp-dayd__points-sep">·</span> <span class="jp-dayd__badge jp-dayd__badge--cp">+' + esc(x.cp) + ' CP</span>'
      : '';

    var kitsuImg = allDone ? 'kitsu-celebrate-30.webp' : (situations.length ? 'kitsu-cheer-30.webp' : 'kitsu-resting-30.webp');

    var reviewDue = day === today ? Number(x.reviewDue) || 0 : 0;
    // one main button: the first part not done yet (review first), the others are quiet buttons
    var mainTaken = reviewDue > 0;
    var reviewItem = reviewDue > 0
      ? '<li class="jp-today__pill jp-todo__item"><div class="jp-today__pill-body"><div class="jp-today__pill-head">'
        + '<strong class="jp-today__pill-title">Ôn tập</strong></div>'
        + '<div class="cp-survey__sub">' + reviewDue + ' mục đến lượt ôn</div></div>'
        + '<a class="cp-btn-primary" href="' + esc(pageUrl('weekly', { mode: 'review' })) + '">Ôn ngay</a></li>'
      : '';
    var sitItemsHtml = situations.map(function (s) {
      var st = s.steps || {};
      var doneSteps = (st.words ? 1 : 0) + (st.listen ? 1 : 0) + (st.roleplay ? 1 : 0) + (st.speak ? 1 : 0);
      var isSitDone = s.status === 'DONE' || s.status === 'TODAY_DONE';
      var sitHref = pageUrl('situation', { id: s.id });
      var main = !isSitDone && !mainTaken;
      if (main) mainTaken = true;
      return '<li class="jp-today__pill jp-todo__item' + (isSitDone ? ' is-done' : '') + '">'
        + '<div class="jp-today__pill-body">'
        + '<div class="jp-today__pill-head">'
        + '<strong class="jp-today__pill-title">' + esc(s.titleVi || s.id) + '</strong>'
        + '<span class="jp-today__pill-count">' + esc(s.topicNameVi || s.topicCode || '') + (s.score != null ? (' · ' + s.score + ' điểm') : '') + '</span>'
        + '</div>'
        + '<div class="cp-survey__sub">' + doneSteps + '/4 bước</div>'
        + '</div>'
        + '<a class="' + (main ? 'cp-btn-primary' : 'cp-btn-ghost') + '" href="' + esc(sitHref) + '">'
        + (isSitDone ? 'Ôn lại' : doneSteps > 0 ? 'Tiếp tục học' : 'Bắt đầu') + '</a>'
        + '</li>';
    }).join('');

    var scoreRowsHtml = scores.map(function (sc) {
      var val = sc.score != null ? sc.score : sc.value;
      var label = sc.labelVi || sc.type || 'Điểm kỹ năng';
      var note = sc.noteVi || '';
      return '<li class="cp-pill is-selected" style="cursor:default;">'
        + '<div class="cp-pill__body">'
        + '<span class="cp-pill__label">' + esc(label) + ': <strong>' + esc(val) + ' điểm</strong></span>'
        + (note ? '<span class="cp-pill__desc">' + esc(note) + '</span>' : '')
        + '</div>'
        + '</li>';
    }).join('');

    // owner 15/12 ("trình bày quá xấu"): the same frame as the JLPT day — title and status, the week rail, the parts,
    // then Hôm trước / Hôm sau; the back link at the top is the only one (owner 01/12 on the JLPT day)
    return '<header class="jp-dayd__head"><div class="jp-dayd__titlerow"><h1 class="jp-page-head__title">' + titleHtml(day) + '</h1>'
      + '<p class="jp-dayd__sum"><span class="' + statusCls + '">' + (allDone ? seal : '') + statusText + '</span>' + cpBadge + '</p></div></header>'
      + strip
      + '<section class="jp-dayd__sec">'
      + '<h2 class="jp-dayd__h"><span>Tình huống trong ngày</span><span class="jp-dayd__meta">' + situations.length + ' tình huống</span></h2>'
      + (situations.length || reviewItem ? '<ul class="jp-todo">' + reviewItem + sitItemsHtml + '</ul>' : (restEmpty ? '<p class="jp-side__note">Chưa có tình huống nào trong ngày này.</p>' : '<ul class="jp-todo">' /* owner 18/12: an empty day still offers old lessons to redo */
        + '<li class="jp-today__pill jp-todo__item is-done"><div class="jp-today__pill-body"><div class="jp-today__pill-head"><strong class="jp-today__pill-title">Bài nền</strong><span class="jp-today__pill-count">Từ và mẫu câu</span></div><div class="cp-survey__sub">Không có tình huống mới hôm nay</div></div><a class="cp-btn-ghost" href="' + esc(pageUrl('core', {})) + '">Học lại</a></li>'
        + '<li class="jp-today__pill jp-todo__item is-done"><div class="jp-today__pill-body"><div class="jp-today__pill-head"><strong class="jp-today__pill-title">Tình huống đã học</strong></div><div class="cp-survey__sub">' + (lastDoneDay ? 'Ngày học gần nhất · ' + esc(shortDate(lastDoneDay)) : 'Xem trên lộ trình') + '</div></div><a class="cp-btn-ghost" href="' + esc(lastDoneDay ? pageUrl('day', { d: lastDoneDay }) : pageUrl('path', {})) + '">Xem lại</a></li></ul>'))
      + '</section>'
      + (scores.length
        ? '<section class="jp-dayd__sec">'
          + '<h2 class="jp-dayd__h"><span>Kết quả chấm điểm</span></h2>'
          + '<ul class="cp-survey__grid" style="list-style:none;padding:0;margin:0;">' + scoreRowsHtml + '</ul>'
          + '</section>'
        : '')
      + nav;
  }

  function mount(targetEl) {
    var doc = root && root.document;
    var el = targetEl || (doc && doc.getElementById && doc.getElementById('cpathDayRoot'));
    if (!el || !root.JpathApi) return;

    // the learner day comes from the server (app clock), never from the browser's calendar (E2E-002)
    var search = (root && root.location && root.location.search) ? String(root.location.search) : '';
    var m = /[?&]d=(\d{4}-\d{2}-\d{2})/.exec(search);
    var day = m ? m[1] : null;
    // F185: a wrong or future ?d= opened today silently; say so and fix the address bar
    var notice = (!m && /[?&]d=/.test(search)) ? 'Ngày trên đường dẫn không hợp lệ nên đang mở hôm nay.' : '';
    // F94: ?d=2026-02-31 / 2026-13-01 match the pattern but are no real day; the server answers 400
    // and "Thử lại" would ask the same bad day forever, so open today instead
    if (day) {
      var probe = new Date(day + 'T00:00:00Z');
      if (isNaN(probe.getTime()) || probe.toISOString().slice(0, 10) !== day) {
        day = null;
        notice = 'Ngày trên đường dẫn không hợp lệ nên đang mở hôm nay.';
      }
    }


    // bug 108 (I4): today's plan is made by one POST; the GETs below only read. A failed plan never blocks the page.
    function planToday() {
      if (!root.JpathApi || !root.JpathApi.send) return Promise.resolve(null);
      return Promise.resolve(root.JpathApi.send('POST', '/api/learning/comm/today/plan', {})).catch(function () { return null; });
    }

    function load() {
      if (el.setAttribute) el.setAttribute('aria-busy', 'true');
      (day ? Promise.resolve(null) : planToday()).then(function () {
        return root.JpathApi.get('/api/learning/comm/day' + (day ? '?d=' + encodeURIComponent(day) : ''));
      }).then(function (data) {
        if (!data) throw new Error('Chưa tải được dữ liệu ngày học.');
        var today = String(data.today || data.day || '').slice(0, 10);
        if (!day || day > today) {
          // no day asked, or a day after today: show today
          if (day && day > today) { day = today; notice = 'Ngày đó chưa tới nên đang mở hôm nay.'; load(); return; }
          day = String(data.day || today).slice(0, 10);
        }
        if (el.setAttribute) el.setAttribute('aria-busy', 'false'); if (el.classList) el.classList.remove('is-swapping');
        el.innerHTML = (notice ? '<p class="jp-day-notice" role="status">' + esc(notice) + '</p>' : '') + dayHtml(data, day, today);
        if (root.LearningBack) root.LearningBack.apply(root.document);
        if (notice && root.history && root.history.replaceState) {
          try { root.history.replaceState(null, '', pageUrl('day', { d: day })); } catch (e) { /* ignore */ }
        }
      }).catch(function (error) {
        if (el.setAttribute) el.setAttribute('aria-busy', 'false'); if (el.classList) el.classList.remove('is-swapping');
        el.innerHTML = '<p class="jp-alert jp-alert--page" role="alert">' + esc(error && (error.code || error.status) && error.message || 'Chưa tải được chi tiết ngày.')
          + ' <button type="button" class="jp-btn" data-cp-retry>Thử lại</button></p>';
        var retry = el.querySelector('[data-cp-retry]');
        if (retry) retry.addEventListener('click', load);
      });
    }
    var startDay = day;
    // owner 27/11: other days (Hôm trước / Hôm sau / week strip) load in place; Back/Forward still work
    if (el.addEventListener && root.history && root.history.pushState) {
      el.addEventListener('click', function (ev) {
        var a = ev.target && ev.target.closest ? ev.target.closest('a[href]') : null;
        if (!a || ev.ctrlKey || ev.metaKey || ev.shiftKey || ev.button === 1) return;
        var dm = /[?&]d=(\d{4}-\d{2}-\d{2})/.exec(a.getAttribute('href') || '');
        if (!dm) return;
        ev.preventDefault();
        if (dm[1] === day) return;
        day = dm[1]; notice = '';
        try { root.history.pushState({ jpDay: day }, '', a.getAttribute('href')); } catch (e) { /* ignore */ }
        el.classList.add('is-swapping');
        load();
      });
      root.addEventListener('popstate', function () {
        var pm = /[?&]d=(\d{4}-\d{2}-\d{2})/.exec(String(root.location.search || ''));
        var next = pm ? pm[1] : startDay;
        if (next !== day) { day = next; notice = ''; el.classList.add('is-swapping'); load(); }
      });
    }
    load();
  }

  return {
    dayHtml: dayHtml,
    shift: shift,
    weekDays: weekDays,
    mount: mount
  };
});
