const { readFileSync } = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const { test } = require('node:test');
const source = readFileSync(require('node:path').resolve(__dirname, '../../main/resources/static/js/pages/jlpt-certificate.js'), 'utf8');

function harness(name = 'Nguyễn Minh Anh') {
  const fields = new Map();
  function element() {
    return {
      hidden: true, open: false, textContent: '', listeners: {}, modalCount: 0,
      setAttribute() {}, addEventListener(k, fn) { this.listeners[k] = fn; },
      querySelector(k) { if (!fields.has(k)) fields.set(k, element()); return fields.get(k); },
      showModal() { this.open = true; this.modalCount++; },
      close() { this.open = false; this.listeners.close?.(); },
      focus() { this.focused = true; }
    };
  }
  const button = element(), dialogs = [];
  const document = {
    getElementById: () => button, contains: () => true,
    createElement() { const node = element(); dialogs.push(node); return node; },
    body: { appendChild() {} }
  };
  const window = { JlasAuth: { getUser: () => ({ fullName: name }) } };
  vm.runInNewContext(source, { window, document, Date, Number });
  return { api: window.JlptCertificate, button, dialogs, fields };
}
const success = { isExamMode: true, fullAttempt: true, passed: true, level: 'N3', title: 'Đề thi 12/2024', code: 'N3_2024_12', totalScore: 120, completedAt: '2026-12-03T18:30:00Z', autoOpen: true };

test('only full EXAM passes can show a certificate', () => {
  for (const change of [{passed: false}, {fullAttempt: false}, {isExamMode: false}, {passed: null}]) {
    const h = harness(); h.api.update({...success, ...change});
    assert.equal(h.button.hidden, true); assert.equal(h.dialogs.length, 0);
  }
});
test('fresh pass opens once, renders Vietnamese name, score and Vietnam completion date', () => {
  const h = harness(); h.api.update(success);
  assert.equal(h.button.hidden, false); assert.equal(h.dialogs[0].open, true);
  assert.equal(h.fields.get('[data-certificate="name"]').textContent, 'Nguyễn Minh Anh');
  assert.equal(h.fields.get('[data-certificate="score"]').textContent, '120 / 180');
  assert.equal(h.fields.get('[data-certificate="date"]').textContent, '4/12/2026');
  h.button.onclick(); assert.equal(h.dialogs[0].modalCount, 1);
});
test('history and restored attempts wait for an explicit click', () => {
  const h = harness(); h.api.update({...success, autoOpen: false});
  assert.equal(h.dialogs[0].modalCount, 0); h.button.onclick();
  assert.equal(h.dialogs[0].open, true);
  h.fields.get('[data-certificate-action="close"]').onclick();
  assert.equal(h.dialogs[0].open, false); assert.equal(h.button.focused, true);
});
test('personal text is assigned as text and missing dates do not invent a completion date', () => {
  const h = harness('<img src=x onerror=alert(1)>'); h.api.update({...success, completedAt: null});
  assert.equal(h.fields.get('[data-certificate="name"]').textContent, '<img src=x onerror=alert(1)>');
  assert.equal(h.fields.get('[data-certificate="date"]').textContent, 'Lần làm bài đã lưu');
});
test('ineligible update removes access to previously displayed certificate', () => {
  const h = harness(); h.api.update(success); h.api.update({...success, passed: false});
  assert.equal(h.button.hidden, true); assert.equal(h.dialogs[0].open, false);
  h.button.onclick(); assert.equal(h.dialogs[0].open, false);
});

test('certificate fits the available width and height without scrolling, including long content', () => {
  const start=source.indexOf('  function fitCertificate() {'),end=source.indexOf('\n  function close()',start);
  for(const [width,height,naturalHeight] of [[1366,768,580],[1280,640,580],[1024,600,850],[390,844,720],[320,568,900],[844,390,600]]){
    const canvas={offsetWidth:Math.min(672,width-48),offsetHeight:naturalHeight,style:{}};
    const frame={style:{}};
    const dialog={style:{},scrollTop:70,querySelector(selector){return ({'.jlpt-certificate-canvas':canvas,'.jlpt-certificate-viewport':frame,'.jlpt-certificate-toolbar':{offsetHeight:40},'.jlpt-certificate-actions':{offsetHeight:40}})[selector]||null;}};
    const window={innerWidth:width,innerHeight:height,getComputedStyle(){return {paddingLeft:'12px',paddingRight:'12px',paddingTop:'12px',paddingBottom:'12px',borderLeftWidth:'1px',borderRightWidth:'1px',borderTopWidth:'1px',borderBottomWidth:'1px',rowGap:'8px'};}};
    vm.runInNewContext(source.slice(start,end)+'\nfitCertificate();',{dialog,window,Math,parseFloat});
    assert.ok(parseFloat(frame.style.width)+26<=width-24+.001);
    assert.ok(parseFloat(frame.style.height)+122<=height-24+.001);
    assert.ok(parseFloat(frame.style.width)>0&&parseFloat(frame.style.height)>0);
    assert.equal(dialog.scrollTop,0);
  }
});
