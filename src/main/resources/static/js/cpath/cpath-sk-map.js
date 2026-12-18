/*
 * [JLAS-W0108] owner 10/12: the communication path uses the same Shinkansen map as the JLPT path
 * (mockup shinkansen-lo-trinh.html?tuyen=gt). Data comes from GET /api/learning/comm/path + /api/learning/comm/map;
 * the map itself is JpathSkMap.mount (jlptpath/jpath-sk-map.js). Behaviour stays the old page's: the same links.
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.CpathSkMap = api;
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var KANJI = ['東京', '仙台', '盛岡', '新青森', '新函館北斗', '札幌'];
  function esc(v) { return String(v == null ? '' : v).replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); }
  function ddmm(iso) { var m = /^(\d{4})-(\d{2})-(\d{2})/.exec(String(iso || '')); return m ? m[3] + '/' + m[2] + '/' + m[1] : '—'; }
  // QA 16/12 C10: a situation finished today (TODAY_DONE) is learnt, not "Sắp tới · Học trước"
  function st(s) { return s === 'DONE' || s === 'PASSED' || s === 'TODAY_DONE' ? 'DONE' : s === 'TODAY' ? 'TODAY' : s === 'LOCKED' ? 'LOCKED' : 'NEXT'; }
  function goalQ(goal) { return goal ? '?goal=' + encodeURIComponent(goal) : ''; }
  function situationName(title, topic) { return topic && topic !== title ? title + ' · ' + topic : title; }
  function sitUrl(id, goal) { return '/learning/comm/situation?id=' + encodeURIComponent(id) + (goal ? '&goal=' + encodeURIComponent(goal) : ''); }

  function tagOf(n) { var m = root && root.JpathSkMap; return m && m.dayTag ? m.dayTag(n) : '第' + n; }

  /** pure: comm path + map -> the map model of jpath-sk-map.js */
  function buildModel(path, map, goal) {
    path = path || {}; map = map || {};
    var weeks = Array.isArray(map.weeks) ? map.weeks : [];
    var days = [], goalTest = null, weekSize = 1, topicTests = {};
    weeks.forEach(function (w) {
      var n = 0;
      (w.items || []).forEach(function (it) {
        if (it.type === 'SITUATION') {
          days.push({ kind: 'day', jp: tagOf(days.filter(function (x) { return x.kind === 'day'; }).length + 1), vi: it.titleVi, st: st(it.status), id: it.id, topic: it.topicNameVi, week: w.index });
          n++;
        } else if (it.type === 'TOPIC_TEST') (topicTests[w.index] = topicTests[w.index] || []).push({ code: it.id, name: it.topicNameVi || it.titleVi });
        else if (it.type === 'GOAL_TEST') goalTest = it;
      });
      // QA 18/12: like the JLPT map, a week check opens once every situation of that week is learned
      var weekDone = days.filter(function (x) { return x.kind === 'day' && x.week === w.index; }).every(function (x) { return x.st === 'DONE'; });
      days.push({ kind: 'check', jp: '確認', vi: 'Kiểm tra tuần ' + w.index, st: n && weekDone ? 'NEXT' : 'LOCKED', week: w.index, topics: topicTests[w.index] || [] });
      weekSize = Math.max(weekSize, n + 1);
    });
    if (goalTest) days.push({ kind: 'exam', jp: '試験', vi: goalTest.titleVi || 'Kiểm tra cuối', st: st(goalTest.status),
      // QA 16/12 C11: the map opens the same final-test guide as "Lộ trình của tôi" (topics, time, pass mark), not the bare scenario
      url: goalTest.url ? '/learning/comm/final-test' + goalQ(goal) : '' });
    // the final test is passed: the whole line is travelled (same as a passed JLPT path)
    var finished = !!goalTest && st(goalTest.status) === 'DONE';
    if (finished) days.forEach(function (d) { d.st = 'DONE'; });
    var now = days.findIndex(function (d) { return d.kind === 'day' && d.st === 'TODAY'; }) + 1;
    if (!now) now = days.findIndex(function (d) { return d.kind === 'day' && d.st !== 'DONE'; }) + 1;
    var atGoal = finished || (!now && goalTest && goalTest.url && st(goalTest.status) !== 'LOCKED');
    if (!now) now = Math.max(1, days.length - (goalTest && !atGoal ? 1 : 0));
    if (finished && days.length) now = days.length;
    var curWeek = (days[now - 1] && days[now - 1].week) || (weeks.length && weeks[weeks.length - 1].index) || 1;
    var big = [{ k: KANJI[0], lv: 'Bài nền', sub: 'Từ và mẫu câu', s: 'done', level: 'CORE' }];
    weeks.forEach(function (w, j) {
      var s = atGoal || w.index < curWeek ? 'done' : w.index === curWeek ? 'now' : 'lock';
      // owner 17/12: the station shows the week's topic, not a numbered "Chặng N"
      var wTopic = (days.filter(function (d) { return d.week === w.index && d.topic; })[0] || {}).topic;
      big.push({ k: KANJI[Math.min(j + 1, KANJI.length - 2)], lv: wTopic || 'Tuần ' + w.index, sub: s === 'now' ? 'Đang học' : s === 'done' ? 'Đã qua' : 'Sắp tới', s: s, level: 'W' + w.index });
    });
    big.push({ k: KANJI[KANJI.length - 1], lv: 'Về đích', sub: finished ? 'Đã đậu' : 'Kiểm tra cuối', s: atGoal ? 'now' : 'lock', level: 'GOAL' });
    var cur = big.filter(function (b) { return b.s === 'now'; })[0] || big[1] || big[0];
    var prev = big[Math.max(0, big.indexOf(cur) - 1)];
    var weekTopic = (days.filter(function (d) { return d.week === curWeek && d.topic; })[0] || {}).topic || '';
    var t = path.today || {}, sits = t.situations || [];
    var nextSit = sits.filter(function (x) { return x.status !== 'DONE'; })[0] || sits[0];
    var tasks = sits.map(function (x) {
      var done = x.status === 'DONE';
      return { tab: 'SIT', id: x.id, name: situationName(x.titleVi, x.topicName), done: done, active: !done && x === nextSit, min: '' };
    });
    // owner 18/12 (nhắc nhiều lần): no new situation today still lists old lessons to redo
    if (!sits.length && !t.restDay) {
      tasks.push({ tab: 'CORE', extra: true, name: 'Bài nền · Từ và mẫu câu', done: true, min: 'Ôn lại' });
      days.filter(function (d) { return d.kind === 'day' && d.st === 'DONE'; }).slice(-3).reverse().forEach(function (d) {
        tasks.push({ tab: 'SIT', extra: true, id: d.id, name: situationName(d.vi, d.topic), done: true, min: 'Đã học' });
      });
    }
    if (t.reviewDue) tasks.push({ tab: 'REVIEW', name: 'Ôn thẻ · ' + t.reviewDue + ' thẻ', done: false, min: '' });
    var pr = path.progress || {};
    var doneN = Number(pr.doneSituations) || 0, total = Number(pr.totalSituations) || 0;
    return {
      kanaOn: false, big: big, days: days, total: Math.max(1, days.length), now: now, weekSize: weekSize, weekEnd: finished ? 'Đã đậu' : 'Kiểm tra cuối',
      legTitle: 'Chặng <span>' + esc(prev.k) + '</span> đến <span>' + esc(cur.k) + '</span>' + (atGoal ? ' · ' + esc(cur.sub) : weekTopic ? ' · ' + esc(weekTopic) : ''),
      bigDone: 'calc((100% - 100%/' + big.length + ') * ' + (Math.max(0, big.indexOf(cur)) / Math.max(1, big.length - 1)).toFixed(3) + ')',
      ticket: { f1: KANJI[0], f2: 'Bài nền', t1: KANJI[KANJI.length - 1], t2: 'Về đích', goal: t.focusField || path.nameVi || '', train: 'はやぶさ',
        perDay: (path.dailySituations || 1) + ' tình huống', arrive: finished ? 'Đã đậu' : ddmm(path.finishDate), went: doneN, left: finished ? 0 : Math.max(0, total - doneN), unit: 'tình huống' },
      passedLabel: finished ? 'Đã đậu kiểm tra cuối' : '',
      passedUrl: finished ? '/learning/comm/certificate' + goalQ(goal) : '',
      today: { noLesson: !sits.length, finished: !sits.length && total > 0 && doneN >= total, allDone: sits.length > 0 && sits.every(function (x) { return x.status === 'DONE'; }),
        estimatedMinutes: t.restDay && !sits.length ? 0 : (path.dailySituations || 1) * 15,
        ctaLabel: t.restDay && !sits.length ? 'Xem ngày học' : '',
        goLabel: !t.restDay && !sits.length ? 'Mở bài nền' : '',
        // QA 14/12: "0/0 việc" read as nothing to do although the base lesson still opens
        emptyLabel: !t.restDay && !sits.length ? 'Không có tình huống mới · còn bài nền để ôn' : '' },
      tasks: tasks,
      todayTitle: nextSit ? 'Tình huống: ' + nextSit.titleVi : (t.restDay ? 'Ngày nghỉ' : 'Hôm nay'),
      firstId: (nextSit || {}).id,
      goal: goal
    };
  }

  function boot() {
    var doc = root.document, page = doc.getElementById('cpathPathRoot'), main = doc.getElementById('jlabBaseContent');
    var Map = root.JpathSkMap, api = root.JpathApi;
    if (!page || !main || !Map || !Map.mount || !api) return;
    var goal = new URLSearchParams(root.location.search).get('goal') || '';
    var host = doc.createElement('div');
    host.className = 'jp-skm themed t-amber comm';
    host.innerHTML = Map.TEMPLATE;
    var q = function (sel) { return host.querySelector(sel); };
    q('#skm-title').textContent = 'Chuyến Shinkansen Giao tiếp của bạn';
    q('#skm-subtitle').textContent = 'Mỗi ga nhỏ là một tình huống. Cuối mỗi chặng có kiểm tra tuần, về đích là bài kiểm tra cuối.';
    q('#skm-lineBadge').textContent = '北';
    q('[data-path="jlpt"]').setAttribute('aria-pressed', 'false');
    q('[data-path="comm"]').setAttribute('aria-pressed', 'true');
    q('[data-path="jlpt"]').onclick = function () { root.location.assign('/learning?view=jlpt'); };
    q('.side-tools ul').innerHTML = '<li><a href="/learning/comm/phrasebook' + goalQ(goal) + '"><i lang="ja">句</i>Mẫu câu</a></li>'
      + '<li><a href="/learning/comm/game' + goalQ(goal) + '"><i lang="ja">遊</i>Game</a></li>'
      + '<li><a href="/learning/comm/notebook' + goalQ(goal) + '"><i lang="ja">帳</i>Sổ tay</a></li>'
      + '<li><a href="/learning/comm/settings' + goalQ(goal) + '"><i lang="ja">設</i>Cài đặt</a></li>';
    var more = q('#skm-luyen-them'); if (more) more.remove();
    main.insertBefore(host, main.firstChild);
    main.classList.add('jp-skm-on');
    var ctl = Map.mount(host, { oldRoot: page, api: null });
    Promise.all([api.get('/api/learning/comm/path' + goalQ(goal)), api.get('/api/learning/comm/map' + goalQ(goal))]).then(function (r) {
      var model = buildModel(r[0], r[1], goal);
      // 11/12: the phrase list and the listening game hold only Du lịch content; other goals get speaking tools instead
      if (!r[0] || r[0].goal !== 'TRAVEL') {
        [['phrasebook', '/ai-call', '話', 'AI Call'], ['game', '/shadowing', '影', 'Shadowing']].forEach(function (t) {
          var a = host.querySelector('.side-tools a[href^="/learning/comm/' + t[0] + '"]');
          if (!a) return;
          a.setAttribute('href', t[1]);
          a.innerHTML = '<i lang="ja">' + t[2] + '</i>' + t[3];
        });
      }
      q('#skm-lineName').textContent = 'Tuyến Tōhoku · ' + (r[0] && r[0].nameVi || 'Giao tiếp');
      model.hooks = {
        today: function () {
          if (model.passedUrl) { root.location.assign(model.passedUrl); return; }
          // a finished day or a rest day has no lesson to open: show the day instead of the first situation
          if (model.today.allDone || model.today.ctaLabel) root.location.assign('/learning/comm/day' + goalQ(goal));
          else root.location.assign(model.firstId ? sitUrl(model.firstId, goal) : '/learning/comm/core' + goalQ(goal));
        },
        solo: function (r) {
          if (r.tab === 'CORE') { root.location.assign('/learning/comm/core' + goalQ(goal)); return; }
          if (r.tab === 'REVIEW') root.location.assign('/learning/comm/weekly?mode=review' + (goal ? '&goal=' + encodeURIComponent(goal) : ''));
          else root.location.assign(sitUrl(r.id, goal));
        },
        station: function (s) { if (s.level === 'CORE') root.location.assign('/learning/comm/core' + goalQ(goal)); },
        rows: function (d, done) {
          if (d.kind === 'check') return [{ box: '確', check: true, name: d.vi, href: '/learning/comm/weekly' + goalQ(goal), label: 'Xem kiểm tra tuần' }];
          if (d.kind === 'exam') return [{ box: '試', name: d.vi, locked: d.st === 'LOCKED' || !d.url, href: d.url, label: 'Vào thi', done: done }];
          return [{ box: '話', name: situationName(d.vi, d.topic), href: sitUrl(d.id, goal), label: done ? 'Học lại' : 'Học trước', done: done }];
        },
        pop: function (d, now, done) {
          if (d.kind === 'check') return '<h3>' + esc(d.vi) + '</h3>' + (d.st === 'LOCKED' ? 'Mở khi học xong các tình huống của tuần.' : 'Đã học xong các tình huống của tuần · ôn và nhập vai.') + '<div class="skm-pop__a"><a class="b p b--check" href="/learning/comm/weekly' + goalQ(goal) + '">Xem kiểm tra tuần</a>'
            + (d.topics || []).map(function (x) { return '<a class="b" href="/learning/comm/weekly?mode=topic&code=' + encodeURIComponent(x.code) + (goal ? '&goal=' + encodeURIComponent(goal) : '') + '">Nhập vai: ' + esc(x.name) + '</a>'; }).join('') + '</div>';
          if (d.kind === 'exam') return '<h3>' + esc(d.vi) + '</h3>' + (d.st !== 'LOCKED' && d.url ? 'Đã mở.' : 'Mở khi học xong mọi chặng và đạt đủ các chủ đề.') + '<div class="skm-pop__a">' + (d.st !== 'LOCKED' && d.url ? '<a class="b p" href="' + esc(d.url) + '">Làm bài</a>' : '<a class="b" href="/learning/comm/final-test' + goalQ(goal) + '">Xem còn thiếu gì</a>') + '</div>';
          return '<h3>' + esc(d.vi) + '</h3>' + (d.topic && d.topic !== d.vi ? esc(d.topic) + ' · ' : '') + (done ? 'Đã học' : now ? 'Hôm nay' : 'Sắp tới')
            + '<div class="skm-pop__a"><a class="b p" href="' + esc(sitUrl(d.id, goal)) + '">' + (done ? 'Học lại' : now ? 'Học hôm nay' : 'Học trước') + '</a></div>';
        }
      };
      // owner 10/12: what the mockup does not have is removed (the path-switch tabs: the map has its own switch)
      Array.prototype.forEach.call(doc.querySelectorAll('#jlabBaseContent > .mp-switch'), function (n) { n.remove(); });
      page.hidden = true; // old view keeps its data handlers; the map is what the learner sees
      ctl.paint(model);
    }).catch(function () { Map.showLoadError(host); });
  }
  if (root && root.document && typeof root.MutationObserver !== 'undefined') {
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', boot); else boot();
  }
  return { buildModel: buildModel };
});
