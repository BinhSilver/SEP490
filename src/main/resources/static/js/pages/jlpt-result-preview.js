(function () {
  'use strict';

  // Allocate the requested count proportionally across sections, without
  // exceeding the number of questions whose answer key can be simulated.
  function distribute(total, groups) {
    var capacity = groups.reduce(function (sum, group) { return sum + group.capacity; }, 0);
    if (!Number.isInteger(total) || total < 0 || total > capacity) throw new RangeError('Số câu đúng nằm ngoài phạm vi cho phép.');
    var allocations = groups.map(function (group) {
      var exact = capacity ? total * group.capacity / capacity : 0;
      return { key: group.key, value: Math.floor(exact), remainder: exact - Math.floor(exact), capacity: group.capacity };
    });
    var left = total - allocations.reduce(function (sum, item) { return sum + item.value; }, 0);
    allocations.slice().sort(function (a, b) { return b.remainder - a.remainder; }).forEach(function (item) {
      if (left > 0 && item.value < item.capacity) { item.value++; left--; }
    });
    return allocations.reduce(function (result, item) { result[item.key] = item.value; return result; }, {});
  }

  function mount(config) {
    var host = config.host;
    var groups = config.groups;
    var capacity = groups.reduce(function (sum, group) { return sum + group.capacity; }, 0);
    var totalQuestions = groups.reduce(function (sum, group) { return sum + group.total; }, 0);
    host.hidden = false;
    host.innerHTML = '<h2 id="jlptAdminToolTitle">Công cụ kết quả · ADMIN</h2>' +
      '<p data-preview-title></p><p>Đặt số câu đúng để xem kết quả đỗ/trượt và chứng nhận. Đây là bài mô phỏng, không lưu lịch sử.</p>' +
      '<form><div class="jlpt-preview-total"><label>Tổng số câu đúng <input data-preview-total type="number" min="0" step="1" required></label>' +
      '<button type="button" data-preview-distribute>Chia đều theo tỷ lệ các phần</button><button type="button" data-preview-full>Đúng tối đa</button><button type="button" data-preview-zero>Đúng 0 câu</button></div>' +
      '<div class="jlpt-preview-sections"></div><p data-preview-warning></p>' +
      '<p data-preview-error role="alert"></p><button type="submit">Xem kết quả / chứng nhận</button></form>';
    host.querySelector('[data-preview-title]').textContent = config.title + ' · ' + totalQuestions + ' câu';
    var totalInput = host.querySelector('[data-preview-total]');
    var sections = host.querySelector('.jlpt-preview-sections');
    var inputs = {};
    groups.forEach(function (group) {
      var label = document.createElement('label');
      var span = document.createElement('span'); span.textContent = group.label + ' (' + group.total + ' câu)';
      var input = document.createElement('input'); input.type = 'number'; input.min = '0'; input.max = String(group.capacity); input.step = '1'; input.required = true;
      label.appendChild(span); label.appendChild(input); sections.appendChild(label); inputs[group.key] = input;
      input.addEventListener('input', function () {
        totalInput.value = groups.reduce(function (sum, g) { return sum + (Number(inputs[g.key].value) || 0); }, 0);
      });
    });
    totalInput.max = String(capacity);
    host.querySelector('[data-preview-warning]').textContent = capacity < totalQuestions
      ? (totalQuestions - capacity) + ' câu chưa có đáp án đầy đủ nên không thể mô phỏng đúng. Tối đa ' + capacity + '/' + totalQuestions + ' câu đúng.' : '';
    function setTotal(total) {
      var allocation = distribute(total, groups);
      groups.forEach(function (group) { inputs[group.key].value = allocation[group.key]; });
      totalInput.value = total;
    }
    function allocate() { if (totalInput.reportValidity()) setTotal(Number(totalInput.value)); }
    totalInput.addEventListener('change', allocate);
    host.querySelector('[data-preview-distribute]').onclick = allocate;
    host.querySelector('[data-preview-full]').onclick = function () { setTotal(capacity); };
    host.querySelector('[data-preview-zero]').onclick = function () { setTotal(0); };
    function render(autoOpen) {
      var counts = {};
      groups.forEach(function (group) { counts[group.key] = Number(inputs[group.key].value); });
      config.render(counts, autoOpen);
    }
    host.querySelector('form').addEventListener('submit', function (event) {
      event.preventDefault();
      var form = event.currentTarget;
      if (!form.reportValidity()) return;
      var sum = groups.reduce(function (value, group) { return value + Number(inputs[group.key].value); }, 0);
      if (sum !== Number(totalInput.value)) allocate();
      try { render(true); host.querySelector('[data-preview-error]').textContent = ''; }
      catch (error) { host.querySelector('[data-preview-error]').textContent = error.message; }
    });
    setTotal(capacity);
    if (config.initialCounts) {
      groups.forEach(function (group) { inputs[group.key].value = config.initialCounts[group.key] || 0; });
      totalInput.value = groups.reduce(function (sum, group) { return sum + Number(inputs[group.key].value); }, 0);
    }
  }
  var toolDialog;
  function closeTool() { if (toolDialog && toolDialog.open) toolDialog.close(); }
  function openTool(config) {
    if (!toolDialog) {
      toolDialog = document.createElement('dialog');
      toolDialog.className = 'jlpt-admin-result-tool-dialog';
      toolDialog.setAttribute('aria-labelledby', 'jlptAdminToolTitle');
      toolDialog.innerHTML = '<button type="button" class="jlpt-admin-result-tool-close" aria-label="Đóng công cụ">×</button><section class="jlpt-result-preview"></section><button type="button" data-tool-cancel>Hủy, tiếp tục làm bài</button>';
      document.body.appendChild(toolDialog);
      toolDialog.querySelector('.jlpt-admin-result-tool-close').onclick = closeTool;
      toolDialog.querySelector('[data-tool-cancel]').onclick = closeTool;
    }
    mount(Object.assign({}, config, {
      host: toolDialog.querySelector('section'),
      render: function (counts, autoOpen) { closeTool(); config.render(counts, autoOpen); }
    }));
    if (!toolDialog.open) toolDialog.showModal();
  }
  window.JlptResultPreview = { distribute: distribute, openTool: openTool, closeTool: closeTool };
})();
