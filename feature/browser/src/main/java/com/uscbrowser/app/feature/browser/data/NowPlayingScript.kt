package com.uscbrowser.app.feature.browser.data

/**
 * Port of Form1.Media.cs MediaHookScript (the desktop floating player). Registered at document start, BEFORE the
 * page's own scripts, so it captures the handlers the site registers with mediaSession.setActionHandler
 * (play/pause/nexttrack/previoustrack/seekto) and falls back to the site's own next/previous buttons and the raw
 * <video>/<audio> element when there are none. Exposes window.__uscMedia.info() / act(action) which
 * NowPlayingController polls and calls — no per-site extraction, same as desktop.
 */
object NowPlayingScript {

    val SOURCE = """
(function(){try{
  // Embedded players (iframes) are invisible to the top page: they send a heartbeat while they make sound, so the
  // battery saver does not put their tab to sleep. Event-driven: no timers.
  if(window!==window.top){
    var last=0;
    var beat=function(e){var x=e.target; if(!x||x.paused||x.muted||x.volume===0) return; var n=Date.now(); if(n-last<4000) return; last=n; window.top.postMessage('__usc_frame_audio','*');};
    document.addEventListener('playing',beat,true); document.addEventListener('timeupdate',beat,true);
    return;
  }
  if(window.__uscMedia) return;
  var frameAt=0;
  window.addEventListener('message',function(e){ if(e.data==='__usc_frame_audio') frameAt=Date.now(); },true);
  // Android WebView can lack navigator.mediaSession: fall back to the media element + page metadata.
  var ms=navigator.mediaSession||{metadata:null,playbackState:'none'}, h={};
  var orig=(typeof MediaSession!=='undefined'&&MediaSession.prototype.setActionHandler)||null;
  if(orig) MediaSession.prototype.setActionHandler=function(a,f){ if(f) h[a]=f; else delete h[a]; return orig.call(this,a,f); };
  var NEXT=['.ytp-next-button','ytmusic-player-controls .next-button button','ytmusic-player-bar .next-button button','ytmusic-player-bar .next-button','[data-testid="control-button-skip-forward"]','[aria-label="Next"]','[aria-label="Siguiente"]'];
  var PREV=['.ytp-prev-button','ytmusic-player-controls .previous-button button','ytmusic-player-bar .previous-button button','ytmusic-player-bar .previous-button','[data-testid="control-button-skip-back"]','[aria-label="Previous"]','[aria-label="Anterior"]'];
  var PLAYBTN=['ytmusic-player-controls .play-pause-button button','ytmusic-player-bar .play-pause-button button','.ytp-large-play-button','.ytp-play-button','button.player-control-play-pause-icon','[aria-label="Reproducir"]','[aria-label="Play"]'];
  function q(list){for(var i=0;i<list.length;i++){var e=document.querySelector(list[i]);if(e&&e.offsetParent!==null&&!e.disabled&&e.getAttribute('aria-disabled')!=='true')return e;}return null;}
  // Tag collections are kept up to date by the browser: far cheaper than a selector query on pages with thousands of
  // elements, and this runs every second or two.
  function media(){var s=Array.prototype.slice;return s.call(document.getElementsByTagName('video')).concat(s.call(document.getElementsByTagName('audio')));}
  function main(){var v=media();
    return v.find(function(x){return !x.paused&&x.readyState>0&&!x.muted&&x.volume>0;})
        || v.find(function(x){return x.readyState>0&&isFinite(x.duration)&&x.duration>10;})
        || null;}
  // m.youtube.com / music.youtube.com expose no title in the DOM and WebView has no mediaSession metadata: ask oEmbed once per video.
  var yt={};
  function ytMeta(vid){ if(yt[vid]) return yt[vid]; var o=yt[vid]={title:'',artist:''};
    try{ fetch('https://www.youtube.com/oembed?format=json&url='+encodeURIComponent('https://www.youtube.com/watch?v='+vid)).then(function(r){return r.json();}).then(function(j){ o.title=j.title||''; o.artist=j.author_name||''; }).catch(function(){}); }catch(e){}
    return o; }
  // YouTube pauses long unattended playback with "¿Sigues ahí?" and waits for a tap — which, with the phone locked or
  // in the car, means opening the app. Runs on every probe from NowPlayingController (no timers of its own).
  var IDLE_ONLY='ytmusic-you-there-renderer,ytm-you-there-renderer,yt-you-there-renderer';
  var ANY_DIALOG='yt-confirm-dialog-renderer,ytm-confirm-dialog-renderer,dialog-renderer,ytmusic-notification-action-renderer,yt-notification-action-renderer,dialog,[role="dialog"],[role="alertdialog"]';
  var IDLE_TEXT=/still (there|watching|listening)|continue (watching|listening)|(video|music|playback) (is )?paused|sigues (ah[ií]|all[ií]|mirando|viendo|escuchando)|(seguir|continuar) (mir|ve|vi|escuch|reproduc)|se paus[oó] (el video|la m[uú]sica|la reproducci[oó]n)/i;
  var YES=/^(s[ií]($|[^a-z])|yes|continu|seguir)/i;
  var acceptedAt=0, resumePending=false;
  function shown(e){ return !!e&&e.getClientRects().length>0; }
  // Generic dialogs need both the idle wording and an affirmative button: never confirm anything else.
  function yesButton(box,idleOnly){
    var b=Array.prototype.slice.call(box.querySelectorAll('button,tp-yt-paper-button,a[role="button"],[role="button"]')).filter(shown);
    var yes=b.find(function(x){return YES.test((x.textContent||'').trim()||x.getAttribute('aria-label')||'');});
    return yes||(idleOnly&&b.length===1?b[0]:null);
  }
  function stillThere(){
    if(!/(^|\.)youtube(-nocookie)?\.com$/.test(location.hostname)) return;
    var el=main(), playing=!!el&&!el.paused;
    // 1. Prevent it: YouTube skips the prompt while it believes the user was active recently.
    if(playing&&window._lact) window._lact=Date.now();
    // 2. Accept it if it shows up anyway. It always pauses playback, so there is nothing to search for while playing.
    var boxes=playing?[]:document.querySelectorAll(IDLE_ONLY+','+ANY_DIALOG);
    for(var i=0;i<boxes.length;i++){
      var box=boxes[i]; if(!shown(box)) continue;
      var idleOnly=box.matches(IDLE_ONLY);
      if(!idleOnly&&!IDLE_TEXT.test(box.textContent||'')) continue;
      var yes=yesButton(box,idleOnly); if(!yes||Date.now()-acceptedAt<3000) continue;
      acceptedAt=Date.now(); resumePending=true; yes.click();
      console.log('[usc] still-there prompt accepted');
      return;
    }
    // The page resumes by itself after the click; if it did not, do it on the following probe.
    if(resumePending){
      if(playing||Date.now()-acceptedAt>10000) resumePending=false;
      else if(el&&Date.now()-acceptedAt>1500){ resumePending=false; el.play(); }
    }
  }
  // YouTube starts a video page nobody tapped (reload, app restart, the car's "resume") muted, waiting for a tap on
  // "Activar sonido": the car would play in silence. Only YouTube's own autoplay mute is undone — never a mute the user
  // chose — and only on watch pages, so the muted previews of the home feed stay quiet.
  function unmute(){
    if(location.pathname!=='/watch'||!/(^|\.)youtube(-nocookie)?\.com$/.test(location.hostname)) return;
    var p=document.getElementById('movie_player');
    if(p&&typeof p.isMutedByMutedAutoplay==='function'&&p.isMutedByMutedAutoplay()){ p.unMute(); console.log('[usc] autoplay mute removed'); }
  }
  // ── Repeat and shuffle (the car's buttons) ─────────────────────────────────────────────
  // YouTube Music keeps both on its player bar. Mobile YouTube only has them inside the playlist panel, which it removes
  // from the page while closed (so it is opened for a moment to press them). A YouTube video without a playlist only
  // has "repeat this video": the media element's own loop. Other sites report null and get no buttons.
  // A YouTube "Mix" (list=RD…) has no end and no shuffled order: switching on shuffle or "repeat the list" there makes
  // playback stop after the current song, so a mix only offers repeating the song.
  var CYCLE={none:'all',all:'one',one:'none'}, CYCLE_MIX={none:'one',all:'one',one:'none'};
  var ytList={id:'',repeat:'none',shuffle:false};   // last seen state, for while the panel is closed
  var loopOne=false, loopedPage='', changes=Promise.resolve(), repeatAsked=0;
  function listId(){ return location.pathname==='/watch'?((location.search.match(/[?&]list=([^&#]+)/)||[])[1]||''):''; }
  function musicBar(){ return location.hostname==='music.youtube.com'?document.querySelector('ytmusic-player-bar[repeat-mode]'):null; }
  function ytPlaylist(){ return location.hostname==='m.youtube.com'&&!!listId(); }
  function ytMix(){ return ytPlaylist()&&/^RD/.test(listId()); }
  function ytSingle(){ return location.hostname!=='music.youtube.com'&&/(^|\.)youtube(-nocookie)?\.com$/.test(location.hostname)&&location.pathname==='/watch'&&!ytPlaylist(); }
  function loopButton(){ return document.querySelector('ytm-playlist-loop-button-renderer ytm-button-renderer'); }
  function shuffleButton(){
    var t=document.querySelectorAll('ytm-playlist-engagement-panel-header ytm-toggle-button-renderer');
    for(var i=0;i<t.length;i++){
      var icon=t[i].data&&t[i].data.defaultIcon&&t[i].data.defaultIcon.iconType, b=t[i].querySelector('button');
      if(b&&(icon?icon==='SHUFFLE':/shuffle|aleatori/i.test(b.getAttribute('aria-label')||''))) return b;
    }
    return null;
  }
  function modes(){
    var bar=musicBar();
    if(bar) return {repeat:(bar.getAttribute('repeat-mode')||'NONE').toLowerCase(),shuffle:bar.hasAttribute('shuffle-on')};
    var el=main();
    if(ytPlaylist()){
      // YouTube itself resets both when the playlist changes.
      if(ytList.id!==listId()) ytList={id:listId(),repeat:'none',shuffle:false};
      var l=loopButton(), s=shuffleButton();
      if(l){ if(/icon-loop_one/.test(l.className)) ytList.repeat='one'; else if(/icon-loop_active/.test(l.className)) ytList.repeat='all'; else if(/icon-loop(\s|$)/.test(l.className)) ytList.repeat='none'; }
      // YouTube redraws the shuffle button as "off" after some list jumps while shuffle is still on, so only "on" is
      // believed here; switching it off is learnt from the click itself (below).
      if(s&&s.getAttribute('aria-pressed')==='true') ytList.shuffle=true;
      return {repeat:(!l&&el&&el.loop)?'one':ytList.repeat,shuffle:ytMix()?null:ytList.shuffle};
    }
    if(ytSingle()&&el) return {repeat:el.loop?'one':'none',shuffle:null};
    return null;
  }
  // Every press of the shuffle button (the user's or ours) leaves YouTube in the state the button then shows.
  document.addEventListener('click',function(e){
    var b=e.target&&e.target.closest&&e.target.closest('ytm-playlist-engagement-panel-header ytm-toggle-button-renderer button');
    if(b&&b===shuffleButton()) setTimeout(function(){ if(ytPlaylist()){ modes(); ytList.shuffle=b.getAttribute('aria-pressed')==='true'; } },300);
  },true);
  // "Repeat this video" follows to the next video, unless the user switches it off on the page. Never loops an ad.
  function keepLoop(){
    if(!loopOne) return;
    if(!ytSingle()){ loopOne=false; return; }
    var el=main(); if(!el) return;
    if(document.querySelector('.ad-showing')){ el.loop=false; loopedPage=''; return; }
    if(loopedPage!==location.search){ el.loop=true; loopedPage=location.search; }
    else if(!el.loop) loopOne=false;
  }
  function nap(ms){ return new Promise(function(done){ setTimeout(done,ms); }); }
  async function press(read,want,button){
    for(var i=0;i<3&&read()!==want;i++){ var b=button(); if(!b) return; b.click(); await nap(500); }
  }
  function target(kind,value,now){
    if(kind==='shuffle') return value?value==='on':!now.shuffle;
    if(ytMix()) return value?(value==='none'?'none':'one'):CYCLE_MIX[now.repeat];
    return value||CYCLE[now.repeat]||'none';
  }
  async function change(kind,value){
    var now=modes(); if(!now||(kind==='shuffle'&&now.shuffle===null)) return;
    var want=target(kind,value,now);
    var bar=musicBar();
    if(bar){
      await press(function(){ return modes()[kind]; },want,function(){ return bar.querySelector('.'+kind); });
    } else if(ytPlaylist()){
      var opened=false;
      if(!loopButton()){
        var open=document.querySelector('ytm-playlist-panel-entry-point button'); if(!open) return;
        open.click(); opened=true;
        for(var i=0;i<30&&!loopButton();i++) await nap(100);
        if(!loopButton()) return;
        want=target(kind,value,modes()); // the panel shows the real state, which may differ from the remembered one
      }
      if(kind==='repeat'){
        await press(function(){ return modes().repeat; },want,function(){ var l=loopButton(); return l&&l.querySelector('button'); });
      } else {
        // The button may be showing a stale "off": always finish with a press that lands on the wanted state.
        var s=shuffleButton(); if(!s) return;
        if((s.getAttribute('aria-pressed')==='true')===want){ s.click(); await nap(500); s=shuffleButton(); }
        if(s){ s.click(); await nap(500); modes(); ytList.shuffle=want; }
      }
      if(opened){ var x=document.querySelector('.playlist-engagement-panel-header-close-button button'); if(x) x.click(); }
    } else if(ytSingle()){
      // One video only: "all" and "one" mean the same thing, so the button just switches repeating on and off.
      var el=main(); if(!el) return;
      loopOne=value?value!=='none':!el.loop; el.loop=loopOne; loopedPage=location.search;
    }
  }
  // Mobile YouTube's own previous (0) / next (1) buttons, in the page even while the player controls are hidden. They
  // follow the list, shuffled or not. Presses it and runs [otherwise] if the video does not change (the last song of a
  // list: the button looks enabled but does nothing). Returns false when there is no usable button.
  function ytSkip(index,otherwise){
    if(location.hostname!=='m.youtube.com') return false;
    var b=document.querySelectorAll('.player-middle-controls-prev-next-button')[index];
    if(!b||b.getAttribute('aria-disabled')==='true') return false;
    var from=location.search; b.click();
    setTimeout(function(){ if(location.search===from) otherwise(); },2500);
    return true;
  }
  // Skipping makes mobile YouTube drop "repeat": after a skip asked from the car, put it back on the new video.
  function keepRepeatAcrossSkip(){
    if(!ytPlaylist()) return;
    var md=modes(), keep=md&&md.repeat; if(!keep||keep==='none') return;
    var from=location.search, asked=repeatAsked;
    var restore=function(){ if(asked===repeatAsked) return change('repeat',keep); }; // a newer press of "repeat" wins
    changes=changes.then(async function(){
      for(var i=0;i<60&&location.search===from;i++) await nap(100);
      if(location.search===from) return;     // "previous" only restarted the same video
      await nap(3000);                       // YouTube resets it about 2 s after the new video starts
      await restore();
      // Slow connection: the reset may land later than that, so look once more.
      setTimeout(function(){ if(loopButton()) changes=changes.then(restore).catch(function(){}); },3000);
    }).catch(function(){});
  }
  window.__uscMedia={
    frameAudio:function(){ return Date.now()-frameAt<12000; },
    info:function(){
      try{unmute();}catch(e){}
      try{stillThere();}catch(e){}
      try{keepLoop();}catch(e){}
      var md=null; try{md=modes();}catch(e){}
      var m=ms.metadata, el=main();
      if(!m&&!el) return null;
      var art=''; try{ if(m&&m.artwork&&m.artwork.length){ art=new URL(m.artwork[m.artwork.length-1].src,location.href).href; } }catch(e){}
      if(!art){ try{
        var vid=(location.href.match(/[?&]v=([^&#]+)/)||[])[1];
        if(vid&&/youtube.com$/.test(location.hostname)) art='https://i.ytimg.com/vi/'+vid+'/hqdefault.jpg';
        else { var og=document.querySelector('meta[property="og:image"]'); if(og&&og.content) art=new URL(og.content,location.href).href; else if(el&&el.poster) art=new URL(el.poster,location.href).href; }
      }catch(e){} }
      var playing = el ? !el.paused : ms.playbackState==='playing';
      function meta(sel){var e=document.querySelector(sel);return e&&e.content?e.content.trim():'';}
      var vid2=(location.href.match(/[?&]v=([^&#]+)/)||[])[1], ym=(vid2&&/youtube.com$/.test(location.hostname))?ytMeta(vid2):{title:'',artist:''};
      // YouTube / YouTube Music are SPAs: og:title / meta author keep the FIRST video's values forever, so for
      // youtube hosts read the live player bar (Music) or document.title, never the static meta tags.
      var isYt=!!(vid2&&/youtube.com$/.test(location.hostname));
      function txt(sel){var e=document.querySelector(sel);return e&&e.textContent?e.textContent.trim():'';}
      var barTitle=txt('ytmusic-player-bar .title'), barBy=txt('ytmusic-player-bar .byline').split('•')[0].trim();
      var docTitle=document.title.replace(/\s*[-|]\s*(YouTube Music|YouTube)\s*$/,'');
      var title=(m&&m.title)||barTitle||ym.title||(isYt?docTitle:(meta('meta[property="og:title"]')||document.title));
      var artist=(m&&(m.artist||m.album))||barBy||ym.artist||(isYt?'YouTube':(meta('meta[name="author"]')||meta('meta[property="og:site_name"]')||location.hostname));
      return JSON.stringify({title:title,artist:artist,art:art,
        playing:playing,audible:el?(!el.muted&&el.volume>0):true,next:!!(h.nexttrack||el||q(NEXT)),prev:!!(h.previoustrack||el||q(PREV)),
        pos:el?el.currentTime:0,dur:el?el.duration:0,url:location.href,
        repeat:md?md.repeat:null,shuffle:md?md.shuffle:null});
    },
    act:function(a){
      // 'repeat' / 'shuffle' cycle or toggle; 'repeat:none|all|one' / 'shuffle:on|off' set. Queued: two quick presses
      // in the car must run one after the other.
      var mode=a.match(/^(repeat|shuffle)(?::(\w+))?$/);
      if(mode){
        if(mode[1]==='repeat') repeatAsked++;
        changes=changes.then(function(){ return change(mode[1],mode[2]); }).catch(function(){}); return;
      }
      var el=main();
      if(a==='toggle'||a==='play'||a==='pause'){
        // Page loaded but no <video> yet (mobile YouTube / Music wait for a tap): press the page's own play button.
        if(!el){ if(a!=='pause'){ var pb=q(PLAYBTN); if(pb) pb.click(); } return; }
        var playing = el ? !el.paused : ms.playbackState==='playing';
        if((a==='play'&&playing)||(a==='pause'&&!playing)) return;
        var fn = playing ? h.pause : h.play;
        if(fn){ fn({action:playing?'pause':'play'}); }
        else if(el){ el.paused?el.play():el.pause(); }
      } else if(a==='next'){
        keepRepeatAcrossSkip();
        var toEnd=function(){ var v=main(); if(v&&isFinite(v.duration)) v.currentTime=Math.max(0,v.duration-0.3); };
        if(h.nexttrack) h.nexttrack({action:'nexttrack'}); else if(!ytSkip(1,toEnd)){ var n=q(NEXT); if(n) n.click(); else toEnd(); }
      } else if(a==='prev'){
        keepRepeatAcrossSkip();
        if(h.previoustrack) h.previoustrack({action:'previoustrack'});
        else { var p=q(PREV); if(p) p.click(); else if(el&&el.currentTime>3) el.currentTime=0; else if(!ytSkip(0,function(){ history.back(); })) history.back(); }
      } else if(a.indexOf('seek:')===0){
        var t=parseFloat(a.substring(5));
        if(h.seekto) h.seekto({action:'seekto',seekTime:t}); else if(el) el.currentTime=t;
      }
    }
  };
}catch(e){}})();
    """.trimIndent()
}
