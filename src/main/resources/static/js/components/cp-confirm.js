/*
 * Popup báo trước số CP sẽ trừ (kế hoạch Pro/CP, mục 2 "Báo giá trước"): tốn bao nhiêu CP, số dư trước và
 * sau khi trừ; thiếu CP thì hiện số còn thiếu kèm nút nạp CP. Một popup dùng chung cho mọi chỗ trừ CP.
 *
 * JlasCpConfirm.open({ title, message, cost, balance, confirmLabel, option }) → Promise<{ confirmed, option }>
 * option (tuỳ chọn): một ô đánh dấu, ví dụ "Không hỏi lại hôm nay".
 */
(function (root, factory) {
  'use strict';
  var api = factory();
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JlasCpConfirm = api;
})(typeof window !== 'undefined' ? window : null, function () {
  'use strict';

  var TOP_UP_URL = '/credits';
  var UPGRADE_URL = '/premium';

  function escapeHtml(value) {
    return String(value == null ? '' : value).replace(/&/g, '&amp;').replace(/</g, '&lt;')
      .replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#039;');
  }

  /** The numbers the popup shows; {@code shortBy} is how many CP are missing (0 when the balance covers it). */
  function summary(cost, balance) {
    var price = Math.max(0, Number(cost) || 0);
    var have = Math.max(0, Number(balance) || 0);
    return { cost: price, balance: have, after: have - price, shortBy: Math.max(0, price - have) };
  }

  function markup(options) {
    if (options.allowance) return allowanceMarkup(options);
    var numbers = summary(options.cost, options.balance);
    var enough = numbers.shortBy === 0;
    var rows = '<div><dt>Tốn</dt><dd>' + numbers.cost + ' CP</dd></div>' +
      '<div><dt>Số dư</dt><dd>' + numbers.balance + ' CP' +
      (enough ? ' → <strong>' + numbers.after + ' CP</strong>' : '') + '</dd></div>';
    var option = options.option && enough
      ? '<label class="cp-confirm__option"><input type="checkbox" data-cp-option><span>' + escapeHtml(options.option) + '</span></label>' : '';
    var primary = enough
      ? '<button type="button" class="cp-confirm__primary" data-cp-ok>' + escapeHtml(options.confirmLabel || ('Dùng ' + numbers.cost + ' CP')) + '</button>'
      : '<a class="cp-confirm__primary" href="' + TOP_UP_URL + '">Nạp CP</a>';
    return '<div class="cp-confirm__dialog" role="dialog" aria-modal="true" aria-labelledby="cpConfirmTitle">' +
      '<h2 id="cpConfirmTitle">' + escapeHtml(options.title || 'Xác nhận dùng CP') + '</h2>' +
      (options.message ? '<p>' + escapeHtml(options.message) + '</p>' : '') +
      '<dl class="cp-confirm__summary">' + rows + '</dl>' +
      (enough ? '' : '<p class="cp-confirm__short">Bạn còn thiếu <strong>' + numbers.shortBy + ' CP</strong>.</p>') +
      option +
      '<div class="cp-confirm__actions"><button type="button" data-cp-cancel>Huỷ</button>' +
      '<a href="' + UPGRADE_URL + '">Nâng cấp gói Cao cấp</a>' + primary + '</div></div>';
  }

  function allowanceMarkup(options) {
    var data = options.allowance;
    var numbers = summary(data.cpNeeded, data.creditBalance);
    var short = Math.max(numbers.shortBy, Number(data.cpShort) || 0);
    var left = data.lowerThanOne ? 'Bạn còn dưới 1%. ' : data.percentLeft > 0 ? 'Bạn còn ' + Number(data.percentLeft) + '%. ' : '';
    var balance = numbers.balance + ' CP' + (!short ? ' → ' + numbers.after + ' CP' : '');
    var cap = data.earnedCapReached ? '<p>CP học được đã đổi đủ cho kỳ này, cần CP nạp.</p>' : '';
    var option = !short && options.option
      ? '<label class="cp-confirm__option"><input type="checkbox" data-cp-option><span>' + escapeHtml(options.option) + '</span></label>' : '';
    var action = short
      ? '<a class="cp-confirm__primary" href="' + TOP_UP_URL + '">Nạp CP</a>'
      : '<button type="button" class="cp-confirm__primary" data-cp-ok>Dùng ' + numbers.cost + ' CP</button>';
    return '<div class="cp-confirm__dialog" role="dialog" aria-modal="true" aria-labelledby="cpConfirmTitle">' +
      '<h2 id="cpConfirmTitle">' + escapeHtml(options.title || 'Dung lượng AI không đủ') + '</h2>' +
      '<p>' + left + 'Cần thêm <strong>' + numbers.cost + ' CP</strong>' +
      (options.verb ? ' để ' + escapeHtml(options.verb) : '') + '. Số dư: ' + balance + '.</p>' +
      (short ? '<p class="cp-confirm__short">Bạn còn thiếu <strong>' + short + ' CP</strong>.</p>' : '') +
      cap + option + '<div class="cp-confirm__actions"><button type="button" data-cp-cancel>Để sau</button>' +
      (short && !data.pro ? '<a href="' + UPGRADE_URL + '">Nâng cấp gói Cao cấp</a>' : '') + action + '</div></div>';
  }

  function open(options) {
    return new Promise(function (resolve) {
      var overlay = document.createElement('div');
      overlay.className = 'cp-confirm';
      overlay.innerHTML = markup(options || {});
      (document.fullscreenElement || document.body).appendChild(overlay);
      var previous = document.activeElement;
      function finish(confirmed) {
        var box = overlay.querySelector('[data-cp-option]');
        document.removeEventListener('keydown', onKey, true);
        overlay.remove();
        if (previous && typeof previous.focus === 'function') previous.focus({ preventScroll: true });
        resolve({ confirmed: confirmed, option: !!(box && box.checked) });
      }
      function onKey(event) {
        if (event.key === 'Escape') {
          if (options && options.allowance) {
            event.preventDefault();
            event.stopImmediatePropagation();
          }
          finish(false);
        } else if (event.key === 'Tab') {
          var controls = Array.from(overlay.querySelectorAll('button, a[href], input'));
          var first = controls[0], last = controls[controls.length - 1];
          if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last.focus(); }
          else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus(); }
        }
      }
      overlay.addEventListener('click', function (event) {
        if (event.target === overlay || event.target.closest('[data-cp-cancel]')) finish(false);
        else if (event.target.closest('[data-cp-ok]')) finish(true);
      });
      document.addEventListener('keydown', onKey, true);
      var focus = overlay.querySelector('[data-cp-ok]') || overlay.querySelector('[data-cp-cancel]');
      if (focus) focus.focus();
    });
  }

  function isAllowance(result) {
    return result.res.status === 402 && result.data.code === 'AI_ALLOWANCE_EXCEEDED' && !!result.data.data;
  }

  async function retryAllowance(result, send, presentation) {
    var auto = typeof window !== 'undefined' ? window.JlasCpAutoPay : null;
    var key = 'aiAllowance';
    var attemptedAuto = false;
    if (auto) await auto.sync();
    while (isAllowance(result)) {
      var quote = result.data.data;
      if (!attemptedAuto && !quote.cpShort && auto && auto.covers(key, quote.cpNeeded)) {
        attemptedAuto = true;
        result = await send(quote.cpNeeded, true);
      } else {
        var choice = await open(Object.assign({}, presentation, {
          allowance: quote,
          option: auto && !auto.capReached(key, quote.cpNeeded) && quote.cpNeeded <= auto.DAILY_CAP
            ? 'Không hỏi lại hôm nay (tự dùng tối đa ' + auto.DAILY_CAP + ' CP/ngày)' : ''
        }));
        if (!choice.confirmed) return null;
        if (auto && choice.option && !auto.state(key).on) await auto.enable(key, quote.cpNeeded);
        result = await send(quote.cpNeeded, false);
      }
    }
    if (auto && result.res.ok && result.data.creditCharged > 0) auto.add(key, result.data.creditCharged);
    return result;
  }

  return { summary: summary, markup: markup, open: open, isAllowance: isAllowance, retryAllowance: retryAllowance };
});
