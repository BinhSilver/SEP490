const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const resources = path.resolve(__dirname, '../../main/resources');
const read = file => fs.readFileSync(path.join(resources, file), 'utf8');
const faces = require('../../main/resources/static/flashcard/js/study-face-fields.js');
const selection = require('../../main/resources/static/flashcard/js/card-selection.js');

test('FE-25 TC-02: a card back composes decomposed Vietnamese accents', () => {
  const meaning = 'g\u00e2\u0300n';
  assert.notEqual(meaning, 'gần');
  assert.equal(faces.text({ reading: 'ちかい', meaning }, faces.DEFAULTS.back), 'ちかい\ngần');
});

test('FE-26 TC-07: quiz field choices and start availability follow the selected card pool', () => {
  const form = {};
  const trigger = { addEventListener() {} };
  const menu = { querySelectorAll: () => [{ getAttribute: () => 'true', addEventListener() {} }] };
  const dropdown = { addEventListener() {}, querySelector: key => key === '#quiz-pair-mode' ? trigger : menu };
  const root = {
    querySelector: key => ({ '.quiz-pair-select': dropdown, '#quiz-quick-form': form })[key],
    querySelectorAll: () => []
  };
  const source = read('static/flashcard/js/quiz-page.js');
  const end = source.lastIndexOf('})();');
  const context = vm.createContext({
    window: { JM: { esc: String }, FlashcardSelection: selection },
    document: { addEventListener() {} }, location: { search: '' }, URLSearchParams, AbortController
  });
  vm.runInContext(`${source.slice(0, end)}\nwindow.setup = { state, renderQuickSetup };\n${source.slice(end)}`, context);
  const { state, renderQuickSetup } = context.window.setup;
  state.activeSet = { name: 'Quiz fixture', cards: [1, 2, 3, 4].map(id => ({
    id, kanji: '猫', meaning: 'mèo', ...(id === 4 ? { hanViet: 'MIÊU' } : {})
  })) };
  state.quickPairMode = 'CUSTOM';
  state.questionField = 'KANJI';
  state.answerField = 'MEANING';

  [1, 2, 3, 4].forEach(id => state.selectedIds.add(id));
  renderQuickSetup(root);
  assert.match(root.innerHTML, /<button[^>]*id="start-quick-quiz"/);
  assert.doesNotMatch(root.innerHTML, /<button[^>]*id="start-quick-quiz"[^>]*disabled/);
  state.selectedIds.delete(4);
  renderQuickSetup(root);
  assert.match(root.innerHTML, /<option value="HAN_VIET" disabled/);
  assert.match(root.innerHTML, /<button[^>]*id="start-quick-quiz"[^>]*disabled/);
  state.selectedIds.clear();
  renderQuickSetup(root);
  assert.match(root.innerHTML, /<output[^>]*>0 câu<\/output>/);
  assert.match(root.innerHTML, /<button[^>]*id="start-quick-quiz"[^>]*disabled/);
});

test('FE-07 TC-06: removing an avatar clears the field and hides the Remove button', () => {
  const template = read('templates/profile.html');
  assert.match(template, /<button[^>]*id="removeAvatarBtn"[^>]*hidden[^>]*display:none/);
  const sync = template.slice(template.indexOf('    function syncRemoveAvatar()'), template.indexOf('    function fillUser(user)'));
  const start = template.indexOf("    document.getElementById('removeAvatarBtn').addEventListener");
  const handler = template.slice(start, template.indexOf("    document.getElementById('profileForm').addEventListener", start));
  const remove = { hidden: true, style: { display: 'none' }, addEventListener(type, listener) { this.click = listener; } };
  const avatar = { value: '/uploads/avatar/fixture.png' };
  const elements = { removeAvatarBtn: remove, avatarUrl: avatar };
  vm.runInNewContext(`${sync}\n${handler}\nsyncRemoveAvatar();`, {
    document: { getElementById: id => elements[id] }, window: {}
  });
  assert.equal(remove.hidden, false);
  assert.equal(remove.style.display, '');
  remove.click();
  assert.equal(avatar.value, '');
  assert.equal(remove.hidden, true);
  assert.equal(remove.style.display, 'none');
});

test('FE-42 TC-01: browser recording converts to 16 kHz mono PCM WAV', async () => {
  const source = read('static/shadowing/js/recorder.js');
  const conversion = source.slice(source.indexOf('  async function wavForAssessment('), source.indexOf('  async function assess('));
  const samples = Float32Array.of(-1, 0, 0.5, 1);
  const decoded = { duration: samples.length / 16000 };
  const destination = {};
  const bufferSource = { connect: target => assert.equal(target, destination), start: time => assert.equal(time, 0) };
  const classes = {
    AudioContext: class {
      async decodeAudioData() { return decoded; }
      async close() {}
    },
    OfflineAudioContext: class {
      constructor(channels, frames, rate) {
        assert.deepEqual([channels, frames, rate], [1, 4, 16000]);
        this.destination = destination;
      }
      createBufferSource() { return bufferSource; }
      async startRendering() {
        assert.equal(bufferSource.buffer, decoded);
        return { getChannelData(channel) { assert.equal(channel, 0); return samples; } };
      }
    }
  };
  const wavForAssessment = vm.runInNewContext(`${conversion}\nwavForAssessment`, { window: classes, Blob });
  const wav = await wavForAssessment(new Blob(['mock recording'], { type: 'audio/webm' }));
  assert.equal(wav.type, 'audio/wav');
  const bytes = Buffer.from(await wav.arrayBuffer());
  assert.equal(bytes.toString('ascii', 0, 4), 'RIFF');
  assert.equal(bytes.readUInt32LE(4), bytes.length - 8);
  assert.equal(bytes.toString('ascii', 8, 12), 'WAVE');
  assert.deepEqual([bytes.readUInt16LE(20), bytes.readUInt16LE(22), bytes.readUInt32LE(24), bytes.readUInt16LE(34)],
    [1, 1, 16000, 16]);
  assert.equal(bytes.readUInt32LE(40), 8);
  assert.deepEqual([44, 46, 48, 50].map(offset => bytes.readInt16LE(offset)), [-32768, 0, 16383, 32767]);
});

test('FE-41 TC-01: selecting a shadowing subtitle word opens one dictionary popup', async () => {
  const player = read('templates/shadowing/player.html');
  assert.match(player, /id="subtitle-list"[^>]*data-inline-dictionary/);
  assert.equal([...player.matchAll(/<script[^>]*src="\/js\/inline-dictionary\.js\?[^"]+"/g)].length, 1);

  const listeners = new Map();
  const requests = [];
  const children = [];
  const save = {};
  const panel = {
    setAttribute() {}, addEventListener() {}, focus() {},
    querySelector: selector => selector === '[data-inline-save]' ? save : null,
    style: {}
  };
  const body = { appendChild(child) { child.parentNode = this; children.push(child); } };
  const document = {
    readyState: 'complete', body,
    addEventListener(name, listener) { listeners.set(name, listener); },
    createElement(tag) { assert.equal(tag, 'aside'); return panel; }
  };
  const node = { closest: selector => selector === '[data-inline-dictionary]' ? node : null };
  const range = {
    cloneContents: () => ({ textContent: '食べる', querySelectorAll: () => [] }),
    getBoundingClientRect: () => ({})
  };
  const window = {
    document,
    getSelection: () => ({ rangeCount: 1, isCollapsed: false, anchorNode: node, getRangeAt: () => range })
  };
  vm.runInNewContext(read('static/js/inline-dictionary.js'), {
    window, document, matchMedia: () => ({ matches: true }),
    async fetch(url) {
      requests.push(url);
      return { ok: true, json: async () => ({ success: true, data: {
        expression: '食べる', reading: 'たべる', meaning: 'ăn', vocabularyId: 10
      } }) };
    },
    setTimeout(callback) { return callback(); }
  });

  await listeners.get('pointerup')({ target: node });
  await new Promise(resolve => setImmediate(resolve));
  assert.deepEqual(requests, ['/api/dictionary/inline?q=' + encodeURIComponent('食べる')]);
  assert.deepEqual(children, [panel]);
  assert.equal(panel.hidden, false);
  assert.match(panel.innerHTML, /<strong lang="ja">食べる<\/strong><span lang="ja">たべる<\/span>/);
  assert.match(panel.innerHTML, /class="inline-dict__meaning">ăn<\/p>/);
});

test('FE-147 TC-02: compact voice controls stay hidden until the status enables voice', async () => {
  const source = read('static/arena/js/voice-client.js');
  async function loadVoice(enabled) {
    let resolveStatus;
    const status = new Promise(resolve => { resolveStatus = resolve; });
    const requests = [];
    const dockChildren = [];
    const makeElement = () => ({
      hidden: false, dataset: {}, appendChild() {}, append() {},
      setAttribute() {}, addEventListener() {}
    });
    const controls = new Map();
    const box = {
      ...makeElement(),
      querySelector(selector) {
        if (!controls.has(selector)) controls.set(selector, makeElement());
        return controls.get(selector);
      }
    };
    const dock = { hasAttribute: () => true, appendChild: child => dockChildren.push(child) };
    const window = {
      addEventListener() {},
      LivekitClient: {},
      JlasArena: {
        api: {
          get(url) { requests.push(url); return status; },
          post(url) { requests.push(url); }
        },
        live: { on() {} }
      }
    };
    const document = {
      body: makeElement(), addEventListener() {},
      createElement: tag => tag === 'aside' ? box : makeElement(),
      querySelector: () => ({ dataset: { roomId: 'fixture' }, querySelector: () => dock })
    };
    vm.runInNewContext(source, { window, document });
    assert.deepEqual(dockChildren, [box]);
    assert.equal(box.hidden, true);
    resolveStatus({ enabled });
    await new Promise(resolve => setImmediate(resolve));
    assert.deepEqual(requests, ['/api/games/voice/status']);
    return box.hidden;
  }

  assert.equal(await loadVoice(false), true);
  assert.equal(await loadVoice(true), false);
});
