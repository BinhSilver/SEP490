/* [JLAS-W0108] Shinkansen redesign (owner 10/12): Cài đặt lộ trình like mockup trang-14.
 * Short choice lists (Cấp mục tiêu, Romaji, Cỡ chữ) show as a pink pill row instead of a dropdown.
 * The real <select> stays in the page (hidden) and keeps every rule: a pill click sets its value and fires
 * the same change/input events jpath-settings.js already listens to.
 */
(function (root) {
  'use strict';
  if (!root || !root.document) return;
  var doc = root.document;
  var FIELDS = ['targetLevel', 'romajiMode', 'fontSize'];

  function draw(sel) {
    var seg = sel.__skSeg;
    if (!seg) {
      seg = doc.createElement('div');
      seg.className = 'jp-sk-seg';
      seg.setAttribute('role', 'radiogroup');
      var lab = sel.closest('label');
      var name = lab && lab.querySelector('.jp-settings-field__label');
      if (name) seg.setAttribute('aria-label', name.textContent.trim());
      sel.insertAdjacentElement('afterend', seg);
      sel.classList.add('jp-sk-seg__src');
      sel.setAttribute('tabindex', '-1');
      sel.setAttribute('aria-hidden', 'true');
      sel.__skSeg = seg;
      seg.addEventListener('click', function (e) {
        var b = e.target.closest('button[data-v]');
        if (!b || b.disabled || sel.disabled) return;
        e.preventDefault();
        if (sel.value === b.getAttribute('data-v')) return;
        sel.value = b.getAttribute('data-v');
        sel.dispatchEvent(new Event('input', { bubbles: true }));
        sel.dispatchEvent(new Event('change', { bubbles: true }));
        draw(sel);
      });
      sel.addEventListener('change', function () { draw(sel); });
      new MutationObserver(function () { draw(sel); }).observe(sel, { childList: true, subtree: true, attributes: true });
    }
    var html = Array.prototype.map.call(sel.options, function (o) {
      var on = o.value === sel.value;
      return '<button type="button" role="radio" aria-checked="' + on + '" data-v="' + o.value.replace(/"/g, '&quot;') + '"'
        + (o.disabled || sel.disabled ? ' disabled' : '') + (on ? ' class="on"' : '') + '>' + o.textContent.replace(/</g, '&lt;') + '</button>';
    }).join('');
    if (seg.innerHTML !== html) seg.innerHTML = html;
  }

  function run() {
    FIELDS.forEach(function (f) {
      var sel = doc.querySelector('.jp-sk-settings select[data-field="' + f + '"]');
      if (sel) draw(sel);
    });
  }
  if (doc.readyState === 'loading') doc.addEventListener('DOMContentLoaded', run); else run();
  root.setInterval(function () { // jpath-settings.js sets values without events after its load; keep pills in step
    FIELDS.forEach(function (f) {
      var sel = doc.querySelector('.jp-sk-settings select[data-field="' + f + '"]');
      if (sel && sel.__skSeg) { var on = sel.__skSeg.querySelector('.on'); if (!on || on.getAttribute('data-v') !== sel.value) draw(sel); }
    });
  }, 400);
})(typeof window !== 'undefined' ? window : null);

/* owner 18/12 "ngắn gọn dễ dùng": one group at a time behind a short tab row, instead of one long column. */
(function (root) {
  'use strict';
  if (!root || !root.document) return;
  var doc = root.document;
  var INIT = (root.location.hash || '').slice(1);
  var LABEL = { goals: 'Lộ trình', target: 'Đích', schedule: 'Nhịp học', skip: 'Bỏ qua tuần', sound: 'Âm thanh', change: 'Quản lý' };
  function groups(box) {
    var out = [];
    Array.prototype.forEach.call(box.children, function (el) {
      var key = el.getAttribute('data-block') || (el.hasAttribute('data-jpath-goals') ? 'goals' : '');
      if (key && LABEL[key] && !el.hidden && el.textContent.trim()) out.push({ key: key, el: el });
    });
    return out;
  }
  function show(box, key) {
    groups(box).forEach(function (g) { g.el.classList.toggle('jp-sk-off', g.key !== key); });
    var bar = box.__skTabs;
    Array.prototype.forEach.call(bar.querySelectorAll('button'), function (b) {
      var on = b.getAttribute('data-k') === key;
      b.setAttribute('aria-selected', on); b.classList.toggle('on', on); b.tabIndex = on ? 0 : -1;
    });
    try { root.history.replaceState(null, '', '#' + key); } catch (e) { /* ignore */ }
  }
  function build() {
    var box = doc.querySelector('.jp-sk-settings .jp-settings__content');
    if (!box || box.hidden) return;
    var gs = groups(box);
    if (gs.length < 2) return;
    var sig = gs.map(function (g) { return g.key; }).join(',');
    if (box.__skSig === sig) return;
    box.__skSig = sig;
    var bar = box.__skTabs;
    if (!bar) {
      bar = doc.createElement('div');
      bar.className = 'jp-sk-tabs';
      bar.setAttribute('role', 'tablist');
      bar.setAttribute('aria-label', 'Nhóm cài đặt');
      box.parentNode.insertBefore(bar, box);
      box.__skTabs = bar;
      bar.addEventListener('click', function (e) { var b = e.target.closest('button[data-k]'); if (b) { box.__skPicked = b.getAttribute('data-k'); show(box, box.__skPicked); } });
      bar.addEventListener('keydown', function (e) {
        if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
        var bs = Array.prototype.slice.call(bar.querySelectorAll('button'));
        var i = bs.indexOf(doc.activeElement); if (i < 0) return;
        var n = bs[(i + (e.key === 'ArrowRight' ? 1 : bs.length - 1)) % bs.length];
        n.focus(); n.click(); e.preventDefault();
      });
    }
    bar.innerHTML = gs.map(function (g) { return '<button type="button" role="tab" data-k="' + g.key + '">' + LABEL[g.key] + '</button>'; }).join('');
    var want = box.__skPicked || INIT;
    show(box, gs.some(function (g) { return g.key === want; }) ? want : gs[0].key);
  }
  function start() {
    build();
    new MutationObserver(function () { build(); }).observe(doc.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['hidden'] });
  }
  if (doc.readyState === 'loading') doc.addEventListener('DOMContentLoaded', start); else start();
})(typeof window !== 'undefined' ? window : null);
