/* owner 18/12: one loading look on every learner page: skeleton bars instead of spinners
   or a bare "Đang tải…" line. Pages that already draw .jp-skel keep theirs. */
(function () {
  'use strict';
  var body = document.body;
  if (!body || !/^(jlabBasePage|arenaGamePage)$/.test(body.id)) return;
  if (body.matches('.admin-portal, .page-admin, .jpta-body')) return;

  // owner 18/12: special loading screens keep their own look (calls, recording/processing, timed play, exams)
  var KEEP = /^\/(ai-call\/(session|call|room)|arena|games\/|shadowing\/(exercise|editor|preparation|practice|session|upload|create)|flashcard\/speed-recall|jlpt\/(exam|practice)|jlpt-exam|smart-test\/(test|run|exam)|learning\/(jlpt|comm)\/(check|quiz|final-test|weekly|skill-session)|memory|puzzle)/i;
  if (KEEP.test(location.pathname)) return;

  var css = document.createElement('style');
  css.textContent =
    '.ls-skel[hidden]{display:none!important}.ls-skel:not([hidden]){display:block!important;padding:14px 16px!important;background:transparent!important;border:0!important;box-shadow:none!important}' +
    '.ls-skel{padding:14px 16px!important;background:transparent!important;border:0!important;box-shadow:none!important}.ls-skel__sr{position:absolute!important;width:1px;height:1px;overflow:hidden;clip:rect(0 0 0 0);white-space:nowrap}' +
    '.ls-skel__b{display:block;height:12px;margin:0 0 10px;border-radius:6px;background:linear-gradient(90deg,#f3e6f1 0%,#fbf3fa 50%,#f3e6f1 100%);background-size:200% 100%;animation:lsSkel 1.3s ease-in-out infinite}' +
    '.ls-skel__b--t{width:40%;height:18px}.ls-skel__b--m{width:92%}.ls-skel__b--s{width:64%;margin:0}' +
    'html:is(.dark,[data-theme="dark"]) .ls-skel__b{background:linear-gradient(90deg,#26232c 0%,#302c37 50%,#26232c 100%);background-size:200% 100%}' +
    '.ls-skel :is(.spinner,[class*="spinner"],.fa-spin,.loader,[class*="loader"]){display:none!important}' +
    '.ls-sk-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(var(--ls-min,220px),1fr));gap:14px}' +
    '.ls-sk-card{border:1px solid #f0e2ee;border-radius:12px;padding:14px;background:#fff}' +
    '.ls-sk-row{display:flex;align-items:center;gap:12px;padding:12px 4px;border-bottom:1px solid #f3e9f2}' +
    '.ls-sk-row .ls-skel__b{margin:0}' +
    '.ls-skel{width:100%;box-sizing:border-box}.ls-sk-list{padding:4px 16px}.ls-sk-list .ls-sk-row:last-child{border-bottom:0}' +
    '.ls-sk-post{margin-bottom:16px;padding:16px 20px}.ls-sk-post .ls-sk-row{border:0;padding:0}' +
    '.ls-sk-acts{display:grid;grid-template-columns:repeat(3,1fr);gap:24px;margin-top:14px;padding-top:12px;border-top:1px solid #f3e9f2}.ls-sk-acts .ls-skel__b{width:60%;margin:0 auto;height:10px}' +
    'html:is(.dark,[data-theme="dark"]) .ls-sk-acts{border-color:#302c37}' +
    '.ls-sk-dot{flex:0 0 auto;width:40px;height:40px;border-radius:50%}' +
    '.ls-sk-thumb{height:var(--ls-thumb,120px);border-radius:8px;margin-bottom:12px}' +
    '.ls-sk-hero{height:150px;border-radius:24px;margin-bottom:18px}' +
    '.ls-sk-tabs{height:46px;border-radius:12px;margin-bottom:22px}' +
    '.ls-sk-tile{height:96px;border-radius:14px;margin:0}' +
    '.ls-sk-stats{display:grid;grid-template-columns:repeat(auto-fit,minmax(140px,1fr));gap:12px;margin-bottom:16px}' +
    '.ls-sk-stats .ls-skel__b{height:70px;border-radius:12px;margin:0}' +
    'html:is(.dark,[data-theme="dark"]) .ls-sk-card{background:#1c1a21;border-color:#302c37}' +
    'html:is(.dark,[data-theme="dark"]) .ls-sk-row{border-color:#302c37}' +
    '@keyframes lsSkel{0%{background-position:100% 0}100%{background-position:-100% 0}}' +
    '@media (prefers-reduced-motion:reduce){.ls-skel__b{animation:none}}';
  document.head.appendChild(css);


  var B = function (c, st) { return '<i class="ls-skel__b ' + (c || '') + '"' + (st ? ' style="' + st + '"' : '') + '></i>'; };
  function rep(n, f) { var o = ''; for (var i = 0; i < n; i++) o += f(i); return o; }
  function card(thumb) { return '<div class="ls-sk-card">' + (thumb ? B('ls-sk-thumb') : '') + B('ls-skel__b--t', 'width:70%') + B('ls-skel__b--m') + B('ls-skel__b--s') + '</div>'; }
  function row(dot) { return '<div class="ls-sk-row">' + (dot ? B('ls-sk-dot') : '') + '<span style="flex:1;min-width:0">' + B('', 'width:38%;margin-bottom:8px') + B('', 'width:100%;height:10px') + '</span></div>'; }
  // owner 18/12: a post looks like the real post card: full width frame, author line, text, action bar
  function post() { return '<div class="ls-sk-card ls-sk-post">' + row(true) + B('', 'width:100%;margin-top:12px') + B('', 'width:72%') + '<div class="ls-sk-acts">' + B() + B() + B() + '</div></div>'; }
  var SHAPES = {
    cards: function () { return '<div class="ls-sk-grid">' + rep(6, function () { return card(false); }) + '</div>'; },
    media: function () { return '<div class="ls-sk-grid" style="--ls-min:240px">' + rep(6, function () { return card(true); }) + '</div>'; },
    rows: function () { return '<div class="ls-sk-card ls-sk-list">' + rep(6, function () { return row(false); }) + '</div>'; },
    people: function () { return /^\/community/.test(location.pathname) ? rep(3, post) : '<div class="ls-sk-card ls-sk-list">' + rep(5, function () { return row(true); }) + '</div>'; },
    lesson: function () { return B('ls-sk-hero') + B('ls-sk-tabs') + '<div class="ls-sk-grid" style="--ls-min:150px">' + rep(10, function () { return B('ls-sk-tile'); }) + '</div>'; },
    units: function () { return rep(2, function () { return '<div class="ls-sk-card" style="margin-bottom:14px">' + B('ls-skel__b--t') + rep(4, function () { return row(false); }) + '</div>'; }); },
    dash: function () { return '<div class="ls-sk-stats">' + rep(4, function () { return B(); }) + '</div>' + card(false); },
    lines: function () { return B('ls-skel__b--t') + B('ls-skel__b--m') + B('ls-skel__b--s'); }
  };
  function shapeFor(host, txt) {
    var p = location.pathname, t = txt.toLowerCase();
    // small inline slots (inside a card, sidebar, popup) keep the short three lines
    var w = host.getBoundingClientRect().width;
    if (w && w < 420) return 'lines';
    if (/^\/textbooks\/\d+\/lessons\//.test(p)) return /nội dung bài|bài học \(/.test(t) ? 'lesson' : 'cards';
    if (/^\/textbooks\/\d+/.test(p)) return 'units';
    if (/^\/textbooks/.test(p)) return /chủ đề|giáo trình|sách điện tử/.test(t) ? 'cards' : 'rows';
    if (/shadowing|video|luyện nghe/.test(p + t)) return 'media';
    if (/^\/(flashcard|vocab)|thẻ|bộ từ|flashcard/.test(p + ' ' + t)) return 'cards';
    if (/^\/(games|arena)|trò chơi|game/.test(p + ' ' + t)) return 'cards';
    if (/^\/community|bài đăng|bình luận/.test(p + ' ' + t)) return 'people';
    if (/^\/notifications|thông báo/.test(p + ' ' + t)) return 'people';
    if (/^\/(profile|goals|premium)/.test(p)) return 'dash';
    if (/^\/(dictionary|search)|kết quả|từ điển|kanji/.test(p + ' ' + t)) return 'rows';
    if (/^\/ai-call|kịch bản|tình huống/.test(p + ' ' + t)) return 'cards';
    if (/lịch sử|danh sách/.test(t)) return 'rows';
    return 'lines';
  }

  // true when the loading message is the box's only readable text; icon names and aria-hidden decoration do not count
  function onlyLoadingText(el) {
    var walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT), node, found = null;
    while ((node = walker.nextNode())) {
      if (!node.nodeValue.trim()) continue;
      var parent = node.parentElement;
      if (parent && parent !== el && parent.closest('[aria-hidden="true"], .material-symbols-outlined, .material-icons, [class*="fa-"]')) continue;
      if (found) return false;
      found = node;
    }
    return !!found && RE.test(found.nodeValue);
  }
  var RE = /^\s*(Đang (tải|tìm|lấy|chuẩn bị|tổng hợp|mở)|Loading)/i; // owner 19/12: skeleton on every loading line, not only "Đang tải"
  function convert(el) {
    if (!el || el.nodeType !== 1 || el.classList.contains('ls-skel')) return;
    if (el.closest('dialog, [role="dialog"], .modal, [class*="overlay"], [class*="progress"], [class*="upload"], [class*="record"], [class*="call"], button, a, option, select, .jp-skel, [class*="skel"], script, style, .ls-skel, [data-no-skeleton]')) return;
    var txt = (el.textContent || '').trim();
    var bare = !txt && el.querySelector('.fa-spin, .spinner, [class*="spinner"], .loader');
    if (bare) txt = 'Đang tải';
    if (!RE.test(txt) || txt.length > 140 || el.querySelector('img, input, textarea, table, ul, ol')) return;
    // a box that holds real content after its loading line (a card showing a status heading) is not loading
    if (!bare && !onlyLoadingText(el)) return;
    if (el.children.length > 4) return;
    // never touch a box that already draws its own skeleton or holds hooks the page renders into
    if (el.querySelector('.jp-skel, [class*="skel"], [id], [data-role], [data-slot]')) return;
    if (bare) { el.classList.add('ls-skel'); el.setAttribute('aria-busy', 'true'); el.setAttribute('role', 'status'); el.innerHTML = '<span class="ls-skel__sr">Đang tải</span>' + SHAPES.lines(); return; }
    // climb to the box that only holds this message (spinner + text)
    var host = el;
    while (host.parentElement && host.parentElement !== body && host.parentElement.id !== 'jlabBaseContent'
      && (host.parentElement.textContent || '').trim() === txt && !host.parentElement.matches('main, section, article, [id], [data-role], [data-slot], [class*="jp-ws"]')
      && !host.parentElement.querySelector('[id], [data-role], [data-slot]')) {
      host = host.parentElement;
    }
    host.classList.add('ls-skel');
    host.setAttribute('aria-busy', 'true');
    if (!host.getAttribute('role')) host.setAttribute('role', 'status');
    host.innerHTML = '<span class="ls-skel__sr">' + txt.replace(/[<&]/g, '') + '</span>'
      + SHAPES[shapeFor(host, txt)]();
  }
  function scan(root) {
    if (!root || root.nodeType !== 1) return;
    convert(root);
    var all = root.querySelectorAll('p, div, span, li, td, section');
    for (var i = 0; i < all.length; i++) {
      var e = all[i];
      if (e.firstChild && RE.test(e.textContent || '') && (e.textContent || '').trim().length <= 140) convert(e);
    }
    // a lone spinner (no text) inside an otherwise empty box
    var sp = root.querySelectorAll('.fa-spin, .spinner, .loader');
    for (var j = 0; j < sp.length; j++) {
      var h = sp[j].parentElement;
      if (h && h !== body && !(h.textContent || '').trim() && !h.closest('button, a')) convert(h);
    }
  }
  // owner 18/12: in dark mode the purple #a8409f is the button colour; where a page uses it as TEXT on a
  // dark surface it is unreadable, so such text gets the light accent instead
  var dkCss = document.createElement('style');
  dkCss.textContent = 'html:is(.dark,[data-theme="dark"]) .ls-dk-accent{color:#f0c4ec!important}html:is(.dark,[data-theme="dark"]) .ls-dk-raise{background-color:#302c37!important;border-color:#45404d!important}html:is(.dark,[data-theme="dark"]) .ls-dk-raise{box-shadow:inset 0 0 0 1px #45404d}html:is(.dark,[data-theme="dark"]) .ls-dk-raise2{background-color:#3a3542!important;border-color:#524b5c!important}';
  document.head.appendChild(dkCss);
  function isDark() { var h = document.documentElement; return h.classList.contains('dark') || h.getAttribute('data-theme') === 'dark'; }
  function lum(c) { var m = c.match(/[\d.]+/g); if (!m) return 1; var v = m.slice(0, 3).map(function (x) { x /= 255; return x <= .03928 ? x / 12.92 : Math.pow((x + .055) / 1.055, 2.4); }); return .2126 * v[0] + .7152 * v[1] + .0722 * v[2]; }
  function bgOf(e) { while (e && e.nodeType === 1) { var b = getComputedStyle(e).backgroundColor; if (!/rgba\(0, 0, 0, 0\)|transparent|, 0\)$/.test(b)) return b; e = e.parentElement; } return 'rgb(31,20,29)'; }
  var dkTimer = 0;
  function fixDark() {
    dkTimer = 0;
    // a page that pours its real content into the same box drops our skeleton markers with it
    var done = document.querySelectorAll('.ls-skel');
    for (var k = 0; k < done.length; k++) {
      if (done[k].querySelector(':scope > .ls-skel__sr')) continue;
      done[k].classList.remove('ls-skel');
      done[k].removeAttribute('aria-busy');
      if (done[k].getAttribute('role') === 'status') done[k].removeAttribute('role');
    }
    // the path pages write their result text into the loading box: it is no longer loading
    var old = document.querySelectorAll('.jp-skel[role="status"][aria-busy="true"]');
    for (var n = 0; n < old.length; n++) {
      if (old[n].querySelector('.jp-skel__b')) continue;
      old[n].classList.remove('jp-skel', 'jp-skel--list');
      old[n].removeAttribute('aria-busy');
    }
    if (!isDark()) return;
    var all = document.querySelectorAll('main *, #jlabBaseContent *');
    for (var i = 0; i < all.length; i++) {
      var e = all[i];
      if (e.classList.contains('ls-dk-accent') || !e.firstChild || e.closest('svg')) continue;
      var c = getComputedStyle(e).color;
      if (c !== 'rgb(168, 64, 159)' && c !== 'rgb(180, 75, 177)' && c !== 'rgb(141, 51, 138)' && c !== 'rgb(143, 76, 137)' && c !== 'rgb(154, 74, 149)') continue;
      var bg = bgOf(e); var L = lum(bg);
      if (L < .12) e.classList.add('ls-dk-accent');
    }
    raiseDark();
  }
  // owner 18/12 "tối quá mức": cards painted almost the page colour melt into it. Any card-sized box whose own
  // background is that dark gets lifted one step; a box inside a lifted card gets a second step.
  function raiseDark() {
    var boxes = document.querySelectorAll('main *, #jlabBaseContent *');
    var W = window.innerWidth;
    for (var i = 0; i < boxes.length; i++) {
      var e = boxes[i];
      if (e.classList.contains('ls-dk-raise') || e.classList.contains('ls-dk-raise2')) continue;
      if (e.closest('svg, .ls-skel, .jp-skel, header, nav, dialog, [role="dialog"], .lp-hero, .dict-search-card')) continue;
      var s = getComputedStyle(e);
      if (s.backgroundImage !== 'none' || s.position === 'fixed') continue;
      var b = s.backgroundColor, a = b.match(/rgba\([^)]*,\s*([\d.]+)\)/);
      if (a && +a[1] < .6) continue;
      if (/rgba\(0, 0, 0, 0\)|transparent/.test(b) || lum(b) >= .03) continue;
      var r = e.getBoundingClientRect();
      if (r.width * r.height < 9000 || r.width >= W - 40) continue;
      if (parseFloat(s.borderTopLeftRadius) < 6 && parseFloat(s.borderTopWidth) === 0) continue;
      e.classList.add(e.parentElement && e.parentElement.closest('.ls-dk-raise') ? 'ls-dk-raise2' : 'ls-dk-raise');
    }
  }
  function queueDark() { if (!dkTimer) dkTimer = setTimeout(fixDark, 250); }
  new MutationObserver(queueDark).observe(document.documentElement, { attributes: true, attributeFilter: ['class', 'data-theme'] });

  function start() {
    scan(body);
    queueDark();
    new MutationObserver(queueDark).observe(body, { childList: true, subtree: true });
    new MutationObserver(function (list) {
      list.forEach(function (m) {
        m.addedNodes.forEach(function (n) { if (n.nodeType === 1) scan(n); else if (n.parentElement) convert(n.parentElement); });
        if (m.type === 'characterData' && m.target.parentElement) convert(m.target.parentElement);
      });
    }).observe(body, { childList: true, subtree: true, characterData: true });
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
})();
