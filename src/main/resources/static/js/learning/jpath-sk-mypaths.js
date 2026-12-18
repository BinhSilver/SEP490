/* [JLAS-W0108] Shinkansen redesign (owner 10/12): "Lộ trình của tôi" drawn like the approved mockup trang-2 —
 * a Japan map with one rail line per path on the left, today + the path cards on the right.
 * Only the look changes: the data is the same GET /api/learning/my-paths view, the texts come from MyPathsCore,
 * and the buttons keep data-mp-pause / data-mp-resume so my-paths-page.js runs them exactly as before.
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathSkMyPaths = api;
})(typeof window !== 'undefined' ? window : null, function (root) {
  'use strict';

  function core() { return root.MyPathsCore; }
  var JLPT_STEPS = ['Nhập môn', 'N5', 'N4', 'N3', 'N2', 'N1'];
  /* station: [kanji, label, x, y, label side] — positions from the mockup projection */
  var ROUTES = {
    JLPT: { name: 'JLPT · Tōkaidō đến Hakata', badge: '東', color: '#e0115f',
      st: [['東京', 'Nhập môn', 437.7, 497.8, 'r'], ['名古屋', 'N5', 330.1, 521.1, 'b'], ['京都', 'N4', 288.3, 528.9, 't'],
        ['新大阪', 'N3', 278.6, 541.1, 'bl'], ['広島', 'N2', 165.4, 556, 'b'], ['博多', 'N1', 89.4, 592.4, 'l']] },
    'COMM:BA': { name: 'Giao tiếp BrSE · Tōhoku đến Sapporo', badge: '北', color: '#f57c00',
      st: [['東京', '', 437.7, 497.8, ''], ['仙台', 'Họp, báo cáo', 479.1, 377.5, 'r'], ['盛岡', 'Với khách', 489.2, 308.4, 'r'],
        ['新青森', 'Sự cố', 472, 253.3, 'r'], ['函館', 'Thuyết trình', 473.5, 206.6, 'l'], ['札幌', 'Về đích', 496.6, 141.5, 'r']] },
    'COMM:TRAVEL': { name: 'Du lịch', badge: '北', color: '#f57c00',
      st: [['東京', '', 437.7, 497.8, ''], ['長野', '', 378.9, 453.5, 'r'], ['金沢', 'Du lịch', 321.5, 456.3, 't']] },
    'COMM:DAILY_LIFE': { name: 'Đời sống · Jōetsu', badge: '北', color: '#f57c00',
      st: [['東京', '', 437.7, 497.8, ''], ['高崎', '', 414, 462, 'l'], ['新潟', 'Đời sống', 428, 396, 'l']] }
  };

  ROUTES['COMM:WORK'] = { name: 'Công việc · Tōhoku đến Sapporo', badge: '北', color: '#f57c00', st: ROUTES['COMM:BA'].st };

  function routeOf(p) { return p ? ROUTES[p.kind === 'JLPT' ? 'JLPT' : 'COMM:' + String(p.goal || String(p.key || '').replace(/^COMM:/, ''))] || null : null; }
  function esc(v) { return core().esc(v); }
  function num(v) { return core().num(v); }

  function doneTo(p, n) {
    if (p.status === 'FINISHED') return n - 1;
    if (p.kind === 'JLPT') {
      var cur = p.io && p.io.current ? p.io.current : (JLPT_STEPS.indexOf(p.focusTopic) >= 0 ? p.focusTopic : p.openLevel); // focusTopic avoids a wrong first frame before path-io arrives
      var i = JLPT_STEPS.indexOf(cur);
      return Math.min(n - 1, (i < 0 ? 0 : i) + 0.3);
    }
    return Math.max(0, Math.min(1, num(p.percent) / 100)) * (n - 1);
  }

  function ctrl(p, q, k) {
    var mx = (p[0] + q[0]) / 2, my = (p[1] + q[1]) / 2, dx = q[0] - p[0], dy = q[1] - p[1], n = Math.hypot(dx, dy) || 1;
    var b = Math.min(60, n * 0.28) * (k % 2 ? 1 : -1);
    return [mx - dy / n * b, my + dx / n * b];
  }
  function qp(p, c, q, t) {
    return [(1 - t) * (1 - t) * p[0] + 2 * (1 - t) * t * c[0] + t * t * q[0], (1 - t) * (1 - t) * p[1] + 2 * (1 - t) * t * c[1] + t * t * q[1]];
  }

  function lineSvg(p) {
    var R = routeOf(p);
    if (!R) return '';
    var paused = p.status === 'PAUSED', col = paused ? '#a8a2b0' : R.color;
    var pts = R.st.map(function (s) { return [s[2], s[3]]; });
    var d = paused ? 0 : doneTo(p, pts.length);
    var g = '<g class="line-g" data-line="' + esc(p.key) + '">';
    for (var i = 0; i < pts.length - 1; i++) {
      var a = pts[i], b = pts[i + 1], c = ctrl(a, b, i), done = !paused && i + 1 <= d;
      g += '<path class="arc' + (done ? ' arc--done' : '') + '" d="M' + a[0] + ',' + a[1] + ' Q' + c[0] + ',' + c[1] + ' ' + b[0] + ',' + b[1] + '" stroke="' + (done ? col : '#c6b7c5') + '"/>';
      if (!paused && i < d && i + 1 > d) {
        var t = d - i, path = 'M' + a[0] + ',' + a[1];
        for (var k = 1; k <= 20; k++) { var r = qp(a, c, b, t * k / 20); path += ' L' + r[0] + ',' + r[1]; }
        g += '<path class="arc arc--done" d="' + path + '" stroke="' + col + '"/>';
      }
    }
    // QA 16/12 G10: station names are drawn after the pin so the pin never hides 京都 · N4
    var labels = '';
    R.st.forEach(function (s, idx) {
      if (idx === 0) return;
      var x = s[2], y = s[3], passed = !paused && idx <= d;
      g += '<circle cx="' + x + '" cy="' + y + '" r="3.5" fill="' + (passed ? col : '#fff') + '" stroke="' + col + '" stroke-width="1.5"/>';
      var dx = { r: 14, l: -14, t: 0, b: 0, bl: -12 }[s[4]], dy = { t: -10, b: 18, bl: 16, l: 4 }[s[4]];
      dx = dx === undefined ? 14 : dx; dy = dy === undefined ? 4 : dy;
      var anc = { r: 'start', l: 'end', t: 'middle', b: 'middle', bl: 'end' }[s[4]] || 'start';
      labels += '<text class="lbl" x="' + (x + dx) + '" y="' + (y + dy) + '" text-anchor="' + anc + '" lang="ja">' + s[0] + '</text>';
      if (s[1]) labels += '<text class="sub" x="' + (x + dx) + '" y="' + (y + dy + 14) + '" text-anchor="' + anc + '">' + esc(s[1]) + '</text>';
    });
    if (!paused && d % 1) {
      var j = Math.floor(d), cc = ctrl(pts[j], pts[j + 1], j), q = qp(pts[j], cc, pts[j + 1], d - j);
      g += '<g class="pin"><path d="M' + q[0] + ',' + q[1] + ' c-2,-6 -11,-10 -11,-19 a11,11 0 1 1 22,0 c0,9 -9,13 -11,19z" fill="' + col
        + '" stroke="#fff" stroke-width="2"/><circle cx="' + q[0] + '" cy="' + (q[1] - 19) + '" r="4.5" fill="#fff"/></g>';
    }
    return g + labels + '</g>';
  }

  /** owner 14/12: the plain map gets life: Kitsu searching from the sea and a small train on each running line. */
  function trainSvg(p, idx) {
    var R = routeOf(p);
    if (!R || p.status === 'PAUSED') return '';
    if (root.matchMedia && root.matchMedia('(prefers-reduced-motion: reduce)').matches) return '';
    var pts = R.st.map(function (s) { return [s[2], s[3]]; }), d = 'M' + pts[0][0] + ',' + pts[0][1];
    for (var i = 0; i < pts.length - 1; i++) { var c = ctrl(pts[i], pts[i + 1], i); d += ' Q' + c[0] + ',' + c[1] + ' ' + pts[i + 1][0] + ',' + pts[i + 1][1]; }
    var flip = pts[pts.length - 1][0] < pts[0][0] ? ' transform="scale(1,-1)"' : '';
    // 18/12 owner "tàu hong chạy nữa": SMIL <animateMotion> stopped being painted in Chrome after the page was hidden once,
    // so the train now follows a hidden copy of its route, moved frame by frame by runTrains() below
    return '<path class="skp-train-route" d="' + d + '" fill="none" stroke="none" aria-hidden="true"/>'
      + '<g class="skp-train" aria-hidden="true" data-dur="' + (14 + idx * 3) + '"><g' + flip + '><path d="M-13,-5 H5 Q13,-4 15,3 Q15,5 12,5 H-13 Z" fill="#fff" stroke="' + R.color + '" stroke-width="2"/>'
      + '<path d="M-11,1 H12" stroke="' + R.color + '" stroke-width="2" fill="none"/></g></g>';
  }

  /** moves every .skp-train along the hidden route path drawn just before it; stops once the map leaves the page */
  function runTrains(scope) {
    var trains = Array.prototype.slice.call((scope || document).querySelectorAll('.skp-train'));
    var items = trains.map(function (g) {
      var route = g.previousElementSibling;
      if (!route || !route.getTotalLength) return null;
      return { g: g, route: route, len: route.getTotalLength(), dur: (Number(g.getAttribute('data-dur')) || 14) * 1000 };
    }).filter(Boolean);
    if (!items.length || !root.requestAnimationFrame) return;
    function frame(now) {
      if (!document.contains(items[0].g)) return;
      items.forEach(function (it) {
        var at = (now % it.dur) / it.dur * it.len;
        var p = it.route.getPointAtLength(at), q = it.route.getPointAtLength(Math.min(it.len, at + 1));
        var deg = Math.atan2(q.y - p.y, q.x - p.x) * 180 / Math.PI;
        it.g.setAttribute('transform', 'translate(' + p.x.toFixed(1) + ',' + p.y.toFixed(1) + ') rotate(' + deg.toFixed(1) + ')');
      });
      root.requestAnimationFrame(frame);
    }
    root.requestAnimationFrame(frame);
  }

  /** owner 14/12: region names and hair-line sakura so the map is not empty */
  var REGIONS = [['北海道', 'Hokkaido', 566, 168], ['東北', 'Tohoku', 494, 356], ['関東', 'Kanto', 538, 470], ['中部', 'Chubu', 424, 402],
    ['関西', 'Kansai', 318, 622], ['中国', 'Chugoku', 168, 500], ['四国', 'Shikoku', 214, 668], ['九州', 'Kyushu', 70, 700]];
  var SAKURA = [[300, 70, 1.3], [392, 128, .8], [350, 225, 1], [650, 330, 1.2], [610, 430, .8], [668, 520, 1], [636, 640, 1.4], [470, 660, .9],
    [360, 690, 1.1], [150, 330, 1], [70, 420, .75], [210, 450, .9], [640, 70, .8], [420, 40, .7]];
  function decorSvg() {
    var petal = 'M0,0 C-4,-3 -5,-9 -2,-11 L0,-9 L2,-11 C5,-9 4,-3 0,0Z';
    var flower = [0, 72, 144, 216, 288].map(function (a) { return '<path d="' + petal + '" transform="rotate(' + a + ')"/>'; }).join('');
    return '<g class="skp-sakura" aria-hidden="true">' + SAKURA.map(function (f, i) {
      return '<g transform="translate(' + f[0] + ',' + f[1] + ') scale(' + f[2] + ') rotate(' + (i * 37 % 72) + ')">'
        + '<g class="skp-fall" style="animation-duration:' + (7 + i % 5 * 2) + 's;animation-delay:-' + (i * 1.7).toFixed(1) + 's">'
        + (i % 3 === 2 ? '<path d="' + petal + '"/>' : flower) + '</g></g>';
    }).join('') + '</g><g class="skp-region">' + REGIONS.map(function (r) {
      return '<text x="' + r[2] + '" y="' + r[3] + '" text-anchor="middle" lang="ja">' + r[0] + '</text>'
        + '<text class="skp-region__vi" x="' + r[2] + '" y="' + (r[3] + 13) + '" text-anchor="middle">' + r[1] + '</text>';
    }).join('') + '</g>';
  }

  function mapHtml(list) {
    var shown = list.filter(function (p) { return !!routeOf(p); });
    var tk = root.JpathJapanMap.tokyo;
    var svg = '<svg class="skp-svg" viewBox="0 0 700 720" role="img" aria-label="Bản đồ Nhật Bản với các tuyến học của bạn">'
      + root.JpathJapanMap.base + decorSvg() + shown.map(lineSvg).join('')
      + '<circle cx="' + tk[0] + '" cy="' + tk[1] + '" r="11" fill="#fff" stroke="#161d1f" stroke-width="4"/>'
      + '<text class="lbl" x="' + (tk[0] + 16) + '" y="' + (tk[1] + 6) + '" lang="ja">東京</text>'
      + '<text class="sub" x="' + (tk[0] + 16) + '" y="' + (tk[1] + 21) + '">Ga xuất phát</text>' + shown.map(trainSvg).join('') + '</svg>';
    var key = shown.map(function (p) {
      var R = routeOf(p), paused = p.status === 'PAUSED';
      var sw = paused ? 'repeating-linear-gradient(90deg,#9a95a2 0 3px,transparent 3px 8px)' : R.color;
      return '<span><i style="background:' + sw + '"></i>' + esc(R.name) + (paused ? ' · đang tạm dừng' : '') + '</span>';
    }).join('');
    return '<div class="skp-map" data-skp-map>' + svg + (key ? '<div class="map__key">' + key + '</div>' : '') + '</div>';
  }

  function todayHtml(view) {
    var C = core(), list = C.active(view);
    var next = C.nextToday(view), pr = C.todayProgress(view);
    var total = num(view && view.totalMinutes), free = num(view && view.freeMinutes);
    var over = !!(view && view.overFreeTime) || (free > 0 && total > free);
    var date = '<small>' + C.todayLabel(null, view && view.today) + '</small>';
    if (!list.length) {
      return '<section class="today"><img src="/images/mascots/fox/kitsu-resting-30-128.webp" alt="">' + date
        + '<h2>Chưa có lộ trình nào đang học</h2><p>' + C.emptyHint(view) + '</p></section>';
    }
    var left = list.reduce(function (s, p) { return s + (p.todayDone || p.restDay || p.mockExamUrl ? 0 : num(p.todayMinutesLeft)); }, 0);
    var sub = [];
    if (pr.total > 1) sub.push('Đã xong ' + pr.done + '/' + pr.total + ' lộ trình');
    if (total) sub.push('mỗi ngày ~' + total + ' phút');
    var head = next ? (left > 0 ? 'Còn khoảng <strong>' + left + ' phút</strong> cho hôm nay' : 'Phần hôm nay đang chờ bạn')
      : 'Hôm nay đã xong. Hẹn gặp lại ngày mai.';
    return '<section class="today"><img src="/images/mascots/fox/' + (next ? 'kitsu-encouraging-128.webp' : 'kitsu-celebrate-30-128.webp') + '" alt="">'
      + date + '<h2>' + head + '</h2>' + (sub.length ? '<p>' + sub.join(' · ') + '</p>' : '')
      + (over ? '<p class="today__warn" role="alert">Tổng thời gian đang vượt thời gian rảnh — giảm ở Cài đặt hoặc tạm dừng bớt.</p>' : '')
      + (next ? '<a class="cta" href="' + esc(C.safeUrl(next.todayUrl, C.safeUrl(next.url))) + '" data-mp-all>' + (pr.total > 1 ? 'Học hết hôm nay' : 'Học hôm nay') + '</a>' : '')
      + '</section>';
  }

  function cardHtml(p) {
    var C = core(), key = esc(p.key), R = routeOf(p);
    var color = p.status === 'ACTIVE' ? (R ? R.color : (p.kind === 'JLPT' ? '#b44bb1' : '#d9822b')) : '#7a7582';
    var badge = R ? R.badge : (p.kind === 'JLPT' ? '東' : '北');
    var url = esc(C.safeUrl(p.url));
    var go = '', acts = [];
    var info = [C.todayLine(p)];
    if (p.status === 'ACTIVE') {
      if (num(p.minutesPerDay) > 0 && !p.mockExamUrl) info.push(num(p.minutesPerDay) + ' phút/ngày');
      if (p.finishDate && !p.awaitingFinalTest && !p.mockExamUrl) info.push('xong ' + esc(C.dateVi(p.finishDate)));
      var exam = C.mockExamLink(p);
      if (exam) go = exam.replace('class="jp-btn jp-btn--primary"', 'class="card__go"');
      else if (p.awaitingFinalTest) go = p.role === 'SECONDARY'
        ? '<a class="card__go" href="' + url + '">Nâng lên lộ trình chính</a>'
        : '<a class="card__go" href="/learning/comm/final-test?goal=' + encodeURIComponent(p.goal || '') + '">' + (Number(p.topicsLeft) > 0 ? 'Xem chủ đề còn thiếu' : 'Đến bài kiểm tra cuối') + '</a>';
      // owner 10/12: no per-path "Học hôm nay"; each card has only Vào học + Tạm dừng
      acts.push('<a href="' + url + '">Vào học</a>');
      acts.push('<button type="button" data-mp-pause="' + key + '">Tạm dừng</button>');
    } else if (p.status === 'PAUSED') {
      go = '<button type="button" class="card__go" data-mp-resume="' + key + '">Học tiếp</button>';
    } else {
      go = '<a class="card__go" href="' + url + '">Xem lại</a>';
      if (p.kind === 'JLPT' && p.certificateUrl) acts.push('<a href="' + esc(C.safeUrl(p.certificateUrl)) + '">Chứng nhận lộ trình</a>');
      else if (/^COMM:[A-Z_]+$/.test(String(p.key || ''))) acts.push('<a href="/learning/comm/certificate?goal=' + esc(String(p.key).slice(5)) + '">Chứng nhận lộ trình</a>');
    }
    var pct = Math.max(0, Math.min(100, Math.round(num(p.percent))));
    return '<article class="card' + (p.status === 'ACTIVE' ? '' : ' card--paused') + '" data-line="' + key + '" data-mp-card="' + key + '" style="--c:' + color + '">'
      + '<span class="card__badge" lang="ja">' + badge + '</span><span class="card__name">' + esc(p.title) + '</span>'
      + (go || '<span></span>') + '<span class="card__info">' + info.join(' · ') + '</span>'
      + (acts.length ? '<span class="card__acts">' + acts.join('') + '</span>' : '')
      + '<span class="bar" role="progressbar" aria-valuemin="0" aria-valuemax="100" aria-valuenow="' + pct + '" aria-label="Tiến độ ' + pct + '%"><i style="width:' + pct + '%"></i></span>'
      + '</article>';
  }

  function html(view) {
    var C = core(), list = C.paths(view), studying = C.active(view), max = num(view && view.maxActive) || 2;
    var rest = list.filter(function (p) { return p && p.status === 'PAUSED'; }).concat(list.filter(function (p) { return p && p.status === 'FINISHED'; }));
    var allExam = studying.length > 0 && studying.every(function (p) { return !!(p.mockExamUrl || p.awaitingFinalTest); });
    return '<div class="skp-layout">' + mapHtml(list) + '<div class="skp-side">'
      + (allExam ? '' : todayHtml(view))
      + '<div class="lines"><h3>Đang học <span class="muted">' + studying.length + '</span></h3>' + studying.map(cardHtml).join('')
      + (rest.length ? '<h3>Tạm dừng và đã xong</h3>' + rest.map(cardHtml).join('') : '')
      + (studying.length < max ? '<a class="add" href="/survey?add=1" data-mp-add>+ Thêm lộ trình</a>' : '')
      + '</div></div></div>';
  }

  /** Hover or tap a card or a line: that line stands out on the map (mockup focus). */
  function bind(el) {
    if (el) runTrains(el); // every redraw brings new trains; the old loop ends by itself
    if (!el || el.__skpBound) return;
    el.__skpBound = true;
    if (root.JpathShinkansen && root.document) root.JpathShinkansen.petals(root.document.body); // mockup: falling sakura
    function focus(k) {
      var map = el.querySelector('[data-skp-map]');
      if (!map) return;
      map.classList.toggle('focus', !!k && !!map.querySelector('.line-g[data-line="' + k + '"]'));
      Array.prototype.forEach.call(el.querySelectorAll('.line-g'), function (g) { g.classList.toggle('on', g.getAttribute('data-line') === k); });
      Array.prototype.forEach.call(el.querySelectorAll('.card'), function (c) { c.classList.toggle('on', c.getAttribute('data-line') === k); });
    }
    el.addEventListener('mouseover', function (e) {
      var t = e.target.closest && e.target.closest('.card,.line-g');
      focus(t ? t.getAttribute('data-line') : null);
    });
    el.addEventListener('mouseleave', function () { focus(null); });
  }

  return { html: html, bind: bind, routes: ROUTES };
});
