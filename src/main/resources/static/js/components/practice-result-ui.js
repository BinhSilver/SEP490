(function (root) {
  'use strict';
  function status(correct, answered) {
    if (!answered) return { label: 'Chưa đánh giá', tone: 'neutral' };
    if (correct === answered) return { label: 'Đang làm tốt', tone: 'good' };
    if (correct <= Math.floor(answered / 3)) return { label: 'Nên ôn trước', tone: 'priority' };
    if (correct >= Math.ceil(answered * 3 / 4)) return { label: 'Đang làm tốt', tone: 'good' };
    return { label: 'Cần củng cố', tone: 'review' };
  }
  function ring(element, correct, wrong, unanswered) {
    var total = correct + wrong + unanswered;
    element.style.setProperty('--pr-correct-end', (total ? correct * 100 / total : 0) + '%');
    element.style.setProperty('--pr-answered-end', (total ? (correct + wrong) * 100 / total : 0) + '%');
    element.setAttribute('role', 'img');
    element.setAttribute('aria-label', correct + ' đúng, ' + wrong + ' sai, ' + unanswered + ' bỏ qua hoặc chưa làm');
  }
  root.PracticeResultUI = { status: status, ring: ring };
})(window);
