/* [JLAS-W0108] owner 15/12: a tiny sakura burst when the mouse enters a button, on every Learning page.
 * Owner 15/12 "hiệu ứng hoa anh đào chưa có full luồng full nút": every button counts — real buttons, toggles
 * (<summary>), links drawn as buttons and choice cards — and the pages without the path scripts (Smart Test, survey,
 * certificates) load this file on its own. Flowers live on <body>, so no button border or overflow can clip them;
 * none for touch or when the user asks for reduced motion. */
(function (root) {
  'use strict';
  var doc = root && root.document;
  if (!doc || !doc.addEventListener || root.__skBurst) return;
  root.__skBurst = true;
  // always a button: real buttons, toggles, the path's own button links and the days on the week rail
  var SEL = 'button, summary, [role="button"], a.jp-btn, a.jp-back, a[class*="btn"], a[class*="chip"], a.wsk__go, .side-tools li a, .skm-pop a.b, a.jp-dayd__node';
  // a link or a choice card counts when it is drawn as a box (a border or a fill), not a word inside a sentence
  var BOXY = 'a[href], label:has(input[type="radio"]), label:has(input[type="checkbox"])';
  var COLORS = ['#f08cc8', '#f6b3da', '#d873c4'];
  function flower(color) {
    var p = '';
    for (var a = 0; a < 360; a += 72) p += '<ellipse cx="0" cy="-5.5" rx="3.6" ry="5.2" transform="rotate(' + a + ')"/>';
    return '<svg viewBox="-11 -11 22 22" width="100%" height="100%" fill="' + color + '">' + p + '<circle r="2" fill="#fff3b0"/></svg>';
  }
  function drawnAsButton(el) {
    if (!el) return null;
    var cs = root.getComputedStyle(el);
    if (cs.display === 'inline') return null;
    var r = el.getBoundingClientRect();
    if (r.height > 100) return null;   // a whole card is not a button; a full-width button is ("Học hôm nay")
    var border = parseFloat(cs.borderTopWidth) > 0 && cs.borderTopStyle !== 'none' && parseFloat(cs.borderLeftWidth) > 0;
    var fill = cs.backgroundImage !== 'none' || !/^(transparent|rgba\(0, 0, 0, 0\))$/.test(cs.backgroundColor);
    return border || fill ? el : null;
  }
  function target(node) {
    var el = node.closest(SEL);
    if (el) return el;
    var box;
    try { box = node.closest(BOXY); } catch (e) { box = node.closest('a[href]'); }   // a browser without :has()
    return drawnAsButton(box);
  }
  function burst(el) {
    var r = el.getBoundingClientRect();
    if (!r.width || !doc.body.animate) return;
    var cx = r.left + r.width / 2, cy = r.top + r.height / 2;
    for (var i = 0; i < 10; i++) {
      var a = (i / 10) * Math.PI * 2 + Math.random() * 0.5;
      var size = 6 + Math.random() * 4;
      var x = cx + Math.cos(a) * r.width / 2 - size / 2, y = cy + Math.sin(a) * r.height / 2 - size / 2;
      var far = 14 + Math.random() * 14;
      var s = doc.createElement('span');
      s.setAttribute('aria-hidden', 'true');
      s.className = 'sk-burst';
      s.style.cssText = 'position:fixed;left:' + x + 'px;top:' + y + 'px;width:' + size + 'px;height:' + size
        + 'px;pointer-events:none;z-index:2000;line-height:0';
      s.innerHTML = flower(COLORS[i % COLORS.length]);
      doc.body.appendChild(s);
      var done = (function (node) { return function () { node.remove(); }; })(s);
      s.animate([
        { transform: 'translate(0,0) scale(.4)', opacity: 0 },
        { opacity: 1, offset: 0.15 },
        { transform: 'translate(' + Math.cos(a) * far + 'px,' + Math.sin(a) * far + 'px) scale(1)', opacity: 0 }
      ], { duration: 700, easing: 'cubic-bezier(.15,.7,.3,1)' }).onfinish = done;
    }
  }
  doc.addEventListener('pointerover', function (e) {
    if (e.pointerType !== 'mouse' || !e.target.closest) return;
    var el = target(e.target);
    if (!el || el.disabled || el.getAttribute('aria-disabled') === 'true' || (e.relatedTarget && el.contains(e.relatedTarget))) return;
    if (!el.closest('#jlabBaseContent, .skm-pop')) return;
    if (root.matchMedia && root.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    burst(el);
  });
})(typeof window !== 'undefined' ? window : null);

/* 18/12 owner "mỗi luồng trang một kiểu hoa văn chìm": tag the page with its flow so the dotted background picks its motif
   (JLPT = 青海波 waves, Giao tiếp = 亀甲 hexagons, Lộ trình của tôi / khảo sát / Smart Test = 麻の葉 leaves) */
(function () {
  if (typeof document === 'undefined' || !document.documentElement) return;
  var path = location.pathname, q = location.search;
  var flow = /^\/learning\/comm(\/|$)/.test(path) || /[?&]view=comm\b/.test(q) ? 'comm'
    : /^\/learning\/my(\/|$)/.test(path) || /survey|smart-test/.test(path) ? 'mine' : 'jlpt';
  document.documentElement.setAttribute('data-jp-flow', flow);
})();
