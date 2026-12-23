/* Cài đặt lộ trình Giao tiếp (F61), mỗi nhóm lưu riêng:
 *   Nhịp học     PUT  /api/learning/comm/path/pace     xem trước ngày xong, cảnh báo không kịp, hoàn tác lần đổi gần nhất
 *   Hiển thị     (15/12, owner: bỏ khỏi trang này) Furigana / Bản dịch / Romaji bấm ngay trong tình huống và được lưu lại
 *   Độ sâu       PUT  /api/learning/comm/path/depth    {depth: BASIC|ELEMENTARY|ADVANCED} (F70; lùi mức hỏi xác nhận)
 *   Tốc độ nghe  PUT  /api/learning/comm/path/display  {speed} — thanh kéo CpathAudio, mỗi mức có chú thích (F70/F79)
 *   Mục tiêu     link khảo sát đổi mục tiêu chính / thêm mục tiêu phụ
 *   Tạm dừng     POST /api/learning/my-paths/COMM:{goal}/pause    giữ tiến độ, học tiếp trong Lộ trình của tôi
 *   Đặt lại      POST /api/learning/comm/path/restart  {confirmText:'BẮT ĐẦU LẠI'} xóa tiến độ, giữ Sổ tay và nhịp học
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.CpathSettings = api;
  if (root && root.document && typeof module === 'undefined') {
    var start = function () { api.mount(root.document.getElementById('cpathSettingsRoot')); };
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', start);
    else start();
  }
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';
  var DAYS = [['MON', 'T2'], ['TUE', 'T3'], ['WED', 'T4'], ['THU', 'T5'], ['FRI', 'T6'], ['SAT', 'T7'], ['SUN', 'CN']];
  var RESTART_TEXT = 'BẮT ĐẦU LẠI';
  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
    return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
  }); }
  function selectedGoal() {
    var m = /(?:^|[?&])goal=([A-Z_]+)/.exec(String(root && root.location && root.location.search || ''));
    return m ? decodeURIComponent(m[1]) : '';
  }
  function goalApiUrl(url) {
    var g = selectedGoal();
    if (!g || /(?:^|[?&])goal=/.test(url)) return url;
    return url + (url.indexOf('?') >= 0 ? '&' : '?') + 'goal=' + encodeURIComponent(g);
  }
  function pathHref() {
    var g = selectedGoal();
    return '/learning/comm/path' + (g ? '?goal=' + encodeURIComponent(g) : '');
  }
  function restartTextOk(text) {
    return String(text == null ? '' : text).trim().normalize('NFC').toLocaleUpperCase('vi') === RESTART_TEXT;
  }
  function payload(path) {
    return { dailySituations: Math.min(4, Math.max(1, Number(path.dailySituations) || 1)),
      restDays: Array.isArray(path.restDays) ? path.restDays.slice() : [],
      finishDate: path.finishDate || '' };
  }
  function displayOf(path) {
    var d = (path && path.display) || {};
    return { furigana: d.furigana !== false, translation: d.translation !== false, custom: d.custom === true,
      romaji: d.romaji === true, fullRomaji: d.fullRomaji === true, speed: d.speed == null ? 1 : Number(d.speed) };
  }
  function estimate(path, draft) {
    var remaining = Math.max(0, Number(path.progress && path.progress.totalSituations || 0)
      - Number(path.progress && path.progress.doneSituations || 0));
    var iso = String(path.today && path.today.date || '');
    var start = /^\d{4}-\d{2}-\d{2}$/.test(iso) ? new Date(iso + 'T00:00:00Z') : null;
    if (!start || !Number.isFinite(start.getTime())) return { remaining: remaining, date: '', late: false };
    var dayCodes = ['SUN', 'MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT'];
    var date = new Date(start.getTime());
    var left = remaining;
    for (var n = 0; left > 0 && n < 3650; n++) {
      if (draft.restDays.indexOf(dayCodes[date.getUTCDay()]) < 0) left -= draft.dailySituations;
      if (left > 0) date.setUTCDate(date.getUTCDate() + 1);
    }
    var done = date.toISOString().slice(0, 10);
    return { remaining: remaining, date: done,
      late: remaining > 0 && !!draft.finishDate && done > draft.finishDate };
  }
  function shortDate(iso) { var m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(iso || ''));
    return m ? m[3] + '/' + m[2] + '/' + m[1] : ''; }
  function note(text, isError) {
    if (!text) return '';
    return isError ? '<p class="jp-alert" role="alert">' + esc(text) + '</p>'
      : '<p class="cp-settings__notice" role="status">' + esc(text) + '</p>';
  }

  function paceSection(path, draft, notices, canUndo) {
    var calc = estimate(path, draft);
    return '<section class="jp-card cp-settings" id="cpSetPace" aria-labelledby="cpPaceTitle">'
      + '<h2 id="cpPaceTitle">Nhịp học</h2>'
      + '<p class="cp-settings__desc">' + (calc.remaining > 0 ? 'Chỉnh số tình huống, ngày nghỉ và ngày xong dự kiến.'
        : 'Chỉnh số tình huống và ngày nghỉ cho phần ôn tập.') + '</p>'
      + '<fieldset><legend>Tình huống mỗi ngày</legend><div class="cp-settings__options">'
      + [1, 2, 3, 4].map(function (n) { return '<label><input type="radio" name="cp-daily" value="' + n + '"'
        + (draft.dailySituations === n ? ' checked' : '') + '> ' + n + ' tình huống (khoảng ' + (n * 15) + ' phút)</label>'; }).join('')
      + '</div></fieldset>'
      + '<fieldset><legend>Ngày nghỉ</legend><div class="cp-settings__options">'
      + DAYS.map(function (d) { return '<label><input type="checkbox" data-cp-rest="' + d[0] + '"'
        + (draft.restDays.indexOf(d[0]) >= 0 ? ' checked' : '') + '> ' + d[1] + '</label>'; }).join('')
      + '</div></fieldset>'
      // nothing left to learn: there is no deadline to set
      + (calc.remaining > 0 ? '<label class="cp-settings__date">Muốn hoàn thành trước ngày <input type="date" data-cp-finish min="' + (function () { var d = new Date(); return d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2); })() + '" value="' + esc(draft.finishDate) + '"></label>' : '')
      + (calc.remaining > 0
        ? '<p class="cp-settings__preview" role="status">Còn ' + calc.remaining + ' tình huống · dự kiến xong '
          + shortDate(calc.date) + '.</p>'
        : '<p class="cp-settings__preview" role="status">Đã học hết tình huống — nhịp học dùng cho phần ôn tập.</p>')
      + (calc.late ? '<p class="jp-alert" role="alert">Nhịp hiện tại có thể không kịp hạn — hãy tăng tốc.</p>' : '')
      + note(notices.pace, notices.paceError)
      + '<div class="cp-settings__actions"><button type="button" class="cp-btn-primary" data-cp-save-pace>Lưu nhịp học</button>'
      + (canUndo ? '<button type="button" class="cp-btn-ghost" data-cp-undo-pace>Hoàn tác lần đổi vừa rồi</button>' : '')
      + '<a class="cp-btn-ghost" href="' + esc(pathHref()) + '">Về bản đồ</a></div></section>';
  }

  var DEPTH_DESC = {
    BASIC: 'Phần thiết yếu nhất, khoảng 1/3 bộ nền và 1/3 tình huống.',
    ELEMENTARY: 'Khoảng 2/3 bộ nền và tình huống.',
    ADVANCED: 'Toàn bộ, thêm kính ngữ đầy đủ và các mẫu câu sắc thái.'
  };

  /** F70: depth of the base set and situations, with size and days left at the current pace. */
  var DEPTH_FITS = { BASIC: 'Mới bắt đầu', ELEMENTARY: 'Sơ cấp', ADVANCED: 'Trung cấp' };

  function depthSection(core, notices) {
    if (!core || !core.enabled || !Array.isArray(core.depths)) return '';
    return '<section class="jp-card cp-settings" id="cpSetDepth" aria-labelledby="cpDepthTitle">'
      + '<h2 id="cpDepthTitle">Độ sâu</h2>'
      + '<p class="cp-settings__desc">Chọn lượng từ, mẫu câu và tình huống; tiến độ đã học giữ nguyên.</p>'
      + '<fieldset><legend>Chọn độ sâu</legend><div class="cp-settings__depths">'
      + core.depths.map(function (x) {
        var on = x.code === core.depth;
        return '<label class="cp-settings__depth' + (on ? ' is-on' : '') + '"><input type="radio" name="cp-depth" value="' + esc(x.code) + '"'
          + (on ? ' checked' : '') + '><span><strong>' + esc(x.labelVi) + '</strong>'
          // F181 (AI test L8): the depth names differ from the survey levels; say which level each one fits
          + (DEPTH_FITS[x.code] ? '<small class="cp-settings__fits">Hợp với trình độ: ' + esc(DEPTH_FITS[x.code]) + '</small>' : '')
          + '<small>' + esc(DEPTH_DESC[x.code] || '') + '</small>'
          + '<small>' + Number(x.words || 0) + ' từ · ' + Number(x.grammar || 0) + ' mẫu ngữ pháp'
          + (Number(x.keigo || 0) ? ' · ' + Number(x.keigo) + ' mục kính ngữ' : '')
          + ' · bộ từ và mẫu câu còn khoảng ' + Number(x.daysLeft || 0) + ' ngày học</small></span></label>';
      }).join('')
      + '</div></fieldset>'
      + (core.depthSaved ? '' : '<p class="cp-settings__desc">Đang theo trình độ bạn đã khai khi tạo lộ trình.</p>')
      + note(notices.depth, notices.depthError)
      + '</section>';
  }

  /** F70/F79: the listening speed slider, each stop labelled with what it is like. */
  function listenSection(path, notices) {
    var A = root && root.CpathAudio;
    if (!A) return '';
    A.fromDisplay(path.display);
    return '<section class="jp-card cp-settings" id="cpSetListen" aria-labelledby="cpListenTitle">'
      + '<h2 id="cpListenTitle">Nghe</h2>'
      + '<p class="cp-settings__desc">Áp dụng cho mọi âm thanh trong Giao tiếp. Tự lưu khi bạn bấm.</p>'
      + A.sliderHtml()
      + note(notices.listen, notices.listenError)
      + '</section>';
  }

  /** Owner 17/11: the shared "Mục tiêu học của bạn" panel (jpath-goals.js), the same on the JLPT settings. */
  function goalSection() {
    return '<div id="cpSetGoal" data-jpath-goals></div>';
  }

  function manageSection(path, notices) {
    var name = esc(path.nameVi || 'Giao tiếp');
    return '<section class="jp-card cp-settings" id="cpSetManage" aria-labelledby="cpManageTitle">'
      + '<h2 id="cpManageTitle">Quản lý lộ trình</h2>'
      // owner 15/12: a finished path has nothing left to pause
      + (path.status === 'DONE' ? '' : '<div class="cp-settings__option">'
      + '<h3>Tạm dừng</h3>'
      + '<p class="cp-settings__desc">Ngừng ' + name + ', tiến độ được giữ nguyên.</p>'
      + '<div class="cp-settings__actions"><button type="button" class="cp-btn-ghost" data-cp-pause>Tạm dừng lộ trình</button></div>'
      + '</div>')
      + '<div class="cp-settings__option cp-settings__option--danger">'
      + '<h3>Đặt lại từ đầu</h3>'
      + '<p class="cp-settings__desc">Xóa toàn bộ tiến độ ' + name + ' (không hoàn tác).</p>'
      + '<label class="cp-settings__date">Gõ “' + RESTART_TEXT + '” để mở nút'
      + '<input type="text" autocomplete="off" spellcheck="false" data-cp-restart-text></label>'
      + '<div class="cp-settings__actions"><button type="button" class="cp-btn-danger" data-cp-restart disabled>Đặt lại từ đầu</button></div>'
      + '</div>'
      + note(notices.manage, true)
      + '</section>';
  }

  function view(path, draft, notice, canUndo, notices, core) {
    if (path && path.status === 'PAUSED') {
      return '<header class="jp-page-head cp-settings__head">'
        + '<h1 class="jp-page-head__title">Cài đặt lộ trình ' + esc(path.nameVi || 'Giao tiếp') + '</h1>'
        + '<p class="jp-page-head__lede">Lộ trình này đang tạm dừng.</p></header>'
        + '<section class="cp-state-card" role="status">'
        + '<img class="cp-state-card__pic" src="/images/mascots/fox/kitsu-thinking-30-128.webp" alt="" width="112" height="112" loading="lazy">'
        + '<h2 class="cp-state-card__title">Lộ trình đang tạm dừng</h2>'
        + '<p class="cp-state-card__text">Tiến độ vẫn giữ nguyên. Mở Lộ trình của tôi để học tiếp.</p>'
        + '<div class="cp-settings__actions"><a class="cp-btn-primary" href="/learning/my">Mở Lộ trình của tôi</a>'
        + '<a class="cp-btn-ghost" href="' + esc(pathHref()) + '">Về bản đồ</a></div></section>';
    }
    var n = notices || {};
    if (notice && !n.pace) n = Object.assign({}, n, { pace: notice });
    return '<header class="jp-page-head cp-settings__head">'
      + '<h1 class="jp-page-head__title">Cài đặt lộ trình Giao tiếp</h1>'
      + '</header>' // owner 10/12 (mockup trang-32): no table of contents, no lede
      + goalSection()
      + paceSection(path, draft, n, canUndo)
      + depthSection(core, n)
      // 15/12 (owner): "Hiển thị chữ" left this page; the situation page has the same switches and saves them
      + listenSection(path, n)
      + manageSection(path, n);
  }

  /* owner 18/12: one group at a time behind a short tab row, the same as the JLPT settings page. */
  var TABS = [['goals', 'Lộ trình', 'cpSetGoal'], ['schedule', 'Nhịp học', 'cpSetPace'], ['depth', 'Độ sâu', 'cpSetDepth'],
    ['sound', 'Âm thanh', 'cpSetListen'], ['change', 'Quản lý', 'cpSetManage']];
  function tabsHtml(keys, on) {
    return TABS.filter(function (t) { return keys.indexOf(t[0]) >= 0; }).map(function (t) {
      return '<button type="button" role="tab" id="cpTab-' + t[0] + '" data-k="' + t[0] + '" aria-controls="' + t[2] + '" aria-selected="' + (t[0] === on) + '"'
        + (t[0] === on ? ' class="on"' : ' tabindex="-1"') + '>' + t[1] + '</button>';
    }).join('');
  }
  function drawTabs(el, state) {
    var head = el.querySelector && el.querySelector('.cp-settings__head');
    if (!head || !head.insertAdjacentElement || !root.document || !el.querySelector('#cpSetPace')) return;
    var shown = TABS.filter(function (t) { return !!el.querySelector('#' + t[2]); });
    var keys = shown.map(function (t) { return t[0]; });
    // a wanted tab that is not drawn yet (Độ sâu loads later) is kept for the next draw
    var on = keys.indexOf(state.tab) >= 0 ? state.tab : keys[0];
    var bar = el.querySelector('.jp-sk-tabs');
    if (!bar) {
      bar = root.document.createElement('div');
      bar.className = 'jp-sk-tabs';
      bar.setAttribute('role', 'tablist');
      bar.setAttribute('aria-label', 'Nhóm cài đặt');
      head.insertAdjacentElement('afterend', bar);
    }
    bar.innerHTML = tabsHtml(keys, on);
    shown.forEach(function (t) {
      var sec = el.querySelector('#' + t[2]);
      sec.classList.toggle('jp-sk-off', t[0] !== on);
      sec.setAttribute('role', 'tabpanel');
      sec.setAttribute('aria-labelledby', 'cpTab-' + t[0]);
    });
  }

  function mount(el, deps) {
    if (!el || !root.JpathApi) return;
    var d = deps || {};
    var ask = d.confirm || root.JlasConfirm || function (msg) { return Promise.resolve(root.confirm(msg)); };
    var go = d.go || function (url) { root.location.assign(url); };
    var path = null, draft = null, undo = null, notices = {}, busy = false, core = null;
    var tabState = { tab: String(root.location && root.location.hash || '').slice(1) };
    function openTab(key) {
      tabState.tab = key;
      drawTabs(el, tabState);
      try { root.history.replaceState(null, '', '#' + key); } catch (e) { /* ignore */ }
      var b = el.querySelector('#cpTab-' + key);
      if (b) b.focus();
    }
    function render() {
      var activeEl = root.document && root.document.activeElement;
      var focusSel = null;
      if (activeEl && activeEl.getAttribute) {
        if (activeEl.hasAttribute && activeEl.hasAttribute('data-cp-finish')) focusSel = '[data-cp-finish]';
        else if (activeEl.hasAttribute && activeEl.hasAttribute('data-cp-rest')) focusSel = '[data-cp-rest]';
        else if (activeEl.getAttribute('name') === 'cp-daily' && activeEl.value) focusSel = 'input[name="cp-daily"][value="' + activeEl.value + '"]';
      }
      var oldGoals = el.querySelector && el.querySelector('[data-jpath-goals]');
      el.innerHTML = view(path, draft, '', !!undo, notices, core);
      var goalsEl = el.querySelector && el.querySelector('[data-jpath-goals]');
      // the goals panel is loaded once; a redraw of the other groups keeps it
      if (goalsEl && oldGoals && oldGoals !== goalsEl && goalsEl.replaceWith) goalsEl.replaceWith(oldGoals);
      else if (goalsEl && typeof window !== 'undefined' && window.JpathGoals) window.JpathGoals.mount(goalsEl);
      drawTabs(el, tabState);
      if (focusSel) {
        var again = el.querySelector(focusSel);
        if (again && again.focus) again.focus();
      }
    }
    function fail(e, fallback) { return e && (e.code || e.status) && e.message || fallback; }
    // I20/I29: a save shows one toast like the JLPT settings page; the inline note stays only when no toast is drawn
    function saved(key, text) {
      var toast = root.JlasToast;
      var o = {};
      if (toast && typeof toast.show === 'function' && toast.show(text, 'success')) return o;
      o[key] = text;
      return o;
    }
    function savePace(next, undoValue) {
      busy = true;
      el.querySelector('[data-cp-save-pace]').disabled = true;
      Promise.resolve(root.JpathApi.send('PUT', goalApiUrl('/api/learning/comm/path/pace'), next)).then(function (p) {
        busy = false; path = p; draft = payload(p); undo = undoValue;
        notices = saved('pace', undoValue ? 'Đã lưu nhịp học.' : 'Đã hoàn tác về nhịp học trước.'); render();
      }).catch(function (e) { busy = false; notices = { pace: fail(e, 'Chưa lưu được nhịp học.'), paceError: true }; render(); });
    }
    function danger(message, opts, request, fallbackUrl) {
      if (busy) return;
      Promise.resolve(ask(message, opts)).then(function (yes) {
        if (!yes) return;
        busy = true;
        Promise.resolve(request()).then(function (data) {
          go(data && data.redirectUrl ? data.redirectUrl : fallbackUrl);
        }).catch(function (e) { busy = false; notices = { manage: fail(e, 'Chưa thực hiện được. Thử lại sau.') }; render(); });
      });
    }
    function saveDepth(depth) {
      busy = true;
      Promise.resolve(root.JpathApi.send('PUT', goalApiUrl('/api/learning/comm/path/depth'), { depth: depth })).then(function (c) {
        busy = false; core = c; notices = saved('depth', 'Đã đổi độ sâu sang ' + (c && c.depthLabel || '') + '.');
        return Promise.resolve(root.JpathApi.get(goalApiUrl('/api/learning/comm/path'))).then(function (p) { path = p; render(); });
      }).catch(function (e) { busy = false; notices = { depth: fail(e, 'Chưa đổi được độ sâu.'), depthError: true }; render(); });
    }
    if (root.CpathAudio) {
      root.CpathAudio.bind(el, function (value) {
        return Promise.resolve(root.JpathApi.send('PUT', goalApiUrl('/api/learning/comm/path/display'), { speed: value })).then(function (p) {
          if (p) path = p;
        }).catch(function () {
          var sec = el.querySelector('#cpSetListen');
          if (sec && !sec.querySelector('.jp-alert')) sec.insertAdjacentHTML('beforeend', note('Chưa lưu được tốc độ; trang này vẫn dùng tốc độ vừa chọn.', true));
        });
      });
    }
    el.addEventListener('change', function (ev) {
      var t = ev.target;
      if (t.name === 'cp-depth') {
        if (busy || !core) { render(); return; }
        var to = t.value;
        var order = ['BASIC', 'ELEMENTARY', 'ADVANCED'];
        if (order.indexOf(to) < order.indexOf(core.depth)) {
          Promise.resolve(ask('Xuống độ sâu thấp hơn? Phần chưa học sẽ được ẩn; phần đã học vẫn được ôn.',
            { confirmText: 'Đổi độ sâu', cancelText: 'Hủy', label: 'Đổi độ sâu' })).then(function (yes) {
            if (yes) saveDepth(to); else render();
          });
        } else saveDepth(to);
        return;
      }
      if (t.hasAttribute('data-cp-speed')) return;
      if (t.name === 'cp-daily') draft.dailySituations = Number(t.value);
      else if (t.hasAttribute('data-cp-rest')) {
        var code = t.getAttribute('data-cp-rest');
        draft.restDays = draft.restDays.filter(function (x) { return x !== code; });
        // bug 17: the server keeps one study day; a 7th rest day is undone with a reason
        if (t.checked && draft.restDays.length >= 6) {
          t.checked = false;
          notices = { pace: 'Cần giữ ít nhất một ngày học trong tuần.', paceError: true };
          render();
          return;
        }
        if (t.checked) draft.restDays.push(code);
      } else if (t.hasAttribute('data-cp-finish')) draft.finishDate = t.value;
      else return;
      notices = {}; render();
    });
    el.addEventListener('input', function (ev) {
      if (!ev.target.hasAttribute('data-cp-restart-text')) return;
      var btn = el.querySelector('[data-cp-restart]');
      if (btn) btn.disabled = !restartTextOk(ev.target.value);
    });
    el.addEventListener('keydown', function (ev) {
      var b = ev.target && ev.target.closest && ev.target.closest('.jp-sk-tabs button');
      if (!b || (ev.key !== 'ArrowRight' && ev.key !== 'ArrowLeft')) return;
      var all = Array.prototype.slice.call(el.querySelectorAll('.jp-sk-tabs button'));
      ev.preventDefault();
      openTab(all[(all.indexOf(b) + (ev.key === 'ArrowRight' ? 1 : all.length - 1)) % all.length].getAttribute('data-k'));
    });
    el.addEventListener('click', function (ev) {
      var t = ev.target;
      var tabBtn = t.closest('.jp-sk-tabs button');
      if (tabBtn) { openTab(tabBtn.getAttribute('data-k')); return; }
      if (t.closest('[data-cp-save-pace]')) {
        if (busy) return;
        if (draft.restDays.length >= 7) { notices = { pace: 'Cần giữ ít nhất một ngày học trong tuần.', paceError: true }; render(); return; }
        savePace(draft, payload(path));
      } else if (t.closest('[data-cp-undo-pace]') && undo && !busy) {
        savePace(Object.assign({}, undo, { undo: true }), null);
      } else if (t.closest('[data-cp-pause]')) {
        // owner 15/12: the same pause as "Lộ trình của tôi", so the bell says it too
        danger('Tạm dừng lộ trình ' + (path.nameVi || 'Giao tiếp') + '? Tiến độ được giữ; học tiếp trong Lộ trình của tôi.',
          { confirmText: 'Tạm dừng', cancelText: 'Hủy', label: 'Tạm dừng lộ trình' },
          function () { return root.JpathApi.send('POST', '/api/learning/my-paths/' + encodeURIComponent('COMM:' + path.goal) + '/pause'); }, '/learning');
      } else if (t.closest('[data-cp-restart]')) {
        var input = el.querySelector('[data-cp-restart-text]');
        var text = input ? input.value : '';
        if (!restartTextOk(text)) return;
        danger('Xóa toàn bộ tiến độ lộ trình ' + (path.nameVi || 'Giao tiếp') + '? Không hoàn tác được.',
          { confirmText: 'Xóa và đặt lại', cancelText: 'Hủy', label: 'Đặt lại từ đầu' },
          function () { return root.JpathApi.send('POST', goalApiUrl('/api/learning/comm/path/restart'), { confirmText: text }); },
          pathHref());
      }
    });
    if (root.document && typeof root.document.querySelector === 'function') {
      var backEl = root.document.querySelector('.jp-back[href^="/learning/comm/path"]');
      if (backEl && backEl.setAttribute && selectedGoal()) backEl.setAttribute('href', pathHref());
    }
    Promise.resolve(root.JpathApi.get(goalApiUrl('/api/learning/comm/path'))).then(function (p) {
      path = p; draft = payload(p); render();
      if (p && p.status === 'PAUSED') return null;
      return Promise.resolve(root.JpathApi.get(goalApiUrl('/api/learning/comm/core'))).then(function (c) { core = c; render(); }, function () { /* no base set */ });
    }).catch(function (e) { el.innerHTML = '<p class="jp-alert jp-alert--page" role="alert">' + esc(fail(e, 'Chưa tải được cài đặt.')) + '</p>'; });
  }
  return { RESTART_TEXT: RESTART_TEXT, restartTextOk: restartTextOk, payload: payload, displayOf: displayOf,
    estimate: estimate, view: view, mount: mount };
});
