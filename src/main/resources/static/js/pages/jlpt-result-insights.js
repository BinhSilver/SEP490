(function (root) {
  'use strict';
  var sections = { vocabulary: 'Từ vựng', grammar: 'Ngữ pháp', reading: 'Đọc hiểu', listening: 'Nghe hiểu', other: 'Khác' };
  var sectionIcons = { vocabulary: 'menu_book', grammar: 'extension', reading: 'description', listening: 'headphones', other: 'quiz' };
  var sectionTones = { vocabulary: 'purple', grammar: 'pink', reading: 'green', listening: 'blue', other: 'purple' };
  var names = { KANJI_READING: 'Cách đọc Kanji', ORTHOGRAPHY: 'Chọn Kanji đúng', CONTEXT: 'Từ vựng trong ngữ cảnh', PARAPHRASE: 'Diễn đạt tương đương', USAGE: 'Cách dùng từ', WORD_FORMATION: 'Cấu tạo từ', GRAMMAR_FORM: 'Chọn dạng ngữ pháp', SENTENCE_COMPOSITION: 'Sắp xếp câu', TEXT_GRAMMAR: 'Ngữ pháp trong đoạn văn', READING_SHORT: 'Đoản văn', READING_MEDIUM: 'Trung văn', READING_LONG: 'Trường văn', INFO_RETRIEVAL: 'Tìm kiếm thông tin', INTEGRATED_COMPREHENSION: 'Đọc hiểu tổng hợp', THEMATIC_COMPREHENSION: 'Đọc hiểu chủ đề', LISTENING_TASK_BASED: 'Nghe hiểu nhiệm vụ', LISTENING_KEY_POINT: 'Nghe hiểu điểm chính', LISTENING_GENERAL_OUTLINE: 'Nghe hiểu khái quát', LISTENING_VERBAL_EXPRESSION: 'Biểu đạt bằng lời', LISTENING_QUICK_RESPONSE: 'Phản xạ nhanh', LISTENING_INTEGRATED: 'Nghe hiểu tổng hợp' };
  function sectionForType(code) {
    if (code.indexOf('LISTENING_') === 0) return 'listening';
    if (code.indexOf('READING_') === 0 || ['INFO_RETRIEVAL', 'INTEGRATED_COMPREHENSION', 'THEMATIC_COMPREHENSION'].includes(code)) return 'reading';
    if (['GRAMMAR_FORM', 'SENTENCE_COMPOSITION', 'TEXT_GRAMMAR', 'GRAMMAR_READING_OTHER'].includes(code)) return 'grammar';
    return names[code] || code === 'VOCABULARY_OTHER' ? 'vocabulary' : 'other';
  }
  var version = 0;
  function answerStats(rows) {
    var counts = { total: rows.length, correct: 0, wrong: 0, unanswered: 0 };
    rows.forEach(function (row) {
      if (!row.answered) counts.unanswered++;
      else if (row.correct) counts.correct++;
      else counts.wrong++;
    });
    counts.correctEnd = counts.total ? counts.correct * 100 / counts.total : 0;
    counts.answeredEnd = counts.total ? (counts.correct + counts.wrong) * 100 / counts.total : 0;
    return counts;
  }
  function esc(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function summarize(rows, catalog) {
    var groups = new Map();
    (rows || []).forEach(function (row) {
      var code = String(row.type || '').trim().toUpperCase();
      if (!groups.has(code)) groups.set(code, { code: code, total: 0, answered: 0, correct: 0 });
      var group = groups.get(code);
      group.total++;
      if (row.answered) { group.answered++; if (row.correct) group.correct++; }
    });
    return Array.from(groups.values()).map(function (group) {
      var type = (catalog || []).find(function (item) { return item.code === group.code; });
      return Object.assign(group, {
        label: type ? type.nameVi : names[group.code] || 'Dạng chưa mở luyện tập',
        section: type ? type.section : sectionForType(group.code),
        available: !!type && type.section !== 'other' && Object.prototype.hasOwnProperty.call(sections, type.section) && Number(type.questionCount) > 0,
        wrong: group.answered - group.correct,
        unanswered: group.total - group.answered,
        accuracy: group.answered ? group.correct / group.answered : null
      });
    });
  }
  function reviewAssessment(group) {
    if (!group.available) return { label: 'Chưa mở luyện', tone: 'neutral' };
    if (!group.answered) return { label: 'Chưa đánh giá', tone: 'neutral' };
    // One- and two-question types still receive an actionable performance label.
    if (group.answered < 3) {
      if (group.correct === group.answered) return { label: 'Đang làm tốt', tone: 'good' };
      if (group.correct === 0) return { label: 'Nên ôn trước', tone: 'priority' };
      return { label: 'Cần củng cố', tone: 'review' };
    }
    if (group.correct <= Math.floor(group.answered / 3)) return { label: 'Nên ôn trước', tone: 'priority' };
    if (group.correct >= Math.ceil(group.answered * 3 / 4)) return { label: 'Đang làm tốt', tone: 'good' };
    return { label: 'Cần củng cố', tone: 'review' };
  }
  function compareReviewGroups(a, b) {
    var order = { priority: 0, review: 1, good: 2, neutral: 3 };
    // Adding one correct and one wrong softens extremes from very few answers.
    var adjustedA = (a.correct + 1) / (a.answered + 2);
    var adjustedB = (b.correct + 1) / (b.answered + 2);
    return order[reviewAssessment(a).tone] - order[reviewAssessment(b).tone]
      || adjustedA - adjustedB || b.wrong - a.wrong || a.code.localeCompare(b.code);
  }
  function recommendations(groups) {
    return groups.filter(function (group) {
      var tone = reviewAssessment(group).tone;
      return tone === 'priority' || tone === 'review';
    }).sort(compareReviewGroups).slice(0, 3);
  }
  function practiceUrl(level, group) {
    return '/jlpt/practice?level=' + encodeURIComponent(level) + '&section=' + encodeURIComponent(group.section) + '&type=' + encodeURIComponent(group.code) + '&from=result';
  }
  function reviewStatus(group, groups) {
    var assessment = reviewAssessment(group);
    var index = recommendations(groups).findIndex(function (item) { return item.code === group.code; });
    return { label: assessment.label, tone: assessment.tone, rank: index >= 0 ? index + 1 : 0 };
  }
  function paint(config, host, catalog) {
    var groups = summarize(config.rows, catalog), weak = recommendations(groups);
    var availableSections = Object.keys(sections).filter(function (key) { return groups.some(function (group) { return group.section === key; }); });
    var selected = weak.length ? weak[0].section : availableSections[0];
    function draw() {
      var visible = groups.filter(function (group) { return group.section === selected; }).sort(compareReviewGroups);
      host.innerHTML = '<div class="jrd-card-title"><span class="jrd-icon jrd-icon-pink material-symbols-outlined" aria-hidden="true">replay</span><h2>Luyện lại chỗ chưa chắc</h2><span class="jrd-level">' + esc(config.level) + '</span></div>'
        + '<div class="jrd-tabs" role="group" aria-label="Chọn kỹ năng để ôn">' + availableSections.map(function (key) {
          return '<button type="button" data-review-section="' + esc(key) + '" aria-pressed="' + (key === selected) + '">' + esc(sections[key]) + '</button>';
        }).join('') + '</div><div class="jrd-type-rows">'
        + (visible.length ? visible.map(function (group) {
          var rate = group.accuracy === null ? null : Math.round(group.accuracy * 100);
          var status = reviewStatus(group, groups);
          return '<article class="jrd-type-row jrd-tone-' + esc(sectionTones[group.section] || 'purple') + (status.rank === 1 ? ' is-priority' : '') + '">'
            + '<span class="jrd-icon material-symbols-outlined" aria-hidden="true">' + (sectionIcons[group.section] || 'quiz') + '</span>'
            + '<div class="jrd-type-copy"><div class="jrd-type-heading"><h3>' + esc(group.label) + '</h3><span class="jrd-review-label jrd-review-label--' + status.tone + '">' + status.label + '</span></div><p>' + group.correct + '/' + group.answered + ' câu đúng'
            + (group.unanswered ? ' · ' + group.unanswered + ' chưa làm' : '')
            + '</p><div class="jrd-bar" aria-hidden="true" style="--jr-progress:' + (rate || 0) + '%"><i></i></div></div>'
            + '<div class="jrd-type-action"><strong>' + (rate === null ? 'Chưa làm' : rate + '%') + '</strong>'
            + (group.available ? '<a href="' + esc(practiceUrl(config.level, group)) + '" class="jrd-practice-link' + (status.rank === 1 ? ' is-primary' : '') + '">Luyện lại</a>' : '') + '</div></article>';
        }).join('') : '<p class="jrd-empty">Chưa có dữ liệu phân tích.</p>') + '</div>';
    }
    host.onclick = function (event) {
      var button = event.target.closest('[data-review-section]');
      if (!button || !availableSections.includes(button.dataset.reviewSection)) return;
      selected = button.dataset.reviewSection;
      draw();
      var current = host.querySelector('[data-review-section="' + selected + '"]');
      if (current) current.focus({ preventScroll: true });
    };
    draw();
  }
  function render(config) {
    var host = document.getElementById('jlptResultInsights');
    if (!host) return;
    var requestVersion = ++version;
    var counts = answerStats(config.rows);
    document.getElementById('jlptResultCorrect').textContent = counts.correct;
    document.getElementById('jlptResultWrong').textContent = counts.wrong;
    document.getElementById('jlptResultUnanswered').textContent = counts.unanswered;
    var ring = document.getElementById('jlptResultRing');
    ring.style.setProperty('--jrd-correct-end', counts.correctEnd + '%');
    ring.style.setProperty('--jrd-answered-end', counts.answeredEnd + '%');
    ring.setAttribute('aria-label', 'Số câu: ' + counts.correct + ' đúng, ' + counts.wrong + ' sai, ' + counts.unanswered + ' chưa làm');
    document.getElementById('jlptResultLevel').textContent = config.level;
    host.onclick = null;
    host.innerHTML = '<p role="status" class="jrd-empty">Đang tải phân tích từng dạng…</p>';
    function load() {
      host.setAttribute('aria-busy', 'true');
      var headers = root.JlasAuth ? root.JlasAuth.authHeaders() : {};
      return fetch('/api/jlpt/practice/types?level=' + encodeURIComponent(config.level), { headers: headers })
        .then(function (response) { return response.json().then(function (body) {
          if (!response.ok || body.success === false || !Array.isArray(body.data)) throw new Error('catalog');
          return body.data;
        }); }).then(function (catalog) { if (requestVersion === version) paint(config, host, catalog); })
        .catch(function () {
          if (requestVersion !== version) return;
          host.innerHTML = '<p>Chưa tải được gợi ý ôn tập.</p><button type="button" data-insights-retry>Thử lại</button>';
          host.querySelector('[data-insights-retry]').onclick = load;
        }).finally(function () { if (requestVersion === version) host.setAttribute('aria-busy', 'false'); });
    }
    load();
  }
  root.JlptResultInsights = { answerStats: answerStats, summarize: summarize, recommendations: recommendations, reviewStatus: reviewStatus, practiceUrl: practiceUrl, render: render };
})(window);
