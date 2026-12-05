(function () {
  'use strict';
  var grid = document.getElementById('jlptExamGrid');
  window.JlasPageGuide.setup({
    key: 'jlas.jlpt.library.guide.v2', button: document.getElementById('jlpt-library-guide'),
    label: 'Hướng dẫn thư viện đề JLPT', isReady: function () { return !!(grid && grid.firstElementChild && grid.textContent.indexOf('Đang tải') < 0); },
    steps: function () { return [
      ['.jlpt-library-levels', 'Chọn cấp độ', 'Chọn N5 đến N1 để xem các bộ đề của cấp độ bạn muốn ôn.'],
      ['.jlpt-exam-card', 'Khám phá một bộ đề', ['Thông tin đề: xem kỳ thi, thời lượng và số câu.', 'Quyền mở đề: nhãn Pro cho biết đề cần tài khoản Pro.']],
      ['.jlpt-exam-card', 'Mở đề và chọn cách làm', 'Bấm vào thẻ đề để chọn luyện tập hoặc thi thử, làm toàn đề hay một phần. Bạn có thể xem từ vựng và ngữ pháp liên quan trước khi làm.'],
      ['.jlpt-library-history-link', 'Xem lịch sử làm bài', 'Bấm Lịch sử làm bài để xem các lần đã nộp, điểm số và mở lại chi tiết câu trả lời của từng lần.'],
      ['.jlpt-library-practice-link', 'Luyện riêng dạng câu hỏi', 'Chọn Luyện theo dạng câu hỏi khi muốn ôn riêng một kỹ năng hoặc một dạng bài.'],
      ['#jlptPagination', 'Xem thêm bộ đề', 'Chuyển trang để xem các đề còn lại của cấp độ đang chọn.'],
      ['#jlpt-library-guide', 'Mở lại hướng dẫn', 'Bạn có thể bấm Hướng dẫn bất cứ lúc nào để xem lại các thao tác trên trang.']
    ]; }
  });
}());
