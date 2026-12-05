(function () {
  'use strict';
  var nodes = document.getElementById('km-nodes');
  function openFilters() {
    if (!document.getElementById('km-filters').classList.contains('is-open')) document.getElementById('km-filters-toggle').click();
  }
  function openDetail() {
    if (document.getElementById('km-detail').hidden) {
      var node = nodes.querySelector('.km-node[data-character]');
      if (node) node.click();
    }
  }
  window.JlasPageGuide.setup({
    key: 'jlas.kanji-map.guide.v2', button: document.getElementById('kanji-map-guide'),
    label: 'Hướng dẫn lược đồ Kanji', isReady: function () { return !!(nodes && nodes.children.length); },
    steps: function () { return [
      ['#km-filters-toggle', 'Tìm và lọc Kanji', 'Mở bộ lọc để tìm chữ Nhật, Hán Việt hoặc ý nghĩa.'],
      ['#km-search-form', 'Tìm đúng chữ cần học', 'Nhập chữ hoặc Hán Việt rồi chọn một kết quả để đưa chữ đó vào giữa lược đồ.', openFilters],
      ['#km-filters', 'Lọc cấp độ và tiến độ', 'Chọn cấp độ JLPT, nhánh gốc và tiến độ học để thu gọn lược đồ.', openFilters],
      ['.km-node[data-character]', 'Bấm một thẻ để xem chi tiết', 'Bấm trực tiếp vào chữ hoặc phần tên của thẻ Kanji. Nút +/− bên cạnh dùng để mở hoặc thu nhánh.', function () { document.getElementById('km-filters').classList.remove('is-open'); document.getElementById('km-filters-toggle').setAttribute('aria-expanded', 'false'); }],
      ['#km-detail', 'Chi tiết Kanji', 'Đây là bảng thông tin vừa mở: Hán Việt, ý nghĩa, cấp độ, thành phần và các chữ liên quan. Bấm × để đóng.', openDetail],
      ['.km-detail-connections', 'Theo dõi liên kết cấu tạo', 'Chọn một chữ trong sơ đồ nhỏ để khám phá tiếp. Có thể kéo các nút hoặc tạm dừng chuyển động.', openDetail],
      ['.km-stroke-wrap', 'Xem thứ tự nét', 'Nét viết tự phát một lượt. Bấm Phát lại nét viết khi muốn xem lại.', openDetail],
      ['.km-detail-actions', 'Lưu lại để ôn tập', 'Đánh dấu thành thạo, lưu Kanji vào sổ tay hoặc mở từ điển đầy đủ. Bạn cần đăng nhập để lưu.', openDetail],
      ['.km-map-controls', 'Di chuyển và thu phóng', 'Kéo nền để di chuyển, cuộn chuột hoặc chụm hai ngón để thu phóng. Các nút phía dưới giúp phóng to, thu nhỏ, về gốc và toàn màn hình.']
    ]; }
  });
}());
