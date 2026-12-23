const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const source=fs.readFileSync(path.resolve(__dirname,'../../main/resources/static/js/pages/jlpt-practice.js'),'utf8');
const furiganaSource=fs.readFileSync(path.resolve(__dirname,'../../main/resources/static/js/pages/jlpt-furigana.js'),'utf8');
const explanationSource=fs.readFileSync(path.resolve(__dirname,'../../main/resources/static/js/pages/jlpt-ai-explanation.js'),'utf8');
const flush=()=>new Promise(resolve=>setImmediate(resolve));
async function page(settings={}){
  const nodes=new Map(),scrolls=[],furiganaRequests=[],aiRequests=[],wrongRequests=[];let selected='1';
  function node(id){
    if(id==='practiceAudioPlayer')return null;
    if(!nodes.has(id)){const classes=new Set();nodes.set(id,{innerHTML:'',textContent:'',value:'',hidden:false,disabled:false,open:false,showModal(){this.open=true;},close(){this.open=false;},dataset:{},style:{setProperty(k,v){this[k]=v;}},focus(){},parentElement:{style:{setProperty(){}}},attributes:{},listeners:{},label:{textContent:''},querySelector(){return this.label;},querySelectorAll(){return[];},classList:{toggle(c,on){if(on)classes.add(c);else classes.delete(c);},contains(c){return classes.has(c);}},setAttribute(k,v){this.attributes[k]=v;},addEventListener(k,h){this.listeners[k]=h;}});}
    return nodes.get(id);
  }
  const types=[{code:'READ',section:'vocabulary',nameVi:'Cách đọc Kanji',questionCount:3}];
  const questions=[1,2,3].map(id=>({id,number:id,typeCode:'READ',typeName:'Cách đọc Kanji',section:'vocabulary',examCode:'N3_2024',text:'問題 '+id,correctOption:1,options:[{number:1,text:'正しい'},{number:2,text:'違う'}]}));
  if(settings.questionHtml)questions[0].html=settings.questionHtml;
  const filters=['all','unanswered','marked'].map(type=>({dataset:{practiceFilter:type},attributes:{},setAttribute(k,v){this.attributes[k]=v;}}));
  node('practicePaletteFilters').querySelectorAll=()=>filters;
  node('practiceChoices').querySelectorAll=()=>[node('option0'),node('option1')];
  let reviewHtml='',reviewRows=[];
  Object.defineProperty(node('practiceReviewQuestions'),'innerHTML',{get(){return reviewHtml;},set(html){reviewHtml=html;reviewRows=Array.from(html.matchAll(/<article[^>]*data-practice-review-id="([^"]+)" data-review-status="([^"]+)" data-review-marked="([^"]+)"/g),match=>{const button={disabled:false,dataset:{practiceReviewExplain:match[1]}},panel={hidden:true,textContent:''};return{hidden:false,dataset:{practiceReviewId:match[1],reviewStatus:match[2],reviewMarked:match[3]},button,panel,querySelector(selector){return selector==='[data-practice-review-explain]'?button:panel;}};});}});
  node('practiceReviewQuestions').querySelectorAll=selector=>selector==='[data-practice-review-id]'?reviewRows:[];
  const winListeners={};const win={scrollTo(p){scrolls.push(p);},addEventListener(k,h){winListeners[k]=h;},sessionStorage:settings.storage};
  vm.runInNewContext(fs.readFileSync(path.resolve(__dirname,'../../main/resources/static/js/components/practice-result-ui.js'),'utf8'),{window:win});
  const fetch=(url,options)=>{
    if(url==='/api/jlpt/furigana')return new Promise((resolve,reject)=>furiganaRequests.push({texts:JSON.parse(options.body).texts,resolve,reject}));
    if(url==='/api/jlpt/explanations')return new Promise((resolve,reject)=>aiRequests.push({payload:JSON.parse(options.body),resolve,reject}));
    if(url==='/api/jlpt/practice/wrong-vocabulary')wrongRequests.push(JSON.parse(options.body));
    return Promise.resolve({ok:true,json:async()=>({success:true,data:url.startsWith('/api/jlpt/practice/types')?types:questions})});
  };
  win.fetch=fetch;
  vm.runInNewContext(explanationSource,{window:win});
  vm.runInNewContext(furiganaSource,{window:win});
  vm.runInNewContext(source,{document:{getElementById:node,createElement(){return{innerHTML:'',content:{querySelectorAll(){return[];}}};},querySelector(s){if(s==='#practiceLimit input:checked')return{value:'20'};if(s.startsWith('#practiceLimit input[value='))return{checked:false};if(s==='input[name="practiceChoice"]:checked')return selected===null?null:{value:selected};throw Error(s);}},window:win,fetch,sessionStorage:settings.storage});
  await flush();if(!settings.noStart){node('practiceStart').listeners.click();await flush();}
  assert.equal(node('practiceRunner').hidden,false);
  scrolls.length=0;
  return{node,scrolls,filters,furiganaRequests,aiRequests,wrongRequests,toggleFurigana(){node('practiceFurigana').listeners.click();},async replyFurigana(index){const r=furiganaRequests[index];r.resolve({ok:true,json:async()=>({success:true,data:{html:r.texts.map(t=>'<ruby>'+t+'<rt>よみ</rt></ruby>')}})});await flush();},select(value){selected=value===null?null:String(value);if(value!==null)node('practiceChoices').listeners.change({target:{value:selected,matches(){return true;}}});},submit(){node('practiceSubmit').listeners.click();if(node('practiceSubmitDialog').open)node('practiceSubmitConfirm').listeners.click();},async replyAi(index,text){aiRequests[index].resolve({ok:true,json:async()=>({success:true,data:{explanation:text,aiGenerated:true}})});await flush();},filter(type){node('practicePaletteFilters').listeners.click({target:{closest(){return{dataset:{practiceFilter:type}};}}});},jump(index){node('practicePalette').listeners.click({target:{closest(){return{dataset:{practiceIndex:String(index)}};}}});}};
}
test('palette, next and previous keep one current question and scroll once to the top',async()=>{
  const p=await page();
  assert.equal(p.node('practiceAnswered').textContent,'0 / 3');
  assert.equal((p.node('practicePalette').innerHTML.match(/aria-current="true"/g)||[]).length,1);
  p.node('practiceNext').listeners.click();assert.equal(p.node('practiceProgress').textContent,'Câu 2 / 3');
  p.node('practicePrevious').listeners.click();assert.equal(p.node('practiceProgress').textContent,'Câu 1 / 3');
  p.jump(2);assert.equal(p.node('practiceProgress').textContent,'Câu 3 / 3');
  assert.equal(p.scrolls.length,3);
  p.scrolls.forEach(s=>assert.deepEqual(JSON.parse(JSON.stringify(s)),{top:0,left:0,behavior:'instant'}));
});
test('checked answers and score survive palette navigation without counting twice',async()=>{
  const p=await page();p.node('practiceCheck').listeners.click();
  assert.equal(p.node('practiceAnswered').textContent,'1 / 3');
  p.jump(1);p.jump(0);
  assert.match(p.node('practiceChoices').innerHTML,/value="1" checked/);
  assert.equal(p.node('practiceCheck').hidden,false);
  p.node('practiceCheck').listeners.click();
  p.jump(2);p.submit();
  assert.equal(p.node('practiceScore').textContent,'1 / 3');
});

test('result shows an inline review of correct, wrong and unanswered questions',async()=>{
  const p=await page();p.node('practiceCheck').listeners.click();
  p.jump(1);p.select(2);p.node('practiceCheck').listeners.click();
  p.jump(2);p.submit();
  assert.equal(p.node('practiceResultCorrect').textContent,1);
  assert.equal(p.node('practiceResultWrong').textContent,1);
  assert.equal(p.node('practiceResultUnanswered').textContent,1);
  assert.equal(p.node('practiceResultBadge').textContent,'Cần củng cố');
  assert.equal(p.node('practiceResultRing').attributes['aria-label'],'1 đúng, 1 sai, 1 bỏ qua hoặc chưa làm');
  assert.equal(p.node('practiceResult').hidden,false);assert.equal(p.node('practiceRunner').hidden,true);
  assert.equal(p.node('practiceReviewSection').open,true);
  const review=p.node('practiceReviewQuestions');
  assert.equal(review.querySelectorAll('[data-practice-review-id]').length,3);
  assert.match(review.innerHTML,/data-review-status="correct"/);
  assert.match(review.innerHTML,/data-review-status="wrong"/);
  assert.match(review.innerHTML,/data-review-status="unanswered"/);
  assert.match(review.innerHTML,/Đáp án đúng · Bạn chọn/);
  assert.equal(p.node('practiceReviewCount').textContent,'Hiển thị 3/3 câu');
  p.node('practiceReviewFilter').value='wrong';p.node('practiceReviewFilter').listeners.change();
  assert.equal(review.querySelectorAll('[data-practice-review-id]').filter(row=>!row.hidden).length,1);
  assert.equal(p.node('practiceReviewCount').textContent,'Hiển thị 1/3 câu');
  assert.equal(p.node('practiceScore').textContent,'1 / 3');
});

test('all, unanswered and marked tabs retain their state without changing the current question',async()=>{
  const p=await page();p.node('practiceCheck').listeners.click();
  p.node('practiceMark').listeners.click();
  assert.equal(p.node('practiceMark').attributes['aria-pressed'],'true');
  p.filter('unanswered');
  assert.doesNotMatch(p.node('practicePalette').innerHTML,/data-practice-index="0"/);
  assert.match(p.node('practicePalette').innerHTML,/data-practice-index="1"/);
  assert.equal(p.node('practiceProgress').textContent,'Câu 1 / 3');
  p.filter('marked');
  assert.match(p.node('practicePalette').innerHTML,/data-practice-index="0"/);
  assert.doesNotMatch(p.node('practicePalette').innerHTML,/data-practice-index="1"/);
  assert.match(p.node('practicePalette').innerHTML,/is-marked/);
  assert.equal(p.filters.filter(f=>f.attributes['aria-pressed']==='true').length,1);
  p.node('practiceMark').listeners.click();
  assert.match(p.node('practicePalette').innerHTML,/Chưa có câu đánh dấu/);
  p.filter('all');assert.equal((p.node('practicePalette').innerHTML.match(/data-practice-index=/g)||[]).length,3);
  assert.equal(p.scrolls.length,0,'marking and filtering do not move the page');
});

test('inline AI targets each submitted question and caches explanations without changing the score',async()=>{
  const p=await page();p.select(1);p.submit();
  const row=p.node('practiceReviewQuestions').querySelectorAll('[data-practice-review-id]')[1];
  const click=()=>p.node('practiceReviewQuestions').listeners.click({target:{closest(){return row.button;}}});
  click();
  assert.equal(p.aiRequests.length,1);
  assert.deepEqual(JSON.parse(JSON.stringify(p.aiRequests[0].payload)),{questionId:2,selectedChoice:null});
  assert.equal(row.button.disabled,true);
  click();assert.equal(p.aiRequests.length,1,'prevent duplicate requests');
  await p.replyAi(0,'Giải thích câu chưa làm');
  assert.equal(row.panel.textContent,'Giải thích câu chưa làm');assert.equal(row.panel.hidden,false);
  assert.equal(row.button.disabled,false);
  click();assert.equal(p.aiRequests.length,1,'reuse the cached explanation');
  assert.equal(p.node('practiceScore').textContent,'1 / 3');
  assert.equal(p.node('practiceResultUnanswered').textContent,2);
  assert.equal(p.node('practiceResult').hidden,false);assert.equal(p.node('practiceRunner').hidden,true);
});

test('inline AI errors are shown and can be retried',async()=>{
  const p=await page();p.submit();
  const row=p.node('practiceReviewQuestions').querySelectorAll('[data-practice-review-id]')[0];
  const click=()=>p.node('practiceReviewQuestions').listeners.click({target:{closest(){return row.button;}}});
  click();p.aiRequests[0].reject(new Error('Không kết nối được'));await flush();
  assert.equal(row.button.disabled,false);assert.match(row.button.innerHTML,/Thử lại/);
  assert.equal(row.panel.textContent,'Không kết nối được');
  click();assert.equal(p.aiRequests.length,2);await p.replyAi(1,'Đã tải lại');
  assert.equal(row.panel.textContent,'Đã tải lại');
});

test('inline review retains listening audio clips, passage and image',()=>{
  const q={id:75,section:'listening',text:'何をしますか。',imageUrl:'/images/question.png',passage:{ja:'会話'},mondaiAudioUrl:'/audio/full.mp3',audioClip:{audioUrl:'/audio/clip.mp3',start:12,end:40},correctOption:2,options:[{number:1,text:'一'},{number:2,text:'二'}]};
  const nodes={practiceReviewQuestions:{innerHTML:'',querySelectorAll(){return[];}},practiceReviewSection:{},practiceReviewFilter:{value:'all'}};
  const win={};vm.runInNewContext(fs.readFileSync(path.resolve(__dirname,'../../main/resources/static/js/pages/jlpt-review-audio.js'),'utf8'),{window:win});
  const sandbox={window:win,state:{questions:[q],answers:{75:{selected:1}},marked:{},section:'listening'},$:id=>nodes[id],hasAnswer:()=>true,isAudioOnlyQuestion:()=>false,usesSentenceOrder:()=>false,safeHtml:value=>value,esc:value=>String(value),highlightUsageTarget:(q,html)=>html,updateReviewExplanation(){},filterPracticeReview(){}};
  const start=source.indexOf('  function renderPracticeReview()'),end=source.indexOf('\n  function ',start+1);
  vm.runInNewContext(source.slice(start,end),sandbox);sandbox.renderPracticeReview();
  const html=nodes.practiceReviewQuestions.innerHTML;
  assert.match(html,/src="\/audio\/clip.mp3"/);assert.match(html,/data-clip-start="12" data-clip-end="40"/);
  assert.match(html,/会話/);assert.match(html,/src="\/images\/question.png"/);
  assert.match(html,/is-wrong/);assert.match(html,/is-correct/);
});

test('wrong answers highlight the correct option without the redundant answer text',async()=>{
  const p=await page();p.select(2);p.node('practiceCheck').listeners.click();
  assert.equal(p.node('practiceFeedback').textContent,'');
  assert.match(p.node('practiceChoices').innerHTML,/is-correct/);
  assert.match(p.node('practiceChoices').innerHTML,/is-wrong/);
});

test('selecting an answer saves it immediately and submission grades without revealing first',async()=>{
  const p=await page();p.select(2);
  assert.equal(p.node('practiceAnswered').textContent,'1 / 3');
  p.jump(1);p.select(1);p.jump(0);
  assert.match(p.node('practiceChoices').innerHTML,/value="2" checked/);
  assert.doesNotMatch(p.node('practiceChoices').innerHTML,/is-correct|is-wrong/);
  p.select(1);p.filter('unanswered');
  assert.doesNotMatch(p.node('practicePalette').innerHTML,/data-practice-index="0"|data-practice-index="1"/);
  p.node('practiceSubmit').listeners.click();
  assert.equal(p.node('practiceSubmitDialog').open,true);
  assert.match(p.node('practiceSubmitText').textContent,/2\/3.*1 câu chưa làm/);
  p.node('practiceSubmitCancel').listeners.click();
  assert.equal(p.node('practiceSubmitDialog').open,false);assert.equal(p.node('practiceRunner').hidden,false);
  p.node('practiceSubmitBottom').listeners.click();p.node('practiceSubmitConfirm').listeners.click();
  assert.equal(p.node('practiceScore').textContent,'2 / 3');
  assert.equal(p.node('practiceResultUnanswered').textContent,1);
  p.select(2);
  assert.equal(p.node('practiceScore').textContent,'2 / 3','submitted choices remain read-only');
});

test('wrong-vocabulary evidence is recorded once across reveal and submission',async()=>{
  const p=await page();p.select(2);p.node('practiceCheck').listeners.click();p.node('practiceCheck').listeners.click();p.submit();
  assert.equal(p.wrongRequests.length,1);assert.equal(p.wrongRequests[0].selectedOption,2);
});

test('revealing the correct order after submission cannot grade a previously blank question',()=>{
  const start=source.indexOf('  function renderSentenceOrder('),end=source.indexOf('\n  function isAudioOnlyQuestion',start);
  let handlers;
  const answer={checked:false,correct:false,orderState:{order:[null,null,null,null],checked:false}},state={finished:true,answers:{}};
  const context={state,$(){return{};},JlptSentenceOrder:{render(host,q,order,options){handlers=options;},check(){throw Error('Submitted answers must not be regraded by a display toggle');}},renderQuestion(){}};
  vm.runInNewContext(source.slice(start,end),context);context.renderSentenceOrder({id:1},answer);
  answer.orderState.showCorrect=true;handlers.change();
  assert.equal(answer.checked,false);assert.equal(answer.correct,false);
});

test('AI is available directly, caches results and cannot overwrite a changed selection',async()=>{
  const p=await page();p.select(null);p.node('practiceExplain').listeners.click();
  assert.equal(p.aiRequests.length,1);assert.equal(p.aiRequests[0].payload.selectedChoice,null);
  assert.equal(p.node('practiceAnswered').textContent,'0 / 3');
  p.node('practiceExplain').listeners.click();assert.equal(p.aiRequests.length,1);
  await p.replyAi(0,'Giải thích chung');p.node('practiceExplain').listeners.click();assert.equal(p.aiRequests.length,1);
  p.select(2);assert.equal(p.node('practiceExplanation').hidden,true);
  p.node('practiceExplain').listeners.click();p.select(1);await p.replyAi(1,'Giải thích lựa chọn cũ');
  assert.equal(p.node('practiceExplanation').hidden,true);assert.equal(p.node('practiceExplain').disabled,false);
});

test('late AI replies stay attached to their question while another request is loading',async()=>{
  const p=await page();p.select(1);p.node('practiceExplain').listeners.click();p.jump(1);p.select(2);p.node('practiceExplain').listeners.click();
  await p.replyAi(0,'Câu thứ nhất');assert.equal(p.node('practiceExplain').disabled,true);
  assert.equal(p.node('practiceExplanationText').textContent,'');
  await p.replyAi(1,'Câu thứ hai');assert.equal(p.node('practiceExplanationText').textContent,'Câu thứ hai');
  p.jump(0);assert.equal(p.node('practiceExplanationText').textContent,'Câu thứ nhất');
});

test('Furigana generates readings, restores the original text and reuses its cache',async()=>{
  const p=await page();p.toggleFurigana();
  assert.equal(p.node('practiceFurigana').attributes['aria-pressed'],'true');
  assert.equal(p.furiganaRequests.length,1);
  assert.deepEqual(p.furiganaRequests[0].texts,['問題 1','正しい','違う']);
  await p.replyFurigana(0);
  assert.match(p.node('practicePrompt').innerHTML,/<rt>よみ<\/rt>/);
  assert.match(p.node('option0').innerHTML,/<ruby>/);
  p.toggleFurigana();assert.equal(p.node('practicePrompt').innerHTML,'問題 1');
  assert.equal(p.node('option0').innerHTML,'正しい');
  p.toggleFurigana();assert.equal(p.furiganaRequests.length,1);
  assert.match(p.node('practicePrompt').innerHTML,/<ruby>/);
});

test('late Furigana replies cannot overwrite another question or reenable the toggle',async()=>{
  const p=await page();p.toggleFurigana();p.jump(1);
  assert.equal(p.furiganaRequests.length,2);
  await p.replyFurigana(0);assert.equal(p.node('practicePrompt').innerHTML,'問題 2');
  p.toggleFurigana();await p.replyFurigana(1);
  assert.equal(p.node('practicePrompt').innerHTML,'問題 2');
  assert.equal(p.node('practiceFurigana').attributes['aria-pressed'],'false');
});

test('a failed Furigana request gives feedback and can be retried',async()=>{
  const p=await page();p.toggleFurigana();p.furiganaRequests[0].reject(new Error('offline'));await flush();
  assert.match(p.node('practiceFuriganaStatus').textContent,/Chưa tải được/);
  p.toggleFurigana();p.toggleFurigana();assert.equal(p.furiganaRequests.length,2);
  await p.replyFurigana(1);assert.equal(p.node('practiceFuriganaStatus').textContent,'');
});

test('Furigana preserves markup and hides saved and generated readings for underlined words',async()=>{
  const original='<table class="reading"><tr><td title="x > y">予定&nbsp;<u>変更</u>と<u><ruby>確認<rp>(</rp><rt>かくにん</rt><rp>)</rp></ruby></u></td></tr></table><img src="/images/example.png"><ruby>漢字<rt>かんじ</rt></ruby>';
  const p=await page({questionHtml:original});p.toggleFurigana();
  assert.deepEqual(p.furiganaRequests[0].texts,['予定','正しい','違う']);
  await p.replyFurigana(0);
  assert.match(p.node('practicePrompt').innerHTML,/<table class="reading"><tr><td title="x > y">/);
  assert.match(p.node('practicePrompt').innerHTML,/<ruby>予定<rt>よみ<\/rt><\/ruby>&nbsp;<u>変更<\/u>と<u>確認<\/u>/);
  assert.match(p.node('practicePrompt').innerHTML,/<img src="\/images\/example.png">/);
  assert.match(p.node('practicePrompt').innerHTML,/<ruby>漢字<rt>かんじ<\/rt><\/ruby>/);
  p.toggleFurigana();assert.equal(p.node('practicePrompt').innerHTML,original);
});

test('a reload reopens the running set at the same question with its answers and furigana',async()=>{
  const data=new Map(),storage={getItem:k=>data.has(k)?data.get(k):null,setItem:(k,v)=>data.set(k,String(v)),removeItem:k=>data.delete(k)};
  const p=await page({storage});p.select(2);p.node('practiceMark').listeners.click();p.jump(1);p.toggleFurigana();
  assert.equal(data.has('jlpt-type-practice-session'),true);
  const r=await page({storage,noStart:true});
  assert.equal(r.node('practiceSetup').hidden,true);
  assert.equal(r.node('practiceProgress').textContent,'Câu 2 / 3');
  assert.equal(r.node('practiceRunner').classList.contains('is-furigana-on'),true);
  r.jump(0);assert.match(r.node('practiceChoices').innerHTML,/value="2" checked/);
  assert.equal(data.has('jlpt-type-practice-session'),true);
});

test('a corrupt saved set is ignored and the setup screen stays',async()=>{
  const data=new Map([['jlpt-type-practice-session','{oops']]),storage={getItem:k=>data.get(k)??null,setItem:(k,v)=>data.set(k,v),removeItem:k=>data.delete(k)};
  const p=await page({storage});
  assert.equal(p.node('practiceProgress').textContent,'Câu 1 / 3');
});