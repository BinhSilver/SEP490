/* Library — Public / My Flashcards + ratings */
(function () {
  'use strict';

  var state = {
    tab: 'public',
    title: '',
    sort: 'NEWEST',
    page: 0,
    size: 12,
    totalPages: 0,
    folderId: null,
    folders: []
  };

  var grid, empty, pager, pageLabel, searchInput, sortSelect, folderPanel, folderList, contextMenu, exportModal;
  var pendingDeleteId = null;
  var contextSetId = null;
  var contextSetVisibility = null;
  var exportSet = null;
  var mobileLibrary = window.matchMedia('(max-width: 900px)');

  /** Số thẻ SRS đến hạn cạnh mục "Ôn hôm nay"; lỗi thì chỉ ẩn nhãn. */
  function loadDueBadge() {
    var badge = document.getElementById('srs-due-badge');
    if (!badge) return;
    FlashApi.get('/api/study/due?limit=1').then(function (queue) {
      var due = queue && queue.dueCount ? queue.dueCount : 0;
      badge.textContent = due > 99 ? '99+' : String(due);
      badge.hidden = due === 0;
    }).catch(function () { badge.hidden = true; });
  }

  document.addEventListener('DOMContentLoaded', function () {
    var redirectTarget = window.location.pathname + window.location.search;
    if (window.JlasAuth && typeof JlasAuth.requireLogin === 'function') {
      if (!JlasAuth.requireLogin(redirectTarget)) return;
    } else if (!localStorage.getItem('accessToken')) {
      window.location.href = '/login?redirect=' + encodeURIComponent(redirectTarget);
      return;
    }

    grid = document.getElementById('lib-grid');
    empty = document.getElementById('lib-empty');
    pager = document.getElementById('lib-pager');
    pageLabel = document.getElementById('lib-page-label');
    searchInput = document.getElementById('lib-search');
    sortSelect = document.getElementById('lib-sort');
    folderPanel = document.getElementById('folder-panel');
    folderList = document.getElementById('folder-list');
    contextMenu = document.getElementById('lib-context-menu');
    exportModal = document.getElementById('export-modal');
    var tabParam = new URLSearchParams(window.location.search).get('tab');
    if (tabParam === 'my' || tabParam === 'favorites' || tabParam === 'review' || tabParam === 'history') state.tab = tabParam;
    document.getElementById('cancel-delete-set').addEventListener('click', closeDeleteModal);
    document.getElementById('confirm-delete-set').addEventListener('click', confirmDelete);
    document.getElementById('delete-set-modal').addEventListener('click', function (event) {
      if (event.target === this) closeDeleteModal();
    });
    contextMenu.addEventListener('click', function (event) {
      var action = event.target.closest('[data-context-action]');
      if (!action) return;
      handleContextAction(action.getAttribute('data-context-action'));
    });
    bindExportModal();
    loadDueBadge();
    document.addEventListener('click', function (event) {
      if (!event.target.closest('#lib-context-menu')) closeContextMenu();
    });
    document.addEventListener('keydown', function (event) {
      if (event.key !== 'Escape') return;
      closeContextMenu();
      closeExportModal();
    });
    window.addEventListener('resize', closeContextMenu);
    window.addEventListener('scroll', closeContextMenu, true);
    grid.addEventListener('contextmenu', function (event) {
      var card = event.target.closest('.lib-card[data-set-id]');
      if (!card || card.getAttribute('data-set-owned') !== 'true') return;
      event.preventDefault();
      openContextMenu(
        Number(card.getAttribute('data-set-id')),
        card.getAttribute('data-set-visibility'),
        card.getAttribute('data-set-draft') === 'true',
        event.clientX,
        event.clientY
      );
    });

    // Search on Enter or the magnifier button only, so typing does not hit the server per keystroke.
    function search() {
      var title = searchInput.value.trim();
      if (title === state.title) return;
      state.title = title;
      state.page = 0;
      load();
    }
    document.getElementById('lib-search-form').addEventListener('submit', function (event) {
      event.preventDefault();
      search();
    });
    document.getElementById('lib-history-clear').addEventListener('click', async function () {
      if (!window.confirm('Xoá toàn bộ lịch sử bộ thẻ đã xem?')) return;
      try {
        await FlashApi.del('/api/flashcards/history');
        state.page = 0;
        load();
      } catch (e) {
        FlashShell.showToast(e.message || 'Không xoá được lịch sử', 'err');
      }
    });
    // The native clear (×) of a search field empties it: show every set again.
    searchInput.addEventListener('search', function () {
      if (!searchInput.value) search();
    });

    sortSelect.addEventListener('change', function () {
      state.sort = sortSelect.value;
      state.page = 0;
      load();
    });

    document.getElementById('lib-prev').addEventListener('click', function () {
      if (state.page > 0) { state.page--; load(); }
    });
    document.getElementById('lib-next').addEventListener('click', function () {
      if (state.page + 1 < state.totalPages) { state.page++; load(); }
    });

    document.getElementById('add-folder').addEventListener('click', createFolder);
    document.querySelectorAll('[data-folder-filter]').forEach(function (button) {
      button.addEventListener('click', function () { selectFolder(button.getAttribute('data-folder-filter')); });
    });

    folderPanel.hidden = false;
    bindMobileFilters();
    updateLibraryScope();
    loadFolders().then(showTab).catch(function (e) {
      FlashShell.showToast(e.message || 'Không tải được thư mục', 'err');
      showTab();
    });
  });

  /** "Ôn hôm nay" (tab=review) replaces the set list with the SRS panel; the other tabs list sets. */
  function showTab() {
    var review = state.tab === 'review';
    document.querySelector('.library-content').classList.toggle('is-review', review);
    document.getElementById('library-review').hidden = !review;
    if (review) {
      updateLibraryScope();
      if (window.FlashReviewPage) window.FlashReviewPage.start();
    } else {
      load();
    }
  }

  function updateLibraryScope() {
    var scope = document.getElementById('lib-scope-filter');
    if (scope) scope.value = state.tab;
    document.querySelectorAll('[data-sidebar-tab]').forEach(function (item) {
      item.classList.toggle('is-active', item.getAttribute('data-sidebar-tab') === state.tab);
    });
    if (state.tab === 'my') {
      document.getElementById('library-heading').textContent = 'Bộ thẻ của tôi';
      document.getElementById('library-subheading').textContent = 'Bản nháp và các bộ thẻ được sắp xếp theo thư mục của bạn.';
    } else if (state.tab === 'favorites') {
      document.getElementById('library-heading').textContent = 'Bộ thẻ yêu thích';
      document.getElementById('library-subheading').textContent = 'Các bộ thẻ bạn đã bấm tim. Bấm tim lần nữa để bỏ khỏi danh sách.';
    } else if (state.tab === 'history') {
      document.getElementById('library-heading').textContent = 'Lịch sử';
      document.getElementById('library-subheading').textContent = 'Các bộ thẻ bạn đã mở, lần gần nhất ở trên.';
    } else {
      document.getElementById('library-heading').textContent = 'Bộ thẻ công khai';
      document.getElementById('library-subheading').textContent = 'Khám phá các bộ thẻ được chia sẻ bởi cộng đồng.';
    }
  }

  function bindMobileFilters() {
    var scope = document.getElementById('lib-scope-filter');
    var dropdown = document.getElementById('lib-folder-filter');
    var create = document.querySelector('.library-create-btn');
    if (!scope || !dropdown || !create) return;
    var createAnchor = document.createComment('desktop create button');
    var folderAnchor = document.createComment('desktop folder panel');
    create.before(createAnchor);
    folderPanel.before(folderAnchor);
    var desktopPlaceholder = searchInput.placeholder;
    function adaptLibrary() {
      dropdown.open = false;
      searchInput.placeholder = mobileLibrary.matches ? 'Tìm bộ thẻ' : desktopPlaceholder;
      if (mobileLibrary.matches) {
        document.querySelector('.lib-toolbar').append(create);
        dropdown.append(folderPanel);
      } else {
        createAnchor.after(create);
        folderAnchor.after(folderPanel);
      }
    }
    scope.addEventListener('change', function () {
      state.tab = scope.value;
      state.folderId = null;
      state.page = 0;
      dropdown.open = false;
      updateLibraryUrl();
      paintActiveFolder();
      showTab();
    });
    document.addEventListener('click', function (event) {
      if (!dropdown.contains(event.target)) dropdown.open = false;
    });
    document.addEventListener('keydown', function (event) {
      if (event.key === 'Escape' && dropdown.open) {
        dropdown.open = false;
        dropdown.querySelector('summary').focus();
      }
    });
    mobileLibrary.addEventListener('change', adaptLibrary);
    var historyTab = state.tab === 'history';
    document.querySelector('.library-content').classList.toggle('is-history', historyTab);
    document.getElementById('lib-history-clear').hidden = !historyTab;
    adaptLibrary();
  }

  /** "Hôm nay" / "Hôm qua" / ngày cụ thể của một lần ghé. */
  function historyDay(value) {
    var day = new Date(value);
    var today = new Date();
    today.setHours(0, 0, 0, 0);
    var start = new Date(day);
    start.setHours(0, 0, 0, 0);
    var diff = Math.round((today - start) / 86400000);
    if (diff === 0) return 'Hôm nay';
    if (diff === 1) return 'Hôm qua';
    return start.toLocaleDateString('vi-VN', { weekday: 'long', day: '2-digit', month: '2-digit', year: 'numeric' });
  }

  function updateLibraryUrl() {
    var url = new URL(window.location.href);
    if (state.tab !== 'public') url.searchParams.set('tab', state.tab);
    else url.searchParams.delete('tab');
    window.history.replaceState(window.history.state, '', url);
  }

  async function load() {
    updateLibraryScope();
    grid.innerHTML = '<div class="lib-loading"><i class="fa-solid fa-spinner fa-spin"></i> Đang tải...</div>';
    empty.hidden = true;
    try {
      var path;
      var q = new URLSearchParams({
        sort: state.sort,
        page: String(state.page),
        size: String(state.size)
      });
      if (state.title) q.set('title', state.title);
      if (state.tab === 'my' && state.folderId !== null) q.set('folderId', String(state.folderId));

      if (state.tab === 'my') {
        path = '/api/flashcards/my?' + q.toString();
      } else if (state.tab === 'favorites') {
        path = '/api/flashcards/favorites?' + q.toString();
      } else if (state.tab === 'history') {
        path = '/api/flashcards/history?' + q.toString();
      } else {
        path = '/api/flashcards/public?' + q.toString();
      }

      var page = await FlashApi.get(path);
      render(page);
    } catch (e) {
      grid.innerHTML = '';
      FlashShell.showToast(e.message || 'Không tải được thư viện', 'err');
    }
  }

  async function loadFolders() {
    state.folders = await FlashApi.get('/api/flashcards/folders') || [];
    renderFolders();
  }

  function renderFolders() {
    folderList.innerHTML = state.folders.map(function (folder) {
      return '<div class="folder-row">' +
        '<button type="button" class="folder-filter" data-folder-filter="' + folder.id + '">' +
          '<i class="fa-solid fa-folder"></i><span>' + FlashShell.esc(folder.name) + '</span><small>' + (folder.setCount || 0) + '</small>' +
        '</button>' +
        '<button type="button" class="folder-icon-btn" data-folder-rename="' + folder.id + '" title="Đổi tên"><i class="fa-solid fa-pen"></i></button>' +
        '<button type="button" class="folder-icon-btn folder-icon-btn--danger" data-folder-delete="' + folder.id + '" title="Xóa thư mục"><i class="fa-solid fa-trash"></i></button>' +
      '</div>';
    }).join('');
    folderList.querySelectorAll('[data-folder-filter]').forEach(function (button) {
      button.addEventListener('click', function () { selectFolder(button.getAttribute('data-folder-filter')); });
    });
    folderList.querySelectorAll('[data-folder-rename]').forEach(function (button) {
      button.addEventListener('click', function () { renameFolder(Number(button.getAttribute('data-folder-rename'))); });
    });
    folderList.querySelectorAll('[data-folder-delete]').forEach(function (button) {
      button.addEventListener('click', function () { deleteFolder(Number(button.getAttribute('data-folder-delete'))); });
    });
    paintActiveFolder();
  }

  function selectFolder(value) {
    if (mobileLibrary.matches) {
      state.tab = 'my';
      updateLibraryUrl();
      var dropdown = document.getElementById('lib-folder-filter');
      if (dropdown) {
        dropdown.open = false;
        dropdown.querySelector('summary').focus({ preventScroll: true });
      }
    }
    state.folderId = value === 'all' ? null : Number(value);
    state.page = 0;
    // A folder belongs to "Bộ thẻ của tôi": picking one from the review tab switches back to that list.
    if (state.tab !== 'my') { state.tab = 'my'; updateLibraryUrl(); }
    paintActiveFolder();
    showTab();
  }

  function paintActiveFolder() {
    var label = document.getElementById('lib-folder-label');
    var selected = state.folders.find(function (folder) { return folder.id === state.folderId; });
    if (label) label.textContent = state.folderId === null ? 'Thư mục' : state.folderId === 0 ? 'Chưa phân loại' : selected ? selected.name : 'Thư mục';
    document.querySelectorAll('[data-folder-filter]').forEach(function (button) {
      var value = button.getAttribute('data-folder-filter');
      button.classList.toggle('is-active', state.folderId === null ? value === 'all' : Number(value) === state.folderId);
    });
  }

  async function createFolder() {
    var name = await FlashShell.requestFolderName();
    if (!name || !name.trim()) return;
    try {
      await FlashApi.post('/api/flashcards/folders', { name: name.trim() });
      await loadFolders();
      FlashShell.showToast('Đã tạo thư mục', 'ok');
    } catch (e) {
      FlashShell.showToast(e.message || 'Không tạo được thư mục', 'err');
    }
  }

  async function renameFolder(id) {
    var current = state.folders.find(function (folder) { return folder.id === id; });
    var name = await FlashShell.requestFolderName({ rename: true, name: current ? current.name : '' });
    if (!name || !name.trim()) return;
    try {
      await FlashApi.put('/api/flashcards/folders/' + id, { name: name.trim() });
      await loadFolders();
      var renameButton = folderList.querySelector('[data-folder-rename="' + id + '"]');
      if (renameButton) renameButton.focus({ preventScroll: true });
    } catch (e) {
      FlashShell.showToast(e.message || 'Không đổi được tên thư mục', 'err');
    }
  }

  async function deleteFolder(id) {
    if (!confirm('Xóa thư mục? Các bộ thẻ bên trong sẽ chuyển về Chưa phân loại.')) return;
    try {
      await FlashApi.del('/api/flashcards/folders/' + id);
      if (state.folderId === id) state.folderId = null;
      await loadFolders();
      load();
    } catch (e) {
      FlashShell.showToast(e.message || 'Không xóa được thư mục', 'err');
    }
  }

  async function moveSetToFolder(setId, value) {
    try {
      await FlashApi.put('/api/flashcards/' + setId + '/folder', { folderId: value === '0' ? null : Number(value) });
      await loadFolders();
      load();
    } catch (e) {
      FlashShell.showToast(e.message || 'Không chuyển được bộ thẻ', 'err');
    }
  }

  function folderOptions(selectedId) {
    var options = '<option value="0">Chưa phân loại</option>';
    state.folders.forEach(function (folder) {
      options += '<option value="' + folder.id + '" ' + (folder.id === selectedId ? 'selected' : '') + '>' + FlashShell.esc(folder.name) + '</option>';
    });
    return options;
  }

  function ratingBadge(s) {
    var avg = s.avgRating != null ? Number(s.avgRating).toFixed(1) : '—';
    return '<span class="lib-card__rating" title="Đánh giá ' + avg + ' trên 5"><i class="fa-solid fa-star" aria-hidden="true"></i> ' + avg + '</span>';
  }

  function moderationBadge(s) {
    if (s.moderationStatus === 'REVIEW') {
      return '<span class="tag tag-review">Chờ duyệt</span>';
    }
    if (s.moderationStatus === 'BLOCKED') {
      return '<span class="tag tag-blocked">Bị chặn public</span>';
    }
    return '';
  }

  function render(page) {
    var items = (page && page.content) || [];
    state.totalPages = page ? page.totalPages : 0;
    pageLabel.textContent = (state.page + 1) + ' / ' + Math.max(1, state.totalPages);
    pager.hidden = state.totalPages <= 1;

    if (!items.length) {
      grid.innerHTML = '';
      var noFavorites = state.tab === 'favorites' && !state.title;
      var noHistory = state.tab === 'history' && !state.title;
      document.getElementById('lib-empty-title').textContent = noFavorites ? 'Chưa có bộ thẻ yêu thích'
        : noHistory ? 'Chưa có lịch sử' : 'Chưa tìm thấy bộ thẻ phù hợp';
      document.getElementById('lib-empty-text').textContent = noFavorites
        ? 'Bấm biểu tượng tim trên một bộ thẻ để lưu nó vào đây.'
        : noHistory ? 'Bộ thẻ bạn mở sẽ hiện ở đây để quay lại học tiếp.'
        : 'Thử đổi từ khóa, chuyển tab hoặc tạo bộ thẻ đầu tiên của riêng bạn.';
      empty.hidden = false;
      return;
    }
    empty.hidden = true;

    var lastDay = null;
    grid.innerHTML = items.map(function (s) {
      // Lịch sử: một dòng tiêu đề mỗi ngày ghé, như lịch sử YouTube.
      var dayHeading = '';
      if (state.tab === 'history' && s.viewedAt) {
        var day = historyDay(s.viewedAt);
        if (day !== lastDay) dayHeading = '<h3 class="lib-history-day">' + day + '</h3>';
        lastDay = day;
      }
      var totalCards = s.totalCards || 0;
      var setTitle = s.title || 'Bản nháp chưa đặt tên';
      var setHref = s.draft ? '/flashcard/editor.html?id=' + s.id : '/flashcard/study.html?setId=' + s.id;
      var thumb = s.thumbnail
        ? '<img src="' + FlashShell.esc(s.thumbnail) + '" alt="" class="lib-card__thumb"/>'
        : '';
      var vis = s.visibility === 'PUBLIC'
        ? '<span class="tag tag-public">Công khai</span>'
        : '<span class="tag tag-private">Riêng tư</span>';
      var draftBadge = s.draft ? '<span class="tag tag-draft">Bản nháp</span>' : '';
      var folderBadge = s.folderName ? '<span class="tag tag-folder"><i class="fa-solid fa-folder"></i> ' + FlashShell.esc(s.folderName) + '</span>' : '';
      var actions = '';
      if (s.ownedByMe && !s.draft) {
        // Drafts already open the editor from the main button.
        actions =
            '<a class="btn btn--ghost btn-ghost btn-sm lib-icon-action" href="/flashcard/editor.html?id=' + s.id + '" title="Sửa bộ thẻ" aria-label="Sửa bộ thẻ"><i class="fa-solid fa-pen" aria-hidden="true"></i></a>';
      }
      if (!s.ownedByMe) {
        actions =
            '<button type="button" class="btn btn--ghost btn-ghost btn-sm lib-icon-action" data-clone="' + s.id + '" title="Lưu bản sao" aria-label="Lưu bản sao"><i class="fa-solid fa-clone" aria-hidden="true"></i></button>';
      }
      actions +=
          '<button type="button" class="btn btn--ghost btn-ghost btn-sm lib-icon-action" data-export="' + s.id + '" title="Xuất bộ thẻ" aria-label="Xuất bộ thẻ" aria-haspopup="dialog"><i class="fa-solid fa-download"></i></button>';
      if (state.tab === 'history') {
        actions += '<button type="button" class="btn btn--ghost btn-ghost btn-sm lib-icon-action" data-history-remove="' + s.id + '" title="Xoá khỏi lịch sử" aria-label="Xoá khỏi lịch sử"><i class="fa-solid fa-xmark" aria-hidden="true"></i></button>';
      }
      if (!s.draft) {
        actions += favoriteButton(s.id, Boolean(s.favorited));
        // Only public sets can be opened by other people, so only they get a share link.
        var shareable = s.visibility === 'PUBLIC';
        actions +=
            '<button type="button" class="btn btn--ghost btn-ghost btn-sm lib-icon-action" data-share="' + s.id + '"' +
            (shareable ? ' title="Chia sẻ link bộ thẻ"' : ' disabled title="Chỉ chia sẻ được bộ thẻ công khai"') +
            ' aria-label="Chia sẻ bộ thẻ"><i class="fa-solid fa-share-nodes"></i></button>';
      }
      if (s.ownedByMe) {
        actions += '<button type="button" class="btn btn--ghost btn-ghost btn-sm lib-icon-action lib-icon-action--danger" data-delete="' + s.id + '" title="Xóa bộ thẻ" aria-label="Xóa bộ thẻ"><i class="fa-solid fa-trash" aria-hidden="true"></i></button>';
      }
      var cardVisual = s.thumbnail
        ? '<a class="lib-card__link" href="' + setHref + '" aria-label="Xem bộ ' + FlashShell.esc(setTitle) + '">' +
            thumb +
            '<div class="lib-card__meta">' + ratingBadge(s) + '</div>' +
          '</a>'
        : '<div class="lib-card__meta lib-card__meta--no-thumb">' + ratingBadge(s) + '</div>';
      return dayHeading + (
        '<article class="lib-card' + (s.thumbnail ? '' : ' lib-card--no-thumb') + '" data-set-id="' + s.id + '" data-set-owned="' + Boolean(s.ownedByMe) + '" data-set-visibility="' + FlashShell.esc(s.visibility || 'PRIVATE') + '" data-set-draft="' + Boolean(s.draft) + '">' +
          cardVisual +
          '<div class="lib-card__body">' +
            '<h3 class="lib-card__title"><a href="' + setHref + '">' +
              FlashShell.esc(setTitle) + '</a></h3>' +
            '<div class="lib-card__count">' + totalCards + ' từ</div>' +
            (s.ownedByMe && state.tab === 'my' ? '<label class="lib-folder-select"><span>Thư mục</span><select data-jl-select data-move-set="' + s.id + '">' + folderOptions(s.folderId) + '</select></label>' : '') +
            '<div class="lib-card__actions">' +
              (s.draft
                ? '<a class="btn btn--primary btn-primary btn-sm lib-icon-action" href="/flashcard/editor.html?id=' + s.id + '" title="Tiếp tục soạn" aria-label="Tiếp tục soạn"><i class="fa-solid fa-pen" aria-hidden="true"></i></a>'
                : '<a class="btn btn--primary btn-primary btn-sm lib-icon-action" href="/flashcard/study.html?setId=' + s.id + '" title="Học ngay" aria-label="Học ngay"><i class="fa-solid fa-play" aria-hidden="true"></i></a>') +
              actions +
            '</div>' +
            '<div class="lib-card__foot">' +
              '<span class="lib-card__owner"><span class="lib-card__avatar"><i class="fa-solid fa-user"></i></span>' + FlashShell.esc(s.ownerName || 'Người học KotsuKotsu') + '</span>' +
              '<span class="lib-card__usage" title="Số lượt hoàn thành"><i class="fa-solid fa-graduation-cap"></i> ' + (s.studyCount || 0) + ' lượt học</span>' +
            '</div>' +
          '</div>' +
        '</article>'
      );
    }).join('');

    grid.querySelectorAll('[data-clone]').forEach(function (btn) {
      btn.addEventListener('click', function () { doClone(Number(btn.getAttribute('data-clone'))); });
    });
    grid.querySelectorAll('[data-export]').forEach(function (btn) {
      btn.addEventListener('click', function () { openExportModal(Number(btn.getAttribute('data-export'))); });
    });
    grid.querySelectorAll('[data-favorite]').forEach(function (btn) {
      btn.addEventListener('click', function () { toggleFavorite(btn); });
    });
    grid.querySelectorAll('[data-history-remove]').forEach(function (btn) {
      btn.addEventListener('click', async function () {
        btn.disabled = true;
        try {
          await FlashApi.del('/api/flashcards/history/' + btn.getAttribute('data-history-remove'));
          load();
        } catch (e) {
          btn.disabled = false;
          FlashShell.showToast(e.message || 'Không xoá được khỏi lịch sử', 'err');
        }
      });
    });
    grid.querySelectorAll('[data-share]').forEach(function (btn) {
      btn.addEventListener('click', function () { doShare(Number(btn.getAttribute('data-share'))); });
    });
    grid.querySelectorAll('[data-delete]').forEach(function (btn) {
      btn.addEventListener('click', function () { doDelete(Number(btn.getAttribute('data-delete'))); });
    });
    grid.querySelectorAll('[data-move-set]').forEach(function (select) {
      select.addEventListener('change', function () {
        moveSetToFolder(Number(select.getAttribute('data-move-set')), select.value);
      });
    });
  }

  function favoriteButton(id, favorited) {
    return '<button type="button" class="btn btn--ghost btn-ghost btn-sm lib-icon-action lib-favorite' + (favorited ? ' is-favorite' : '') +
      '" data-favorite="' + id + '" aria-pressed="' + favorited + '" title="' + (favorited ? 'Bỏ yêu thích' : 'Yêu thích') +
      '" aria-label="Yêu thích bộ thẻ"><i class="fa-' + (favorited ? 'solid' : 'regular') + ' fa-heart" aria-hidden="true"></i></button>';
  }

  /** Heart toggle; in the "Yêu thích" tab an un-favorited set leaves the list right away. */
  async function toggleFavorite(btn) {
    if (btn.disabled) return;
    btn.disabled = true;
    try {
      var result = await FlashApi.post('/api/flashcards/' + btn.getAttribute('data-favorite') + '/favorite', {});
      var favorited = Boolean(result && result.favorited);
      if (!favorited && state.tab === 'favorites') { load(); return; }
      btn.outerHTML = favoriteButton(Number(btn.getAttribute('data-favorite')), favorited);
      var fresh = grid.querySelector('[data-favorite="' + btn.getAttribute('data-favorite') + '"]');
      if (fresh) fresh.addEventListener('click', function () { toggleFavorite(fresh); });
      FlashShell.showToast(favorited ? 'Đã thêm vào Yêu thích' : 'Đã bỏ khỏi Yêu thích', 'ok');
    } catch (e) {
      btn.disabled = false;
      FlashShell.showToast(e.message || 'Không cập nhật được Yêu thích', 'err');
    }
  }

  function openContextMenu(id, visibility, draft, x, y) {
    contextSetId = id;
    contextSetVisibility = visibility;
    contextMenu.querySelector('[data-context-action="visibility"]').hidden = draft;
    contextMenu.hidden = false;
    var left = Math.min(x, window.innerWidth - contextMenu.offsetWidth - 10);
    var top = Math.min(y, window.innerHeight - contextMenu.offsetHeight - 10);
    contextMenu.style.left = Math.max(10, left) + 'px';
    contextMenu.style.top = Math.max(10, top) + 'px';
  }

  function closeContextMenu() {
    if (!contextMenu) return;
    contextMenu.hidden = true;
    contextSetId = null;
    contextSetVisibility = null;
  }

  function handleContextAction(action) {
    var id = contextSetId;
    var visibility = contextSetVisibility;
    closeContextMenu();
    if (!id) return;
    if (action === 'edit') window.location.href = '/flashcard/editor.html?id=' + id;
    if (action === 'visibility') toggleVis(id, visibility);
    if (action === 'delete') doDelete(id);
  }

  /* ── Xuất bộ thẻ: xem trước kiểu Quizlet cho Văn bản / Excel / CSV ── */
  var TERM_SEPARATORS = { tab: '\t', comma: ',' };
  var ROW_SEPARATORS = { newline: '\n', semicolon: ';' };
  var EXPORT_ICONS = { text: 'fa-file-lines', xlsx: 'fa-file-excel', csv: 'fa-file-csv' };
  var exportTab = 'text';
  var exportCsv = null; // { hanViet, name, blob, text } — the exact file shown in the CSV preview
  var exportCsvRequest = 0;

  function bindExportModal() {
    document.getElementById('export-close').addEventListener('click', closeExportModal);
    document.getElementById('export-cancel').addEventListener('click', closeExportModal);
    exportModal.addEventListener('click', function (event) {
      if (event.target === exportModal) closeExportModal();
    });
    exportModal.querySelectorAll('[data-export-tab]').forEach(function (tab) {
      tab.addEventListener('click', function () { selectExportTab(tab.getAttribute('data-export-tab')); });
      tab.addEventListener('keydown', onExportTabKey);
    });
    exportModal.querySelectorAll('input[type="radio"]').forEach(function (input) {
      input.addEventListener('change', renderExportPreview);
    });
    document.getElementById('export-hanviet').addEventListener('change', renderExportPreview);
    ['export-term-custom', 'export-row-custom'].forEach(function (id) {
      document.getElementById(id).addEventListener('input', renderExportPreview);
    });
    document.getElementById('export-copy').addEventListener('click', copyExportText);
    document.getElementById('export-txt').addEventListener('click', downloadExportText);
    document.getElementById('export-xlsx').addEventListener('click', function () {
      if (exportSet) doExport(exportSet.id, 'xlsx');
    });
    document.getElementById('export-csv-download').addEventListener('click', downloadExportCsv);
  }

  async function openExportModal(id) {
    closeContextMenu();
    exportSet = null;
    exportCsv = null;
    document.getElementById('export-title').textContent = 'Xuất bộ thẻ';
    document.getElementById('export-preview').value = '';
    document.getElementById('export-csv').value = '';
    document.getElementById('export-table').innerHTML = '';
    document.getElementById('export-meta').textContent = 'Đang tải bộ thẻ...';
    setExportBusy(true);
    selectExportTab('text', true);
    exportModal.hidden = false;
    try {
      var set = await FlashApi.get('/api/flashcards/' + id);
      if (exportModal.hidden) return;
      exportSet = set;
      document.getElementById('export-title').textContent = 'Xuất bộ thẻ: ' + (set.title || 'Chưa đặt tên');
      setExportBusy(false);
      renderExportPreview();
      document.getElementById('export-tab-text').focus();
    } catch (e) {
      document.getElementById('export-meta').textContent = e.message || 'Không tải được bộ thẻ';
    }
  }

  function closeExportModal() {
    if (!exportModal || exportModal.hidden) return;
    exportModal.hidden = true;
    exportSet = null;
    exportCsv = null;
  }

  function setExportBusy(busy) {
    exportModal.querySelectorAll('[data-export-for]').forEach(function (btn) { btn.disabled = busy; });
  }

  function selectExportTab(tab, silent) {
    exportTab = tab;
    // The header badge follows the selected format (colour comes from CSS via data-format).
    document.getElementById('export-dialog').setAttribute('data-format', tab);
    document.getElementById('export-badge-icon').className = 'fa-solid ' + EXPORT_ICONS[tab];
    exportModal.querySelectorAll('[data-export-tab]').forEach(function (button) {
      var active = button.getAttribute('data-export-tab') === tab;
      button.classList.toggle('is-active', active);
      button.setAttribute('aria-selected', String(active));
      button.tabIndex = active ? 0 : -1;
    });
    exportModal.querySelectorAll('[data-export-panel]').forEach(function (panel) {
      panel.hidden = panel.getAttribute('data-export-panel') !== tab;
    });
    exportModal.querySelectorAll('[data-export-for]').forEach(function (button) {
      button.hidden = button.getAttribute('data-export-for').split(' ').indexOf(tab) < 0;
    });
    if (!silent) renderExportPreview();
  }

  function onExportTabKey(event) {
    if (event.key !== 'ArrowRight' && event.key !== 'ArrowLeft') return;
    var tabs = Array.prototype.slice.call(exportModal.querySelectorAll('[data-export-tab]'));
    var index = tabs.indexOf(event.currentTarget) + (event.key === 'ArrowRight' ? 1 : -1);
    var next = tabs[(index + tabs.length) % tabs.length];
    selectExportTab(next.getAttribute('data-export-tab'));
    next.focus();
    event.preventDefault();
  }

  function withHanViet() {
    return document.getElementById('export-hanviet').checked;
  }

  function selectedSeparator(name, presets, customId) {
    var choice = exportModal.querySelector('input[name="' + name + '"]:checked').value;
    var custom = document.getElementById(customId);
    custom.disabled = choice !== 'custom';
    // An empty custom separator falls back to the first preset so cards never run together.
    if (choice === 'custom') return custom.value || presets[Object.keys(presets)[0]];
    return presets[choice];
  }

  function flattenCell(value) {
    return String(value || '').replace(/\s*[\r\n]+\s*/g, ' ').trim();
  }

  /* Nghĩa: the stored meaning, else the back without its "reading — " prefix (same as the server export). */
  function exportMeaning(card) {
    if (card.meaning) return card.meaning;
    var back = card.back || '';
    var prefix = card.reading ? card.reading + ' — ' : '';
    return prefix && back.indexOf(prefix) === 0 ? back.slice(prefix.length) : back;
  }

  /* Same four columns as the server export: Kanji, Cách đọc, Nghĩa, Hán Việt (the last one optional). */
  function exportRows() {
    return ((exportSet && exportSet.cards) || []).map(function (card) {
      var cells = [card.front, card.reading, exportMeaning(card)];
      if (withHanViet()) cells.push(card.hanViet);
      return cells.map(flattenCell);
    });
  }

  function buildExportText() {
    if (!exportSet) return '';
    var termSep = selectedSeparator('export-term-sep', TERM_SEPARATORS, 'export-term-custom');
    var rowSep = selectedSeparator('export-row-sep', ROW_SEPARATORS, 'export-row-custom');
    return exportRows().map(function (cells) {
      // Drop an empty trailing Hán Việt cell; Kanji/Cách đọc/Nghĩa always stay so the import keeps column order.
      while (cells.length > 3 && !cells[cells.length - 1]) cells.pop();
      return cells.join(termSep);
    }).join(rowSep);
  }

  function buildExportTable() {
    var header = ['#', 'Kanji', 'Cách đọc', 'Nghĩa'];
    if (withHanViet()) header.push('Hán Việt');
    var body = exportRows().map(function (cells, index) {
      return '<tr><th scope="row">' + (index + 1) + '</th>' +
        cells.map(function (cell) { return '<td>' + FlashShell.esc(cell) + '</td>'; }).join('') + '</tr>';
    }).join('');
    return '<thead><tr>' + header.map(function (name) { return '<th scope="col">' + name + '</th>'; }).join('') + '</tr></thead>' +
      '<tbody>' + body + '</tbody>';
  }

  function renderExportPreview() {
    if (!exportSet) return;
    var count = (exportSet.cards || []).length;
    document.getElementById('export-meta').textContent = count + ' thẻ';
    if (exportTab === 'text') document.getElementById('export-preview').value = buildExportText();
    if (exportTab === 'xlsx') document.getElementById('export-table').innerHTML = buildExportTable();
    if (exportTab === 'csv') loadExportCsv();
  }

  /* The CSV preview is the server file itself, so what the user sees is exactly what gets saved. */
  async function loadExportCsv() {
    var hanViet = withHanViet();
    if (exportCsv && exportCsv.hanViet === hanViet) {
      document.getElementById('export-csv').value = exportCsv.text;
      return;
    }
    var request = ++exportCsvRequest;
    var setId = exportSet.id;
    var preview = document.getElementById('export-csv');
    preview.value = '';
    document.getElementById('export-meta').textContent = 'Đang tạo file CSV...';
    setExportBusy(true);
    try {
      var file = await FlashApi.fetchFile('/api/flashcards/' + setId + '/export?format=csv&hanViet=' + hanViet, 'flashcards.csv');
      var text = (await file.blob.text()).replace(/^\uFEFF/, '');
      if (request !== exportCsvRequest || !exportSet || exportSet.id !== setId) return;
      exportCsv = { hanViet: hanViet, name: file.name, blob: file.blob, text: text };
      preview.value = text;
      document.getElementById('export-meta').textContent = (exportSet.cards || []).length + ' thẻ';
    } catch (e) {
      if (request === exportCsvRequest) document.getElementById('export-meta').textContent = e.message || 'Không tạo được file CSV';
    } finally {
      if (request === exportCsvRequest) setExportBusy(false);
    }
  }

  async function copyExportText() {
    var preview = document.getElementById(exportTab === 'csv' ? 'export-csv' : 'export-preview');
    if (await copyText(preview.value)) {
      FlashShell.showToast('Đã sao chép nội dung', 'ok');
    } else {
      FlashShell.showToast('Không sao chép được, hãy bôi đen và nhấn Ctrl+C', 'err');
    }
  }

  function downloadExportText() {
    if (!exportSet) return;
    var name = (exportSet.title || 'flashcards').replace(/[\\/:*?"<>|\r\n\t]+/g, '_').trim() + '.txt';
    FlashApi.saveFile(new Blob([buildExportText()], { type: 'text/plain;charset=utf-8' }), name);
    FlashShell.showToast('Đã xuất ' + name, 'ok');
  }

  function downloadExportCsv() {
    if (!exportCsv) return;
    FlashApi.saveFile(exportCsv.blob, exportCsv.name);
    FlashShell.showToast('Đã xuất ' + exportCsv.name, 'ok');
  }

  async function doExport(id, format) {
    try {
      var path = '/api/flashcards/' + id + '/export?format=' + encodeURIComponent(format) + '&hanViet=' + withHanViet();
      var name = await FlashApi.download(path, 'flashcards.' + format);
      FlashShell.showToast('Đã xuất ' + (name || 'file'), 'ok');
    } catch (e) {
      FlashShell.showToast(e.message || 'Xuất file thất bại', 'err');
    }
  }

  async function doShare(id) {
    var url = window.location.origin + '/flashcard/study.html?setId=' + id;
    if (await copyText(url)) {
      FlashShell.showToast('Đã sao chép link chia sẻ', 'ok');
    } else {
      window.prompt('Sao chép link chia sẻ:', url);
    }
  }

  /* Clipboard API needs HTTPS or localhost; fall back to a hidden textarea on plain HTTP. */
  async function copyText(text) {
    try {
      await navigator.clipboard.writeText(text);
      return true;
    } catch (e) {
      var area = document.createElement('textarea');
      area.value = text;
      area.setAttribute('readonly', '');
      area.style.position = 'fixed';
      area.style.opacity = '0';
      document.body.appendChild(area);
      area.select();
      var copied = false;
      try { copied = document.execCommand('copy'); } catch (ignored) { copied = false; }
      area.remove();
      return copied;
    }
  }

  async function doClone(id) {
    if (!FlashShell.requireLogin('Đăng nhập để nhân bản')) return;
    try {
      var set = await FlashApi.post('/api/flashcards/' + id + '/clone', {});
      FlashShell.showToast('Đã nhân bản: ' + set.title, 'ok');
      state.tab = 'my';
      state.page = 0;
      load();
    } catch (e) {
      FlashShell.showToast(e.message || 'Nhân bản thất bại', 'err');
    }
  }

  async function doDelete(id) {
    pendingDeleteId = id;
    document.getElementById('delete-set-modal').hidden = false;
    document.getElementById('cancel-delete-set').focus();
  }

  function closeDeleteModal() {
    pendingDeleteId = null;
    document.getElementById('delete-set-modal').hidden = true;
  }

  async function confirmDelete() {
    if (!pendingDeleteId) return;
    var id = pendingDeleteId;
    try {
      await FlashApi.del('/api/flashcards/' + id);
      FlashShell.showToast('Đã xóa', 'ok');
      closeDeleteModal();
      load();
    } catch (e) {
      FlashShell.showToast(e.message || 'Xóa thất bại', 'err');
    }
  }

  async function toggleVis(id, cur) {
    try {
      var detail = await FlashApi.get('/api/flashcards/' + id);
      var next = cur === 'PUBLIC' ? 'PRIVATE' : 'PUBLIC';
      var updated = await FlashApi.put('/api/flashcards/' + id, {
        title: detail.title,
        description: detail.description,
        thumbnail: detail.thumbnail,
        visibility: next
      });
      if (updated && updated.pendingReview) {
        alert(updated.moderationMessage ||
          'Nội dung đang chờ kiểm duyệt. Bộ thẻ được lưu ở chế độ Chỉ mình tôi.');
      } else {
        FlashShell.showToast(
          'Đã đổi sang ' + (updated.visibility === 'PUBLIC' ? 'Công khai' : 'Riêng tư'),
          'ok'
        );
      }
      load();
    } catch (e) {
      FlashShell.showToast(e.message || 'Không đổi được chế độ hiển thị', 'err');
    }
  }
})();
