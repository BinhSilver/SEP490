(function () {
  'use strict';
  if (!document.getElementById('verbApp')) return;
  window.JlasPageGuide.setup({
    key:'jlas.verb-practice.guide.v2', button:document.getElementById('verb-practice-guide'), label:'Hướng dẫn luyện chia động từ',
    isReady:function(){var button=document.getElementById('vpStart');return button && !button.disabled;},
    steps:function(){return [
      ['#vpLevelChoices','Chọn các cấp độ muốn luyện','Tick nhiều nhãn N1–N5 để trộn động từ trong cùng vòng. Chọn Tất cả để mở đủ cấp độ.'],
      ['#vpBasicForms','Chọn các thể nền tảng','Tick các thể bạn muốn luyện. Bạn có thể kết hợp với nhóm thể mở rộng bên dưới.'],
      ['#vpAdvancedForms','Thử các thể mở rộng','Thêm khả năng, ý chí, điều kiện, bị động hoặc sai khiến khi đã vững phần nền tảng.'],
      ['#vpModes','Chọn cách luyện','Tự nhập, chọn đáp án, chia liên tiếp, điền vào câu hoặc luyện lại lỗi sai.'],
      ['#vpGroup','Lọc nhóm động từ','Chọn nhóm 1, 2, 3 hoặc tất cả. Nhóm và các level đã tick được áp dụng cùng nhau.'],
      ['#vpCount','Số lượt và cách đọc','Chọn số lượt luyện. Tắt Hiện cách đọc khi muốn thử sức với Kanji.'],
      ['#vpOpenCatalog','Khám phá danh sách động từ','Mở danh sách để tìm từ, lọc nhiều level và nhóm. Bấm Luyện với nhóm và cấp độ này để áp dụng bộ lọc.'],
      ['#vpOpenRules','Xem quy tắc chia thể','Mở bảng quy tắc của ba nhóm động từ và các ví dụ.'],
      ['#vpStart','Bắt đầu vòng luyện','Bắt đầu với các lựa chọn hiện tại. Sau vòng luyện, xem thống kê từng thể và ôn lại các câu sai.']
    ];}
  });
}());
