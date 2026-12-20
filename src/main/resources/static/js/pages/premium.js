/* Premium pricing (Free / Plus / Pro), PayOS checkout and billing history. The server decides every payment result. */
(function () {
  'use strict';

  var root = document.getElementById('premiumApp');
  var page = root.dataset.page;
  var API = '/api/premium';
  var POLL_MS = 3000;
  var STATUS = {
    PENDING: ['Đang chờ thanh toán', 'warn'], PAID: ['Đã thanh toán', 'ok'], FAILED: ['Thất bại', 'bad'],
    CANCELLED: ['Đã huỷ', ''], EXPIRED: ['Hết hạn', ''], REFUNDED: ['Đã hoàn tiền', '']
  };
  var TIER_LABEL = { FREE: 'Free', PLUS: 'Plus', PRO: 'Pro' };

  function esc(value) {
    return String(value == null ? '' : value).replace(/&/g, '&amp;').replace(/</g, '&lt;')
      .replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }
  function vnd(amount) { return Number(amount || 0).toLocaleString('vi-VN') + 'đ'; }
  function tierLabel(tier) { return TIER_LABEL[tier] || (tier ? String(tier) : 'Premium'); }
  function date(value, withTime) {
    if (!value) return '—';
    var d = new Date(value);
    return withTime ? d.toLocaleString('vi-VN', { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit', year: 'numeric' })
      : d.toLocaleDateString('vi-VN');
  }
  function minutes(value) { return Number(value).toLocaleString('vi-VN', { maximumFractionDigits: 1 }); }
  function badge(status) {
    var s = STATUS[status] || [status, ''];
    return '<span class="pm-badge jl-badge' + (s[1] ? ' pm-badge--' + s[1] : '') + '">' + esc(s[0]) + '</span>';
  }
  function loggedIn() { return !!(window.JlasAuth && JlasAuth.isLoggedIn()); }

  async function api(method, url, body) {
    var headers = loggedIn() ? JlasAuth.authHeaders() : {};
    headers['Content-Type'] = 'application/json';
    var response = await fetch(url, { method: method, headers: headers, body: body ? JSON.stringify(body) : undefined });
    var data = null;
    try { data = await response.json(); } catch (ignored) { /* empty body */ }
    if (response.status === 401) {
      location.assign('/login?redirect=' + encodeURIComponent(location.pathname));
      throw new Error('Vui lòng đăng nhập.');
    }
    if (!response.ok) {
      var errors = data && data.errors;
      var first = errors && Object.keys(errors).length ? errors[Object.keys(errors)[0]] : null;
      throw new Error(first || (data && data.message) || 'Có lỗi xảy ra, vui lòng thử lại.');
    }
    return data ? data.data : null;
  }

  function fail(message) {
    root.innerHTML = '<div class="pm-card pm-result pm-result--bad"><i class="fa-solid fa-circle-exclamation pm-result__icon" aria-hidden="true"></i>' +
      '<h1>Không tải được trang</h1><p class="pm-muted">' + esc(message) + '</p>' +
      '<div class="pm-actions"><a class="btn btn--secondary" href="/premium">Về bảng giá</a></div></div>';
  }

  // ── Pricing ────────────────────────────────────────────────────────────
  async function pricing() {
    var data = await api('GET', API + '/plans');
    var plans = data.plans || [];
    var current = data.current;
    var currentTier = current && current.premiumActive ? (current.tier || 'PRO') : 'FREE';
    var q = data.aiCall || {};
    var pointsByTier = data.pointsByTier || null;

    var cycles = [];
    plans.forEach(function (p) {
      if (cycles.indexOf(p.durationDays) === -1) cycles.push(p.durationDays);
    });
    cycles.sort(function (a, b) { return a - b; });
    if (!cycles.length) cycles = [30];
    var selectedDays = cycles.indexOf(30) !== -1 ? 30 : cycles[0];

    function findPlan(tier, days) {
      return plans.filter(function (p) {
        return (p.tier || 'PRO') === tier && p.durationDays === days;
      })[0] || plans.filter(function (p) { return (p.tier || 'PRO') === tier; })[0] || null;
    }

    function baseMonthlyPlan(tier) {
      return plans.filter(function (p) {
        return (p.tier || 'PRO') === tier && p.durationDays === 30;
      })[0] || null;
    }

    function cycleLabel(days) {
      if (days === 30) return '1 tháng';
      if (days === 90) return '3 tháng';
      if (days % 30 === 0) return (days / 30) + ' tháng';
      return days + ' ngày';
    }

    function cycleSavingsBadge(days) {
      if (days <= 30) return '';
      var months = Math.max(1, Math.round(days / 30));
      var bestSaved = 0;
      ['PLUS', 'PRO'].forEach(function (tier) {
        var base = baseMonthlyPlan(tier);
        var plan = findPlan(tier, days);
        if (base && plan) {
          var saved = Number(base.price) * months - Number(plan.price);
          if (saved > bestSaved) bestSaved = saved;
        }
      });
      return bestSaved > 0 ? '<span class="pm-save">Tiết kiệm đến ' + vnd(bestSaved) + '</span>' : '';
    }

    // Nạp sẵn báo giá nâng gói cho các gói Pro nếu đang ở bậc Plus để chuyển tab không giật layout.
    var quotesByPlanId = {};
    if (loggedIn() && currentTier === 'PLUS') {
      var proPlans = plans.filter(function (p) { return (p.tier || 'PRO') === 'PRO'; });
      await Promise.all(proPlans.map(function (p) {
        return api('GET', API + '/plans/' + p.id + '/quote')
          .then(function (quote) { if (quote) quotesByPlanId[p.id] = quote; })
          .catch(function () { /* ignore preview quote failure */ });
      }));
    }

    function priceMarkup(plan) {
      var base = baseMonthlyPlan(plan.tier || 'PRO');
      var months = plan.durationDays >= 60 ? Math.max(1, Math.round(plan.durationDays / 30)) : 1;
      var original = base && months > 1 ? Number(base.price) * months : 0;
      var saved = original > Number(plan.price) ? original - Number(plan.price) : 0;
      var perMonth = months > 1 ? Math.round(Number(plan.price) / months) : 0;
      return '<div class="pm-price">' +
        (saved > 0 ? '<s class="pm-price__original">' + vnd(original) + '</s>' : '') +
        '<strong class="jl-num">' + vnd(plan.price) + '</strong><span>/ ' + plan.durationDays + ' ngày</span>' +
        (perMonth > 0 ? '<span class="pm-price__monthly">(≈ ' + vnd(perMonth) + '/tháng)</span>' : '') +
        (saved > 0 ? '<span class="pm-save">Tiết kiệm ' + vnd(saved) + '</span>' : '') +
      '</div>';
    }

    function tierPointsText(tier, durationDays) {
      if (!pointsByTier || pointsByTier[tier] == null) return null;
      var cp = Number(pointsByTier[tier]).toLocaleString('vi-VN');
      if (tier === 'FREE') return cp + ' CP/tháng dùng chung cho mọi tính năng AI';
      var periods = durationDays >= 60 ? Math.max(1, Math.round(durationDays / 30)) : 1;
      return cp + ' CP/tháng dùng chung cho mọi tính năng AI' +
        (periods > 1 ? ' (làm mới mỗi 30 ngày, đủ ' + periods + ' lần)' : '');
    }

    function cta(plan, tier) {
      if (!data.paymentsEnabled) return '<button class="btn btn--primary" type="button" disabled>Thanh toán đang bảo trì</button>';
      if (!loggedIn()) return '<a class="btn btn--primary" href="/login?redirect=%2Fpremium">Đăng nhập để chọn gói</a>';
      if (tier === 'PLUS' && currentTier === 'PRO') {
        return '<button class="btn btn--secondary" type="button" disabled>Đang dùng gói Pro</button>';
      }
      var label;
      if (tier === 'PRO' && currentTier === 'PLUS') label = 'Nâng cấp lên Pro';
      else if (currentTier === tier) label = 'Gia hạn ' + tierLabel(tier);
      else label = 'Chọn gói ' + tierLabel(tier);
      return '<button class="btn btn--primary" type="button" data-buy="' + plan.id + '">' + label + '</button>';
    }

    function plusCard(plusPlan) {
      if (!plusPlan) {
        return '<article class="pm-plan"><h2>Plus</h2><p class="pm-muted">Hiện chưa có gói Plus nào đang bán.</p></article>';
      }
      var cpLine = tierPointsText('PLUS', plusPlan.durationDays) ||
        ('Gọi AI luyện hội thoại ' + minutes(q.premiumDailyMinutes) + ' phút/ngày');
      var statusNote = '';
      if (currentTier === 'PLUS') {
        statusNote = '<p class="pm-note">Gói Plus của bạn có hiệu lực đến ' + date(current.expiresAt) +
          '. Mua thêm sẽ cộng ' + plusPlan.durationDays + ' ngày vào hạn này.</p>';
      } else if (currentTier === 'PRO') {
        statusNote = '<p class="pm-note pm-note--warn">Gói Pro của bạn còn hạn đến ' + date(current.expiresAt) +
          '. Bạn có thể mua Plus sau ngày này.</p>';
      }
      return '<article class="pm-plan' + (currentTier === 'PRO' ? ' pm-plan--locked' : '') + '">' +
        '<div><h2>Plus</h2><p class="pm-plan__desc">Học đầy đủ JLPT N4–N1 và Giao tiếp</p></div>' +
        priceMarkup(plusPlan) +
        '<ul class="pm-features">' +
          '<li><i class="fa-solid fa-check" aria-hidden="true"></i><span>' + esc(cpLine) + '</span></li>' +
          '<li><i class="fa-solid fa-check" aria-hidden="true"></i><span>Mở lộ trình JLPT N4–N1 và lộ trình Giao tiếp</span></li>' +
          '<li><i class="fa-solid fa-check" aria-hidden="true"></i><span>Toàn bộ sách điện tử, đề thi JLPT và Lược đồ Kanji</span></li>' +
          '<li><i class="fa-solid fa-check" aria-hidden="true"></i><span>Thanh toán một lần cho ' + plusPlan.durationDays + ' ngày, không tự gia hạn</span></li>' +
        '</ul>' +
        statusNote +
        '<p class="pm-error" data-error-for="' + plusPlan.id + '" aria-live="assertive"></p>' +
        cta(plusPlan, 'PLUS') +
      '</article>';
    }

    function proCard(proPlan) {
      if (!proPlan) {
        return '<article class="pm-plan pm-plan--featured"><h2>Pro</h2><p class="pm-muted">Hiện chưa có gói Pro nào đang bán.</p></article>';
      }
      var cpLine = tierPointsText('PRO', proPlan.durationDays) ||
        ('Gọi AI luyện hội thoại ' + minutes(q.premiumDailyMinutes) + ' phút/ngày');
      var statusNote = '';
      var prorationBox = '';
      if (currentTier === 'PRO') {
        statusNote = '<p class="pm-note">Gói Pro của bạn có hiệu lực đến ' + date(current.expiresAt) +
          '. Mua thêm sẽ cộng ' + proPlan.durationDays + ' ngày vào hạn này.</p>';
      } else if (currentTier === 'PLUS') {
        var quote = quotesByPlanId[proPlan.id];
        prorationBox = '<div class="pm-proration">' +
          (quote
            ? '<p><strong>Trừ phần Plus còn lại: −' + vnd(quote.prorationAmount) + '</strong></p>' +
              (quote.extraDays > 0 ? '<p>Phần dư quy đổi: <strong>+' + quote.extraDays + ' ngày Pro</strong></p>' : '') +
              '<p>Số tiền thanh toán dự kiến: <strong>' + vnd(quote.finalAmount) + '</strong></p>'
            : '<p><strong>Pro có hiệu lực ngay, trừ phần Plus còn lại vào đơn nâng cấp.</strong></p>') +
          '<p class="pm-note">Lưu ý: Ngày Plus được tặng hoặc mua bằng mã giảm 100% không có giá trị quy đổi.</p>' +
        '</div>';
      }
      return '<article class="pm-plan pm-plan--featured"><span class="pm-plan__tag">Dung lượng tối đa</span>' +
        '<div><h2>Pro</h2><p class="pm-plan__desc">Cùng tính năng với Plus, dung lượng AI gấp đôi</p></div>' +
        priceMarkup(proPlan) +
        '<ul class="pm-features">' +
          '<li><i class="fa-solid fa-check" aria-hidden="true"></i><span>' + esc(cpLine) + '</span></li>' +
          '<li><i class="fa-solid fa-check" aria-hidden="true"></i><span>Mọi tính năng của Plus (JLPT N4–N1, Giao tiếp, sách điện tử, đề thi)</span></li>' +
          '<li><i class="fa-solid fa-check" aria-hidden="true"></i><span>Luyện nói AI Call và giải thích JLPT thoải mái hơn mỗi ngày</span></li>' +
          '<li><i class="fa-solid fa-check" aria-hidden="true"></i><span>Thanh toán một lần cho ' + proPlan.durationDays + ' ngày, không tự gia hạn</span></li>' +
        '</ul>' +
        prorationBox + statusNote +
        '<p class="pm-error" data-error-for="' + proPlan.id + '" aria-live="assertive"></p>' +
        cta(proPlan, 'PRO') +
      '</article>';
    }

    function render() {
      var plusPlan = findPlan('PLUS', selectedDays);
      var proPlan = findPlan('PRO', selectedDays);
      var freeCpLine = tierPointsText('FREE', 30) ||
        ('Gọi AI luyện hội thoại ' + minutes(q.freeDailyMinutes) + ' phút/ngày, tối đa ' + minutes(q.freeMonthlyMinutes) + ' phút/tháng');

      root.innerHTML =
        '<header class="pm-hero"><h1>Chọn gói học phù hợp</h1>' +
          '<p>Plus và Pro có cùng tính năng (lộ trình N4–N1, Giao tiếp, sách điện tử, đề thi), chỉ khác hạn mức CP AI hằng tháng.</p>' +
          (cycles.length > 1 ? '<div class="pm-toggle" role="group" aria-label="Chu kỳ thanh toán">' +
            cycles.map(function (days) {
              return '<button type="button" data-cycle="' + days + '" aria-pressed="' + (selectedDays === days) + '">' +
                esc(cycleLabel(days)) + cycleSavingsBadge(days) + '</button>';
            }).join('') + '</div>' : '') +
        '</header>' +
        '<div class="pm-plans">' +
          '<article class="pm-plan">' +
            '<div><h2>Free</h2><p class="pm-plan__desc">Làm quen và học nền tảng N5</p></div>' +
            '<div class="pm-price"><strong>0đ</strong><span>/ tháng</span></div>' +
            '<ul class="pm-features">' +
              '<li><i class="fa-solid fa-check" aria-hidden="true"></i><span>' + esc(freeCpLine) + '</span></li>' +
              '<li><i class="fa-solid fa-check" aria-hidden="true"></i><span>Lộ trình JLPT N5, Smart Test và từ điển</span></li>' +
              '<li><i class="fa-solid fa-check" aria-hidden="true"></i><span>Flashcard, mini-game và Cộng đồng</span></li>' +
            '</ul>' +
            (current && !current.premiumActive ? '<button class="btn btn--secondary" type="button" disabled>Gói hiện tại của bạn</button>' : '') +
          '</article>' +
          plusCard(plusPlan) +
          proCard(proPlan) +
        '</div>' +
        '<section class="pm-faq" aria-label="Câu hỏi thường gặp"><h2>Câu hỏi thường gặp</h2>' +
          '<details><summary>Plus và Pro khác nhau ở đâu?</summary><p>Cả hai gói mở cùng toàn bộ tính năng trả phí (lộ trình N4–N1, Giao tiếp, sách điện tử, đề thi JLPT). ' +
            'Plus có ' + (pointsByTier ? Number(pointsByTier.PLUS).toLocaleString('vi-VN') : '800') + ' CP/tháng, ' +
            'Pro có ' + (pointsByTier ? Number(pointsByTier.PRO).toLocaleString('vi-VN') : '1.640') + ' CP/tháng. ' +
            'Gói 3 tháng được làm mới đủ hạn mức mỗi 30 ngày (3 kỳ).</p></details>' +
          '<details><summary>Đang dùng Plus muốn nâng lên Pro thì sao?</summary><p>Pro có hiệu lực ngay khi thanh toán. Giá trị những ngày Plus đã trả tiền còn lại được trừ vào đơn Pro ' +
            '(nếu dư sẽ đổi thành ngày Pro cộng thêm). Ngày Plus được tặng miễn phí không được quy đổi thành tiền.</p></details>' +
          '<details><summary>Thanh toán bằng cách nào và có tự gia hạn không?</summary><p>Quét mã QR bằng ứng dụng ngân hàng bất kỳ (qua cổng PayOS). Không tự động gia hạn; hết hạn hoặc mua thêm cùng bậc sẽ cộng nối vào hạn hiện tại.</p></details>' +
        '</section>' +
        (loggedIn() ? '<p class="pm-note" style="text-align:center;margin-top:20px"><a href="/premium/billing">Xem gói của bạn và lịch sử thanh toán</a></p>' : '');
    }

    root.addEventListener('click', async function (event) {
      var toggle = event.target.closest('[data-cycle]');
      if (toggle) { selectedDays = Number(toggle.dataset.cycle); render(); return; }
      var buy = event.target.closest('[data-buy]');
      if (!buy) return;
      var planId = Number(buy.dataset.buy);
      var originalText = buy.textContent;
      var errorEl = root.querySelector('[data-error-for="' + planId + '"]') || root.querySelector('[data-error]');
      if (errorEl) errorEl.textContent = '';
      buy.disabled = true;
      buy.textContent = 'Đang tạo đơn…';
      try {
        var order = await api('POST', API + '/checkout', { planId: planId, couponCode: null });
        location.assign('/premium/checkout/' + order.orderCode);
      } catch (e) {
        if (errorEl) errorEl.textContent = e.message;
        buy.disabled = false;
        buy.textContent = originalText;
      }
    });
    render();
  }

  // ── Checkout ───────────────────────────────────────────────────────────
  async function checkout() {
    var code = root.dataset.order;
    var timer = null;
    var countdown = null;
    var qrRendered = false;
    var busy = false;

    // PayOS sends the buyer back with ?cancel=1 after cancelling there: confirm it with the server.
    var order = new URLSearchParams(location.search).get('cancel') === '1'
      ? await api('POST', API + '/orders/' + code + '/cancel') : await api('GET', API + '/orders/' + code);

    function summary(o) {
      var hasDiscount = Number(o.discountAmount) > 0;
      var hasProration = Number(o.prorationAmount) > 0;
      var hasExtraDays = Number(o.prorationExtraDays) > 0;
      var pkgLabel = o.productType === 'CREDIT' ? 'CP' : tierLabel(o.tier);
      return '<section class="pm-card"><h2>Đơn hàng</h2><dl class="pm-summary">' +
        '<div><dt>Gói</dt><dd>' + esc(pkgLabel) + ' · ' + esc(o.planName) + '</dd></div>' +
        (o.productType === 'CREDIT' ? '<div><dt>Số CP</dt><dd>' + o.creditAmount + ' CP</dd></div>'
          : '<div><dt>Thời hạn</dt><dd>' + o.durationDays + ' ngày</dd></div>') +
        '<div><dt>Mã đơn</dt><dd>' + esc(o.orderCode) + '</dd></div>' +
        '<div><dt>Trạng thái</dt><dd>' + badge(o.status) + '</dd></div>' +
        (hasDiscount || hasProration ? '<div><dt>Giá gốc</dt><dd>' + vnd(o.originalAmount) + '</dd></div>' : '') +
        (hasDiscount ? '<div><dt>Giảm giá ' + esc(o.couponCode) + '</dt><dd>−' + vnd(o.discountAmount) + '</dd></div>' : '') +
        (hasProration ? '<div><dt>Trừ phần Plus còn lại</dt><dd>−' + vnd(o.prorationAmount) + '</dd></div>' : '') +
        (hasExtraDays ? '<div><dt>Ngày Pro cộng thêm</dt><dd>+' + o.prorationExtraDays + ' ngày</dd></div>' : '') +
        '<div class="pm-total"><dt>Tổng thanh toán</dt><dd>' + vnd(o.amount) + '</dd></div>' +
      '</dl>' +
      (hasProration ? '<p class="pm-note" style="margin-top:12px">Ngày Plus được tặng miễn phí hoặc mua bằng mã giảm 100% có giá trị quy đổi 0đ.</p>' : '') +
      '</section>';
    }

    function remaining(o) {
      var ms = new Date(o.expiresAt).getTime() - Date.now();
      if (ms <= 0) return 'Link đã hết hạn';
      var m = Math.floor(ms / 60000), s = Math.floor(ms % 60000 / 1000);
      return 'Link hết hạn sau ' + m + ':' + (s < 10 ? '0' : '') + s;
    }

    function render(o, resultError) {
      if (o.status === 'PAID') {
        stop();
        var activeLabel = tierLabel(o.tier);
        root.innerHTML = '<div class="pm-card pm-result pm-result--ok"><i class="fa-solid fa-circle-check pm-result__icon" aria-hidden="true"></i>' +
          '<h1>Thanh toán thành công</h1><p>' + (o.productType === 'CREDIT'
            ? 'Đã cộng <strong>' + o.creditAmount + ' CP</strong> vào tài khoản.'
            : 'Gói <strong>' + esc(activeLabel) + '</strong> của bạn có hiệu lực đến <strong>' + date(o.premiumUntil, true) + '</strong>.') + '</p>' +
          (Number(o.prorationExtraDays) > 0 ? '<p class="pm-muted">Đã cộng thêm +' + o.prorationExtraDays + ' ngày Pro từ phần Plus còn lại.</p>' : '') +
          '<div class="pm-actions"><a class="btn btn--primary" href="/ai-call">Bắt đầu luyện hội thoại AI</a>' +
          '<a class="btn btn--secondary" href="/premium/billing">Xem lịch sử thanh toán</a></div></div>';
        if (window.JlasAuth && JlasAuth.refreshUser) JlasAuth.refreshUser();
        return;
      }
      if (o.status !== 'PENDING') {
        stop();
        var text = { CANCELLED: 'Đơn đã được huỷ, bạn chưa bị trừ tiền.', EXPIRED: 'Link thanh toán đã hết hạn, bạn chưa bị trừ tiền.',
          FAILED: 'Giao dịch không thành công. Nếu tài khoản đã bị trừ tiền, hãy liên hệ hỗ trợ kèm mã đơn ' + o.orderCode + '.' };
        root.innerHTML = '<div class="pm-checkout">' + summary(o) +
          '<section class="pm-card pm-result pm-result--bad"><i class="fa-solid fa-circle-xmark pm-result__icon" aria-hidden="true"></i>' +
          '<h1>' + esc((STATUS[o.status] || [o.status])[0]) + '</h1><p class="pm-muted">' + esc(text[o.status] || '') + '</p>' +
          (resultError ? '<p class="pm-error">' + esc(resultError) + '</p>' : '') +
          '<div class="pm-actions"><a class="btn btn--primary" href="' + (o.productType === 'CREDIT' ? '/credits' : '/premium') + '">Chọn lại gói</a></div></section></div>';
        return;
      }
      if (!qrRendered) {
        root.innerHTML = '<div class="pm-checkout">' + '<div data-summary>' + summary(o) + '</div>' +
          '<section class="pm-card pm-pay"><h2>Quét mã để thanh toán</h2>' +
            '<div class="pm-qr" data-qr aria-label="Mã QR thanh toán"></div>' +
            '<p class="pm-muted">Mở ứng dụng ngân hàng, quét mã và giữ nguyên số tiền, nội dung chuyển khoản.</p>' +
            '<p><span class="pm-status"><i class="fa-solid fa-circle-notch fa-spin" aria-hidden="true"></i> Đang chờ xác nhận thanh toán</span></p>' +
            '<p class="pm-muted" data-countdown></p>' +
            (!Number(o.discountAmount) ? '<div class="pm-coupon"><label for="checkoutCoupon">Mã giảm giá</label>' +
              '<div class="pm-coupon__controls"><input id="checkoutCoupon" class="input" data-coupon maxlength="40" autocomplete="off">' +
              '<button class="btn btn--secondary" type="button" data-apply-coupon>Áp dụng</button></div></div>' : '') +
            '<div class="pm-actions">' +
              '<button class="btn btn--secondary" type="button" data-cancel>Huỷ đơn</button></div>' +
            '<p class="pm-error" data-error aria-live="assertive"></p>' +
          '</section></div>';
        var box = root.querySelector('[data-qr]');
        try {
          if (!window.QRCode || !o.qrCode) throw new Error('QR unavailable');
          new window.QRCode(box, { text: o.qrCode, width: 232, height: 232, correctLevel: window.QRCode.CorrectLevel.M });
        } catch (ignored) {
          box.outerHTML = '<p class="pm-muted">Không hiển thị được mã QR.' +
            (o.checkoutUrl ? ' <a href="' + esc(o.checkoutUrl) + '" target="_blank" rel="noopener">Mở trang thanh toán PayOS</a>.' : '') + '</p>';
        }
        qrRendered = true;
      } else {
        root.querySelector('[data-summary]').innerHTML = summary(o);
      }
      var cd = root.querySelector('[data-countdown]');
      clearInterval(countdown);
      countdown = setInterval(function () { cd.textContent = remaining(o); }, 1000);
      cd.textContent = remaining(o);
    }

    function stop() { clearTimeout(timer); clearInterval(countdown); }

    async function poll() {
      try {
        order = await api('GET', API + '/orders/' + code);
        if (busy) return;
        render(order);
      } catch (e) { /* transient: keep polling */ }
      if (order.status === 'PENDING') timer = setTimeout(poll, POLL_MS);
    }

    root.addEventListener('click', async function (event) {
      var apply = event.target.closest('[data-apply-coupon]');
      if (apply) {
        if (busy) return;
        var coupon = root.querySelector('[data-coupon]');
        var error = root.querySelector('[data-error]');
        var couponCode = coupon.value.trim();
        error.textContent = '';
        if (!couponCode) { error.textContent = 'Vui lòng nhập mã giảm giá.'; coupon.focus(); return; }
        busy = true;
        apply.disabled = true;
        coupon.disabled = true;
        apply.textContent = 'Đang áp dụng…';
        try {
          stop();
          order = await api('POST', API + '/orders/' + code + '/coupon', { code: couponCode });
          if (String(order.orderCode) !== String(code)) {
            location.replace('/premium/checkout/' + order.orderCode);
            return;
          }
          qrRendered = false;
          render(order);
          if (order.status === 'PENDING') timer = setTimeout(poll, POLL_MS);
        } catch (e) {
          try {
            order = await api('GET', API + '/orders/' + code);
          } catch (ignored) { /* Keep the existing checkout visible if status cannot be fetched. */ }
          if (order.status !== 'PENDING') {
            render(order, e.message);
          } else {
            error.textContent = e.message;
            coupon.disabled = false;
            apply.disabled = false;
            apply.textContent = 'Áp dụng';
            timer = setTimeout(poll, POLL_MS);
          }
        } finally { busy = false; }
        return;
      }
      var cancel = event.target.closest('[data-cancel]');
      if (!cancel) return;
      if (busy) return;
      if (!confirm('Huỷ đơn thanh toán này?')) return;
      cancel.disabled = true;
      try {
        stop();
        order = await api('POST', API + '/orders/' + code + '/cancel');
        render(order);
        if (order.status === 'PENDING') timer = setTimeout(poll, POLL_MS);
      } catch (e) {
        root.querySelector('[data-error]').textContent = e.message;
        cancel.disabled = false;
        timer = setTimeout(poll, POLL_MS);
      }
    });
    render(order);
    if (order.status === 'PENDING') timer = setTimeout(poll, POLL_MS);
  }

  // ── Billing ────────────────────────────────────────────────────────────
  async function billing() {
    var data = await Promise.all([api('GET', API + '/plans'), api('GET', API + '/orders')]);
    var current = data[0].current;
    var orders = data[1];
    root.innerHTML = '<div class="pm-stack">' +
      '<header class="pm-hero" style="text-align:left;margin:0"><h1>Gói &amp; thanh toán</h1></header>' +
      '<section class="pm-card pm-current">' +
        (current && current.premiumActive
          ? '<div><h2 style="margin:0 0 6px">' + esc(tierLabel(current.tier)) + ' · ' + esc(current.planName) + '</h2><p class="pm-muted" style="margin:0">Có hiệu lực đến ' +
            date(current.expiresAt, true) + '. Không tự gia hạn.</p></div><a class="btn btn--primary" href="/premium">' +
            (current.tier === 'PLUS' ? 'Gia hạn / Nâng cấp Pro' : 'Gia hạn thêm') + '</a>'
          : '<div><h2 style="margin:0 0 6px">Free (Miễn phí)</h2><p class="pm-muted" style="margin:0">Nâng cấp Plus hoặc Pro để mở toàn bộ lộ trình và thêm CP AI hằng tháng.</p></div>' +
            '<a class="btn btn--primary" href="/premium">Nâng cấp Plus / Pro</a>') +
      '</section>' +
      '<p><a class="btn btn--secondary" href="/credits">Mua thêm CP</a></p>' +
      '<section class="pm-card"><h2>Lịch sử thanh toán</h2>' +
        (orders.length ? '<div class="pm-table-wrap"><table class="pm-table"><thead><tr><th scope="col">Ngày</th><th scope="col">Gói</th>' +
          '<th scope="col">Số tiền</th><th scope="col">Trạng thái</th><th scope="col">Hạn gói</th><th scope="col">Mã đơn</th></tr></thead><tbody>' +
          orders.map(function (o) {
            var pkgText = (o.productType === 'CREDIT' ? '' : tierLabel(o.tier) + ' · ') + esc(o.planName) + ' · ' +
              (o.productType === 'CREDIT' ? o.creditAmount + ' CP' : o.durationDays + ' ngày');
            var extras = [];
            if (Number(o.discountAmount)) extras.push('Giảm ' + vnd(o.discountAmount) + ' (' + esc(o.couponCode) + ')');
            if (Number(o.prorationAmount)) extras.push('Trừ Plus: −' + vnd(o.prorationAmount));
            if (Number(o.prorationExtraDays)) extras.push('+' + o.prorationExtraDays + ' ngày Pro');
            return '<tr><td>' + date(o.createdAt, true) + '</td><td>' + pkgText + '</td>' +
              '<td>' + vnd(o.amount) + (extras.length ? '<small class="pm-table-sub">' + extras.join(' · ') + '</small>' : '') + '</td><td>' + badge(o.status) +
              (o.status === 'PENDING' ? '<br><a class="pm-table-link" href="/premium/checkout/' + o.orderCode + '">Tiếp tục thanh toán</a>' : '') + '</td>' +
              '<td>' + (o.premiumUntil ? date(o.premiumUntil, true) : '—') + '</td><td class="pm-table-code">' + esc(o.orderCode) + '</td></tr>';
          }).join('') + '</tbody></table></div>'
          : '<p class="pm-muted">Bạn chưa có giao dịch nào.</p>') +
      '</section></div>';
  }

  var CP_PACK_TIERS = [
    [500000, 'cp-pack-6.webp'],
    [200000, 'cp-pack-5.webp'],
    [100000, 'cp-pack-4.webp'],
    [50000,  'cp-pack-3.webp'],
    [20000,  'cp-pack-2.webp'],
    [10000,  'cp-pack-1.webp']
  ];
  function creditPackImage(price) {
    var amount = Number(price) || 0;
    for (var i = 0; i < CP_PACK_TIERS.length; i++) {
      if (amount >= CP_PACK_TIERS[i][0]) return '/images/credits/' + CP_PACK_TIERS[i][1];
    }
    return '/images/credits/cp-pack-1.webp';
  }
  function creditPrice(amount) { return Number(amount || 0).toLocaleString('vi-VN') + ' đ'; }

  async function credits() {
    var data = await api('GET', '/api/credits/packages');
    root.innerHTML = '<header class="pm-credits-head"><div class="pm-credits-head__title"><h1 data-cp-plain>Mua CP</h1>' +
      '<p class="pm-credits-tagline">1.000 đ = 10 CP · gói lớn được tặng thêm</p></div>' +
      '<span class="pm-credits-balance" data-cp-plain><span class="pm-credits-coin" aria-hidden="true"></span>' +
      (data.balance == null ? 'Đăng nhập để xem số dư' : '<strong>' + Number(data.balance).toLocaleString('vi-VN') + '</strong> CP') + '</span></header>' +
      '<div class="pm-credits-grid">' + (data.packages || []).map(function (p) {
        var creditAmount = Number(p.creditAmount) || 0;
        var price = Number(p.price) || 0;
        var bonus = creditAmount - Math.round(price / 100);
        var hasBonus = bonus > 0;
        var baseCp = creditAmount - bonus;
        var popular = price === 100000;
        var amountText = creditAmount.toLocaleString('vi-VN');
        var priceLabel = creditPrice(price);
        return '<article class="pm-credits-card">' +
          '<div class="pm-credits-card__art">' +
            (popular ? '<span class="pm-credits-popular">Phổ biến</span>' : '') +
            '<img class="pm-credits-card__img" src="' + creditPackImage(price) + '" alt="" width="640" height="640" loading="lazy">' +
            (hasBonus ? '<div class="pm-credits-bonus" data-cp-plain><span class="pm-credits-bonus__label">Tặng thêm</span><span class="pm-credits-bonus__value">+' + bonus.toLocaleString('vi-VN') + '</span></div>' : '') +
          '</div>' +
          '<div class="pm-credits-card__body"><h2 data-cp-plain>' + amountText + ' CP</h2>' +
          (hasBonus ? '<p class="pm-credits-sub" data-cp-plain>' + baseCp.toLocaleString('vi-VN') + ' + ' + bonus.toLocaleString('vi-VN') + ' tặng thêm</p>' : '') +
          '<div class="pm-credits-card__foot">' +
          (data.paymentsEnabled
            ? '<button type="button" class="btn btn--primary" data-buy-credit="' + p.id + '" aria-label="Mua gói ' + amountText + ' CP với giá ' + priceLabel + '">' + priceLabel + '</button>'
            : '<button type="button" class="btn btn--primary" disabled>Thanh toán đang bảo trì</button>') +
          '<p class="pm-error" data-error-for="' + p.id + '" aria-live="assertive"></p></div></div></article>';
      }).join('') + '</div><p class="pm-credits-history"><a href="/premium/billing">Lịch sử mua CP và thanh toán</a></p>';
    root.addEventListener('click', async function (event) {
      var button = event.target.closest('[data-buy-credit]');
      if (!button || button.disabled) return;
      var id = Number(button.dataset.buyCredit);
      var error = root.querySelector('[data-error-for="' + id + '"]');
      if (error) error.textContent = '';
      var originalHtml = button.innerHTML;
      try {
        button.disabled = true;
        button.innerHTML = '<i class="fa-solid fa-circle-notch fa-spin" aria-hidden="true"></i><span>Đang tạo đơn…</span>';
        var order = await api('POST', '/api/credits/checkout', { packageId: id, couponCode: null });
        location.assign('/premium/checkout/' + order.orderCode);
      } catch (e) {
        if (error) error.textContent = e.message;
        button.innerHTML = originalHtml;
        button.disabled = false;
      }
    });
  }

  var run = { pricing: pricing, credits: credits, checkout: checkout, billing: billing }[page];
  if (run) run().catch(function (e) { fail(e.message); });
})();
