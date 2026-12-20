(function () {
  'use strict';

  if (typeof JlasAuth === 'undefined' || !document.getElementById('panel-overview')) return;

  function showAlert(element, message, type) {
    if (!element) return;
    element.hidden = !message;
    if (!message) return;
    if (window.JlasUI && typeof JlasUI.showAlert === 'function') {
      JlasUI.showAlert(element, message, type || 'error');
    } else {
      element.textContent = message;
    }
  }

  async function api(path, options) {
    var config = options || {};
    config.headers = Object.assign({}, JlasAuth.authHeaders(), config.headers || {});
    var response = await fetch(path, config);
    var payload = await response.json().catch(function () { return {}; });
    if (!response.ok || payload.success === false) {
      throw new Error(payload.message || 'Không thể xử lý yêu cầu.');
    }
    return payload.data;
  }

  function setText(id, value) {
    var element = document.getElementById(id);
    if (element) element.textContent = value;
  }

  function formatDate(value) {
    if (!value) return '—';
    try { return new Date(value).toLocaleString('vi-VN'); } catch (error) { return value; }
  }

  function formatMoney(amount, currency) {
    try {
      return new Intl.NumberFormat('vi-VN', {
        style: 'currency', currency: currency || 'VND', maximumFractionDigits: 0
      }).format(Number(amount || 0));
    } catch (error) {
      return Number(amount || 0).toLocaleString('vi-VN') + ' ' + (currency || 'VND');
    }
  }

  function empty(message) {
    var element = document.createElement('p');
    element.className = 'profile-empty';
    element.textContent = message;
    return element;
  }

  function renderPayments(payments) {
    var list = document.getElementById('paymentHistoryList');
    if (!list) return;
    list.replaceChildren();
    if (!payments || !payments.length) {
      list.appendChild(empty('Bạn chưa có giao dịch thanh toán.'));
      return;
    }
    payments.forEach(function (payment) {
      var row = document.createElement('div');
      row.className = 'profile-ledger__row profile-ledger__row--payment';
      var body = document.createElement('div');
      var title = document.createElement('strong');
      title.textContent = payment.planName;
      var meta = document.createElement('span');
      meta.textContent = payment.provider + ' · ' + formatDate(payment.paidAt || payment.createdAt);
      body.append(title, meta);
      var side = document.createElement('div');
      side.className = 'profile-ledger__side';
      var amount = document.createElement('b');
      amount.textContent = formatMoney(payment.amount, payment.currency);
      var status = document.createElement('span');
      status.className = 'profile-payment-status profile-payment-status--' + String(payment.status).toLowerCase();
      status.textContent = paymentStatus(payment.status);
      side.append(amount, status);
      row.append(body, side);
      list.appendChild(row);
    });
  }

  function paymentStatus(status) {
    return ({ PAID: 'Thành công', PENDING: 'Đang xử lý', FAILED: 'Thất bại',
      CANCELLED: 'Đã hủy', REFUNDED: 'Đã hoàn tiền' })[status] || status;
  }

  var loginHistoryEntries = [];
  var visibleLoginHistory = 6;

  async function loadPlanSummary() {
    var errorBox = document.getElementById('premiumSummaryAlert');
    try {
      var dashboard = await api('/api/profile/dashboard');
      renderPayments(dashboard.payments);
      var plan = dashboard.plan;
      var active = plan.status === 'ACTIVE';
      var tierName = plan.tier === 'PLUS' ? 'Plus' : plan.tier === 'PRO' ? 'Pro' : null;
      setText('premiumPlanName', active && tierName ? tierName + ' · ' + plan.name : plan.name);
      setText('premiumStatus', active ? 'Đang sử dụng' : plan.status === 'EXPIRED' ? 'Đã hết hạn' : 'Miễn phí');
      setText('premiumExpires', formatDate(plan.expiresAt));
      setText('premiumPlanAction', active ? (plan.tier === 'PLUS' ? 'Gia hạn / Nâng cấp Pro' : 'Gia hạn gói') : 'Nâng cấp gói Plus / Pro');
    } catch (error) {
      showAlert(errorBox, error.message, 'error');
    }
  }

  function loginDeviceIcon(device) {
    var value = String(device || '').toLowerCase();
    if (value.includes('android') || value.includes('iphone') || value.includes('ipad')) return 'fa-mobile-screen-button';
    return 'fa-desktop';
  }

  function renderLoginHistory(entries) {
    var list = document.getElementById('loginHistoryList');
    var more = document.getElementById('loginHistoryMore');
    if (!list) return;
    list.replaceChildren();
    if (!entries || !entries.length) {
      list.appendChild(empty('Chưa có dữ liệu lịch sử đăng nhập để hiển thị.'));
      if (more) more.hidden = true;
      return;
    }
    entries.slice(0, visibleLoginHistory).forEach(function (entry, index) {
      var row = document.createElement('article');
      row.className = 'login-history-item' + (entry.active ? ' is-active' : '');
      var icon = document.createElement('span');
      icon.className = 'login-history-item__icon';
      icon.setAttribute('aria-hidden', 'true');
      icon.innerHTML = '<i class="fa-solid ' + loginDeviceIcon(entry.device) + '"></i>';

      var body = document.createElement('div');
      body.className = 'login-history-item__body';
      var title = document.createElement('strong');
      title.textContent = entry.device || 'Thiết bị chưa xác định';
      var meta = document.createElement('span');
      meta.textContent = [entry.ipAddress, formatDate(entry.signedInAt)].filter(Boolean).join(' · ');
      body.append(title, meta);

      var status = document.createElement('span');
      status.className = 'status-pill ' + (entry.active ? 'status-pill--ok' : 'status-pill--muted');
      status.textContent = entry.active ? 'Phiên còn hiệu lực' : 'Đã kết thúc';
      if (index === 0) status.title = 'Lần đăng nhập gần nhất';
      row.append(icon, body, status);
      list.appendChild(row);
    });
    if (more) {
      var remaining = entries.length - visibleLoginHistory;
      more.hidden = remaining <= 0;
      more.textContent = remaining > 0 ? 'Xem thêm ' + remaining + ' lần đăng nhập' : '';
    }
  }

  async function loadLoginHistory() {
    var loading = document.getElementById('loginHistoryLoading');
    var alertBox = document.getElementById('loginHistoryAlert');
    if (!loading && !alertBox) return;
    try {
      loginHistoryEntries = await api('/api/auth/login-history');
      visibleLoginHistory = 6;
      renderLoginHistory(loginHistoryEntries);
    } catch (error) {
      showAlert(alertBox, error.message, 'error');
    } finally {
      if (loading) loading.hidden = true;
    }
  }

  var loginHistoryMore = document.getElementById('loginHistoryMore');
  if (loginHistoryMore) loginHistoryMore.addEventListener('click', function () {
    visibleLoginHistory += 6;
    renderLoginHistory(loginHistoryEntries);
  });

  /** No password yet (Google sign-in only): the password form creates one with an emailed code. */
  function updatePasswordMode(user) {
    var form = document.getElementById('changePasswordForm');
    if (!form) return;
    var setup = !user.hasPassword;
    form.dataset.mode = setup ? 'setup' : 'change';
    var title = document.getElementById('passwordViewTitle');
    if (title) title.textContent = setup ? 'Tạo mật khẩu' : 'Đổi mật khẩu';
    var current = document.getElementById('currentPasswordField');
    if (current) current.hidden = setup;
    var currentInput = document.getElementById('currentPassword');
    if (currentInput) currentInput.required = !setup;
    var intro = document.getElementById('passwordSetupIntro');
    if (intro) intro.hidden = !setup;
    var code = document.getElementById('passwordSetupCodeField');
    if (code) code.hidden = !setup;
    var submit = document.getElementById('changePwBtn');
    if (submit) submit.textContent = setup ? 'Tạo mật khẩu' : 'Cập nhật mật khẩu';
  }

  var sendSetupCode = document.getElementById('sendSetupCodeBtn');
  if (sendSetupCode) sendSetupCode.addEventListener('click', async function () {
    var alertBox = document.getElementById('securityAlert');
    sendSetupCode.disabled = true;
    try {
      var res = await fetch('/api/auth/password/setup-code', { method: 'POST', headers: JlasAuth.authHeaders() });
      var json = await res.json().catch(function () { return {}; });
      if (!res.ok || json.success === false) throw new Error(json.message || 'Chưa gửi được mã. Hãy thử lại sau ít phút.');
      showAlert(alertBox, json.message || 'Đã gửi mã xác nhận tới email của bạn.', 'success');
      sendSetupCode.textContent = 'Gửi lại mã';
      var otp = document.getElementById('passwordSetupOtp');
      if (otp) otp.focus();
    } catch (error) {
      showAlert(alertBox, error.message, 'error');
    } finally {
      // The server allows one code a minute; keep the button resting that long.
      setTimeout(function () { sendSetupCode.disabled = false; }, 60000);
    }
  });

  function updateGoogleState(user) {
    updatePasswordMode(user);
    var needsPassword = document.getElementById('googleNeedsPassword');
    if (needsPassword) needsPassword.hidden = !(user.googleLinked && !user.hasPassword);
    var status = document.getElementById('googleLinkStatus');
    var unlink = document.getElementById('unlinkGoogleBtn');
    var container = document.getElementById('googleLinkButton');
    if (!status || !unlink || !container) return;
    status.textContent = user.googleLinked ? 'Đã liên kết với Google' : 'Chưa liên kết';
    unlink.hidden = !user.googleLinked;
    unlink.disabled = !user.hasPassword;
    container.hidden = !!user.googleLinked;
    var passwordField = document.getElementById('emailChangePasswordField');
    var passwordInput = document.getElementById('emailChangePassword');
    if (passwordField) passwordField.hidden = !user.hasPassword;
    if (passwordInput) passwordInput.required = !!user.hasPassword;
  }

  function initGoogleLink(attempt) {
    var container = document.getElementById('googleLinkButton');
    if (!container || container.hidden) return;
    var clientId = (document.body.dataset.googleClientId || '').trim();
    if (!clientId) {
      container.replaceChildren(empty('Google Sign-In chưa được cấu hình.'));
      return;
    }
    if (!window.google || !google.accounts || !google.accounts.id) {
      if (attempt < 30) window.setTimeout(function () { initGoogleLink(attempt + 1); }, 200);
      return;
    }
    google.accounts.id.initialize({
      client_id: clientId,
      callback: async function (response) {
        if (!response || !response.credential) return;
        var alertBox = document.getElementById('googleLinkAlert');
        try {
          var user = await api('/api/auth/google/link', {
            method: 'POST', body: JSON.stringify({ idToken: response.credential })
          });
          localStorage.setItem('user', JSON.stringify(user));
          updateGoogleState(user);
          showAlert(alertBox, 'Đã liên kết tài khoản Google.', 'success');
        } catch (error) {
          showAlert(alertBox, error.message, 'error');
        }
      },
      auto_select: false
    });
    container.replaceChildren();
    google.accounts.id.renderButton(container, {
      type: 'standard', theme: 'outline', size: 'large', text: 'continue_with', shape: 'pill', width: 300
    });
  }

  var emailRequestForm = document.getElementById('emailChangeRequestForm');
  var emailConfirmForm = document.getElementById('emailChangeConfirmForm');
  if (emailRequestForm) emailRequestForm.addEventListener('submit', async function (event) {
    event.preventDefault();
    if (!emailRequestForm.checkValidity()) return emailRequestForm.reportValidity();
    var button = document.getElementById('requestEmailChangeBtn');
    var alertBox = document.getElementById('emailChangeAlert');
    button.disabled = true;
    try {
      await api('/api/auth/email-change/request', {
        method: 'POST',
        body: JSON.stringify({
          newEmail: document.getElementById('newEmail').value.trim(),
          currentPassword: document.getElementById('emailChangePassword').value
        })
      });
      emailRequestForm.hidden = true;
      emailConfirmForm.hidden = false;
      document.getElementById('oldEmailOtp').focus();
      showAlert(alertBox, 'Đã gửi hai mã OTP. Hãy kiểm tra cả hai hộp thư.', 'success');
    } catch (error) {
      showAlert(alertBox, error.message, 'error');
    } finally {
      button.disabled = false;
    }
  });

  if (emailConfirmForm) emailConfirmForm.addEventListener('submit', async function (event) {
    event.preventDefault();
    if (!emailConfirmForm.checkValidity()) return emailConfirmForm.reportValidity();
    var button = document.getElementById('confirmEmailChangeBtn');
    var alertBox = document.getElementById('emailChangeAlert');
    button.disabled = true;
    try {
      await api('/api/auth/email-change/confirm', {
        method: 'POST',
        body: JSON.stringify({
          oldEmailOtp: document.getElementById('oldEmailOtp').value,
          newEmailOtp: document.getElementById('newEmailOtp').value
        })
      });
      showAlert(alertBox, 'Đổi email thành công. Đang chuyển tới trang đăng nhập...', 'success');
      window.setTimeout(function () {
        JlasAuth.clearSession();
        window.location.replace('/login?emailChanged=1');
      }, 1200);
    } catch (error) {
      showAlert(alertBox, error.message, 'error');
      button.disabled = false;
    }
  });

  var cancelEmailChange = document.getElementById('cancelEmailChangeBtn');
  if (cancelEmailChange) cancelEmailChange.addEventListener('click', function () {
    emailConfirmForm.hidden = true;
    emailConfirmForm.reset();
    emailRequestForm.hidden = false;
  });

  var unlinkGoogle = document.getElementById('unlinkGoogleBtn');
  if (unlinkGoogle) unlinkGoogle.addEventListener('click', async function () {
    if (!window.confirm('Hủy liên kết Google khỏi tài khoản này?')) return;
    var alertBox = document.getElementById('googleLinkAlert');
    unlinkGoogle.disabled = true;
    try {
      var user = await api('/api/auth/google/link', { method: 'DELETE' });
      localStorage.setItem('user', JSON.stringify(user));
      updateGoogleState(user);
      initGoogleLink(0);
      showAlert(alertBox, 'Đã hủy liên kết Google.', 'success');
    } catch (error) {
      showAlert(alertBox, error.message, 'error');
      unlinkGoogle.disabled = false;
    }
  });

  // profile.html calls this after a first password is created, so the forms update without a reload.
  window.JlasProfileSecurity = { apply: updateGoogleState };

  JlasAuth.refreshUser().then(function (user) {
    if (!user) return;
    updateGoogleState(user);
    if (!user.googleLinked) initGoogleLink(0);
  });
  loadPlanSummary();
  loadLoginHistory();
})();
