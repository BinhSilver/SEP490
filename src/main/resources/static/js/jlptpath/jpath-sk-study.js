/* [JLAS-W0108] jpath-sk-study.js — the study page (/learning/jlpt/study) framed like the approved mockup
 * target/mau-thiet-ke/trang-6-hoc-trong-ngay.html (owner 10/12): step pills, a window with the train and the
 * count, the card/list as a taped sheet over the window, the fox, and "Về lộ trình" at the bottom.
 * Display only: #jpathStudyRoot (drawn by jpath-study.js) is moved into the frame untouched, and the frame is
 * re-read from its own step line after every redraw, so the session flow does not change.
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathSkStudy = api;
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';
  var KANJI = { 'Ôn': '復', 'Ôn thẻ': '復', 'Từ vựng': '語', 'Kanji': '字', 'Ngữ pháp': '文', 'Chữ cái': 'か', 'Đọc': '読', 'Nghe': '聴' };
  var TRAIN = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 60 14'%3E%3Cpath d='M2 3h34c10 0 18 3 22 9v1H2z' fill='%23fff' stroke='%23fff'/%3E%3Cpath d='M2 9h54' stroke='%23b860b5' stroke-width='2'/%3E%3C/svg%3E";
  function esc(v) { return String(v == null ? '' : v).replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); }

  /** pure: the step line of jpath-study.js -> [{name, done, total, unit, state}] */
  function readSteps(rootEl) {
    return Array.prototype.map.call(rootEl.querySelectorAll('.jp-study-steps .jp-step'), function (s) {
      var name = ((s.querySelector('.jp-step__name') || {}).textContent || '').trim();
      var m = /(\d+)\s*\/\s*(\d+)\s*(.*)/.exec(((s.querySelector('.jp-step__count') || {}).textContent || '').trim()) || [];
      var cls = s.className;
      return { name: name, done: +m[1] || 0, total: +m[2] || 0, unit: (m[3] || '').trim(),
        state: /--active/.test(cls) ? 'now' : /--done/.test(cls) ? 'done' : 'next' };
    });
  }

  function boot() {
    var doc = root.document, main = doc.getElementById('jlabBaseContent'), study = doc.getElementById('jpathStudyRoot');
    if (!main || !study) return;
    var back = main.querySelector('.jp-back');
    var head = main.querySelector('.jp-study-head');
    var wrap = doc.createElement('div');
    wrap.className = 'jp-sks';
    wrap.innerHTML = '<nav class="trip" aria-label="Các bước của lượt học"></nav><p class="steps"></p>'
      + '<div class="window"><div class="scene"></div><div class="blur"></div>'
      + '<div class="led" lang="ja"><em>ただいま</em><span class="led__t"></span></div>'
      + '<div class="speed"><b></b><small></small></div><div class="rail" aria-hidden="true"></div></div>'
      + '<div class="tray"><div class="fox"><img src="/images/mascots/fox/kitsu-cheer-30-128.webp" alt="" aria-hidden="true"></div></div>'
      + '<div class="foot"><span></span></div>';
    main.insertBefore(wrap, head || study);
    wrap.querySelector('.tray').insertBefore(study, wrap.querySelector('.fox'));
    if (back) { back.querySelector('span') && (back.querySelector('span').textContent = 'Về lộ trình'); wrap.querySelector('.foot').appendChild(back); }
    if (head) head.remove();
    main.classList.add('jp-sks-on');
    var last = '';
    function paint() {
      var steps = readSteps(study);
      var key = JSON.stringify(steps) + (study.querySelector('.jp-study-progress') || {}).getAttribute;
      if (!steps.length) return;
      var sig = JSON.stringify(steps);
      if (sig === last) return; last = sig;
      var nowI = Math.max(0, steps.map(function (s) { return s.state; }).indexOf('now'));
      var cur = steps[nowI];
      wrap.querySelector('.trip').innerHTML = steps.map(function (s, i) {
        return '<span class="' + (s.state === 'done' ? 'is-done' : s.state === 'now' ? 'is-now' : '') + '"' + (s.state === 'now' ? ' aria-current="step"' : '')
          + '><span class="k" lang="ja">' + esc(KANJI[s.name] || '学') + '</span>' + esc(s.name) + '</span>';
      }).join('');
      wrap.querySelector('.steps').textContent = steps.slice(nowI).map(function (s) { return s.name + ' ' + s.total; }).join(' → ');
      wrap.querySelector('.led__t').textContent = cur.name;
      wrap.querySelector('.speed b').textContent = cur.done + '/' + cur.total;
      wrap.querySelector('.speed small').textContent = cur.unit ? cur.unit + ' đã học' : 'Đã nhớ';
      var n = steps.length, f = n > 1 ? (nowI + (cur.total ? cur.done / cur.total : 0)) / n : (cur.total ? cur.done / cur.total : 0);
      wrap.querySelector('.rail').innerHTML = steps.map(function (s, i) {
        return '<i class="' + (i < nowI ? 'ok' : '') + '" style="left:' + (n > 1 ? i / (n - 1) * 100 : 0) + '%"></i>';
      }).join('') + '<img src="' + TRAIN + '" alt="" style="left:' + Math.max(4, Math.min(100, f * 100)) + '%">';
      wrap.querySelector('.scene').style.transform = 'translateX(' + (-f * 37.5) + '%)';
      var w = wrap.querySelector('.window'); w.classList.add('go'); setTimeout(function () { w.classList.remove('go'); }, 900);
    }
    new root.MutationObserver(function () { root.requestAnimationFrame(paint); }).observe(study, { childList: true, subtree: true, characterData: true });
    paint();
  }
  if (root && root.document && root.MutationObserver) {
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', boot); else boot();
  }
  return { readSteps: readSteps };
});
