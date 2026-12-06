const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const base = path.resolve(__dirname, '../../main/resources/static/js/pages');
const context = { window: {} };
vm.runInNewContext(fs.readFileSync(path.join(base, 'jlpt-result-preview.js'), 'utf8'), context);
const distribute = context.window.JlptResultPreview.distribute;

test('every possible requested total stays exact and within each section capacity', () => {
  for (const capacities of [[35,39,28],[20,20,0],[0,0],[40,26],[1,1,1]]) {
    const groups = capacities.map((capacity, i) => ({key:String(i),capacity}));
    const max = capacities.reduce((a,b)=>a+b,0);
    for (let total=0;total<=max;total++) {
      const values = distribute(total,groups);
      assert.equal(Object.values(values).reduce((a,b)=>a+b,0),total);
      for(const group of groups) assert.ok(Number.isInteger(values[group.key]) && values[group.key]>=0 && values[group.key]<=group.capacity);
    }
  }
});
test('invalid, fractional and excessive totals are rejected', () => {
  for (const total of [-1,1.5,4,NaN,Infinity,'1']) assert.throws(()=>distribute(total,[{key:'a',capacity:3}]), {name:'RangeError'});
});
test('old standalone preview page and editor button are removed', () => {
  const source=fs.readFileSync(path.join(base,'jlpt-exam.js'),'utf8');
  assert.doesNotMatch(source,/isAdminResultPreview|initResultPreview|\/api\/admin\/jlpt\/exams\//);
  const resources=path.resolve(base,'../../..');
  const page=fs.readFileSync(path.join(resources,'templates/admin/jlpt-content.html'),'utf8');
  const examPage=fs.readFileSync(path.join(resources,'templates/jlpt-exam.html'),'utf8');
  assert.doesNotMatch(page,/previewResultButton/);
  assert.doesNotMatch(examPage,/jlptResultPreviewControls/);
  assert.match(examPage,/id="jlptAdminResultTool"/);
  const controller=fs.readFileSync(path.resolve(resources,'../java/com/jlas/assessment/controller/AssessmentPageController.java'),'utf8');
  assert.doesNotMatch(controller,/\/admin\/jlpt\/result-preview/);
});

function adminVerifier(role, status = 200) {
  const source = fs.readFileSync(path.join(base, 'jlpt-exam.js'), 'utf8');
  const start = source.indexOf('  function verifiedAdmin() {');
  const end = source.indexOf('  function initAdminResultTool()', start);
  const sandbox = {
    Promise,
    window: { JlasAuth: { ready: Promise.resolve(), getUser: () => ({role:'ADMIN'}), authHeaders: () => ({Authorization:'Bearer fixture'}) } },
    fetch: async (url, options) => {
      assert.equal(url, '/api/auth/me'); assert.equal(options.headers.Authorization, 'Bearer fixture');
      return {ok:status===200, json:async()=>({success:true,data:{role}})};
    }
  };
  vm.runInNewContext(source.slice(start, end), sandbox);
  return sandbox;
}
test('inline tool trusts server ADMIN identity, not the cached profile', async () => {
  assert.equal(await adminVerifier('ADMIN').verifiedAdmin(), true);
  for (const role of ['USER','PREMIUM','CONTENT_CREATOR','MODERATOR']) assert.equal(await adminVerifier(role).verifiedAdmin(), false);
  assert.equal(await adminVerifier('ADMIN',403).verifiedAdmin(), false);
});
test('guest and failed identity checks cannot enable the inline tool', async () => {
  const guest=adminVerifier('ADMIN');guest.window.JlasAuth.isLoggedIn=()=>false;
  guest.fetch=()=>{throw new Error('Guest must not make an identity request');};
  assert.equal(await guest.verifiedAdmin(),false);
  const failure=adminVerifier('ADMIN');failure.fetch=()=>Promise.reject(new Error('offline'));
  assert.equal(await failure.verifiedAdmin(),false);
});
test('inline simulated results cannot write either practice or exam sessions or history', () => {
  const source=fs.readFileSync(path.join(base,'jlpt-exam.js'),'utf8');
  for (const signature of ['savePracticeSession()', 'saveExamSession()', 'saveHistoryRecord()', 'submitHistoryQueue()', 'submitHistoryPayload(payload)']) {
    const start=source.indexOf('  function '+signature+' {');
    const end=source.indexOf('\n  function ',start+1);
    const sandbox={isAdminToolResult:true,payload:{}};
    vm.runInNewContext(source.slice(start,end<0?undefined:end),sandbox);
    vm.runInNewContext(signature,sandbox);
  }
});

test('simulated results keep AI review usable without showing a history-save notice', async () => {
  const source = fs.readFileSync(path.join(base, 'jlpt-exam.js'), 'utf8');
  const notice = { hidden: false };
  const button = { disabled: false, dataset: { reviewExplain: '75' }, innerHTML: '' };
  const panel = { hidden: true, innerHTML: '' };
  button.nextElementSibling = panel;
  const review = { querySelectorAll: () => [button] };
  const payload = { questionId: 75, selectedChoice: 2 };
  let calls = 0;
  const sandbox = {
    $: id => id === 'jlptHistorySaveNotice' ? notice : review,
    explanations: {},
    allQuestionRows: () => [{ question: { id: 75 } }],
    explanationPayload: () => payload,
    showReviewExplanation: (target, data) => { target.hidden = false; target.innerHTML = data.explanation; },
    fetch: async (url, options) => {
      calls++;
      assert.equal(url, '/api/jlpt/explanations');
      assert.equal(options.method, 'POST');
      assert.deepEqual(JSON.parse(options.body), payload);
      return { ok: true, json: async () => ({ success: true, data: { explanation: 'Giải thích câu nghe', aiGenerated: true } }) };
    }
  };
  sandbox.window = { fetch: sandbox.fetch };
  vm.runInNewContext(fs.readFileSync(path.join(base, 'jlpt-ai-explanation.js'), 'utf8'), sandbox);
  for (const name of ['showSimulatedResult', 'handleReviewAction']) {
    const start = source.indexOf('  function ' + name + '(');
    const end = source.indexOf('\n  function ', start + 1);
    vm.runInNewContext(source.slice(start, end), sandbox);
  }
  sandbox.showSimulatedResult();
  assert.equal(notice.hidden, true);
  assert.equal(button.disabled, false);
  sandbox.handleReviewAction({ target: { closest: () => button } });
  assert.equal(button.disabled, true);
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(calls, 1);
  assert.equal(button.disabled, false);
  assert.equal(panel.hidden, false);
  assert.equal(panel.innerHTML, 'Giải thích câu nghe');
  sandbox.handleReviewAction({ target: { closest: () => button } });
  assert.equal(calls, 1, 'reopening the cached explanation must not call AI again');
});
