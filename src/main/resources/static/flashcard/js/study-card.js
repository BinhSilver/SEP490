/* Two-sided card shared by the set study page and the daily review queue. */
(function () {
  'use strict';

  function attach(card) {
    var inner = card.querySelector('.flip-card__inner');
    var front = card.querySelector('.flip-card__front');
    var back = card.querySelector('.flip-card__back');
    var frontText = front.querySelector('.flip-text');
    var backText = back.querySelector('.flip-text');
    var image = front.querySelector('.flip-image');
    var fitter = window.FlashStudyFitText.attach(card, [frontText, backText], window);

    image.addEventListener('load', updateImage);
    image.addEventListener('error', updateImage);

    function updateImage() {
      image.hidden = !(image.hasAttribute('src') && image.complete && image.naturalWidth > 0);
      fitter.refit();
    }

    function showBack(flipped) {
      if (flipped && front.contains(document.activeElement)) card.focus({ preventScroll: true });
      inner.classList.toggle('is-flipped', flipped);
      front.inert = flipped;
      back.inert = !flipped;
      return flipped;
    }

    function render(frontValue, backValue, imageUrl) {
      // Reset before replacing the faces so the next card's answer never flashes.
      if (inner.classList.contains('is-flipped')) {
        inner.classList.add('is-resetting');
        showBack(false);
        inner.getBoundingClientRect();
        inner.classList.remove('is-resetting');
      }
      frontText.textContent = frontValue;
      backText.textContent = backValue;
      if (!imageUrl) image.removeAttribute('src');
      else if (image.getAttribute('src') !== imageUrl) image.src = imageUrl;
      updateImage();
    }

    function toggle() { return showBack(!inner.classList.contains('is-flipped')); }

    return { render: render, toggle: toggle };
  }

  window.FlashStudyCard = { attach: attach };
})();
