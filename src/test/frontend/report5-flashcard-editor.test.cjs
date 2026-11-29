const test = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const flashcard = path.resolve(__dirname, '../../main/resources/static/flashcard');
const editorHtml = readFileSync(path.join(flashcard, 'editor.html'), 'utf8');
const editorScript = readFileSync(path.join(flashcard, 'js/editor-page.js'), 'utf8');
const importScript = readFileSync(path.join(flashcard, 'js/import-separators.js'), 'utf8');

// Connect the real page handlers to the template and card controls using a small DOM fixture.
function element(attributes = {}) {
  const listeners = new Map();
  const classes = new Set();
  return {
    value: attributes.value || '',
    hidden: Object.hasOwn(attributes, 'hidden'),
    dataset: {},
    children: [],
    classList: { add: name => classes.add(name), remove: name => classes.delete(name), contains: name => classes.has(name) },
    addEventListener(type, handler) {
      const handlers = listeners.get(type) || [];
      handlers.push(handler);
      listeners.set(type, handlers);
    },
    async dispatch(type) {
      const handlers = listeners.get(type);
      assert.ok(handlers?.length, `Missing ${type} handler`);
      for (const handler of handlers) await handler({ target: this });
    },
    setAttribute(name, value) { attributes[name] = value; },
    getAttribute(name) { return attributes[name]; },
    appendChild(child) { this.children.push(child); },
    replaceChildren() { this.children = []; this.innerHTML = ''; },
    focus() { this.focused = true; },
    scrollIntoView() { this.scrolledIntoView = true; }
  };
}

function controls(html) {
  return Array.from(html.matchAll(/<(?:article|button|div|input|select|textarea|span|p|ol|ul|section|small|output|h[1-6])\b([^>]*?)>/g), match => {
    const attributes = Object.fromEntries(Array.from(match[1].matchAll(/([\w-]+)(?:="([^"]*)")?/g), ([, key, value]) => [key, value ?? '']));
    return element(attributes);
  });
}

async function openEditor() {
  const staticControls = controls(editorHtml);
  const byId = new Map(staticControls.filter(el => el.getAttribute('id')).map(el => [el.getAttribute('id'), el]));
  const cardList = byId.get('card-list');
  let cardControls = [];
  let cardMarkup;
  Object.defineProperty(cardList, 'innerHTML', {
    get: () => cardMarkup,
    set(html) {
      cardMarkup = html;
      cardControls = controls(html);
      for (const input of cardControls.filter(el => el.getAttribute('data-f'))) {
        const wrapper = element();
        input.closest = selector => selector === '.input-wrap' ? wrapper : null;
      }
      const matching = (name, value) => cardControls.filter(el => el.getAttribute(name) === value);
      for (const row of cardControls.filter(el => el.getAttribute('class') === 'edit-card')) {
        const index = row.getAttribute('data-i');
        row.querySelector = selector => {
          const field = selector.match(/^input\[data-f="([^"]+)"\]$/)?.[1];
          return matching('data-f', field).find(el => el.getAttribute('data-i') === index);
        };
      }
    }
  });
  cardList.querySelectorAll = selector => {
    const name = selector.match(/^\[(data-[\w-]+)\]$/)?.[1];
    assert.ok(name, `Unsupported card selector ${selector}`);
    return cardControls.filter(el => el.getAttribute(name) !== undefined);
  };
  cardList.querySelector = selector => {
    const index = selector.match(/^\[data-i="(\d+)"\]$/)?.[1];
    assert.notEqual(index, undefined, `Unsupported card selector ${selector}`);
    return cardControls.find(el => el.getAttribute('class') === 'edit-card' && el.getAttribute('data-i') === index);
  };

  function get(id) {
    const found = byId.get(id) || cardControls.find(el => el.getAttribute('id') === id);
    assert.ok(found, `No editor element with id ${id}`);
    return found;
  }

  const document = Object.assign(element(), { getElementById: get, createElement: () => element() });
  document.querySelector = selector => {
    const [, field, row] = selector.match(/^\[data-f="([^"]+)"\]\[data-i="(\d+)"\]$/) || [];
    assert.ok(field, `Unsupported document selector ${selector}`);
    return cardControls.find(el => el.getAttribute('data-f') === field && el.getAttribute('data-i') === row);
  };
  const toasts = [];
  const progress = [];
  const requests = [];
  const location = { search: '', href: '/flashcard/editor.html' };
  const timers = new Map();
  let timerId = 0;
  const context = vm.createContext({
    document, location, URLSearchParams,
    FlashShell: {
      requireLogin: () => true,
      esc: value => String(value ?? ''),
      showToast(message, type) { toasts.push({ message, type }); }
    },
    FlashApi: {
      async get(url) {
        requests.push({ method: 'GET', url });
        assert.equal(url, '/api/flashcards/folders');
        return [];
      },
      async post(url, payload) {
        requests.push({ method: 'POST', url, payload: JSON.parse(JSON.stringify(payload)) });
        assert.equal(url, '/api/flashcards');
        return { id: 9, visibility: payload.visibility };
      }
    },
    JlasUI: { showAiProgress: details => progress.push(details) },
    setTimeout(callback, delay) { timers.set(++timerId, { callback, delay }); return timerId; },
    clearTimeout(id) { timers.delete(id); },
    addEventListener() {}
  });
  context.window = context;
  vm.runInContext(importScript, context, { filename: 'import-separators.js' });
  vm.runInContext(editorScript, context, { filename: 'editor-page.js' });
  await document.dispatch('DOMContentLoaded');
  assert.deepEqual(requests.splice(0), [{ method: 'GET', url: '/api/flashcards/folders' }]);

  return {
    get, toasts, progress, requests, location, timers,
    click: id => get(id).dispatch('click'),
    async input(id, value) {
      const input = get(id);
      input.value = value;
      await input.dispatch('input');
    },
    ai: index => cardList.querySelectorAll('[data-ai]')[index].dispatch('click'),
    cardValues: index => Object.fromEntries(['front', 'reading', 'meaning', 'hanviet'].map(field => [field, get(`card-${field}-${index}`).value]))
  };
}

test('FE-18 TC-03: applying unrecognized text keeps the editor empty and shows the import error', async () => {
  const editor = await openEditor();
  await editor.click('btn-import');
  assert.equal(editor.get('import-modal').hidden, false);
  await editor.input('import-text', 'hello world');
  assert.equal(editor.get('import-preview-count').textContent, '0 thẻ · 1 dòng không nhận ra');
  await editor.click('btn-apply-import');

  assert.equal(editor.get('import-modal').hidden, false);
  assert.deepEqual(editor.cardValues(0), { front: '', reading: '', meaning: '', hanviet: '' });
  assert.equal(editor.get('card-count').textContent, '1 thẻ'); // The original blank row remains.
  assert.deepEqual(editor.requests, []);
  assert.deepEqual(editor.toasts, [{
    message: 'Không có dòng hợp lệ. Dán 2–3 cột Excel hoặc dùng mẫu Kanji : Nghĩa (có thể thêm cách đọc và Hán Việt)',
    type: 'err'
  }]);
});

test('FE-18 TC-05: importing a kana word without a reading creates one card with no Hán Việt', async () => {
  const editor = await openEditor();
  await editor.click('btn-import');
  await editor.input('import-text', 'コーヒー : Cà phê');
  assert.equal(editor.get('import-preview-count').textContent, '1 thẻ');
  await editor.click('btn-apply-import');

  const { front, meaning, hanviet } = editor.cardValues(0);
  assert.deepEqual({ front, meaning, hanviet }, { front: 'コーヒー', meaning: 'Cà phê', hanviet: '' });
  assert.equal(editor.get('card-count').textContent, '1 thẻ');
  assert.equal(editor.get('import-modal').hidden, true);
  assert.deepEqual(editor.toasts, [{ message: 'Đã tạo 1 thẻ từ danh sách', type: 'ok' }]);
});

test('FE-19 TC-03: clicking AI fill on a card without a word shows an error without starting AI', async () => {
  const editor = await openEditor();
  await editor.input('card-meaning-0', 'học sinh');
  await editor.ai(0);

  assert.deepEqual(editor.requests, []);
  assert.deepEqual(editor.progress, []);
  assert.deepEqual(editor.toasts, [{ message: 'Cần nhập từ vựng ở mặt trước.', type: 'err' }]);
  assert.equal(editor.cardValues(0).meaning, 'học sinh');
});

test('FE-19 TC-04: clicking AI fill on a complete card keeps all fields and skips AI', async () => {
  const editor = await openEditor();
  const card = { front: '水', reading: 'みず', meaning: 'nước', hanviet: 'THỦY' };
  for (const [field, value] of Object.entries(card)) await editor.input(`card-${field}-0`, value);
  await editor.ai(0);

  assert.deepEqual(editor.requests, []);
  assert.deepEqual(editor.progress, []);
  assert.deepEqual(editor.toasts, [{ message: 'Thẻ đã đủ thông tin, không cần AI điền.', type: 'info' }]);
  assert.deepEqual(editor.cardValues(0), card);
});

test('FE-15 TC-05: clicking Save with a missing meaning shows the required-fields error', async () => {
  const editor = await openEditor();
  await editor.input('set-title', 'Thiếu nghĩa');
  await editor.input('card-front-0', '日本');
  await editor.input('card-reading-0', 'にほん');
  await editor.click('btn-save');

  assert.deepEqual(editor.requests, []);
  assert.deepEqual(editor.toasts, [{ message: 'Mỗi thẻ cần có từ vựng và nghĩa', type: 'err' }]);
  assert.equal(editor.get('card-meaning-0').classList.contains('is-invalid'), true);
  assert.equal(editor.get('card-meaning-0').closest('.input-wrap').classList.contains('is-invalid'), true);
  assert.equal(editor.location.href, '/flashcard/editor.html');
});

test('FE-15 TC-06: Save sends a kana card with blank reading and handles the successful response', async () => {
  const editor = await openEditor();
  await editor.input('set-title', 'Đồ uống');
  editor.get('set-visibility').value = 'PRIVATE';
  await editor.input('card-front-0', 'コーヒー');
  await editor.input('card-meaning-0', 'Cà phê');
  await editor.click('btn-save');

  assert.deepEqual(editor.requests, [{ method: 'POST', url: '/api/flashcards', payload: {
    title: 'Đồ uống', description: '', visibility: 'PRIVATE', folderId: 0,
    cards: [{ id: null, front: 'コーヒー', back: 'Cà phê', reading: '', meaning: 'Cà phê', hanViet: null, image: null, position: 0 }]
  } }]);
  assert.deepEqual(editor.toasts, [{ message: 'Đã lưu', type: 'ok' }]);
  const redirect = [...editor.timers.values()].find(timer => timer.delay === 500);
  assert.ok(redirect);
  redirect.callback();
  assert.equal(editor.location.href, '/flashcard/library.html');
});

test('FE-15 TC-01: Save submits a private set with three cards in order and redirects after success', async () => {
  const editor = await openEditor();
  const cards = [
    { front: '山', reading: 'やま', meaning: 'núi' },
    { front: '川', reading: 'かわ', meaning: 'sông' },
    { front: '火', reading: 'ひ', meaning: 'lửa' }
  ];
  await editor.input('set-title', 'Từ vựng N5 · Bài 1');
  editor.get('set-visibility').value = 'PRIVATE';
  await editor.get('set-visibility').dispatch('change');
  for (const [index, card] of cards.entries()) {
    if (index > 0) await editor.click('btn-add-card-bottom');
    for (const [field, value] of Object.entries(card)) await editor.input(`card-${field}-${index}`, value);
  }
  assert.equal(editor.get('card-count').textContent, '3 thẻ');
  await editor.click('btn-save');

  assert.deepEqual(editor.requests, [{ method: 'POST', url: '/api/flashcards', payload: {
    title: 'Từ vựng N5 · Bài 1', description: '', visibility: 'PRIVATE', folderId: 0,
    cards: cards.map((card, position) => ({ ...card, id: null, back: `${card.reading} — ${card.meaning}`,
      hanViet: null, image: null, position }))
  } }]);
  assert.deepEqual(editor.toasts, [{ message: 'Đã lưu', type: 'ok' }]);
  const redirect = [...editor.timers.values()].find(timer => timer.delay === 500);
  assert.ok(redirect);
  redirect.callback();
  assert.equal(editor.location.href, '/flashcard/library.html');
});
