const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const context={window:{}};
vm.runInNewContext(fs.readFileSync(path.resolve(__dirname,'../../main/resources/static/js/pages/jlpt-result-insights.js'),'utf8'),context);
const {answerStats,summarize,recommendations,reviewStatus,practiceUrl}=context.window.JlptResultInsights;
const catalog=[{code:'KANJI_READING',section:'vocabulary',nameVi:'Cách đọc Kanji',questionCount:20},{code:'READING_SHORT',section:'reading',nameVi:'Đoản văn',questionCount:10}];
test('uses exact per-question types and separates wrong from unanswered',()=>{
  const groups=summarize([{type:'kanji_reading',answered:true,correct:true},{type:'KANJI_READING',answered:true,correct:false},{type:'KANJI_READING',answered:false,correct:true},{type:'READING_SHORT',answered:true,correct:false}],catalog);
  assert.equal(groups.length,2);
  assert.equal(groups[0].correct,1);assert.equal(groups[0].wrong,1);assert.equal(groups[0].unanswered,1);assert.equal(groups[0].accuracy,.5);
  assert.equal(groups[1].section,'reading');
});
test('recommends only available types with observed mistakes, weakest first',()=>{
  const rows=[{type:'KANJI_READING',answered:true,correct:true},{type:'KANJI_READING',answered:true,correct:false},{type:'READING_SHORT',answered:true,correct:false},{type:'HIDDEN_TYPE',answered:true,correct:false}];
  assert.deepEqual(Array.from(recommendations(summarize(rows,catalog)),g=>g.code),['READING_SHORT','KANJI_READING']);
  assert.equal(recommendations(summarize([{type:'KANJI_READING',answered:false}],catalog)).length,0);
  assert.equal(recommendations(summarize([{type:'KANJI_READING',answered:true,correct:true}],catalog)).length,0);
  assert.equal(recommendations(summarize(rows,catalog.map(t=>({...t,questionCount:0})))).length,0);
});
test('returns at most three recommendations and preserves the level and type in the handoff',()=>{
  const types=['A','B','C','D'].map(code=>({code,section:'grammar',nameVi:code,questionCount:10}));
  assert.equal(recommendations(summarize(types.map(t=>({type:t.code,answered:true,correct:false})),types)).length,3);
  const url=new URL(practiceUrl('N4',{section:'listening',code:'LISTENING_KEY_POINT'}),'https://example.test');
  assert.equal(url.pathname,'/jlpt/practice');assert.equal(url.searchParams.get('level'),'N4');assert.equal(url.searchParams.get('section'),'listening');assert.equal(url.searchParams.get('type'),'LISTENING_KEY_POINT');
});
test('unanswered questions do not make an otherwise correct type look weak',()=>{
  const groups=summarize([{type:'KANJI_READING',answered:true,correct:true},...Array.from({length:9},()=>({type:'KANJI_READING',answered:false}))],catalog);
  assert.equal(groups[0].accuracy,1);assert.equal(groups[0].unanswered,9);assert.equal(recommendations(groups).length,0);
});

function renderHarness() {
  const nodes=new Map();
  function node(id){if(!nodes.has(id))nodes.set(id,{textContent:'',hidden:false,innerHTML:'',style:{values:{},setProperty(key,value){this.values[key]=value;}},setAttribute(){},querySelector(){return{focus(){}};}});return nodes.get(id);}
  const requests=[];
  const sandbox={window:{},document:{getElementById:node},fetch(){return new Promise(resolve=>requests.push(resolve));}};
  vm.runInNewContext(fs.readFileSync(path.resolve(__dirname,'../../main/resources/static/js/pages/jlpt-result-insights.js'),'utf8'),sandbox);
  return {node,requests,render:sandbox.window.JlptResultInsights.render};
}
const flush=()=>new Promise(resolve=>setImmediate(resolve));
test('answer chart partitions every question exactly once, including empty and skipped attempts',()=>{
  const fixtures=[[],[{answered:true,correct:true}],[{answered:true,correct:false}],[{answered:false,correct:true}],[{answered:true,correct:true},{answered:true,correct:false},{answered:false}],Array.from({length:101},(_,i)=>({answered:true,correct:i<100}))];
  for(const rows of fixtures){
    const s=answerStats(rows);
    assert.equal(s.correct+s.wrong+s.unanswered,rows.length);
    assert.ok(Number.isFinite(s.correctEnd)&&Number.isFinite(s.answeredEnd));
    assert.ok(s.correctEnd>=0&&s.correctEnd<=s.answeredEnd&&s.answeredEnd<=100);
  }
  const mixed=answerStats(fixtures[4]);
  assert.equal(mixed.correct,1);assert.equal(mixed.wrong,1);assert.equal(mixed.unanswered,1);
  assert.equal(mixed.correctEnd,100/3);assert.equal(mixed.answeredEnd,200/3);
  assert.equal(answerStats(fixtures[5]).correct,100);assert.equal(answerStats(fixtures[5]).wrong,1);
});
test('each type has a review label and priority ranks remain global across skills',()=>{
  const types=['A','B','C','D','E','F'].map((code,i)=>({code,section:i<2?'reading':'listening',nameVi:code,questionCount:10}));
  const accuracies=[0,.2,.4,.5,1,null];
  const rows=accuracies.flatMap((accuracy,i)=>Array.from({length:10},(_,n)=>({type:types[i].code,answered:accuracy!==null,correct:accuracy!==null&&n<accuracy*10})));
  const groups=summarize(rows,types);
  assert.deepEqual(Array.from(groups,g=>reviewStatus(g,groups).label),['Nên ôn trước','Nên ôn trước','Cần củng cố','Cần củng cố','Đang làm tốt','Chưa đánh giá']);
  assert.equal(reviewStatus(groups[2],groups).rank,3);
  assert.equal(reviewStatus({...groups[0],available:false},groups).label,'Chưa mở luyện');
});
function resultGroup(code,correct,answered){return {code,available:true,correct,answered,wrong:answered-correct,accuracy:answered?correct/answered:null};}

test('one and two answers receive red, orange or green labels from their correct counts',()=>{
  for(const answered of [1,2]){
    for(let correct=0;correct<=answered;correct++){
      const g=resultGroup('A',correct,answered),s=reviewStatus(g,[g]);
      assert.equal(s.label,correct===answered?'Đang làm tốt':correct===0?'Nên ôn trước':'Cần củng cố');
      assert.equal(s.tone,correct===answered?'good':correct===0?'priority':'review');
      assert.equal(recommendations([g]).length,correct===answered?0:1);
    }
  }
});

test('integer thresholds scale with answered count, without rounding percentages',()=>{
  for(const [answered,lastRed,firstGreen] of [[3,1,3],[4,1,3],[5,1,4],[6,2,5],[7,2,6],[8,2,6],[10,3,8],[12,4,9]]){
    for(let correct=0;correct<=answered;correct++){
      const g=resultGroup('A',correct,answered),s=reviewStatus(g,[g]);
      const tone=correct<=lastRed?'priority':correct>=firstGreen?'good':'review';
      assert.equal(s.tone,tone,`${correct}/${answered}`);
      assert.equal(recommendations([g]).length,tone==='good'?0:1);
    }
  }
});

test('review priority respects evidence before tiny-sample percentages',()=>{
  const tiny=resultGroup('TINY',0,1),weak=resultGroup('WEAK',1,6);
  assert.deepEqual(Array.from(recommendations([tiny,weak]),g=>g.code),['WEAK','TINY']);
  const short=resultGroup('SHORT',0,3),long=resultGroup('LONG',0,10);
  assert.deepEqual(Array.from(recommendations([short,long]),g=>g.code),['LONG','SHORT']);
  assert.equal(reviewStatus(weak,[tiny,weak]).rank,1);
  assert.equal(reviewStatus(tiny,[tiny,weak]).rank,2);
});
test('opens the weakest skill and lets learners inspect every type in another skill',async()=>{
  const h=renderHarness();
  const rows=[{type:'KANJI_READING',answered:true,correct:true},{type:'READING_SHORT',answered:true,correct:false},{type:'LISTENING_KEY_POINT',answered:true,correct:true}];
  h.render({level:'N4',title:'Đề luyện tập',rows});
  h.requests[0]({ok:true,json:async()=>({success:true,data:[...catalog,{code:'LISTENING_KEY_POINT',section:'listening',nameVi:'Nghe hiểu điểm chính',questionCount:10}]})});await flush();
  const host=h.node('jlptResultInsights');
  assert.equal(h.node('jlptResultCorrect').textContent,2);
  assert.equal(h.node('jlptResultWrong').textContent,1);
  assert.equal(h.node('jlptResultUnanswered').textContent,0);
  assert.equal(h.node('jlptResultRing').style.values['--jrd-answered-end'],'100%');
  assert.match(host.innerHTML,/data-review-section="reading" aria-pressed="true"/);
  assert.match(host.innerHTML,/section=reading&amp;type=READING_SHORT/);
  host.onclick({target:{closest(){return{dataset:{reviewSection:'listening'}};}}});
  assert.match(host.innerHTML,/data-review-section="listening" aria-pressed="true"/);
  assert.match(host.innerHTML,/section=listening&amp;type=LISTENING_KEY_POINT/);
  assert.match(host.innerHTML,/100%/);
  assert.doesNotMatch(host.innerHTML,/section=reading&amp;type=READING_SHORT/);
});
test('a late analysis response cannot replace the most recently shown result',async()=>{
  const h=renderHarness();
  h.render({level:'N3',title:'Cũ',rows:[{type:'KANJI_READING',answered:true,correct:false}]});
  h.render({level:'N4',title:'Mới',rows:[{type:'READING_SHORT',answered:true,correct:false}]});
  h.requests[1]({ok:true,json:async()=>({success:true,data:catalog})});await flush();
  h.requests[0]({ok:true,json:async()=>({success:true,data:catalog})});await flush();
  assert.match(h.node('jlptResultInsights').innerHTML,/level=N4/);
  assert.doesNotMatch(h.node('jlptResultInsights').innerHTML,/level=N3/);
});
