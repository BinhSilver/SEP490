/* [JLAS-W0108] jpath-warmup.js — the Smart Test warm-up library card (owner 28/11).
 *
 * GET /api/learning/jlpt/warmup → {active, level, targetLevel, mode, weekEnd, skills[{skill,label,state,attempts,
 * bestPct,extraLeft}], decision, mockLocked, pacePct}. Each weak base skill has a 20-question quiz of the level below
 * (POST /warmup/start {tab} → a check token), passed at 16/20, one attempt a day, in the first week. COMBINED study runs
 * the skills that are ready one after the other (back here with ?warmup=next starts the next one); SPLIT study gives
 * one button per skill. A waiting decision (OFFER_LOWER, ASK_MORE, FORCE_LOWER) replaces the card with its question
 * (POST /warmup/decision {action}).
 *
 * window.JpathWarmup = { cardHtml(view), readySkills(view), nextSkill(view), mount(el) }
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathWarmup = api;
  if (root && root.document && typeof module === 'undefined') {
    var start = function () { api.mount(root.document.querySelector('[data-slot="warmup"]')); };
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', start);
    else start();
  }
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var NEXT_RETURN = '/learning?view=jlpt&warmup=next';
  var STATE_VI = { PASSED: 'Đạt', WAIVED: 'Tự cam đoan', DONE_TODAY: 'Mai làm lại', READY: 'Chưa làm hôm nay',
    OFFER_LOWER: 'Chưa đạt', ASK_MORE: 'Chưa đạt', FORCE_LOWER: 'Chưa đạt' };

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function list(x) { return Array.isArray(x) ? x : []; }
  function dayVi(iso) {
    var m = /^(\d{4})-(\d{2})-(\d{2})/.exec(String(iso || ''));
    return m ? m[3] + '/' + m[2] : '';
  }

  function readySkills(v) {
    return list(v && v.skills).filter(function (s) { return s.state === 'READY'; });
  }
  function nextSkill(v) {
    var r = readySkills(v);
    return r.length ? r[0].skill : null;
  }
  function stuckLabels(v) {
    return list(v.skills).filter(function (s) {
      return s.state === 'OFFER_LOWER' || s.state === 'ASK_MORE' || s.state === 'FORCE_LOWER';
    }).map(function (s) { return s.label; }).join(', ');
  }

  function button(label, attrs, primary) {
    return '<button type="button" class="jp-btn' + (primary ? ' jp-btn--primary' : '') + '" ' + attrs + '>' + esc(label) + '</button>';
  }

  function decisionHtml(v) {
    var names = esc(stuckLabels(v));
    var low = esc(v.level), target = esc(v.targetLevel);
    var title, sub, actions;
    if (v.decision === 'FORCE_LOWER') {
      title = 'Cần học ' + low + ' trước';
      sub = 'Khởi động ' + names + ' vẫn chưa đạt sau 2 lượt ôn thêm. Học chắc ' + low + ' rồi quay lại ' + target
        + '; phần đã học của ' + target + ' vẫn được giữ.';
      actions = button('Học ' + v.level, 'data-warmup-act="LOWER"', true);
    } else if (v.decision === 'ASK_MORE') {
      title = 'Ôn củng cố ' + low + ' thêm?';
      sub = 'Bạn có thể làm thêm 2 lượt Khởi động ' + names + '. Đạt thì học tiếp ' + target + ', chưa đạt thì học '
        + low + ' trước.';
      actions = button('Ôn thêm 2 lượt', 'data-warmup-act="MORE"', true)
        + '<button type="button" class="jp-link-btn" data-warmup-act="SELF">Không, tôi tự học được ' + target + '</button>';
    } else {
      title = 'Nên học ' + low + ' trước';
      var tried = list(v.skills).some(function (s) { return s.state === 'OFFER_LOWER' && Number(s.attempts) >= 5; });
      sub = 'Khởi động ' + names + (tried ? ' chưa đạt sau 5 lượt.' : ' chưa đạt khi đã hết tuần đầu (' + esc(dayVi(v.weekEnd)) + ').')
        + ' Học ' + low + ' trước sẽ chắc nền hơn.';
      actions = button('Học ' + v.level + ' trước', 'data-warmup-act="LOWER"', true)
        + '<button type="button" class="jp-link-btn" data-warmup-act="DECLINE">Vẫn học ' + target + '</button>';
    }
    return '<div class="jp-warmup" role="region" aria-label="Khởi động">'
      + '<div class="jp-warmup__text"><p class="jp-warmup__title">' + esc(title) + '</p>'
      + '<p class="jp-warmup__sub">' + sub + '</p></div>'
      + '<div class="jp-warmup__actions">' + actions + '</div>'
      + '<p class="jp-warmup__err" role="status" aria-live="polite" data-warmup-err hidden></p></div>';
  }

  function cardHtml(v) {
    if (!v || (!v.active && !v.decision)) return '';
    if (v.decision) return decisionHtml(v);
    var skills = list(v.skills);
    var chips = skills.map(function (s) {
      var extra = s.state === 'DONE_TODAY' && s.bestPct != null ? ' · cao nhất ' + s.bestPct + '%' : '';
      return '<li class="jp-warmup__skill is-' + esc(String(s.state).toLowerCase()) + '">' + esc(s.label) + ': '
        + esc(STATE_VI[s.state] || '') + esc(extra) + '</li>';
    }).join('');
    var ready = readySkills(v);
    var actions = '';
    if (v.mode === 'SPLIT') {
      actions = ready.map(function (s) {
        return button('Khởi động ' + s.label, 'data-warmup-tab="' + esc(s.skill) + '"', true);
      }).join('');
    } else if (ready.length) {
      actions = button('Làm bài Khởi động (' + ready.length + ' phần · ' + ready.length * 20 + ' câu)', 'data-warmup-run', true);
    }
    return '<div class="jp-warmup" role="region" aria-label="Khởi động">'
      + '<div class="jp-warmup__text"><p class="jp-warmup__title">Khởi động · nền ' + esc(v.level) + '</p>'
      + '<p class="jp-warmup__sub">Đạt hết đến ' + esc(dayVi(v.weekEnd)) + ' mở thi thử ' + esc(v.targetLevel)
      + ' · ' + esc(v.pacePct) + '% số mục mới.</p>'
      + '<details class="jp-warmup__more"><summary>Chi tiết</summary>'
      + '<p class="jp-warmup__detail">Mỗi kỹ năng 20 câu, cần đúng 16 câu (mỗi ngày 1 lượt).</p>'
      + '<ul class="jp-warmup__skills">' + chips + '</ul></details></div>'
      + (actions ? '<div class="jp-warmup__actions">' + actions + '</div>' : '')
      + '<p class="jp-warmup__err" role="status" aria-live="polite" data-warmup-err hidden></p></div>';
  }

  function showError(el, msg) {
    var e = el.querySelector && el.querySelector('[data-warmup-err]');
    if (!e) return;
    e.textContent = msg || 'Chưa mở được bài Khởi động. Thử lại sau.';
    e.hidden = false;
  }

  function open(el, tab, chained) {
    return Promise.resolve(root.JpathApi.send('POST', '/api/learning/jlpt/warmup/start', { tab: tab })).then(function (res) {
      var token = res && (res.token || res.checkToken);
      if (!token) throw new Error('');
      var back = chained ? NEXT_RETURN : '/learning?view=jlpt';
      root.location.assign('/learning/jlpt/check/' + encodeURIComponent(token) + '?return=' + encodeURIComponent(back));
    });
  }

  function wantsNext() {
    try { return /[?&]warmup=next(&|$)/.test(String(root.location && root.location.search || '')); } catch (e) { return false; }
  }

  function draw(el, v) {
    var html = cardHtml(v);
    el.hidden = !html;
    el.innerHTML = html;
  }

  function mount(el) {
    if (!el || !root.JpathApi) return null;
    return Promise.resolve(root.JpathApi.get('/api/learning/jlpt/warmup')).then(function (v) {
      draw(el, v);
      if (!el.innerHTML) return;
      // COMBINED: back from one part with ?warmup=next → the next ready part starts at once
      if (v.mode !== 'SPLIT' && !v.decision && wantsNext() && nextSkill(v)) {
        open(el, nextSkill(v), true).catch(function (e) { showError(el, e && e.message); });
      }
      var busy = false;
      el.onclick = function (ev) {
        var t = ev.target;
        if (busy || !t || !t.closest) return;
        var act = t.closest('[data-warmup-act]');
        var tabBtn = t.closest('[data-warmup-tab]');
        var run = t.closest('[data-warmup-run]');
        if (!act && !tabBtn && !run) return;
        busy = true;
        var job;
        if (act) {
          var action = act.getAttribute('data-warmup-act');
          var ask = root.JlasConfirm && action === 'SELF'
            ? root.JlasConfirm('Bạn cam đoan tự học được ' + v.targetLevel + ' mà không cần Khởi động thêm?',
              { confirmText: 'Tôi cam đoan', cancelText: 'Quay lại' })
            : true;
          job = Promise.resolve(ask).then(function (yes) {
            if (!yes) return null;
            return Promise.resolve(root.JpathApi.send('POST', '/api/learning/jlpt/warmup/decision', { action: action }))
              .then(function () { root.location.assign('/learning?view=jlpt'); });
          });
        } else {
          job = open(el, tabBtn ? tabBtn.getAttribute('data-warmup-tab') : nextSkill(v), !!run);
        }
        Promise.resolve(job).then(function () { busy = false; }, function (e) { busy = false; showError(el, e && e.message); });
      };
    }, function () { el.hidden = true; });
  }

  return { cardHtml: cardHtml, readySkills: readySkills, nextSkill: nextSkill, mount: mount };
});
