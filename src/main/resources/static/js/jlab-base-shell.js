/**
 * JLAS shared feature shell.
 *
 * This is the single markup and behaviour source for pages that cannot share
 * a Thymeleaf fragment (the application also serves standalone HTML files).
 * It intentionally uses IDs only so legacy module classes cannot capture it.
 *
 * Navigation contract: docs/navigation-contract.md.
 * /learning/path is the visual and behaviour reference. Page scripts must not
 * bind duplicate handlers to any jlabBase* element.
 */
(function () {
  'use strict';

  // Standalone feature pages also share the CP currency treatment.
  if (!window.JlasCpUnit && !document.querySelector('script[src*="/js/components/cp-unit.js"]')) {
    var cpUnitScript = document.createElement('script');
    cpUnitScript.src = '/js/components/cp-unit.js?v=20261123-gold';
    document.head.appendChild(cpUnitScript);
  }

  // owner 18/12: sakura petals + button burst on every learner page
  if (!document.querySelector('script[src*="/js/learner-sakura.js"]')) {
    var sakuraScript = document.createElement('script');
    sakuraScript.src = '/js/learner-sakura.js?v=20261218c';
    document.head.appendChild(sakuraScript);
  }

  // owner 18/12: one skeleton loading look on every learner page
  if (!document.querySelector('script[src*="/js/learner-skeleton.js"]')) {
    var skelScript = document.createElement('script');
    skelScript.src = '/js/learner-skeleton.js?v=20261218i';
    document.head.appendChild(skelScript);
  }

  // Set the active theme before first paint to avoid a light→dark flash.
  // The theme switch is mounted separately by theme.js. Resolve the same
  // saved/system preference here before the shared navigation is mounted.
  (function () {
    var stored = null;
    try { stored = localStorage.getItem('jlas-theme'); } catch (error) { stored = null; }
    var theme = stored === 'dark' || stored === 'light' ? stored : (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light');
    document.documentElement.setAttribute('data-theme', theme);
    document.documentElement.classList.remove('light', 'dark');
    document.documentElement.classList.add(theme);
  })();

  if (window.JLabBaseShell) {
    window.JLabBaseShell.mount();
    return;
  }

  var state = {
    mounted: false,
    eventsBound: false,
    mobileNavOpen: false,
    bottomNavCollapsed: false,
    noticeTimer: null,
    unread: 0
  };

  var ids = {
    document: 'jlabBaseDocument',
    mount: 'jlabBaseShellMount',
    page: 'jlabBasePage',
    background: 'jlabBaseBackground',
    header: 'jlabBaseHeader',
    headerInner: 'jlabBaseHeaderInner',
    brand: 'jlabBaseBrand',
    brandLogo: 'jlabBaseBrandLogo',
    primaryNav: 'jlabBasePrimaryNav',
    navToggle: 'jlabBaseNavToggle',
    bottomNav: 'jlabBaseBottomNav',
    bottomNavToggle: 'jlabBaseBottomNavToggle',
    bottomAccountButton: 'jlabBaseBottomAccountButton',
    homeLink: 'jlabBaseHomeLink',
    homeIcon: 'jlabBaseHomeIcon',
    homeLabel: 'jlabBaseHomeLabel',
    onyomiItem: 'jlabBaseOnyomiItem',
    onyomiIcon: 'jlabBaseOnyomiIcon',
    textbooksLink: 'jlabBaseTextbooksLink',
    textbooksIcon: 'jlabBaseTextbooksIcon',
    textbooksLabel: 'jlabBaseTextbooksLabel',
    examsWrapper: 'jlabBaseExamsWrapper',
    examsButton: 'jlabBaseExamsButton',
    examsMenu: 'jlabBaseExamsMenu',
    examsIcon: 'jlabBaseExamsIcon',
    examsLabel: 'jlabBaseExamsLabel',
    examsChevron: 'jlabBaseExamsChevron',
    testBuilderWrapper: 'jlabBaseTestBuilderWrapper',
    testBuilderButton: 'jlabBaseTestBuilderButton',
    testBuilderIcon: 'jlabBaseTestBuilderIcon',
    testBuilderLabel: 'jlabBaseTestBuilderLabel',
    testBuilderChevron: 'jlabBaseTestBuilderChevron',
    testBuilderMenu: 'jlabBaseTestBuilderMenu',
    smartTestItem: 'jlabBaseSmartTestItem',
    jlptItem: 'jlabBaseJlptItem',
    jlptIcon: 'jlabBaseJlptIcon',
    jlptLabel: 'jlabBaseJlptLabel',
    examSmartTestIcon: 'jlabBaseExamSmartTestIcon',
    examJlptItem: 'jlabBaseExamJlptItem',
    examJlptIcon: 'jlabBaseExamJlptIcon',
    examJlptLabel: 'jlabBaseExamJlptLabel',
    learnPathItem: 'jlabBaseLearnPathItem',
    learnPathItemIcon: 'jlabBaseLearnPathItemIcon',
    learnPathItemLabel: 'jlabBaseLearnPathItemLabel',
    lookupLink: 'jlabBaseLookupLink',
    lookupIcon: 'jlabBaseLookupIcon',
    lookupLabel: 'jlabBaseLookupLabel',
    gameLink: 'jlabBaseGameLink',
    gameIcon: 'jlabBaseGameIcon',
    gameLabel: 'jlabBaseGameLabel',
    communityLink: 'jlabBaseCommunityLink',
    communityIcon: 'jlabBaseCommunityIcon',
    communityLabel: 'jlabBaseCommunityLabel',
    toolsWrapper: 'jlabBaseToolsWrapper',
    toolsButton: 'jlabBaseToolsButton',
    toolsIcon: 'jlabBaseToolsIcon',
    toolsLabel: 'jlabBaseToolsLabel',
    toolsChevron: 'jlabBaseToolsChevron',
    toolsMenu: 'jlabBaseToolsMenu',
    aiCallLink: 'jlabBaseAiCallLink',
    aiCallIcon: 'jlabBaseAiCallIcon',
    aiCallLabel: 'jlabBaseAiCallLabel',
    flashcardLink: 'jlabBaseFlashcardLink',
    flashcardIcon: 'jlabBaseFlashcardIcon',
    flashcardLabel: 'jlabBaseFlashcardLabel',
    shadowingLink: 'jlabBaseShadowingLink',
    shadowingIcon: 'jlabBaseShadowingIcon',
    shadowingLabel: 'jlabBaseShadowingLabel',
    smartTestLink: 'jlabBaseSmartTestLink',
    jlptLink: 'jlabBaseExamJlptItem',
    jlptPracticeLink: 'jlabBaseExamJlptPracticeItem',
    smartTestIcon: 'jlabBaseSmartTestIcon',
    smartTestLabel: 'jlabBaseSmartTestLabel',
    aboutLink: 'jlabBaseAboutLink',
    aboutLabel: 'jlabBaseAboutLabel',
    actions: 'jlabBaseActions',
    guestActions: 'jlabBaseGuestActions',
    loginLink: 'jlabBaseLoginLink',
    registerLink: 'jlabBaseRegisterLink',
    userActions: 'jlabBaseUserActions',
    rewardChip: 'jlabBaseRewardChip',
    rewardStreak: 'jlabBaseRewardStreak',
    rewardStreakIcon: 'jlabBaseRewardStreakIcon',
    rewardCredits: 'jlabBaseRewardCredits',
    notificationWrapper: 'jlabBaseNotificationWrapper',
    notificationButton: 'jlabBaseNotificationButton',
    notificationIcon: 'jlabBaseNotificationIcon',
    notificationBadge: 'jlabBaseNotificationBadge',
    notificationPanel: 'jlabBaseNotificationPanel',
    notificationPanelHeader: 'jlabBaseNotificationPanelHeader',
    notificationTitle: 'jlabBaseNotificationTitle',
    notificationList: 'jlabBaseNotificationList',
    notificationMarkAll: 'jlabBaseNotificationMarkAll',
    notificationViewAll: 'jlabBaseNotificationViewAll',
    notificationEmpty: 'jlabBaseNotificationEmpty',
    notificationEmptyIcon: 'jlabBaseNotificationEmptyIcon',
    notificationEmptyTitle: 'jlabBaseNotificationEmptyTitle',
    notificationEmptyText: 'jlabBaseNotificationEmptyText',
    accountWrapper: 'jlabBaseAccountWrapper',
    avatarButton: 'jlabBaseAvatarButton',
    avatarButtonImage: 'jlabBaseAvatarButtonImage',
    avatarButtonInitials: 'jlabBaseAvatarButtonInitials',
    accountMenu: 'jlabBaseAccountMenu',
    accountSummary: 'jlabBaseAccountSummary',
    accountAvatar: 'jlabBaseAccountAvatar',
    avatarFrameHost: 'jlabBaseAvatarFrameHost',
    accountAvatarFrameHost: 'jlabBaseAccountAvatarFrameHost',
    accountAvatarImage: 'jlabBaseAccountAvatarImage',
    accountAvatarInitials: 'jlabBaseAccountAvatarInitials',
    accountIdentity: 'jlabBaseAccountIdentity',
    accountName: 'jlabBaseAccountName',
    accountEmail: 'jlabBaseAccountEmail',
    profileLink: 'jlabBaseProfileLink',
    profileIcon: 'jlabBaseProfileIcon',
    profileLabel: 'jlabBaseProfileLabel',
    myLearningPathLink: 'jlabBaseMyLearningPathLink',
    myLearningPathIcon: 'jlabBaseMyLearningPathIcon',
    myLearningPathLabel: 'jlabBaseMyLearningPathLabel',
    streakLink: 'jlabBaseStreakLink',
    streakIcon: 'jlabBaseStreakIcon',
    streakLabel: 'jlabBaseStreakLabel',
    premiumLink: 'jlabBasePremiumLink',
    premiumIcon: 'jlabBasePremiumIcon',
    premiumLabel: 'jlabBasePremiumLabel',
    notebookIcon: 'jlabBaseNotebookIcon',
    creditsLink: 'jlabBaseCreditsLink',
    creditsIcon: 'jlabBaseCreditsIcon',
    adminLink: 'jlabBaseAdminLink',
    adminIcon: 'jlabBaseAdminIcon',
    adminLabel: 'jlabBaseAdminLabel',
    accountDivider: 'jlabBaseAccountDivider',
    logoutButton: 'jlabBaseLogoutButton',
    logoutIcon: 'jlabBaseLogoutIcon',
    logoutLabel: 'jlabBaseLogoutLabel',
    notice: 'jlabBaseNotice',
    noticeText: 'jlabBaseNoticeText',
    sanctionBanner: 'jlabBaseSanctionBanner',
    sanctionDialog: 'jlabBaseSanctionDialog'
  };

  /**
   * Nav theo role — cách dùng (thêm mục mới KHÔNG phải sửa logic):
   *   1. Khai báo ở đây: khóa = tên trong `ids` của phần tử nav, giá trị là MỘT trong hai dạng:
   *        { only:   ['ROLE', ...] }  → CHỈ hiện với các role này (khách/không role → ẩn).
   *                                     Phần tử phải render với thuộc tính `hidden` trong shellMarkup()
   *                                     (mặc định ẩn, không lộ dù một khung hình).
   *        { except: ['ROLE', ...] }  → hiện với MỌI người TRỪ các role này (khách vẫn thấy).
   *                                     Phần tử render như bình thường (không `hidden`).
   *      Giá trị role = roles.name trong DB (users.role). Mục KHÔNG khai báo = ai cũng thấy.
   *   2. Không cần sửa CSS: rule chung `#jlabBasePrimaryNav > [hidden]` ẩn mọi mục con; syncNavRoles() đặt
   *      --jlab-nav-count = số mục đang hiện để lưới mobile tự chia cột, và gắn class
   *      `is-role-<role viết thường, _ → ->` lên #jlabBasePrimaryNav (ví dụ is-role-content-creator).
   *   3. Mục là dropdown (có [role=menu] + nút [aria-controls]) bị ẩn thì menu tự đóng.
   * Role lấy từ JlasAuth.getUser().role (cache localStorage, làm mới mỗi lần tải trang qua /api/auth/me) và
   * chỉ tính khi còn đăng nhập (token chưa hết hạn). Đây chỉ là ẩn/hiện giao diện, KHÔNG phải phân quyền:
   * route thật của mục phải tự chặn ở backend (@PreAuthorize), vì gõ thẳng URL vẫn vào được.
   */
  var NAV_ROLES = {
    testBuilderWrapper: { only: ['CONTENT_CREATOR'] },
    gameLink: { except: ['CONTENT_CREATOR'] },
    toolsWrapper: { except: ['CONTENT_CREATOR'] }
  };

  // Roles that can open the shared admin workspace (/admin). Each page and API re-checks on the server.
  var ADMIN_ROLES = ['MODERATOR', 'ADMIN'];

  function byId(id) {
    return document.getElementById(id);
  }

  // The base shell appears on standalone pages too. Keep its icons inline so
  // navigation does not depend on a CDN-hosted icon font being available.
  function icon(id, name, extraClass) {
    var paths = {
      home: '<path d="m3 10 9-7 9 7v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1Z"></path><path d="M9 21v-6h6v6"></path>',
      learning: '<path d="m2 10 10-5 10 5-10 5Z"></path><path d="M6 12v5c3 2 9 2 12 0v-5"></path>',
      route: '<circle cx="6" cy="19" r="2"></circle><circle cx="18" cy="5" r="2"></circle><path d="M8 19h1a4 4 0 0 0 4-4V9a4 4 0 0 1 4-4h1"></path>',
      book: '<path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"></path><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2Z"></path>',
      clipboard: '<rect x="8" y="2" width="8" height="4" rx="1"></rect><path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2"></path>',
      clipboardCheck: '<rect x="8" y="2" width="8" height="4" rx="1"></rect><path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2"></path><path d="m9 14 2 2 4-4"></path>',
      filePlus: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"></path><path d="M14 2v6h6"></path><path d="M12 18v-6M9 15h6"></path>',
      graduation: '<path d="M22 10 12 5 2 10l10 5 10-5Z"></path><path d="M6 12v5c3 2 7 2 10 0v-5"></path>',
      search: '<circle cx="11" cy="11" r="6"></circle><path d="m20 20-4.2-4.2"></path>',
      info: '<circle cx="12" cy="12" r="9"></circle><path d="M12 11v6M12 7h.01"></path>',
      game: '<path d="M6 9h12a4 4 0 0 1 3.9 4.9l-1 4A3 3 0 0 1 18 20H6a3 3 0 0 1-2.9-2.1l-1-4A4 4 0 0 1 6 9Z"></path><path d="M8 14h4M10 12v4M16 14h.01M18 16h.01"></path>',
      grid: '<rect x="4" y="4" width="6" height="6" rx="1"></rect><rect x="14" y="4" width="6" height="6" rx="1"></rect><rect x="4" y="14" width="6" height="6" rx="1"></rect><rect x="14" y="14" width="6" height="6" rx="1"></rect>',
      chevron: '<path d="m6 9 6 6 6-6"></path>',
      message: '<path d="M21 11.5a8.4 8.4 0 0 1-9 8.5 9.8 9.8 0 0 1-4.2-1L3 20l1.3-4A8 8 0 1 1 21 11.5Z"></path>',
      layers: '<path d="m12 3 9 5-9 5-9-5 9-5Z"></path><path d="m3 12 9 5 9-5"></path><path d="m3 16 9 5 9-5"></path>',
      headphones: '<path d="M4 14v-2a8 8 0 0 1 16 0v2"></path><path d="M4 14h2a2 2 0 0 1 2 2v2a2 2 0 0 1-2 2H4Z"></path><path d="M20 14h-2a2 2 0 0 0-2 2v2a2 2 0 0 0 2 2h2Z"></path>',
      bell: '<path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9"></path><path d="M10 21h4"></path>',
      bellOff: '<path d="m3 3 18 18"></path><path d="M17 17H3c0-2 3-2 3-9a6 6 0 0 1 9.5-4.9"></path><path d="M18 8c0 3.2.6 5 1.4 6.1"></path><path d="M10 21h4"></path>',
      users: '<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"></path><circle cx="9" cy="7" r="4"></circle><path d="M22 21v-2a4 4 0 0 0-3-3.9"></path><path d="M16 3.1a4 4 0 0 1 0 7.8"></path>',
      user: '<circle cx="12" cy="8" r="4"></circle><path d="M4 21a8 8 0 0 1 16 0"></path>',
      flame: '<path d="M12 22c4 0 7-2.7 7-6.7 0-3.8-2.5-6.1-5.3-9.3.2 2.8-1.1 4.4-3.2 5.8.1-2.8-1.1-4.9-2.9-6.8C6.6 7.8 5 10.2 5 13.2 5 18.1 8 22 12 22Z"></path>',
      shield: '<path d="M12 3 20 7v5c0 5-3.4 8-8 9-4.6-1-8-4-8-9V7Z"></path><rect x="9" y="11" width="6" height="5" rx="1"></rect><path d="M10.5 11V9.5a1.5 1.5 0 0 1 3 0V11"></path>',
      chart: '<path d="M4 19V5"></path><path d="M4 19h16"></path><path d="m7 15 3-4 3 2 4-6"></path>',
      award: '<circle cx="12" cy="8" r="6"></circle><path d="M8.2 13 7 22l5-3 5 3-1.2-9"></path>',
      coins: '<circle cx="8" cy="8" r="6"></circle><path d="M18.09 10.37A6 6 0 1 1 10.34 18"></path><path d="M7 6h1v4"></path><path d="m16.71 13.88.7.71-2.82 2.82"></path>',
      logout: '<path d="M10 17l5-5-5-5"></path><path d="M15 12H3"></path><path d="M21 3v18"></path>'
    };
    return '<svg' + (id ? ' id="' + id + '"' : '') + ' class="jlab-base-icon' + (extraClass ? ' ' + extraClass : '') + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" focusable="false">' + paths[name] + '</svg>';
  }

  function replaceIcon(id, name, extraClass) {
    var element = byId(id);
    if (element) element.outerHTML = icon(id, name, extraClass);
  }

  function replaceShellIcons() {
    replaceIcon(ids.homeIcon, 'home');
    replaceIcon(ids.onyomiIcon, 'route');
    replaceIcon(ids.textbooksIcon, 'book');
    replaceIcon(ids.lookupIcon, 'search');
    replaceIcon(ids.gameIcon, 'game');
    replaceIcon(ids.communityIcon, 'users');
    replaceIcon(ids.examsIcon, 'learning');
    replaceIcon(ids.examsChevron, 'chevron', 'jlab-base-icon--chevron');
    replaceIcon(ids.examSmartTestIcon, 'clipboardCheck');
    replaceIcon(ids.examJlptIcon, 'graduation');
    replaceIcon(ids.learnPathItemIcon, 'route');
    replaceIcon(ids.testBuilderIcon, 'filePlus');
    replaceIcon(ids.testBuilderChevron, 'chevron', 'jlab-base-icon--chevron');
    replaceIcon(ids.smartTestIcon, 'clipboardCheck');
    replaceIcon(ids.jlptIcon, 'graduation');
    replaceIcon(ids.toolsIcon, 'grid');
    replaceIcon(ids.toolsChevron, 'chevron', 'jlab-base-icon--chevron');
    replaceIcon(ids.aiCallIcon, 'message');
    replaceIcon(ids.flashcardIcon, 'layers');
    replaceIcon(ids.shadowingIcon, 'headphones');
    replaceIcon(ids.notificationIcon, 'bell');
    replaceIcon(ids.profileIcon, 'user');
    replaceIcon(ids.myLearningPathIcon, 'route');
    replaceIcon(ids.adminIcon, 'shield');
    replaceIcon(ids.streakIcon, 'flame');
    replaceIcon(ids.notebookIcon, 'book');
    replaceIcon(ids.premiumIcon, 'award');
    var creditsIcon = byId(ids.creditsIcon);
    if (creditsIcon) creditsIcon.outerHTML = '<span id="' + ids.creditsIcon + '" class="jlas-cp-icon" aria-hidden="true"></span>';
    replaceIcon(ids.rewardStreakIcon, 'flame');
    replaceIcon(ids.logoutIcon, 'logout');

    var emptyNotificationIcon = byId(ids.notificationEmptyIcon);
    if (emptyNotificationIcon) emptyNotificationIcon.innerHTML = icon('', 'bellOff');
  }

  function shellMarkup() {
    return '' +
      '<div id="' + ids.background + '" aria-hidden="true"></div>' +
      '<header id="' + ids.header + '" class="site-header">' +
        '<div id="' + ids.headerInner + '" class="site-header__inner">' +
          '<a id="' + ids.brand + '" class="brand-logo" href="/" title="KotsuKotsu" aria-label="Trang chủ KotsuKotsu">' +
            '<img id="' + ids.brandLogo + '" class="brand-logo__img" src="/images/jlab.png?v=20260901-logo2" alt="" width="42" height="42">' +
          '</a>' +
          '<nav id="' + ids.primaryNav + '" class="site-header__nav jlas-platform-nav__links" aria-label="Điều hướng chính">' +
            '<a id="' + ids.homeLink + '" href="/" title="Trang chủ KotsuKotsu">' +
              '<i id="' + ids.homeIcon + '" aria-hidden="true"></i><span id="' + ids.homeLabel + '">Trang ch\u1ee7</span>' +
            '</a>' +
            '<a id="' + ids.textbooksLink + '" href="/textbooks" title="Giáo trình số hoá theo cấp độ">' +
              '<i id="' + ids.textbooksIcon + '" aria-hidden="true"></i><span id="' + ids.textbooksLabel + '">Giáo trình</span>' +
            '</a>' +
            // "Học tập" (Smart Test / JLPT / Lộ Trình học): dropdown cùng khuôn "Công cụ".
            '<div id="' + ids.examsWrapper + '" class="dropdown nav-tools-dropdown">' +
              '<button id="' + ids.examsButton + '" class="nav-tools-trigger" aria-label="Học tập" type="button" aria-haspopup="menu" aria-expanded="false" aria-controls="' + ids.examsMenu + '">' +
                '<i id="' + ids.examsIcon + '" aria-hidden="true"></i><span id="' + ids.examsLabel + '">Học tập</span><i id="' + ids.examsChevron + '" aria-hidden="true"></i>' +
              '</button>' +
              '<div id="' + ids.examsMenu + '" class="dropdown__menu nav-tools-menu" role="menu" hidden>' +
                '<a id="' + ids.smartTestLink + '" class="dropdown__item" href="/survey" role="menuitem"><i id="' + ids.examSmartTestIcon + '" aria-hidden="true"></i><span id="' + ids.smartTestLabel + '">Bài kiểm tra thông minh</span></a>' +
                '<a id="' + ids.learnPathItem + '" class="dropdown__item" href="/learning" role="menuitem"><i id="' + ids.learnPathItemIcon + '" aria-hidden="true"></i><span id="' + ids.learnPathItemLabel + '">Lộ Trình học</span></a>' +
                '<a id="' + ids.onyomiItem + '" class="dropdown__item" href="/learning/onyomi" role="menuitem"><i id="' + ids.onyomiIcon + '" aria-hidden="true"></i><span>Onyomi</span></a>' +
                '<a id="' + ids.jlptLink + '" class="dropdown__item" href="/jlpt" role="menuitem"><i id="jlabBaseExamJlptIcon" aria-hidden="true"></i><span>JLPT</span></a>' +
                '<a id="jlabBaseVerbPracticeLink" class="dropdown__item" href="/practice/verbs" role="menuitem"><span aria-hidden="true">あ</span><span>Luyện chia động từ</span></a>' +
                '<a id="jlabBaseKanjiMapLink" class="dropdown__item" href="/dictionary/kanji-map" role="menuitem"><span aria-hidden="true">木</span><span>Lược đồ Kanji</span></a>' +
              '</div>' +
            '</div>' +
            // "Tạo đề": chỉ CONTENT_CREATOR (NAV_ROLES) — render `hidden`, syncNavRoles() bật. Khung theo đúng "Công cụ".
            '<div id="' + ids.testBuilderWrapper + '" class="dropdown nav-tools-dropdown" hidden>' +
              '<button id="' + ids.testBuilderButton + '" class="nav-tools-trigger" type="button" aria-haspopup="menu" aria-expanded="false" aria-controls="' + ids.testBuilderMenu + '">' +
                '<i id="' + ids.testBuilderIcon + '" aria-hidden="true"></i><span id="' + ids.testBuilderLabel + '">Tạo đề</span><i id="' + ids.testBuilderChevron + '" aria-hidden="true"></i>' +
              '</button>' +
              '<div id="' + ids.testBuilderMenu + '" class="dropdown__menu nav-tools-menu" role="menu" hidden>' +
                // TODO(Smart Test): khi có trang thật → đổi <button … aria-disabled="true"> thành
                //   <a id="…" class="dropdown__item" href="/…" role="menuitem">, xoá <span class="nav-soon">; không sửa gì khác.
                '<button id="' + ids.smartTestItem + '" class="dropdown__item" type="button" role="menuitem" aria-disabled="true" title="Sắp có"><i id="' + ids.smartTestIcon + '" aria-hidden="true"></i><span>Soạn đề kiểm tra thông minh</span><span class="nav-soon">sắp có</span></button>' +
                '<a id="' + ids.jlptItem + '" class="dropdown__item" href="/admin/jlpt" role="menuitem"><i id="' + ids.jlptIcon + '" aria-hidden="true"></i><span id="' + ids.jlptLabel + '">JLPT</span></a>' +
                '<a id="jlabBaseVerbPracticeAdminLink" class="dropdown__item" href="/admin/verb-practice" role="menuitem"><span aria-hidden="true">あ</span><span>Luyện chia động từ</span></a>' +
                '<a id="jlabBaseJpathReportsAdminLink" class="dropdown__item" href="/admin/learning-path/reports" role="menuitem"><span aria-hidden="true">⚑</span><span>Báo sai lộ trình</span></a>' +
                '<a id="jlabBaseTutorReviewAdminLink" class="dropdown__item" href="/admin/tutor-review" role="menuitem"><span aria-hidden="true">AI</span><span>Duyệt câu trả lời AI</span></a>' +
                '<a id="jlabBaseKanjiMapAdminLink" class="dropdown__item" href="/admin/kanji-map" role="menuitem"><span aria-hidden="true">字</span><span>Lược đồ Kanji</span></a>' +
              '</div>' +
            '</div>' +
            '<a id="' + ids.lookupLink + '" href="/dictionary/index.html" title="Tra cứu từ điển">' +
              '<i id="' + ids.lookupIcon + '" aria-hidden="true"></i><span id="' + ids.lookupLabel + '">Tra cứu</span>' +
            '</a>' +
            '<a id="' + ids.gameLink + '" href="/games" title="Chơi trò chơi luyện tiếng Nhật">' +
              '<i id="' + ids.gameIcon + '" aria-hidden="true"></i><span id="' + ids.gameLabel + '">Trò chơi</span>' +
            '</a>' +
            // [JLAS2-37] Community Hub: nội dung cộng đồng công khai (đánh giá, bình luận, báo cáo).
            '<a id="' + ids.communityLink + '" href="/community" title="Nội dung cộng đồng chia sẻ">' +
              '<i id="' + ids.communityIcon + '" aria-hidden="true"></i><span id="' + ids.communityLabel + '">Cộng đồng</span>' +
            '</a>' +
            '<div id="' + ids.toolsWrapper + '" class="dropdown nav-tools-dropdown">' +
              '<button id="' + ids.toolsButton + '" class="nav-tools-trigger" type="button" aria-haspopup="menu" aria-expanded="false" aria-controls="' + ids.toolsMenu + '">' +
                '<i id="' + ids.toolsIcon + '" aria-hidden="true"></i><span id="' + ids.toolsLabel + '">Công cụ</span><i id="' + ids.toolsChevron + '" aria-hidden="true"></i>' +
              '</button>' +
              '<div id="' + ids.toolsMenu + '" class="dropdown__menu nav-tools-menu" role="menu" hidden>' +
                '<a id="' + ids.aiCallLink + '" class="dropdown__item" href="/ai-call" role="menuitem"><i id="' + ids.aiCallIcon + '" aria-hidden="true"></i><span id="' + ids.aiCallLabel + '">Gọi AI</span></a>' +
                '<a id="' + ids.flashcardLink + '" class="dropdown__item" href="/flashcard/library.html" role="menuitem"><i id="' + ids.flashcardIcon + '" aria-hidden="true"></i><span id="' + ids.flashcardLabel + '">Thẻ ghi nhớ</span></a>' +
                '<a id="' + ids.shadowingLink + '" class="dropdown__item" href="/shadowing" role="menuitem"><i id="' + ids.shadowingIcon + '" aria-hidden="true"></i><span id="' + ids.shadowingLabel + '">Luyện nói theo mẫu</span></a>' +
              '</div>' +
            '</div>' +
            '<a id="' + ids.aboutLink + '" href="/about" aria-label="Giới thiệu">' + icon('', 'info') + '<span id="' + ids.aboutLabel + '">Giới thiệu</span></a>' +
          '</nav>' +
          '<div id="' + ids.actions + '" class="site-header__actions">' +
            '<div id="' + ids.guestActions + '" class="user-actions" data-auth-guest>' +
              '<a id="' + ids.loginLink + '" href="/login">\u0110\u0103ng nh\u1eadp</a>' +
              '<a id="' + ids.registerLink + '" href="/register">\u0110\u0103ng k\u00fd</a>' +
            '</div>' +
            '<div id="' + ids.userActions + '" class="user-actions" data-auth-user hidden>' +
              '<a id="' + ids.rewardChip + '" class="reward-chip" href="/goals" data-reward-chip-root hidden aria-label="Chuỗi ngày và điểm CP" title="Mục tiêu &amp; chuỗi ngày">' +
                '<span id="' + ids.rewardStreak + '" class="reward-chip__part reward-chip__streak is-cold" data-reward-chip="streak"><i id="' + ids.rewardStreakIcon + '" aria-hidden="true"></i><b data-reward-chip-value="streak">0</b></span>' +
                '<span id="' + ids.rewardCredits + '" class="reward-chip__part" data-reward-chip="credits"><span class="reward-chip__coin" aria-hidden="true"></span><b data-reward-chip-value="credits">0</b></span>' +
              '</a>' +
              '<div id="' + ids.notificationWrapper + '" class="dropdown notification-center">' +
                '<button id="' + ids.notificationButton + '" class="icon-btn notification-center__trigger" type="button" data-dropdown-toggle aria-label="Mở thông báo" aria-haspopup="dialog" aria-expanded="false" aria-controls="' + ids.notificationPanel + '">' +
                  '<i id="' + ids.notificationIcon + '" class="fa-solid fa-bell" aria-hidden="true"></i>' +
                  '<span id="' + ids.notificationBadge + '" class="notification-center__badge" hidden>0</span>' +
                '</button>' +
                '<section id="' + ids.notificationPanel + '" class="dropdown__menu notification-popover" role="dialog" aria-labelledby="' + ids.notificationTitle + '" hidden>' +
                  '<div id="' + ids.notificationPanelHeader + '">' +
                    '<h2 id="' + ids.notificationTitle + '">Th\u00f4ng b\u00e1o</h2>' +
                    '<button id="' + ids.notificationMarkAll + '" type="button" hidden>\u0110\u00e1nh d\u1ea5u \u0111\u00e3 \u0111\u1ecdc t\u1ea5t c\u1ea3</button>' +
                  '</div>' +
                  '<div id="' + ids.notificationList + '" class="notification-popover__list" hidden></div>' +
                  '<div id="' + ids.notificationEmpty + '" class="notification-popover__empty">' +
                    '<span id="' + ids.notificationEmptyIcon + '" class="notification-popover__empty-icon" aria-hidden="true"><i class="fa-regular fa-bell-slash"></i></span>' +
                    '<strong id="' + ids.notificationEmptyTitle + '">Bạn chưa có thông báo</strong>' +
                    '<p id="' + ids.notificationEmptyText + '">Các cập nhật mới sẽ xuất hiện tại đây.</p>' +
                  '</div>' +
                  '<a id="' + ids.notificationViewAll + '" href="/notifications">Xem t\u1ea5t c\u1ea3 th\u00f4ng b\u00e1o</a>' +
                '</section>' +
              '</div>' +
              '<div id="' + ids.accountWrapper + '" class="dropdown">' +
                '<span id="' + ids.avatarFrameHost + '" class="af-host">' +
                '<button id="' + ids.avatarButton + '" class="user-avatar" type="button" aria-label="Mở menu tài khoản" aria-haspopup="menu" aria-expanded="false" aria-controls="' + ids.accountMenu + '">' +
                  '<img id="' + ids.avatarButtonImage + '" class="user-avatar__img" alt="" hidden>' +
                  '<span id="' + ids.avatarButtonInitials + '" class="user-avatar__initials">?</span>' +
                '</button>' +
                '</span>' +
                '<div id="' + ids.accountMenu + '" class="dropdown__menu profile-menu" role="menu" hidden>' +
                  '<div id="' + ids.accountSummary + '" class="profile-menu__header">' +
                    '<span id="' + ids.accountAvatarFrameHost + '" class="af-host">' +
                    '<div id="' + ids.accountAvatar + '" class="user-avatar">' +
                      '<img id="' + ids.accountAvatarImage + '" class="user-avatar__img" alt="" hidden>' +
                      '<span id="' + ids.accountAvatarInitials + '" class="user-avatar__initials">?</span>' +
                    '</div>' +
                    '</span>' +
                    '<div id="' + ids.accountIdentity + '">' +
                      '<strong id="' + ids.accountName + '">Người dùng</strong>' +
                      '<span id="' + ids.accountEmail + '"></span>' +
                    '</div>' +
                  '</div>' +
                  '<a id="' + ids.profileLink + '" class="dropdown__item" href="/profile" role="menuitem"><span id="' + ids.profileIcon + '" class="material-symbols-outlined" aria-hidden="true">person</span><span id="' + ids.profileLabel + '">Hồ sơ và cài đặt</span></a>' +
                  '<a id="' + ids.myLearningPathLink + '" class="dropdown__item" href="/learning" role="menuitem"><span id="' + ids.myLearningPathIcon + '" class="material-symbols-outlined" aria-hidden="true">route</span><span id="' + ids.myLearningPathLabel + '">Lộ trình của tôi</span></a>' +
                  '<a id="jlabBaseNotebookLink" class="dropdown__item" href="/learning/notebook" role="menuitem"><span id="' + ids.notebookIcon + '" class="material-symbols-outlined" aria-hidden="true">menu_book</span><span>Sổ tay của tôi</span></a>' +
                  '<a id="' + ids.streakLink + '" class="dropdown__item" href="/goals" role="menuitem"><span id="' + ids.streakIcon + '" class="material-symbols-outlined" aria-hidden="true">local_fire_department</span><span id="' + ids.streakLabel + '">Mục tiêu &amp; chuỗi ngày</span></a>' +
                  '<a id="' + ids.premiumLink + '" class="dropdown__item" href="/premium/billing" role="menuitem" hidden><span id="' + ids.premiumIcon + '" class="material-symbols-outlined" aria-hidden="true">workspace_premium</span><span id="' + ids.premiumLabel + '">Gói &amp; thanh toán</span></a>' +
                  '<a id="' + ids.creditsLink + '" class="dropdown__item" href="/credits" role="menuitem"><span id="' + ids.creditsIcon + '" class="material-symbols-outlined" aria-hidden="true">toll</span><span>Mua CP</span></a>' +
                  '<a id="' + ids.adminLink + '" class="dropdown__item" href="/admin" role="menuitem" hidden><i id="' + ids.adminIcon + '" aria-hidden="true"></i><span id="' + ids.adminLabel + '">Trang quản trị</span></a>' +
                  '<div id="' + ids.accountDivider + '" class="dropdown__divider" aria-hidden="true"></div>' +
                  '<button id="' + ids.logoutButton + '" class="dropdown__item" type="button" role="menuitem"><span id="' + ids.logoutIcon + '" class="material-symbols-outlined" aria-hidden="true">logout</span><span id="' + ids.logoutLabel + '">Đăng xuất</span></button>' +
                '</div>' +
              '</div>' +
            '</div>' +
          '</div>' +
          '<button id="' + ids.navToggle + '" type="button" aria-label="Mở menu điều hướng" aria-expanded="false" aria-controls="' + ids.primaryNav + '">' +
            '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true" focusable="false"><path d="M4 6h16M4 12h16M4 18h16"></path></svg>' +
          '</button>' +
        '</div>' +
      '</header>' +
      '<nav id="' + ids.bottomNav + '" aria-label="Điều hướng nhanh">' +
        '<button id="' + ids.bottomAccountButton + '" type="button" aria-label="Tài khoản">' +
          icon('', 'user') + '<span>Tài khoản</span>' +
        '</button>' +
      '</nav>' +
      '<button id="' + ids.bottomNavToggle + '" type="button" aria-label="Ẩn thanh điều hướng" title="Ẩn thanh điều hướng" aria-expanded="true" aria-controls="' + ids.bottomNav + '">' +
        icon('', 'chevron') +
      '</button>' +
      '<div id="' + ids.sanctionBanner + '" role="alert" hidden></div>' +
      '<div id="' + ids.notice + '" role="status" hidden><span id="' + ids.noticeText + '"></span></div>';
  }

  function normalizePath(value) {
    var path = String(value || '/').toLowerCase().split('?')[0];
    path = path.replace(/\/$/, '').replace(/\.html$/, '');
    return path || '/';
  }

  function markCurrent(id, current) {
    var element = byId(id);
    if (!element) return;
    if (current) element.setAttribute('aria-current', 'page');
    else element.removeAttribute('aria-current');
  }

  function syncActiveLink() {
    var path = normalizePath(window.location.pathname);
    var isHome = path === '/' || path === '/index';
    // [JLAS-W0108] /learning opens the JLPT or communication path (owner 07/11: the old path pages are gone)
    var isLearningPath = path === '/learning' || path === '/learning/path' ||
      path.indexOf('/learning/jlpt/') === 0 || path.indexOf('/learning/comm') === 0 ||
      path.indexOf('/learning/lesson/') === 0 ||
      path.indexOf('/learning/quiz/') === 0 ||
      path.indexOf('/learning/rules') === 0 ||
      path.indexOf('/learning/flashcards') === 0;
    var isOnyomi = path === '/learning/onyomi' ||
      path.indexOf('/learning/onyomi/') === 0;
    var isTextbooks = path === '/textbooks' || path.indexOf('/textbooks/') === 0;
    var isGame = path === '/games' || path.indexOf('/games/') === 0;
    var isCommunity = path === '/community' || path.indexOf('/community/') === 0;
    var isKanjiMap = path === '/dictionary/kanji-map' || path === '/dictionary/kanji-map.html';
    var isDictionary = !isKanjiMap && (path === '/dictionary/index' || path === '/dictionary' ||
      path.indexOf('/dictionary/') === 0 || path === '/search' || path.indexOf('/search/') === 0);
    var isAiCall = path === '/ai-call' ||
      path.indexOf('/ai-call/') === 0 ||
      path.indexOf('/category/') === 0 ||
      path.indexOf('/scenario/') === 0 ||
      path.indexOf('/conversation/') === 0;
    var isFlashcard = path === '/flashcard/library' ||
      path === '/flashcard/index' ||
      path === '/flashcard/flashcard' ||
      path === '/flashcard/editor' ||
      path === '/flashcard/set' ||
      path === '/flashcard/study' ||
      path === '/flashcard/quiz' ||
      path.indexOf('/flashcard/speed-recall') === 0 ||
      path.indexOf('/flashcard/editor/') === 0 ||
      path.indexOf('/flashcard/set/') === 0 ||
      path.indexOf('/flashcard/study/') === 0;
    var isShadowing = path === '/shadowing' || path.indexOf('/shadowing/') === 0;
    var isSmartTest = path === '/smart-test' || path === '/survey';
    var isJlpt = path === '/jlpt' || path.indexOf('/jlpt/') === 0;
    var isJlptPractice = path === '/jlpt/practice';
    var isGoals = path === '/goals' || path === '/learning/goals' || path === '/streak';

    markCurrent(ids.homeLink, isHome);
    markCurrent(ids.textbooksLink, isTextbooks);
    markCurrent(ids.onyomiItem, isOnyomi);
    markCurrent(ids.lookupLink, isDictionary);
    markCurrent(ids.gameLink, isGame);
    markCurrent(ids.communityLink, isCommunity);
    markCurrent(ids.aiCallLink, isAiCall);
    markCurrent(ids.flashcardLink, isFlashcard);
    markCurrent(ids.shadowingLink, isShadowing);
    markCurrent(ids.smartTestLink, isSmartTest);
    markCurrent(ids.learnPathItem, isLearningPath);
    markCurrent(ids.jlptLink, isJlpt);
    markCurrent(ids.jlptPracticeLink, isJlptPractice);
    markCurrent('jlabBaseNotebookLink', path === '/learning/notebook');
    markCurrent(ids.streakLink, isGoals);
    markCurrent(ids.bottomAccountButton, path === '/profile' || path.indexOf('/profile/') === 0 ||
      path === '/login' || path === '/register' || isGoals || path === '/admin' || path.indexOf('/admin/') === 0);
    markCurrent(ids.adminLink, path === '/admin' || path.indexOf('/admin/') === 0);
    markCurrent(ids.premiumLink, path === '/premium' || path.indexOf('/premium/') === 0);
    markCurrent(ids.creditsLink, path === '/credits');

    var toolsButton = byId(ids.toolsButton);
    if (toolsButton) {
      if (isAiCall || isFlashcard || isShadowing) {
        toolsButton.setAttribute('aria-current', 'page');
      } else {
        toolsButton.removeAttribute('aria-current');
      }
    }
    markCurrent('jlabBaseVerbPracticeLink', path === '/practice/verbs');
    markCurrent('jlabBaseKanjiMapLink', isKanjiMap);
    markCurrent(ids.examsButton, isSmartTest || isLearningPath || isOnyomi || isJlpt || isJlptPractice || path === "/practice/verbs" || isKanjiMap);
  }

  function fallbackUser() {
    try {
      var stored = localStorage.getItem('user');
      return stored ? JSON.parse(stored) : null;
    } catch (error) {
      return null;
    }
  }

  function authState() {
    var auth = window.JlasAuth;
    var loggedIn = false;
    var user = null;

    try {
      loggedIn = auth && typeof auth.isLoggedIn === 'function'
        ? auth.isLoggedIn()
        : !!localStorage.getItem('accessToken');
      user = auth && typeof auth.getUser === 'function' ? auth.getUser() : fallbackUser();
    } catch (error) {
      loggedIn = false;
      user = null;
    }

    return { loggedIn: loggedIn, user: user };
  }

  function displayName(user) {
    if (window.JlasAuth && typeof window.JlasAuth.displayName === 'function') {
      return window.JlasAuth.displayName(user);
    }
    return user && (user.fullName || user.email) || 'Người dùng';
  }

  function initials(user) {
    if (window.JlasAuth && typeof window.JlasAuth.initials === 'function') {
      return window.JlasAuth.initials(user);
    }
    var name = displayName(user).trim();
    var parts = name.split(/\s+/);
    return (parts.length > 1 ? parts[0][0] + parts[1][0] : name.slice(0, 2)).toUpperCase();
  }

  function avatarUrl(user) {
    if (window.JlasAuth && typeof window.JlasAuth.avatarUrl === 'function') {
      return window.JlasAuth.avatarUrl(user);
    }
    return user && (user.avatar || user.avatarUrl || user.picture || user.photoUrl || user.imageUrl) || '';
  }

  function renderAvatar(imageId, initialsId, url, label) {
    var image = byId(imageId);
    var text = byId(initialsId);
    if (!image || !text) return;

    text.textContent = label || '?';
    image.onerror = function () {
      image.removeAttribute('src');
      image.hidden = true;
      text.hidden = false;
    };

    if (url) {
      image.referrerPolicy = 'no-referrer';
      image.src = url;
      image.hidden = false;
      text.hidden = true;
    } else {
      image.removeAttribute('src');
      image.hidden = true;
      text.textContent = label;
      text.hidden = false;
    }
  }


  /** Ẩn/hiện mục nav theo NAV_ROLES (xem chú thích ở khai báo), rồi cập nhật số cột + class role trên nav. */
  function syncNavRoles(current) {
    var role = current.loggedIn && current.user && current.user.role ? String(current.user.role) : '';
    Object.keys(NAV_ROLES).forEach(function (key) {
      var element = byId(ids[key]);
      if (!element) return;
      var rule = NAV_ROLES[key];
      var visible = rule.only ? (!!role && rule.only.indexOf(role) !== -1) : !(rule.except && rule.except.indexOf(role) !== -1);
      element.hidden = !visible;
      if (!visible) {
        var menu = element.querySelector('[role="menu"]');
        var trigger = element.querySelector('[aria-controls]');
        if (menu && trigger) closeMenu(menu.id, trigger.id);
      }
    });
    var nav = byId(ids.primaryNav);
    if (!nav) return;
    var visibleCount = Array.prototype.filter.call(nav.children, function (child) { return !child.hidden; }).length;
    nav.style.setProperty('--jlab-nav-count', String(visibleCount));
    nav.setAttribute('data-nav-count', String(visibleCount));
    Array.prototype.slice.call(nav.classList).forEach(function (name) {
      if (name.indexOf('is-role-') === 0) nav.classList.remove(name);
    });
    if (role) nav.classList.add('is-role-' + role.toLowerCase().replace(/_/g, '-'));
  }
  function syncAuth() {
    if (!state.mounted) return;

    var current = authState();
    var guest = byId(ids.guestActions);
    var account = byId(ids.userActions);
    if (guest) guest.hidden = current.loggedIn;
    if (account) account.hidden = !current.loggedIn;
    var bottomAccount = byId(ids.bottomAccountButton);
    if (bottomAccount) {
      if (current.loggedIn) {
        bottomAccount.setAttribute('aria-haspopup', 'menu');
        bottomAccount.setAttribute('aria-controls', ids.accountMenu);
        bottomAccount.setAttribute('aria-expanded', String(!byId(ids.accountMenu).hidden));
      } else {
        bottomAccount.removeAttribute('aria-haspopup');
        bottomAccount.removeAttribute('aria-controls');
        bottomAccount.removeAttribute('aria-expanded');
      }
    }
    syncNavRoles(current);

    if (!current.loggedIn) {
      closeMenu(ids.accountMenu, ids.avatarButton);
      closeMenu(ids.notificationPanel, ids.notificationButton);
      renderNotifications({ items: [], unreadCount: 0 });
      hideSanction();
      var chip = byId(ids.rewardChip);
      if (chip) chip.hidden = true;
      return;
    }

    var user = current.user || {};
    var name = displayName(user);
    var label = initials(user);
    var avatar = avatarUrl(user);
    var nameNode = byId(ids.accountName);
    var emailNode = byId(ids.accountEmail);
    if (nameNode) nameNode.textContent = name;
    if (window.JlasAvatarFrame) {
      window.JlasAvatarFrame.applyNameStyle(nameNode, user.nameStyle);
      window.JlasAvatarFrame.mount(byId(ids.avatarFrameHost), user.avatarFrame);
      window.JlasAvatarFrame.mount(byId(ids.accountAvatarFrameHost), user.avatarFrame);
    }
    if (emailNode) emailNode.textContent = user.email || '';
    var adminLink = byId(ids.adminLink);
    if (adminLink) adminLink.hidden = ADMIN_ROLES.indexOf(String(user.role || '').toUpperCase()) < 0;
    // Premium is sold to learners only (JLAS2-49).
    var premiumLink = byId(ids.premiumLink);
    if (premiumLink) premiumLink.hidden = ['', 'LEARNER'].indexOf(String(user.role || '').toUpperCase()) < 0;
    renderAvatar(ids.avatarButtonImage, ids.avatarButtonInitials, avatar, label);
    renderAvatar(ids.accountAvatarImage, ids.accountAvatarInitials, avatar, label);
    loadNotifications();
    loadSanctions();
    loadRewardFx();
  }

  // ── Active sanction: banner on every page + a one-time dialog per sanction ──
  var APPEAL_URL = '/appeal.html';

  function sanctionUntil(endsAt) {
    if (!endsAt) return 'v\u0129nh vi\u1ec5n';
    var d = new Date(endsAt);
    return isNaN(d.getTime()) ? '' : '\u0111\u1ebfn ' + d.toLocaleString('vi-VN', {
      hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit', year: 'numeric'
    });
  }

  function sanctionText(s) {
    return s.type === 'BAN'
      ? 'T\u00e0i kho\u1ea3n c\u1ee7a b\u1ea1n \u0111ang b\u1ecb kho\u00e1 ' + sanctionUntil(s.endsAt) +
        '. B\u1ea1n ch\u1ec9 c\u00f3 th\u1ec3 xem th\u00f4ng b\u00e1o v\u00e0 g\u1eedi kh\u00e1ng ngh\u1ecb.'
      : 'B\u1ea1n \u0111ang b\u1ecb c\u1ea5m b\u00ecnh lu\u1eadn v\u00e0 \u0111\u0103ng n\u1ed9i dung c\u00f4ng khai ' +
        sanctionUntil(s.endsAt) + '. Vi\u1ec7c h\u1ecdc v\u00e0 b\u1ed9 th\u1ebb ri\u00eang t\u01b0 v\u1eabn d\u00f9ng b\u00ecnh th\u01b0\u1eddng.';
  }

  function hideSanction() {
    var banner = byId(ids.sanctionBanner);
    if (banner) banner.hidden = true;
  }

  async function loadSanctions() {
    if (!authState().loggedIn) return hideSanction();
    try {
      var response = await fetch('/api/appeals/sanctions', { headers: notificationHeaders() });
      if (!response.ok) return hideSanction();
      var body = await response.json();
      var list = Array.isArray(body.data) ? body.data : [];
      if (!list.length) return hideSanction();
      // A ban outranks a mute when both are active.
      var active = list.filter(function (s) { return s.type === 'BAN'; })[0] || list[0];
      renderSanction(active);
      showSanctionDialogOnce(active);
    } catch (error) {
      hideSanction();
    }
  }

  function renderSanction(s) {
    var banner = byId(ids.sanctionBanner);
    if (!banner) return;
    // The appeal page shows the sanction itself, so the banner would only repeat it.
    if (window.location.pathname === APPEAL_URL) return hideSanction();
    // The mount is a zero-height layer under the fixed header; move the banner into the page flow
    // right before the content so it sits below the header and pushes the page down.
    var content = byId('jlabBaseContent');
    if (content && banner.nextElementSibling !== content) content.parentNode.insertBefore(banner, content);
    banner.className = s.type === 'BAN' ? 'is-ban' : 'is-mute';
    banner.replaceChildren();
    var text = document.createElement('span');
    text.textContent = sanctionText(s) + (s.reason ? ' L\u00fd do: ' + s.reason : '');
    banner.appendChild(text);
    var link = document.createElement('a');
    link.href = APPEAL_URL;
    link.textContent = 'G\u1eedi kh\u00e1ng ngh\u1ecb';
    banner.appendChild(link);
    banner.hidden = false;
  }

  function showSanctionDialogOnce(s) {
    var key = 'jlabSanctionSeen:' + s.id;
    try {
      if (sessionStorage.getItem(key)) return;
      sessionStorage.setItem(key, '1');
    } catch (error) {
      return;
    }
    var overlay = document.createElement('div');
    overlay.id = ids.sanctionDialog;
    overlay.innerHTML =
      '<div role="alertdialog" aria-modal="true" aria-labelledby="jlabBaseSanctionTitle" aria-describedby="jlabBaseSanctionText">' +
        '<h2 id="jlabBaseSanctionTitle"></h2><p id="jlabBaseSanctionText"></p><p id="jlabBaseSanctionReason"></p>' +
        '<div><a href="' + APPEAL_URL + '">G\u1eedi kh\u00e1ng ngh\u1ecb</a><button type="button">\u0110\u00e3 hi\u1ec3u</button></div>' +
      '</div>';
    overlay.querySelector('#jlabBaseSanctionTitle').textContent = s.type === 'BAN'
      ? 'T\u00e0i kho\u1ea3n \u0111ang b\u1ecb kho\u00e1' : 'B\u1ea1n \u0111ang b\u1ecb h\u1ea1n ch\u1ebf';
    overlay.querySelector('#jlabBaseSanctionText').textContent = sanctionText(s);
    overlay.querySelector('#jlabBaseSanctionReason').textContent = s.reason ? 'L\u00fd do: ' + s.reason : '';
    var lastFocus = document.activeElement;
    function close() {
      overlay.remove();
      document.removeEventListener('keydown', onKey);
      if (lastFocus && lastFocus.focus) lastFocus.focus();
    }
    function onKey(event) { if (event.key === 'Escape') close(); }
    overlay.querySelector('button').addEventListener('click', close);
    document.addEventListener('keydown', onKey);
    document.body.appendChild(overlay);
    overlay.querySelector('button').focus();
  }

  // Streak/CP chip and reward animations load on every page for signed-in learners, so rewards
  // earned anywhere are celebrated on the next page the learner opens.
  function loadRewardFx() {
    // Pages may preload RewardFX without its CSS; always ensure styles before booting it.
    if (!document.querySelector('link[href*="font-awesome"]')) {
      addStylesheet('https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.5.1/css/all.min.css');
    }
    if (!document.querySelector('link[href*="/reward-fx"]')) {
      addStylesheet('/css/components/reward-fx.css?v=20260926y');
    }
    if (window.RewardFX) {
      window.RewardFX.boot();
      return;
    }
    if (state.rewardFxLoading) return;
    state.rewardFxLoading = true;
    var script = document.createElement('script');
    script.src = '/js/components/reward-fx.js?v=20261207-credit-revision';
    script.onload = function () { if (window.RewardFX) window.RewardFX.boot(); };
    document.head.appendChild(script);
  }

  /**
   * Khung avatar + màu tên (mua ở Cửa hàng). Trang dùng fragments/head đã nạp sẵn; trang có head riêng
   * (AI Call, Shadowing, Goals…) thì shell tự nạp để header ở mọi trang đều hiện khung/màu tên.
   */
  function ensureAvatarFrameStyles() {
    // Luôn nạp CSS (nhẹ): tên có màu của người khác (bình luận…) chỉ cần CSS, kể cả khi người xem không có khung.
    if (!document.querySelector('link[href*="/avatar-frame"]')) {
      addStylesheet('/css/components/avatar-frame.css?v=20261021-catalog');
    }
  }

  function loadAvatarFrames() {
    ensureAvatarFrameStyles();
    if (window.JlasAvatarFrame || state.avatarFramesLoading) return;
    state.avatarFramesLoading = true;
    var script = document.createElement('script');
    script.src = '/js/components/avatar-frame.js?v=20261021-catalog';
    script.onload = function () {
      if (window.JlasAuth && typeof window.JlasAuth.applyNav === 'function') window.JlasAuth.applyNav();
      else syncAuth();
    };
    document.head.appendChild(script);
  }

  function addStylesheet(href) {
    var link = document.createElement('link');
    link.rel = 'stylesheet';
    link.href = href;
    document.head.appendChild(link);
  }

  function notificationHeaders() {
    if (window.JlasAuth && typeof window.JlasAuth.authHeaders === 'function') {
      return window.JlasAuth.authHeaders();
    }
    var token = localStorage.getItem('accessToken');
    return token ? { Authorization: 'Bearer ' + token } : {};
  }

  var NOTIFICATION_POLL_MS = 60000;

  // Icon per notification type; unknown types fall back to the bell.
  var NOTIFICATION_ICONS = {
    MODERATION_CONTENT: 'shield', MODERATION_SANCTION: 'shield', MODERATION_APPEAL: 'shield',
    SECURITY: 'shield', DICTIONARY_CONTRIBUTION: 'layers', FLASHCARD_COMMENT: 'message', COMMUNITY_COMMENT: 'message',
    COMMUNITY_REMOVED: 'shield',
    SHADOWING_COMMENT: 'message', SHADOWING_VIDEO_READY: 'headphones', SHADOWING_VIDEO_FAILED: 'info',
    WELCOME: 'home', LEARNING_REPORT: 'message', NOTEBOOK_REVIEW: 'layers'
  };

  async function loadNotifications() {
    var current = authState();
    if (!current.loggedIn) return;
    try {
      var response = await fetch('/api/notifications', { headers: notificationHeaders() });
      if (!response.ok) return;
      var body = await response.json();
      renderNotifications(body.data || body);
    } catch (error) {
      // The bell remains usable even if the optional feed is unavailable.
    }
  }

  /** Cheap badge refresh so new notifications show up without reloading the page. */
  async function refreshUnreadCount() {
    if (!authState().loggedIn || document.visibilityState !== 'visible') return;
    var panel = byId(ids.notificationPanel);
    if (panel && !panel.hidden) return loadNotifications();
    try {
      var response = await fetch('/api/notifications/unread-count', { headers: notificationHeaders() });
      if (!response.ok) return;
      var body = await response.json();
      var data = body.data || body;
      if ((Number(data.unreadCount) || 0) !== state.unread) loadNotifications();
    } catch (error) {
      // Polling is best effort.
    }
  }

  function setUnread(unread) {
    state.unread = unread;
    var badge = byId(ids.notificationBadge);
    var markAll = byId(ids.notificationMarkAll);
    var button = byId(ids.notificationButton);
    if (badge) {
      badge.textContent = unread > 99 ? '99+' : String(unread);
      badge.hidden = unread === 0;
    }
    if (markAll) markAll.hidden = unread === 0;
    if (button) {
      button.setAttribute('aria-label', unread
        ? 'Mở thông báo, ' + unread + ' thông báo chưa đọc'
        : 'Mở thông báo');
    }
  }

  /** Only same-site paths and http(s) links are followed. */
  function safeNotificationUrl(url) {
    var value = String(url || '');
    return /^\/(?!\/)/.test(value) || /^https?:\/\//i.test(value) ? value : null;
  }

  function relativeTime(value) {
    var date = new Date(value);
    if (isNaN(date.getTime())) return '';
    var seconds = Math.max(0, (Date.now() - date.getTime()) / 1000);
    if (seconds < 60) return 'Vừa xong';
    if (seconds < 3600) return Math.floor(seconds / 60) + ' phút trước';
    if (seconds < 86400) return Math.floor(seconds / 3600) + ' giờ trước';
    if (seconds < 7 * 86400) return Math.floor(seconds / 86400) + ' ngày trước';
    return date.toLocaleDateString('vi-VN');
  }

  function clearUnreadMark(row) {
    row.classList.remove('is-unread');
    var dot = row.querySelector('.jlab-notif__dot');
    if (dot) dot.remove();
  }

  function renderNotifications(feed) {
    feed = feed || {};
    var items = Array.isArray(feed.items) ? feed.items : [];
    var list = byId(ids.notificationList);
    var empty = byId(ids.notificationEmpty);
    if (!list || !empty) return;
    list.replaceChildren();
    setUnread(Number(feed.unreadCount) || 0);
    list.hidden = items.length === 0;
    empty.hidden = items.length > 0;
    items.forEach(function (item) {
      var url = safeNotificationUrl(item.targetUrl);
      var row = document.createElement(url ? 'a' : 'button');
      row.className = 'jlab-notif' + (item.read ? '' : ' is-unread');
      if (url) row.href = url;
      else row.type = 'button';

      var iconBox = document.createElement('span');
      iconBox.className = 'jlab-notif__icon';
      iconBox.innerHTML = icon('', NOTIFICATION_ICONS[item.type] || 'bell');

      var body = document.createElement('span');
      body.className = 'jlab-notif__body';
      var title = document.createElement('strong');
      title.textContent = item.title || 'Thông báo';
      var message = document.createElement('span');
      message.className = 'jlab-notif__message';
      message.textContent = item.message || '';
      var time = document.createElement('time');
      time.className = 'jlab-notif__time';
      if (item.createdAt) {
        time.dateTime = item.createdAt;
        time.textContent = relativeTime(item.createdAt);
        time.title = new Date(item.createdAt).toLocaleString('vi-VN');
      }
      body.append(title, message, time);
      row.append(iconBox, body);
      if (!item.read) {
        var dot = document.createElement('span');
        dot.className = 'jlab-notif__dot';
        dot.setAttribute('aria-label', 'Chưa đọc');
        row.appendChild(dot);
      }
      row.addEventListener('click', function () {
        if (item.read) return;
        item.read = true;
        clearUnreadMark(row);
        setUnread(Math.max(0, state.unread - 1));
        markNotificationRead(item.id);
      });
      list.appendChild(row);
    });
  }

  /** id = null marks everything as read. */
  function markNotificationRead(id) {
    fetch('/api/notifications/read', {
      method: 'POST', headers: Object.assign({ 'Content-Type': 'application/json' }, notificationHeaders()),
      body: JSON.stringify(id ? { id: id } : {}), keepalive: true
    }).catch(function () {});
  }

  function markAllNotificationsRead() {
    byId(ids.notificationList).querySelectorAll('.jlab-notif.is-unread').forEach(clearUnreadMark);
    setUnread(0);
    markNotificationRead(null);
  }

  function closeMenu(menuId, buttonId, restoreFocus) {
    var menu = byId(menuId);
    var button = byId(buttonId);
    var wrapperId = menuId === ids.toolsMenu ? ids.toolsWrapper
      : menuId === ids.accountMenu ? ids.accountWrapper
      : menuId === ids.notificationPanel ? ids.notificationWrapper : null;
    var wrapper = wrapperId ? byId(wrapperId) : null;
    if (!wrapper && menuId === ids.testBuilderMenu) wrapper = byId(ids.testBuilderWrapper);
    if (!wrapper && menuId === ids.examsMenu) wrapper = byId(ids.examsWrapper);
    if (menu) menu.hidden = true;
    if (wrapper) wrapper.classList.remove('is-open');
    if (button) {
      button.setAttribute('aria-expanded', 'false');
      if (restoreFocus) button.focus();
    }
    if (menuId === ids.accountMenu) {
      var bottomAccount = byId(ids.bottomAccountButton);
      if (bottomAccount && bottomAccount.hasAttribute('aria-expanded')) bottomAccount.setAttribute('aria-expanded', 'false');
    }
  }

  function closeAllMenus(restoreFocusId) {
    closeMenu(ids.toolsMenu, ids.toolsButton, restoreFocusId === ids.toolsButton);
    closeMenu(ids.accountMenu, ids.avatarButton, restoreFocusId === ids.avatarButton);
    if (restoreFocusId === ids.bottomAccountButton) byId(ids.bottomAccountButton).focus();
    closeMenu(ids.notificationPanel, ids.notificationButton, restoreFocusId === ids.notificationButton);
    closeMenu(ids.testBuilderMenu, ids.testBuilderButton, restoreFocusId === ids.testBuilderButton);
    closeMenu(ids.examsMenu, ids.examsButton, restoreFocusId === ids.examsButton);
  }

  function setMobileNavigation(open, restoreFocus) {
    var nav = byId(ids.primaryNav);
    var button = byId(ids.navToggle);
    if (!nav || !button) return;
    var mobile = window.matchMedia('(max-width: 900px)').matches;
    state.mobileNavOpen = mobile && open;
    nav.hidden = mobile && !state.mobileNavOpen;
    button.setAttribute('aria-expanded', String(state.mobileNavOpen));
    button.setAttribute('aria-label', state.mobileNavOpen ? 'Đóng menu điều hướng' : 'Mở menu điều hướng');
    if (!state.mobileNavOpen) {
      closeMenu(ids.toolsMenu, ids.toolsButton);
      closeMenu(ids.examsMenu, ids.examsButton);
      closeMenu(ids.testBuilderMenu, ids.testBuilderButton);
      if (mobile && (restoreFocus || nav.contains(document.activeElement))) button.focus();
    }
  }

  function syncBottomNavigation() {
    var mobile = window.matchMedia('(max-width: 900px)').matches;
    var collapsed = mobile && state.bottomNavCollapsed;
    byId(ids.bottomNav).hidden = collapsed;
    document.body.setAttribute('data-bottom-nav-collapsed', String(collapsed));
    document.documentElement.setAttribute('data-bottom-nav-collapsed', String(collapsed));
    var toggle = byId(ids.bottomNavToggle);
    var label = collapsed ? 'Hiện thanh điều hướng' : 'Ẩn thanh điều hướng';
    toggle.setAttribute('aria-expanded', String(!collapsed));
    toggle.setAttribute('aria-label', label);
    toggle.setAttribute('title', label);
  }

  function bindMobileNavigation() {
    var nav = byId(ids.primaryNav);
    var button = byId(ids.navToggle);
    var viewport = window.matchMedia('(max-width: 900px)');
    var lastFocusedNavigation = null;
    var bottomToggle = byId(ids.bottomNavToggle);
    try { state.bottomNavCollapsed = sessionStorage.getItem('jlas-bottom-nav-collapsed') === 'true'; } catch (error) { /* Storage may be unavailable. */ }
    [byId(ids.header), byId(ids.bottomNav), bottomToggle].forEach(function (region) {
      region.addEventListener('focusin', function (event) { lastFocusedNavigation = event.target; });
    });
    function relocateLinks() {
      var bottomNav = byId(ids.bottomNav);
      if (viewport.matches) {
        bottomNav.insertBefore(byId(ids.homeLink), byId(ids.bottomAccountButton));
        bottomNav.insertBefore(byId(ids.gameLink), byId(ids.bottomAccountButton));
        bottomNav.insertBefore(byId(ids.textbooksLink), byId(ids.bottomAccountButton));
      } else {
        nav.insertBefore(byId(ids.homeLink), byId(ids.examsWrapper));
        nav.insertBefore(byId(ids.textbooksLink), byId(ids.examsWrapper));
        nav.insertBefore(byId(ids.gameLink), byId(ids.toolsWrapper));
      }
    }
    relocateLinks();
    setMobileNavigation(false);
    syncBottomNavigation();
    bottomToggle.addEventListener('click', function () {
      if (!viewport.matches) return;
      closeAllMenus();
      setMobileNavigation(false);
      state.bottomNavCollapsed = !state.bottomNavCollapsed;
      try { sessionStorage.setItem('jlas-bottom-nav-collapsed', String(state.bottomNavCollapsed)); } catch (error) { /* Keep the control usable without storage. */ }
      syncBottomNavigation();
      bottomToggle.focus();
    });
    button.addEventListener('click', function () {
      var willOpen = !state.mobileNavOpen;
      closeAllMenus();
      setMobileNavigation(willOpen);
      if (state.mobileNavOpen) byId(ids.examsButton).focus();
    });
    nav.addEventListener('click', function (event) {
      var link = event.target.closest('a[href]');
      if (state.mobileNavOpen && link && link.getAttribute('aria-disabled') !== 'true') setMobileNavigation(false);
    });
    [ids.avatarButton, ids.notificationButton].forEach(function (buttonId) {
      byId(buttonId).addEventListener('click', function () { setMobileNavigation(false); });
    });
    byId(ids.header).addEventListener('focusout', function (event) {
      if (state.mobileNavOpen && event.relatedTarget && !byId(ids.header).contains(event.relatedTarget)) setMobileNavigation(false);
    });
    viewport.addEventListener('change', function () {
      // CSS may hide the previously focused control before the media event fires.
      var focused = document.activeElement;
      if (focused === document.body && lastFocusedNavigation && !lastFocusedNavigation.getClientRects().length) focused = lastFocusedNavigation;
      var toggleFocused = focused === button;
      var bottomToggleFocused = focused === bottomToggle;
      var bottomAccountFocused = focused === byId(ids.bottomAccountButton);
      var focusedLink = [ids.homeLink, ids.gameLink, ids.textbooksLink].filter(function (id) { return focused === byId(id); })[0];
      var avatarFocused = focused === byId(ids.avatarButton);
      var accountOpen = !byId(ids.accountMenu).hidden;
      closeAllMenus(accountOpen ? (viewport.matches ? ids.bottomAccountButton : ids.avatarButton) : null);
      relocateLinks();
      setMobileNavigation(false);
      syncBottomNavigation();
      if (!viewport.matches && toggleFocused) byId(ids.homeLink).focus();
      if (!viewport.matches && bottomToggleFocused) byId(ids.homeLink).focus();
      if (!viewport.matches && bottomAccountFocused) byId(authState().loggedIn ? ids.avatarButton : ids.loginLink).focus();
      if (viewport.matches && avatarFocused) byId(state.bottomNavCollapsed ? ids.bottomNavToggle : ids.bottomAccountButton).focus();
      if (focusedLink) byId(viewport.matches && state.bottomNavCollapsed ? ids.bottomNavToggle : focusedLink).focus();
      if (viewport.matches && state.bottomNavCollapsed && accountOpen) bottomToggle.focus();
    });
    byId(ids.bottomNav).addEventListener('click', function () { setMobileNavigation(false); });
    byId(ids.bottomAccountButton).addEventListener('click', function () {
      setMobileNavigation(false);
      if (!authState().loggedIn) {
        window.location.href = '/login?redirect=' + encodeURIComponent('/profile');
        return;
      }
      var willOpen = byId(ids.accountMenu).hidden;
      closeAllMenus();
      if (willOpen) toggleMenu(ids.accountMenu, ids.bottomAccountButton, ids.toolsMenu, ids.toolsButton, ids.profileLink);
    });
  }

  function toggleMenu(menuId, buttonId, otherMenuId, otherButtonId, firstItemId) {
    var menu = byId(menuId);
    var button = byId(buttonId);
    var wrapperId = menuId === ids.toolsMenu ? ids.toolsWrapper
      : menuId === ids.accountMenu ? ids.accountWrapper : null;
    var wrapper = wrapperId ? byId(wrapperId) : null;
    if (!wrapper && menuId === ids.testBuilderMenu) wrapper = byId(ids.testBuilderWrapper);
    if (!wrapper && menuId === ids.examsMenu) wrapper = byId(ids.examsWrapper);
    if (!menu || !button) return;

    var willOpen = menu.hidden;
    closeMenu(otherMenuId, otherButtonId);
    menu.hidden = !willOpen;
    button.setAttribute('aria-expanded', willOpen ? 'true' : 'false');
    if (wrapper) wrapper.classList.toggle('is-open', willOpen);
    if (willOpen) {
      var firstItem = byId(firstItemId);
      if (firstItem) firstItem.focus();
    }
  }

  async function logout() {
    if (window.JlasAuth && typeof window.JlasAuth.logout === 'function') {
      await window.JlasAuth.logout();
      return;
    }
    localStorage.removeItem('accessToken');
    localStorage.removeItem('refreshToken');
    localStorage.removeItem('user');
    document.cookie = 'accessToken=; path=/; max-age=0';
    window.location.href = '/';
  }

  function showNotice(message) {
    var notice = byId(ids.notice);
    var noticeText = byId(ids.noticeText);
    if (!notice || !noticeText) return;
    noticeText.textContent = message;
    notice.hidden = false;
    clearTimeout(state.noticeTimer);
    state.noticeTimer = setTimeout(function () {
      notice.hidden = true;
    }, 3200);
  }

  function bindThemeCord() {
    if (window.JlasTheme) { window.JlasTheme.init(); return; }
    if (document.getElementById('jlasThemeScript')) return;
    var script = document.createElement('script');
    script.id = 'jlasThemeScript';
    script.src = '/js/theme.js?v=20261009-nav-switch';
    document.head.appendChild(script);
  }

  function redirectToolGuestToLogin(link) {
    var destination = link && link.getAttribute('href');
    if (!destination || destination.charAt(0) !== '/') destination = '/';
    window.location.href = '/login?redirect=' + encodeURIComponent(destination);
  }

  function guardToolNavigation(event) {
    if (authState().loggedIn) return;

    event.preventDefault();
    closeAllMenus();
    redirectToolGuestToLogin(event.currentTarget);
  }

  function bindEvents() {
    if (state.eventsBound) return;
    state.eventsBound = true;

    bindThemeCord();
    bindMobileNavigation();

    byId(ids.toolsButton).addEventListener('click', function () {
      closeMenu(ids.notificationPanel, ids.notificationButton);
      toggleMenu(ids.toolsMenu, ids.toolsButton, ids.accountMenu, ids.avatarButton, ids.aiCallLink);
    });

    [ids.aiCallLink, ids.flashcardLink, ids.shadowingLink].forEach(function (linkId) {
      var toolLink = byId(linkId);
      if (toolLink) toolLink.addEventListener('click', guardToolNavigation);
    });

    byId(ids.avatarButton).addEventListener('click', function () {
      closeMenu(ids.notificationPanel, ids.notificationButton);
      toggleMenu(ids.accountMenu, ids.avatarButton, ids.toolsMenu, ids.toolsButton, ids.profileLink);
    });

    byId(ids.notificationButton).addEventListener('click', function (event) {
      event.stopPropagation();
      var panel = byId(ids.notificationPanel);
      var button = byId(ids.notificationButton);
      var wrapper = byId(ids.notificationWrapper);
      if (!panel || !button) return;
      var willOpen = panel.hidden;
      closeMenu(ids.toolsMenu, ids.toolsButton);
      closeMenu(ids.accountMenu, ids.avatarButton);
      panel.hidden = !willOpen;
      button.setAttribute('aria-expanded', willOpen ? 'true' : 'false');
      if (wrapper) wrapper.classList.toggle('is-open', willOpen);
      if (willOpen) loadNotifications();
    });

    byId(ids.notificationMarkAll).addEventListener('click', markAllNotificationsRead);
    setInterval(refreshUnreadCount, NOTIFICATION_POLL_MS);
    window.addEventListener('focus', refreshUnreadCount);
    document.addEventListener('visibilitychange', refreshUnreadCount);

    byId(ids.logoutButton).addEventListener('click', function () {
      closeAllMenus();
      logout();
    });

    document.addEventListener('click', function (event) {
      var header = byId(ids.header);
      var bottomNav = byId(ids.bottomNav);
      if (header && !header.contains(event.target) && !bottomNav.contains(event.target)) {
        closeAllMenus();
        setMobileNavigation(false);
      }
    });

    byId(ids.examsButton).addEventListener('click', function () {
      var willOpen = byId(ids.examsMenu).hidden;
      closeAllMenus();
      if (willOpen) toggleMenu(ids.examsMenu, ids.examsButton, ids.toolsMenu, ids.toolsButton, ids.smartTestLink);
    });
    [ids.toolsButton, ids.avatarButton, ids.notificationButton, ids.testBuilderButton].forEach(function (buttonId) {
      byId(buttonId).addEventListener('click', function () { closeMenu(ids.examsMenu, ids.examsButton); });
    });
    // "Tạo đề": cùng khuôn "Công cụ"; đóng chéo với 3 menu cũ (listener bổ sung, không sửa handler cũ).
    byId(ids.testBuilderButton).addEventListener('click', function () {
      closeMenu(ids.notificationPanel, ids.notificationButton);
      closeMenu(ids.accountMenu, ids.avatarButton);
      toggleMenu(ids.testBuilderMenu, ids.testBuilderButton, ids.toolsMenu, ids.toolsButton, ids.smartTestItem);
    });
    byId(ids.toolsButton).addEventListener('click', function () { closeMenu(ids.testBuilderMenu, ids.testBuilderButton); });
    byId(ids.avatarButton).addEventListener('click', function () { closeMenu(ids.testBuilderMenu, ids.testBuilderButton); });
    byId(ids.notificationButton).addEventListener('click', function () { closeMenu(ids.testBuilderMenu, ids.testBuilderButton); });
    document.addEventListener('keydown', function (event) {
      if (event.key !== 'Escape') return;
      var toolsOpen = byId(ids.toolsMenu) && !byId(ids.toolsMenu).hidden;
      var accountOpen = byId(ids.accountMenu) && !byId(ids.accountMenu).hidden;
      var notificationsOpen = byId(ids.notificationPanel) && !byId(ids.notificationPanel).hidden;
      var examsOpen = byId(ids.examsMenu) && !byId(ids.examsMenu).hidden;
      var builderOpen = byId(ids.testBuilderMenu) && !byId(ids.testBuilderMenu).hidden;
      closeAllMenus(toolsOpen ? ids.toolsButton
        : accountOpen ? (window.matchMedia('(max-width: 900px)').matches ? ids.bottomAccountButton : ids.avatarButton)
        : notificationsOpen ? ids.notificationButton
        : examsOpen ? ids.examsButton : builderOpen ? ids.testBuilderButton : null);
      if (!toolsOpen && !accountOpen && !notificationsOpen && !examsOpen && !builderOpen && state.mobileNavOpen) setMobileNavigation(false, true);
    });

    window.addEventListener('popstate', syncActiveLink);
    window.addEventListener('storage', function (event) {
      if (event.key === 'accessToken' || event.key === 'user') syncAuth();
    });
  }

  function mount() {
    if (state.mounted) return true;
    var mountPoint = byId(ids.mount);
    if (!mountPoint || !document.body) return false;

    if (!document.documentElement.id) document.documentElement.id = ids.document;
    if (document.documentElement.id !== ids.document) {
      console.warn('JLabBaseShell: html must use id="' + ids.document + '" for isolated viewport styles.');
    }

    if (!document.body.id) document.body.id = ids.page;
    if (document.body.id !== ids.page) {
      console.warn('JLabBaseShell: body must use id="' + ids.page + '" for isolated background styles.');
    }

    mountPoint.innerHTML = shellMarkup();
    replaceShellIcons();
    // Nạp cả khi chưa đăng nhập: khung + màu tên của người khác (bình luận, xếp hạng) cũng cần.
    loadAvatarFrames();
    state.mounted = true;
    bindEvents();
    syncActiveLink();
    syncAuth();
    return true;
  }

  window.JLabBaseShell = {
    ids: ids,
    mount: mount,
    syncAuth: syncAuth,
    syncActiveLink: syncActiveLink,
    closeMenus: closeAllMenus,
    // Shared with the /notifications page so both show times the same way.
    formatNotificationTime: relativeTime,
    refreshNotifications: loadNotifications
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', mount, { once: true });
  } else {
    mount();
  }
})();
