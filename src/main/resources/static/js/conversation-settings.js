(function () {
  'use strict';

  // Folding cards (free chat "Phong cách AI" and "Công cụ"): closed on arrival, the heading button opens and closes it.
  document.querySelectorAll('[data-fold]').forEach(function (card) {
    const button = card.querySelector('.side-card__fold');
    const body = card.querySelector('.side-card__fold-body');
    if (!button || !body) return;
    button.addEventListener('click', function () {
      const open = button.getAttribute('aria-expanded') !== 'true';
      button.setAttribute('aria-expanded', String(open));
      body.hidden = !open;
      card.classList.toggle('is-open', open);
    });
  });

  const trigger = document.getElementById('btnConversationSettings');
  const dialog = document.getElementById('conversationSettingsDialog');
  const content = document.getElementById('conversationSettingsContent');
  const closeButton = document.getElementById('btnCloseConversationSettings');
  if (!trigger || !dialog || !content || !closeButton || typeof dialog.showModal !== 'function') return;

  const mobile = window.matchMedia('(max-width: 900px)');
  // Free chat renders its settings inside the dialog already: the gear opens them on every screen size,
  // as a popup under the gear on wide screens and as the centred sheet on phones.
  const alwaysPopup = content.querySelector('[data-conversation-settings]') !== null;
  function usesDialog() { return alwaysPopup || mobile.matches; }
  function placePopup() {
    if (!alwaysPopup || mobile.matches) {
      dialog.classList.remove('cv-settings-dialog--anchored');
      dialog.style.removeProperty('top');
      dialog.style.removeProperty('right');
      return;
    }
    const bounds = trigger.getBoundingClientRect();
    dialog.classList.add('cv-settings-dialog--anchored');
    dialog.style.top = Math.round(bounds.bottom + 8) + 'px';
    dialog.style.right = Math.max(12, Math.round(window.innerWidth - bounds.right)) + 'px';
  }
  function sizeConversation() {
    const shell = document.getElementById('jlabBaseContent');
    if (!shell) return;
    if (mobile.matches && window.visualViewport) {
      shell.style.setProperty('--conversation-viewport-height', window.visualViewport.height + 'px');
    } else shell.style.removeProperty('--conversation-viewport-height');
  }
  if (window.visualViewport) window.visualViewport.addEventListener('resize', sizeConversation);
  const cards = Array.from(document.querySelectorAll('[data-conversation-settings], .cv-sidebar .side-card')).map(function (card) {
    const anchor = document.createComment('conversation settings position');
    card.before(anchor);
    return { card: card, anchor: anchor };
  });

  function adapt() {
    sizeConversation();
    if (dialog.open) dialog.close();
    if (!alwaysPopup) cards.forEach(function (entry) {
      if (mobile.matches) content.append(entry.card);
      else entry.anchor.after(entry.card);
    });
    trigger.hidden = !usesDialog() || cards.length === 0;
  }

  trigger.addEventListener('click', function () {
    if (!usesDialog() || dialog.open) return;
    placePopup();
    dialog.showModal();
    trigger.setAttribute('aria-expanded', 'true');
    closeButton.focus();
  });
  closeButton.addEventListener('click', function () { dialog.close(); });
  dialog.addEventListener('close', function () { trigger.setAttribute('aria-expanded', 'false'); });
  dialog.addEventListener('click', function (event) {
    if (event.target !== dialog) return;
    const bounds = dialog.getBoundingClientRect();
    if (event.clientX < bounds.left || event.clientX > bounds.right || event.clientY < bounds.top || event.clientY > bounds.bottom) dialog.close();
  });
  window.addEventListener('resize', function () { if (dialog.open) placePopup(); });
  mobile.addEventListener('change', adapt);
  adapt();
})();
