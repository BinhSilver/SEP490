(function () {
  'use strict';
  var $ = function (id) { return document.getElementById(id); };
  var config, catalog = null, loading = false, pageSize = 30, visibleCount = 30, currentResults = [], resultFilter = 'all', latestSession, latestSummary;
  var selectedVerbs = new Map(), creatingFlashcards = false;
  function esc(value) { return String(value == null ? '' : value).replace(/[&<>"']/g, function (c) { return { '&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;' }[c]; }); }
  function filterVerbs(verbs, group, level, query) {
    var levels = String(level || '').split(',');
    var term = String(query || '').normalize('NFKC').toLocaleLowerCase('vi').trim();
    return verbs.filter(function (verb) {
      return (!Number(group) || verb.group === Number(group)) && (level === 'ALL' || levels.includes(verb.level)) &&
        (!term || [verb.word, verb.reading, verb.meaning].join(' ').normalize('NFKC').toLocaleLowerCase('vi').includes(term));
    });
  }
  function reviewCount(pool, settings) {
    var levels = String(settings.level || '').split(',');
    return (pool || []).reduce(function (total, item) {
      return total + ((settings.level === 'ALL' || levels.includes(item.level)) &&
        (!Number(settings.group) || Number(settings.group) === Number(item.group)) &&
        (settings.forms || []).includes(item.form) ? Number(item.count) || 0 : 0);
    }, 0);
  }
  function mountLevels(container, field) {
    container.innerHTML = ['ALL','N1','N2','N3','N4','N5'].map(function (level) {
      return '<button type="button" data-vp-level="' + level + '" aria-pressed="false">' + (level === 'ALL' ? 'Tất cả' : level) + '</button>';
    }).join('');
    function sync() {
      var levels = field.value.split(',');
      container.querySelectorAll('button').forEach(function (button) { button.setAttribute('aria-pressed', String(levels.includes(button.dataset.vpLevel))); });
    }
    container.addEventListener('click', function (event) {
      var button = event.target.closest('[data-vp-level]'); if (!button) return;
      var level = button.dataset.vpLevel, selected = field.value === 'ALL' ? [] : field.value.split(',');
      if (level === 'ALL') selected = [];
      else if (selected.includes(level)) selected = selected.filter(function (value) { return value !== level; });
      else selected.push(level);
      field.value = selected.length && selected.length < 5 ? selected.sort().join(',') : 'ALL';
      field.dispatchEvent(new Event('change', { bubbles: true }));
    });
    field.addEventListener('change', sync); sync();
  }
  function summarize(results, forms) {
    var byForm = {}, chain = 0, bestChain = 0, skipped = 0;
    results.forEach(function (answer) {
      if (answer.correct) { chain++; bestChain = Math.max(bestChain, chain); } else chain = 0;
      if (answer.supplied === '(Bỏ qua)') skipped++;
      if (!byForm[answer.form]) {
        var form = forms.find(function (item) { return item.label === answer.form; });
        byForm[answer.form] = { id: form ? form.id : null, label: answer.form, total: 0, correct: 0 };
      }
      byForm[answer.form].total++;
      if (answer.correct) byForm[answer.form].correct++;
    });
    var sections = Object.keys(byForm).map(function (key) {
      var form = byForm[key]; form.percent = Math.round(form.correct * 100 / form.total); return form;
    });
    var weak = sections.filter(function (form) { return form.id && form.correct < form.total; }).sort(function (a, b) { return a.correct / a.total - b.correct / b.total || b.total - a.total; })[0] || null;
    return { sections: sections, weak: weak, bestChain: bestChain, skipped: skipped };
  }
  function renderCatalog() {
    if (!catalog) return;
    var verbs = filterVerbs(catalog, $('vpCatalogGroup').value, $('vpCatalogLevel').value, $('vpCatalogSearch').value);
    $('vpCatalogCount').textContent = verbs.length + ' / ' + catalog.length + ' động từ';
    $('vpCatalogList').innerHTML = verbs.slice(0, visibleCount).map(function (verb) {
      var key = verb.word + '|' + (verb.reading || '');
      return '<article class="vp-catalog-verb"><label class="vp-catalog-select" title="Chọn ' + esc(verb.word) + '"><input type="checkbox" data-vp-verb-select="' + esc(key) + '" ' + (selectedVerbs.has(key) ? 'checked' : '') + ' aria-label="Chọn ' + esc(verb.word) + ' để tạo Flashcard"><span aria-hidden="true"></span></label><div class="vp-catalog-verb-content"><div class="vp-catalog-tags"><span data-level="' + esc(verb.level) + '">' + esc(verb.level) + '</span><span data-group="' + verb.group + '">Nhóm ' + verb.group + ' · ' + ({1:'Godan',2:'Ichidan',3:'Bất quy tắc'}[verb.group] || '') + '</span></div><div><strong lang="ja">' + esc(verb.word) + '</strong><span lang="ja">' + esc(verb.reading) + '</span><p>' + esc(verb.meaning) + '</p></div></div></article>';
    }).join('') || '<p class="vp-catalog-empty">Không có động từ khớp bộ lọc. Hãy đổi nhóm, cấp độ hoặc từ tìm kiếm.</p>';
    $('vpCatalogMore').hidden = visibleCount >= verbs.length;
    $('vpCatalogApply').disabled = verbs.length === 0;
    $('vpCatalogSelected').textContent = selectedVerbs.size ? selectedVerbs.size + ' động từ được chọn để tạo Flashcard' : 'Chưa chọn động từ';
    $('vpCatalogCreateFlashcards').disabled = creatingFlashcards || !selectedVerbs.size;
    $('vpCatalogCreateFlashcards').textContent = creatingFlashcards ? 'Đang tạo bộ thẻ…' : 'Tạo bộ Flashcard';
    var allSelected = verbs.length > 0 && verbs.every(function (verb) { return selectedVerbs.has(verb.word + '|' + (verb.reading || '')); });
    $('vpCatalogSelectAll').disabled = creatingFlashcards || !verbs.length;
    $('vpCatalogSelectAll').textContent = allSelected ? 'Bỏ chọn tất cả' : 'Chọn tất cả';
  }
  function toggleSelectAllCatalogVerbs() {
    if (!catalog || creatingFlashcards) return;
    var verbs = filterVerbs(catalog, $('vpCatalogGroup').value, $('vpCatalogLevel').value, $('vpCatalogSearch').value);
    var allSelected = verbs.length > 0 && verbs.every(function (verb) { return selectedVerbs.has(verb.word + '|' + (verb.reading || '')); });
    verbs.forEach(function (verb) {
      var key = verb.word + '|' + (verb.reading || '');
      if (allSelected) selectedVerbs.delete(key); else selectedVerbs.set(key, verb);
    });
    renderCatalog();
  }
  function createVerbFlashcards() {
    if (!selectedVerbs.size || creatingFlashcards) return;
    creatingFlashcards = true; renderCatalog();
    var cards = Array.from(selectedVerbs.values()).map(function (verb, index) {
      return { front: verb.word, reading: verb.reading || '', meaning: verb.meaning || '', back: verb.meaning || '',
        jlptLevel: verb.level || '', wordType: 'Động từ nhóm ' + verb.group, position: index };
    });
    var headers = { 'Content-Type': 'application/json' };
    if (window.JlasAuth && window.JlasAuth.authHeaders) Object.assign(headers, window.JlasAuth.authHeaders());
    fetch('/api/flashcards/drafts', { method: 'POST', headers: headers, body: JSON.stringify({
      title: 'Động từ đã chọn', description: 'Bộ thẻ được tạo từ danh sách động từ.', visibility: 'PRIVATE', cards: cards
    }) }).then(function (response) {
      return response.json().catch(function () { return {}; }).then(function (payload) {
        if (!response.ok || payload.success === false) throw new Error(payload.message || 'Không tạo được bộ thẻ.');
        return payload.data || payload;
      });
    }).then(function (draft) {
      if (!draft.id) throw new Error('Không nhận được bộ thẻ vừa tạo.');
      window.location.href = '/flashcard/editor.html?id=' + encodeURIComponent(draft.id);
    }).catch(function (error) {
      creatingFlashcards = false; renderCatalog();
      $('vpCatalogSelected').textContent = error.message || 'Không tạo được bộ thẻ. Vui lòng thử lại.';
    });
  }
  async function loadCatalog() {
    if (loading) return;
    if (catalog) { renderCatalog(); return; }
    loading = true; $('vpCatalogRetry').hidden = true; $('vpCatalogApply').disabled = true;
    $('vpCatalogCount').textContent = 'Đang tải danh sách động từ…'; $('vpCatalogList').setAttribute('aria-busy', 'true');
    try { catalog = await config.api('/catalog'); renderCatalog(); }
    catch (error) { $('vpCatalogCount').textContent = error.message; $('vpCatalogRetry').hidden = false; }
    finally { loading = false; $('vpCatalogList').setAttribute('aria-busy', 'false'); }
  }
  function openCatalog(group) {
    var settings = config.settings();
    $('vpCatalogGroup').value = String(group == null ? settings.group : group);
    $('vpCatalogLevel').value = settings.level;
    $('vpCatalogSearch').value = ''; visibleCount = pageSize;
    ['vpCatalogGroup', 'vpCatalogLevel'].forEach(function (id) { $(id).dispatchEvent(new Event('change', { bubbles: true })); });
    if ($('vpRulesDialog').open) $('vpRulesDialog').close();
    $('vpCatalogDialog').scrollTop = 0; $('vpCatalogDialog').showModal(); loadCatalog();
  }
  function mountCatalogFilterIntro() {
    var filters = document.querySelector('.vp-catalog-filters');
    if (!filters || document.querySelector('.vp-catalog-filter-intro')) return;
    var intro = document.createElement('div');
    intro.className = 'vp-catalog-filter-intro';
    intro.innerHTML = '<div><h3>Lọc danh sách</h3><p>Chọn nhóm, cấp độ hoặc tìm trực tiếp theo từ khóa.</p></div><span aria-hidden="true">Tra cứu nhanh</span>';
    filters.parentNode.insertBefore(intro, filters);
  }
  function renderResultList() {
    var rows = currentResults.filter(function (answer) { return resultFilter === 'all' || (resultFilter === 'wrong' && !answer.correct) || (resultFilter === 'skipped' && answer.supplied === '(Bỏ qua)'); });
    $('vpResultList').innerHTML = rows.map(function (answer) {
      var skipped = answer.supplied === '(Bỏ qua)';
      return '<article class="vp-answer-review ' + (answer.correct ? 'is-correct' : 'is-wrong') + '"><header><div><strong lang="ja">' + esc(answer.verb) + '</strong><small lang="ja">' + esc(answer.reading) + '</small></div>' +
        '<span class="vp-answer-state">' + (answer.correct ? '✓ Đúng' : skipped ? '↷ Bỏ qua' : '↻ Cần ôn') + '</span></header><p class="vp-answer-form">' + esc(answer.form) + '</p>' +
        '<div class="vp-answer-comparison"><div><small>Bạn trả lời</small><p lang="ja">' + esc(answer.supplied || 'Chưa nhập') + '</p></div><div><small>Đáp án đúng</small><p lang="ja">' + esc(answer.expected) + '</p>' +
        (answer.expectedReading && answer.expectedReading !== answer.expected ? '<small lang="ja">' + esc(answer.expectedReading) + '</small>' : '') + '</div></div>' +
        (answer.explanation ? '<details><summary>Nhắc lại quy tắc</summary><p>' + esc(answer.explanation) + '</p></details>' : '') + '</article>';
    }).join('') || '<p class="vp-catalog-empty">' + (currentResults.length ? 'Không có câu nào trong mục này.' : 'Bạn chưa trả lời câu nào. Bắt đầu một vòng ngắn khi sẵn sàng nhé.') + '</p>';
    document.querySelectorAll('[data-vp-result-filter]').forEach(function (button) { button.setAttribute('aria-pressed', String(button.dataset.vpResultFilter === resultFilter)); });
  }
  function renderResults(session, forms, modeName) {
    latestSession = session; currentResults = session.results || []; latestSummary = summarize(currentResults, forms); resultFilter = 'all';
    var answered = session.answered, wrong = answered - session.correct, percent = answered ? Math.round(session.correct * 100 / answered) : 0;
    resultFilter = wrong > 0 ? 'wrong' : 'all';
    var perfect = answered > 0 && wrong === 0;
    $('vpResults').dataset.resultMood = answered && percent >= 80 ? 'celebrate' : 'encourage';
    $('vpResultMascot').src = '/images/mascots/kitsu/' + (answered && percent >= 80 ? 'kitsu-celebrate-30-128.webp' : 'kitsu-encouraging.webp');
    $('vpResultTitle').textContent = 'Vòng luyện của bạn';
    $('vpResultSubtitle').textContent = modeName + ' · ' + ((session.settings && session.settings.level) === 'ALL' ? 'Mọi cấp độ' : String((session.settings && session.settings.level) || 'Mọi cấp độ').split(',').join(' · '));
    $('vpResultPercent').textContent = percent + '%';
    $('vpResultScore').textContent = session.correct + ' / ' + (session.mode === 'SPEED' ? answered : session.total);
    var status = window.PracticeResultUI.status(session.correct, answered);
    $('vpResultBadge').textContent = status.label; $('vpResultBadge').dataset.tone = status.tone;
    $('vpResultCorrect').textContent = session.correct; $('vpResultWrong').textContent = Math.max(0, wrong - latestSummary.skipped); $('vpResultTotal').textContent = answered; $('vpResultStreak').textContent = latestSummary.bestChain;
    var remaining = Math.max(0, session.total - answered);
    var unanswered = latestSummary.skipped + (session.mode === 'SPEED' ? 0 : remaining);
    $('vpResultUnanswered').textContent = unanswered;
    window.PracticeResultUI.ring($('vpResultRing'), session.correct, Math.max(0, wrong - latestSummary.skipped), unanswered);
    $('vpResultCompletion').textContent = session.mode === 'SPEED' ? 'Độ chính xác tính trên ' + answered + ' câu đã trả lời trong vòng tốc độ.' : 'Đã trả lời ' + answered + '/' + session.total + ' lượt' + (remaining ? ' · ' + remaining + ' lượt chưa làm, không tính vào độ chính xác.' : '.');
    $('vpResultFormStats').dataset.many = String(latestSummary.sections.length > 3);
    $('vpResultFormStats').innerHTML = latestSummary.sections.map(function (form) {
      var assessment = window.PracticeResultUI.status(form.correct, form.total);
      return '<div class="pr-form" data-tone="' + assessment.tone + '"><div class="pr-form-heading"><strong>' + esc(form.label) + '</strong><span class="pr-badge" data-tone="' + assessment.tone + '">' + assessment.label + '</span></div><small>' + form.correct + '/' + form.total + ' câu đúng · ' + form.percent + '%</small><div class="pr-track" role="meter" aria-label="' + esc(form.label) + '" aria-valuemin="0" aria-valuemax="100" aria-valuenow="' + form.percent + '"><i style="width:' + form.percent + '%"></i></div></div>';
    }).join('') || '<p class="vp-muted">Thống kê theo thể sẽ xuất hiện khi bạn trả lời câu hỏi.</p>';
    $('vpResultInsightTitle').textContent = latestSummary.weak ? 'Vòng tiếp theo: ' + latestSummary.weak.label : perfect ? 'Thử nhớ mà không nhìn cách đọc' : 'Khởi động bằng một vòng ngắn';
    $('vpResultInsightText').textContent = latestSummary.weak ? 'Bạn đúng ' + latestSummary.weak.correct + '/' + latestSummary.weak.total + ' câu ở thể này. Luyện một vòng ngắn để củng cố cách chia.' : perfect ? 'Bạn đã làm đúng tất cả các câu đã trả lời. Có thể thử một vòng tự nhập với cách đọc được ẩn.' : 'Chọn một vài thể quen thuộc và luyện 10 lượt. Từng câu trả lời sẽ giúp bạn thấy rõ chỗ cần ôn.';
    $('vpWeakPractice').hidden = !latestSummary.weak; $('vpChallenge').hidden = !perfect;
    $('vpReviewMistakes').hidden = !wrong;
    $('vpResultFilterAll').textContent = 'Tất cả (' + currentResults.length + ')'; $('vpResultFilterWrong').textContent = 'Cần ôn (' + wrong + ')'; $('vpResultFilterSkipped').textContent = 'Bỏ qua (' + latestSummary.skipped + ')';
    renderResultList();
  }
  function init(options) {
    config = options;
    $('vpCatalogDialog').setAttribute('aria-label', 'Danh sách động từ');
    $('vpCatalogDialog').removeAttribute('aria-labelledby');
    mountCatalogFilterIntro();
    var levelSelect = $('vpCatalogLevel');
    var levelField = document.createElement('input'); levelField.type = 'hidden'; levelField.id = levelSelect.id; levelField.value = 'ALL';
    var levelLabel = levelSelect.parentElement;
    // Replace the select before the shared select enhancer runs, using the same multi-level control as setup.
    levelLabel.replaceChildren(document.createTextNode('Cấp độ JLPT'), levelField);
    var choices = document.createElement('div'); choices.className = 'vp-level-choices'; choices.setAttribute('role', 'group'); choices.setAttribute('aria-label', 'Cấp độ JLPT');
    levelLabel.appendChild(choices); mountLevels(choices, levelField);
    $('vpOpenCatalog').onclick = function () { openCatalog(); };
    $('vpRulesCatalog').onclick = function () {
      var tab = document.querySelector('.vp-rules-tabs [aria-selected="true"]');
      openCatalog(tab ? Number(tab.id.slice(-1)) : undefined);
    };
    $('vpCatalogClose').onclick = function () { $('vpCatalogDialog').close(); };
    $('vpCatalogRetry').onclick = loadCatalog;
    $('vpCatalogSelectAll').onclick = toggleSelectAllCatalogVerbs;
    $('vpCatalogList').addEventListener('change', function (event) {
      var checkbox = event.target.closest('[data-vp-verb-select]');
      if (!checkbox || !catalog) return;
      var verb = catalog.find(function (item) { return item.word + '|' + (item.reading || '') === checkbox.dataset.vpVerbSelect; });
      if (!verb) return;
      if (checkbox.checked) selectedVerbs.set(checkbox.dataset.vpVerbSelect, verb);
      else selectedVerbs.delete(checkbox.dataset.vpVerbSelect);
      renderCatalog();
    });
    $('vpCatalogCreateFlashcards').onclick = createVerbFlashcards;
    ['vpCatalogGroup', 'vpCatalogLevel', 'vpCatalogSearch'].forEach(function (id) { $(id).addEventListener(id === 'vpCatalogSearch' ? 'input' : 'change', function () { visibleCount = pageSize; renderCatalog(); }); });
    $('vpCatalogMore').onclick = function () { visibleCount += pageSize; renderCatalog(); };
    $('vpCatalogApply').onclick = function () {
      config.applyFilters(Number($('vpCatalogGroup').value), $('vpCatalogLevel').value);
      $('vpCatalogDialog').close(); $('vpStart').focus();
    };
    document.querySelectorAll('[data-vp-result-filter]').forEach(function (button) { button.onclick = function () { resultFilter = button.dataset.vpResultFilter; renderResultList(); }; });
    $('vpWeakPractice').onclick = function () { if (latestSummary && latestSummary.weak) config.practice(latestSession, latestSummary.weak.id, false); };
    $('vpChallenge').onclick = function () { if (latestSession) config.practice(latestSession, null, true); };
  }
  window.VerbPracticeInsights = { init: init, renderResults: renderResults, filterVerbs: filterVerbs, summarize: summarize, mountLevels: mountLevels, reviewCount: reviewCount };
})();
