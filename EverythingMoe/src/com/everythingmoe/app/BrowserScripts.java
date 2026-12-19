package com.everythingmoe.app;

/**
 * Page scripts the browser injects for the floating video window: finding frames that
 * play media, finding the player frame and reporting the playing element.
 */
final class BrowserScripts {

    private BrowserScripts() {
    }

    /**
     * Frames the page can read. A playing video often sits in one of them, so everything
     * the floating window needs - the picture, the play state and the commands - walks
     * these documents instead of the top one alone. Cross origin frames throw and are
     * skipped, which leaves them on the audio state the app already tracks.
     */
    static final String DOCS_JS =
            "var D=[document],Q=[document],_i,_f,_c;"
                    + "while(Q.length){var _d=Q.shift();"
                    + "try{_f=_d.querySelectorAll('iframe,frame');}catch(e){_f=[];}"
                    + "for(_i=0;_i<_f.length;_i++){try{_c=_f[_i].contentDocument;}catch(e){_c=null;}"
                    + "if(_c&&_c.documentElement){D.push(_c);Q.push(_c);}}}"
                    + "function emMedia(){var r=[],i,j,a;for(i=0;i<D.length;i++){"
                    + "try{a=D[i].querySelectorAll('video,audio');}catch(e){continue;}"
                    + "for(j=0;j<a.length;j++)r.push(a[j]);}return r;}"
                    + "function emPipFlag(on){for(var i=0;i<D.length;i++){"
                    + "try{D[i].defaultView.__emPip=on;}catch(e){}}}"
                    + "function emPipPausedFlag(on){for(var i=0;i<D.length;i++){"
                    + "try{D[i].defaultView.__emPipPaused=on;}catch(e){}}}";

    /**
     * A site that keeps the video out of the page itself runs it in a frame. The frame is
     * what the floating window shows, so it is scored by size and by its own address: the
     * player frames name themselves, the advert frames do not.
     */
    static final String FRAME_JS =
            "function emFrameScore(f){try{var r=f.getBoundingClientRect();"
                    + "if(r.width<140||r.height<80)return 0;"
                    + "if(r.bottom<-40||r.top>innerHeight+40)return 0;"
                    + "var a=r.width*r.height;if(a<innerWidth*innerHeight*0.06)return 0;"
                    + "var s=(f.src||'')+' '+(f.getAttribute('allow')||'')+' '"
                    + "+(f.getAttribute('data-src')||'');"
                    + "if(/player|embed|vidsrc|stream|video|autoplay|fullscreen/i.test(s))a*=3;"
                    + "return a;}catch(e){return 0;}}"
                    + "function emPlayerFrame(){var fs=document.querySelectorAll('iframe,frame'),"
                    + "best=null,score=0,i,s;for(i=0;i<fs.length;i++){s=emFrameScore(fs[i]);"
                    + "if(s>score){score=s;best=fs[i];}}return best;}";

    /** Reports the playing element, its clock, its shape and what the session should show. */
    static final String PLAYING_JS =
            "(function(){try{" + DOCS_JS + FRAME_JS
                    + "var all=emMedia(),i,v=null;"
                    + "for(i=0;i<all.length;i++){var e=all[i];"
                    + "if(!e.paused&&!e.ended&&e.readyState>2){v=e;break;}}"
                    + "if(!v){for(i=0;i<all.length;i++){if(all[i].readyState>2){v=all[i];break;}}}"
                    + "var img='',m=document.querySelector('meta[property=\"og:image\"]');"
                    + "if(m)img=m.content||'';if(!img&&v&&v.poster)img=v.poster;"
                    + "if(!img){var mm=location.href.match(/[?&]v=([A-Za-z0-9_-]{6,})/);"
                    + "if(mm)img='https://i.ytimg.com/vi/'+mm[1]+'/mqdefault.jpg';}"
                    + "if(!img&&location.origin!=='null')img=location.origin+'/favicon.ico';"
                    + "if(!v){var f=emPlayerFrame();if(!f)return '{\"p\":0,\"f\":0}';"
                    + "var fr=f.getBoundingClientRect();"
                    + "var src=(f.src||'')+' '+(f.getAttribute('allow')||'');"
                    + "var pl=/player|embed|vidsrc|stream|video|autoplay|fullscreen/i.test(src)"
                    + "||fr.width*fr.height>=innerWidth*innerHeight*0.25?1:0;"
                    + "return JSON.stringify({p:0,f:1,k:'f',pl:pl,t:0,d:0,"
                    + "ti:document.title||'',ar:img,"
                    + "aw:Math.round(fr.width),ah:Math.round(fr.height)});}"
                    + "var d=isFinite(v.duration)?v.duration:0;"
                    + "var aw=v.videoWidth||0,ah=v.videoHeight||0;"
                    + "if(!aw||!ah){var vr=v.getBoundingClientRect();aw=vr.width;ah=vr.height;}"
                    + "return JSON.stringify({p:(v.paused||v.ended)?0:1,f:1,k:'v',"
                    + "t:v.currentTime||0,d:d,ti:document.title||'',ar:img,"
                    + "aw:Math.round(aw),ah:Math.round(ah)});"
                    + "}catch(x){return '{\"p\":0,\"f\":0}';}})()";

}
