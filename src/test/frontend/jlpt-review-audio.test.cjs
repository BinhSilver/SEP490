const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),vm=require('node:vm');
const base=path.resolve(__dirname,'../../main/resources/static/js/pages'),sandbox={window:{}};
vm.runInNewContext(fs.readFileSync(path.join(base,'jlpt-review-audio.js'),'utf8'),sandbox);
const api=sandbox.window.JlptReviewAudio;
test('listening review prefers the exact clip and preserves its shared-file boundaries',()=>{
  const row={part:{code:'listening'},mondai:{audioUrl:'/audio/full.mp3'},question:{number:2,audioClip:{audioUrl:'/audio/cut.mp3',start:0,end:42}}};
  let html=api.html(row,10);assert.match(html,/src="\/audio\/cut.mp3"/);assert.match(html,/data-clip-start="0" data-clip-end="42"/);assert.match(html,/Audio câu 10/);
  row.question.audioClip={start:31.5,end:70};html=api.html(row,2);
  assert.match(html,/src="\/audio\/full.mp3"/);assert.match(html,/data-clip-start="31.5" data-clip-end="70"/);
  assert.doesNotMatch(html,/autoplay/);assert.match(html,/preload="none"/);
});
test('non-listening rows have no player and missing audio is never fabricated',()=>{
  assert.equal(api.html({part:{code:'vocabulary'},question:{}},1),'');
  assert.match(api.html({part:{code:'listening'},mondai:{},question:{number:1}},1),/chưa có audio/);
});
function player(start,end){return {dataset:{clipStart:String(start),clipEnd:end==null?'':String(end)},currentTime:0,pauses:0,listeners:{},pause(){this.pauses++;},addEventListener(k,f){this.listeners[k]=f;},closest(){return this.article;},article:{hidden:false}};}
test('players seek to the clip, stop at the end and pause other audio',()=>{
  const a=player(30,60),b=player(0,null),details={open:true};
  const host={querySelectorAll(){return[a,b];},closest(){return details;}};
  api.bind(host);a.listeners.loadedmetadata();assert.equal(a.currentTime,30);
  a.currentTime=61;a.listeners.play();assert.equal(a.currentTime,30);assert.equal(b.pauses,1);
  a.currentTime=15;a.listeners.seeking();assert.equal(a.currentTime,30);
  a.currentTime=65;a.listeners.timeupdate();assert.equal(a.currentTime,60);assert.equal(a.pauses,1);
  a.article.hidden=true;api.pauseHidden(host);assert.equal(a.pauses,2);
  details.open=false;details.ontoggle();assert.equal(a.pauses,3);assert.equal(b.pauses,2);
});
test('the same result renderer adds audio for both freshly submitted and history attempts',()=>{
  const source=fs.readFileSync(path.join(base,'jlpt-exam.js'),'utf8');
  const start=source.indexOf('  function renderResultReview(rows) {'),end=source.indexOf('\n  function applyReviewFilters()',start);
  for(const history of [false,true]){
    const node={innerHTML:'',querySelectorAll(){return[];}},filter={innerHTML:''};
    const part={id:1,code:'listening'},q={id:7,number:1,text:'問題',correctOption:1,audioClip:{audioUrl:'/audio/q7.mp3',start:0,end:35},options:[{number:1,text:'一'},{number:2,text:'二'}]};
    const row={part,mondai:{number:1},question:q};
    const context={window:{JlptReviewAudio:{...api,bind(){},pause(){}}},reviewMode:history,isPartPractice:false,exam:{parts:[part]},$:id=>id==='jlptResultReview'?node:filter,answers:{7:1},marked:{},sentenceOrders:{},esc:String,safeHtml:String,isQuestionCorrect:()=>true,isQuestionAnswered:()=>true,usesSentenceOrder:()=>false,displayQuestionHtml:()=>q.text,wrapperText:String,partShortName:()=> 'CHOUKAI',applyReviewFilters(){}};
    vm.runInNewContext(source.slice(start,end),context);context.renderResultReview([row]);
    assert.match(node.innerHTML,/data-review-audio/);assert.match(node.innerHTML,/src="\/audio\/q7.mp3"/);
  }
});
