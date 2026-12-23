(function () {
  'use strict';
  var ACTIVE_ATTEMPT_KEY = 'jlasSmartTestAttemptId';
  var slides = Array.from(document.querySelectorAll('.survey-slide'));
  var nextButton = document.getElementById('surveyNextButton');
  var backButton = document.getElementById('surveyBackButton');
  var notice = document.getElementById('surveyNotice');
  var loading = document.getElementById('surveyLoading');
  var currentIndex = 0;
  var savedSurvey = null;
  var wizard = document.getElementById('surveyWizard');
  var form = document.getElementById('smartTestSurveyForm');
  var progressHeader = document.querySelector('.survey-progress-header');
  var invitation = document.getElementById('surveyInvitation');
  if (form) form.hidden = true;
  if (progressHeader) progressHeader.hidden = true;
  var startTest = document.getElementById('surveyStartTest');
  var goHome = document.getElementById('surveyGoHome');
  // [JLAS-W0108] A8: "Để sau" returns to the page the learner came from (same site, not the survey itself).
  var later = document.getElementById('surveyLater');
  if (later) {
    try {
      var ref = document.referrer ? new URL(document.referrer) : null;
      if (ref && ref.origin === window.location.origin && ref.pathname.indexOf('/survey') !== 0
          && ref.pathname.indexOf('/learning') !== 0) later.href = ref.pathname + ref.search;
    } catch (e) { /* keep the home link */ }
  }
  var noTest = false;
  if (!window.JlasAuth || !window.JlasAuth.requireLogin('/survey')) return;

  // [JLAS-W0108] Task 23 - JLPT path (flag learning.jlpt-path.enabled, read from GET /api/learning/jlpt/config; any
  // failure counts as off). Off: the old 6-step survey, untouched. On: goal first, kana and skill-day steps, entry
  // answers saved to PUT /api/learning/jlpt/entry-preferences (JLPT goal only).
  var Flow = window.JpathSurveyFlow;
  var jpathConfig = { enabled: false };
  var jpathOn = false;
  // [JLAS-W0108] Communication path on (its goals API answers): BA/TRAVEL/DAILY_LIFE leave after the goal step.
  var commOn = false;
  var entryStatus = null;
  var activePathCount = 0;
  var activeJlptPaths = [];
  var addingPath = false;
  try { addingPath = new URLSearchParams(window.location.search).get('add') === '1'; } catch (ignore) { addingPath = false; }
  var afterSurveyTarget = null;
  var dayPicker = null;
  var dayState = { skillDays: ['WED', 'SAT'], restDays: [] };
  var kanaAutoFilled = false;
  var editParam = null;
  try { editParam = new URLSearchParams(window.location.search).get('edit'); } catch (ignore) { editParam = null; }
  // [JLAS-W0108] owner 23/11: ?retake=1 (from the past-result page) shows the start card instead of the old result
  var retakeParam = false;
  try { retakeParam = new URLSearchParams(window.location.search).get('retake') === '1'; } catch (ignore) { retakeParam = false; }

  function checkedValue(name) {
    var input = form.querySelector('input[name="' + name + '"]:checked');
    return input ? input.value : null;
  }

  function legacySteps(goal, studied) {
    return slides.map(function (slide) { return slide.dataset.surveyStep; }).filter(function (step) {
      if (step === 'target') return goal === 'JLPT';
      if (step === 'level' || step === 'duration') return studied === 'YES';
      return step !== 'kana' && step !== 'days';
    });
  }

  function visibleSlides() {
    var goal = checkedValue('goal');
    var studied = checkedValue('studied');
    var steps = Flow ? Flow.visibleSteps({ goal: goal, studied: studied, level: checkedValue('selfLevel'),
      target: checkedValue('targetLevel'), review: checkedValue('review'), addingPath: addingPath }, jpathOn, commOn) : legacySteps(goal, studied);
    return steps.map(function (step) {
      return slides.filter(function (slide) { return slide.dataset.surveyStep === step; })[0];
    }).filter(Boolean);
  }

  function stepIndex(step) {
    return visibleSlides().map(function (slide) { return slide.dataset.surveyStep; }).indexOf(step);
  }

  function currentSlide() { return visibleSlides()[currentIndex]; }

  function hasAnswer(slide) {
    if (!slide) return false;
    if (slide.dataset.surveyStep === 'days') return dayState.skillDays.length === 2;
    // An option hidden by the flag (e.g. the old "Dưới 6 tháng") does not count as an answer.
    return Array.prototype.some.call(slide.querySelectorAll('input:checked'), function (input) {
      return !input.closest('[data-jpath-only][hidden], [data-legacy-only][hidden]');
    });
  }

  function applyFlagVisibility() {
    document.querySelectorAll('[data-jpath-only]').forEach(function (el) { el.hidden = !jpathOn; });
    document.querySelectorAll('[data-legacy-only]').forEach(function (el) { el.hidden = jpathOn; });
  }

  function setupDayPicker() {
    var mountPoint = form.querySelector('[data-jpath-day-picker]');
    if (!jpathOn || !mountPoint || !window.JpathDayPicker) return;
    dayPicker = window.JpathDayPicker.mount(mountPoint, dayState, function (next) {
      dayState = next;
      nextButton.disabled = !hasAnswer(currentSlide());
    });
  }

  function setKanaChoice(value) {
    form.querySelectorAll('input[name="kanaChoice"]').forEach(function (input) { input.checked = input.value === value; });
  }

  /** "Dưới 3 tháng" pre-selects "Muốn ôn lại"; a choice the learner made is never overwritten. */
  function prefillKana() {
    if (!jpathOn || !Flow) return;
    var current = checkedValue('kanaChoice');
    if (current && !kanaAutoFilled) return;
    var suggested = Flow.defaultKanaChoice(checkedValue('duration'));
    setKanaChoice(suggested);
    kanaAutoFilled = Boolean(suggested);
  }

  function applyEntryStatus() {
    if (!jpathOn || !entryStatus) return;
    var kana = entryStatus.preferenceDone ? entryStatus.kanaChoice : null;
    kanaAutoFilled = false;
    if (kana === 'REMEMBER' || kana === 'REVIEW') setKanaChoice(kana); else { setKanaChoice(null); prefillKana(); }
    var Days = window.JpathDayPicker;
    var skill = Days ? Days.validDays(entryStatus.skillDays) : [];
    var rest = Days ? Days.validDays(entryStatus.restDays).filter(function (d) { return skill.indexOf(d) < 0; }) : [];
    dayState = { skillDays: skill.length === 2 ? skill : ['WED', 'SAT'], restDays: rest.slice(0, 2) };
    if (skill.length !== 2) dayState.restDays = dayState.restDays.filter(function (d) { return d !== 'WED' && d !== 'SAT'; });
    if (dayPicker) dayPicker.setState(dayState);
  }

  function render() {
    var activeSlides = visibleSlides();
    if (currentIndex >= activeSlides.length) currentIndex = activeSlides.length - 1;
    var active = activeSlides[currentIndex];
    slides.forEach(function (slide) { slide.classList.toggle('is-active', slide === active); });
    var progress = ((currentIndex + 1) / activeSlides.length) * 100;
    document.getElementById('surveyProgress').style.width = progress + '%';
    // [JLAS-W0108] F11: the total depends on the answers (branches), so only the step number is shown
    document.getElementById('surveyStepCounter').textContent = 'Bước ' + (currentIndex + 1);
    backButton.disabled = currentIndex === 0;
    nextButton.disabled = !hasAnswer(active);
    nextButton.querySelector('span').textContent =
      currentIndex === activeSlides.length - 1 ? 'Hoàn thành khảo sát' : 'Tiếp tục';
    notice.hidden = true;
    var goalInput = document.querySelector('input[name="goal"]:checked');
    var isJlpt = goalInput && goalInput.value === 'JLPT';
    var examDateField = document.getElementById('surveyExamDateField');
    if (examDateField) {
      examDateField.hidden = !isJlpt;
    }
    if (active && active.dataset.surveyStep === 'target') refreshTargetOptions();
    if (active && active.dataset.surveyStep === 'level') markSuggestedLevel(active);
    if (active && active.dataset.surveyStep === 'review') {
      var lv = active.querySelector('[data-review-level]');
      if (lv) lv.textContent = checkedValue('targetLevel') || '';
    }
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  var SUGGEST_NOTE = {
    UNKNOWN: 'Học dưới 3 tháng thường mới làm quen.',
    N5: 'Học 3–6 tháng thường ở khoảng N5.',
    N4: 'Học 6–12 tháng thường ở khoảng N4.',
    N3: 'Học trên 1 năm thường ở khoảng N4–N3.'
  };
  /** Owner 01/12: the level the study time points to is marked "Gợi ý"; every level stays selectable. */
  function markSuggestedLevel(slide) {
    var level = Flow && Flow.suggestedLevel ? Flow.suggestedLevel(checkedValue('duration')) : null;
    slide.querySelectorAll('input[name="selfLevel"]').forEach(function (input) {
      var label = input.closest('label');
      var old = label && label.querySelector('.survey-option__suggest');
      if (old) old.remove();
      if (label && input.value === level) {
        var strong = label.querySelector('strong');
        if (strong) strong.insertAdjacentHTML('beforeend', ' <span class="survey-option__suggest">Gợi ý</span>');
      }
    });
    var note = slide.querySelector('.survey-question p');
    if (note) note.textContent = (level ? SUGGEST_NOTE[level] + ' ' : '') + 'Chọn mức gần nhất, Smart Test sẽ kiểm tra lại.';
  }

  // [JLAS-W0108] Task 11 - which JLPT targets are reachable is decided by the server only
  // (GET /api/assessment/survey/target-options). If the request fails every target stays disabled.
  var targetOptionsRequest = 0;
  function targetInputs() { return Array.from(document.querySelectorAll('input[name="targetLevel"]')); }
  function renderTargetOptions(view) {
    targetInputs().forEach(function (input) {
      var match = view.filter(function (option) { return option.level === input.value; })[0];
      var label = input.closest('label');
      var text = label && label.querySelector('span:not(.level-mark):not(.survey-option__icon)');
      var detail = label && label.querySelector('.survey-option__server');
      if (!detail && text) {
        detail = document.createElement('small');
        detail.className = 'survey-option__server';
        text.appendChild(detail);
      }
      // JLPT path on: a level whose path is not released yet is shown as "Sắp có" and cannot be picked.
      var comingSoon = Boolean(jpathOn && Flow && Flow.targetDisabled(input.value, jpathConfig));
      // The server's target matrix is authoritative. A lower level is chosen inside an existing path's settings.
      input.disabled = comingSoon || !match || match.disabled;
      if (label) label.classList.toggle('is-disabled', input.disabled);
      if (detail) {
        detail.textContent = comingSoon ? 'Sắp có'
          : !match ? 'Chưa tải được lựa chọn từ máy chủ.'
          : match.disabled || match.reason ? match.reason
          : (match.recommended ? 'Gợi ý · ' : '') + (match.stageLabel ? 'Lộ trình: ' + match.stageLabel : '');
      }
      if (input.disabled && input.checked) input.checked = false;
    });
    nextButton.disabled = !hasAnswer(currentSlide());
  }
  async function refreshTargetOptions() {
    var request = ++targetOptionsRequest;
    var studied = document.querySelector('input[name="studied"]:checked');
    var selfLevel = document.querySelector('input[name="selfLevel"]:checked');
    var assessed = window.SmartTestSurveyTargets.assessedLevelFor({
      studied: studied ? studied.value : null, selfLevel: selfLevel ? selfLevel.value : null });
    try {
      var options = await api('/api/assessment/survey/target-options?assessedLevel=' + encodeURIComponent(assessed));
      if (request === targetOptionsRequest) {
        var shown = window.SmartTestSurveyTargets.describeOptions(options);
        if (addingPath && activeJlptPaths.length) {
          var levels = ['N5', 'N4', 'N3', 'N2', 'N1'];
          var start = levels.indexOf(assessed);
          shown = shown.map(function (item) {
            var target = levels.indexOf(item.level);
            var overlaps = activeJlptPaths.some(function (p) {
              return start <= levels.indexOf(p.targetLevel) && levels.indexOf(p.openLevel) <= target;
            });
            return !overlaps ? item : Object.assign({}, item, {
              disabled: true, reason: 'Cấp này đã thuộc lộ trình JLPT khác.'
            });
          });
        }
        renderTargetOptions(shown);
      }
    } catch (error) {
      if (request === targetOptionsRequest) { renderTargetOptions([]); showError(error.message); }
    }
  }

  function showError(message) { notice.textContent = message || 'Không thể tạo bài kiểm tra. Vui lòng thử lại.'; notice.hidden = false; }
  async function api(url, options) { var response = await httpFetch(url, Object.assign({ headers: window.JlasAuth.authHeaders() }, options || {})); var payload; try { payload = await response.json(); } catch (ignore) { payload = null; } if (!response.ok || !payload || !payload.success) throw new Error(payload && payload.message ? payload.message : 'Không thể kết nối tới máy chủ.'); return payload.data; }

  function showInvitation(survey, justSaved) {
    savedSurvey = survey;
    if (addingPath && justSaved && survey && survey.goal === 'JLPT') {
      afterSurveyTarget = '/learning/jlpt/confirm?source=ADD_PATH';
      document.getElementById('inviteTitle').textContent = 'Xác nhận lộ trình mới';
      document.getElementById('inviteText').textContent = 'Lộ trình cũ giữ nguyên. Xem lịch và xác nhận lộ trình mới.';
      renderEntrySummary(null);
      startTest.hidden = true;
      noTest = true;
      goHome.textContent = 'Xem và xác nhận';
      wizard.classList.add('survey-wizard--invitation');
      form.hidden = true;
      progressHeader.hidden = true;
      invitation.hidden = false;
      notice.hidden = true;
      goHome.focus();
      return;
    }
    if (justSaved && commOn && survey && (survey.goal === 'BA' || survey.goal === 'TRAVEL' || survey.goal === 'DAILY_LIFE')) {
      // a new communication answer goes straight to the communication survey; a returning learner who opened
      // Smart Test from the menu stays here (owner 17/11: the menu entry must not bounce them to the path)
      window.location.assign('/learning/comm/survey?goal=' + encodeURIComponent(survey.goal));
      return;
    }
    var fromZero = survey.selfReportedLevel === 'FROM_ZERO';
    // [JLAS-W0108] BA/TRAVEL/DAILY_LIFE are survey-only (owner decision 2026-10-14); none may offer Smart Test.
    var surveyOnlyGoal = survey.goal === 'BA' || survey.goal === 'TRAVEL' || survey.goal === 'DAILY_LIFE';
    var pathStatus = entryStatus ? entryStatus.pathStatus : null;
    var asksKanaLevel = !Flow || !Flow.asksKana || Flow.asksKana(survey.selfReportedLevel);
    var effectiveKana = asksKanaLevel
      ? (checkedValue('kanaChoice') || (entryStatus ? entryStatus.kanaChoice : null))
      : 'REMEMBER';
    afterSurveyTarget = jpathOn && Flow ? Flow.afterSurveyUrl(jpathConfig, survey, pathStatus, {
      edit: editParam,
      smartTestStatus: entryStatus && entryStatus.smartTest ? entryStatus.smartTest.status : null,
      kanaChoice: effectiveKana
    }) : null;
    // owner 07/11: kana not remembered -> no Smart Test (it cannot be read), the path starts at N5 with kana review
    if (effectiveKana === 'REVIEW') fromZero = true;
    // A learner can explicitly retake the test after starting a path from zero or kana review.
    var explicitRetake = retakeParam && survey.goal === 'JLPT' && activePathCount > 0;
    if (explicitRetake) fromZero = false;
    var keepsPath = Boolean(afterSurveyTarget) && Flow.keepsPath(pathStatus);
    var resumesSmartTest = Boolean(afterSurveyTarget) && !keepsPath && !fromZero;
    var needsPathOnly = fromZero || surveyOnlyGoal || Boolean(afterSurveyTarget);
    var hasResult = Boolean(entryStatus && entryStatus.smartTest && entryStatus.smartTest.status === 'SUBMITTED');
    if (keepsPath && fromZero) {
      // QA 27/11 ST6: "bắt đầu từ số 0" with a running path was offered Smart Test again; say how to restart instead
      document.getElementById('inviteTitle').textContent = 'Bạn muốn học lại từ đầu?';
      document.getElementById('inviteText').textContent = 'Lộ trình giữ nguyên. Muốn học lại từ đầu, chọn ở Cài đặt lộ trình.';
      afterSurveyTarget = '/learning/jlpt/settings';
    } else if (keepsPath) {
      document.getElementById('inviteTitle').textContent = hasResult ? 'Làm lại Smart Test?' : 'Đo trình độ bằng Smart Test';
      document.getElementById('inviteText').textContent = 'Lộ trình hiện tại giữ nguyên; xong bài bạn tự chọn có đổi cấp không.';
    } else if (resumesSmartTest) {
      document.getElementById('inviteTitle').textContent = 'Kitsu đã lưu lịch học của bạn!';
      document.getElementById('inviteText').textContent = 'Tiếp tục xem kết quả Smart Test để mở lộ trình JLPT.';
    } else if (surveyOnlyGoal) {
      document.getElementById('inviteTitle').textContent = 'Chọn tình huống bạn muốn luyện!';
      document.getElementById('inviteText').textContent = 'Làm tiếp khảo sát chủ đề để tạo lộ trình giao tiếp.';
    } else if (fromZero) {
      document.getElementById('inviteTitle').textContent = 'Bạn sẽ bắt đầu từ con số 0!';
      document.getElementById('inviteText').textContent = 'Không cần kiểm tra, Kitsu sẽ tạo lộ trình học từ đầu.';
    } else {
      document.getElementById('inviteTitle').textContent = 'Sẵn sàng khám phá trình độ của bạn?';
      document.getElementById('inviteText').textContent = 'Làm Smart Test để tìm điểm bắt đầu, hoặc làm sau.';
    }
    if (activePathCount > 0 && !justSaved && !explicitRetake) {
      document.getElementById('inviteTitle').textContent = 'Bạn đã có lộ trình';
      document.getElementById('inviteText').textContent = 'Khảo sát không đổi lộ trình đang học. Hãy chỉnh trong Cài đặt của từng lộ trình.';
      document.getElementById('surveyEdit').textContent = 'Mở Lộ trình của tôi';
    }
    // owner 23/11: a path learner without a Smart Test result sees where they started (from the survey), not an invite
    renderEntrySummary(keepsPath && !hasResult ? { survey: survey, entry: entryStatus, fromZero: fromZero } : null);
    // owner 17/11: a learner who keeps a JLPT path may still retake Smart Test (the result page offers the level move)
    // owner 23/11: a learner new to Japanese who keeps a path is not offered Smart Test (set after the summary)
    startTest.hidden = (needsPathOnly && !keepsPath) || (keepsPath && fromZero);
    var startLabel = startTest.querySelector('span');
    if (startLabel) startLabel.textContent = keepsPath ? (hasResult ? 'Làm bài mới' : 'Làm Smart Test') : 'Bắt đầu Smart Test';
    noTest = needsPathOnly;
    goHome.textContent = keepsPath && fromZero ? 'Mở Cài đặt lộ trình' : needsPathOnly ? 'Xem lộ trình của bạn' : 'Để sau, về trang chủ';
    goHome.classList.toggle('smart-test-primary', needsPathOnly);
    goHome.classList.toggle('smart-test-secondary', !needsPathOnly);
    wizard.classList.add('survey-wizard--invitation');
    form.hidden = true;
    progressHeader.hidden = true;
    invitation.hidden = false;
    notice.hidden = true;
    (needsPathOnly ? goHome : startTest).focus();
  }

  var DAY_NAMES = { MON: 'Thứ Hai', TUE: 'Thứ Ba', WED: 'Thứ Tư', THU: 'Thứ Năm', FRI: 'Thứ Sáu', SAT: 'Thứ Bảy', SUN: 'Chủ nhật' };

  /** Rows of the "where you started" summary for a path learner without a Smart Test result (owner 23/11). */
  function entrySummaryRows(survey, entry, fromZero) {
    var sv = survey || {};
    var en = entry || {};
    var self = sv.selfReportedLevel;
    var selfText = self === 'FROM_ZERO' ? 'Chưa học tiếng Nhật'
      : self === 'UNKNOWN' || !self ? 'Đã học, chưa rõ cấp' : 'Khoảng ' + self;
    var days = function (list) {
      return (list || []).map(function (c) { return DAY_NAMES[c] || c; }).join(', ');
    };
    var rows = [
      ['Mục tiêu', 'JLPT ' + (sv.targetLevel || 'N5')],
      ['Trình độ khi khảo sát', selfText],
      ['Bắt đầu từ', fromZero ? 'Bảng chữ cái, rồi N5' : 'Cấp theo khảo sát']
    ];
    if (en.skillDays && en.skillDays.length) rows.push(['Ngày kỹ năng', days(en.skillDays)]);
    rows.push(['Ngày nghỉ', en.restDays && en.restDays.length ? days(en.restDays) : 'Không có']);
    if (!fromZero) rows.push(['Smart Test', 'Chưa làm (không bắt buộc)']);
    return rows;
  }

  function renderEntrySummary(data) {
    var old = document.getElementById('surveyEntrySummary');
    if (old) old.remove();
    var eyebrow = invitation.querySelector('.survey-eyebrow');
    var actions = invitation.querySelector('.survey-invitation__actions');
    if (!data) {
      if (eyebrow) eyebrow.textContent = 'Kitsu đã ghi nhớ mục tiêu của bạn';
      startTest.className = 'smart-test-primary';
      if (actions && actions.firstElementChild !== startTest) actions.insertBefore(startTest, actions.firstChild);
      return;
    }
    if (eyebrow) eyebrow.textContent = 'Điểm bắt đầu của bạn';
    document.getElementById('inviteTitle').textContent = data.fromZero ? 'Bạn bắt đầu từ bảng chữ cái' : 'Lộ trình của bạn đến từ khảo sát';
    // owner 23/11: a learner new to Japanese does not need Smart Test at all; never word it as a missing step
    document.getElementById('inviteText').textContent = data.fromZero
      ? 'Bắt đầu từ bảng chữ cái, không cần làm kiểm tra đầu vào.'
      : 'Lộ trình theo khảo sát và giữ nguyên khi bạn làm Smart Test.';
    var dl = document.createElement('dl');
    dl.id = 'surveyEntrySummary';
    dl.className = 'survey-entry-summary';
    entrySummaryRows(data.survey, data.entry, data.fromZero).forEach(function (row) {
      var item = document.createElement('div');
      var dt = document.createElement('dt'); dt.textContent = row[0];
      var dd = document.createElement('dd'); dd.textContent = row[1];
      if (row[0] === 'Mục tiêu') dd.setAttribute('data-entry-target', '');
      item.append(dt, dd); dl.appendChild(item);
    });
    document.getElementById('inviteText').after(dl);
    // the goal shown is the path's current one (settings may have changed it since the survey)
    api('/api/learning/jlpt/path').then(function (path) {
      var box = document.getElementById('surveyEntrySummary');
      var cell = box && box.querySelector ? box.querySelector('[data-entry-target]') : null;
      if (cell && path && path.targetLevel) cell.textContent = 'JLPT ' + path.targetLevel;
    }).catch(function () {});
    // the path is the main way on; Smart Test stays one click away, and is not offered to a learner new to Japanese
    startTest.className = 'smart-test-secondary';
    if (actions) actions.appendChild(startTest);
    startTest.hidden = Boolean(data.fromZero);
  }

  function getVietnamToday() {
    var now = new Date();
    var utc = now.getTime() + (now.getTimezoneOffset() * 60000);
    return new Date(utc + (7 * 3600000));
  }

  function formatDateISO(d) {
    var year = d.getFullYear();
    var month = String(d.getMonth() + 1).padStart(2, '0');
    var day = String(d.getDate()).padStart(2, '0');
    return year + '-' + month + '-' + day;
  }

  function getExamDateConstraints() {
    var vnToday = getVietnamToday();
    var tomorrow = new Date(vnToday.getFullYear(), vnToday.getMonth(), vnToday.getDate() + 1);
    var maxDate = new Date(vnToday.getFullYear() + 3, vnToday.getMonth(), vnToday.getDate());
    return {
      min: formatDateISO(tomorrow),
      max: formatDateISO(maxDate)
    };
  }

  function initExamDateConstraints(input) {
    if (!input) return;
    var constraints = getExamDateConstraints();
    input.min = constraints.min;
    input.max = constraints.max;
  }

  function buildSurveyBody(formEl) {
    var f = formEl || form || document;
    var goalEl = f.querySelector('input[name="goal"]:checked');
    var studiedEl = f.querySelector('input[name="studied"]:checked');
    var targetEl = f.querySelector('input[name="targetLevel"]:checked');
    var selfLevelEl = f.querySelector('input[name="selfLevel"]:checked');
    var durationEl = f.querySelector('input[name="duration"]:checked');
    var minutesEl = f.querySelector('input[name="minutes"]:checked');
    var examDateInput = f.querySelector('input[name="examDate"]') || document.getElementById('surveyExamDateInput');

    var goal = goalEl ? goalEl.value : null;
    var studied = studiedEl ? studiedEl.value : null;

    var body = {
      goal: goal,
      targetLevel: goal === 'JLPT' && targetEl ? targetEl.value : null,
      selfReportedLevel: studied === 'YES' && selfLevelEl ? selfLevelEl.value : 'FROM_ZERO',
      studyDurationMonths: studied === 'YES' && durationEl ? Number(durationEl.value) : 0,
      dailyStudyMinutes: minutesEl ? Number(minutesEl.value) : 30
    };
    var jpathJlpt = Boolean(jpathOn && Flow && goal === 'JLPT');
    // [JLAS-W0108] The JLPT path has no level step: a learner who studied is UNKNOWN (Smart Test finds the level).
    if (jpathJlpt) body.selfReportedLevel = Flow.selfReportedLevelFor(studied, selfLevelEl ? selfLevelEl.value : null);

    if (goal === 'JLPT') {
      var dateStr = examDateInput && examDateInput.value ? examDateInput.value.trim() : '';
      body.examDate = dateStr ? dateStr : null;
      // F1-5 (owner 2026-10-28): up to two focus skills; the server checks them again. Not asked on the JLPT path.
      var focusBoxes = typeof f.querySelectorAll === 'function' ? f.querySelectorAll('input[name="focusSkills"]:checked') : [];
      body.focusSkills = jpathJlpt ? []
        : Array.prototype.map.call(focusBoxes, function (input) { return input.value; }).slice(0, 2);
    }
    return body;
  }

  function fillSurvey(survey) {
    var values = { studied: survey.selfReportedLevel === 'FROM_ZERO' ? 'NO' : 'YES',
      goal: survey.goal, targetLevel: survey.targetLevel, selfLevel: survey.selfReportedLevel,
      duration: survey.studyDurationMonths, minutes: survey.dailyStudyMinutes };
    Object.keys(values).forEach(function (name) {
      form.querySelectorAll('input[name="' + name + '"]').forEach(function (input) {
        if (input.disabled) return; // N2/N1 target bị khóa (đang phát triển) — không pre-check để tránh kẹt
        input.checked = String(input.value) === String(values[name]);
      });
    });
    var examDateInput = document.getElementById('surveyExamDateInput');
    if (examDateInput) {
      examDateInput.value = survey.examDate ? String(survey.examDate).substring(0, 10) : '';
    }
    var focus = Array.isArray(survey.focusSkills) ? survey.focusSkills : [];
    form.querySelectorAll('input[name="focusSkills"]').forEach(function (input) { input.checked = focus.indexOf(input.value) >= 0; });
    limitFocusSkills();
  }

  /** F1-5: at most two focus skills — the third box is disabled until one is unticked. */
  function limitFocusSkills() {
    var boxes = form.querySelectorAll('input[name="focusSkills"]');
    var ticked = Array.prototype.filter.call(boxes, function (box) { return box.checked; }).length;
    boxes.forEach(function (box) { box.disabled = !box.checked && ticked >= 2; });
  }
  form.addEventListener('change', function (event) {
    if (event.target && event.target.name === 'focusSkills') limitFocusSkills();
  });

  async function beginTest(survey) {
    startTest.disabled = true;
    var startLabel = startTest.querySelector('span').textContent;
    startTest.querySelector('span').textContent = 'Đang tạo bài...';
    try {
      // A path started from zero can be reassessed at N5 without changing its saved survey.
      var testSurvey = retakeParam && activePathCount > 0 && survey.goal === 'JLPT'
          && survey.selfReportedLevel === 'FROM_ZERO'
        ? Object.assign({}, survey, { selfReportedLevel: 'N5' }) : survey;
      var test = await api('/api/assessment/smart-tests', { method: 'POST', body: JSON.stringify(testSurvey) });
      localStorage.setItem(ACTIVE_ATTEMPT_KEY, test.attemptId);
      window.location.assign('/smart-test');
    } catch (error) {
      showError(error.message);
      // QA 27/11 ST1: the label stayed "Đang tạo bài..." after an error
      startTest.querySelector('span').textContent = startLabel;
    }
    finally { startTest.disabled = false; }
  }

  startTest.addEventListener('click', function () { if (savedSurvey) beginTest(savedSurvey); });
  goHome.addEventListener('click', async function () {
    if (!noTest) return window.location.assign('/');
    // [JLAS-W0108] JLPT path on: the path's own start route decides (confirm FROM_ZERO, resume, …).
    if (afterSurveyTarget) return window.location.assign(afterSurveyTarget);
    // [JLAS-W0108] Owner 07/11: only the new paths remain; /learning routes to the JLPT or communication path.
    window.location.assign('/learning');
  });
  /** Owner 17/11 (mentor review): changing the main goal says up front what happens to the current paths. */
  function showGoalChangeNote() {
    var slide = form.querySelector('[data-survey-step="goal"]');
    if (!slide || slide.querySelector('.survey-goal-change')) return;
    var note = document.createElement('div');
    note.className = 'survey-goal-change';
    note.setAttribute('role', 'note');
    note.setAttribute('data-notice-keep', '');
    note.innerHTML = '<strong>Đổi mục tiêu học</strong> '
      + '<span data-goal-change-detail>Lộ trình đang học giữ nguyên. Khi đủ 2 lộ trình, bạn cần chọn một lộ trình để tạm dừng trước khi thêm.</span>';
    slide.appendChild(note); // owner 10/12: under the choices, so the question keeps the mockup header (fox + title)
    api('/api/learning/comm/goals/overview').then(function (v) {
      var parts = [];
      if (v && v.main) parts.push('Đang học: ' + (v.main.kind === 'JLPT' ? 'JLPT ' : 'Giao tiếp · ') + v.main.nameVi + '.');
      parts.push('Lộ trình cũ giữ nguyên. Nếu đã đủ 2, hãy tạm dừng một lộ trình trước khi thêm.');
      var d = note.querySelector('[data-goal-change-detail]');
      if (d) d.textContent = ' ' + parts.join(' ');
    }, function () { /* the short note stays */ });
  }

  function openWizard(startStep) {
    if (activePathCount > 0 && editParam !== 'goal' && !addingPath) {
      window.location.assign('/learning/my');
      return;
    }
    if (savedSurvey) fillSurvey(savedSurvey);
    // An old answer only the legacy survey offers (duration 3 "Dưới 6 tháng") stays visible so the step reads answered.
    if (jpathOn) {
      form.querySelectorAll('.survey-option[data-legacy-only]').forEach(function (option) {
        if (option.querySelector('input:checked')) option.hidden = false;
      });
    }
    applyEntryStatus();
    if (editParam === 'goal') showGoalChangeNote();
    // owner 10/12: the goal being studied cannot be picked again — block it on the first step,
    // not after every step with "Lộ trình đang học không đổi qua khảo sát".
    if (editParam === 'goal' && activePathCount > 0 && savedSurvey && !addingPath) {
      var same = form.querySelector('input[name="goal"][value="' + savedSurvey.goal + '"]');
      if (same) {
        same.checked = false;
        same.disabled = true;
        var opt = same.closest('.survey-option');
        if (opt && !opt.querySelector('.survey-option__now')) {
          opt.classList.add('survey-option--off');
          opt.setAttribute('title', 'Đang học · chỉnh trong Cài đặt lộ trình');
          var tag = document.createElement('small');
          tag.className = 'survey-option__now';
          tag.textContent = 'Đang học';
          (opt.querySelector('strong') || opt).insertAdjacentElement('afterend', tag);
        }
      }
    }
    invitation.hidden = true;
    form.hidden = false;
    progressHeader.hidden = false;
    backButton.hidden = false;
    wizard.classList.remove('survey-wizard--invitation');
    currentIndex = startStep ? Math.max(0, stepIndex(startStep)) : 0;
    render();
  }
  document.getElementById('surveyEdit').addEventListener('click', function () { openWizard(null); });

  slides.forEach(function (slide) {
    slide.querySelectorAll('input').forEach(function (input) {
      input.addEventListener('change', function () {
        if (input.name === 'kanaChoice') kanaAutoFilled = false;
        if (input.name === 'duration') prefillKana();
        if (input.name === 'studied' || input.name === 'goal' || input.name === 'selfLevel'
          || input.name === 'targetLevel' || input.name === 'review' || input.name === 'commOffer') {
          render();
        } else {
          nextButton.disabled = !hasAnswer(currentSlide());
        }
        if (input.type === 'radio') window.setTimeout(function () { if (!nextButton.disabled) nextButton.focus(); }, 120);
      });
    });
  });

  function validateTargetExamDate() {
    var examInput = document.getElementById('surveyExamDateInput');
    var errEl = document.getElementById('surveyExamDateError');
    if (!examInput) return true;
    var rawDate = examInput.value ? examInput.value.trim() : '';
    if (!rawDate) {
      if (errEl) { errEl.textContent = ''; errEl.hidden = true; }
      return true;
    }
    var constraints = getExamDateConstraints();
    if (/^\d{4}-\d{2}-\d{2}$/.test(rawDate) && rawDate >= constraints.min && rawDate <= constraints.max) {
      if (errEl) { errEl.textContent = ''; errEl.hidden = true; }
      return true;
    }
    if (errEl) {
      errEl.textContent = rawDate < constraints.min
        ? 'Ngày thi dự kiến phải từ ngày mai trở đi.'
        : 'Ngày thi dự kiến chỉ được chọn trong vòng 3 năm tới.';
      errEl.hidden = false;
    }
    return false;
  }

  backButton.addEventListener('click', function () { if (currentIndex > 0) { currentIndex--; render(); } });
  nextButton.addEventListener('click', async function () {
    var activeSlides = visibleSlides();
    var curSlide = activeSlides[currentIndex];
    if (!hasAnswer(curSlide)) return;
    if (curSlide && curSlide.dataset.surveyStep === 'target' && !validateTargetExamDate()) {
      var badDateInput = document.getElementById('surveyExamDateInput');
      if (badDateInput) badDateInput.focus();
      return;
    }
    if (currentIndex < activeSlides.length - 1) { currentIndex++; render(); return; }
    // owner 01/12: "vững rồi" → a communication goal goes to its survey; "Không" shows the tools and ends here
    if (curSlide && curSlide.dataset.surveyStep === 'commOffer') {
      var offer = checkedValue('commOffer');
      if (offer === 'NONE') {
        curSlide.querySelector('[data-comm-offer]').hidden = true;
        curSlide.querySelector('[data-survey-tools]').hidden = false;
        curSlide.querySelector('h1').textContent = 'Bạn đã vững cấp này';
        nextButton.hidden = true;
        return;
      }
      var goalInput = form.querySelector('input[name="goal"][value="' + offer + '"]');
      if (!goalInput) return;
      goalInput.checked = true;
      currentIndex = 0;
      render();
      nextButton.click();
      return;
    }
    var body = buildSurveyBody(form);
    if (activePathCount >= 2 && savedSurvey) {
      showError('Bạn đang học đủ 2 lộ trình. Hãy tạm dừng một lộ trình trước khi thêm.');
      return;
    }
    if (addingPath && body.goal === 'JLPT' && activeJlptPaths.length) {
      var levels = ['N5', 'N4', 'N3', 'N2', 'N1'];
      var start = levels.indexOf(body.selfReportedLevel), target = levels.indexOf(body.targetLevel);
      var overlaps = activeJlptPaths.some(function (p) {
        return start <= levels.indexOf(p.targetLevel) && levels.indexOf(p.openLevel) <= target;
      });
      if (overlaps) {
        showError('Cấp này đã thuộc lộ trình JLPT khác.');
        return;
      }
    }
    if (activePathCount > 0 && savedSurvey && body.goal === savedSurvey.goal && !addingPath) {
      showError('Lộ trình đang học không đổi qua khảo sát. Hãy chỉnh trong Cài đặt lộ trình.');
      return;
    }
    // [JLAS-W0108] Preflight C37: entry answers are saved only for a JLPT goal with the path on.
    var preference = null;
    if (jpathOn && Flow && body.goal === 'JLPT') {
      var studiedNow = checkedValue('studied')
        || (savedSurvey ? (savedSurvey.selfReportedLevel === 'FROM_ZERO' ? 'NO' : 'YES') : null);
      // owner 01/12: N4 and up are not asked about the kana — never keep a pre-filled REVIEW across a level change
      var asksKanaStep = !Flow.asksKana || Flow.asksKana(body.selfReportedLevel);
      var kanaNow = asksKanaStep
        ? (checkedValue('kanaChoice') || (entryStatus && entryStatus.kanaChoice) || null)
        : 'REMEMBER';
      preference = Flow.buildPreferenceBody({ studied: studiedNow, kanaChoice: kanaNow,
        skillDays: dayState.skillDays, restDays: dayState.restDays });
      if (preference.error) {
        var missing = preference.error === 'kana' ? 'kana' : 'days';
        currentIndex = Math.max(0, stepIndex(missing));
        render();
        showError(missing === 'kana' ? 'Hãy chọn có ôn lại bảng chữ cái hay không.' : 'Hãy chọn đúng 2 ngày kỹ năng.');
        return;
      }
    }
    nextButton.disabled = true; nextButton.querySelector('span').textContent = 'Đang lưu khảo sát...';
    try {
      // ?edit=days only asks the week plan: the saved survey stays as it is (re-posting it failed on unfilled steps)
      var saveAddDraft = addingPath && body.goal === 'JLPT';
      var data = saveAddDraft
        ? { survey: await api('/api/learning/jlpt/add-draft', { method: 'POST',
          body: JSON.stringify({ survey: body, preference: preference, review: checkedValue('review') }) }) }
        : editParam === 'days' && savedSurvey && preference
        ? { survey: savedSurvey }
        : await api('/api/assessment/survey', { method: 'POST', body: JSON.stringify(body) });
      if (preference && !saveAddDraft) {
        entryStatus = await api('/api/learning/jlpt/entry-preferences', { method: 'PUT', body: JSON.stringify(preference) });
      }
      showInvitation(data.survey, true);
    }
    catch (error) {
      var msg = error && error.message ? error.message : '';
      if (msg.indexOf('Ngày thi') !== -1 || msg.indexOf('examDate') !== -1) {
        var errEl = document.getElementById('surveyExamDateError');
        if (errEl) {
          errEl.textContent = msg;
          errEl.hidden = false;
        }
        var active = visibleSlides();
        var targetIndex = -1;
        for (var i = 0; i < active.length; i++) {
          if (active[i].dataset.surveyStep === 'target') {
            targetIndex = i;
            break;
          }
        }
        if (targetIndex !== -1) {
          currentIndex = targetIndex;
          render();
        }
        var examDateInput = document.getElementById('surveyExamDateInput');
        if (examDateInput) examDateInput.focus();
      } else {
        showError(msg);
      }
    }
    finally { nextButton.disabled = false; nextButton.querySelector('span').textContent = 'Hoàn thành khảo sát'; }
  });
  var examDateInput = document.getElementById('surveyExamDateInput');
  if (examDateInput) {
    initExamDateConstraints(examDateInput);
    examDateInput.addEventListener('input', function () {
      var errEl = document.getElementById('surveyExamDateError');
      if (errEl) {
        errEl.textContent = '';
        errEl.hidden = true;
      }
    });
    examDateInput.addEventListener('change', validateTargetExamDate);
  }
  function httpFetch(url, options) {
    var fn = (typeof window !== 'undefined' && typeof window.fetch === 'function')
      ? window.fetch.bind(window)
      : (typeof fetch === 'function' ? fetch : null);
    return fn ? fn(url, options) : Promise.reject(new Error('Không thể kết nối tới máy chủ.'));
  }

  function finishLoading() {
    if (loading) loading.hidden = true;
  }

  function showFormReady() {
    finishLoading();
    if (form) form.hidden = false;
    if (progressHeader) progressHeader.hidden = false;
    render();
  }

  function initSurvey() {
    var canFetch = (typeof window !== 'undefined' && typeof window.fetch === 'function') || typeof fetch === 'function';
    if (!canFetch) {
      applyFlagVisibility();
      setupDayPicker();
      showFormReady();
      return Promise.resolve();
    }
    var configPromise = Flow
      ? api('/api/learning/jlpt/config').then(function (config) {
          if (config) jpathConfig = config;
        }).catch(function () { jpathConfig = { enabled: false }; })
      : Promise.resolve();
    var commPromise = Flow
      ? httpFetch('/api/learning/comm/goals', { headers: window.JlasAuth.authHeaders() })
          .then(function (r) { commOn = !!(r && r.ok); }, function () { commOn = false; })
      : Promise.resolve();
    var surveyPromise = api('/api/assessment/survey').catch(function (error) { return { __error: error }; });
    var entryPromise = Flow
      ? api('/api/learning/jlpt/entry-status').catch(function () { return null; })
      : Promise.resolve(null);
    var pathsPromise = api('/api/learning/my-paths').catch(function () { return null; });

    return Promise.all([configPromise, commPromise, surveyPromise, entryPromise, pathsPromise]).then(function (results) {
      jpathOn = Boolean(jpathConfig && jpathConfig.enabled);
      var surveyRes = results[2];
      entryStatus = jpathOn ? (results[3] || null) : null;
      activePathCount = results[4] && Number(results[4].activeCount) || 0;
      activeJlptPaths = results[4] && Array.isArray(results[4].paths)
        ? results[4].paths.filter(function (p) { return p.kind === 'JLPT' && (p.status === 'ACTIVE' || p.status === 'PAUSED'); }) : [];
      if (entryStatus && entryStatus.pathStatus === 'ACTIVE') activePathCount = Math.max(1, activePathCount);
      // answers are locked while a path runs (openWizard only redirects), so do not offer to edit them
      if (activePathCount > 0 && editParam !== 'goal' && !addingPath) document.getElementById('surveyEdit').hidden = true;

      if (addingPath && activePathCount >= 2) {
        finishLoading();
        document.getElementById('inviteTitle').textContent = 'Đang học đủ 2 lộ trình';
        document.getElementById('inviteText').textContent = 'Tạm dừng một lộ trình trước khi thêm.';
        startTest.hidden = true;
        document.getElementById('surveyEdit').hidden = true;
        goHome.textContent = 'Mở Lộ trình của tôi';
        noTest = true;
        afterSurveyTarget = '/learning/my';
        form.hidden = true;
        progressHeader.hidden = true;
        invitation.hidden = false;
        return;
      }

      applyFlagVisibility();
      setupDayPicker();

      if (surveyRes && surveyRes.__error) {
        showFormReady();
        showError(surveyRes.__error.message);
        return;
      }

      var survey = surveyRes && surveyRes.completed && surveyRes.survey ? surveyRes.survey : null;
      // ?edit=1|goal (settings: restart / change goal) and ?edit=days (start route without entry answers, C7).
      var startStep = addingPath ? 'goal' : jpathOn && Flow ? Flow.editStartStep(editParam, {
        studied: survey ? (survey.selfReportedLevel === 'FROM_ZERO' ? 'NO' : 'YES') : null,
        kanaChoice: entryStatus && entryStatus.preferenceDone ? entryStatus.kanaChoice : null
      }) : null;
      if (survey) savedSurvey = survey;
      if (startStep && (addingPath || !(activePathCount > 0 && editParam !== 'goal'))) {
        finishLoading();
        openWizard(startStep);
      } else if (survey && !retakeParam && !addingPath && !(activePathCount > 0 && editParam)
          && entryStatus && entryStatus.smartTest && entryStatus.smartTest.status === 'IN_PROGRESS'
          && entryStatus.smartTest.attemptId) {
        // A paused test keeps its answers in the database; reopen the server's next unanswered question.
        window.location.replace('/smart-test?attempt=' + encodeURIComponent(entryStatus.smartTest.attemptId));
      } else if (survey && !retakeParam && !(activePathCount > 0 && editParam) && entryStatus && entryStatus.smartTest
          && entryStatus.smartTest.status === 'SUBMITTED' && entryStatus.smartTest.attemptId) {
        // owner 23/11: a learner who already took Smart Test sees that result first, not the start card
        window.location.replace('/smart-test?attempt=' + encodeURIComponent(entryStatus.smartTest.attemptId));
      } else if (survey) {
        finishLoading();
        showInvitation(survey);
      } else {
        showFormReady();
      }
    });
  }

  var initReady = initSurvey();

  if (typeof module !== 'undefined' && module.exports) {
    module.exports = {
      buildSurveyBody: buildSurveyBody,
      getVietnamToday: getVietnamToday,
      formatDateISO: formatDateISO,
      getExamDateConstraints: getExamDateConstraints,
      initExamDateConstraints: initExamDateConstraints,
      fillSurvey: fillSurvey,
      entrySummaryRows: entrySummaryRows,
      ready: initReady
    };
  }
})();
