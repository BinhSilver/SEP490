/* [JLAS-W0108] jpath-day.js — the detail page of one study day (/learning/jlpt/day?d=YYYY-MM-DD), owner 05/11.
 *
 * Reads GET /api/learning/jlpt/history/{day} (JpathDayDetailView: kind, done, cpAwarded, items, checks, wrongItems)
 * and shows, per tab, the new items and the reviewed cards of that day (wrong ones in red), the best score of each
 * tab's checks, and actions: practise writing an item (data-jpath-writing), the notebook for the wrong items,
 * Hôm trước / Hôm sau.
 *
 * window.JpathDay = { dayHtml(detail, iso, todayIso), shift(iso, n), weekDays(iso), mount() }
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathDay = api;
  if (root && root.document && typeof module === 'undefined') {
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', api.mount);
    else api.mount();
  }
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var BASE = '/api/learning/jlpt';
  var KIND = { STUDY: 'Ngày học', SKILL: 'Ngày kỹ năng', REST: 'Ngày nghỉ', REVIEW_ONLY: 'Ngày ôn' };
  var TABS = [['KANA', 'Chữ cái', 'chữ'], ['VOCAB', 'Từ vựng', 'từ'], ['KANJI', 'Kanji', 'chữ'], ['GRAMMAR', 'Ngữ pháp', 'mẫu']];
  var WEEKDAY = ['Chủ nhật', 'Thứ hai', 'Thứ ba', 'Thứ tư', 'Thứ năm', 'Thứ sáu', 'Thứ bảy'];
  var WEEKDAY_SHORT = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7'];
  var WRITABLE = { KANJI: 1, KANA: 1 }; // owner 25/11: no Luyện viết for words
  var KITSU_BASE = '/images/mascots/fox/';
  var SVG_PRINT = '<svg class="jp-ic" viewBox="0 0 24 24" width="16" height="16" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M6 9V3h12v6"/><rect x="6" y="14" width="12" height="7" rx="1"/><path d="M6 18H4a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2"/></svg>';
  var SVG_PEN = '<svg class="jp-ic" viewBox="0 0 24 24" width="16" height="16" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M12 19l7-7 3 3-7 7-3-3z"/><path d="M18 13l-1.5-7.5L2 2l3.5 14.5L13 18l5-5z"/><path d="M2 2l7.5 7.5"/></svg>';
    + '<defs>'
    + '<linearGradient id="jpDaySky" x1="0" y1="0" x2="1" y2="1">'
    + '<stop offset="0%" stop-color="#e0f2fe" stop-opacity="0.78"/>'
    + '<stop offset="52%" stop-color="#fef3c7" stop-opacity="0.65"/>'
    + '<stop offset="100%" stop-color="#fae9f9" stop-opacity="0.72"/>'
    + '</linearGradient>'
    + '<linearGradient id="jpDayHillBack" x1="0" y1="0" x2="0" y2="1">'
    + '<stop offset="0%" stop-color="#c4b5fd" stop-opacity="0.35"/>'
    + '<stop offset="100%" stop-color="#ddd6fe" stop-opacity="0.12"/>'
    + '</linearGradient>'
    + '<linearGradient id="jpDayHillFront" x1="0" y1="0" x2="0" y2="1">'
    + '<stop offset="0%" stop-color="#86efac" stop-opacity="0.38"/>'
    + '<stop offset="100%" stop-color="#bbf7d0" stop-opacity="0.15"/>'
    + '</linearGradient>'
    + '</defs>'
    + '<rect width="800" height="140" fill="url(#jpDaySky)"/>'
    + '<circle cx="690" cy="36" r="24" fill="#fde68a" opacity="0.65"/>'
    + '<g fill="#ffffff" opacity="0.75">'
    + '<path d="M85 38c0-9 7-16 16-16 6 0 12 3 14 9 3-2 6-3 10-3 9 0 16 7 16 16H85z"/>'
    + '<path d="M460 28c0-8 6-14 14-14 5 0 10 3 12 7 2-1 5-2 8-2 8 0 14 6 14 14h-48z"/>'
    + '</g>'
    + '<path d="M0 108 Q180 68 380 98 T800 86 L800 140 L0 140 Z" fill="url(#jpDayHillBack)"/>'
    + '<path d="M0 118 Q240 84 490 112 T800 102 L800 140 L0 140 Z" fill="url(#jpDayHillFront)"/>'
    + '<g fill="#ea7ce7" opacity="0.55">'
    + '<path d="M180 24c4-3 9 0 7 5-2 4-7 5-10 2-2-3 0-5 3-7z"/>'
    + '<path d="M310 42c3-2 7 0 6 4-1 3-6 4-8 1-2-2 0-4 2-5z"/>'
    + '<path d="M610 26c4-3 8 0 7 4-2 4-6 5-9 2-2-2 0-4 2-6z"/>'
    + '<path d="M745 52c3-2 7 0 6 4-1 3-5 4-8 1-1-2 0-4 2-5z"/>'
    + '</g>'
    + '</svg>';

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function list(v) { return Array.isArray(v) ? v : []; }

  function parse(iso) {
    var m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(iso || ''));
    return m ? new Date(Date.UTC(+m[1], +m[2] - 1, +m[3])) : null;
  }
  function iso(d) { return d.toISOString().slice(0, 10); }
  function shift(day, n) {
    var d = parse(day);
    if (!d) return day;
    d.setUTCDate(d.getUTCDate() + n);
    return iso(d);
  }
  function shortDate(day) {
    var d = parse(day);
    if (!d) return esc(day);
    return String(d.getUTCDate()).padStart(2, '0') + '/' + String(d.getUTCMonth() + 1).padStart(2, '0');
  }
  function title(day) {
    var d = parse(day);
    if (!d) return esc(day);
    return WEEKDAY[d.getUTCDay()] + ' ' + shortDate(day);
  }
  // 15/12: the weekday over a large date in the page title (reads the same as title() for screen readers)
  function titleHtml(day) {
    var d = parse(day);
    if (!d) return esc(day);
    return '<span class="jp-dayd__wday">' + WEEKDAY[d.getUTCDay()] + '</span> <span class="jp-dayd__date">' + esc(shortDate(day)) + '</span>';
  }

  function weekDays(day) {
    var d = parse(day);
    if (!d) return [];
    var wd = d.getUTCDay();
    var offset = (wd + 6) % 7; // Monday = 0 .. Sunday = 6
    var mon = shift(day, -offset);
    var out = [];
    for (var i = 0; i < 7; i++) out.push(shift(mon, i));
    return out;
  }

  function weekStripHtml(day, today, isDone, weekStatus) {
    var days = weekDays(day);
    if (!days.length) return '';
    var cells = days.map(function (di, idx) {
      var dt = parse(di);
      var wdShort = dt ? WEEKDAY_SHORT[dt.getUTCDay()] : '';
      var dm = shortDate(di);
      var isCurrent = di === day;
      var isToday = di === today;
      var isFuture = today && di > today;
      var known = weekStatus && Object.prototype.hasOwnProperty.call(weekStatus, di) ? !!weekStatus[di] : null;
      var isPastDone = isCurrent ? !!isDone : (known !== null ? known : false);
      var cls = 'jp-dayd__node'
        + (isCurrent ? ' is-current' : '')
        + (isToday ? ' is-today' : '')
        + (isFuture ? ' is-future' : ' is-past')
        + (isPastDone ? ' is-done' : '');
      // owner 15/12: the days studied carry the 済 seal of the Shinkansen pages, not a check mark; no lock glyph
      var badge = isPastDone ? '<span class="jp-dayd__node-tick" title="Đã học" lang="ja">済</span>' : '';
      var inner = '<span class="jp-dayd__circle">'
        + '<span class="jp-dayd__wd">' + esc(wdShort) + '</span>'
        + '<span class="jp-dayd__dm">' + esc(dm) + '</span>'
        + badge
        + '</span>'
        + (isToday ? '<span class="jp-dayd__today-tag">Hôm nay</span>' : '');
      var stepCls = 'jp-dayd__step' + (isFuture ? ' is-future' : ' is-past') + (isCurrent ? ' is-current' : '') + (isPastDone ? ' is-done' : '');
      var delayAttr = ' style="--jp-step-idx:' + idx + '"';
      if (isFuture) {
        return '<li class="' + stepCls + '"' + delayAttr + '><span class="' + cls + '" aria-disabled="true" title="'
          + esc(title(di) + ' (Chưa tới)') + '">' + inner + '</span></li>';
      }
      return '<li class="' + stepCls + '"' + delayAttr + '><a class="' + cls + '" href="?d='
        + esc(di) + '"' + (isCurrent ? ' aria-current="date"' : '') + ' title="' + esc(title(di)) + '">'
        + inner + '</a></li>';
    });
    return '<div class="jp-dayd__banner">'
      + '<nav class="jp-dayd__week" aria-label="Các ngày trong tuần"><ol class="jp-dayd__week-list">'
      + cells.join('') + '</ol></nav>'
      + '</div>';
  }

  var wrongCodes = {};
  var itemMeanings = {};
  function isWrong(it) {
    return !!wrongCodes[it.itemType + ':' + it.code] || it.correct === false || it.lastRating === 'FORGOT';
  }

  function itemHtml(it) {
    var wrong = isWrong(it);
    var cls = 'jp-dayd__item jp-dayd__item--' + String(it.itemType || 'VOCAB').toLowerCase() + (wrong ? ' is-wrong' : '');
    var meaning = it.meaning || itemMeanings[it.itemType + ':' + it.code] || '';
    var showReading = it.reading && it.reading !== it.label;
    var top = '<span class="jp-dayd__item-top">'
      + '<span lang="ja" class="jp-dayd__ja">' + esc(it.label || it.code) + '</span>'
      + (showReading ? '<span lang="ja" class="jp-dayd__rd">' + esc(it.reading) + '</span>' : '')
      + (wrong ? '<span class="jp-dayd__wrong-dot" aria-label="Cần ôn lại" title="Mục sai / chưa nhớ">Cần ôn</span>' : '')
      + '</span>';
    var sub = meaning
      ? '<span class="jp-dayd__mn" data-item-mn="' + esc(it.itemType + ':' + it.code) + '">' + esc(meaning) + '</span>'
      : (it.itemType !== 'KANA' ? '<span class="jp-dayd__mn" data-item-mn="' + esc(it.itemType + ':' + it.code) + '" hidden></span>' : '');
    var body = top + sub;
    if (WRITABLE[it.itemType]) {
      return '<li><button type="button" class="' + cls + '" title="Bấm để luyện viết" data-jpath-writing="'
        + esc(JSON.stringify({ itemType: it.itemType, code: it.code })) + '">' + body + '</button></li>';
    }
    // QA 27/11 B4: a grammar pattern opens its lesson (it has nothing to write)
    if (it.itemType === 'GRAMMAR' && it.code) {
      return '<li><a class="' + cls + '" title="Mở bài ngữ pháp" href="/learning/jlpt/grammar/' + encodeURIComponent(it.code) + '">' + body + '</a></li>';
    }
    return '<li><span class="' + cls + '">' + body + '</span></li>';
  }

  function bestScores(checks) {
    var best = {};
    list(checks).forEach(function (c) {
      if (!c || c.scorePercent === null || c.scorePercent === undefined || !c.tab) return;
      var s = Math.round(Number(c.scorePercent));
      if (!(c.tab in best) || s > best[c.tab]) best[c.tab] = s;
    });
    return best;
  }

  function dayHtml(d, day, today) {
    var x = d || {};
    var items = list(x.items);
    var wrongAll = list(x.wrongItems);
    wrongCodes = {};
    wrongAll.forEach(function (w) { if (w) wrongCodes[w.itemType + ':' + w.code] = true; });
    var strip = weekStripHtml(day, today, !!x.done, x.weekStatus);
    var nav = '<nav class="jp-dayd__nav" aria-label="Ngày khác"><a class="jp-btn jp-dayd__nav-btn" href="?d=' + esc(shift(day, -1)) + '">Hôm trước</a>'
      + (day < today ? '<a class="jp-btn jp-dayd__nav-btn" href="?d=' + esc(shift(day, 1)) + '">Hôm sau</a>' : '') + '</nav>';
    var reviewed = items.filter(function (i) { return i.lastAction === 'REVIEW_RATE'; });
    // F171: the badge counts what the sections show — one row per item, only the study tabs (it said 12 where the
    // history and the sections listed 10, because an item studied twice or a non-tab row counted again)
    var shownTypes = {};
    TABS.forEach(function (t) { shownTypes[t[0]] = true; });
    var seenFresh = {};
    var fresh = items.filter(function (i) {
      if (i.lastAction === 'REVIEW_RATE' || !shownTypes[i.itemType]) return false;
      var k = i.itemType + ':' + i.code;
      if (seenFresh[k]) return false;
      seenFresh[k] = true;
      return true;
    });
    var hasType = function (type) { return items.some(function (i) { return i.itemType === type; }); };
    // Owner 05/11: same look as the study parts; quiz results behind their own button
    var best = bestScores(x.checks);
    var scores = TABS.filter(function (t) { return t[0] in best; }).map(function (t) {
      return '<li><span>' + esc(t[1]) + ':</span> <b>' + best[t[0]] + '%</b></li>';
    });
    var statusText = x.done ? 'Đã xong ngày' : (items.length ? 'Chưa xong ngày' : 'Ngày này chưa học');
    var seal = '<span class="jp-dayd__seal" lang="ja" aria-hidden="true">済</span>';
    var statusCls = x.done ? 'jp-dayd__badge jp-dayd__badge--done' : (items.length ? 'jp-dayd__badge jp-dayd__badge--pending' : 'jp-dayd__badge');
    var cpBadge = Number(x.cpAwarded) > 0
      ? ' <span class="jp-dayd__points-sep">·</span> <span class="jp-dayd__badge jp-dayd__badge--cp">+' + esc(x.cpAwarded) + ' CP</span>'
      : '';
    // 15/12: one chip per fact (no "A · B" strings)
    // QA 16/12: the server's counters (same as History and the summary) when sent; the item lists are only a fallback
    var nNew = x.newLearned != null ? Number(x.newLearned) || 0 : fresh.length;
    var nRev = x.reviewed != null ? Number(x.reviewed) || 0 : reviewed.length;
    var countBadge = (nNew ? ' <span class="jp-dayd__badge jp-dayd__badge--count">' + nNew + ' mục mới</span>' : '')
      + (nRev ? ' <span class="jp-dayd__badge jp-dayd__badge--count">' + nRev + ' thẻ ôn</span>' : '');
    // owner 10/12 (mockup trang-12): title, week strip, parts, then Hôm trước/Hôm sau, then "Xem lại bài đã học"
    var html = '<div class="jp-dayd__hero-card">'
      + '<header class="jp-dayd__head"><h1 class="jp-page-head__title">' + titleHtml(day)
      + '<span class="jp-dayd__sep" aria-hidden="true"> · </span><span class="jp-dayd__kind">' + esc(KIND[x.kind] || 'Ngoài lộ trình') + '</span></h1></header>'
      + '<div class="jp-dayd__hero-row">'
      + '<div class="jp-dayd__hero-info">'
      + '<p class="jp-dayd__sum"><span class="' + statusCls + '">' + (x.done ? seal : '') + statusText + '</span>' + cpBadge + countBadge + '</p>'
      // owner 17/11: scores, "Học lại như mới" and "Làm lại kiểm tra" live in one card below (jpath-revisit.js)
      + (scores.length && !root.JpathRevisit ? '<details class="jp-dayd__quiz"><summary class="jp-btn jp-dayd__quiz-btn">Xem kết quả kiểm tra</summary><ul>'
        + scores.join('') + '</ul><a class="jp-link-btn" href="/learning/jlpt/history?day=' + esc(day)
        + '">Làm lại một bài kiểm tra</a></details>' : '')
      + '</div>'
      + '</div>' + strip;
    if (!items.length) {
      return html + nav + '<div class="jp-dayd__empty"><p class="jp-side__note">Chưa có mục học trong ngày này.</p>'
        + '<a class="jp-btn jp-btn--primary" data-back-auto href="/learning?view=jlpt">Về lộ trình</a></div>';
    }
    html += '<div class="jp-dayd__sections">';
    TABS.forEach(function (t) {
      var mine = fresh.filter(function (i) { return i.itemType === t[0]; });
      if (!mine.length) return;
      var wrong = mine.filter(isWrong).length;
      html += '<section class="jp-dayd__sec jp-dayd__sec--' + t[0].toLowerCase() + '">'
        + '<header class="jp-dayd__sec-head"><h2 class="jp-dayd__h"><span class="jp-dayd__h-title">' + esc(t[1]) + '</span>'
        + '<span class="jp-dayd__meta">' + mine.length + ' ' + t[2] + ' mới</span>'
        + (wrong ? ' <span class="jp-dayd__bad">sai ' + wrong + '</span>' : '') + '</h2>'
        + (WRITABLE[t[0]] && root && root.JpathWriting ? root.JpathWriting.barHtml(t[0], mine.map(function (i) { return i.code; })) : '')
        + '</header><ul class="jp-dayd__list jp-parts__items jp-dayd__list--' + t[0].toLowerCase() + '">'
        + mine.map(itemHtml).join('') + '</ul></section>';
    });
    if (reviewed.length) {
      var forgot = reviewed.filter(isWrong).length;
      html += '<section class="jp-dayd__sec jp-dayd__sec--review">'
        + '<header class="jp-dayd__sec-head"><h2 class="jp-dayd__h"><span class="jp-dayd__h-title">Ôn thẻ</span>'
        + '<span class="jp-dayd__meta">' + reviewed.length + ' thẻ: '
        + (reviewed.length - forgot) + ' nhớ, ' + forgot + ' quên</span></h2>'
        + (reviewed.length && WRITABLE[reviewed[0].itemType] && reviewed.every(function (r) { return r.itemType === reviewed[0].itemType; }) && root && root.JpathWriting ? root.JpathWriting.barHtml(reviewed[0].itemType, reviewed.map(function (i) { return i.code; })) : '')
        + '</header>'
        + '<ul class="jp-dayd__list jp-parts__items">'
        + reviewed.map(itemHtml).join('') + '</ul></section>';
    }
    html += '</div>';
    var tools = (day === today && hasType('KANJI') ? '<button type="button" class="jp-link-btn" data-jpath-writing="' + esc(JSON.stringify({ today: 'KANJI' }))
        + '">' + SVG_PEN + '<span>Luyện viết kanji</span></button>' : '')
      + (hasType('KANJI') ? '<button type="button" class="jp-link-btn" data-jpath-print="' + esc(JSON.stringify({ scope: 'DAY', tab: 'KANJI', day: day }))
        + '">' + SVG_PRINT + '<span>In kanji</span></button>' : '')
      + (hasType('VOCAB') ? '<button type="button" class="jp-link-btn" data-jpath-print="' + esc(JSON.stringify({ scope: 'DAY', tab: 'VOCAB', day: day }))
        + '">' + SVG_PRINT + '<span>In từ vựng</span></button>' : '');
    html += '<div class="jp-dayd__actions">'
      + '<div class="jp-dayd__actions-main">'
      + (wrongAll.length ? '<p class="jp-muted">Mục sai sẽ tự quay lại trong phần Ôn. <a class="jp-link-btn" href="/learning/jlpt/notebook">Xem Sổ tay</a></p>' : '')
      + tools + '</div></div>'; // owner 01/12: the back link at the top is the only one
    return html + nav + '<div data-jpath-revisit="' + esc(day) + '"></div>';
  }


  function hydrateMeanings(el, items) {
    if (!el || !root || !root.JpathApi) return;
    list(items).forEach(function (it) {
      if (!it || it.itemType === 'KANA' || !it.code) return;
      var key = it.itemType + ':' + it.code;
      var node = el.querySelector && el.querySelector('[data-item-mn="' + key + '"]');
      if (!node) return;
      if (itemMeanings[key]) {
        node.textContent = itemMeanings[key];
        node.hidden = false;
        return;
      }
      var url = BASE + '/items/' + encodeURIComponent(String(it.itemType).toLowerCase()) + '/' + encodeURIComponent(it.code);
      root.JpathApi.get(url).then(function (det) {
        var mn = det && det.meaning ? String(det.meaning).trim() : '';
        if (!mn) return;
        itemMeanings[key] = mn;
        var live = el.querySelector && el.querySelector('[data-item-mn="' + key + '"]');
        if (live) {
          live.textContent = mn;
          live.hidden = false;
        }
      }, function () { /* best-effort enrichment */ });
    });
  }

  function mount() {
    var doc = root && root.document;
    var el = doc && doc.getElementById && doc.getElementById('jpathDayRoot');
    if (!el || !root.JpathApi) return;
    // E2E-002: "today" is the learner's study day by the app clock, sent with every day detail; the browser date is
    // only the first guess (a learner moved to a later day would otherwise be pushed back to the browser's today).
    var today = iso(new Date(Date.now() - new Date().getTimezoneOffset() * 60000));
    var m = /[?&]d=(\d{4}-\d{2}-\d{2})/.exec(String(root.location && root.location.search || ''));
    var day = m ? m[1] : today;
    // F185: a wrong (2026-02-31) or future ?d= errored forever or jumped silently; open today, say so, fix the URL
    var notice = '';
    if (m) {
      var probe = new Date(day + 'T00:00:00Z');
      if (isNaN(probe.getTime()) || probe.toISOString().slice(0, 10) !== day) { day = today; notice = 'Ngày trên đường dẫn không hợp lệ nên đang mở hôm nay.'; }
    } else if (/[?&]d=/.test(String(root.location && root.location.search || ''))) {
      notice = 'Ngày trên đường dẫn không hợp lệ nên đang mở hôm nay.';
    }
    function load() {
      if (el.setAttribute) el.setAttribute('aria-busy', 'true');
      var wDays = weekDays(day);
      var histQuery = wDays.length ? '?from=' + wDays[0] + '&to=' + wDays[wDays.length - 1] : '';
      var histPromise = root.JpathApi.get(BASE + '/history' + histQuery).then(function (h) {
        var map = {};
        if (h && Array.isArray(h.days)) {
          h.days.forEach(function (hd) {
            // Q8 (owner 24/11): a day is ticked only when its check was passed (done), not for a part studied halfway
            if (hd && hd.day) map[hd.day] = !!hd.done;
          });
        }
        return map;
      }, function () { return null; });
      Promise.all([root.JpathApi.get(BASE + '/history/' + day), histPromise]).then(function (res) {
        var d = res[0];
        var weekMap = res[1];
        if (d && d.today) today = String(d.today);
        // QA 16/12: with no ?d= the browser date was only a guess; the app clock (Demo can move it) decides today
        if (!m && !notice && d && d.today && day !== today) { day = today; load(); return; }
        if (day > today) { day = today; notice = 'Ngày đó chưa tới nên đang mở hôm nay.'; load(); return; }
        if (d && weekMap) d.weekStatus = weekMap;
        if (el.setAttribute) el.setAttribute('aria-busy', 'false'); if (el.classList) el.classList.remove('is-swapping');
        el.innerHTML = (notice ? '<p class="jp-day-notice" role="status">' + esc(notice) + '</p>' : '') + dayHtml(d, day, today);
        if (root.LearningBack) root.LearningBack.apply(doc);
        if (notice && root.history && root.history.replaceState) {
          try { root.history.replaceState(null, '', '?d=' + encodeURIComponent(day)); } catch (e) { /* ignore */ }
        }
        if (root.JpathPrint && root.JpathPrint.bind) root.JpathPrint.bind(el);
        if (root.JpathWriting && root.JpathWriting.bind) root.JpathWriting.bind(el);
        hydrateMeanings(el, d && d.items);
        if (root && root.JpathWriting) root.JpathWriting.wireBars(el);
      }, function () {
        if (el.setAttribute) el.setAttribute('aria-busy', 'false'); if (el.classList) el.classList.remove('is-swapping');
        el.innerHTML = '<p class="jp-alert" role="alert">Chưa tải được ngày này. <button type="button" class="jp-btn" data-day-retry>Thử lại</button></p>';
        var retry = el.querySelector && el.querySelector('[data-day-retry]');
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

  return { dayHtml: dayHtml, shift: shift, weekDays: weekDays, mount: mount };
});
