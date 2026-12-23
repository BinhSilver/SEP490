(function(){'use strict';
  var levels=['N5','N4','N3','N2','N1'];
  var sectionLabels={vocabulary:'Từ vựng',grammar:'Ngữ pháp',reading:'Đọc hiểu',listening:'Nghe hiểu'};
  var state={level:'N3',section:null,type:null,types:[],questions:[],index:0,answers:{},marked:{},paletteFilter:'all',score:0,finished:false,wrongRecorded:{},aiPending:{}};
  var resultPreset=null;
  if(typeof URLSearchParams!=='undefined'&&window.location){
    var presetParams=new URLSearchParams(window.location.search);
    if(levels.includes(presetParams.get('level')))state.level=presetParams.get('level');
    if(presetParams.get('type'))resultPreset={level:state.level,section:presetParams.get('section'),type:presetParams.get('type')};
  }
  // The running set survives F5 in this tab. The question API returns a random set, so the set itself is stored.
  var SESSION_KEY='jlpt-type-practice-session';
  function plainObject(value){return value&&typeof value==='object'&&!Array.isArray(value)?value:{};}
  function readSession(){
    try{
      var saved=JSON.parse(window.sessionStorage.getItem(SESSION_KEY)||'null');
      return saved&&saved.v===1&&saved.run&&levels.includes(saved.run.level)&&saved.run.type&&Array.isArray(saved.questions)&&saved.questions.length?saved:null;
    }catch(error){return null;}
  }
  function saveSession(){
    if(!state.run||!state.questions.length)return;
    try{
      window.sessionStorage.setItem(SESSION_KEY,JSON.stringify({v:1,run:state.run,questions:state.questions,index:state.index,answers:state.answers,marked:state.marked,
        paletteFilter:state.paletteFilter,finished:state.finished,wrongRecorded:state.wrongRecorded,furigana:furiganaEnabled()}));
    }catch(error){/* Private mode or full storage: the set is simply not kept across reloads. */}
  }
  function clearSession(){state.run=null;try{window.sessionStorage.removeItem(SESSION_KEY);}catch(error){/* Nothing stored. */}}
  // A link to another type (e.g. "Luyện lại" on a result page) wins over the set stored in this tab.
  function sessionMatchesUrl(run){
    if(typeof URLSearchParams==='undefined'||!window.location)return true;
    var params=new URLSearchParams(window.location.search),level=params.get('level'),section=params.get('section'),type=params.get('type');
    return (!level||level===run.level)&&(!type||type===run.type&&(!section||section===run.section));
  }
  function rememberSetInUrl(run){
    if(!window.history||typeof window.history.replaceState!=='function'||typeof URLSearchParams==='undefined'||!window.location)return;
    var params=new URLSearchParams(window.location.search);
    params.set('level',run.level);params.set('section',run.section);params.set('type',run.type);
    try{window.history.replaceState(window.history.state,'',window.location.pathname+'?'+params.toString());}catch(error){/* The URL just keeps its old preset. */}
  }
  function restoreSession(){
    var saved=readSession();
    if(!saved)return false;
    if(!sessionMatchesUrl(saved.run)){clearSession();return false;}
    var run=saved.run;
    state.run=run;state.level=run.level;state.section=run.section;state.type=run.type;
    // Keeps the setup choices on the stored type once the catalog arrives.
    resultPreset={level:run.level,section:run.section,type:run.type};
    var limit=document.querySelector('#practiceLimit input[value="'+Number(run.limit)+'"]');if(limit)limit.checked=true;
    state.questions=saved.questions;
    state.index=Math.min(Math.max(0,Math.floor(Number(saved.index))||0),saved.questions.length-1);
    state.answers=plainObject(saved.answers);state.marked=plainObject(saved.marked);state.wrongRecorded=plainObject(saved.wrongRecorded);
    state.paletteFilter=['all','unanswered','marked'].includes(saved.paletteFilter)?saved.paletteFilter:'all';
    state.finished=!!saved.finished;state.score=0;state.aiPending={};
    $('practiceSetup').hidden=true;
    if(state.finished){finish();return true;}
    $('practiceResult').hidden=true;$('practiceRunner').hidden=false;
    renderQuestion();
    if(saved.furigana)setFurigana(true);
    return true;
  }
  var furigana=window.JlptFurigana.create(function(texts){
    return fetchData('/api/jlpt/furigana',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({texts:texts})});
  });
  function furiganaEnabled(){return $('practiceRunner').classList.contains('is-furigana-on');}
  function furiganaHtml(value){return furiganaEnabled()?furigana.html(value):value;}
  function furiganaTargets(q){
    var targets=[];
    function add(element,source,render){if(element&&source)targets.push({element:element,source:source,render:render});}
    add($('practiceInstruction'),q.instructionHtml);
    if(q.passage&&!$('practicePassage').hidden)add($('practicePassage'),q.passage.html||esc(q.passage.ja||''));
    add($('practicePrompt'),q.html||esc(q.text||''));
    if(!usesSentenceOrder(q))$('practiceChoices').querySelectorAll('.jlpt-practice-choice > span').forEach(function(element,index){
      var option=q.options[index];add(element,highlightUsageTarget(q,safeHtml(option.html||esc(option.text||''))));
    });
    $('practiceAudio').querySelectorAll('.jlpt-practice-segment__text p').forEach(function(element){
      add(element,element.dataset.ja,function(html){var translation=$('practiceTranslationToggle');return transcriptBilingualHtml(html,element.dataset.vi,!!translation&&translation.getAttribute('aria-pressed')==='true');});
    });
    return targets;
  }
  function applyPracticeFurigana(){
    var q=current();if(!q)return;
    var targets=furiganaTargets(q),status=$('practiceFuriganaStatus'),enabled=furiganaEnabled();
    function paint(){targets.forEach(function(target){var html=enabled?furiganaHtml(target.source):target.source;target.element.innerHTML=target.render?target.render(html):safeHtml(html);});if(usesSentenceOrder(q))renderSentenceOrder(q,state.answers[q.id]||{});}
    paint();status.textContent='';if(!enabled)return;
    var sources=targets.map(function(t){return t.source;});
    if(usesSentenceOrder(q))(q.options||[]).forEach(function(option){sources.push(option.html||esc(option.text||''));});
    var request=furigana.load(sources);
    if(!request)return;
    status.textContent='Đang tải cách đọc…';
    request.then(function(){if(current()===q&&furiganaEnabled()){paint();status.textContent='';}}).catch(function(){if(current()===q&&furiganaEnabled())status.textContent='Chưa tải được Furigana. Hãy tắt rồi bật lại để thử.';});
  }
  function $(id){return document.getElementById(id);}
  function esc(value){return String(value==null?'':value).replace(/[&<>"']/g,function(c){return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c];});}
  function safeHtml(value){var template=document.createElement('template');template.innerHTML=String(value||'');template.content.querySelectorAll('script,style,iframe,object,embed').forEach(function(node){node.remove();});template.content.querySelectorAll('*').forEach(function(node){Array.from(node.attributes).forEach(function(attribute){if(/^on/i.test(attribute.name)||/^javascript:/i.test(attribute.value))node.removeAttribute(attribute.name);});});return template.innerHTML;}
  function transcriptWithoutSpeaker(value) {
    return String(value || '').replace(/^\s*(?:narrator|man|woman|người dẫn|nam|nữ|ナレーター|男|女)\s*\d*\s*[:：]\s*/i, '');
  }

  function transcriptTextHtml(value) {
    return String(value || '').split(/\r?\n/).map(function (line) {
      return safeHtml(transcriptWithoutSpeaker(line));
    }).join('<br>');
  }

  function transcriptTurns(value){var speaker=/^\s*(?:narrator|man|woman|người dẫn|nam|nữ|ナレーター|男|女)\s*\d*\s*[:：]/i;return String(value||'').split(/\r?\n/).reduce(function(turns,line){var clean=line.trim();if(!clean)return turns;if(!turns.length||speaker.test(clean))turns.push(clean);else turns[turns.length-1]+=' '+clean;return turns;},[]);}
  function transcriptBilingualHtml(japanese,vietnamese,showTranslation){japanese=furiganaHtml(japanese);if(!showTranslation||!String(vietnamese||'').trim())return transcriptTextHtml(japanese);var ja=transcriptTurns(japanese),vi=transcriptTurns(vietnamese),rows=[];for(var index=0;index<Math.max(ja.length,vi.length);index++)rows.push('<span class="jlpt-practice-transcript-line">'+(ja[index]?transcriptTextHtml(ja[index]):'')+(vi[index]?'<small lang="vi">'+esc(transcriptWithoutSpeaker(vi[index]))+'</small>':'')+'</span>');return rows.join('');}
  function usageTarget(question){
    if(String(question.typeCode||'').toUpperCase()!=='USAGE')return '';
    var box=document.createElement('div');box.innerHTML=safeHtml(question.html||question.text||'');
    box.querySelectorAll('rt, rp').forEach(function(reading){reading.remove();});
    return box.textContent.replace(/^\s*\d+\s*[.)．。]\s*/,'').trim();
  }
  function highlightUsageTarget(question,html){var word=usageTarget(question);if(!word||word.length<2)return html;var escaped=word.replace(/[.*+?^${}()|[\]\\]/g,'\\$&'),pattern=word.endsWith('する')?new RegExp(escaped.slice(0,-2)+'(?:する|した|して|しない|します|された|される)'):word.endsWith('る')?new RegExp(escaped.slice(0,-1)+'(?:る|った|って|らない|られ|り|れ|ろ|ります|れば)'):new RegExp(escaped),box=document.createElement('div');box.innerHTML=html;var walker=document.createTreeWalker(box,NodeFilter.SHOW_TEXT),node;while(node=walker.nextNode()){if(node.parentElement&&node.parentElement.closest('u, rt, rp'))continue;var match=node.nodeValue.match(pattern);if(!match)continue;var fragment=document.createDocumentFragment(),term=document.createElement('u');fragment.append(document.createTextNode(node.nodeValue.slice(0,match.index)));term.className='jlpt-usage-term';term.textContent=match[0];fragment.append(term,document.createTextNode(node.nodeValue.slice(match.index+match[0].length)));node.replaceWith(fragment);break;}return box.innerHTML;}
  function fetchData(url,options){return fetch(url,options).then(function(response){return response.json().then(function(body){if(!response.ok||body.success===false)throw new Error(body.message||'Không tải được dữ liệu.');return body.data;});});}
  function updateSummary(){var type=state.types.find(function(t){return t.code===state.type&&t.section===state.section;});$('practiceSummaryLevel').textContent=state.level;$('practiceSummaryType').textContent=type?type.nameVi:'Chọn dạng câu hỏi';$('practiceSummaryCount').textContent=document.querySelector('#practiceLimit input:checked').value+' câu';}
  function pauseAudio(){var player=$('practiceAudioPlayer');if(player)player.pause();if(window.JlptReviewAudio)window.JlptReviewAudio.pause($('practiceReviewQuestions'));}
  function setFurigana(enabled){$('practiceRunner').classList.toggle('is-furigana-on',enabled);var button=$('practiceFurigana');button.classList.toggle('is-active',enabled);button.setAttribute('aria-pressed',String(enabled));button.setAttribute('aria-label',enabled?'Tắt Furigana':'Bật Furigana');if(state.questions.length&&!state.starting){applyPracticeFurigana();saveSession();}}
  function renderLevels(){$('practiceLevels').innerHTML=levels.map(function(level){return '<button type="button" data-level="'+level+'" aria-pressed="'+(level===state.level)+'" class="'+(level===state.level?'is-active':'')+'">'+level+'</button>';}).join('');}
  function availableSections(){return Object.keys(sectionLabels).filter(function(section){return state.types.some(function(type){return type.section===section;});});}
  function renderSections(){var sections=availableSections();if(!sections.includes(state.section))state.section=sections[0]||null;$('practiceSections').innerHTML=sections.map(function(section){return '<button type="button" data-section="'+section+'" aria-pressed="'+(section===state.section)+'" class="'+(section===state.section?'is-active':'')+'">'+'<i class="jp-skill-icon fa-solid fa-'+({vocabulary:'book-open',grammar:'puzzle-piece',reading:'file-lines',listening:'headphones'}[section])+'" aria-hidden="true"></i>'+sectionLabels[section]+'</button>';}).join('');renderTypes();}
  function renderTypes(){var visible=state.types.filter(function(type){return type.section===state.section;});if(!visible.some(function(type){return type.code===state.type;}))state.type=visible.length?visible[0].code:null;$('practiceTypes').innerHTML=visible.map(function(type){return '<button type="button" class="jlpt-practice-type '+(type.code===state.type?'is-active':'')+'" data-type="'+esc(type.code)+'" aria-pressed="'+(type.code===state.type)+'"><strong>'+esc(type.nameVi)+'</strong><small>'+(type.nameJa?esc(type.nameJa):esc(type.code))+'</small></button>';}).join('')||'<p>Chưa có dạng câu hỏi cho nhóm này.</p>';$('practiceTypeCount').textContent=visible.length?visible.length+' dạng':'';$('practiceStart').disabled=!state.type;updateSummary();}
  // Metadata is shared within this page, including requests already being prefetched.
  var typeCatalogs=Object.create(null),typeRequests=Object.create(null),typeLoadVersion=0;
  function hasTypeCatalog(level){return Object.prototype.hasOwnProperty.call(typeCatalogs,level);}
  function requestTypes(level){
    if(hasTypeCatalog(level))return Promise.resolve(typeCatalogs[level]);
    if(typeRequests[level])return typeRequests[level];
    typeRequests[level]=fetchData('/api/jlpt/practice/types?level='+level).then(function(types){
      if(!Array.isArray(types))throw new Error('Không tải được danh sách dạng câu hỏi. Hãy chọn lại cấp độ để thử.');
      typeCatalogs[level]=types;
      return types;
    }).finally(function(){delete typeRequests[level];});
    return typeRequests[level];
  }
  function setTypesBusy(busy){
    state.typesLoading=busy;
    $('practiceTypes').setAttribute('aria-busy',String(busy));
    $('practiceSections').inert=busy;
    $('practiceTypes').inert=busy;
    $('practiceStart').disabled=busy||!state.type;
  }
  function applyTypes(level,types){
    state.types=types;
    state.typesLevel=level;
    var preset=resultPreset&&resultPreset.level===level?resultPreset:null;
    if(preset){
      resultPreset=null;
      var selected=types.find(function(type){return type.code===preset.type&&type.section===preset.section&&Number(type.questionCount)>0;});
      if(selected){state.section=selected.section;state.type=selected.code;}
      var presetNotice=$('practicePresetNotice');
      if(presetNotice){presetNotice.hidden=!!selected;presetNotice.textContent=selected?'':'Dạng được đề xuất hiện không có trong danh sách luyện của bạn. Hãy chọn một dạng khác bên dưới.';}
    }
    setTypesBusy(false);
    renderSections();
  }
  function loadTypes(){
    var requestedLevel=state.level,version=++typeLoadVersion;
    $('practiceSetupNotice').hidden=true;
    if(hasTypeCatalog(requestedLevel)){applyTypes(requestedLevel,typeCatalogs[requestedLevel]);return;}
    setTypesBusy(true);
    // Only the initial visit needs placeholders; level changes keep the rendered choices stable.
    if(!state.typesLevel){
      $('practiceTypeCount').textContent='';
      $('practiceSections').innerHTML='<span class="jp-skill-placeholder" aria-hidden="true"></span>'.repeat(4);
      $('practiceTypes').innerHTML='<div class="jp-type-placeholder" aria-hidden="true"><i></i><i></i></div>'.repeat(4);
    }
    requestTypes(requestedLevel).then(function(types){
      if(version!==typeLoadVersion)return;
      applyTypes(requestedLevel,types);
    }).catch(function(error){
      if(version!==typeLoadVersion)return;
      // Restore the level matching the still-visible choices if the new request fails.
      if(state.typesLevel){state.level=state.typesLevel;renderLevels();updateSummary();}
      else{$('practiceSections').innerHTML='';$('practiceTypes').innerHTML='';}
      setTypesBusy(false);
      showNotice(error.message);
    });
  }
  function prefetchTypes(){levels.forEach(function(level){requestTypes(level).catch(function(){});});}
  function showNotice(message){$('practiceSetupNotice').textContent=message;$('practiceSetupNotice').hidden=false;}
  function start(){if(!state.type||state.starting||state.typesLoading)return;state.starting=true;$('practiceSetup').inert=true;$('practiceRetry').disabled=true;$('practiceSetupNotice').hidden=true;$('practiceStart').disabled=true;$('practiceStart').textContent='Đang tạo bộ câu…';var limit=document.querySelector('#practiceLimit input:checked').value,selectedType=state.types.find(function(type){return type.code===state.type&&type.section===state.section;});var run={level:state.level,section:state.section,type:state.type,limit:Number(limit),typeName:selectedType?selectedType.nameVi:''};var url='/api/jlpt/practice/questions?level='+run.level+'&section='+run.section+'&type='+encodeURIComponent(run.type)+'&limit='+limit;fetchData(url).then(function(questions){if(!questions||!questions.length)throw new Error('Không tìm thấy câu hỏi phù hợp.');pauseAudio();$('practiceAudio').innerHTML='';delete $('practiceAudio').dataset.audioKey;state.run=run;rememberSetInUrl(run);state.questions=questions;state.index=0;state.answers={};state.marked={};state.paletteFilter='all';state.score=0;state.finished=false;state.wrongRecorded={};state.aiPending={};setFurigana(false);$('practiceSetup').hidden=true;$('practiceResult').hidden=true;$('practiceRunner').hidden=false;renderQuestion();window.scrollTo({top:0,behavior:'smooth'});}).catch(function(error){leaveRunner();showNotice(error.message);}).finally(function(){state.starting=false;$('practiceSetup').inert=false;$('practiceRetry').disabled=false;$('practiceStart').disabled=!state.type;$('practiceStart').innerHTML='Bắt đầu luyện →';});}
  function current(){return state.questions[state.index];}
  function questionTranscript(question){var clip=question.audioClip;if(clip&&clip.transcript&&clip.transcript.length)return clip.transcript;return question.transcript||[];}
  function renderAudio(question) {
    var box=$('practiceAudio'),clip=question.audioClip,url=clip&&clip.audioUrl||question.mondaiAudioUrl;
    if(!url){box.hidden=true;box.innerHTML='';delete box.dataset.audioKey;return;}
    var transcript=questionTranscript(question),aligned=!!clip&&clip.transcriptAligned!==false;
    var start=clip?Number(clip.start)||0:0,end=clip&&clip.end!=null?Number(clip.end):null;
    var duration=end!=null&&end>start?end-start:null;
    var key=JSON.stringify([question.id,url,start,end,transcript,aligned]);
    if(box.dataset.audioKey===key&&box.querySelector('audio'))return;
    pauseAudio();box.dataset.audioKey=key;box.hidden=false;
    var hasTranslation=transcript.some(function(s){return !!String(s.vi||'').trim();});
    function symbol(name){var paths={play_arrow:'<path d="m8 5 11 7-11 7Z"/>',pause:'<path d="M8 5v14M16 5v14"/>',article:'<rect x="4" y="3" width="16" height="18" rx="2"/><path d="M8 8h8M8 12h8M8 16h5"/>',translate:'<path d="M3 5h12M9 3v2M5 5c1 5 4 8 8 10M13 5c-1 5-4 8-9 11M13 21l4-10 4 10M15 17h4"/>'};return '<svg class="jp-audio-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">'+paths[name]+'</svg>';}
    box.innerHTML='<div class="jlpt-practice-audio__bar"><audio id="practiceAudioPlayer" preload="metadata" src="'+esc(url)+'"></audio>'+
      '<button class="jlpt-practice-audio__play" type="button" id="practiceAudioPlay" aria-label="Phát đoạn nghe">'+symbol('play_arrow')+'</button>'+
      '<input id="practiceAudioRange" type="range" min="0" max="'+(duration||0)+'" step="0.1" value="0" aria-label="Tiến trình đoạn nghe">'+
      '<time id="practiceAudioTime">00:00 / '+(duration==null?'--:--':formatTime(duration))+'</time>'+
      (transcript.length?'<button type="button" id="practiceTranscriptToggle" aria-expanded="false" aria-controls="practiceTranscript">'+symbol('article')+'<span>Script</span></button>':'')+
      (hasTranslation?'<button type="button" id="practiceTranslationToggle" aria-pressed="false" aria-controls="practiceTranscript">'+symbol('translate')+'<span>Dịch</span></button>':'')+'</div>'+
      (transcript.length?'<div id="practiceTranscript" class="jlpt-practice-transcript" hidden>'+transcript.map(function(segment,index){
        var time=Number(segment.start),timed=aligned&&Number.isFinite(time);
        return '<div class="jlpt-practice-segment'+(timed?'':' jlpt-practice-segment--plain')+'"'+(timed?' data-time="'+time+'"':'')+'>'+
          (timed?'<button type="button" class="jlpt-practice-segment__time" data-segment="'+index+'" aria-label="Nghe từ '+formatTime(Math.max(0,time-start))+'">'+formatTime(Math.max(0,time-start))+'</button>':'')+
          '<div class="jlpt-practice-segment__text"><p lang="ja" data-ja="'+esc(segment.ja||'')+'" data-vi="'+esc(segment.vi||'')+'">'+transcriptBilingualHtml(segment.ja||'',segment.vi||'',false)+'</p></div></div>';
      }).join('')+'</div>':'');
    var player=$('practiceAudioPlayer'),range=$('practiceAudioRange'),timeLabel=$('practiceAudioTime'),play=$('practiceAudioPlay');
    var panel=$('practiceTranscript'),scriptButton=$('practiceTranscriptToggle'),translationButton=$('practiceTranslationToggle');
    var translationOpen=false;
    function update(){
      var total=duration==null&&Number.isFinite(player.duration)?Math.max(0,player.duration-start):duration;
      var elapsed=Math.max(0,player.currentTime-start);
      if(total!=null){range.max=String(total);range.value=String(Math.min(elapsed,total));timeLabel.textContent=formatTime(Math.min(elapsed,total))+' / '+formatTime(total);}
      if(panel&&aligned)Array.from(panel.children).forEach(function(row,index){
        var from=Number(row.dataset.time),next=transcript[index+1],until=next?Number(next.start):(end==null?Infinity:end);
        row.classList.toggle('is-active',row.hasAttribute('data-time')&&player.currentTime>=from&&player.currentTime<until);
      });
    }
    function setScript(open){panel.hidden=!open;scriptButton.setAttribute('aria-expanded',String(open));scriptButton.lastElementChild.textContent=open?'Ẩn script':'Script';update();}
    function place(){if(player.currentTime<start||(end!=null&&player.currentTime>=end))player.currentTime=start;}
    player.addEventListener('loadedmetadata',function(){place();update();},{once:true});
    player.addEventListener('play',function(){place();play.innerHTML=symbol('pause');play.setAttribute('aria-label','Tạm dừng đoạn nghe');});
    player.addEventListener('pause',function(){play.innerHTML=symbol('play_arrow');play.setAttribute('aria-label','Phát đoạn nghe');});
    player.addEventListener('timeupdate',function(){if(end!=null&&player.currentTime>=end){player.pause();player.currentTime=end;}update();});
    play.addEventListener('click',function(){if(player.paused){place();player.play().catch(function(){timeLabel.textContent='Không tải được âm thanh';});}else player.pause();});
    range.addEventListener('input',function(){player.currentTime=start+Number(range.value);update();});
    if(scriptButton)scriptButton.addEventListener('click',function(){setScript(panel.hidden);});
    if(translationButton)translationButton.addEventListener('click',function(){
      translationOpen=!translationOpen;translationButton.setAttribute('aria-pressed',String(translationOpen));translationButton.lastElementChild.textContent=translationOpen?'Ẩn dịch':'Dịch';
      panel.querySelectorAll('.jlpt-practice-segment__text p').forEach(function(row){row.innerHTML=transcriptBilingualHtml(row.dataset.ja||'',row.dataset.vi||'',translationOpen);});setScript(true);
    });
    if(panel)panel.addEventListener('click',function(event){var button=event.target.closest('[data-segment]');if(!button)return;var target=Number(transcript[Number(button.dataset.segment)].start);player.currentTime=Math.max(start,end==null?target:Math.min(end,target));update();});
  }

  function formatTime(value){var seconds=Math.max(0,Math.floor(Number(value)||0));return String(Math.floor(seconds/60)).padStart(2,'0')+':'+String(seconds%60).padStart(2,'0');}
  function usesSentenceOrder(question){return window.JlptSentenceOrder&&JlptSentenceOrder.enabled(question);}
  function renderSentenceOrder(question,answer){
    var order=answer.orderState||(answer.orderState=JlptSentenceOrder.create());
    if(state.finished)order.checked=true;
    state.answers[question.id]=answer;
    JlptSentenceOrder.render($('practiceChoices'),question,order,{
      content:function(option){return safeHtml(furiganaHtml(option.html||esc(option.text||''))).replace(/^\s*\d+\s*[.)．。]\s*/,'');},
      change:function(){if(!state.finished){answer.checked=!!order.checked;answer.correct=order.checked&&!!JlptSentenceOrder.check(question,order).correct;answer.revealed=!!order.checked;}renderQuestion();}
    });
  }
  function isAudioOnlyQuestion(question){return ['LISTENING_GENERAL_OUTLINE','LISTENING_VERBAL_EXPRESSION','LISTENING_QUICK_RESPONSE'].includes(question.typeCode);}
  function hasAnswer(question){
    var answer=state.answers[question.id];if(!answer)return false;
    return usesSentenceOrder(question)?!!answer.orderState&&JlptSentenceOrder.complete(answer.orderState):(question.options||[]).some(function(option){return Number(option.number)===Number(answer.selected);});
  }
  function answeredCount(){return state.questions.filter(hasAnswer).length;}
  function recordWrong(question,answer){
    if(question.section!=='vocabulary'||!answer.checked||answer.correct||state.wrongRecorded[question.id])return;
    state.wrongRecorded[question.id]=true;
    fetchData('/api/jlpt/practice/wrong-vocabulary',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({questionId:question.id,selectedOption:answer.selected})}).catch(function(){});
  }
  function renderPracticePalette(){
    $('practiceAnswered').textContent=answeredCount()+' / '+state.questions.length;
    $('practicePaletteFilters').querySelectorAll('[data-practice-filter]').forEach(function(button){
      button.setAttribute('aria-pressed',String(button.dataset.practiceFilter===state.paletteFilter));
    });
    var buttons=state.questions.map(function(question,index){
      var answered=hasAnswer(question);
      var marked=!!state.marked[question.id];
      if(state.paletteFilter==='unanswered'&&answered||state.paletteFilter==='marked'&&!marked)return '';
      return '<button type="button" data-practice-index="'+index+'" class="'+(answered?'is-answered ':'')+(marked?'is-marked ':'')+(index===state.index?'is-current':'')+'"'+(index===state.index?' aria-current="true"':'')+' aria-label="Câu '+(index+1)+(answered?', đã trả lời':'')+(marked?', đã đánh dấu':'')+'">'+(index+1)+'</button>';
    }).join('');
    $('practicePalette').innerHTML=buttons||'<p class="jp-palette-empty">'+(state.paletteFilter==='marked'?'Chưa có câu đánh dấu.':'Đã làm hết các câu.')+'</p>';
    var marked=!!state.marked[current().id];
    $('practiceMark').setAttribute('aria-pressed',String(marked));
    $('practiceMark').querySelector('span').textContent=marked?'Bỏ đánh dấu':'Đánh dấu';
    saveSession();
  }
  function goToPracticeQuestion(index){
    if(!Number.isInteger(index)||index<0||index>=state.questions.length)return;
    state.index=index;renderQuestion();window.scrollTo({top:0,left:0,behavior:'instant'});
  }
  function renderQuestion(){
    var q=current(),answer=state.answers[q.id]||{},revealed=answer.revealed||state.finished;
    $('practiceProgress').textContent='Câu '+(state.index+1)+' / '+state.questions.length;
    $('practiceSource').textContent=q.examCode+' · Câu '+q.number;
    $('practiceClipBadge').hidden=!(q.audioClip&&q.audioClip.type==='INFERRED');
    $('practiceInstruction').innerHTML=safeHtml(q.instructionHtml||'');$('practiceInstruction').hidden=!q.instructionHtml;
    var passage=$('practicePassage');passage.hidden=!q.passage||isAudioOnlyQuestion(q);passage.innerHTML=!passage.hidden?safeHtml(q.passage.html||esc(q.passage.ja||'')):'';
    renderAudio(q);$('practicePrompt').innerHTML=safeHtml(q.html||esc(q.text||''));
    var image=$('practiceImage');image.hidden=!q.imageUrl;image.innerHTML=q.imageUrl?'<img src="'+esc(q.imageUrl)+'" alt="Hình câu hỏi" loading="lazy">':'';
    $('practiceChoices').innerHTML=(q.options||[]).map(function(option){
      var checked=Number(answer.selected)===Number(option.number),classes='jlpt-practice-choice';
      if(revealed&&Number(option.number)===Number(q.correctOption))classes+=' is-correct';
      if(revealed&&checked&&Number(option.number)!==Number(q.correctOption))classes+=' is-wrong';
      return '<label class="'+classes+'"><input type="radio" name="practiceChoice" value="'+option.number+'" '+(checked?'checked':'')+' '+(state.finished?'disabled':'')+'><b>'+option.number+'</b><span>'+highlightUsageTarget(q,safeHtml(option.html||esc(option.text||'')))+'</span></label>';
    }).join('');
    if(usesSentenceOrder(q))renderSentenceOrder(q,answer);
    $('practiceCheck').hidden=false;$('practiceCheck').setAttribute('aria-pressed',String(!!revealed));
    $('practiceFeedback').textContent=answer.checked&&usesSentenceOrder(q)?'Đúng '+JlptSentenceOrder.check(q,answer.orderState).matches.filter(Boolean).length+'/4 vị trí.':'';
    $('practiceExplain').hidden=false;$('practiceExplain').disabled=!!state.aiPending[q.id];
    $('practiceExplain').innerHTML='<span class="material-symbols-outlined" aria-hidden="true">'+(state.aiPending[q.id]?'progress_activity':'lightbulb')+'</span>'+(state.aiPending[q.id]?'Đang phân tích…':'Giải thích AI');
    $('practiceExplanation').hidden=!answer.explanation;$('practiceExplanationText').textContent=answer.explanation||'';
    $('practicePrevious').disabled=state.index===0;$('practiceNext').textContent='Câu tiếp';$('practiceNext').hidden=state.index===state.questions.length-1;
    $('practiceSubmit').textContent=$('practiceSubmitBottom').textContent=state.finished?'Xem kết quả':'Nộp bài luyện tập';
    renderPracticePalette();if(furiganaEnabled())applyPracticeFurigana();
    if(window.LearningReport){$('practiceReport').innerHTML=window.LearningReport.buttonHtml('practice-question',q.id,'Báo cáo câu hỏi');$('practiceAiReport').hidden=!(answer.explanation&&answer.aiGenerated);$('practiceAiReport').innerHTML=answer.explanation&&answer.aiGenerated?window.LearningReport.buttonHtml('practice-ai',q.id,'Báo cáo giải thích AI'):'';}
  }
  function check(){var q=current(),answer=state.answers[q.id]||(state.answers[q.id]={});
    if(usesSentenceOrder(q)){
      var order=answer.orderState||(answer.orderState=JlptSentenceOrder.create()),result=JlptSentenceOrder.check(q,order);
      if(result.error){$('practiceFeedback').textContent=result.error;return false;}
      order.checked=true;answer.selected=result.selectedStar;answer.checked=true;answer.correct=result.correct;state.answers[q.id]=answer;
    }else{
      var selected=document.querySelector('input[name="practiceChoice"]:checked');
      if(selected&&!state.finished)answer.selected=Number(selected.value);
      answer.checked=hasAnswer(q);answer.correct=answer.checked&&Number(answer.selected)===Number(q.correctOption);
    }
    answer.revealed=true;recordWrong(q,answer);renderQuestion();return true;
  }
  function explain(){
    var q=current();if(state.aiPending[q.id]||check()===false)return;
    var answer=state.answers[q.id],pending=state.aiPending;
    if(answer.explanation&&!answer.aiError){renderQuestion();return;}
    pending[q.id]=true;renderQuestion();
    function stillCurrent(){return state.aiPending===pending&&current().id===q.id&&!$('practiceRunner').hidden;}
    window.JlptAiExplanation.request({questionId:q.id,selectedChoice:hasAnswer(q)?answer.selected:null})
      .then(function(data){if(!data)return;answer.aiGenerated=data.aiGenerated;answer.aiError=!data.aiGenerated;answer.explanation=String(data.explanation||'').replace(/\*\*/g,'');})
      .catch(function(error){answer.aiGenerated=false;answer.aiError=true;answer.explanation=error.message;})
      .finally(function(){delete pending[q.id];if(stillCurrent())renderQuestion();else if(state.aiPending===pending&&state.finished)updateReviewExplanation(q.id);if(state.aiPending===pending)saveSession();});
  }
  function requestSubmit(){
    if(state.finished){finish();return;}
    var answered=answeredCount(),remaining=state.questions.length-answered;
    $('practiceSubmitText').textContent='Bạn đã trả lời '+answered+'/'+state.questions.length+' câu.'+(remaining?' Còn '+remaining+' câu chưa làm.':'')+' Nộp bài để xem kết quả?';
    if(!$('practiceSubmitDialog').open)$('practiceSubmitDialog').showModal();
  }
  function finish(){
    pauseAudio();
    state.questions.forEach(function(q){
      var answer=state.answers[q.id];if(!hasAnswer(q))return;
      if(usesSentenceOrder(q)){var result=JlptSentenceOrder.check(q,answer.orderState);if(result.error)return;answer.orderState.checked=true;answer.selected=result.selectedStar;answer.correct=result.correct;}
      else answer.correct=Number(answer.selected)===Number(q.correctOption);
      answer.checked=true;recordWrong(q,answer);
    });
    state.finished=true;saveSession();
    var run=state.run||{level:state.level,section:state.section,type:state.type};
    var checked=state.questions.filter(function(q){return hasAnswer(q)&&state.answers[q.id].checked;}).map(function(q){return state.answers[q.id];}),correct=checked.filter(function(a){return a.correct;}).length;
    var wrong=checked.length-correct,unanswered=state.questions.length-checked.length;
    var status=window.PracticeResultUI.status(correct,checked.length);
    $('practiceResultDetail').textContent=checked.length?'Đã trả lời '+checked.length+'/'+state.questions.length+' câu':'Bạn chưa trả lời câu nào.';
    $('practiceRunner').hidden=true;$('practiceResult').hidden=false;
    $('practiceScore').textContent=correct+' / '+state.questions.length;
    $('practiceResultCorrect').textContent=correct;$('practiceResultWrong').textContent=wrong;$('practiceResultUnanswered').textContent=unanswered;
    window.PracticeResultUI.ring($('practiceResultRing'),correct,wrong,unanswered);
    $('practiceResultBadge').textContent=status.label;$('practiceResultBadge').dataset.tone=status.tone;
    $('practiceResultContext').textContent=run.level+' · '+sectionLabels[run.section];
    var selectedType=state.types.find(function(type){return type.code===run.type&&type.section===run.section;});
    $('practiceResultType').textContent=selectedType?selectedType.nameVi:run.typeName||'Dạng vừa luyện';
    $('practiceResultText').textContent=unanswered?'Còn '+unanswered+' câu chưa làm. Xem lại đáp án hoặc luyện một bộ mới.':status.tone==='good'?'Bạn đã làm tốt dạng này. Thử bộ câu khác để giữ nhịp luyện nhé.':'Xem lại câu sai và phần giải thích, rồi luyện một bộ mới cùng dạng.';
    $('practiceResultMascot').src='/images/mascots/kitsu/'+(status.tone==='good'?'kitsu-celebrate-30-128.webp':'kitsu-encouraging.webp');
    renderPracticeReview();
    window.scrollTo({top:0,behavior:'smooth'});
    $('practiceResultTitle').focus({preventScroll:true});
  }
  function reviewOrderHtml(q,order){
    if(!Array.isArray(order))return 'Chưa xếp câu';
    return '<ol class="pr-review-order">'+order.map(function(number){var option=(q.options||[]).find(function(o){return Number(o.number)===Number(number);});return '<li>'+(option?safeHtml(option.html||esc(option.text||'')):'—')+'</li>';}).join('')+'</ol>';
  }
  function renderPracticeReview(){
    var host=$('practiceReviewQuestions');
    if(window.JlptReviewAudio)window.JlptReviewAudio.pause(host);
    host.innerHTML=state.questions.map(function(q,index){
      var answer=state.answers[q.id]||{},answered=hasAnswer(q),status=!answered?'unanswered':answer.correct?'correct':'wrong';
      var passage=q.passage&&!isAudioOnlyQuestion(q)?'<div class="pr-review-passage" lang="ja">'+safeHtml(q.passage.html||esc(q.passage.ja||''))+'</div>':'';
      var audio=window.JlptReviewAudio?window.JlptReviewAudio.html({part:{code:q.section||state.section},question:q,mondai:{audioUrl:q.mondaiAudioUrl}},index+1):'';
      var image=q.imageUrl?'<img class="pr-review-image" src="'+esc(q.imageUrl)+'" alt="Hình câu '+(index+1)+'" loading="lazy">':'';
      var order=usesSentenceOrder(q)?'<div class="pr-review-order-block"><p>Bạn đã xếp:</p>'+reviewOrderHtml(q,answer.orderState&&answer.orderState.order)+'<p>Thứ tự đúng:</p>'+reviewOrderHtml(q,JlptSentenceOrder.key(q))+'</div>':'';
      var options=(q.options||[]).map(function(option){var correct=Number(option.number)===Number(q.correctOption),selected=answered&&Number(option.number)===Number(answer.selected);return '<div class="pr-review-option'+(correct?' is-correct':selected?' is-wrong':'')+'"><b>'+option.number+'</b><span lang="ja">'+highlightUsageTarget(q,safeHtml(option.html||esc(option.text||'')))+'</span><small>'+[correct?'Đáp án đúng':'',selected?'Bạn chọn':''].filter(Boolean).join(' · ')+'</small></div>';}).join('');
      return '<article class="pr-review-question jlpt-review-item" data-practice-review-id="'+esc(q.id)+'" data-review-status="'+status+'" data-review-marked="'+!!state.marked[q.id]+'"><header><span>Câu '+(index+1)+(state.marked[q.id]?' · Đã đánh dấu':'')+'</span><strong data-state="'+status+'">'+({correct:'Đúng',wrong:'Sai',unanswered:'Chưa làm'}[status])+'</strong></header>'+
        (q.instructionHtml?'<div class="pr-review-instruction" lang="ja">'+safeHtml(q.instructionHtml)+'</div>':'')+passage+audio+image+'<div class="pr-review-prompt" lang="ja">'+safeHtml(q.html||esc(q.text||''))+'</div>'+order+'<div class="pr-review-options">'+options+'</div>'+
        '<button class="pr-button" type="button" data-practice-review-explain="'+esc(q.id)+'"><span class="material-symbols-outlined" aria-hidden="true">lightbulb</span>Giải thích AI</button><div class="pr-review-explanation" role="status" hidden></div></article>';
    }).join('');
    if(window.JlptReviewAudio)window.JlptReviewAudio.bind(host);
    $('practiceReviewSection').open=true;$('practiceReviewFilter').value='all';
    state.questions.forEach(function(q){updateReviewExplanation(q.id);});filterPracticeReview();
  }
  function filterPracticeReview(){
    var filter=$('practiceReviewFilter').value,visible=0;
    $('practiceReviewQuestions').querySelectorAll('[data-practice-review-id]').forEach(function(item){item.hidden=!(filter==='all'||item.dataset.reviewStatus===filter||filter==='marked'&&item.dataset.reviewMarked==='true');if(!item.hidden)visible++;});
    $('practiceReviewCount').textContent='Hiển thị '+visible+'/'+state.questions.length+' câu';
    if(window.JlptReviewAudio)window.JlptReviewAudio.pauseHidden($('practiceReviewQuestions'));
  }
  function updateReviewExplanation(id){
    var item=Array.from($('practiceReviewQuestions').querySelectorAll('[data-practice-review-id]')).find(function(row){return row.dataset.practiceReviewId===String(id);});if(!item)return;
    var answer=state.answers[id]||{},pending=!!state.aiPending[id],button=item.querySelector('[data-practice-review-explain]'),panel=item.querySelector('.pr-review-explanation');
    button.disabled=pending;button.innerHTML='<span class="material-symbols-outlined" aria-hidden="true">'+(pending?'progress_activity':'lightbulb')+'</span>'+(pending?'Đang phân tích…':answer.aiError?'Thử lại giải thích AI':'Giải thích AI');
    panel.hidden=!answer.explanation;panel.textContent=answer.explanation||'';
  }
  function explainReview(event){
    var button=event.target.closest('[data-practice-review-explain]');if(!button||button.disabled||!state.finished)return;
    var q=state.questions.find(function(question){return String(question.id)===button.dataset.practiceReviewExplain;});if(!q||state.aiPending[q.id])return;
    var answer=state.answers[q.id]||(state.answers[q.id]={}),pending=state.aiPending;
    if(answer.explanation&&!answer.aiError){updateReviewExplanation(q.id);return;}
    pending[q.id]=true;updateReviewExplanation(q.id);
    window.JlptAiExplanation.request({questionId:q.id,selectedChoice:hasAnswer(q)?answer.selected:null})
      .then(function(data){if(!data)return;answer.aiGenerated=data.aiGenerated;answer.aiError=!data.aiGenerated;answer.explanation=String(data.explanation||'').replace(/\*\*/g,'');})
      .catch(function(error){answer.aiGenerated=false;answer.aiError=true;answer.explanation=error.message;})
      .finally(function(){delete pending[q.id];if(state.aiPending===pending&&state.finished){updateReviewExplanation(q.id);saveSession();}});
  }
  function leaveRunner(){clearSession();pauseAudio();$('practiceRunner').hidden=true;$('practiceResult').hidden=true;$('practiceSetup').hidden=false;window.scrollTo({top:0,behavior:'smooth'});}
  $('practiceLevels').addEventListener('click',function(event){var button=event.target.closest('[data-level]');if(!button)return;state.level=button.dataset.level;renderLevels();loadTypes();});
  $('practiceSections').addEventListener('click',function(event){if(state.typesLoading)return;var button=event.target.closest('[data-section]');if(!button)return;state.section=button.dataset.section;renderSections();});
  $('practiceTypes').addEventListener('click',function(event){if(state.typesLoading)return;var button=event.target.closest('[data-type]');if(!button)return;state.type=button.dataset.type;renderTypes();});
  $('practiceStart').addEventListener('click',start);$('practiceCheck').addEventListener('click',check);$('practiceExplain').addEventListener('click',explain);$('practicePrevious').addEventListener('click',function(){if(state.index>0)goToPracticeQuestion(state.index-1);});$('practiceNext').addEventListener('click',function(){goToPracticeQuestion(state.index+1);});$('practiceBackSetup').addEventListener('click',leaveRunner);$('practiceRetry').addEventListener('click',start);
  $('practiceChoices').addEventListener('change',function(event){
    var input=event.target;if(state.finished||!input.matches('input[name="practiceChoice"]'))return;
    var q=current(),selected=Number(input.value);
    if(!(q.options||[]).some(function(option){return Number(option.number)===selected;}))return;
    state.answers[q.id]={selected:selected};renderQuestion();
    var currentInput=$('practiceChoices').querySelector('input[value="'+selected+'"]');if(currentInput&&typeof currentInput.focus==='function')currentInput.focus({preventScroll:true});
  });
  $('practiceSubmit').addEventListener('click',requestSubmit);$('practiceSubmitBottom').addEventListener('click',requestSubmit);
  $('practiceSubmitCancel').addEventListener('click',function(){$('practiceSubmitDialog').close();});
  $('practiceSubmitConfirm').addEventListener('click',function(){$('practiceSubmitDialog').close();finish();});
  $('practiceReviewFilter').addEventListener('change',filterPracticeReview);
  $('practiceReviewQuestions').addEventListener('click',explainReview);
  $('practicePaletteFilters').addEventListener('click',function(event){
    var button=event.target.closest('[data-practice-filter]');
    if(!button||!state.questions.length)return;
    state.paletteFilter=button.dataset.practiceFilter;renderPracticePalette();
  });
  $('practiceMark').addEventListener('click',function(){
    if(!state.questions.length)return;
    var id=current().id;state.marked[id]=!state.marked[id];renderPracticePalette();
  });
  $('practicePalette').addEventListener('click',function(event){var button=event.target.closest('[data-practice-index]');if(button)goToPracticeQuestion(Number(button.dataset.practiceIndex));});
  $('practiceLimit').addEventListener('change',updateSummary);
  $('practiceFurigana').addEventListener('click',function(){setFurigana(!$('practiceRunner').classList.contains('is-furigana-on'));});
  setFurigana(false);restoreSession();renderLevels();loadTypes();prefetchTypes();
  window.JlptAiExplanation?.refreshAllowance();
  if(window.LearningReport){
    window.LearningReport.register('practice-question',function(id){var q=state.questions.find(function(item){return String(item.id)===id;});return q?{targetType:'JLPT_QUESTION',page:'JLPT_PRACTICE',questionId:String(q.id),label:q.examCode+' · Câu '+q.number}:null;});
    window.LearningReport.register('practice-ai',function(id){var q=state.questions.find(function(item){return String(item.id)===id;}),a=state.answers[id];return q&&a&&a.aiGenerated&&a.explanation?{targetType:'AI_EXPLANATION',page:'JLPT_PRACTICE',questionId:String(q.id),explanation:a.explanation,label:q.examCode+' · Câu '+q.number}:null;});
  }
})();
