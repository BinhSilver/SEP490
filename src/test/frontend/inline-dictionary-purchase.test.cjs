const test = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const { runInNewContext } = require('node:vm');

const source = readFileSync(join(__dirname, '../../main/resources/static/js/inline-dictionary.js'), 'utf8');
const pack = { packPrice: 2, packLookups: 1, creditBalance: 10 };

function openDictionary({ autoEnabled = false, grantLookup = false } = {}) {
  const events = new Map();
  const requests = [];
  const controls = {
    '[data-inline-auto]': { checked: true },
    '[data-inline-save]': {},
    '.inline-dict__status': { textContent: '' }
  };
  let onClick;
  const popup = {
    style: {},
    setAttribute() {},
    addEventListener(type, handle) { if (type === 'click') onClick = handle; },
    querySelector(selector) { return controls[selector]; },
    focus() {}
  };
  const document = {
    readyState: 'complete',
    addEventListener(type, handle) { events.set(type, handle); },
    createElement: () => popup,
    body: { appendChild(child) { child.parentNode = this; } }
  };
  const range = {
    cloneContents: () => ({ querySelectorAll: () => [], textContent: '日本語' }),
    getBoundingClientRect: () => ({})
  };
  const window = {
    document,
    getSelection: () => ({
      anchorNode: { closest: selector => selector === '[data-inline-dictionary]' },
      rangeCount: 1,
      getRangeAt: () => range
    }),
    JlasCpAutoPay: {
      DAILY_CAP: 100,
      enable() { autoEnabled = true; },
      disable() { autoEnabled = false; },
      state: () => ({ on: autoEnabled, spent: 2, cap: 100 }),
      add() {},
      covers: () => autoEnabled,
      capReached: () => false
    }
  };
  const exhausted = { success: false, code: 'QUICK_LOOKUP_EXHAUSTED' };
  let purchased = false;
  runInNewContext(source, {
    window, document,
    matchMedia: () => ({ matches: true }),
    setTimeout: callback => callback(),
    fetch: async (url, options) => {
      if (url.endsWith('/pack')) {
        assert.equal(options.method, 'POST');
        requests.push('purchase');
        purchased = true;
        return { ok: true, json: async () => ({ success: true, data: pack }) };
      }
      if (url.endsWith('/allowance')) {
        requests.push('allowance');
        return { ok: true, json: async () => ({ success: true, data: pack }) };
      }
      assert.match(url, /\/inline\?q=/);
      requests.push('lookup');
      const granted = purchased && grantLookup;
      return { ok: granted, json: async () => granted
        ? { success: true, data: { expression: '日本語' } } : exhausted };
    }
  });
  const settle = () => new Promise(resolve => setImmediate(resolve));
  return {
    requests, popup, controls,
    autoEnabled: () => autoEnabled,
    async selectWord() {
      events.get('pointerup')({ target: null });
      await settle();
    },
    async confirmPurchase() {
      const button = { closest: selector => selector === '[data-inline-confirm-yes]' ? button : null };
      onClick({ target: button });
      await settle();
    }
  };
}

test('a failed retry after a confirmed purchase shows the error without buying again', async () => {
  const dictionary = openDictionary();
  await dictionary.selectWord();
  assert.match(dictionary.popup.innerHTML, /data-inline-auto><span>Không hỏi lại hôm nay/);
  assert.match(dictionary.popup.innerHTML, /data-inline-buy[^>]*><span>Mua 1 lượt \(2 CP\)<\/span>/);

  await dictionary.confirmPurchase();

  assert.deepEqual(dictionary.requests, ['lookup', 'allowance', 'purchase', 'lookup']);
  assert.match(dictionary.popup.innerHTML, /Đã dùng CP để mua lượt, nhưng chưa tra được từ/);
  assert.equal(dictionary.autoEnabled(), false);
});

test('a successful retry shows the word and enables auto-pay when selected', async () => {
  const dictionary = openDictionary({ grantLookup: true });
  await dictionary.selectWord();
  await dictionary.confirmPurchase();

  assert.deepEqual(dictionary.requests, ['lookup', 'allowance', 'purchase', 'lookup']);
  assert.match(dictionary.popup.innerHTML, /日本語/);
  assert.match(dictionary.controls['.inline-dict__status'].textContent, /đã mua 1 lượt tra/);
  assert.equal(dictionary.autoEnabled(), true);
});

test('a failed retry after an automatic purchase pauses further automatic purchases', async () => {
  const dictionary = openDictionary({ autoEnabled: true });
  await dictionary.selectWord();

  assert.deepEqual(dictionary.requests, ['lookup', 'purchase', 'lookup']);
  assert.match(dictionary.popup.innerHTML, /Đã dùng CP để mua lượt, nhưng chưa tra được từ/);
  assert.equal(dictionary.autoEnabled(), false);
});
