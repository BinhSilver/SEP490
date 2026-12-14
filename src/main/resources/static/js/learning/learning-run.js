/* [JLAS-W0108] learning-run.js — owner 01/12: "Học hết hôm nay" lists today's parts of every path being studied, one
 * "Bắt đầu học" starts them, and the learner goes from one part to the next without picking again.
 *
 * The run lives in this tab (sessionStorage) for today: {date, steps:[{key, title, url, kind}], auto}. next() asks
 * GET /api/learning/my-paths which paths are still not done today and opens the first one with auto=1; on that path's
 * page the entry action runs once (JLPT: "Học hôm nay"; Giao tiếp: the first situation not done). A done screen
 * (situation finished, JLPT study done) calls stepDone(): a short "Tiếp theo" then next(). With nothing left the run
 * ends on "Lộ trình của tôi". A small bar on every learning page shows the run and can stop it.
 *
 * window.LearningRun = { planHtml(view), stepsOf(view), firstLeft(view, steps), active(), start(view), next(),
 *   stop(), stepDone(doc), mount(doc) }
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.LearningRun = api;
  if (root && root.document && typeof module === 'undefined' && !root.__learningRunBound) {
    root.__learningRunBound = true;
    var go = function () { api.mount(root.document); };
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', go);
    else go();
  }
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var KEY = 'jlas.learning.run';
  var MY = '/learning/my';
  // where each kind of path starts its day, and what to click there once
  var ENTRY = {
    jlpt: { page: /^\/learning(\?|$)/, click: '[data-action="run-day"], [data-action="start-mode"][data-mode="COMBINED"]' },
    comm: { page: /^\/learning\/comm\/day(\?|$)/, click: '.jp-todo__item:not(.is-done) a.cp-btn-primary' }
  };

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function list(x) { return Array.isArray(x) ? x : []; }
  function today() {
    var d = new Date();
    return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
  }
  function kindOf(p) { return /^\/learning\/comm/.test(String(p && (p.todayUrl || p.url) || '')) ? 'comm' : 'jlpt'; }
  function safe(u) { return typeof u === 'string' && /^\/learning(\/|\?|$)/.test(u) && u.indexOf('//') < 0 ? u : null; }

  /** Today's parts still to do: ACTIVE, not a rest day, not done. */
  function stepsOf(view) {
    return list(view && view.paths).filter(function (p) {
      return p && p.status === 'ACTIVE' && !p.mockExamUrl && !p.restDay && !p.todayDone;
    }).map(function (p) {
      return { key: String(p.key), title: p.title || '', url: safe(p.todayUrl) || safe(p.url) || '/learning',
        kind: kindOf(p), minutes: Number(p.todayMinutesLeft) || 0 };
    });
  }

  /** The first step of the run whose path is still not done today, or null. */
  function firstLeft(view, steps) {
    var left = stepsOf(view);
    var keys = left.map(function (s) { return s.key; });
    var run = list(steps);
    for (var i = 0; i < run.length; i++) {
      var at = keys.indexOf(run[i].key);
      if (at >= 0) return left[at];
    }
    return null;
  }

  function planHtml(view) {
    var steps = stepsOf(view);
    if (!steps.length) return '';
    var total = steps.reduce(function (s, x) { return s + x.minutes; }, 0);
    var rows = steps.map(function (s, i) {
      return '<li class="lr-plan__row"><span class="lr-plan__n">' + (i + 1) + '</span><span class="lr-plan__t">'
        + esc(s.title) + '</span>' + (s.minutes ? '<span class="lr-plan__m">' + s.minutes + ' phút</span>' : '') + '</li>';
    }).join('');
    return '<div class="lr-plan" role="dialog" aria-modal="true" aria-labelledby="lrPlanTitle"><div class="lr-plan__box">'
      + '<h2 class="lr-plan__title" id="lrPlanTitle">Hôm nay học</h2>'
      + '<ol class="lr-plan__list">' + rows + '</ol>'
      + (total ? '<p class="lr-plan__sum">Khoảng ' + total + ' phút. Xong phần này tự sang phần sau.</p>' : '')
      + '<div class="lr-plan__actions"><button type="button" class="jp-btn" data-lr-cancel>Để sau</button>'
      + '<button type="button" class="jp-btn jp-btn--primary" data-lr-start>Bắt đầu học</button></div>'
      + '</div></div>';
  }

  function store() { try { return root.sessionStorage; } catch (e) { return null; } }
  function read() {
    try {
      var r = JSON.parse((store() && store().getItem(KEY)) || 'null');
      return r && r.date === today() && Array.isArray(r.steps) ? r : null;
    } catch (e) { return null; }
  }
  function write(r) { try { if (store()) { if (r) store().setItem(KEY, JSON.stringify(r)); else store().removeItem(KEY); } } catch (e) { /* private mode */ } }

  function active() { return !!read(); }
  function stop() { write(null); }

  function go(url) { if (root.location) root.location.assign(url); }

  function fetchView() {
    return root.JpathApi ? Promise.resolve(root.JpathApi.get('/api/learning/my-paths')) : Promise.reject(new Error('no api'));
  }

  function start(view) {
    var steps = stepsOf(view);
    if (!steps.length) return;
    write({ date: today(), steps: steps, auto: true, current: steps[0].key });
    go(steps[0].url);
  }

  function next() {
    var run = read();
    if (!run) { go(MY); return Promise.resolve(); }
    return fetchView().then(function (view) {
      var s = firstLeft(view, run.steps);
      if (!s) { stop(); go(MY + '?today=done'); return; }
      run.auto = true;
      run.current = s.key;
      write(run);
      go(s.url);
    }, function () { go(MY); });
  }

  function currentStep(run) {
    var steps = list(run && run.steps);
    for (var i = 0; i < steps.length; i++) if (steps[i].key === run.current) return { step: steps[i], index: i };
    return steps.length ? { step: steps[0], index: 0 } : null;
  }

  function barHtml(run, doneMsg) {
    var cur = currentStep(run);
    if (!cur) return '';
    var n = run.steps.length;
    var text = doneMsg || ('Học hết hôm nay · ' + (cur.index + 1) + '/' + n + ': ' + cur.step.title);
    return '<div class="lr-bar" role="status"><span class="lr-bar__text">' + esc(text) + '</span>'
      + '<button type="button" class="jp-btn jp-btn--primary jp-btn--sm" data-lr-next>' + (doneMsg ? 'Tiếp tục' : 'Phần tiếp theo') + '</button>'
      + '<button type="button" class="jp-link-btn" data-lr-stop>Dừng</button></div>';
  }

  function drawBar(doc, run, doneMsg) {
    var old = doc.querySelector('.lr-bar');
    if (old) old.remove();
    if (!doneMsg) return null; // owner 10/12: not in the mockup — no standing bar; only the short "done, moving on" note
    var html = barHtml(run, doneMsg);
    if (!html || !doc.body) return null;
    doc.body.insertAdjacentHTML('beforeend', html);
    var bar = doc.querySelector('.lr-bar');
    bar.addEventListener('click', function (ev) {
      if (ev.target.closest('[data-lr-next]')) next();
      else if (ev.target.closest('[data-lr-stop]')) { stop(); bar.remove(); }
    });
    return bar;
  }

  /** A part of today just finished (situation done screen, JLPT study done): say so, then go on after 3 s. */
  function stepDone(doc) {
    var d = doc || (root && root.document);
    var run = read();
    if (!run || !d) return false;
    var bar = drawBar(d, run, 'Xong phần này. Đang sang phần tiếp theo…');
    var t = root.setTimeout(next, 3000);
    if (bar) bar.querySelector('[data-lr-stop]').addEventListener('click', function () { root.clearTimeout(t); });
    return true;
  }

  /** On the path page of the current step with auto set: run its entry action once, when it is drawn. */
  function autoEnter(doc, run) {
    var cur = currentStep(run);
    if (!cur || !run.auto) return;
    var entry = ENTRY[cur.step.kind];
    var here = root.location.pathname + (root.location.search || '');
    if (!entry || !entry.page.test(here)) return;
    var tries = 0;
    var timer = root.setInterval(function () {
      var btn = doc.querySelector(entry.click);
      if (btn || ++tries > 40) {
        root.clearInterval(timer);
        if (!btn) return;
        run.auto = false;
        write(run);
        btn.click();
      }
    }, 150);
  }

  function mount(doc) {
    if (!doc || !root.location) return;
    // "Học hết hôm nay" on Lộ trình của tôi opens the plan instead of one path
    doc.addEventListener('click', function (ev) {
      var a = ev.target.closest && ev.target.closest('[data-mp-all]');
      if (!a || ev.ctrlKey || ev.metaKey || ev.shiftKey) return;
      ev.preventDefault();
      fetchView().then(function (view) {
        var html = planHtml(view);
        if (!html) { go(a.getAttribute('href')); return; }
        style(doc);
        doc.body.insertAdjacentHTML('beforeend', html);
        var plan = doc.querySelector('.lr-plan');
        var startBtn = plan.querySelector('[data-lr-start]');
        if (startBtn && startBtn.focus) startBtn.focus();
        plan.addEventListener('click', function (e) {
          if (e.target.closest('[data-lr-start]')) start(view);
          else if (e.target.closest('[data-lr-cancel]') || e.target === plan) plan.remove();
        });
      }, function () { go(a.getAttribute('href')); });
    });
    var run = read();
    if (!run) return;
    if (/^\/learning\/my(\?|$)/.test(root.location.pathname)) return;
    style(doc);
    // the JLPT study ends on the path page with ?saved=1: that part is done, go on
    if (root.location.pathname === '/learning' && /[?&]saved=1/.test(root.location.search || '')) { stepDone(doc); return; }
    drawBar(doc, run);
    autoEnter(doc, run);
  }

  function style(doc) {
    if (doc.getElementById('lrStyle') || !doc.head) return;
    doc.head.insertAdjacentHTML('beforeend', '<style id="lrStyle">'
      + '.lr-bar{position:fixed;left:50%;bottom:16px;transform:translateX(-50%);z-index:900;display:flex;align-items:center;gap:12px;'
      + 'max-width:calc(100% - 32px);padding:8px 8px 8px 16px;border:1px solid var(--jp-line,#ddd6f3);border-radius:999px;'
      + 'background:var(--jp-surface,#fff);box-shadow:0 6px 24px rgba(40,20,90,.12);font-size:14px;font-weight:500}'
      + '.lr-bar__text{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}'
      + '.lr-plan{position:fixed;inset:0;z-index:1000;display:flex;align-items:center;justify-content:center;padding:16px;background:rgba(20,10,40,.45)}'
      + '.lr-plan__box{width:min(440px,100%);padding:24px;border-radius:16px;background:var(--jp-surface,#fff)}'
      + '.lr-plan__title{margin:0 0 12px;font-size:20px;font-weight:600}'
      + '.lr-plan__list{list-style:none;margin:0;padding:0;display:grid;gap:8px}'
      + '.lr-plan__row{display:flex;align-items:center;gap:12px;padding:10px 12px;border:1px solid var(--jp-line,#ddd6f3);border-radius:10px}'
      + '.lr-plan__n{font-weight:600;color:var(--jp-primary,#5b2bb5)}.lr-plan__t{flex:1;font-weight:500}.lr-plan__m{color:var(--jp-muted,#6b6880)}'
      + '.lr-plan__sum{margin:12px 0 0;color:var(--jp-muted,#6b6880)}'
      + '.lr-plan__actions{display:flex;justify-content:flex-end;gap:8px;margin-top:16px}'
      + '@media (max-width:560px){.lr-bar{bottom:8px;border-radius:14px}}'
      + '</style>');
  }

  return { planHtml: planHtml, stepsOf: stepsOf, firstLeft: firstLeft, active: active, start: start, next: next,
    stop: stop, stepDone: stepDone, mount: mount };
});
