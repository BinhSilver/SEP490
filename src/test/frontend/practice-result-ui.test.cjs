const test=require('node:test');const assert=require('node:assert/strict');const fs=require('node:fs');const path=require('node:path');const vm=require('node:vm');
const base=path.resolve(__dirname,'../../main/resources/static/js');
function harness(){
  const nodes=new Map();
  function node(id){if(!nodes.has(id))nodes.set(id,{textContent:'',innerHTML:'',hidden:false,dataset:{},style:{setProperty(k,v){this[k]=v;}},setAttribute(k,v){this[k]=v;}});return nodes.get(id);}
  const sandbox={window:{},document:{getElementById:node,querySelectorAll(){return[];}}};
  vm.runInNewContext(fs.readFileSync(path.join(base,'components/practice-result-ui.js'),'utf8'),sandbox);
  vm.runInNewContext(fs.readFileSync(path.join(base,'pages/verb-practice-insights.js'),'utf8'),sandbox);
  return {node,ui:sandbox.window.PracticeResultUI,render:sandbox.window.VerbPracticeInsights.renderResults};
}
test('practice labels match the JLPT count rules for every answer count up to fifty',()=>{
  const {ui}=harness(),j={window:{}};
  vm.runInNewContext(fs.readFileSync(path.join(base,'pages/jlpt-result-insights.js'),'utf8'),j);
  for(let answered=0;answered<=50;answered++)for(let correct=0;correct<=answered;correct++){
    const group={code:'A',available:true,correct,answered,wrong:answered-correct,accuracy:answered?correct/answered:null};
    assert.equal(ui.status(correct,answered).label,j.window.JlptResultInsights.reviewStatus(group,[group]).label,`${correct}/${answered}`);
  }
});
test('result rings partition answers without double counting skips or producing NaN',()=>{
  const {ui,node}=harness();
  for(const values of [[0,0,0],[3,2,5],[10,0,0],[0,0,10]]){
    ui.ring(node('ring'),...values);
    const a=parseFloat(node('ring').style['--pr-correct-end']),b=parseFloat(node('ring').style['--pr-answered-end']);
    assert.ok(Number.isFinite(a)&&Number.isFinite(b)&&a>=0&&a<=b&&b<=100);
  }
});
const forms=[{id:'TE',label:'Thể て'},{id:'NAI',label:'Thể ない'}];
test('verb results distinguish wrong, skipped and unattempted while retaining reviewable answers',()=>{
  const h=harness();
  h.render({mode:'INPUT',total:10,answered:4,correct:2,settings:{level:'N5'},results:[
    {form:'Thể て',correct:true},{form:'Thể て',correct:true},
    {form:'Thể ない',correct:false,supplied:'間違い'}, {form:'Thể ない',correct:false,supplied:'(Bỏ qua)'}
  ]},forms,'Tự nhập');
  assert.equal(h.node('vpResultCorrect').textContent,2);assert.equal(h.node('vpResultWrong').textContent,1);
  assert.equal(h.node('vpResultUnanswered').textContent,7);assert.equal(h.node('vpResultPercent').textContent,'50%');
  assert.equal(h.node('vpResultScore').textContent,'2 / 10');
  assert.match(h.node('vpResultFormStats').innerHTML,/Đang làm tốt/);assert.match(h.node('vpResultFormStats').innerHTML,/Nên ôn trước/);
  assert.equal(h.node('vpWeakPractice').hidden,false);assert.equal(h.node('vpReviewMistakes').hidden,false);
  assert.match(h.node('vpResultList').innerHTML,/Bỏ qua/);assert.match(h.node('vpResultList').innerHTML,/間違い/);
});
test('speed results do not count unused generated questions as skipped',()=>{
  const h=harness();h.render({mode:'SPEED',total:100,answered:2,correct:2,settings:{level:'ALL'},results:[{form:'Thể て',correct:true},{form:'Thể て',correct:true}]},forms,'Tốc độ');
  assert.equal(h.node('vpResultUnanswered').textContent,0);assert.equal(h.node('vpResultRing').style['--pr-correct-end'],'100%');
  assert.equal(h.node('vpResultScore').textContent,'2 / 2');
  assert.equal(h.node('vpChallenge').hidden,false);assert.equal(h.node('vpReviewMistakes').hidden,true);
});
