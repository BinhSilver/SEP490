(function () {
  'use strict';

  var esc = window.DictUi.escapeHtml;
  var state = { kanji: [], selected: '', exclude: '', page: 0, request: 0, pageWords: [], selectedWords: new Map(), creating: false };
  var chips = document.getElementById('dict-words-chips');
  var list = document.getElementById('dict-words-list');
  var status = document.getElementById('dict-words-status');
  var pagination = document.getElementById('dict-words-pagination');
  var back = document.getElementById('dict-words-back');
  var flashcardToolbar = document.getElementById('dict-words-flashcard-toolbar');
  var selectedLabel = document.getElementById('dict-words-selected');
  var flashcardHint = document.getElementById('dict-words-flashcard-hint');
  var selectPageButton = document.getElementById('dict-words-select-page');
  var clearSelectionButton = document.getElementById('dict-words-clear-selection');
  var createFlashcardsButton = document.getElementById('dict-words-create-flashcards');
  var flashcardStatus = document.getElementById('dict-words-flashcard-status');

  function firstGloss(word) {
    if (word.meaning) return word.meaning;
    var first = (word.senses || [])[0];
    return first ? (first.glosses || []).map(function (gloss) { return gloss.text; }).join('; ') : '';
  }
  function readUrl() {
    var params = new URLSearchParams(window.location.search);
    state.kanji = Array.from(new Set(Array.from(params.get('kanji') || '').filter(function (character) {
      return /[\u3400-\u9fff]/.test(character);
    })));
    state.selected = state.kanji.indexOf(params.get('k')) >= 0 ? params.get('k') : state.kanji[0] || '';
    state.exclude = params.get('exclude') || '';
    var page = Number(params.get('page'));
    state.page = Number.isSafeInteger(page) && page >= 0 ? page : 0;
  }
  function updateUrl(replace) {
    var params = new URLSearchParams({ kanji: state.kanji.join(''), k: state.selected, page: String(state.page) });
    if (state.exclude) params.set('exclude', state.exclude);
    history[replace ? 'replaceState' : 'pushState'](null, '', '/dictionary/words.html?' + params);
  }
  function renderChips() {
    chips.innerHTML = state.kanji.map(function (character) {
      return '<button type="button" class="dict-ai-chip" data-kanji="' + esc(character) + '" aria-pressed="' +
        (character === state.selected) + '">' + esc(character) + '</button>';
    }).join('');
    back.href = state.exclude ? '/dictionary/index.html?q=' + encodeURIComponent(state.exclude)
      : state.selected ? '/search/kanji/' + encodeURIComponent(state.selected) : '/dictionary/index.html';
  }
  function wordKey(word) {
    return String(word.id == null ? word.expression + '|' + (word.reading || '') : word.id);
  }
  function selectedKey(word) { return state.selectedWords.has(wordKey(word)); }
  function renderFlashcardToolbar() {
    var count = state.selectedWords.size;
    var pageHasWords = state.pageWords.length > 0;
    var pageSelected = pageHasWords && state.pageWords.every(selectedKey);
    flashcardToolbar.hidden = !pageHasWords;
    selectedLabel.textContent = count ? count + ' từ được chọn' : 'Chưa chọn từ';
    flashcardHint.textContent = count ? 'Bạn có thể chuyển trang để chọn thêm.' : 'Chọn các từ muốn đưa vào một bộ thẻ riêng.';
    selectPageButton.disabled = state.creating;
    selectPageButton.textContent = pageSelected ? 'Bỏ chọn trang này' : 'Chọn trang này';
    clearSelectionButton.disabled = state.creating || !count;
    createFlashcardsButton.disabled = state.creating || !count;
    createFlashcardsButton.innerHTML = state.creating
      ? '<i class="fa-solid fa-spinner fa-spin" aria-hidden="true"></i> Đang tạo bộ thẻ…'
      : '<i class="fa-solid fa-layer-group" aria-hidden="true"></i> Tạo bộ Flashcard';
  }
  function rowHtml(word) {
    var key = wordKey(word);
    return '<div class="dict-word-select-row"><label class="dict-word-select" title="Chọn ' + esc(word.expression) + '">' +
      '<input type="checkbox" data-select-word="' + esc(key) + '" ' + (selectedKey(word) ? 'checked' : '') +
      ' aria-label="Chọn ' + esc(word.expression) + ' để tạo Flashcard"><span aria-hidden="true"></span></label>' +
      '<a class="dict-related-row" href="/dictionary/index.html?q=' +
      esc(encodeURIComponent(word.expression)) + '"><span class="dict-related-row__head"><strong lang="ja">' +
      esc(word.expression) + '</strong><span class="dict-related-row__reading" lang="ja">' +
      esc(word.reading || '') + '</span>' + window.DictUi.jlptBadgeHtml(word.jlptLevel) +
      '</span><span class="dict-related-row__meaning">' + esc(firstGloss(word)) + '</span></a></div>';
  }
  function pageButton(label, page, disabled, current) {
    return '<button type="button" data-page="' + page + '"' + (disabled ? ' disabled' : '') +
      (current ? ' aria-current="page"' : '') + '>' + label + '</button>';
  }
  function renderPagination(totalPages) {
    if (totalPages <= 1) { pagination.innerHTML = ''; return; }
    var start = Math.max(0, state.page - 2);
    var end = Math.min(totalPages - 1, state.page + 2);
    var html = pageButton('Trước', state.page - 1, state.page === 0, false);
    if (start > 0) html += pageButton('1', 0, false, false) + (start > 1 ? '<span>…</span>' : '');
    for (var page = start; page <= end; page++) html += pageButton(String(page + 1), page, false, page === state.page);
    if (end < totalPages - 1) html += (end < totalPages - 2 ? '<span>…</span>' : '') +
      pageButton(String(totalPages), totalPages - 1, false, false);
    pagination.innerHTML = html + pageButton('Tiếp', state.page + 1, state.page >= totalPages - 1, false);
  }
  async function load() {
    var request = ++state.request;
    renderChips();
    list.innerHTML = '';
    pagination.innerHTML = '';
    status.hidden = false;
    status.textContent = 'Đang tải từ vựng...';
    if (!state.selected) { status.textContent = 'Chưa có Kanji để tra cứu.'; return; }
    try {
      var result = await window.DictApi.kanjiVocabulary(state.selected, state.page, 20);
      if (request !== state.request) return;
      if (state.page >= Math.max(1, result.totalPages || 0)) {
        state.page = Math.max(0, (result.totalPages || 0) - 1);
        updateUrl(true);
        load();
        return;
      }
      var words = (result.content || []).filter(function (word) { return word.expression !== state.exclude; });
      state.pageWords = words;
      status.hidden = !!words.length;
      if (!words.length) status.textContent = 'Chưa có từ vựng';
      list.innerHTML = words.map(rowHtml).join('');
      renderFlashcardToolbar();
      renderPagination(result.totalPages || 0);
    } catch (_err) {
      if (request === state.request) { state.pageWords = []; renderFlashcardToolbar(); status.textContent = 'Không thể tải từ vựng. Vui lòng thử lại.'; }
    }
  }
  function setFlashcardStatus(message, error) {
    flashcardStatus.textContent = message || '';
    flashcardStatus.dataset.state = error ? 'error' : (message ? 'success' : '');
  }
  async function createFlashcards() {
    if (!state.selectedWords.size || state.creating) return;
    state.creating = true;
    setFlashcardStatus('Đang tạo bộ thẻ…');
    renderFlashcardToolbar();
    var cards = Array.from(state.selectedWords.values()).map(function (word) {
      var meaning = firstGloss(word);
      return { front: word.expression, reading: word.reading || '', meaning: meaning, back: meaning,
        jlptLevel: word.jlptLevel || '', position: 0 };
    });
    cards.forEach(function (card, index) { card.position = index; });
    var headers = { 'Content-Type': 'application/json' };
    if (window.JlasAuth && window.JlasAuth.authHeaders) Object.assign(headers, window.JlasAuth.authHeaders());
    try {
      var response = await fetch('/api/flashcards/drafts', { method: 'POST', headers: headers, body: JSON.stringify({
        title: 'Từ vựng ' + (state.selected || 'đã chọn'),
        description: 'Bộ thẻ được tạo từ danh sách từ vựng trong từ điển.', visibility: 'PRIVATE', cards: cards
      }) });
      var payload = await response.json().catch(function () { return {}; });
      if (!response.ok || payload.success === false) throw new Error(payload.message || 'Không tạo được bộ thẻ.');
      var draft = payload.data || payload;
      if (!draft.id) throw new Error('Không nhận được bộ thẻ vừa tạo.');
      window.location.href = '/flashcard/editor.html?id=' + encodeURIComponent(draft.id);
    } catch (error) {
      setFlashcardStatus(error.message || 'Không tạo được bộ thẻ. Vui lòng thử lại.', true);
      state.creating = false;
      renderFlashcardToolbar();
    }
  }
  list.addEventListener('change', function (event) {
    var checkbox = event.target.closest('[data-select-word]');
    if (!checkbox) return;
    var word = state.pageWords.find(function (item) { return wordKey(item) === checkbox.dataset.selectWord; });
    if (!word) return;
    if (checkbox.checked) state.selectedWords.set(wordKey(word), word);
    else state.selectedWords.delete(wordKey(word));
    setFlashcardStatus('');
    renderFlashcardToolbar();
  });
  selectPageButton.addEventListener('click', function () {
    if (!state.pageWords.length || state.creating) return;
    var allSelected = state.pageWords.every(selectedKey);
    state.pageWords.forEach(function (word) {
      if (allSelected) state.selectedWords.delete(wordKey(word));
      else state.selectedWords.set(wordKey(word), word);
    });
    list.innerHTML = state.pageWords.map(rowHtml).join('');
    setFlashcardStatus('');
    renderFlashcardToolbar();
  });
  clearSelectionButton.addEventListener('click', function () {
    if (state.creating) return;
    state.selectedWords.clear();
    list.innerHTML = state.pageWords.map(rowHtml).join('');
    setFlashcardStatus('');
    renderFlashcardToolbar();
  });
  createFlashcardsButton.addEventListener('click', createFlashcards);
  chips.addEventListener('click', function (event) {
    var chip = event.target.closest('[data-kanji]');
    if (!chip || chip.dataset.kanji === state.selected) return;
    state.selected = chip.dataset.kanji;
    state.page = 0;
    updateUrl(false);
    load();
  });
  pagination.addEventListener('click', function (event) {
    var button = event.target.closest('[data-page]');
    if (!button || button.disabled || Number(button.dataset.page) === state.page) return;
    state.page = Number(button.dataset.page);
    updateUrl(false);
    load();
  });
  window.addEventListener('popstate', function () { readUrl(); load(); });
  readUrl();
  updateUrl(true);
  load();
})();
