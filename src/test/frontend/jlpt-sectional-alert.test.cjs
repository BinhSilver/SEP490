const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const source=fs.readFileSync(path.resolve(__dirname,'../../main/resources/static/js/pages/jlpt-exam.js'),'utf8');
const c={esc:String};
for(const name of ['scoreSectionMinimum','scoreLabel','resultFailureReasons','renderScoreBreakdown']){
  const start=source.indexOf('  function '+name+'('),end=source.indexOf('\n  function ',start+1);
  assert.ok(start>=0);vm.runInNewContext(source.slice(start,end<0?undefined:end),c);
}
const keys={N1:['language_knowledge','reading','listening'],N2:['language_knowledge','reading','listening'],N3:['vocabulary','grammar_reading','listening'],N4:['language_reading','listening'],N5:['language_reading','listening']};
function bucket(points,maximum=60){return{points,maximum,total:30,correct:15};}
test('every level marks below-minimum sections and accepts the exact minimum',()=>{
  for(const [level,sections] of Object.entries(keys))for(const key of sections){
    const minimum=key==='language_reading'?38:19,maximum=key==='language_reading'?120:60;
    assert.equal(c.scoreSectionMinimum(level,key,true),minimum);
    const low=c.renderScoreBreakdown({[key]:bucket(minimum-1,maximum)},level,true);
    assert.match(low,/Điểm liệt/);assert.ok(low.includes('Tối thiểu '+minimum+'/'+maximum));
    assert.doesNotMatch(c.renderScoreBreakdown({[key]:bucket(minimum,maximum)},level,true),/Điểm liệt/);
  }
});
test('a sufficient total still explains a failed section',()=>{
  const reasons=Array.from(c.resultFailureReasons({vocabulary:bucket(55),grammar_reading:bucket(50),listening:bucket(18)},'N3',true,123,95));
  assert.equal(reasons.length,1);assert.match(reasons[0],/Điểm liệt phần Nghe hiểu: 18\/60.*19\/60/);
});
test('low total and multiple failed sections are all disclosed',()=>{
  const reasons=Array.from(c.resultFailureReasons({language_reading:bucket(37,120),listening:bucket(18)},'N4',true,55,90));
  assert.equal(reasons.length,3);assert.match(reasons[0],/37\/120.*38\/120/);assert.match(reasons[1],/18\/60.*19\/60/);assert.match(reasons[2],/55\/180.*90\/180/);
});
test('partial practice never receives a sectional-fail verdict',()=>{
  assert.equal(c.scoreSectionMinimum('N3','listening',false),null);
  assert.doesNotMatch(c.renderScoreBreakdown({listening:bucket(0)},'N3',false),/Điểm liệt/);
  assert.equal(c.resultFailureReasons({listening:bucket(0)},'N3',false,0,95).length,0);
});
test('passing results and only-low-total results have no incorrect sectional warning',()=>{
  const scores={vocabulary:bucket(30),grammar_reading:bucket(30),listening:bucket(30)};
  assert.equal(c.resultFailureReasons(scores,'N3',true,100,95).length,0);
  const reasons=Array.from(c.resultFailureReasons(scores,'N3',true,90,95));
  assert.equal(reasons.length,1);assert.match(reasons[0],/Tổng điểm/);assert.doesNotMatch(reasons[0],/Điểm liệt/);
});
