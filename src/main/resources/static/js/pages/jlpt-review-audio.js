(function (root) {
  'use strict';
  function esc(value) { return String(value).replace(/[&<>"']/g,function(c){return {'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c];}); }
  function html(row, number) {
    if (!row.part || row.part.code !== 'listening') return '';
    var q=row.question,clip=q.audioClip||{},url=clip.audioUrl||q.audioUrl||(row.mondai&&row.mondai.audioUrl);
    if (!url) return '<p class="jlpt-review-audio-missing">Câu nghe này chưa có audio.</p>';
    var start=Number(clip.start),end=Number(clip.end);
    start=Number.isFinite(start)&&start>=0?start:0;
    end=clip.end!=null&&Number.isFinite(end)&&end>start?end:'';
    return '<div class="jlpt-review-audio"><span>Nghe lại câu '+esc(number||q.number)+'</span>'
      +'<audio controls preload="none" data-review-audio data-clip-start="'+start+'" data-clip-end="'+end+'" src="'+esc(url)+'" aria-label="Audio câu '+esc(number||q.number)+'"></audio>'
      +'<p data-review-audio-error role="status" hidden>Không tải được audio. Bạn thử phát lại sau nhé.</p></div>';
  }
  function players(host) { return Array.from(host.querySelectorAll('[data-review-audio]')); }
  function pause(host) { players(host).forEach(function(player){player.pause();}); }
  function pauseHidden(host) { players(host).forEach(function(player){var item=player.closest('.jlpt-review-item');if(item&&item.hidden)player.pause();}); }
  function bind(host) {
    var items=players(host);
    items.forEach(function(player){
      var start=Number(player.dataset.clipStart)||0;
      var end=player.dataset.clipEnd===''?null:Number(player.dataset.clipEnd);
      function seek(value) { try { player.currentTime=value; } catch(error) { /* loadedmetadata retries the initial seek. */ } }
      player.addEventListener('loadedmetadata',function(){seek(start);});
      player.addEventListener('play',function(){
        var all=host.ownerDocument?Array.from(host.ownerDocument.querySelectorAll('audio')):items;
        all.forEach(function(other){if(other!==player)other.pause();});
        if(player.currentTime<start||(end!=null&&player.currentTime>=end))seek(start);
      });
      player.addEventListener('seeking',function(){
        if(player.currentTime<start)seek(start);
        else if(end!=null&&player.currentTime>end)seek(end);
      });
      player.addEventListener('timeupdate',function(){if(end!=null&&player.currentTime>=end){player.pause();if(player.currentTime!==end)seek(end);}});
      player.addEventListener('error',function(){var note=player.parentElement.querySelector('[data-review-audio-error]');if(note)note.hidden=false;});
      player.addEventListener('canplay',function(){var note=player.parentElement.querySelector('[data-review-audio-error]');if(note)note.hidden=true;});
    });
    var details=typeof host.closest==='function'&&host.closest('details');
    if(details)details.ontoggle=function(){if(!details.open)pause(host);};
  }
  root.JlptReviewAudio={html:html,bind:bind,pause:pause,pauseHidden:pauseHidden};
})(window);
