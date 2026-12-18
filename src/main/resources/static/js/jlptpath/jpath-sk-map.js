/* [JLAS-W0108] jpath-sk-map.js — the JLPT path page drawn like the approved mockup target/mau-thiet-ke/shinkansen-lo-trinh.html
 * (owner 10/12: "làm y chang mẫu"). Display layer only: data comes from the same GET endpoints the page already uses
 * (/path, /today, /parts, /kana-stage); every action is forwarded to the old control (start-mode, level cells, nudge)
 * or opens the old "Tự chọn bài" view, so the learning logic is unchanged. The old page stays in the DOM, hidden.
 * Styles: css/pages/jpath-sk-map.css (generated from the mockup, scoped under .jp-skm).
 * Scenery photos: images/learning/shinkansen/CREDITS.txt (Wikimedia Commons, CC BY-SA).
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathSkMap = api;
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';
  var TEMPLATE = "<div class=\"top\">\n<div>\n<h1 id=\"skm-title\">Chuyến Shinkansen JLPT của bạn</h1>\n<p id=\"skm-subtitle\">Mỗi ga nhỏ là một ngày học. Tới ga lớn là thi thử để lên cấp tiếp theo.</p>\n</div>\n<a class=\"alllines\" href=\"/learning/my\">Tất cả tuyến của tôi</a>\n<div class=\"switch\" role=\"group\" aria-label=\"Chọn lộ trình\">\n<button type=\"button\" aria-pressed=\"true\" data-path=\"jlpt\">JLPT</button>\n<button type=\"button\" aria-pressed=\"false\" data-path=\"comm\">Giao tiếp</button>\n</div>\n</div>\n<section class=\"route\" aria-label=\"Toàn tuyến\">\n<div class=\"route__name\"><span class=\"route__badge\" id=\"skm-lineBadge\">東</span><span id=\"skm-lineName\">Tuyến Tōkaidō · Sanyō, từ Nhập môn đến N1</span></div>\n<div class=\"big\" id=\"skm-big\"><div class=\"big__done\" id=\"skm-bigDone\"></div></div>\n</section>\n<section class=\"leg\" aria-label=\"Chặng đang đi\">\n<div class=\"leg__head\">\n<h2 id=\"skm-legTitle\"></h2>\n<div class=\"leg__meta\" id=\"skm-legMeta\"></div>\n</div>\n<div class=\"window\" id=\"skm-win\">\n<div class=\"strip\" id=\"skm-strip\"><img src=\"/images/learning/shinkansen/l1.webp\" style=\"width:1000px;object-position:50% 60%\" alt=\"\"><img src=\"/images/learning/shinkansen/l2.webp\" style=\"width:900px;object-position:50% 40%\" alt=\"\"><img src=\"/images/learning/shinkansen/l3.webp\" style=\"width:1000px;object-position:50% 55%\" alt=\"\"><img src=\"/images/learning/shinkansen/l4.webp\" style=\"width:1000px;object-position:50% 45%\" alt=\"\"></div>\n<div class=\"sky\" id=\"skm-sky\"><i class=\"sun\" id=\"skm-sun\"></i><i class=\"stars\"></i></div>\n<div class=\"tint\" id=\"skm-tint\"></div>\n<canvas class=\"fx\" id=\"skm-fx\"></canvas>\n<div class=\"season\" id=\"skm-seasonChip\"></div>\n<div class=\"haze\"></div>\n<div class=\"bed\" id=\"skm-bed\"></div>\n<svg class=\"train\" id=\"skm-train\" viewBox=\"0 0 230 42\" aria-hidden=\"true\">\n<defs>\n<linearGradient id=\"skm-tb\" x1=\"0\" y1=\"0\" x2=\"0\" y2=\"1\"><stop offset=\"0\" stop-color=\"#ffffff\"/><stop offset=\".45\" stop-color=\"#f3f5f8\"/><stop offset=\".8\" stop-color=\"#d5dbe3\"/><stop offset=\"1\" stop-color=\"#aeb6c1\"/></linearGradient>\n<linearGradient id=\"skm-tg\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"1\"><stop offset=\"0\" stop-color=\"#1b2433\"/><stop offset=\".6\" stop-color=\"#3b4b66\"/><stop offset=\"1\" stop-color=\"#7d93b5\"/></linearGradient>\n<linearGradient id=\"skm-ts\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"0\"><stop offset=\"0\" stop-color=\"#103d8f\"/><stop offset=\"1\" stop-color=\"#1f5fc4\"/></linearGradient>\n</defs>\n<path d=\"M2 10 Q2 6 7 6 H140 Q170 6 196 17 Q216 26 227 32 Q229 35 225 36 H2 Z\" fill=\"url(#skm-tb)\" stroke=\"#9aa3ae\" stroke-width=\".6\"/>\n<path d=\"M150 8.5 Q176 10 196 19 L184 20 Q166 13.5 148 12.5 Z\" fill=\"url(#skm-tg)\"/>\n<path d=\"M2 25 H160 Q190 27 214 33 L212 34.6 Q188 29.4 158 28.6 H2 Z\" fill=\"url(#skm-ts)\"/>\n<path d=\"M2 22.4 H150 Q170 23 186 25.6 L185 26.3 Q168 24 150 23.3 H2 Z\" fill=\"url(#skm-ts)\"/>\n<g class=\"win\" fill=\"#2a3446\"><rect x=\"10\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"17\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"24\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"31\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"38\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"45\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"52\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"59\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"80\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"87\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"94\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"101\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"108\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"115\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"122\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"129\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/><rect x=\"136\" y=\"12.5\" width=\"4.2\" height=\"5.2\" rx=\"1\"/></g>\n<path d=\"M72 7 V35 M144 7 V35\" stroke=\"#8a929d\" stroke-width=\"1\"/>\n<rect x=\"67\" y=\"11.5\" width=\"4\" height=\"13\" rx=\".8\" fill=\"none\" stroke=\"#9aa3ae\" stroke-width=\".7\"/>\n<rect x=\"139\" y=\"11.5\" width=\"4\" height=\"13\" rx=\".8\" fill=\"none\" stroke=\"#9aa3ae\" stroke-width=\".7\"/>\n<path d=\"M96 6 l6 -4 h10 l-5 4\" fill=\"none\" stroke=\"#6b737e\" stroke-width=\"1.1\"/>\n<rect x=\"2\" y=\"35.5\" width=\"212\" height=\"3\" fill=\"#7c848f\"/>\n<g fill=\"#2b2f36\"><rect x=\"14\" y=\"37\" width=\"16\" height=\"4\" rx=\"1.5\"/><rect x=\"52\" y=\"37\" width=\"16\" height=\"4\" rx=\"1.5\"/><rect x=\"88\" y=\"37\" width=\"16\" height=\"4\" rx=\"1.5\"/><rect x=\"124\" y=\"37\" width=\"16\" height=\"4\" rx=\"1.5\"/><rect x=\"168\" y=\"37\" width=\"16\" height=\"4\" rx=\"1.5\"/></g>\n<path d=\"M196 30 q4 1 6 3\" stroke=\"#fff3c4\" stroke-width=\"1.6\" stroke-linecap=\"round\"/>\n</svg>\n<div class=\"led\" aria-live=\"polite\"><span class=\"led__k\">Đang ở</span><b id=\"skm-ledNow\"></b><span class=\"led__k\">Ga sau</span><b id=\"skm-ledNext\"></b></div>\n</div>\n<div class=\"stations v-tanzaku\" id=\"skm-stationsBox\"><button class=\"stations__nav\" id=\"skm-stPrev\" aria-label=\"Xem các ga trước\">‹</button><div class=\"stations__row\" id=\"skm-stops\"></div><button class=\"stations__nav\" id=\"skm-stNext\" aria-label=\"Xem các ga sau\">›</button></div>\n</section>\n<section class=\"board\">\n<div class=\"today\">\n<div class=\"toprow\"><div class=\"today__foot\"><button type=\"button\" class=\"go-btn\" id=\"skm-goBtn\">Học tiếp</button><p class=\"note\" id=\"skm-dayNote\"></p></div><div class=\"wsk\" hidden><b class=\"wsk__t\"></b><div class=\"wsk__a\"><a class=\"wsk__go\" href=\"/learning/jlpt/settings\">Kiểm tra</a><button type=\"button\" class=\"wsk__no\">Để sau</button></div><img class=\"today__fox\" src=\"/images/mascots/fox/kitsu-encouraging-128.webp\" alt=\"\" aria-hidden=\"true\" width=\"56\" height=\"56\"></div></div>\n<div class=\"dayprog\" id=\"skm-dayprog\"></div><ul class=\"tasks\" id=\"skm-tasks\"></ul>\n\n</div>\n<aside class=\"side\">\n<div class=\"ticket\" id=\"skm-ticket\" aria-label=\"Vé của bạn\">\n</div>\n<nav class=\"side-tools\" aria-label=\"Công cụ\"><h3><span lang=\"ja\">道具</span>Công cụ</h3><ul>\n<li><a href=\"/learning/jlpt/confusables\" title=\"Phân biệt dễ nhầm\"><i lang=\"ja\">似</i>Dễ nhầm</a></li>\n<li><a href=\"/games\" title=\"Mini-game\"><i lang=\"ja\">遊</i>Game</a></li>\n<li><a href=\"/learning/jlpt/notebook\" title=\"Sổ tay\"><i lang=\"ja\">帳</i>Sổ tay</a></li>\n<li><a href=\"/learning/jlpt/settings\" title=\"Cài đặt lộ trình\"><i lang=\"ja\">設</i>Cài đặt</a></li>\n</ul></nav>\n<details class=\"side-more\" id=\"skm-luyen-them\"><summary>Luyện thêm</summary><div class=\"g\" data-skm-extra></div></details>\n</aside>\n</section>\n";
  var WEEK_SPAN = 5;
  var TAB_VI = { VOCAB: 'Từ vựng', KANJI: 'Kanji', GRAMMAR: 'Ngữ pháp', KANA: 'Chữ cái', REVIEW: 'Ôn thẻ', SKILL_QUIZ: 'Quiz ôn', READING: 'Đọc', LISTENING: 'Nghe', SKILL: 'Đọc · Nghe' };
  var TAB_BOX = { VOCAB: '語', KANJI: '字', GRAMMAR: '文', REVIEW: '札', KANA: 'か', SKILL_QUIZ: '問', READING: '読', LISTENING: '聴', SKILL: '読' };
  var TAB_UNIT = { VOCAB: 'từ mới', KANJI: 'Kanji mới', GRAMMAR: 'mẫu mới', KANA: 'hàng mới', SKILL_QUIZ: 'câu', READING: 'bài', LISTENING: 'bài', SKILL: 'bài' };
  var SEASONS = { he: ['夏', 'Mùa hè'], thu: ['秋', 'Mùa thu · lá đỏ'], dong: ['冬', 'Mùa đông · tuyết'], xuan: ['春', 'Mùa xuân · hoa anh đào'] };
  function esc(v) { return String(v == null ? '' : v).replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); }
  function sj(level) { var sk = root.JpathShinkansen; return sk && sk.stationJa ? sk.stationJa(level) : ''; }
  function ddmm(iso) { var m = /^(\d{4})-(\d{2})-(\d{2})/.exec(String(iso || '')); return m ? m[3] + '/' + m[2] + '/' + m[1] : ''; }
  function isDone(st) { return st === 'DONE' || st === 'TODAY_DONE' || st === 'KNOWN' || st === 'SKIPPED'; }

  /* pure: real API data -> the mockup's DATA shape */
  /* 11/12: a hanging tag names its stop by number (第七 = part 7); the first word of the part cut to 3 letters read as noise */
  function dayTag(n) {
    var d = ['', '一', '二', '三', '四', '五', '六', '七', '八', '九'], t = Math.floor(n / 10), u = n % 10;
    if (n < 1 || n > 99) return '第' + n;
    return '第' + (t > 1 ? d[t] : '') + (t ? '十' : '') + d[u];
  }
  function buildModel(path, today, kana, parts) {
    var kanaOn = !!(path.kanaTab && !path.kanaCompleted);
    var big = [];
    if (path.kanaTab) big.push({ k: sj('KANA'), lv: 'Nhập môn', sub: kanaOn ? 'Chữ cái · đang học' : 'Đã qua', s: kanaOn ? 'now' : 'done', level: 'KANA' });
    (path.levels || []).forEach(function (l) {
      var s = l.state === 'OPEN' ? (kanaOn ? 'lock' : 'now') : (l.state === 'LOCKED' ? 'lock' : 'done');
      var sub = path.stage === 'PASSED' && l.state === 'OPEN' ? 'Đã đậu'
        : s === 'now' ? 'Đang học · ' + (l.percent || 0) + '%' : (l.note || (s === 'lock' ? 'Xem trước' : 'Đã qua'));
      if (kanaOn && l.state === 'OPEN') sub = 'Mở sau Nhập môn';
      big.push({ k: sj(l.level), lv: l.level, sub: sub, s: s, level: l.level });
    });
    var days = [];
    if (kanaOn) {
      (kana && kana.parts || []).forEach(function (p) {
        var rows = p.rows || [];
        var jp = rows.slice(0, 2).map(function (r) { return String(r).replace(/^(Hàng|Âm ghép)\s*/, '').charAt(0); }).join('・');
        days.push({ kind: 'day', jp: jp, vi: p.script === 'KATAKANA' ? 'Katakana' : 'Hiragana', st: p.status, part: p.index, tab: 'KANA', rows: rows });
      });
    } else {
      var list = parts && parts.parts || [];
      for (var w = 0; w * WEEK_SPAN < list.length; w++) {
        var slice = list.slice(w * WEEK_SPAN, (w + 1) * WEEK_SPAN);
        slice.forEach(function (p) {
          
          days.push({ kind: 'day', jp: dayTag(p.index), vi: 'Phần ' + p.index, st: p.status, part: p.index, of: list.length, tab: parts.tab, items: p.items || [], day: p.day || null,
            nextNo: list.filter(function (x) { return x.status === 'NEXT' && x.index < p.index; }).length });
        });
        var allDone = slice.every(function (p) { return isDone(p.status); });
        days.push({ kind: 'check', jp: '確認', vi: 'Kiểm tra tuần ' + (w + 1), st: allDone ? 'NEXT' : 'LOCKED', week: w + 1,
          from: slice[0].index, to: slice[slice.length - 1].index });
      }
      // the server gives mockExamUrl only when the exam is open; a finished path keeps it as done
      var passed = path.stage === 'PASSED' && path.openLevel === path.targetLevel;
      // owner 15/12: to the exam list of the level, never straight into one exam
      var examUrl = /^\/[^/\\]/.test(String(path.mockExamUrl || '')) ? '/learning/jlpt/skills#luyen-de' : '';
      // the target is passed: the whole line is travelled, every part stays open to study again
      if (passed) days.forEach(function (d) { d.st = 'DONE'; });
      if (days.length) days.push({ kind: 'exam', jp: '試験', vi: 'Luyện đề ' + (path.openLevel || ''), st: passed ? 'DONE' : examUrl ? 'NEXT' : 'LOCKED', url: examUrl });
    }
    var now = days.findIndex(function (d) { return d.kind === 'day' && /^TODAY/.test(d.st); }) + 1;
    if (!now) now = days.findIndex(function (d) { return d.kind === 'day' && !isDone(d.st); }) + 1;
    // No scheduled or unfinished part: stop at the available exam, or the last review if still locked.
    if (!now) now = Math.max(1, days.length - (!kanaOn && !examUrl ? 1 : 0));
    var cur = big.filter(function (b) { return b.s === 'now'; })[0] || big[0] || { k: '', lv: '' };
    var prev = big[Math.max(0, big.indexOf(cur) - 1)] || cur;
    var legTitle = kanaOn ? 'Chặng <span>' + esc(cur.k) + '</span> · Chữ cái'
      : 'Chặng <span>' + esc(prev === cur ? cur.k : prev.k) + '</span> đến <span>' + esc(cur.k) + '</span> · cấp ' + esc(cur.lv);
    if (passed && days.length) now = days.length;
    var target = path.targetLevel || path.openLevel;
    var doneDays = days.filter(function (x) { return x.kind === 'day' && isDone(x.st); }).length;
    var allDays = days.filter(function (x) { return x.kind === 'day'; }).length;
    var goalFinish = path.targetFinish || path.levelFinish;
    // owner 15/12: "Còn" counts the days until the "Đến nơi" date, so the two never disagree
    var dated = !passed && goalFinish && today && today.day;
    var left = passed ? 0 : dated ? Math.max(0, Math.round((Date.parse(goalFinish) - Date.parse(today.day)) / 86400000))
      : Math.max(0, allDays - doneDays);
    return {
      kanaOn: kanaOn, big: big, days: days, total: Math.max(1, days.length), now: now, legTitle: legTitle,
      bigDone: big.length > 1 ? 'calc((100% - 100%/' + big.length + ') * ' + (Math.max(0, big.indexOf(cur)) / (big.length - 1)).toFixed(3) + ')' : '0%',
      tab: parts && parts.tab || 'VOCAB', ticket: { f1: big[0] ? big[0].k : '', f2: big[0] ? big[0].lv : '', t1: sj(target), t2: target, goal: target,
        perDay: (path.sliders && path.sliders.dailyMinutes || '') + ' phút', arrive: passed ? 'Đã đậu' : ddmm(goalFinish), went: doneDays, left: left, unit: passed ? 'phần' : 'ngày' },
      today: today, openLevel: path.openLevel,
      passedLabel: passed ? 'Đã đậu ' + path.openLevel : '',
      passedUrl: passed ? '/learning/jlpt/levels/' + encodeURIComponent(path.openLevel) + '/certificate'
        + (path.pathId ? '?pathId=' + encodeURIComponent(path.pathId) : '') : ''
    };
  }

  function tasksFor(model) {
    var t = model.today || {};
    var rows = [];
    (t.combinedSteps || []).forEach(function (s) {
      if (s.key === 'REVIEW') { if (s.total > 0) rows.push({ tab: 'REVIEW', name: 'Ôn thẻ · ' + (s.complete ? 'xong' : s.done + '/' + s.total + ' thẻ'), done: !!s.complete, min: s.total + ' thẻ đến hạn' }); return; }
      if (!s.total && s.complete) return;
      rows.push({ tab: s.key, name: (TAB_VI[s.key] || s.key) + (!s.total ? '' : ' · ' + (s.key === 'KANA' ? s.total + ' hàng mới' : s.done + '/' + s.total + ' ' + (TAB_UNIT[s.key] || 'mục'))), done: !!s.complete, active: !!s.active, min: s.minutes ? s.minutes + ' phút' : '' });
    });
    if (!rows.length) (t.tabs || []).forEach(function (x) {
      if (!x.newTarget && !x.reviewDue) return;
      rows.push({ tab: x.tab, name: (TAB_VI[x.tab] || x.tab) + ' · ' + x.newDone + '/' + x.newTarget + ' ' + (TAB_UNIT[x.tab] || 'mục'), done: !!x.done, min: x.reviewDue ? 'Ôn ' + x.reviewDue : '' });
    });
    return rows;
  }

  function mount(host, deps) {
    var model = null, picked = null, camP = 0, tween = null, rowTween = null, STRIP_W = 3800, builtFor = false, curSeason = 'he';
    var $ = function (id) { return host.querySelector('#skm-' + id); };
    var oldRoot = deps.oldRoot;
    function old(sel) { return oldRoot.querySelector(sel); }
    var ease = function (t) { return t < .5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2; };
    var RM = root.matchMedia && root.matchMedia('(prefers-reduced-motion: reduce)').matches;
    function dayInfo(i) { return model.days[i - 1] || { kind: 'day', jp: '', vi: '' }; }
    function clsFor(i) {
      // An open weekly check is not necessarily passed just because the train went past it.
      var d = dayInfo(i), done = isDone(d.st), now = i === model.now;
      var lock = d.st === 'LOCKED' && !now && d.kind !== 'day';
      return 'st-card' + (done ? ' st-card--done' : '') + (now ? ' st-card--now' : '') + (lock && d.kind !== 'exam' ? ' st-card--lock' : '') + (d.kind === 'exam' ? ' st-card--exam' : '');
    }
    function wk() {
      var span = model.weekSize || (model.kanaOn ? 5 : WEEK_SPAN + 1);
      var W = Math.max(1, Math.ceil(model.days.filter(function (d) { return d.kind !== 'exam'; }).length / span));
      var c = Math.min(W, Math.ceil(model.now / span) || 1), h = '';
      for (var w = 1; w <= W; w++) h += '<i class="wk__d ' + (w < c ? 'ok' : w === c ? 'on' : '') + (w === W ? ' ex' : '') + '" title="Tuần ' + w + '"></i>';
      return '<span class="wk"><span class="wk__n">Tuần <b>' + c + '</b>/' + W + '</span><span class="wk__r">' + h + '</span><span class="wk__e">' + (model.weekEnd || (model.passedUrl ? 'Đã đậu' : model.kanaOn ? 'Xong chữ cái' : 'Luyện đề')) + '</span></span>';
    }
    function place(p, vel) {
      if (!model) return;
      var W = $('win').clientWidth;
      $('strip').style.transform = 'translate3d(' + (-p * Math.max(0, STRIP_W - W)) + 'px,0,0)';
      var o = -Math.round(p * 20000);
      $('bed').style.backgroundPosition = o + 'px 0, ' + o + 'px 6px, ' + o + 'px 8px, 0 14px, ' + o + 'px 14px';
      var blur = Math.min(1.6, Math.abs(vel) * 900);
      $('strip').style.filter = blur > .15 ? 'blur(' + blur.toFixed(2) + 'px)' : '';
      $('win').classList.toggle('moving', blur > .15);
      miniAt(p); /* mockup: the mini train rides with the big one */
    }
    function moveTrain(pct, instant) {
      applyScene(pct);
      if (instant || RM) { cancelAnimationFrame(tween); camP = pct; place(pct, 0); }
      else {
        var from = camP, dist = pct - from, dur = Math.min(2600, 900 + Math.abs(dist) * 6000), t0 = performance.now(), last = from;
        cancelAnimationFrame(tween);
        var step = function (nowT) { var k = Math.min(1, (nowT - t0) / dur), p = from + dist * ease(k); place(p, p - last); last = p; camP = p; if (k < 1) tween = requestAnimationFrame(step); else place(p, 0); };
        tween = requestAnimationFrame(step);
      }
      var i = Math.min(model.total, Math.round(pct * (model.total - 1)) + 1);
      $('ledNow').textContent = dayInfo(i).vi;
      // at the last station there is no next one to announce
      var end = i >= model.total, label = $('ledNext').previousElementSibling;
      $('ledNext').textContent = end ? '' : dayInfo(i + 1).vi;
      if (label) label.style.display = end ? 'none' : '';
    }
    function drawStops() {
      var row = $('stops');
      if (!builtFor) {
        var h = '';
        for (var i = 1; i <= model.total; i++) { var d = dayInfo(i); h += '<button type="button" class="' + clsFor(i) + '" data-i="' + i + '"><span class="st-card__jp' + (String(d.jp || '').length >= 4 ? ' st-card__jp--long' : '') + '" lang="ja">' + esc(d.jp) + '</span><span class="st-card__vi">' + esc(d.vi) + '</span></button>'; }
        row.innerHTML = h; builtFor = true;
        Array.prototype.forEach.call(row.querySelectorAll('.st-card'), function (c) { c.onclick = function () { pick(+c.dataset.i, c); }; });
      }
      Array.prototype.forEach.call(row.querySelectorAll('.st-card'), function (c) { c.toggleAttribute('aria-current', +c.dataset.i === model.now); });
      glideRow(model.now);
    }
    function miniAt(p) {
      var row = $('stops'); if (!row || !row.children.length) return;
      var m = row.querySelector('.st-mini');
      if (!m) {
        m = document.createElement('span'); m.className = 'st-mini';
        m.innerHTML = '<svg viewBox="0 0 60 14" aria-hidden="true"><path d="M2 3h34c10 0 18 3 22 9v1H2z" fill="#fff" stroke="#9aa3b8"/><path d="M2 9h54" stroke="#1f4fa8" stroke-width="1.6"/><g fill="#26314a"><rect x="5" y="5" width="3" height="2"/><rect x="10" y="5" width="3" height="2"/><rect x="15" y="5" width="3" height="2"/><rect x="20" y="5" width="3" height="2"/><rect x="25" y="5" width="3" height="2"/><path d="M36 5h6l5 3h-11z"/></g></svg><span class="st-flag" aria-live="off"><span class="st-flag__txt"></span></span>';
        row.appendChild(m);
      }
      var tx = m.querySelector('.st-flag__txt'), name = dayInfo(model.now).vi;
      var when = model.passedUrl ? 'Đã đến đích' : isUpcoming(dayInfo(model.now)) ? 'Sắp tới' : 'Hôm nay';
      if (tx.textContent !== when + ' · ' + name) tx.textContent = name ? when + ' · ' + name : when;
      var f = p * (model.total - 1), i0 = Math.floor(f) + 1, i1 = Math.min(model.total, i0 + 1), t = f - Math.floor(f);
      var c = function (i) { var el = row.querySelector('[data-i="' + i + '"]'); return el ? el.offsetLeft + el.offsetWidth / 2 : 0; };
      var fl = m.querySelector('.st-flag');
      // every situation learned: nothing is coming next, so the train carries no flag
      if (fl) fl.hidden = picked !== model.now || !!(model.today && model.today.finished);
      var x = Math.max(0, c(i0) + (c(i1) - c(i0)) * t - 30);
      m.style.transform = 'translateX(' + x + 'px)';
      /* no room on the left (first station): the flag goes after the train instead of being cut off */
      if (!fl || fl.hidden) return;
      if (!row.__pad) { row.__pad = 1; var need = fl.offsetWidth + 70 - c(1); if (need > 0) { row.style.paddingLeft = need + 'px'; } }
      var bounds = row.getBoundingClientRect();
      fl.classList.remove('is-after');
      if (fl.getBoundingClientRect().left < bounds.left + 4) fl.classList.add('is-after');
      var flagRect = fl.getBoundingClientRect();
      fl.style.visibility = flagRect.left < bounds.left || flagRect.right > bounds.right - 2 ? 'hidden' : '';
    }
    // On rotation the selected station can leave the viewport without a scroll event.
    if (root.ResizeObserver) {
      var lastWidth = $('stops').clientWidth;
      var stripSize = new root.ResizeObserver(function () {
        var row = $('stops'), width = row.clientWidth;
        if (!model || !host.isConnected || !width) return;
        if (width !== lastWidth) {
          lastWidth = width;
          cancelAnimationFrame(rowTween);
          row.scrollLeft = rowTarget(row, picked || model.now);
        }
        miniAt(camP);
      });
      stripSize.observe($('stops'));
    }
    function rowTarget(row, i) {
      var el = row.querySelector('[data-i="' + i + '"]');
      return el ? el.offsetLeft - row.clientWidth / 2 + el.offsetWidth / 2 : row.scrollLeft;
    }
    function glideRow(i) {
      var row = $('stops'); cancelAnimationFrame(rowTween);
      var from = row.scrollLeft, t0 = performance.now(), dur = RM ? 0 : 1400;
      var step = function (n) { var k = dur ? Math.min(1, (n - t0) / dur) : 1; row.scrollLeft = from + (rowTarget(row, i) - from) * ease(k); if (k < 1) rowTween = requestAnimationFrame(step); };
      rowTween = requestAnimationFrame(step);
    }
    /* owner 15/12: the scenery follows the journey and the clock, or whatever the learner picks behind the sakura */
    var SCENE_KEY = 'jpSkScene', scenePct = 0;
    var SEASON_PICKS = [['road', 'Theo chặng'], ['real', 'Theo ngày thật'], ['xuan', 'Xuân'], ['he', 'Hè'], ['thu', 'Thu'], ['dong', 'Đông']];
    var TIME_PICKS = [['auto', 'Theo giờ thật'], ['dawn', 'Sáng sớm'], ['day', 'Ban ngày'], ['dusk', 'Chiều'], ['night', 'Tối']];
    function scenePrefs() { try { return JSON.parse(root.localStorage.getItem(SCENE_KEY)) || {}; } catch (e) { return {}; } }
    function saveScene(key, value) {
      var p = scenePrefs(); p[key] = value;
      try { root.localStorage.setItem(SCENE_KEY, JSON.stringify(p)); } catch (e) { /* private mode: this visit only */ }
    }
    function sceneChip() {
      var chip = $('seasonChip');
      if (chip.querySelector('.season__btn')) return chip;
      var petals = '';
      for (var a = 0; a < 360; a += 72) petals += '<ellipse cx="0" cy="-5.5" rx="3.6" ry="5.2" transform="rotate(' + a + ')"/>';
      chip.innerHTML = '<button type="button" class="season__btn" aria-expanded="false" title="Chỉnh mùa và buổi">'
        + '<span class="season__hana" aria-hidden="true"><svg viewBox="-11 -11 22 22" width="18" height="18">' + petals + '<circle r="2" fill="#fff3b0"/></svg></span>'
        + '<span class="season__now"></span></button><div class="season__menu" hidden></div>';
      var btn = chip.querySelector('.season__btn'), menu = chip.querySelector('.season__menu');
      function close() { menu.hidden = true; btn.setAttribute('aria-expanded', 'false'); chip.classList.remove('is-open'); }
      function row(title, key, picks, current) {
        return '<p>' + title + '</p><div role="group" aria-label="' + title + '">' + picks.map(function (x) {
          return '<button type="button" data-scene="' + key + '" data-value="' + x[0] + '" aria-pressed="' + (current === x[0]) + '">' + x[1] + '</button>';
        }).join('') + '</div>';
      }
      function draw() {
        var p = scenePrefs();
        menu.innerHTML = row('Mùa', 'season', SEASON_PICKS, p.season || 'road') + row('Buổi', 'time', TIME_PICKS, p.time || 'auto');
      }
      btn.onclick = function () {
        if (!menu.hidden) { close(); return; }
        draw(); menu.hidden = false; btn.setAttribute('aria-expanded', 'true'); chip.classList.add('is-open');
      };
      menu.onclick = function (e) {
        var pick = e.target.closest('[data-scene]');
        if (!pick) return;
        e.stopPropagation();
        saveScene(pick.getAttribute('data-scene'), pick.getAttribute('data-value'));
        applyScene(scenePct); draw();
      };
      document.addEventListener('click', function (e) { if (!chip.contains(e.target)) close(); });
      chip.addEventListener('keydown', function (e) { if (e.key === 'Escape') { close(); btn.focus(); } });
      return chip;
    }
    function applyScene(pct) {
      scenePct = pct;
      var w = $('win'), now = new Date(), h = now.getHours(), m = now.getMonth(), p = scenePrefs();
      var clock = h >= 5 && h < 8 ? 'dawn' : h >= 8 && h < 16 ? 'day' : h >= 16 && h < 19 ? 'dusk' : 'night';
      var t = p.time === 'dawn' || p.time === 'day' || p.time === 'dusk' || p.time === 'night' ? p.time : clock;
      var byRoad = pct < .25 ? 'he' : pct < .5 ? 'thu' : pct < .8 ? 'dong' : 'xuan';
      var byMonth = m >= 2 && m <= 4 ? 'xuan' : m >= 5 && m <= 7 ? 'he' : m >= 8 && m <= 10 ? 'thu' : 'dong';
      curSeason = p.season === 'real' ? byMonth : SEASONS[p.season] ? p.season : byRoad;
      w.className = 'window' + (w.classList.contains('moving') ? ' moving' : '') + ' t-' + t + ' s-' + curSeason;
      var s = SEASONS[curSeason];
      sceneChip().querySelector('.season__now').innerHTML = '<b lang="ja">' + s[0] + '</b>' + s[1];
    }
    function forward(sel) { var el = old(sel); if (el) { el.click(); return true; } return false; }
    function startMode(mode, tab) {
      var button = document.createElement('button');
      button.type = 'button';
      button.hidden = true;
      button.setAttribute('data-action', 'start-mode');
      button.setAttribute('data-mode', mode);
      if (tab) button.setAttribute('data-tab-key', tab);
      oldRoot.appendChild(button);
      button.click();
      button.remove();
    }
    // QA 16/12 #9: the day's parts can be done while due cards are still waiting; that day is not over yet
    function workLeft() {
      if (!model || model.hooks) return false;
      return (model.tasks || tasksFor(model)).some(function (r) { return !r.done; });
    }
    // the train can wait at a station that is not today's lesson (rest day, or today is already done)
    function isUpcoming(d) {
      var t = model.today || {};
      return !!t.noLesson || !!(t.allDone && !workLeft() && !(d.kind === 'day' && isDone(d.st)));
    }
    function startToday() {
      if (model && model.hooks && model.hooks.today) { model.hooks.today(); return; }
      if (model && model.passedUrl) { root.location.assign(model.passedUrl); return; }
      if (model && model.today && model.today.allDone && workLeft()) {
        var solo = host.querySelector('#skm-tasks [data-skm-solo]');
        if (solo) { solo.click(); return; }
      }
      if (model && model.today && model.today.allDone) { root.location.assign('/learning/jlpt/done'); return; }
      if (forward('[data-slot="today"] [data-action="run-day"]')) return;
      if (forward('[data-slot="today"] [data-action="start-mode"][data-mode="COMBINED"]')) return;
      if (old('[data-slot="today"] [data-action="start-mode"]')) { startMode('COMBINED'); return; }
      // owner 11/12: no "Tự chọn bài" view any more: kana has its own page, otherwise open the current station
      if (model && model.kanaOn) { root.location.assign('/learning/jlpt/kana'); return; }
      // owner 15/12: straight into the lesson, never the station preview in between
      if (!deps.api) return;
      var go = $('goBtn');
      go.disabled = true;
      Promise.resolve(deps.api.send('POST', '/api/learning/jlpt/sessions', { tab: 'COMBINED', mode: 'TODAY' })).then(function (res) {
        var id = res && (res.sessionId != null ? res.sessionId : res.id);
        if (id == null) throw new Error('');
        root.location.assign('/learning/jlpt/study?session=' + encodeURIComponent(id));
      }).catch(function (e) {
        go.disabled = false;
        $('dayNote').textContent = (e && (e.code || e.status) && e.message) || 'Chưa mở được bài hôm nay. Thử lại sau.';
      });
    }
    /* open a study part (or week check) the same way the old part list did */
    /* QA 17/12: a week of one part reads "Phần 36", not "Phần 36–36" */
    function partSpan(d) { return d.from === d.to ? String(d.from) : d.from + '–' + d.to; }
    /* QA 17/12: send the part's own size (the label's 20 từ / 2 mẫu), else the server's default 10 opens a different slice */
    var opening = false;
    function beginOpening() {
      if (opening) return false;
      opening = true;
      host.querySelectorAll('[data-skm-err]').forEach(function (el) { el.textContent = ''; });
      return true;
    }
    function openPart(d, btn, chain) {
      if (!beginOpening()) return;
      try { root.sessionStorage.removeItem('jp-ahead'); } catch (e) { /* private mode */ }
      var call = d.kind === 'check'
        ? deps.api.send('POST', '/api/learning/jlpt/checks', { kind: 'FREE_QUIZ', tab: model.tab, source: 'WEEK', count: 10,
          direction: model.tab === 'GRAMMAR' ? null : 'MIXED', timerOn: false }).then(function (res) {
          var token = res && (res.token || res.checkToken);
          if (!token) throw new Error('');
          root.location.assign('/learning/jlpt/check/' + encodeURIComponent(token) + '?return=' + encodeURIComponent('/learning?view=jlpt'));
        })
        : deps.api.send('POST', '/api/learning/jlpt/sessions', d.today ? { tab: d.tab, mode: 'TODAY' } : { tab: d.tab, mode: 'BROWSE', startItemCode: ((d.items || [])[0] || {}).code, count: Math.min(200, d.count || (d.items || []).length) || undefined }).then(function (res) {
          var id = res && (res.sessionId != null ? res.sessionId : res.id);
          if (id == null) throw new Error('');
          if (chain && chain.length > 1) try { root.sessionStorage.setItem('jp-ahead', JSON.stringify({ at: 0, sessionId: String(id), steps: chain })); } catch (e) { /* one skill only */ }
          root.location.assign('/learning/jlpt/study?session=' + encodeURIComponent(id));
        });
      // QA 17/12 UI10: a slow open says so, and every other open button waits too (no second request)
      var others = Array.prototype.filter.call(host.querySelectorAll('button[data-skm-row], button[data-skm-open]'), function (b) { return b !== btn && !b.disabled; });
      var label = btn.textContent;
      btn.disabled = true; btn.setAttribute('aria-busy', 'true'); btn.textContent = 'Đang mở…';
      others.forEach(function (b) { b.disabled = true; });
      Promise.resolve(call).catch(function (e) {
        opening = false;
        btn.disabled = false; btn.removeAttribute('aria-busy'); btn.textContent = label;
        others.forEach(function (b) { b.disabled = false; });
        var err = btn.isConnected ? btn.parentNode.querySelector('[data-skm-err]') : host.querySelector('#skm-tasks [data-skm-err]');
        if (err) {
          err.textContent = (e && (e.code || e.status) && e.message) || 'Chưa mở được. Thử lại sau.';
          var panel = btn.closest('.skm-pop');
          if (panel && panel.getBoundingClientRect().bottom > root.innerHeight - 12)
            panel.scrollIntoView({ block: 'nearest', behavior: 'instant' });
        }
      });
    }
    /* owner 15/12: the area under the map follows the picked station: review a learned part, or study ahead */
    var PART_TABS = [['VOCAB', 'từ'], ['KANJI', 'Kanji'], ['GRAMMAR', 'mẫu']], tabParts = {};
    function partsOf(tab) {
      if (!tabParts[tab]) tabParts[tab] = Promise.resolve(deps.api.get('/api/learning/jlpt/parts?tab=' + tab))
        .then(function (r) { return r && r.parts || []; }).catch(function () { delete tabParts[tab]; return []; });
      return tabParts[tab];
    }
    /* each tab numbers its own parts: match a studied part by its day, a coming one by its place in the queue */
    function samePart(list, d) {
      if (d.st === 'NEXT') return list.filter(function (p) { return p.status === 'NEXT'; })[d.nextNo];
      var studied = d.day && list.filter(function (p) { return p.status !== 'NEXT' && p.day === d.day; })[0];
      if (studied) return studied;
      // never studied on a day (passed by the exam, or skipped): the same stretch of this skill's own list
      var from = Math.floor((d.part - 1) * list.length / d.of), to = Math.max(from + 1, Math.floor(d.part * list.length / d.of));
      var slice = list.slice(from, to);
      var items = slice.reduce(function (all, p) { return all.concat(p.items || []); }, []);
      // QA 17/12 #6: keep this skill's own status; without it the row borrowed the vocabulary station's "done"
      var allDone = slice.length > 0 && slice.every(function (p) { return isDone(p.status); });
      return items.length ? { items: items, status: allDone ? 'DONE' : 'NEXT' } : undefined;
    }
    /* owner 18/12: a station reads "Đã học" only when all three skills are done; some done = "Đang học" */
    function stateWord(doneN, total) { return total && doneN === total ? 'Đã học' : doneN ? 'Đang học' : 'Sắp tới'; }
    function partBtnWord(doneN, total) { return total && doneN === total ? 'Học lại phần này' : doneN ? 'Học tiếp phần này' : 'Học trước phần này'; }
    function partState(d) {
      return Promise.all(PART_TABS.map(function (t) { return partsOf(t[0]); })).then(function (lists) {
        var total = 0, doneN = 0;
        lists.forEach(function (l) { var p = samePart(l, d); if (p && p.items && p.items.length) { total++; if (p.status ? isDone(p.status) : isDone(d.st)) doneN++; } });
        return { total: total, done: doneN };
      });
    }
    /* "Học trước / Học lại phần này": the whole part, one skill after another */
    function openWholePart(d, btn) {
      if (!beginOpening()) return;
      var label = btn.textContent;
      btn.disabled = true;
      btn.setAttribute('aria-busy', 'true');
      btn.textContent = 'Đang mở…';
      Promise.all(PART_TABS.map(function (t) { return partsOf(t[0]); })).then(function (lists) {
        var chain = [];
        PART_TABS.forEach(function (t, k) {
          var p = samePart(lists[k], d);
          if (p && p.items && p.items.length) chain.push({ tab: t[0], code: p.items[0].code, n: p.items.length });
        });
        opening = false;
        btn.disabled = false;
        btn.removeAttribute('aria-busy');
        btn.textContent = label;
        if (!chain.length) { openPart(d, btn); return; }
        openPart({ kind: 'day', tab: chain[0].tab, items: [{ code: chain[0].code }], count: chain[0].n }, btn, chain);
      });
    }
    function showRows(i, head, rows) {
      $('dayprog').innerHTML = '<span><b>' + esc(head) + '</b></span><span class="dayprog__bar"></span><button type="button" class="solo" data-skm-back>Về hôm nay</button>';
      $('tasks').innerHTML = rows.map(function (r, j) {
        var cls = r.check ? 'solo b--check' : 'solo';
        var go = r.locked ? '<span class="skm-pop__lock">Đang khóa</span>'
          : r.href ? '<a class="' + cls + '" href="' + esc(r.href) + '">' + esc(r.label) + '</a>'
          : '<button type="button" class="' + cls + '" data-skm-row="' + j + '">' + esc(r.label) + '</button><span class="skm-pop__lock" role="status" data-skm-err></span>';
        return '<li class="task' + (r.done ? ' task--done' : ' task--go') + '"><span class="task__box" lang="ja">' + esc(r.box) + '</span><span class="task__name">' + esc(r.name) + '</span><span class="task__min"></span><span class="task__st">' + go + '</span></li>';
      }).join('');
      $('dayNote').textContent = '';
      var back = $('dayprog').querySelector('[data-skm-back]');
      if (i === model.now) back.remove(); else back.onclick = function () { pick(model.now, null); };
      Array.prototype.forEach.call($('tasks').querySelectorAll('[data-skm-row]'), function (b) {
        b.onclick = function () { var r = rows[+b.getAttribute('data-skm-row')]; openPart(r.d, b); };
      });
    }
    function paintPart(i) {
      var d = dayInfo(i);
      // the train waits at a coming station once today is done: the area below shows that station, not yesterday's work
      var waiting = i === model.now && d.kind === 'day' && !!(model.today && model.today.allDone) && isUpcoming(d);
      if (i === model.now && !waiting) { paintToday(); return; }
      var done = d.kind === 'day' && isDone(d.st), label = done ? 'Học lại' : 'Học trước';
      var head = d.kind === 'day' ? (d.tab === 'KANA' ? d.vi + ' · ' : '') + 'Phần ' + d.part + ' · ' + (done ? 'Đã học' : 'Sắp tới') : d.vi;
      if (model.hooks && model.hooks.rows) { showRows(i, d.kind === 'day' ? (done ? 'Đã học' : 'Sắp tới') : d.vi, model.hooks.rows(d, done)); return; }
      if (d.kind === 'check') { showRows(i, head, [{ box: '確', check: true, name: 'Ôn các mục phần ' + partSpan(d), locked: d.st === 'LOCKED', label: 'Làm kiểm tra', d: d }]); return; }
      if (d.kind === 'exam') { showRows(i, head, [{ box: '試', name: d.vi, locked: !d.url, href: d.url, label: 'Vào thi', done: d.st === 'DONE' }]); return; }
      if (d.tab === 'KANA') { showRows(i, head, [{ box: '仮', name: (d.rows || []).join(' · '), href: '/learning/jlpt/kana?part=' + encodeURIComponent(d.part), label: label, done: done }]); return; }
      Promise.all(PART_TABS.map(function (t) { return partsOf(t[0]); })).then(function (lists) {
        if (picked !== i) return;
        var rows = [];
        PART_TABS.forEach(function (t, k) {
          var p = samePart(lists[k], d), n = p && p.items ? p.items.length : 0;
          if (!n) return;
          // QA 17/12 #6: each skill row keeps its own part status; vocabulary done must not mark Kanji/grammar done
          var own = p.status ? isDone(p.status) : done;
          rows.push({ box: TAB_BOX[t[0]] || '学', name: (TAB_VI[t[0]] || t[0]) + ' · ' + n + ' ' + t[1], label: own ? 'Học lại' : 'Học trước', done: own,
            d: { kind: 'day', tab: t[0], items: p.items } });
        });
        var doneN = rows.filter(function (r) { return r.done; }).length;
        showRows(i, 'Phần ' + d.part + ' · ' + stateWord(doneN, rows.length), rows);
      });
    }
    var closePopup = null;
    function popPart(card, html) {
      if (closePopup) closePopup();
      var p = document.createElement('div');
      p.className = 'skm-pop';
      p.setAttribute('role', 'dialog');
      p.innerHTML = html + '<button type="button" class="skm-pop__x" aria-label="Đóng">×</button>';
      host.appendChild(p);
      var title = p.querySelector('h3');
      if (title) p.setAttribute('aria-label', title.textContent);
      // Viewport coordinates include the map zoom. Convert to local units only at the CSS boundary.
      var hr = host.getBoundingClientRect(), z = hr.width / host.offsetWidth || 1;
      var hd = document.getElementById('jlabBaseHeader');
      var top = (hd ? hd.getBoundingClientRect().bottom : 0) + 8;
      var bottom = root.innerHeight - 12;
      var left = Math.max(0, hr.left) + 8;
      var right = Math.min(document.documentElement.clientWidth, hr.right) - 8;
      p.style.maxWidth = (right - left) / z + 'px';
      p.style.maxHeight = (bottom - top) / z + 'px';
      var r = card.getBoundingClientRect(), size = p.getBoundingClientRect();
      var row = $('stops');
      function alignX(anchor, y) {
        var mid = anchor.left + anchor.width / 2;
        var pos = Math.max(left, Math.min(mid - size.width / 2, right - size.width));
        var clear = true, back = host.querySelector('[data-skm-back]');
        var br = back && back.getBoundingClientRect();
        // Keep the selected card over the popup while leaving room for "Về hôm nay".
        if (br && y < br.bottom && y + size.height > br.top && pos < br.right && pos + size.width > br.left) {
          if (mid < br.left - 8 && br.left - 8 - size.width >= left) pos = br.left - 8 - size.width;
          else if (mid > br.right + 8 && br.right + 8 + size.width <= right) pos = br.right + 8;
          else clear = false;
        }
        p.style.left = (pos - hr.left) / z + 'px';
        return clear;
      }
      // glideRow keeps moving the selected card after the click. The popup lives outside the strip.
      function onRowScroll() {
        var anchor = card.getBoundingClientRect(), bounds = row.getBoundingClientRect();
        if (anchor.right <= bounds.left || anchor.left >= bounds.right) { close(); return; }
        if (!alignX(anchor, p.getBoundingClientRect().top)) onScroll();
      }
      var y = r.bottom + 8;
      if (!alignX(r, y)) {
        y = r.top - size.height - 8;
        alignX(r, y);
      }
      p.style.top = (y - hr.top) / z + 'px';
      var dy = y < top ? y - top : Math.max(0, y + size.height - bottom);
      if (dy) root.scrollBy({ top: dy, behavior: 'instant' });
      // At the document limits we may not have been able to scroll the entire distance.
      var actual = p.getBoundingClientRect().top;
      var fit = Math.max(top, Math.min(actual, bottom - size.height));
      if (fit !== actual) p.style.top = (fit - host.getBoundingClientRect().top) / z + 'px';
      // Keyboard focus can finish scrolling after Enter. Keep the dialog while its anchor is visible.
      function onScroll() {
        var anchor = card.getBoundingClientRect();
        if (anchor.bottom <= top || anchor.top >= bottom) { close(); return; }
        var box = p.getBoundingClientRect();
        var next = anchor.bottom + 8;
        if ((next + box.height > bottom || !alignX(anchor, next)) && anchor.top - 8 - box.height >= top)
          next = anchor.top - 8 - box.height;
        next = Math.max(top, Math.min(next, bottom - box.height));
        alignX(anchor, next);
        p.style.top = (next - host.getBoundingClientRect().top) / z + 'px';
      }
      function outside(e) { if (!p.contains(e.target) && !card.contains(e.target)) close(); }
      function escape(e) { if (e.key === 'Escape') { close(); card.focus({ preventScroll: true }); } }
      function close() {
        p.remove();
        document.removeEventListener('click', outside, true);
        document.removeEventListener('keydown', escape);
        root.removeEventListener('resize', close);
        root.removeEventListener('scroll', onScroll);
        row.removeEventListener('scroll', onRowScroll);
        closePopup = null;
      }
      closePopup = close;
      root.addEventListener('resize', close);
      root.addEventListener('scroll', onScroll, { passive: true });
      row.addEventListener('scroll', onRowScroll, { passive: true });
      document.addEventListener('click', outside, true);
      document.addEventListener('keydown', escape);
      p.querySelector('.skm-pop__x').onclick = close;
      var go = p.querySelector('[data-skm-today]'); if (go) go.onclick = function () { close(); startToday(); };
    }
    function pick(i, card) {
      if (opening) return;
      picked = i;
      Array.prototype.forEach.call(host.querySelectorAll('.st-card'), function (s) { s.classList.toggle('is-picked', +s.dataset.i === i && i !== model.now); });
      moveTrain((i - 1) / Math.max(1, model.total - 1)); glideRow(i);
      paintPart(i);
      if (!card) return;
      if (model.hooks && model.hooks.pop) { var dd = dayInfo(i); popPart(card, model.hooks.pop(dd, i === model.now && !isUpcoming(dd), dd.kind === 'day' && isDone(dd.st))); return; }
      var d = dayInfo(i), now = i === model.now && !isUpcoming(d), done = d.kind === 'day' && isDone(d.st);
      var html, act;
      if (d.kind === 'check') {
        html = '<h3>Kiểm tra tuần ' + d.week + ' · Phần ' + partSpan(d) + '</h3>Ôn các mục trong tuần · mục sai vào Sổ tay.';
        act = d.st === 'LOCKED' ? '<span class="skm-pop__lock">Đang khóa</span>' : '<button type="button" class="b p b--check" data-skm-open>Làm kiểm tra</button><span class="skm-pop__lock" role="status" data-skm-err></span>';
      } else if (d.kind === 'exam') {
        html = '<h3>' + esc(d.vi) + '</h3>' + (d.st === 'DONE' ? 'Bạn đã vượt qua bài thi.' : d.url ? 'Bạn đã đủ điều kiện thi.' : 'Mở khi học xong cấp ' + esc(model.openLevel || '') + '.');
        act = d.st === 'DONE' ? '' : d.url ? '<a class="b p" href="' + esc(d.url) + '">Vào thi</a>' : '<span class="skm-pop__lock">Đang khóa</span>';
      } else {
        var body = d.rows ? d.rows.map(function (r) { return '<li lang="ja">' + esc(r) + '</li>'; }).join('')
          : (d.items || []).slice(0, 6).map(function (it) { return '<li><span lang="ja">' + esc(it.label) + '</span> · ' + esc(it.meaning || '') + '</li>'; }).join('');
        html = '<h3>' + esc((d.tab === 'KANA' ? d.vi + ' · ' : '') + 'Phần ' + d.part) + '</h3>' + (done ? 'Đã học' : now ? 'Hôm nay' : 'Sắp tới') + '<ul>' + body + '</ul>';
        act = now ? '<button type="button" class="b p" data-skm-today>Học hôm nay</button>'
          : d.tab === 'KANA' ? '<a class="b p" href="/learning/jlpt/kana?part=' + encodeURIComponent(d.part) + '">' + (done ? 'Học lại phần này' : 'Học trước phần này') + '</a>'
          : '<button type="button" class="b p" data-skm-open>' + (done ? 'Học lại phần này' : 'Học trước phần này') + '</button><span class="skm-pop__lock" role="status" data-skm-err></span>';
      }
      popPart(card, html + '<div class="skm-pop__a">' + act + '</div>');
      if (d.kind === 'day' && d.tab !== 'KANA' && !now) partState(d).then(function (s) {
        var pop = host.querySelector('.skm-pop'), h = pop && pop.querySelector('h3');
        if (picked !== i || !h || !h.nextSibling || h.nextSibling.nodeType !== 3) return;
        h.nextSibling.nodeValue = stateWord(s.done, s.total);
        var b = pop.querySelector('[data-skm-open]'); if (b && !b.disabled) b.textContent = partBtnWord(s.done, s.total);
      });
      var open = host.querySelector('.skm-pop [data-skm-open]'); if (open) open.onclick = function () { if (d.kind === 'day') openWholePart(d, open); else openPart(d, open); };
    }
    function soloQuiz(btn) {
      var tabs = ['VOCAB', 'KANJI', 'GRAMMAR'];
      btn.disabled = true;
      (function next(i) {
        deps.api.send('POST', '/api/learning/jlpt/checks', { kind: 'FREE_QUIZ', tab: tabs[i], source: 'LEARNED', count: 10,
          direction: tabs[i] === 'GRAMMAR' ? null : 'MIXED', timerOn: false }).then(function (res) {
          var token = res && (res.token || res.checkToken);
          if (!token) throw new Error('');
          root.location.assign('/learning/jlpt/check/' + encodeURIComponent(token) + '?return=' + encodeURIComponent('/learning?view=jlpt'));
        }).catch(function (e) {
          if (i + 1 < tabs.length) { next(i + 1); return; }
          btn.disabled = false;
          $('dayNote').textContent = (e && (e.code || e.status) && e.message) || 'Chưa đủ mục đã học để làm quiz.';
        });
      })(0);
    }
    /* owner 18/12: a finished task opens again from its first card (a fresh round), "Xem" opens the day summary */
    function relearn(tab, b) {
      if (tab === 'review') { root.location.assign('/learning/jlpt/done'); return; }
      var d = new Date(), iso = d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2);
      var TAB = tab.toUpperCase(), api = deps.api;
      if (!api || !root.JpathRevisit) { root.location.assign('/learning/jlpt/day'); return; }
      b.disabled = true;
      Promise.resolve(api.send('GET', '/api/learning/jlpt/history/' + iso)).then(function (detail) {
        var g = root.JpathRevisit.groups(detail).filter(function (x) { return x.tab === TAB && x.items.length; })[0];
        if (!g) { root.location.assign('/learning/jlpt/day'); return null; }
        return Promise.resolve(api.send('POST', '/api/learning/jlpt/sessions', root.JpathRevisit.sessionBody(g))).then(function (v) {
          if (v && v.sessionId != null) root.location.assign('/learning/jlpt/study?session=' + encodeURIComponent(v.sessionId));
          else b.disabled = false;
        });
      }).catch(function () { b.disabled = false; root.location.assign('/learning/jlpt/day'); });
    }
    function paintToday() {
      var rows = model.tasks || tasksFor(model), real = rows.filter(function (r) { return !r.extra; }), n = real.length, k = real.filter(function (r) { return r.done; }).length;
      // today done: the train already points at the next station, so the ticket must not take its day number
      var title = model.todayTitle || (model.today && model.today.allDone && workLeft() ? 'Còn ôn thẻ hôm nay'
        : model.today && model.today.allDone && isUpcoming(dayInfo(model.now)) ? 'Đã xong hôm nay'
        : model.today && model.today.kind === 'REVIEW_ONLY' ? 'Hôm nay: chỉ ôn thẻ'
        : dayInfo(model.now).kind !== 'day' ? dayInfo(model.now).vi
        : 'Ngày ' + model.now + ': ' + (dayInfo(model.now).vi || 'Hôm nay'));
      host.classList.add('skm-ready');
      $('tasks').innerHTML = rows.map(function (r, j) {
        var tabKey = r.tab === 'REVIEW' ? '' : r.tab.toLowerCase();
        var solo = r.done ? '<button type="button" class="solo solo--again" data-skm-solo="' + (tabKey || 'review') + '">' + (r.tab === 'REVIEW' ? 'Xem' : 'Học lại') + '</button>' /* owner 18/12, nhắc nhiều lần: việc xong vẫn có nút học lại / xem */ : r.active ? '<button type="button" class="solo" data-skm-go>Học tiếp</button>' : '<button type="button" class="solo" data-skm-solo="' + (tabKey || 'review') + '">' + (r.tab === 'REVIEW' ? 'Ôn ngay' : r.tab === 'KANA' ? 'Học' : 'Học riêng') + '</button>';
        return '<li class="task' + (r.done ? ' task--done' : ' task--go') + (r.active ? ' task--next' : '') + '"><span class="task__box" lang="ja">' + (TAB_BOX[r.tab] || (r.tab === 'SIT' ? '話' : r.tab === 'CORE' ? '基' : '学')) + '</span><span class="task__name">' + esc(r.name) + '</span><span class="task__min">' + esc(r.min) + '</span><span class="task__st">' + solo + '</span></li>';
      }).join('');
      // owner 15/12: a skill left halfway through its flashcards says how far it got
      if (deps.api && !model.hooks) rows.forEach(function (r, j) {
        if (r.done || !/^(VOCAB|KANJI)$/.test(r.tab)) return;
        var li = $('tasks').children[j];
        Promise.resolve(deps.api.send('GET', '/api/learning/jlpt/flashcards?tab=' + r.tab)).then(function (res) {
          var p = ((res && res.parts) || []).filter(function (x) { return x && /^TODAY/.test(x.status); })[0];
          if (!p || p.recallComplete || !(p.remembered > 0) || !li.isConnected) return;
          var name = li.querySelector('.task__name');
          if (name) name.textContent = r.name + ' · đang nhớ ' + p.remembered + '/' + p.total + ' thẻ';
        }, function () { /* the box keeps its plain count */ });
      });
      Array.prototype.forEach.call($('tasks').querySelectorAll('[data-skm-solo]'), function (b) {
        b.onclick = function () {
          var tab = b.getAttribute('data-skm-solo');
          if (model.hooks && model.hooks.solo) { model.hooks.solo(rows[Array.prototype.indexOf.call($('tasks').children, b.closest('li'))]); return; }
          // [JLAS-W0108] due cards: the same session the day's "Ôn" step starts
          if (b.classList.contains('solo--again')) { relearn(tab, b); return; }
          if (tab === 'review') { openPart({ tab: 'SKILL', today: true }, b); return; }
          // the skill quiz is a check over learned items, not a study-session tab
          if (tab === 'skill_quiz') { soloQuiz(b); return; }
          if (!forward('[data-slot="today"] [data-action="start-mode"][data-mode="SPLIT"][data-tab-key="' + tab + '"]')) startMode('SPLIT', tab);
        };
      });
      /* 11/12 owner: the whole row opens its work, not only the small button */
      Array.prototype.forEach.call($('tasks').querySelectorAll('.task'), function (li) {
        li.onclick = function (e) {
          if (e.target.closest('button')) return;
          var b = li.querySelector('button');
          var r = rows[Array.prototype.indexOf.call($('tasks').children, li)];
          if (b) b.click(); else if (model.hooks && model.hooks.solo && r) model.hooks.solo(r); else startToday();
        };
      });
      Array.prototype.forEach.call($('tasks').querySelectorAll('[data-skm-go]'), function (b) { b.onclick = startToday; });
      var mins = model.today && model.today.estimatedMinutes || 0;
      // QA 16/12 J23: cards still due never show "0 phút" (0.15 min a card, as the study page counts them)
      if (!mins && workLeft()) mins = Math.max(1, Math.ceil((model.tasks || tasksFor(model)).reduce(function (a, r) {
        var m = !r.done && r.tab === 'REVIEW' && /(\d+)\/(\d+)/.exec(r.name); return a + (m ? Math.max(0, m[2] - m[1]) * 0.15 : 0);
      }, 0)));
      $('dayprog').innerHTML = (n || !model.today || !model.today.emptyLabel ? '<span><b>' + k + '/' + n + '</b> việc</span>' : '<span>' + model.today.emptyLabel + '</span>') + '<span class="dayprog__bar"><i style="width:' + (n ? k / n * 100 : 0) + '%"></i></span><span><b>' + mins + '</b> phút</span>';
      var btn = $('goBtn'), allDone = model.today && model.today.allDone;
      btn.disabled = false;
      if (model.passedUrl) {
        btn.innerHTML = '<span class="go__next"><small>Đã hoàn thành lộ trình</small>' + esc(model.passedLabel) + '</span><span class="go__cta">Xem chứng nhận</span>';
        btn.onclick = startToday;
        $('dayNote').textContent = '';
        return;
      }
      btn.innerHTML = '<span class="go__next"><small>Hôm nay của bạn</small>' + esc(title) + '</span><span class="go__cta">' + ((model.today && (model.today.ctaLabel || model.today.goLabel)) || (allDone && workLeft() ? 'Ôn ngay' : allDone ? 'Xem tổng kết' : 'Học hôm nay')) + '</span>';
      btn.onclick = startToday;
      $('dayNote').textContent = '';
    }
    function paintWsk() {
      var nudge = old('[data-slot="tools-nudge"]'), rowEl = nudge && !nudge.hidden && Array.prototype.filter.call(nudge.querySelectorAll('.jp-nudge__row'), function (r) { return r.querySelector('[data-nudge-later="skip"]'); })[0];
      var w = host.querySelector('.wsk');
      var fox = host.querySelector('.today__fox');
      if (!rowEl || model.kanaOn || model.hooks || model.passedUrl) { w.hidden = true; return; } // mockup: the fox lives only in the week-skip box
      if (fox && fox.parentNode !== w) w.appendChild(fox);
      var link = rowEl.querySelector('a');
      w.hidden = false;
      w.querySelector('.wsk__t').textContent = (rowEl.querySelector('.jp-nudge__text') || {}).textContent || '';
      var go = w.querySelector('.wsk__go'); go.href = link ? link.getAttribute('href') : '/learning/jlpt/settings'; go.textContent = link ? link.textContent.trim() : 'Kiểm tra';
      w.querySelector('.wsk__no').onclick = function () { var b = rowEl.querySelector('[data-nudge-later="skip"]'); if (b) b.click(); w.hidden = true; };
    }
    function paintTicket() {
      var T = model.ticket;
      $('ticket').className = 'ticket lv-' + String(T.t2 || '').replace(' ', '');
      $('ticket').innerHTML = '<div class="tk__top"><b>特急券</b><span>' + esc(T.train || 'のぞみ') + ' · Mục tiêu ' + esc(T.goal) + '</span></div>'
        + '<div class="tk__route"><div class="tk__st" lang="ja">' + esc(T.f1) + '<small>' + esc(T.f2) + '</small></div><div class="tk__arrow">' + esc(T.perDay) + (T.perDaySuffix == null ? '/ngày' : T.perDaySuffix) + '</div><div class="tk__st" lang="ja">' + esc(T.t1) + '<small>' + esc(T.t2) + '</small></div></div>'
        + '<div class="tk__perf"></div><div class="tk__info"><span>Đến nơi<b>' + esc(T.arrive) + '</b></span><span>Đã đi<b>' + T.went + ' ' + (T.unit || 'ngày') + '</b></span><span>Còn<b>' + T.left + ' ' + (T.unit || 'ngày') + '</b></span></div>';
    }
    /* owner 10/12: level preview as a station board, not a wall of text. Same data as the old dialog
       (GET /levels/{lv}/preview: counts, previewItems, conditionVi, currentPercent, mockUrl). */
    var lvpSeq = 0;
    function previewLevel(st) {
      // QA 16/12 J16: two quick clicks (N3 then N1) left two boards stacked; only the last request may open one
      var seq = ++lvpSeq;
      deps.api.get('/api/learning/jlpt/levels/' + encodeURIComponent(st.level) + '/preview').then(function (p) {
        if (seq !== lvpSeq) return;
        Array.prototype.forEach.call(host.querySelectorAll('.lvp-back'), function (o) { if (o._close) o._close(); else o.remove(); });
        p = p || {};
        var c = p.counts || {}, pct = Math.max(0, Math.min(100, +p.currentPercent || 0)), open = model.openLevel || '';
        var prev = model.big[model.big.indexOf(st) - 1] || {};
        var tiles = [['VOCAB', '語', 'từ'], ['KANJI', '字', 'Kanji'], ['GRAMMAR', '文', 'mẫu']].map(function (t) {
          return '<div class="lvp__tile"><i lang="ja">' + t[1] + '</i><b>' + (+c[t[0]] || 0).toLocaleString('vi-VN') + '</b><span>' + t[2] + '</span></div>';
        }).join('');
        var cards = (p.previewItems || []).slice(0, 3).map(function (it) {
          return '<button type="button" class="lvp__card" aria-pressed="false"><span class="lvp__f" lang="ja"><b>' + esc(it.expression) + '</b><small>' + esc(it.reading) + '</small></span><span class="lvp__b">' + esc(it.meaning) + '</span></button>';
        }).join('');
        var mock = /^\/[^/]/.test(String(p.mockUrl || '')) ? p.mockUrl : '';
        // the goal is passed: nothing to sit again, the next level opens from the goal setting
        var next = model.passedUrl && st.level === { N5: 'N4', N4: 'N3', N3: 'N2', N2: 'N1' }[open];
        var go = next ? '<a class="lvp__go" href="/learning/jlpt/settings#jp-settings-target-title">Học tiếp ' + esc(st.lv) + '</a>'
          : mock ? '<a class="lvp__go" href="/learning/jlpt/skills#luyen-de">Luyện đề JLPT ' + esc(open) + '</a>' : '';
        if (model.passedUrl) pct = 100;
        var d = document.createElement('div');
        d.className = 'lvp-back';
        d.innerHTML = '<div class="lvp" role="dialog" aria-modal="true" aria-labelledby="lvp-t">'
          + '<div class="lvp__sign"><span class="lvp__lock">' + (next ? 'Chưa mở' : 'Đang khóa') + '</span><b id="lvp-t" lang="ja">' + esc(st.k) + '</b><span class="lvp__lv">' + esc(st.lv) + '</span>'
          + '</div>'
          + '<div class="lvp__tiles">' + tiles + '</div>'
          + (cards ? '<div class="lvp__cards" title="Bấm để xem nghĩa">' + cards + '</div>' : '')
          + '<div class="lvp__gate"><div class="lvp__bar"><i style="width:' + pct + '%"></i></div><small>' + esc(p.conditionVi || '') + '</small></div>'
          + '<div class="lvp__a">' + go + '<button type="button" class="lvp__x">Đóng</button></div></div>';
        host.appendChild(d);
        var close = function () { d.remove(); document.removeEventListener('keydown', key); };
        d._close = close;
        var key = function (e) { if (e.key === 'Escape') close(); };
        document.addEventListener('keydown', key);
        d.addEventListener('click', function (e) {
          if (e.target === d || e.target.closest('.lvp__x')) { close(); return; }
          var cd = e.target.closest('.lvp__card'); if (cd) cd.setAttribute('aria-pressed', String(cd.getAttribute('aria-pressed') !== 'true'));
        });
        d.querySelector('.lvp__x').focus();
      }, function () {
        if (seq !== lvpSeq) return;
        var t = document.createElement('button'); t.hidden = true; t.setAttribute('data-action', 'preview'); t.setAttribute('data-preview-level', st.level);
        oldRoot.appendChild(t); t.click(); t.remove();
      });
    }
    function paintBig() {
      var big = $('big');
      Array.prototype.forEach.call(big.querySelectorAll('.st'), function (n) {
        if (!n.querySelector('.jp-level-cell')) { n.remove(); return; }
        Array.prototype.forEach.call(n.children, function (c) { if (!c.querySelector('.jp-level-cell') && !c.classList.contains('jp-level-cell')) c.remove(); });
      });
      model.big.forEach(function (s) {
        var b = document.createElement('button'); b.className = 'st st--' + s.s; b.type = 'button';
        b.innerHTML = '<span class="st__dot"></span><span class="st__kanji" lang="ja">' + esc(s.k) + '</span><span class="st__level" title="' + esc(s.lv) + '">' + esc(s.lv) + '</span><span class="st__sub">' + esc(s.sub) + '</span>';
        b.onclick = function () {
          if (model.hooks && model.hooks.station) { model.hooks.station(s); return; }
          if (s.level === 'KANA') { root.location.assign('/learning/jlpt/kana'); return; }
          /* the old level cells are gone: fire the same delegated actions on #jpathPathRoot */
          var t = document.createElement('button');
          t.type = 'button'; t.hidden = true;
          if (s.s === 'lock' && deps.api) { previewLevel(s); return; }
          if (s.s === 'lock') { t.setAttribute('data-action', 'preview'); t.setAttribute('data-preview-level', s.level); }
          else if (s.s === 'done') { root.location.assign('/learning/jlpt/levels/' + encodeURIComponent(s.level) + '/summary'); return; }
          else { t.setAttribute('data-action', 'back-to-open'); }
          oldRoot.appendChild(t); t.click(); t.remove();
        };
        big.appendChild(b);
      });
      $('bigDone').style.width = model.bigDone;
    }
    function render() {
      paintBig();
      $('legTitle').innerHTML = model.legTitle; $('legMeta').innerHTML = wk();
      drawStops(); paintTicket(); paintToday(); paintWsk();
      picked = model.now; paintPart(model.now);
      moveTrain(0, true);
      setTimeout(function () { moveTrain((model.now - 1) / Math.max(1, model.total - 1)); }, 150);
      $('stops').onscroll = function () { miniAt(camP); };
      $('stPrev').onclick = function () { $('stops').scrollBy({ left: -390, behavior: 'smooth' }); };
      $('stNext').onclick = function () { $('stops').scrollBy({ left: 390, behavior: 'smooth' }); };
    }
    /* falling petals / leaves / snow, as in the mockup */
    var fx = $('fx'), cx = fx.getContext && fx.getContext('2d'), pts = [];
    function spawn() { var W = fx.width, H = fx.height; return { x: Math.random() * W * 1.2, y: -10 - Math.random() * H, v: .5 + Math.random() * 1.1, s: 4 + Math.random() * 5, r: Math.random() * 6.28, vr: (Math.random() - .5) * .06, sw: Math.random() * 6.28, c: Math.random() }; }
    function drawP(p, kind) {
      cx.save(); cx.translate(p.x, p.y); cx.rotate(p.r);
      if (kind === 'xuan') { cx.fillStyle = p.c > .5 ? '#fcd6f8' : '#fac4f8'; cx.beginPath(); cx.moveTo(0, -p.s); cx.quadraticCurveTo(p.s * .9, -p.s * .2, 0, p.s); cx.quadraticCurveTo(-p.s * .9, -p.s * .2, 0, -p.s); cx.fill(); }
      else if (kind === 'thu') { cx.fillStyle = ['#c8361f', '#e0602a', '#b22a1a', '#e8892e'][Math.floor(p.c * 4)]; cx.beginPath(); for (var i = 0; i < 5; i++) { var a = i / 5 * 6.283 - 1.57, a2 = a + .63; cx.lineTo(Math.cos(a) * p.s * 1.3, Math.sin(a) * p.s * 1.3); cx.lineTo(Math.cos(a2) * p.s * .5, Math.sin(a2) * p.s * .5); } cx.closePath(); cx.fill(); }
      else if (kind === 'dong') { cx.fillStyle = 'rgba(255,255,255,.92)'; cx.beginPath(); cx.arc(0, 0, p.s * .35, 0, 6.283); cx.fill(); }
      cx.restore();
    }
    function loop() {
      if (!host.isConnected || host.hidden) return;
      var r = fx.getBoundingClientRect(); if (fx.width !== Math.round(r.width)) { fx.width = r.width; fx.height = r.height; }
      cx.clearRect(0, 0, fx.width, fx.height);
      var kind = curSeason, want = kind === 'he' ? 0 : (RM ? 12 : (kind === 'dong' ? 90 : 46));
      while (pts.length < want) pts.push(spawn()); if (pts.length > want) pts.length = want;
      var moving = $('win').classList.contains('moving');
      pts.forEach(function (p) {
        if (!RM) { p.y += p.v * (kind === 'dong' ? .8 : 1); p.sw += .02; p.x += Math.sin(p.sw) * .6 - (moving ? 6 : .35); p.r += p.vr; }
        if (p.y > fx.height - 46 || p.x < -20) { var n = spawn(); n.y = -10; Object.assign(p, n); }
        drawP(p, kind);
      });
      requestAnimationFrame(loop);
    }
    if (cx) requestAnimationFrame(loop);
    Array.prototype.forEach.call($('strip').querySelectorAll('img'), function (img) { img.addEventListener('load', function () { STRIP_W = $('strip').scrollWidth; place(camP, 0); }); });
    return {
      paint: function (m) { model = m; builtFor = false; render(); },
      refreshWsk: function () { if (model) paintWsk(); }
    };
  }

  function showLoadError(host) {
    host.hidden = true;
    var error = document.createElement('div');
    error.className = 'skm-load-error';
    error.setAttribute('role', 'alert');
    error.innerHTML = '<p>Chưa tải được bản đồ. Kiểm tra kết nối và thử lại.</p><button type="button">Thử lại</button>';
    error.querySelector('button').onclick = function () { root.location.reload(); };
    host.parentNode.insertBefore(error, host);
  }
  function boot() {
    var doc = root.document, page = doc.getElementById('jpathPathRoot'), main = doc.getElementById('jlabBaseContent');
    if (!page || !main) return;
    var api = root.JpathApi;
    if (!api) return;
    var host = doc.createElement('div');
    host.className = 'jp-skm themed t-amber';
    host.innerHTML = TEMPLATE;
    main.insertBefore(host, main.firstChild);
    main.classList.add('jp-skm-on');
    Promise.resolve(api.get('/api/learning/jlpt/premium-gate')).then(function (gate) {
      var html = root.JpathPath && root.JpathPath.premiumBoxHtml ? root.JpathPath.premiumBoxHtml(gate) : '';
      if (html && host.parentNode === main) host.insertAdjacentHTML('beforebegin', html);
    }, function () { /* the server still blocks the sessions */ });
    // 11/12: the warm-up card asks for a decision, so it sits above the map instead of under the fold
    var warm = page.querySelector('[data-slot="warmup"]');
    if (warm) main.insertBefore(warm, host);
    Array.prototype.forEach.call(main.querySelectorAll('.mp-switch'), function (n) { n.remove(); });
    /* owner 10/12: what the mockup does not have is removed, not hidden. Kept only: the today card and the
       tools-nudge (their buttons are what the map forwards to) and the level cells (station clicks). */
    function drop() {
      Array.prototype.forEach.call(doc.querySelectorAll('#jlabBaseContent .jp-modebar, ' + (extra.childNodes.length ? '#jpathPathRoot .jp-path__side, ' : '') + '#jpathPathRoot .jp-path__hero, #jpathPathRoot .jp-band, #jpathPathRoot .jp-path__stage, #jpathPathRoot .jp-path__tabpart'), function (n) { n.remove(); });
    }
    var ctl = mount(host, { oldRoot: page, api: api });
    host.querySelector('[data-path="comm"]').onclick = function () { root.location.assign('/learning/comm'); };
    var extra = host.querySelector('[data-skm-extra]');
    function copyExtra() {
      var links = page.querySelectorAll('[data-jpath-extra-links] a');
      if (!links.length || extra.childNodes.length) return;
      Array.prototype.forEach.call(links, function (a) { var n = doc.createElement('a'); n.href = a.getAttribute('href'); n.textContent = a.textContent.trim(); extra.appendChild(n); });
    }
    function load() {
      return Promise.all([api.get('/api/learning/jlpt/path'), api.get('/api/learning/jlpt/today')]).then(function (r) {
        var path = r[0] || {}, today = r[1] || {};
        var kanaOn = !!(path.kanaTab && !path.kanaCompleted);
        var more = kanaOn ? api.get('/api/learning/jlpt/kana-stage') : api.get('/api/learning/jlpt/parts?tab=VOCAB');
        return Promise.resolve(more).then(function (x) {
          ctl.paint(buildModel(path, today, kanaOn ? x : null, kanaOn ? null : x));
        });
      });
    }
    load().catch(function () { showLoadError(host); });
    var pending = false;
    new root.MutationObserver(function () {
      if (pending) return; pending = true;
      root.requestAnimationFrame(function () { pending = false; copyExtra(); drop(); ctl.refreshWsk(); });
    }).observe(page, { childList: true, subtree: true });
    copyExtra(); drop();
  }
  if (root && root.document && root.MutationObserver) {
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', boot); else boot();
  }
  return { buildModel: buildModel, tasksFor: tasksFor, dayTag: dayTag, mount: mount, showLoadError: showLoadError, TEMPLATE: TEMPLATE };
});
