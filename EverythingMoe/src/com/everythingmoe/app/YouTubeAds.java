package com.everythingmoe.app;

import android.webkit.WebView;

import java.util.Locale;

/**
 * YouTube ads come from the same hosts as the video, so the host lists cannot catch them.
 * Their breaks arrive inside the player response and as promoted blocks in the page, so both
 * are stripped: every player response is cleaned as it is read - fetch, XHR and the response
 * the document itself was built with - a running ad is silenced, sped up and seeked past,
 * promoted cards are removed as they appear, and sponsor segments are fetched from
 * SponsorBlock and jumped over.
 */
final class YouTubeAds {

    private YouTubeAds() {
    }

    static boolean matches(String url) {
        if (url == null) {
            return false;
        }
        String value = url.toLowerCase(Locale.US);
        return value.contains("youtube.com") || value.contains("youtu.be")
                || value.contains("youtube-nocookie.com");
    }

    static void inject(WebView web) {
        if (web != null) {
            web.evaluateJavascript(SCRIPT, null);
        }
    }

    static final String SCRIPT =
            "(function(){if(window.__emYtAds)return;window.__emYtAds=1;var ADK=['adPlacements','adSlots','playerA"
            + "ds','adBreakHeartbeatParams','adParams','adBreakServiceRenderer','adBreakRenderer','adDurations','pl"
            + "ayerAdParams','adBreakParams','adModule','adModuleRenderer','promotedSparklesWebRenderer','adThumbna"
            + "ilRenderer','adSlotsRenderer','adPlacementRenderer'];function walk(o,d){if(!o||typeof o!=='object'||"
            + "d<0)return;if(Object.prototype.toString.call(o)==='[object Array]'){for(var i=0;i<o.length;i++)walk("
            + "o[i],d-1);return;}for(var k in o){if(!Object.prototype.hasOwnProperty.call(o,k))continue;if(ADK.inde"
            + "xOf(k)>=0){try{delete o[k];}catch(e){}continue;}var v=o[k];if(v&&typeof v==='object')walk(v,d-1);}}f"
            + "unction stripText(t){if(typeof t!=='string'||t.length<40)return t;if(t.indexOf('adPlacements')<0&&t."
            + "indexOf('adSlots')<0&&t.indexOf('playerAds')<0&&t.indexOf('adBreak')<0)return t;var j;try{j=JSON.par"
            + "se(t);}catch(e){return t;}try{walk(j,6);if(j.playerResponse)walk(j.playerResponse,6);if(j.response&&"
            + "j.response.playerResponse)walk(j.response.playerResponse,6);if(j.contents)walk(j.contents,6);if(j.on"
            + "ResponseReceivedActions)walk(j.onResponseReceivedActions,6);return JSON.stringify(j);}catch(e){"
            + "return t;}}function stripObject(o){try{walk(o,7)"
            + ";}catch(e){}}var of=window.fetch;if(of){window.fetch=function(input,init){var url='';try{url=typeof "
            + "input==='string'?input:(input&&input.url)||'';}catch(e){}var p=of.apply(this,arguments);if(url.index"
            + "Of('/youtubei/v1/')<0)return p;return p.then(function(r){try{return r.clone().text().then(function(t"
            + "){var s=stripText(t);if(s===t)return r;return new Response(s,{status:r.status,statusText:r.statusTex"
            + "t,headers:r.headers});}).catch(function(){return r;});}catch(e){return r;}});};}var xo=XMLHttpReques"
            + "t.prototype.open,xs=XMLHttpRequest.prototype.send;XMLHttpRequest.prototype.open=function(m,u){try{th"
            + "is.__emU=u;}catch(e){}return xo.apply(this,arguments);};XMLHttpRequest.prototype.send=function(){var"
            + " s=this;try{if(s.__emU&&s.__emU.indexOf('/youtubei/v1/')>=0){s.addEventListener('readystatechange',f"
            + "unction(){if(s.readyState!==4)return;try{var t=s.responseText,c=stripText(t);if(c!==t){Object.define"
            + "Property(s,'responseText',{value:c,configurable:true});Object.defineProperty(s,'response',{value:c,c"
            + "onfigurable:true});}}catch(e){}});}}catch(e){}return xs.apply(this,arguments);};function trapInit(){"
            + "try{var cur=window.ytInitialPlayerResponse;if(cur)stripObject(cur);Object.defineProperty(window,'ytI"
            + "nitialPlayerResponse',{configurable:true,get:function(){return cur;},set:function(v){stripObject(v);"
            + "cur=v;}});}catch(e){}}var css='ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,ytm-pr"
            + "omoted-item-renderer,ytm-companion-slot-renderer,ytm-ad-slot-renderer,#player-ads,ytd-promoted-spark"
            + "les-web-renderer,ytd-promoted-video-renderer,ytd-display-ad-renderer,ytd-ad-slot-renderer,ytd-in-fee"
            + "d-ad-layout-renderer,.ytp-ad-module,.ytp-ad-overlay-container,.ytp-ad-text-overlay,.ytp-ad-image-ove"
            + "rlay{display:none!important;}';function style(){if(document.getElementById('em-yt-css'))return;var s"
            + "=document.createElement('style');s.id='em-yt-css';s.textContent=css;(document.head||document.documen"
            + "tElement||document).appendChild(s);}function sweep(){try{stripObject(window.ytInitialPlayerResponse)"
            + ";}catch(e){}try{stripObject(window.ytInitialData);}catch(e){}try{var els=document.querySelectorAll('"
            + "ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,ytm-promoted-item-renderer,ytd-displa"
            + "y-ad-renderer,ytd-ad-slot-renderer,ytd-in-feed-ad-layout-renderer,#player-ads,ytm-companion-slot-ren"
            + "derer');for(var i=0;i<els.length;i++){els[i].remove();}}catch(e){}}function adVideo(){var vs=documen"
            + "t.querySelectorAll('video'),i;for(i=0;i<vs.length;i++){if(vs[i].duration&&isFinite(vs[i].duration))r"
            + "eturn vs[i];}return vs[0]||null;}function skipAd(){try{var p=document.querySelector('.html5-video-pl"
            + "ayer.ad-showing');if(!p){restorePlayer();return;}var b=p.querySelectorAll('.ytp-ad-skip-button,.ytp-"
            + "ad-skip-button-modern,.ytp-ad-skip-button-slot button,.ytp-ad-overlay-close-button');for(var i=0;i<b"
            + ".length;i++){try{b[i].click();}catch(e){}}var v=adVideo();if(!v)return;if(!v.__emAd){v.__emAd=1;v.__"
            + "emAdMuted=v.muted;}try{v.muted=true;}catch(e){}try{v.playbackRate=16;}catch(e){}var d=v.duration;if("
            + "d&&isFinite(d)&&d>0&&v.currentTime<d-0.3){try{v.currentTime=Math.min(d-0.1,v.currentTime+5);}catch(e"
            + "){}}}catch(e){}}function restorePlayer(){try{var v=adVideo();if(!v||!v.__emAd)return;v.__emAd=0;try{"
            + "v.playbackRate=1;}catch(e){}try{v.muted=!!v.__emAdMuted;}catch(e){}}catch(e){}}var sbId='',sbSeg=[];"
            + "function sbLoad(){try{var m=location.href.match(/[?&]v=([A-Za-z0-9_-]{11})/)||location.href.match(/"
            + "\\/shorts\\/([A-Za-z0-9_-]{11})/);var id=m?m[1]:'';if(!id||id===sbId)return;sbId=id;sbSeg=[];fetch('"
            + "https://sponsor.ajay.app/api/skipSegments?videoID='+id+'&categories='+encodeURIComponent('[\"sponsor"
            + "\",\"selfpromo\",\"interaction\"]')).then(function(r){return r.ok?r.json():[];}).then(function(list)"
            + "{for(var i=0;i<list.length;i++){var s=list[i].segment;if(s&&s.length===2)sbSeg.push(s);}}"
            + ").catch(function(){sbId='';});}catch(e){}}function"
            + " sbSkip(){try{if(!sbSeg.length)return;var v=adVideo();if(!v)return;var t=v.currentTime;for(var i=0;i"
            + "<sbSeg.length;i++){var s=sbSeg[i];if(t>=s[0]-0.25&&t<s[1]-0.25){v.currentTime=s[1]+0.05;break;}}"
            + "}catch(e){}}function tick(){sweep();s"
            + "kipAd();sbLoad();sbSkip();}trapInit();style();if(document.readyState==='loading'){document.addEventL"
            + "istener('DOMContentLoaded',function(){style();sweep();});}try{setInterval(tick,600);tick();}catch(e)"
            + "{}})();"
            + ";";
}
