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
