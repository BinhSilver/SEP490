/* [JLAS-W0108] jpath-api.js — the JLPT path pages' only HTTP client.
 *
 * window.JpathApi.get(url) / .send(method, url, body?) call the ApiResponse envelope endpoints and resolve to
 * envelope.data (null when absent). Failures reject with {code, message, status}:
 *   401                    -> code 'UNAUTHORIZED'
 *   envelope success:false -> envelope.code, or 'HTTP_<status>' when the envelope carries no code
 *   body is not JSON       -> 'HTTP_<status>'
 *   fetch itself fails     -> 'NETWORK', status 0
 * root.fetch and root.JlasAuth are read on every call, so the auth-session.js fetch wrapper (token refresh)
 * and late-loaded auth helpers are always the ones used.
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathApi = api;
  // F34 (owner 10/11): one toast for short Learning messages, drawn by the team's JlasUI.toast (components.js);
  // returns false when no toast is available so the caller can keep its inline text
  // owner 04/12: navigation never leaves the learner in a finished quiz. A page shown again by Back comes from the
  // browser cache with old progress, so it loads fresh; leaving a check goes back to the page that opened it
  // (one Back entry less) or replaces the check, so Back never lands in it again.
  // owner 04/12: navigation never leaves the learner in a finished quiz. Leaving a check replaces it, so Back never
  // lands in it again; a page shown again by Back comes from the browser cache with old progress, so it loads fresh.
  if (root && !root.JpathLeave) {
    root.JpathLeave = {
      leaveTo: function (url) {
        if (root.location && typeof root.location.replace === 'function') { root.location.replace(url); return 'replace'; }
        if (root.location) root.location.href = url;
        return 'href';
      }
    };
    if (root.addEventListener && root.location && typeof root.location.reload === 'function') {
      root.addEventListener('pageshow', function (ev) { if (ev && ev.persisted) root.location.reload(); });
    }
  }
  if (root && !root.JlasToast) {
    root.JlasToast = {
      show: function (message, type) {
        var ui = root.JlasUI;
        if (!message || !ui || typeof ui.toast !== 'function') return false;
        ui.toast(message, type || 'success');
        return true;
      }
    };
  }
})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : null), function (root) {
  'use strict';

  var MSG_BUSY = 'Máy chủ đang bận. Thử lại sau.';
  var MSG_NETWORK = 'Không kết nối được máy chủ. Thử lại sau.';
  var MSG_UNAUTHORIZED = 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.';
  var PATH_KEY = 'jlasSelectedJlptPathId';

  function selectedPathId() {
    if (!root || !root.sessionStorage) return null;
    try {
      var search = root.location && root.location.search || '';
      var pathname = root.location && root.location.pathname || '';
      var fromUrl = new URLSearchParams(search).get('pathId');
      if (fromUrl && /^[1-9]\d*$/.test(fromUrl)) root.sessionStorage.setItem(PATH_KEY, fromUrl);
      else if (pathname === '/learning') root.sessionStorage.removeItem(PATH_KEY);
      if (pathname === '/learning/jlpt/confirm' || pathname === '/learning/jlpt/start') return null;
      var saved = root.sessionStorage.getItem(PATH_KEY);
      return saved && /^[1-9]\d*$/.test(saved) ? saved : null;
    } catch (e) { return null; }
  }

  // [JLAS-W0108] A5: one shared notice when the server cannot be reached or fails (5xx), so no page is left blank.
  var NOTICE_ID = 'jp-net-notice';
  function showNotice(text) {
    var doc = root && root.document;
    if (!doc || !doc.body) return;
    var el = doc.getElementById(NOTICE_ID);
    if (!el) {
      el = doc.createElement('div');
      el.id = NOTICE_ID;
      el.className = 'jp-net-notice';
      el.setAttribute('role', 'alert');
      el.innerHTML = '<span class="jp-net-notice__text"></span>'
        + '<button type="button" class="jp-net-notice__retry">Đóng</button>'
        + '<button type="button" class="jp-net-notice__close" aria-label="Đóng">×</button>';
      el.querySelector('.jp-net-notice__retry').addEventListener('click', function () { el.hidden = true; });
      el.querySelector('.jp-net-notice__close').addEventListener('click', function () { el.hidden = true; });
      doc.body.appendChild(el);
    }
    el.querySelector('.jp-net-notice__text').textContent = text;
    el.hidden = false;
  }
  function hideNotice() {
    var el = root && root.document && root.document.getElementById(NOTICE_ID);
    if (el) el.hidden = true;
  }
  if (root && root.addEventListener) {
    root.addEventListener('offline', function () { showNotice('Mất kết nối mạng. Tiến độ sẽ lưu khi có mạng lại.'); });
    root.addEventListener('online', hideNotice);
  }

  // [JLAS-W0108] F82: an outside service that is down (AI key, base set not installed) is explained where it is used.
  var QUIET_CODES = ['EXTERNAL_SERVICE_ERROR', 'SERVICE_UNAVAILABLE', 'CPATH_CORE_UNAVAILABLE'];

  function failure(code, message, status) {
    if (code === 'NETWORK') showNotice(MSG_NETWORK);
    else if (status >= 500 && QUIET_CODES.indexOf(code) < 0) showNotice(MSG_BUSY);
    var error = new Error(message);
    error.code = code;
    error.status = status;
    return error;
  }

  function headers() {
    var auth = root && root.JlasAuth;
    var out = auth && typeof auth.authHeaders === 'function' ? Object.assign({}, auth.authHeaders())
      : { 'Content-Type': 'application/json' };
    var selected = selectedPathId();
    if (selected) out['X-Jpath-Id'] = selected;
    return out;
  }

  function parse(text) {
    if (!text) return undefined;
    try {
      return JSON.parse(text);
    } catch (e) {
      return undefined;
    }
  }

  /** [JLAS-W0108] A6.1: a communication page opened for one goal reads and writes that goal's path, not the main one. */
  function withPageGoal(url) {
    var found = /[?&]goal=([A-Z_]+)/.exec(String(root && root.location && root.location.search || ''));
    var u = String(url);
    if (!found || u.indexOf('/api/learning/comm/') !== 0 || u.indexOf('/api/learning/comm/goals') === 0 || /[?&]goal=/.test(u)) return u;
    return u + (u.indexOf('?') >= 0 ? '&' : '?') + 'goal=' + found[1];
  }

  function send(method, url, body) {
    var options = { method: method, headers: headers() };
    if (body !== undefined) options.body = JSON.stringify(body);

    var request;
    try {
      request = Promise.resolve(root.fetch(withPageGoal(url), options));
    } catch (e) {
      request = Promise.reject(e);
    }

    return request.then(function (response) {
      return Promise.resolve(response.text()).then(parse, function () { return undefined; })
        .then(function (envelope) { return unwrap(response.status, envelope); });
    }, function () {
      throw failure('NETWORK', MSG_NETWORK, 0);
    });
  }

  function unwrap(status, envelope) {
    var isEnvelope = envelope !== null && typeof envelope === 'object';
    var message = isEnvelope && envelope.message ? envelope.message : null;
    if (status === 401) throw failure('UNAUTHORIZED', message || MSG_UNAUTHORIZED, status);
    if (!isEnvelope) throw failure('HTTP_' + status, MSG_BUSY, status);
    if (envelope.success === false || status < 200 || status >= 300) {
      var code = envelope.code || 'HTTP_' + status;
      // Infrastructure errors may contain raw JDBC/driver text. Keep those details out of learner-facing pages.
      if (status >= 500 && QUIET_CODES.indexOf(code) < 0) message = MSG_BUSY;
      throw failure(code, message || MSG_BUSY, status);
    }
    hideNotice();
    return envelope.data === undefined || envelope.data === null ? null : envelope.data;
  }

  // perf 24/11: a path page fires ~10 Learning GETs at once while the server has 10 DB connections, so the map and
  // today (what the page draws first) waited behind side panels for 6-10 s. Those two go first; any other GET made
  // while they are running waits for them (at most 4 s). The same GET already running is shared, not sent twice.
  var CRITICAL = /^\/api\/learning\/(jlpt\/(path|today|auto-pace)|comm\/(path|map|today))(\?|$)/;
  var criticalRunning = 0;
  var waiting = [];
  var inFlight = {};

  function releaseWaiting() {
    if (criticalRunning > 0) return;
    var list = waiting;
    waiting = [];
    list.forEach(function (go) { go(); });
  }

  function afterCritical() {
    // side panels are often asked for a few ms before the map in the same boot: look once the boot tick is over
    var tick = new Promise(function (resolve) { if (root.setTimeout) root.setTimeout(resolve, 0); else resolve(); });
    return tick.then(waitCritical);
  }

  function waitCritical() {
    if (criticalRunning === 0) return Promise.resolve();
    return new Promise(function (resolve) {
      var done = false;
      function go() { if (!done) { done = true; resolve(); } }
      waiting.push(go);
      if (root.setTimeout) root.setTimeout(go, 4000);
    });
  }

  function get(url) {
    var key = String(url);
    if (inFlight[key]) return inFlight[key];
    var critical = CRITICAL.test(key);
    var request;
    if (critical) {
      criticalRunning++;
      request = send('GET', url);
      var settle = function () { criticalRunning = Math.max(0, criticalRunning - 1); releaseWaiting(); };
      request.then(settle, settle);
    } else {
      request = afterCritical().then(function () { return send('GET', url); });
    }
    inFlight[key] = request;
    var clear = function () { if (inFlight[key] === request) delete inFlight[key]; };
    request.then(clear, clear);
    return request;
  }

  /** POST of a FormData (a recording): the auth headers without the JSON Content-Type, so the browser sets the boundary. */
  function upload(url, form) {
    var h = Object.assign({}, headers());
    Object.keys(h).forEach(function (k) { if (k.toLowerCase() === 'content-type') delete h[k]; });
    var request;
    try {
      request = Promise.resolve(root.fetch(url, { method: 'POST', headers: h, body: form }));
    } catch (e) {
      request = Promise.reject(e);
    }
    return request.then(function (response) {
      return Promise.resolve(response.text()).then(parse, function () { return undefined; })
        .then(function (envelope) { return unwrap(response.status, envelope); });
    }, function () {
      throw failure('NETWORK', MSG_NETWORK, 0);
    });
  }

  /**
   * QA 16/12: with two comm paths running, a link like "Về lộ trình" (/learning/comm/path) dropped the page's
   * ?goal= and opened the main path. Links inside a goal page keep that goal when clicked.
   */
  function withLinkGoal(href) {
    var found = /[?&]goal=([A-Z_]{1,40})(?:&|$)/.exec(String(root && root.location && root.location.search || ''));
    var h = String(href || '');
    if (!found || !/^\/learning\/comm(\/|\?|#|$)/.test(h) || /^\/learning\/comm\/survey/.test(h) || /[?&]goal=/.test(h)) return h;
    var hash = h.indexOf('#') >= 0 ? h.slice(h.indexOf('#')) : '';
    var base = hash ? h.slice(0, h.indexOf('#')) : h;
    return base + (base.indexOf('?') >= 0 ? '&' : '?') + 'goal=' + found[1] + hash;
  }
  var doc = root && root.document;
  if (doc && doc.addEventListener && !root.__jpGoalLinks) {
    root.__jpGoalLinks = true;
    doc.addEventListener('click', function (ev) {
      var a = ev.target && ev.target.closest ? ev.target.closest('a[href]') : null;
      if (!a) return;
      var h = a.getAttribute('href');
      var next = withLinkGoal(h);
      if (next !== h) a.setAttribute('href', next);
    }, true);
  }

  return { get: get, send: send, upload: upload, withLinkGoal: withLinkGoal };
});
