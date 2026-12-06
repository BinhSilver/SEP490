(function (root) {
  'use strict';

  var allowanceRequest = 0;

  function headers() {
    return root.JlasAuth ? root.JlasAuth.authHeaders() : { 'Content-Type': 'application/json' };
  }

  async function refreshAllowance() {
    if (!root.JlasQuotaMeter || !root.JlasAuth?.isLoggedIn()) return;
    var element = root.document.querySelector('[data-jlpt-ai-allowance]');
    if (!element) return;
    var version = ++allowanceRequest;
    try {
      var status = await root.JlasQuotaMeter.loadAllowance(headers());
      if (version === allowanceRequest) root.JlasQuotaMeter.showAllowance(element, status);
    } catch (ignored) {
      // The next successful refresh can update the meter.
    }
  }

  async function request(question) {
    async function send(maxCp, autoPay) {
      var body = maxCp == null ? question : Object.assign({}, question, { maxCp: maxCp, autoPay: autoPay });
      var res = await root.fetch('/api/jlpt/explanations', {
        method: 'POST', headers: headers(), body: JSON.stringify(body)
      });
      var data = await res.json();
      // The shared popup reads the receipt from the top level of the action result.
      if (res.ok) data.creditCharged = data.data?.creditCharged;
      return { res: res, data: data };
    }

    try {
      var result = await send();
      var popup = root.JlasCpConfirm;
      if (popup?.isAllowance(result)) {
        result = await popup.retryAllowance(result, send, {
          title: 'Dung lượng không đủ để giải thích câu này', verb: 'giải thích câu này'
        });
      }
      if (!result) return null;
      if (!result.res.ok || result.data.success === false) {
        throw new Error(result.data.message || 'Không tạo được giải thích.');
      }
      return result.data.data;
    } finally {
      refreshAllowance();
    }
  }

  root.JlptAiExplanation = { request: request, refreshAllowance: refreshAllowance };
})(typeof window !== 'undefined' ? window : globalThis);
