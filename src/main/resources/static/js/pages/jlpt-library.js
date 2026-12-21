(function () {
  'use strict';

  var exams = [];
  var activeLevel = 'N3';
  var page = 1;
  var PAGE_SIZE = 10;
  var catalogMetadata = {};
  var metadataRequest;
  var loadNumber = 0;
  var grid = document.getElementById('jlptExamGrid');
  var title = document.getElementById('examListTitle');
  var count = document.getElementById('examCount');
  var empty = document.getElementById('jlptExamEmpty');
  var pagination = document.getElementById('jlptPagination');
  var modeDialog = document.getElementById('jlptModeDialog');

  function esc(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, function (character) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[character];
    });
  }

  function card(exam) {
    var displayTitle = window.JlptCatalogOrder.title(exam, catalogMetadata);
    var locked = exam.locked === true;
    return '<article class="jlpt-exam-card' + (locked ? ' is-locked' : '') + '"><div class="jlpt-exam-card__top"><span class="jlpt-level">' + esc(exam.level) + '</span>' +
      (locked ? '<span class="jlpt-exam-card__lock"><i class="material-symbols-outlined">lock</i> Dành cho Pro</span>' : '') + '</div>' +
      '<div class="jlpt-exam-card__body"><h3>' + esc(displayTitle) + '</h3></div>' +
      '<div class="jlpt-exam-card__stats"><span><i class="material-symbols-outlined">format_list_numbered</i>' + exam.questionCount + ' câu</span><span><i class="material-symbols-outlined">timer</i>' + exam.durationMinutes + ' phút</span></div>' +
      (locked ? '<a class="jlpt-exam-card__start" href="/premium">Nâng cấp Pro <i class="material-symbols-outlined">lock</i></a>' :
        '<button class="jlpt-exam-card__start" type="button" data-exam-code="' + esc(exam.code) + '">Bắt đầu làm đề <i class="material-symbols-outlined">arrow_forward</i></button>') + '</article>';
  }

  function render() {
    var visible = window.JlptCatalogOrder.sort(exams.filter(function (exam) { return exam.level === activeLevel; }), catalogMetadata);
    var pages = Math.ceil(visible.length / PAGE_SIZE) || 1;
    page = Math.min(page, pages);
    title.textContent = 'Đề thi JLPT ' + activeLevel;
    count.textContent = visible.length + ' đề';
    grid.innerHTML = visible.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE).map(card).join('');
    empty.hidden = visible.length > 0;
    pagination.hidden = visible.length <= PAGE_SIZE;
    pagination.innerHTML = '<button type="button" data-page="' + (page - 1) + '" ' + (page === 1 ? 'disabled' : '') + ' aria-label="Trang trước"><span class="material-symbols-outlined">chevron_left</span></button>' +
      Array.from({ length: pages }, function (_, index) { var number = index + 1; return '<button type="button" data-page="' + number + '" class="' + (number === page ? 'is-active' : '') + '">' + number + '</button>'; }).join('') +
      '<button type="button" data-page="' + (page + 1) + '" ' + (page === pages ? 'disabled' : '') + ' aria-label="Trang sau"><span class="material-symbols-outlined">chevron_right</span></button>';
  }

  function openModeDialog(button) {
    var code = button.dataset.examCode;
    document.getElementById('jlptModePractice').href = '/jlpt/detail?code=' + encodeURIComponent(code);
    document.getElementById('jlptModeExam').href = '/jlpt/exam?code=' + encodeURIComponent(code) + '&mode=exam';
    modeDialog.showModal();
  }

  function load() {
    var requestNumber = ++loadNumber;
    if (!metadataRequest) metadataRequest = fetch('/JLPT/catalog-presentation.json?v=20261204-all-numbered')
      .then(function(response){ if(!response.ok)throw new Error('metadata'); return response.json(); })
      .then(function(data){ return data.exams || {}; }).catch(function(){ return {}; });
    grid.innerHTML = '<p>Đang tải danh sách đề…</p>';
    var examRequest = fetch('/api/jlpt/exams?level=' + encodeURIComponent(activeLevel))
      .then(function (response) { return response.json().then(function (body) { if (!response.ok || body.success === false) throw new Error(body.message || 'Không tải được danh sách đề.'); return body.data; }); });
    Promise.all([examRequest, metadataRequest]).then(function(results){
      if(requestNumber !== loadNumber)return;
      exams = Array.isArray(results[0]) ? results[0] : [];
      catalogMetadata = results[1]; render();
    }).catch(function (error) { if(requestNumber !== loadNumber)return; exams = []; grid.innerHTML = '<p>' + esc(error.message) + '</p>'; count.textContent = '0 đề'; empty.hidden = true; pagination.hidden = true; });
  }

  grid.addEventListener('click', function (event) {
    var button = event.target.closest('[data-exam-code]');
    if (button) openModeDialog(button);
  });
  document.getElementById('jlptModeClose').addEventListener('click', function () { modeDialog.close(); });
  modeDialog.addEventListener('click', function (event) { if (event.target === modeDialog) modeDialog.close(); });
  document.querySelector('.jlpt-library-levels').addEventListener('click', function (event) {
    var button = event.target.closest('[data-level]');
    if (!button) return;
    activeLevel = button.dataset.level;
    page = 1;
    Array.prototype.forEach.call(document.querySelectorAll('[data-level]'), function (item) {
      var selected = item === button;
      item.classList.toggle('is-active', selected);
      item.setAttribute('aria-selected', String(selected));
    });
    load();
  });
  pagination.addEventListener('click', function (event) {
    var button = event.target.closest('[data-page]');
    if (!button || button.disabled) return;
    page = Number(button.dataset.page);
    render();
    window.scrollTo({ top: 0, behavior: 'smooth' });
  });

  load();
})();
