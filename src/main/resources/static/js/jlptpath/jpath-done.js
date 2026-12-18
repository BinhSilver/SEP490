/* [JLAS-W0108] jpath-done.js — the "Xong hôm nay" screen of the JLPT path (/learning/jlpt/done).
 *
 * Data: GET /api/learning/jlpt/today/summary (JpathDaySummaryView: kind, allDone, level, newLearned, reviewed,
 * accuracyPercent, cpToday, streak, levelPercentBefore/After, wrongItems).
 *
 * window.JpathDone:
 *   summaryHtml(summary)   allDone → "Xong phần hôm nay!" (SKILL: "Xong ngày kỹ năng!") with counts, accuracy, CP,
 *                          streak, level delta and today's wrong items (.jp-celebrate, ≤ 1.2 s, off under reduced
 *                          motion); "Học thêm 5 mục" per tab (data-extra-tab), "Luyện viết hôm nay"
 *                          (writing, print and revisit live in the day detail mounted under "Chi tiết & luyện thêm"),
 *                          <div data-jpath-extra-links>. Not done → "Phần hôm nay chưa xong" + /learning.
 *   extraRequest(tab)      → {tab, mode:'EXTRA', count:5} for POST /sessions
 *   mount(el, env)         loads the summary into el (#jpathDoneRoot on the page)
 * Needs jpath-api.js and jpath-display.js.
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathDone = api;
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var BASE = '/api/learning/jlpt';
  var EXTRA_COUNT = 5;
  var EXTRA_TABS = [['VOCAB', 'Từ vựng'], ['KANJI', 'Kanji'], ['GRAMMAR', 'Ngữ pháp']];
  var MSG_FAILED = 'Chưa tải được kết quả hôm nay. Thử lại sau.';
  var MSG_EXTRA_FAILED = 'Chưa mở được lượt học thêm. Thử lại sau.';

  function esc(v) {
    if (v === null || v === undefined) return '';
    return String(v).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }
  function num(v) { var n = Number(v); return isFinite(n) ? n : 0; }
  function dataJson(obj) { return esc(JSON.stringify(obj)); }

  var WEEKDAY = ['Chủ nhật', 'Thứ hai', 'Thứ ba', 'Thứ tư', 'Thứ năm', 'Thứ sáu', 'Thứ bảy'];
  function dayTitle(iso) {
    var m = /^(\d{4})-(\d{2})-(\d{2})/.exec(String(iso || ''));
    if (!m) return String(iso || '');
    return WEEKDAY[new Date(Date.UTC(+m[1], +m[2] - 1, +m[3])).getUTCDay()] + ' ' + m[3] + '/' + m[2];
  }

  function extraRequest(tab) { return { tab: tab, mode: 'EXTRA', count: EXTRA_COUNT }; }

  function summaryHtml(summary) {
    var s = summary || {};
    if (!s.allDone) {
      return '<section class="jp-done jp-card" aria-labelledby="jp-done-title"><h1 class="jp-done__title" id="jp-done-title">'
        + 'Phần hôm nay chưa xong</h1><p>Hoàn thành các phần còn lại trong lộ trình.</p>'
        + '<a class="jp-btn jp-btn--primary" href="/learning?view=jlpt">Về lộ trình học</a></section>';
    }
    // Owner 05/11 (approved mock-up): everything visible, a clear "what next" row, a way back and the day's detail.
    var before = num(s.levelPercentBefore);
    var after = num(s.levelPercentAfter);
    // owner 10/12: Shinkansen look = mockup trang-11 (stamp 済, date under the title, ticket back to the path)
    var html = '<section class="jp-done jp-sk-done" aria-labelledby="jp-done-title">'
      + '<div class="done-hero"><span class="stamp" lang="ja" aria-hidden="true">済</span>'
      + '<h1 class="jp-done__title" id="jp-done-title">' + (s.kind === 'SKILL' ? 'Xong ngày kỹ năng' : 'Xong phần hôm nay') + '</h1>'
      + (s.day ? '<p class="muted jp-done__date">' + esc(dayTitle(s.day)) + '</p>' : '') + '</div>'
      + '<ul class="stats jp-done__stats"><li class="jp-done__stat"><strong>' + esc(num(s.newLearned)) + '</strong><span>mục mới</span></li>'
      + '<li class="jp-done__stat"><strong>' + esc(num(s.reviewed)) + '</strong><span>thẻ đã ôn</span></li>';
    if (s.accuracyPercent !== null && s.accuracyPercent !== undefined) {
      html += '<li class="jp-done__stat"><strong>' + esc(num(s.accuracyPercent)) + '%</strong><span>trả lời đúng</span></li>';
    }
    html += '<li class="jp-done__stat jp-done__cp"><strong>+' + esc(num(s.cpToday)) + '</strong><span>CP · chuỗi '
      + esc(num(s.streak)) + ' ngày</span></li></ul>'
      + '<div class="jp-done__progress"><div class="lvl jp-done__level"><span>Tiến độ ' + esc(s.level || '') + ': ' + before + '% → ' + after + '%</span>'
      + '<i class="jp-done__bar" aria-hidden="true"><b style="width:' + Math.max(0, Math.min(100, after)) + '%"></b></i></div>'
      + '<p class="muted jp-done__note">Đầu ngày → cuối ngày · Chỉ tính Từ vựng, Kanji và Ngữ pháp.</p></div>';
    var wrong = (s.wrongItems || []).filter(function (w) { return w && (w.expression || w.code); });
    if (wrong.length) {
      html += '<div class="paper wrong jp-done__wrongbox"><p class="muted jp-done__label"><b>Mục sai hôm nay (' + wrong.length + ')</b> · sẽ tự quay lại trong phần Ôn</p>'
        + '<ul class="jp-done__wrong">' + wrong.map(function (w) {
          return '<li lang="ja">' + esc(w.expression || w.code) + '</li>';
        }).join('') + '</ul></div>';
    }
    // owner 10/12: no buttons under the summary (the fox pill goes back); the day detail opens below
    // owner 10/12: "Chi tiết & luyện thêm" is open and holds the day detail (same content as /learning/jlpt/day:
    // items, writing, print, notebook, revisit), so those buttons are not repeated here
    html += '<details class="paper jp-done__more" open><summary>Đã học hôm nay</summary><div class="jp-done__more-body">'
      + '<div class="jp-done__day" data-done-day></div>';
    // A skill day has no new learning, so it offers no extra rounds.
    if (s.kind !== 'SKILL') {
      html += '<section class="more5"><b>Còn sức? Học thêm 5 mục</b><div class="more5__c jp-done__extra" role="group" aria-label="Học thêm 5 mục">'
        + EXTRA_TABS.map(function (t) {
          return '<button type="button" class="jp-chip jp-done__chip" data-extra-tab="' + t[0] + '">' + esc(t[1]) + '</button>';
        }).join('') + '</div><p class="jp-done__hint">Học vượt nhiều sẽ làm tăng số thẻ ôn ngày mai.</p></section>';
    }
    html += '<div data-jpath-extra-links></div></div></details><p class="jp-status" role="status" data-part="status"></p>';
    return html + '</section>';
  }

  function closestAttr(target, attr, el) {
    var n = target;
    while (n && n !== el) {
      if (n.getAttribute && n.getAttribute(attr) !== null && n.getAttribute(attr) !== undefined) return n;
      n = n.parentNode;
    }
    return null;
  }

  function mount(el, options) {
    var o = options || {};
    var w = root || {};
    var api = o.api || w.JpathApi;
    var doc = o.document || w.document;
    var navigate = o.navigate || function (url) { w.location.href = url; };
    var D = w.JpathDisplay;
    var busy = false;

    function setChips(disabled, first) {
      var list = el.querySelectorAll ? el.querySelectorAll('[data-extra-tab]') : null;
      var chips = list ? Array.prototype.slice.call(list) : [];
      if (first && chips.indexOf(first) < 0) chips.push(first);
      chips.forEach(function (c) { c.disabled = disabled; });
    }

    function status(msg) {
      var p = el.querySelector && el.querySelector('[data-part="status"]');
      if (p) p.textContent = msg;
    }

    function load() {
      el.setAttribute('aria-busy', 'true');
      el.innerHTML = '<p class="jp-skel jp-skel--list" role="status" aria-busy="true"><span class="jp-skel__sr">Đang tải…</span><i class="jp-skel__b jp-skel__b--title"></i><i class="jp-skel__b jp-skel__b--line"></i><i class="jp-skel__b jp-skel__b--line"></i><i class="jp-skel__b jp-skel__b--short"></i></p>';
      return api.get(BASE + '/today/summary').then(function (summary) {
        el.innerHTML = summaryHtml(summary);
        el.setAttribute('aria-busy', 'false');
        var dayRoot = doc && doc.getElementById && doc.getElementById('jpathDayRoot'), slot = el.querySelector('[data-done-day]');
        if (dayRoot && slot) { slot.appendChild(dayRoot); dayRoot.hidden = false; }
        if (D && doc) D.rendered(el, doc);
      }, function () {
        el.setAttribute('aria-busy', 'false');
        el.innerHTML = '<div class="jp-done jp-card" role="alert"><p>' + esc(MSG_FAILED) + '</p>'
          + '<button type="button" class="jp-btn" data-action="reload">Thử lại</button></div>';
      });
    }

    // owner 18/12: each group of today's items (Chữ cái, Kanji, Ngữ pháp, Ôn thẻ) shows only its title and count;
    // a click on the title opens the items
    el.addEventListener('click', function (ev) {
      var t = ev.target;
      if (!t || !t.closest || t.closest('button, a, input, label')) return;
      var head = t.closest('[data-done-day] .jp-dayd__sec-head');
      if (!head) return;
      var sec = head.parentNode;
      var open = !sec.classList.contains('is-open');
      sec.classList.toggle('is-open', open);
      head.setAttribute('aria-expanded', open ? 'true' : 'false');
    });
    el.addEventListener('keydown', function (ev) {
      if (ev.key !== 'Enter' && ev.key !== ' ') return;
      var head = ev.target && ev.target.closest && ev.target.closest('[data-done-day] .jp-dayd__sec-head');
      if (!head || ev.target !== head) return;
      ev.preventDefault(); head.click();
    });
    if (root.MutationObserver) {
      new root.MutationObserver(function () {
        Array.prototype.forEach.call(el.querySelectorAll('[data-done-day] .jp-dayd__sec-head:not([tabindex])'), function (h) {
          h.setAttribute('tabindex', '0'); h.setAttribute('role', 'button'); h.setAttribute('aria-expanded', 'false');
        });
      }).observe(el, { childList: true, subtree: true });
    }

    el.addEventListener('click', function (ev) {
      var n = closestAttr(ev.target, 'data-extra-tab', el);
      if (n) {
        if (busy) return;
        busy = true;
        setChips(true, n);
        api.send('POST', BASE + '/sessions', extraRequest(n.getAttribute('data-extra-tab'))).then(function (view) {
          var id = view && view.sessionId;
          if (id === null || id === undefined) throw new Error('no session');
          navigate('/learning/jlpt/study?session=' + encodeURIComponent(id));
        }).catch(function (err) {
          busy = false;
          setChips(false, n);
          if (err && err.code === 'JPATH_EXTRA_CHECK_REQUIRED') {
            // F65: far ahead → the weekly check of this tab first
            var tab = n.getAttribute('data-extra-tab');
            status(err.message);
            api.send('POST', '/api/learning/jlpt/checks', { kind: 'FREE_QUIZ', tab: tab, source: 'WEEK', count: 10,
              direction: tab === 'GRAMMAR' ? null : 'MIXED', timerOn: false }).then(function (res) {
              var token = res && (res.token || res.checkToken);
              if (token) navigate('/learning/jlpt/check/' + encodeURIComponent(token) + '?return=%2Flearning%2Fjlpt%2Fdone');
            }, function () { /* the message stays */ });
            return;
          }
          status((err && (err.code || err.status) && err.message) || MSG_EXTRA_FAILED);
        });
        return;
      }
      var a = closestAttr(ev.target, 'data-action', el);
      if (a && a.getAttribute('data-action') === 'reload') load();
    });
    return load();
  }

  function mountPage() {
    var el = root && root.document && root.document.getElementById('jpathDoneRoot');
    return el ? mount(el, {}) : null;
  }

  if (root && root.document && typeof module === 'undefined') {
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', mountPage);
    else mountPage();
  }

  return { summaryHtml: summaryHtml, extraRequest: extraRequest, mount: mount, mountPage: mountPage };
});
