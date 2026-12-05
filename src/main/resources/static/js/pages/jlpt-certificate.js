(function () {
  'use strict';
  var dialog, reopen, certificate, opener;

  var SECTION_LABELS = {
    language_knowledge: 'Kiến thức ngôn ngữ',
    reading: 'Đọc hiểu',
    grammar_reading: 'Ngữ pháp & đọc hiểu',
    language_reading: 'Ngôn ngữ & đọc hiểu',
    vocabulary: 'Từ vựng',
    listening: 'Nghe hiểu'
  };

  function esc(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, function (character) {
      return ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[character];
    });
  }

  function renderSkillScores(result) {
    var details = result && result.scoreDetails;
    if (!details || typeof details !== 'object') return '';
    return Object.keys(details).map(function (key) {
      var item = details[key] || {};
      var label = SECTION_LABELS[key] || key;
      var points = Number(item.points);
      var maximum = Number(item.maximum);
      var correct = Number(item.correct);
      var total = Number(item.total);
      if (!Number.isFinite(points) || !Number.isFinite(maximum)) return '';
      var percent = total > 0 ? Math.round(correct * 100 / total) : 0;
      return '<div class="jlpt-certificate-skill" style="--skill-progress:' + Math.max(0, Math.min(100, percent)) + '%">'
        + '<div><span>' + esc(label) + '</span><strong>' + points + ' / ' + maximum + '</strong></div>'
        + '<small>' + correct + '/' + total + ' câu · ' + percent + '%</small>'
        + '<span class="jlpt-certificate-skill__bar" aria-hidden="true"><i></i></span></div>';
    }).join('');
  }

  function ensureDialog() {
    if (dialog) return;
    dialog = document.createElement('dialog');
    dialog.className = 'jlpt-certificate-dialog';
    dialog.setAttribute('aria-label', 'Chứng nhận kết quả JLPT');
    dialog.setAttribute('aria-describedby', 'jlptCertificateNote');
    dialog.innerHTML = '<div class="jlpt-certificate-toolbar"><button type="button" class="jlpt-certificate-close" aria-label="Đóng chứng nhận">×</button></div>' +
      '<div class="jlpt-certificate-viewport"><div class="jlpt-certificate-canvas">' +
      '<div class="jlpt-certificate-impact" aria-hidden="true"><div class="jlpt-certificate-impact__ring"></div>' +
      '<div class="jlpt-certificate-impact__stamp"><span>KOTSU KOTSU</span><strong>合格</strong><b>ĐẠT</b></div></div>' +
      '<article class="jlpt-certificate-paper" aria-label="Chứng nhận kết quả luyện thi">' +
      '<div class="jlpt-certificate-brand">KOTSU KOTSU <span>こつこつ</span></div>' +
      '<p class="jlpt-certificate-kicker">GHI NHẬN THÀNH TÍCH HỌC TẬP</p>' +
      '<h3>Chứng nhận luyện thi</h3><p class="jlpt-certificate-intro">Trao cho</p>' +
      '<strong class="jlpt-certificate-name" data-certificate="name"></strong>' +
      '<p>Đã hoàn thành và đạt bài luyện thi</p>' +
      '<div class="jlpt-certificate-level" data-certificate="level"></div>' +
      '<p class="jlpt-certificate-exam" data-certificate="exam"></p>' +
      '<div class="jlpt-certificate-facts"><div><span>Kết quả</span><strong>ĐẠT</strong></div>' +
      '<div><span>Điểm luyện thi</span><strong data-certificate="score"></strong></div></div>' +
      '<section class="jlpt-certificate-skills" aria-label="Điểm theo kỹ năng"><h4>Điểm theo kỹ năng</h4><div data-certificate="skills"></div></section>' +
      '<footer><div><span>Ngày hoàn thành</span><strong data-certificate="date"></strong></div>' +
      '<div class="jlpt-certificate-seal" aria-label="Đạt bài luyện thi KotsuKotsu"><span>KOTSU KOTSU</span><strong>合格</strong><b>ĐẠT</b></div></footer>' +
      '<p id="jlptCertificateNote" class="jlpt-certificate-note">Ghi nhận kết quả luyện thi tại KotsuKotsu. Điểm luyện thi được ước tính từ số câu đúng; đây không phải chứng chỉ JLPT chính thức.</p></article>' +
      '</div></div><div class="jlpt-certificate-actions"><button type="button" data-certificate-action="close">Xem kết quả chi tiết</button></div>';
    document.body.appendChild(dialog);
    dialog.querySelector('.jlpt-certificate-close').onclick = close;
    dialog.querySelector('[data-certificate-action="close"]').onclick = close;
    dialog.addEventListener('click', function (event) {
      if (event.target !== dialog) return;
      var rect = dialog.getBoundingClientRect();
      if (event.clientX < rect.left || event.clientX > rect.right || event.clientY < rect.top || event.clientY > rect.bottom) close();
    });
    dialog.addEventListener('close', function () {
      if (dialog.classList) dialog.classList.remove('is-visible');
      if (opener && document.contains(opener) && !opener.hidden) opener.focus();
    });
    if (typeof window.addEventListener === 'function') window.addEventListener('resize', fitOpenCertificate);
    if (window.visualViewport) window.visualViewport.addEventListener('resize', fitOpenCertificate);
    if (document.fonts && document.fonts.ready) document.fonts.ready.then(fitOpenCertificate);
  }

  function fitOpenCertificate() { if (dialog && dialog.open) fitCertificate(); }
  function fitCertificate() {
    var canvas = dialog.querySelector('.jlpt-certificate-canvas');
    var frame = dialog.querySelector('.jlpt-certificate-viewport');
    if (!canvas.offsetWidth || !canvas.offsetHeight || !canvas.style || !frame.style) return;
    var viewport = window.visualViewport || window;
    var width = viewport.width || window.innerWidth, height = viewport.height || window.innerHeight;
    if (!width || !height) return;
    var css = window.getComputedStyle(dialog);
    var paddingX = parseFloat(css.paddingLeft) + parseFloat(css.paddingRight);
    var paddingY = parseFloat(css.paddingTop) + parseFloat(css.paddingBottom);
    var borderX = parseFloat(css.borderLeftWidth) + parseFloat(css.borderRightWidth);
    var borderY = parseFloat(css.borderTopWidth) + parseFloat(css.borderBottomWidth);
    var chrome = dialog.querySelector('.jlpt-certificate-toolbar').offsetHeight
      + dialog.querySelector('.jlpt-certificate-actions').offsetHeight + (parseFloat(css.rowGap) || 0) * 2;
    var scale = Math.min(1, Math.max(1, width - 24 - paddingX - borderX) / canvas.offsetWidth,
      Math.max(1, height - 24 - paddingY - borderY - chrome) / canvas.offsetHeight);
    frame.style.width = canvas.offsetWidth * scale + 'px';
    frame.style.height = canvas.offsetHeight * scale + 'px';
    canvas.style.transform = 'scale(' + scale + ')';
    dialog.style.width = canvas.offsetWidth * scale + paddingX + borderX + 'px';
    dialog.scrollTop = 0;
    var seal = dialog.querySelector('.jlpt-certificate-seal');
    if (!seal || typeof seal.getBoundingClientRect !== 'function') return;
    var bounds = canvas.getBoundingClientRect(), target = seal.getBoundingClientRect(), modal = dialog.getBoundingClientRect();
    var x = target.left + target.width / 2, y = target.top + target.height / 2;
    canvas.style.setProperty('--stamp-x', (x - bounds.left) / scale + 'px');
    canvas.style.setProperty('--stamp-y', (y - bounds.top) / scale + 'px');
    canvas.style.setProperty('--stamp-from-x', (modal.left + modal.width / 2 - x) / scale + 'px');
    canvas.style.setProperty('--stamp-from-y', (modal.top + modal.height / 2 - y - 40) / scale + 'px');
  }

  function close() { if (dialog && dialog.open) { if (dialog.classList) dialog.classList.remove('is-visible'); dialog.close(); } }
  function show() {
    if (!certificate || dialog.open) return;
    opener = reopen;
    if (dialog.classList) dialog.classList.remove('is-visible');
    dialog.showModal();
    fitCertificate();
    if (dialog.classList && window.requestAnimationFrame) {
      // Commit the reset before starting again, including when reopening with Escape.
      window.requestAnimationFrame(function () {
        window.requestAnimationFrame(function () { if (dialog.open) dialog.classList.add('is-visible'); });
      });
    }
  }

  window.JlptCertificate = {
    update: function (result) {
      reopen = document.getElementById('jlptViewCertificate');
      if (!reopen) return;
      // Part practice and full practice can reveal answers while taking the exam.
      // Only the existing full EXAM pass result earns this completion souvenir.
      var eligible = result.isExamMode === true && result.fullAttempt === true && result.passed === true;
      reopen.hidden = !eligible;
      certificate = eligible ? result : null;
      if (!eligible) { if (dialog && dialog.open) close(); return; }
      ensureDialog();
      reopen.textContent = result.preview === true ? 'Xem chứng nhận mẫu' : 'Xem chứng nhận';
      var user = window.JlasAuth && window.JlasAuth.getUser ? window.JlasAuth.getUser() : null;
      var date = result.completedAt ? new Date(result.completedAt) : null;
      var fields = {
        name: (user && user.fullName) || 'Bạn học KotsuKotsu',
        level: 'JLPT ' + result.level,
        exam: result.title || result.code,
        score: result.totalScore + ' / 180',
        date: date && Number.isFinite(date.getTime()) ? date.toLocaleDateString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' }) : 'Lần làm bài đã lưu'
      };
      Object.keys(fields).forEach(function (key) {
        dialog.querySelector('[data-certificate="' + key + '"]').textContent = fields[key];
      });
      dialog.querySelector('[data-certificate="skills"]').innerHTML = renderSkillScores(result);
      dialog.querySelector('[data-certificate="skills"]').setAttribute('data-count', String(Object.keys(result.scoreDetails || {}).length));
      fitOpenCertificate();
      reopen.onclick = show;
      if (result.autoOpen) show();
    }
  };
})();
