/*
 * Comm path final test page (owner 26/11): one focused flow for every comm goal —
 * steps (situations done → AI call → result → certificate), the brief of the test, ONE start button that opens
 * the call directly, then the result with the scored criteria. The AI Call result page of the test sends the
 * learner back here.
 */
(function (root) {
  'use strict';

  var STEPS = ['Học xong tình huống', 'Hội thoại kiểm tra', 'Kết quả', 'Chứng nhận'];
  var MASCOT = {
    TRAVEL: '/images/mascots/certificates/kitsu-travel.png',
    DAILY_LIFE: '/images/mascots/certificates/kitsu-daily-life.png',
    WORK: '/images/mascots/certificates/kitsu-work.png',
    BA: '/images/mascots/certificates/kitsu-brse.png'
  };

  function esc(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  /** current: 0-based index of the step the learner is on; steps before it are done. */
  function steps(current) {
    return '<ol class="cp-final-steps" aria-label="Các bước bài kiểm tra cuối">' + STEPS.map(function (label, i) {
      var state = i < current ? 'done' : (i === current ? 'current' : 'todo');
      return '<li class="cp-final-steps__item is-' + state + '"' + (i === current ? ' aria-current="step"' : '') + '>'
        + '<span class="cp-final-steps__dot" aria-hidden="true"' + (i < current ? ' lang="ja">済' : '>' + (i + 1)) + '</span>'
        + '<span class="cp-final-steps__label">' + esc(label) + '</span></li>';
    }).join('') + '</ol>';
  }

  function button(href, label, kind) {
    return '<a class="jp-btn cp-ft__btn' + (kind === 'primary' ? ' jp-btn--primary' : '') + '" href="' + esc(href) + '">' + esc(label) + '</a>';
  }

  function fact(label, value) {
    return '<div class="cp-ft__fact"><dt>' + esc(label) + '</dt><dd>' + esc(value) + '</dd></div>';
  }

  function ready(test) {
    var b = test.brief || {};
    var setting = b.background || b.description;
    var facts = '';
    if (b.learnerRole && b.learnerRole !== 'Người học') facts += fact('Bạn đóng vai', b.learnerRole);
    if (b.aiRole && b.aiRole !== 'Người đối thoại') facts += fact('Người đối thoại', b.aiRole);
    if (b.minutes) facts += fact('Thời gian', 'Khoảng ' + b.minutes + ' phút');
    facts += fact('Điểm đạt', 'Từ ' + (test.passScore || 70) + '/100');
    if (Array.isArray(test.topics) && test.topics.length) facts += fact('Chủ đề', test.topics.length + ' chủ đề đã học');
    var topics = Array.isArray(test.topics) && test.topics.length
      ? '<h3 class="cp-ft__h3">Nội dung được kiểm tra</h3><ul class="cp-ft__chips">'
        + test.topics.map(function (t) { return '<li>' + esc(t) + '</li>'; }).join('') + '</ul>'
      : '';
    var how = ['Trả lời người đối thoại bằng tiếng Nhật, bằng giọng nói hoặc gõ chữ.',
      'Hoàn thành các việc trong hội thoại như khi gặp tình huống thật.',
      'Hội thoại xong, hệ thống chấm điểm và đưa bạn về đây xem kết quả.'];
    return '<div class="cp-ft__grid">'
      + '<article class="cp-ft__card">'
      + '<p class="cp-ft__label">Đề bài</p>'
      + '<h2 class="cp-ft__title">' + esc(b.title || 'Hội thoại tổng hợp') + '</h2>'
      + (setting ? '<p class="cp-ft__setting">' + esc(setting) + '</p>' : '')
      + (b.location ? '<p class="cp-ft__place">' + esc(b.location) + '</p>' : '')
      + topics
      + '<h3 class="cp-ft__h3">Cách làm</h3><ol class="cp-ft__how">'
      + how.map(function (t, i) { return '<li><span class="cp-ft__how-n">' + (i + 1) + '</span><span>' + esc(t) + '</span></li>'; }).join('')
      + '</ol></article>'
      + '<aside class="cp-ft__panel" aria-label="Bắt đầu bài kiểm tra">'
      + '<p class="cp-ft__label">Sẵn sàng làm bài</p>'
      + '<dl class="cp-ft__facts">' + facts + '</dl>'
      + previous(test)
      + button(test.startUrl || test.scenarioUrl, 'Bắt đầu bài kiểm tra', 'primary')
      + '<p class="cp-ft__note">Chưa đạt thì làm lại được sau 24 giờ. Tiến độ học không bị mất.</p>'
      + '</aside></div>';
  }

  function previous(test) {
    if (test.lastScore == null) return '';
    var weak = Array.isArray(test.weakTopics) && test.weakTopics.length ? ' Nên ôn: ' + test.weakTopics.join(', ') + '.' : '';
    return '<p class="cp-ft__prev">Lần trước: <strong>' + esc(Math.round(Number(test.lastScore))) + '/100</strong>.' + esc(weak) + '</p>';
  }

  /**
   * owner 15/12 ("xanh rồi dấu tích vậy thì hơi thô"): the score with the certificate's 合格 seal pressed beside it;
   * a learner below the pass mark sees an empty seal spot holding that mark instead (no green ring, no check marks).
   */
  function score(value, pass, passScore, now) {
    var n = Math.max(0, Math.min(100, Math.round(Number(value) || 0)));
    var need = Math.max(0, Math.min(100, Math.round(Number(passScore) || 70)));
    var year = new Date(typeof now === 'number' ? now : Date.now()).getFullYear();
    var seal = pass
      ? '<span class="cp-ft__seal" aria-hidden="true"><svg viewBox="0 0 120 120" width="96" height="96" lang="ja" focusable="false">'
        + '<defs><path id="cpFtSealRing" d="M60 60 m-44 0 a44 44 0 1 1 88 0 a44 44 0 1 1 -88 0"/></defs>'
        + '<g fill="currentColor" stroke="currentColor">'
        + '<circle cx="60" cy="60" r="56" fill="none" stroke-width="4"/><circle cx="60" cy="60" r="50" fill="none" stroke-width="1.2"/>'
        + '<text font-size="9.5" letter-spacing="2.2" stroke="none" font-weight="600"><textPath href="#cpFtSealRing" startOffset="2%">KOTSUKOTSU ・ 会話試験 ・ ' + year + ' ・ </textPath></text>'
        + '<circle class="cp-ft__seal-core" cx="60" cy="60" r="34" stroke="none"/>'
        + '<text x="60" y="68" text-anchor="middle" font-size="24" font-weight="600" fill="#fff8f8" stroke="none">合格</text>'
        + '</g></svg></span>'
      : '<span class="cp-ft__seal cp-ft__seal--empty" aria-hidden="true"><b>' + need + '</b><small>điểm đạt</small></span>';
    return '<div class="cp-ft__score ' + (pass ? 'is-pass' : 'is-fail') + '" role="img" aria-label="' + n + ' trên 100 điểm, '
      + (pass ? 'đã đạt' : 'cần ' + need + ' điểm để đạt') + '">'
      + '<span class="cp-ft__ring-num">' + n + '</span><span class="cp-ft__ring-max">/100</span>' + seal + '</div>';
  }

  function pathHref(opts) {
    var g = opts && opts.goal;
    return '/learning/comm/path' + (g ? '?goal=' + encodeURIComponent(g) : '');
  }

  function result(test, pass, now, opts) {
    var d = test.lastDetails || {};
    var criteria = Array.isArray(d.criteria) ? d.criteria : [];
    var bars = criteria.length ? '<ul class="cp-ft__bars">' + criteria.map(function (c) {
      var v = Math.max(0, Math.min(100, Number(c.score) || 0));
      return '<li><span class="cp-ft__bar-name">' + esc(c.name) + '</span><span class="cp-ft__bar"><span style="width:' + v + '%"></span></span>'
        + '<span class="cp-ft__bar-val">' + esc(v) + '</span></li>';
    }).join('') + '</ul>' : '';
    var meta = [];
    if (d.seconds) meta.push('Thời gian ' + Math.max(1, Math.round(Number(d.seconds) / 60)) + ' phút');
    if (d.mistakes != null) meta.push(d.mistakes + ' lỗi đã sửa');
    // 15/12: two small chips instead of one "A · B" line
    var weak = !pass && Array.isArray(test.weakTopics) && test.weakTopics.length
      ? '<h3 class="cp-ft__h3">Nên ôn trước khi làm lại</h3><ul class="cp-ft__chips">'
        + test.weakTopics.map(function (t) { return '<li>' + esc(t) + '</li>'; }).join('') + '</ul>' : '';
    var retryAt = test.retryAt ? new Date(test.retryAt) : null;
    var retry = !pass && retryAt && retryAt.getTime() > now
      ? '<p class="cp-ft__note">Làm lại được từ ' + esc(retryAt.toLocaleString('vi-VN', { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit' })) + '.</p>' : '';
    var backPath = pathHref(opts);
    var actions = pass
      ? button(test.certificateUrl || '/learning/comm/certificate', 'Xem chứng nhận', 'primary') + button(backPath, 'Về lộ trình')
      : (retry ? button(backPath, 'Ôn lại lộ trình', 'primary')
        : button(test.startUrl || test.scenarioUrl || backPath, 'Làm lại bài kiểm tra', 'primary') + button(backPath, 'Ôn lại lộ trình'));
    // 15/12: a Shinkansen ticket — the wrapper carries the shadow so it follows the notched outline
    return '<div class="cp-ft__ticket"><article class="cp-ft__card cp-ft__result ' + (pass ? 'is-pass' : 'is-fail') + '">'
      + score(test.lastScore, pass, test.passScore || 70, now)
      + '<div class="cp-ft__result-body">'
      + '<p class="cp-ft__label">' + (pass ? 'Đã đạt' : 'Chưa đạt') + '</p>'
      + '<h2 class="cp-ft__title">' + (pass ? 'Chúc mừng, bạn đã hoàn thành lộ trình!' : 'Cần từ ' + esc(test.passScore || 70) + ' điểm để hoàn thành') + '</h2>'
      + (meta.length ? '<ul class="cp-ft__stats">' + meta.map(function (m) { return '<li>' + esc(m) + '</li>'; }).join('') + '</ul>' : '')
      + bars + weak + retry
      + '<div class="cp-ft__actions">' + actions + '</div>'
      + (d.reviewUrl ? '<a class="cp-ft__link" href="' + esc(d.reviewUrl) + '">Xem nhận xét chi tiết từng câu</a>' : '')
      + '</div></article></div>';
  }

  /** Returns the page HTML for the test state; pure so the Node tests can check every case. */
  function view(test, path, opts) {
    if (!path || !test) throw new Error('Không tải được thông tin lộ trình.');
    var now = (opts && opts.now) || Date.now();
    var requestedGoal = opts && opts.goal;
    var progress = path.progress || {};
    var total = Number(progress.totalSituations) || 0;
    var done = Number(progress.doneSituations) || 0;
    if (test.passed && (!requestedGoal || requestedGoal === path.goal)) return steps(3) + result(test, true, now, opts);
    if (path.status === 'PAUSED') {
      return '<article class="cp-ft__card cp-ft__state"><h2 class="cp-ft__title">Lộ trình này đang tạm dừng</h2>'
        + '<p>Mở Lộ trình của tôi để học tiếp lộ trình này trước khi làm bài kiểm tra cuối. Tiến độ đã học được giữ nguyên.</p>'
        + '<div class="cp-ft__actions">' + button('/learning/my', 'Mở Lộ trình của tôi', 'primary')
        + button(pathHref(opts), 'Về bản đồ lộ trình') + '</div></article>';
    }
    if ((requestedGoal && requestedGoal !== path.goal) || path.role === 'SECONDARY') {
      return '<article class="cp-ft__card cp-ft__state"><h2 class="cp-ft__title">Đây đang là lộ trình phụ</h2>'
        + '<p>Đặt lộ trình này làm lộ trình chính để làm bài kiểm tra cuối. Tiến độ đã học được giữ nguyên.</p>'
        + '<div class="cp-ft__actions">' + button('/learning/comm/path?goal=' + encodeURIComponent(requestedGoal || path.goal), 'Mở lộ trình', 'primary') + '</div></article>';
    }
    if (total <= 0 || done < total) {
      var pct = total > 0 ? Math.round(done * 100 / total) : 0;
      return steps(0) + '<article class="cp-ft__card cp-ft__state"><p class="cp-ft__label">Chưa mở</p>'
        + '<h2 class="cp-ft__title">Học xong tất cả tình huống để mở bài kiểm tra</h2>'
        + '<div class="cp-ft__progress"><span style="width:' + pct + '%"></span></div>'
        + '<p class="cp-ft__meta">Đã xong ' + esc(done) + '/' + esc(total) + ' tình huống</p>'
        + '<div class="cp-ft__actions">' + button(pathHref(opts), 'Tiếp tục học', 'primary') + '</div></article>';
    }
    // [JLAS-W0108] owner 28/11: every topic is passed, or skipped by passing its topic role-play test (already known)
    var left = Array.isArray(test.topicsLeft) ? test.topicsLeft : [];
    if (test.topicsReady === false && left.length) {
      return steps(0) + '<article class="cp-ft__card cp-ft__state"><p class="cp-ft__label">Chưa mở</p>'
        + '<h2 class="cp-ft__title">Đạt các chủ đề để mở bài kiểm tra cuối</h2>'
        + '<p>Còn ' + esc(left.length) + ' chủ đề: ' + esc(left.join(', ')) + '. Mỗi chủ đề đạt khi làm đủ 4 bước có luyện nói, '
        + 'hoặc làm bài Nhập vai chủ đề đạt từ 80 điểm nếu bạn đã biết.</p>'
        + '<div class="cp-ft__actions">' + button(pathHref(opts), 'Về bản đồ lộ trình', 'primary') + '</div></article>';
    }
    var retryAt = test.retryAt ? new Date(test.retryAt).getTime() : 0;
    if (test.lastScore != null && (retryAt > now || (opts && opts.justChecked))) return steps(2) + result(test, false, now, opts);
    if (!test.aiAvailable) {
      return steps(1) + '<article class="cp-ft__card cp-ft__state"><h2 class="cp-ft__title">Làm bài nhập vai thay thế</h2>'
        + '<p>Hội thoại với AI đang tạm ngưng. Bài nhập vai thay thế được chấm theo cùng mức điểm.</p>' + previous(test)
        + '<div class="cp-ft__actions">' + button(test.fallbackUrl || '/learning/comm/weekly?mode=fallback', 'Làm bài kiểm tra thay thế', 'primary') + '</div></article>';
    }
    return steps(1) + ready(test);
  }

  var api = { view: view, steps: steps, mascot: function (goal) { return MASCOT[goal] || null; } };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (!root || !root.document) return;

  var el = root.document.getElementById('cpathFinalRoot');
  if (!el) return;
  function loadError() {
    el.innerHTML = '<article class="cp-ft__card cp-ft__state"><h2 class="cp-ft__title">Chưa tải được bài kiểm tra</h2>'
      + '<p>Kết nối đang gặp sự cố. Bạn có thể tải lại trang để thử lại.</p>'
      + '<div class="cp-ft__actions">' + button(root.location.pathname + root.location.search, 'Thử tải lại', 'primary')
      + button('/learning/comm/path', 'Về lộ trình giao tiếp') + '</div></article>';
  }
  if (!root.JpathApi) { loadError(); return; }
  var loadTimer = root.setTimeout(loadError, 25000);
  var query = new URLSearchParams(root.location.search);
  var goal = query.get('goal');
  var backEl = root.document.querySelector('.jp-back[href^="/learning/comm/path"]');
  if (backEl && goal) backEl.setAttribute('href', pathHref({ goal: goal }));
  var suffix = goal ? '?goal=' + encodeURIComponent(goal) : '';
  var justChecked = query.has('check');
  var checked = justChecked && root.JpathApi.send
    ? Promise.resolve(root.JpathApi.send('POST', '/api/learning/comm/goal-test/check' + suffix, {})).catch(function () { return null; })
    : Promise.resolve();
  checked.then(function () {
    return Promise.all([root.JpathApi.get('/api/learning/comm/goal-test' + suffix), root.JpathApi.get('/api/learning/comm/path' + suffix)]);
  }).then(function (data) {
    root.clearTimeout(loadTimer);
    var path = data[1] || {};
    var goalEl = root.document.getElementById('cpFtGoal');
    if (goalEl && path.nameVi) { goalEl.textContent = path.nameVi; goalEl.hidden = false; }
    var pic = root.document.getElementById('cpFtMascot');
    if (pic && MASCOT[path.goal]) pic.src = MASCOT[path.goal];
    el.innerHTML = view(data[0], path, { goal: goal, justChecked: justChecked });
  }).catch(function (e) {
    root.clearTimeout(loadTimer);
    // 403 is the Premium gate, not a connection problem (same box as the weekly test)
    if (e && (e.status === 403 || e.code === 'CPATH_PREMIUM_REQUIRED')) {
      el.innerHTML = '<section class="jp-premium-box" role="note"><img src="/images/mascots/kitsu/kitsu-announcing.webp" alt="" width="56" height="56">'
        + '<div><p class="jp-premium-box__title">Phần này dành cho tài khoản Premium</p>'
        + '<p class="jp-premium-box__text">Nâng cấp Premium để luyện phần này, hoặc quay về lộ trình để học tiếp.</p></div>'
        + '<a class="jp-btn jp-btn--primary" href="/premium">Nâng cấp Premium</a> <a class="jp-btn" href="/learning?view=comm">Về lộ trình</a></section>';
      return;
    }
    loadError();
  });
}(typeof window !== 'undefined' ? window : null));
