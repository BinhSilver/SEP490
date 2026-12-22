/* [JLAS-W0108] jpath-confirm.js — confirmation screen before a JLPT path is created (/learning/jlpt/confirm).
 *
 * window.JpathConfirm (pure helpers, tested with node --test):
 *   END_TEST_TEXT                 text of the "Kết thúc" dialog for an unfinished Smart Test
 *   paceLine(pace)                {tone:'ok'|'warn'|'block', text}; blocked wins, then late / over budget / any warning
 *   suggestionLabel(s)            button text of a MORE_MINUTES / LATER_EXAM / LOWER_TARGET suggestion
 *   initialState(view)            editable state from GET /confirmation
 *   setWords / applySuggestion    new state, never mutate. Owner 22/11 (F230): the learner picks WORDS per day; Kanji
 *                                 and grammar per day come back from the server (pace.balanced) so all three finish on
 *                                 the same day; the minutes sent are the option that holds that many words
 *   wordOptions(bounds, current)  words-per-day choices inside the level's limits
 *   minutesForWords(words, opts)  smallest minute option whose recommendation reaches that many words
 *   dayLoad(state)                '20 từ + 3 Kanji + 2 ngữ pháp mỗi ngày'
 *   recommend(minutes, bounds)    slider recommendation (policy #2) clamped to the level's bounds
 *   estimateBody(state) / createBody(state)    bodies of POST /estimate and POST /paths
 *   canCreate(state)              false while blocked, a Smart Test is unfinished, an estimate is pending or failed,
 *                                 saving, the exam date has passed, or the 2 skill days are not picked
 *   lockReason(state)             why create is locked ('' when it is not)
 *   examLimits(todayIso)          {min: tomorrow, max: today + 3 years} for the exam date input
 *   visibleWarnings(pace)         pace warnings shown here (EXAM_DATE_PASSED is replaced by the lock reason)
 *   confirmationUrl(source, id), endTestUrl(id), formatDate(iso)
 *   mount(root, deps)             draws the screen into the page skeleton; every text goes through textContent.
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.JpathConfirm = api;
  if (root && root.document && typeof root.document.addEventListener === 'function') {
    var start = function () {
      var el = root.document.querySelector('[data-jpath-confirm]');
      if (el) api.mount(el, {});
    };
    if (root.document.readyState === 'loading') root.document.addEventListener('DOMContentLoaded', start);
    else start();
  }
})(typeof window !== 'undefined' ? window : null, function (root) {
  'use strict';

  var END_TEST_TEXT = 'Nếu kết thúc, bạn sẽ được tính ở cấp thấp nhất (N5), như chưa học gì';
  var SOURCES = ['SMART_TEST', 'FROM_ZERO', 'ABANDONED_TEST', 'ADD_PATH'];
  var SLIDERS = [
    { key: 'vocab', tab: 'VOCAB', label: 'Từ vựng', unit: 'từ' },
    { key: 'kanji', tab: 'KANJI', label: 'Kanji', unit: 'chữ' },
    { key: 'grammar', tab: 'GRAMMAR', label: 'Ngữ pháp', unit: 'mẫu' }
  ];
  // Share of the daily minutes and minutes per unit of each slider (policy #1/#2). Source of truth:
  // JpathPacingEngine.recommend (VOCAB_SHARE / VOCAB_MIN …); keep these numbers in step with it.
  var SHARE = { vocab: [0.40, 0.6], kanji: [0.33, 1.25], grammar: [0.27, 4.0] };
  var WORD_OPTIONS = [5, 10, 15, 20, 25, 30, 40, 50];
  var MINUTE_OPTIONS = [15, 20, 30, 45, 60, 90, 120, 180];
  var ATTEMPT_KEY = 'jlasSmartTestAttemptId';
  var DEBOUNCE_MS = 300;
  var MSG_LOAD_FAILED = 'Không tải được màn xác nhận. Thử tải lại trang.';
  var MSG_EXAM_PASSED = 'Ngày thi đã qua — chọn ngày khác hoặc bỏ ngày thi';
  var MSG_ESTIMATE_FAILED = 'Chưa tính được ngày xong dự kiến. Đổi một lựa chọn để thử lại.';

  function formatDate(iso) {
    if (typeof iso !== 'string') return '';
    var m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso);
    return m ? m[3] + '/' + m[2] + '/' + m[1] : '';
  }

  function paceLine(pace) {
    if (!pace) return { tone: 'warn', text: 'Chưa tính được ngày xong dự kiến.' };
    var text = pace.messageVi || '';
    if (pace.blocked) return { tone: 'block', text: text };
    var warned = pace.late || pace.overBudget || (Array.isArray(pace.warnings) && pace.warnings.length > 0);
    return { tone: warned ? 'warn' : 'ok', text: text };
  }

  function finishPart(iso) {
    var date = formatDate(iso);
    return date ? ' → xong ' + date : '';
  }

  function pad(n) { return (n < 10 ? '0' : '') + n; }

  function isoDate(y, m, d) { return y + '-' + pad(m) + '-' + pad(d); }

  function daysIn(y, m) { return new Date(Date.UTC(y, m, 0)).getUTCDate(); }

  /** Exam date input limits from the learner's today (YYYY-MM-DD): (today, today + 3 years], like the server. */
  function examLimits(todayIso) {
    var m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(todayIso || '');
    if (!m) return { min: '', max: '' };
    var y = +m[1];
    var mo = +m[2];
    var d = +m[3];
    var next = d < daysIn(y, mo) ? isoDate(y, mo, d + 1) : (mo < 12 ? isoDate(y, mo + 1, 1) : isoDate(y + 1, 1, 1));
    return { min: next, max: isoDate(y + 3, mo, Math.min(d, daysIn(y + 3, mo))) };
  }

  function examPassed(state) {
    return !!(state && state.examDate && state.pace && Array.isArray(state.pace.warnings)
      && state.pace.warnings.some(function (w) { return w && w.code === 'EXAM_DATE_PASSED'; }));
  }

  function visibleWarnings(pace) {
    return (pace && Array.isArray(pace.warnings) ? pace.warnings : []).filter(function (w) {
      return w && w.messageVi && w.code !== 'EXAM_DATE_PASSED';
    });
  }

  function suggestionLabel(s) {
    if (!s) return '';
    switch (s.kind) {
      case 'MORE_WORDS': return 'Học ' + s.words + ' từ mỗi ngày' + finishPart(s.finish);
      case 'LATER_EXAM': return 'Thi kỳ ' + formatDate(s.examDate);
      case 'LOWER_TARGET': return 'Thi ' + s.level + ' trước' + finishPart(s.finish);
      default: return '';
    }
  }

  function bound(bounds, tab) {
    var b = bounds && bounds[tab];
    return b && typeof b.min === 'number' && typeof b.max === 'number' ? b : { min: 0, max: 999 };
  }

  function clamp(value, b) {
    return Math.max(b.min, Math.min(b.max, value));
  }

  var DAY_VI = { MON: 'T2', TUE: 'T3', WED: 'T4', THU: 'T5', FRI: 'T6', SAT: 'T7', SUN: 'CN' };

  /** One line with what the survey already answered (owner 07/11: not asked again; "Đổi" opens the fields). */
  function planSummary(state) {
    if (!state) return '';
    var parts = [];
    if (state.targetLevel) parts.push('Mục tiêu ' + state.targetLevel);
    parts.push(state.examDate ? 'Thi ' + formatDate(state.examDate) : 'Chưa có ngày thi');
    if (state.sliders && state.sliders.vocab) parts.push(state.sliders.vocab + ' từ mỗi ngày');
    if (state.view && state.view.smartTest && state.view.source === 'SMART_TEST') {
      var baseline = recommend(state.view.dailyMinutes, state.view.bounds).vocab;
      var suggested = state.view.sliders && state.view.sliders.vocab;
      if (suggested !== baseline) parts.push('Nhịp gợi ý từ kết quả Smart Test');
    }
    var skillCodes = list(state.skillDays).slice();
    var third = state.view && state.view.extraSkillDayConsent === true ? state.view.proposedThirdSkillDay : null;
    if (third && skillCodes.indexOf(third) < 0 && list(state.restDays).indexOf(third) < 0) skillCodes.push(third);
    var skill = skillCodes.map(function (d) { return DAY_VI[d] || d; });
    if (skill.length) parts.push('Kỹ năng ' + skill.join(', '));
    var rest = list(state.restDays).map(function (d) { return DAY_VI[d] || d; });
    if (rest.length) parts.push('Nghỉ ' + rest.join(', '));
    return parts.join(' · ');
  }

  function recommend(minutes, bounds) {
    var out = {};
    SLIDERS.forEach(function (s) {
      out[s.key] = clamp(Math.round(SHARE[s.key][0] * minutes / SHARE[s.key][1]), bound(bounds, s.tab));
    });
    return out;
  }

  function list(value) {
    return Array.isArray(value) ? value.slice() : [];
  }

  function initialState(view) {
    return withBalanced(baseState(view), view && view.pace);
  }

  function baseState(view) {
    var v = view || {};
    var sliders = v.sliders || {};
    return {
      view: v,
      source: v.source,
      assessmentAttemptId: v.assessmentAttemptId == null ? null : v.assessmentAttemptId,
      openLevel: v.openLevel,
      kanaTab: !!v.kanaTab,
      targetLevel: v.targetLevel,
      examDate: v.examDate || '',
      dailyMinutes: v.dailyMinutes,
      skillDays: list(v.skillDays),
      restDays: list(v.restDays),
      sliders: { vocab: sliders.vocab, kanji: sliders.kanji, grammar: sliders.grammar },
      mode: v.suggestion && v.suggestion.mode ? v.suggestion.mode : 'COMBINED',
      pace: v.pace || null,
      pending: false,
      saving: false,
      estimateFailed: false
    };
  }

  function with_(state, changes) {
    var next = {};
    Object.keys(state).forEach(function (k) { next[k] = state[k]; });
    Object.keys(changes).forEach(function (k) { next[k] = changes[k]; });
    return next;
  }

  function wordOptions(bounds, current) {
    var b = bound(bounds, 'VOCAB');
    var out = WORD_OPTIONS.filter(function (w) { return w >= b.min && w <= b.max; });
    var c = Number(current);
    if (isFinite(c) && c >= b.min && c <= b.max && out.indexOf(c) < 0) out.push(c);
    return out.sort(function (x, y) { return x - y; });
  }

  /** Smallest minute option whose recommended words (policy #2) reach {@code words}; the largest when none does. */
  function minutesForWords(words, options) {
    var opts = Array.isArray(options) && options.length ? options : MINUTE_OPTIONS;
    for (var i = 0; i < opts.length; i++) {
      if (Math.round(SHARE.vocab[0] * opts[i] / SHARE.vocab[1]) >= words) return opts[i];
    }
    return opts[opts.length - 1];
  }

  function setWords(state, value) {
    var number = Number(value);
    if (!isFinite(number) || number <= 0) return with_(state, {});
    var vocab = clamp(Math.round(number), bound(state.view && state.view.bounds, 'VOCAB'));
    return with_(state, {
      dailyMinutes: minutesForWords(vocab, state.view && state.view.minuteOptions),
      sliders: { vocab: vocab, kanji: state.sliders.kanji, grammar: state.sliders.grammar }
    });
  }

  /** Kanji and grammar per day the server balanced with the words (they finish together); null before an estimate. */
  function withBalanced(state, pace) {
    var b = pace && pace.balanced;
    if (!b || typeof b.kanji !== 'number' || typeof b.grammar !== 'number') return state;
    return with_(state, { sliders: { vocab: state.sliders.vocab, kanji: b.kanji, grammar: b.grammar } });
  }

  function dayLoad(state) {
    var s = state && state.sliders;
    if (!s || s.vocab == null) return '';
    return s.vocab + ' từ + ' + s.kanji + ' Kanji + ' + s.grammar + ' ngữ pháp mỗi ngày';
  }

  function applySuggestion(state, s) {
    if (!s) return with_(state, {});
    if (s.kind === 'MORE_WORDS' && s.words) return setWords(state, s.words);
    if (s.kind === 'LATER_EXAM' && s.examDate) return with_(state, { examDate: s.examDate });
    if (s.kind === 'LOWER_TARGET' && s.level) return with_(state, { targetLevel: s.level });
    return with_(state, {});
  }

  function sliderBody(state) {
    return { vocab: state.sliders.vocab, kanji: state.sliders.kanji, grammar: state.sliders.grammar };
  }

  function estimateBody(state) {
    return {
      source: state.source, assessmentAttemptId: state.assessmentAttemptId,
      openLevel: state.openLevel, targetLevel: state.targetLevel, examDate: state.examDate || null,
      dailyMinutes: state.dailyMinutes, skillDays: list(state.skillDays), restDays: list(state.restDays),
      sliders: sliderBody(state), kanaTab: !!state.kanaTab, mode: state.mode
    };
  }

  function createBody(state) {
    return {
      source: state.source, assessmentAttemptId: state.assessmentAttemptId == null ? null : state.assessmentAttemptId,
      targetLevel: state.targetLevel, examDate: state.examDate || null, dailyMinutes: state.dailyMinutes,
      skillDays: list(state.skillDays), restDays: list(state.restDays), sliders: sliderBody(state), mode: state.mode
    };
  }

  function canCreate(state) {
    if (!state || !state.view || !state.pace) return false;
    if (entryLock(state.view)) return false;
    if (state.view.premiumNeeded) return false;
    if (state.view.pathSlotsFull) return false;
    if (state.view.smartTestInProgress || state.pace.blocked) return false;
    if (state.pending || state.saving || state.estimateFailed || examPassed(state)) return false;
    return Array.isArray(state.skillDays) && state.skillDays.length === 2;
  }

  // owner 29/11: every path that starts at N4–N1 needs Cao cấp; said before "Tạo lộ trình", not after
  var MSG_PREMIUM = 'Lộ trình bắt đầu từ N4 trở lên cần gói Cao cấp. Nâng cấp để tạo lộ trình.';

  /** Why "Tạo lộ trình" is locked, or '' when it is not. */
  function lockReason(state) {
    if (!state || !state.view) return '';
    if (state.view.premiumNeeded) return MSG_PREMIUM;
    if (state.view.pathSlotsFull) return 'Bạn đang học đủ 2 lộ trình. Tạm dừng một lộ trình trong Lộ trình của tôi trước khi tạo mới.';
    if (entryLock(state.view)) return entryLock(state.view);
    if (state.view.smartTestInProgress) return 'Hãy làm tiếp hoặc kết thúc bài Smart Test trước khi tạo lộ trình.';
    if (!Array.isArray(state.skillDays) || state.skillDays.length !== 2) return 'Chọn đủ 2 ngày kỹ năng.';
    if (state.pending) return 'Đang tính lại ngày xong dự kiến…';
    if (state.saving) return 'Đang tạo lộ trình…';
    if (state.estimateFailed) return MSG_ESTIMATE_FAILED;
    if (examPassed(state)) return MSG_EXAM_PASSED;
    if (state.pace && state.pace.blocked) return 'Đích quá gấp. Chọn một gợi ý ở trên hoặc đổi đích để tạo lộ trình.';
    return '';
  }

  function entryLock(view) {
    var d = view.entryDecision;
    if (!d) return '';
    if (d.requiresCompletion) return 'Hãy hoàn thành Smart Test đủ năm kỹ năng để xác định cấp bắt đầu.';
    if (d.keepTargetOffered && view.reinforcementConsent == null)
      return 'Hãy chọn học cấp thấp hơn trước hoặc vẫn học cấp mục tiêu.';
    if ((view.readingScore != null && view.readingScore < 50 || view.listeningScore != null && view.listeningScore < 50)
      && view.extraSkillDayConsent == null) return 'Hãy đồng ý hoặc từ chối đề xuất ngày kỹ năng thứ ba.';
    return '';
  }

  function confirmationUrl(source, attemptId, targetLevel) {
    var s = SOURCES.indexOf(source) >= 0 ? source : 'FROM_ZERO';
    var url = '/api/learning/jlpt/confirmation?source=' + s;
    if (attemptId != null && attemptId !== '') url += '&assessmentAttemptId=' + encodeURIComponent(attemptId);
    if (targetLevel) url += '&targetLevel=' + encodeURIComponent(targetLevel);
    return url;
  }

  function endTestUrl(attemptId) {
    return '/learning/jlpt/confirm?source=ABANDONED_TEST&assessmentAttemptId=' + encodeURIComponent(attemptId);
  }

  // ---------------------------------------------------------------------------------------------- page

  function mount(el, deps) {
    var d = deps || {};
    var win = root || {};
    var doc = el.ownerDocument;
    var api = d.api || win.JpathApi;
    var dayPicker = d.dayPicker || win.JpathDayPicker;
    var ask = d.confirm || win.JlasConfirm || function (msg) { return Promise.resolve(win.confirm(msg)); };
    var storage = d.storage || (function () { try { return win.localStorage; } catch (e) { return null; } })();
    var go = d.go || function (url) { win.location.assign(url); };
    var later = d.setTimeout || win.setTimeout.bind(win);
    var cancel = d.clearTimeout || win.clearTimeout.bind(win);

    var state = null;
    var timer = null;
    var seq = 0;

    function part(name) { return el.querySelector('[data-role="' + name + '"]'); }
    function make(tag, cls, text) {
      var node = doc.createElement(tag);
      if (cls) node.className = cls;
      if (text != null) node.textContent = text;
      return node;
    }
    function showError(message) {
      var box = part('error');
      box.textContent = message || '';
      box.hidden = !message;
      if (message && typeof box.scrollIntoView === 'function') box.scrollIntoView({ block: 'nearest' });
    }

    // ---- one-time drawing of the controls ------------------------------------------------------

    function drawSmart(view) {
      var box = part('smart');
      var st = view.smartTest;
      box.hidden = !(view.source === 'SMART_TEST' && st);
      if (box.hidden) return;
      // Owner 20/11: the path opens at the estimated overall level; the band is shown only to explain it.
      var levelText = st.estimatedLevel || st.abilityBand || 'Chưa xác định';
      if (st.estimatedLevel && st.abilityBand && st.abilityBand !== st.estimatedLevel) levelText += ' (mức ' + st.abilityBand + ')';
      part('smart-level').textContent = levelText;
      part('smart-partial').hidden = !st.partial;
      var scores = part('smart-scores');
      scores.textContent = '';
      [['Từ vựng', st.vocabScore], ['Kanji', st.kanjiScore], ['Ngữ pháp', st.grammarScore]].forEach(function (p) {
        var item = make('li', 'jp-confirm-score');
        item.appendChild(make('span', 'jp-confirm-score__label', p[0]));
        item.appendChild(make('strong', 'jp-confirm-score__value', p[1] == null ? '—' : String(p[1])));
        scores.appendChild(item);
      });
      part('smart-notebook').textContent = st.notebookCount + ' mục vào sổ tay điểm yếu';
    }

    var entryOpen = false;
    function drawEntry(view) {
      var box = part('entry-proposals');
      if (!box) return;
      box.textContent = '';
      var d = view.entryDecision;
      box.hidden = !d;
      if (!d) return;
      // owner 01/12 (1-1-1): one title, one line, one button; an unfinished test says it once (its own card)
      if (d.requiresCompletion) {
        if (view.smartTestInProgress) { box.hidden = true; return; }
        box.appendChild(make('h2', 'jp-confirm-card__title', 'Cần làm Smart Test'));
        box.appendChild(make('p', '', 'Smart Test tìm cấp bắt đầu của bạn.'));
        var resume = make('a', 'jp-confirm-btn jp-confirm-btn--primary', 'Làm Smart Test');
        resume.href = '/assessment/smart-test'; box.appendChild(resume); return;
      }
      box.appendChild(make('h2', 'jp-confirm-card__title', 'Đề xuất'));
      box.appendChild(make('p', '', 'Kết quả ' + d.assessedLevel + ' · học từ ' + view.openLevel + ' · đích ' + d.targetLevel + '.'));
      // owner 02/12: chosen in the Smart Test dialog → one line here, the full choices only after "Đổi"
      var rlWeak = view.readingScore != null && view.readingScore < 50 || view.listeningScore != null && view.listeningScore < 50;
      var answered = (!d.keepTargetOffered || view.reinforcementConsent != null) && (!rlWeak || view.extraSkillDayConsent != null);
      if (answered && (d.keepTargetOffered || rlWeak) && !entryOpen) {
        var bits = [];
        if (d.keepTargetOffered) bits.push(view.reinforcementConsent ? 'Bắt đầu ở ' + view.openLevel : 'Học ' + d.reinforcementLevel + ' trước');
        if (rlWeak) bits.push(view.extraSkillDayConsent ? 'thêm 1 buổi Đọc·Nghe' : 'không thêm buổi Đọc·Nghe');
        var line = make('p', '', 'Bạn đã chọn: ' + bits.join(' · ') + '. ');
        var edit = make('button', 'jp-link-btn', 'Đổi');
        edit.type = 'button';
        edit.addEventListener('click', function () { entryOpen = true; drawEntry(view); });
        line.appendChild(edit);
        box.appendChild(line);
      }
      var labels = {VOCAB:'Từ vựng', KANJI:'Kanji', GRAMMAR:'Ngữ pháp'};
      var weak = d.weakSkills || [];
      var warm = d.warmupSkills || [];
      var names = function (xs) { return xs.map(function(k){return labels[k] || k;}).join(', '); };
      // owner 28/11 warm-up library: one plain line for what the learner will do
      if (d.keepTargetOffered && (!answered || entryOpen)) box.appendChild(make('p', '', 'Nền ' + d.reinforcementLevel + ' còn yếu' + (weak.length ? ' (' + names(weak) + ')' : '')
        + '. Nên học ' + d.reinforcementLevel + ' trước. Nếu bắt đầu ở ' + d.nextLevel
        + ', làm Khởi động cả 3 kỹ năng nền ' + d.reinforcementLevel + ' trong tuần đầu.'));
      if (warm.length && view.openLevel === d.nextLevel) box.appendChild(make('p', '', 'Khởi động ' + names(warm) + ' của ' + d.reinforcementLevel
        + ': mỗi kỹ năng 20 câu, cần đúng 16, mỗi ngày 1 lượt trong tuần đầu. Thi thử ' + view.openLevel + ' mở khi đạt hết.'));
      function choice(label, key, current, yesText, noText) {
        var row = make('div', 'jp-confirm-actions');
        box.appendChild(make('p', '', label + (current == null ? ' · Chưa chọn'
          : yesText ? ' · Đã chọn: ' + (current ? yesText : noText) : current ? ' · Đã đồng ý' : ' · Đã từ chối')));
        [true, false].forEach(function(value) {
          var button = make('button', 'jp-confirm-btn', value ? (yesText || 'Đồng ý') : (noText || 'Từ chối đề xuất'));
          button.type = 'button'; button.setAttribute('aria-pressed', String(current === value));
          button.addEventListener('click', function() {
            if (state.pending || state.saving) return;
            state = with_(state, {pending:true}); update();
            var body = {assessmentAttemptId:state.assessmentAttemptId}; body[key] = value;
            api.send('PUT', '/api/learning/jlpt/entry-consent', body).then(function(c) {
              if (key === 'reinforcement') return refreshTarget(state.targetLevel);
              var v = with_(state.view, {reinforcementConsent:c.reinforcement, extraSkillDayConsent:c.extraSkillDay});
              state = with_(state, {view:v}); drawEntry(v); change(state);
            }, function(e) {state = with_(state,{pending:false}); update(); showError(e.message || MSG_LOAD_FAILED);});
          }); row.appendChild(button);
        }); box.appendChild(row);
      }
      if (d.keepTargetOffered && (!answered || entryOpen)) choice('Chọn cấp bắt đầu', 'reinforcement', view.reinforcementConsent == null ? null
        : view.reinforcementConsent, 'Bắt đầu ở ' + d.nextLevel, 'Học ' + d.reinforcementLevel + ' trước');
      if (rlWeak && (!answered || entryOpen))
        choice('Đọc ' + (view.readingScore == null ? '—' : view.readingScore + '%') + ' · Nghe '
          + (view.listeningScore == null ? '—' : view.listeningScore + '%') + ': 2 → 3 ngày kỹ năng/tuần, thêm '
          + (DAY_VI[view.proposedThirdSkillDay] || view.proposedThirdSkillDay || 'ngày còn trống')
          + ', không đổi phút/ngày và ngày nghỉ; ngày xong dự kiến tính lại bên dưới', 'extraSkillDay', view.extraSkillDayConsent);
    }

    function drawUnfinished(view) {
      var box = part('unfinished');
      box.hidden = !view.smartTestInProgress;
      if (box.hidden) return;
      part('resume-test').addEventListener('click', function () {
        try { if (storage) storage.setItem(ATTEMPT_KEY, String(view.assessmentAttemptId)); } catch (e) { /* ignore */ }
        go('/smart-test');
      });
      part('end-test').addEventListener('click', function () {
        Promise.resolve(ask(END_TEST_TEXT, { confirmText: 'Kết thúc', cancelText: 'Quay lại', label: 'Kết thúc Smart Test' }))
          .then(function (yes) { if (yes) go(endTestUrl(view.assessmentAttemptId)); });
      });
    }

    function drawPlan(view) {
      part('open-level').textContent = view.openLevel || '';
      var note = part('level-note');
      note.textContent = view.levelNoteVi || '';
      note.hidden = !view.levelNoteVi;
      part('kana-note').hidden = !view.kanaTab;

      var target = part('target');
      target.textContent = '';
      list(view.targetOptions).forEach(function (level) {
        var option = make('option', null, level);
        option.value = level;
        target.appendChild(option);
      });
      target.addEventListener('change', function () {
        if (state.source === 'SMART_TEST') refreshTarget(target.value);
        else change(with_(state, { targetLevel: target.value }));
      });

      var exam = part('exam');
      var now = new Date();
      var limits = examLimits(isoDate(now.getFullYear(), now.getMonth() + 1, now.getDate()));
      exam.min = limits.min;
      exam.max = limits.max;
      exam.addEventListener('change', function () { change(with_(state, { examDate: exam.value || '' })); });
      part('exam-clear').addEventListener('click', function () { change(with_(state, { examDate: '' })); });
      var planEdit = el.querySelector('[data-role="plan-edit"]');
      var planFields = el.querySelector('[data-role="plan-fields"]');
      if (planEdit && planFields) {
        planEdit.addEventListener('click', function () {
          planFields.hidden = !planFields.hidden;
          planEdit.setAttribute('aria-expanded', String(!planFields.hidden));
          planEdit.textContent = planFields.hidden ? 'Đổi' : 'Thu gọn';
        });
      }

      drawWords(view, state.sliders.vocab);
      var words = part('words');
      words.addEventListener('change', function () { change(setWords(state, words.value)); });

      if (dayPicker) {
        dayPicker.mount(part('days'), { skillDays: state.skillDays, restDays: state.restDays }, function (days) {
          change(with_(state, { skillDays: days.skillDays, restDays: days.restDays }));
        });
      }
    }

    function drawWords(view, vocab) {
      var words = part('words');
      words.textContent = '';
      wordOptions(view.bounds, vocab).forEach(function (w) {
        var option = make('option', null, w + ' từ');
        option.value = String(w);
        words.appendChild(option);
      });
    }

    function refreshTarget(targetLevel) {
      if (timer) cancel(timer);
      timer = null;
      seq++;
      state = with_(state, { pending: true, refreshingTarget: true });
      update();
      return api.get(confirmationUrl(state.source, state.assessmentAttemptId, targetLevel)).then(function (view) {
        var next = with_(state, { view: view, openLevel: view.openLevel, targetLevel: view.targetLevel,
          refreshingTarget: false });
        if (state.openLevel !== view.openLevel) {
          next.sliders = initialState(view).sliders;
          drawWords(view, next.sliders.vocab);
        }
        part('open-level').textContent = view.openLevel || '';
        part('level-note').textContent = view.levelNoteVi || '';
        part('level-note').hidden = !view.levelNoteVi;
        entryOpen = false;
        drawEntry(view);
        change(next);
      }, function (e) {
        state = with_(state, { pending: false, refreshingTarget: false, estimateFailed: true });
        update();
        showError(e.message || MSG_LOAD_FAILED);
      });
    }

    // ---- updates after each change -------------------------------------------------------------

    function update() {
      var view = state.view;
      var target = part('target');
      if (list(view.targetOptions).indexOf(state.targetLevel) < 0 && state.targetLevel) {
        var extra = make('option', null, state.targetLevel);
        extra.value = state.targetLevel;
        target.appendChild(extra);
      }
      target.value = state.targetLevel || '';
      target.disabled = !!state.refreshingTarget;
      part('exam').value = state.examDate || '';
      part('exam-clear').hidden = !state.examDate;
      part('words').value = String(state.sliders.vocab);
      var summary = el.querySelector('[data-role="plan-summary"]');
      if (summary) summary.textContent = planSummary(state);
      // something still missing (e.g. the two skill days): open the fields instead of hiding the problem
      var fieldsBox = el.querySelector('[data-role="plan-fields"]');
      if (fieldsBox && fieldsBox.hidden && (!state.targetLevel || list(state.skillDays).length !== 2)) {
        fieldsBox.hidden = false;
        var editBtn = el.querySelector('[data-role="plan-edit"]');
        if (editBtn) { editBtn.setAttribute('aria-expanded', 'true'); editBtn.textContent = 'Thu gọn'; }
      }

      var ticket = el.querySelector('[data-role="ticket"]');
      if (ticket && root.JpathShinkansen) {
        var now = new Date();
        ticket.innerHTML = root.JpathShinkansen.ticketHtml(ticketData(state,
          now.getFullYear() + '-' + pad(now.getMonth() + 1) + '-' + pad(now.getDate())))
          .replace('class="jp-sk-ticket"', 'class="jp-sk-ticket jp-sk-ticket--big"');
        if (root.document && root.document.body) root.JpathShinkansen.petals(root.document.body);
      }

      var pace = state.pace;
      part('day-load').textContent = state.pending ? 'Đang tính…' : dayLoad(state);
      var minutesLine = part('minutes-line');
      var done = pace && pace.levelFinish ? formatDate(pace.levelFinish) : '';
      minutesLine.textContent = pace && !state.pending
        ? 'Khoảng ' + pace.estimatedMinutes + ' phút mỗi ngày' + (done ? ' · học hết 3 phần ' + (state.openLevel || '') + ' ngày ' + done : '')
        : '';

      var line = paceLine(pace);
      var paceBox = part('pace');
      paceBox.dataset.tone = line.tone;
      part('pace-text').textContent = line.text;
      var warnings = part('warnings');
      warnings.textContent = '';
      visibleWarnings(pace).forEach(function (w) {
        warnings.appendChild(make('li', 'jp-confirm-warning', w.messageVi));
      });
      warnings.hidden = !warnings.firstChild;

      var suggestions = part('suggestions');
      suggestions.textContent = '';
      (pace && (pace.blocked || pace.late) && Array.isArray(pace.suggestions) ? pace.suggestions : [])
        .forEach(function (s) {
          var text = suggestionLabel(s);
          if (!text) return;
          var button = make('button', 'jp-confirm-suggestion', text);
          button.type = 'button';
          button.addEventListener('click', function () {
            change(applySuggestion(state, s));
            part('pace-text').focus(); // the clicked button is redrawn; keep focus on the result it changes
          });
          suggestions.appendChild(button);
        });
      part('suggestions-box').hidden = !suggestions.firstChild;

      var create = part('create');
      var allowed = canCreate(state);
      create.disabled = !allowed;
      create.setAttribute('aria-disabled', allowed ? 'false' : 'true');
      var reason = lockReason(state);
      var hint = part('create-hint');
      hint.textContent = reason;
      if (reason && reason === MSG_PREMIUM && doc && doc.createElement) {
        var up = doc.createElement('a');
        up.className = 'jp-btn jp-btn--primary jp-confirm-submit__upgrade';
        up.href = '/premium';
        up.textContent = 'Nâng cấp gói Cao cấp';
        hint.appendChild(doc.createTextNode(' '));
        hint.appendChild(up);
      }
      hint.hidden = !reason;
    }

    function change(next) {
      state = next;
      if (state.refreshingTarget) return;
      showError('');
      if (state.skillDays.length !== 2) {
        if (timer) cancel(timer);
        timer = null;
        seq++;
        state = with_(state, { pending: false });
        update();
        return;
      }
      state = with_(state, { pending: true });
      update();
      if (timer) cancel(timer);
      timer = later(estimate, DEBOUNCE_MS);
    }

    function estimate() {
      timer = null;
      var mine = ++seq;
      api.send('POST', '/api/learning/jlpt/estimate', estimateBody(state)).then(function (pace) {
        if (mine !== seq) return;
        state = withBalanced(with_(state, { pace: pace, pending: false, estimateFailed: false }), pace);
        update();
      }, function (error) {
        if (mine !== seq) return;
        state = with_(state, { pending: false, estimateFailed: true });
        update();
        showError(error && (error.code || error.status) && error.message ? error.message : MSG_LOAD_FAILED);
      });
    }

    function submit() {
      if (!canCreate(state)) return;
      state = with_(state, { saving: true });
      update();
      api.send('POST', '/api/learning/jlpt/paths', createBody(state)).then(function (made) {
        go('/learning?view=jlpt' + (made && made.pathId ? '&pathId=' + encodeURIComponent(made.pathId) : ''));
      }, function (error) {
        if (error && error.code === 'JPATH_ACTIVE_PATH_EXISTS' && state.source !== 'ADD_PATH') {
          go('/learning?view=jlpt'); return;
        }
        var message = error && (error.code || error.status) && error.message ? error.message : MSG_LOAD_FAILED;
        state = with_(state, { saving: false });
        if (error && error.code === 'JPATH_TARGET_TOO_SOON') change(state); // re-estimate: pace and lock catch up
        else update();
        showError(message);
      });
    }

    function start(view) {
      state = initialState(view);
      drawSmart(view);
      drawEntry(view);
      drawUnfinished(view);
      drawPlan(view);
      part('create').addEventListener('click', submit);
      part('loading').hidden = true;
      part('content').hidden = false;
      update();
    }

    var source = el.getAttribute('data-source');
    var attempt = el.getAttribute('data-attempt-id');
    return api.get(confirmationUrl(source, attempt || null)).then(start, function (error) {
      part('loading').hidden = true;
      showError(error && (error.code || error.status) && error.message ? error.message : MSG_LOAD_FAILED);
    });
  }

  /** [JLAS-W0108] 09/12 Shinkansen design: what the 特急券 ticket on the left shows (JpathShinkansen.ticketHtml). */
  function ticketData(state, todayIso) {
    var sk = (root && root.JpathShinkansen) || (typeof globalThis !== 'undefined' && globalThis.JpathShinkansen);
    var station = function (lv) { return sk ? sk.stationJa(lv) : ''; };
    var open = state.openLevel || '';
    var target = state.targetLevel || open;
    var pace = state.pace || null;
    return {
      brand: 'のぞみ · Mục tiêu ' + target,
      fromJa: station(open),
      fromSub: open + (state.view && state.view.source === 'SMART_TEST' ? ' · Smart Test' : ''),
      toJa: station(target),
      toSub: target,
      mid: state.sliders && state.sliders.vocab ? state.sliders.vocab + ' từ mỗi ngày' : '',
      depart: formatDate(todayIso),
      exam: state.examDate ? formatDate(state.examDate) : '',
      arrive: pace && pace.targetFinish ? formatDate(pace.targetFinish) : '…'
    };
  }

  return {
    END_TEST_TEXT: END_TEST_TEXT,
    ticketData: ticketData,
    paceLine: paceLine,
    suggestionLabel: suggestionLabel,
    formatDate: formatDate,
    recommend: recommend,
    initialState: initialState,
    setWords: setWords,
    wordOptions: wordOptions,
    minutesForWords: minutesForWords,
    dayLoad: dayLoad,
    applySuggestion: applySuggestion,
    estimateBody: estimateBody,
    createBody: createBody,
    canCreate: canCreate,
    lockReason: lockReason,
    examLimits: examLimits,
    visibleWarnings: visibleWarnings,
    confirmationUrl: confirmationUrl,
    endTestUrl: endTestUrl,
    mount: mount
  };
});
