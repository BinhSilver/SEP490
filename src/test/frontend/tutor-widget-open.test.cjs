const test = require('node:test');
const assert = require('node:assert');

const FILE = require.resolve('../../main/resources/static/js/components/tutor-widget.js');

function element() {
  const found = {};
  return {
    hidden: false, disabled: false, value: '', isConnected: true, focused: 0,
    classList: { add() {} }, setAttribute() {}, addEventListener() {}, focus() { this.focused++; },
    querySelector(sel) { return found[sel] || (found[sel] = element()); }
  };
}

/** Nạp lại widget trên một trang giả; statuses là kết quả lần lượt của /api/tutor/status. */
function page({ path = '/search', home = false, loggedIn = true, hiddenPref = false, statuses = [true] }) {
  const built = [];
  const questions = [];
  global.sessionStorage = { getItem: () => null, setItem() {} };
  global.window = {
    location: { pathname: path }, addEventListener() {},
    localStorage: { getItem: () => (hiddenPref ? '1' : null) },
    JlasAuth: { ready: Promise.resolve(), isLoggedIn: () => loggedIn }
  };
  global.document = {
    readyState: 'loading', activeElement: element(), addEventListener() {}, querySelector: () => null,
    createElement: element, body: { classList: { contains: () => home }, appendChild: (el) => built.push(el) }
  };
  global.fetch = async (url, options) => {
    if (url === '/api/tutor/status') {
      const enabled = statuses.length > 1 ? statuses.shift() : statuses[0];
      return { ok: true, json: async () => ({ success: true, data: { enabled } }) };
    }
    questions.push(JSON.parse(options.body).question);
    let sent = false;
    return { ok: true, body: { getReader: () => ({ read: async () => {
      if (sent) return { done: true };
      sent = true;
      return { done: false, value: new TextEncoder().encode('{"done":true,"answer":"ok"}\n') };
    } }) } };
  };
  delete require.cache[FILE];
  return { widget: require(FILE), built, questions };
}

const settle = () => new Promise((resolve) => setTimeout(resolve, 20));

test.after(() => { for (const key of ['window', 'document', 'sessionStorage']) delete global[key]; });

test('khách và trang kiểm tra không mở được gia sư', () => {
  for (const options of [{ loggedIn: false }, { path: '/jlpt/exam/1' }, { home: true, path: '/', hiddenPref: true }]) {
    const { widget, built } = page(options);
    assert.equal(widget.open('q'), false);
    assert.equal(built.length, 0);
  }
});

test('trang tra cứu: tạo khung một lần, ẩn nút nổi, đợi kiểm tra rồi gửi mỗi câu đúng một lần', async () => {
  const { widget, built, questions } = page({ hiddenPref: true });
  await widget.mount();
  assert.equal(built.length, 0);
  assert.equal(widget.open('q1'), true);
  assert.deepEqual(questions, []);
  await settle();
  assert.deepEqual(questions, ['q1']);
  assert.equal(widget.open('q2'), true);
  await settle();
  assert.deepEqual(questions, ['q1', 'q2']);
  assert.equal(built.length, 1);
  assert.equal(built[0].querySelector('.tutor-toggle').hidden, true);
});

test('trang chủ vẫn có nút nổi', async () => {
  const { widget, built } = page({ home: true, path: '/' });
  await widget.mount();
  assert.equal(built[0].querySelector('.tutor-toggle').hidden, false);
});

test('gia sư tắt thì không gửi; mở lại thì kiểm tra lại', async () => {
  const { widget, questions } = page({ statuses: [false, true] });
  assert.equal(widget.open('q1'), true);
  await settle();
  assert.deepEqual(questions, []);
  widget.open('q2');
  await settle();
  assert.deepEqual(questions, ['q2']);
});
