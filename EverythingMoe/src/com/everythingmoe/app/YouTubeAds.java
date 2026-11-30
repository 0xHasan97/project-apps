package com.everythingmoe.app;

import android.webkit.WebView;

import java.util.Locale;

/**
 * YouTube ads come from the same hosts as the video, so the host lists cannot catch them.
 * Their breaks arrive inside the player response and as promoted blocks in the page, so both
 * are stripped: the response is cleaned as it is read, a running ad is skipped or seeked past,
 * promoted cards are removed as they appear, and sponsor segments are fetched from SponsorBlock
 * and jumped over.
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
            "(function(){if(window.__emYtAds)return;window.__emYtAds=1;var F=['adPlacements','adSlots','playerAds"
            + "','adBreakHeartbeatParams','adParams'];function scrub(o){if(!o||typeof o!=='object')return o;for(var"
            + " i=0;i<F.length;i++){try{delete o[F[i]];}catch(e){}}return o;}function scrubJson(t){if(typeof t!=='s"
            + "tring'||(t.indexOf('adPlacements')<0&&t.indexOf('adSlots')<0))return t;try{var j=JSON.parse(t);scrub"
            + "(j);if(j.playerResponse)scrub(j.playerResponse);if(j.response&&j.response.playerResponse)scrub(j.res"
            + "ponse.playerResponse);return JSON.stringify(j);}catch(e){return t;}}function clean(o){if(!o||typeof "
            + "o!=='object')return;scrub(o);if(o.playerResponse)scrub(o.playerResponse);}var of=window.fetch;if(of)"
            + "{window.fetch=function(input,init){var url='';try{url=typeof input==='string'?input:(input&&input.ur"
            + "l)||'';}catch(e){}var p=of.apply(this,arguments);if(url.indexOf('/youtubei/v1/player')<0)return p;re"
            + "turn p.then(function(r){try{return r.clone().text().then(function(t){var s=scrubJson(t);if(s===t)ret"
            + "urn r;return new Response(s,{status:r.status,statusText:r.statusText,headers:r.headers});}).catch(fu"
            + "nction(){return r;});}catch(e){return r;}});};}var xo=XMLHttpRequest.prototype.open,xs=XMLHttpReques"
            + "t.prototype.send;XMLHttpRequest.prototype.open=function(m,u){try{this.__emU=u;}catch(e){}return xo.a"
            + "pply(this,arguments);};XMLHttpRequest.prototype.send=function(){var s=this;try{if(s.__emU&&s.__emU.i"
            + "ndexOf('/youtubei/v1/player')>=0){s.addEventListener('readystatechange',function(){if(s.readyState!="
            + "=4)return;try{var t=s.responseText;var c=scrubJson(t);if(c!==t){Object.defineProperty(s,'responseTex"
            + "t',{value:c,configurable:true});Object.defineProperty(s,'response',{value:c,configurable:true});}}ca"
            + "tch(e){}});}}catch(e){}return xs.apply(this,arguments);};var css='ytm-promoted-sparkles-web-renderer"
            + ",ytm-promoted-video-renderer,ytm-promoted-item-renderer,ytm-companion-slot-renderer,#player-ads,ytd-"
            + "promoted-sparkles-web-renderer,ytd-promoted-video-renderer,ytd-display-ad-renderer,ytd-ad-slot-rende"
            + "rer,ytd-in-feed-ad-layout-renderer,.ytp-ad-module,.ytp-ad-overlay-container,.ytp-ad-text-overlay,.yt"
            + "p-ad-image-overlay{display:none!important;}';function style(){if(document.getElementById('em-yt-css'"
            + "))return;var s=document.createElement('style');s.id='em-yt-css';s.textContent=css;(document.head||do"
            + "cument.documentElement||document).appendChild(s);}function sweep(){try{clean(window.ytInitialPlayerR"
            + "esponse);}catch(e){}try{var els=document.querySelectorAll('ytm-promoted-sparkles-web-renderer,ytm-pr"
            + "omoted-video-renderer,ytm-promoted-item-renderer,ytd-display-ad-renderer,ytd-ad-slot-renderer,ytd-in"
            + "-feed-ad-layout-renderer,#player-ads,ytm-companion-slot-renderer');for(var i=0;i<els.length;i++){els"
            + "[i].remove();}}catch(e){}}function skipAd(){try{var p=document.querySelector('.html5-video-player.ad"
            + "-showing');if(!p)return;var b=p.querySelectorAll('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.yt"
            + "p-ad-overlay-close-button');for(var i=0;i<b.length;i++){try{b[i].click();}catch(e){}}var v=document."
            + "querySelector('video');if(v&&v.duration&&isFinite(v.duration)&&v.currentTime<v.duration-0.4){v.curre"
            + "ntTime=v.duration;}}catch(e){}}var sbId='',sbSeg=[];function sbLoad(){try{var m=location.href.match("
            + "/[?&]v=([A-Za-z0-9_-]{11})/);var id=m?m[1]:'';if(!id||id===sbId)return;sbId=id;sbSeg=[];fetch('https"
            + "://sponsor.ajay.app/api/skipSegments?videoID='+id+'&categories='+encodeURIComponent('[\"sponsor\",\""
            + "selfpromo\",\"interaction\"]')).then(function(r){return r.ok?r.json():[];}).then(function(list){for("
            + "var i=0;i<list.length;i++){var s=list[i].segment;if(s&&s.length===2)sbSeg.push(s);}}).catch(function"
            + "(){});}catch(e){}}function sbSkip(){try{if(!sbSeg.length)return;var v=document.querySelector('video'"
            + ");if(!v||v.paused)return;for(var i=0;i<sbSeg.length;i++){var s=sbSeg[i];if(v.currentTime>=s[0]&&v.cu"
            + "rrentTime<s[1]-0.2){v.currentTime=s[1]+0.05;break;}}}catch(e){}}style();if(document.readyState==='lo"
            + "ading'){document.addEventListener('DOMContentLoaded',function(){style();sweep();});}try{setInterval("
            + "function(){sweep();skipAd();sbLoad();sbSkip();},800);}catch(e){}})();"
            + ";";
}
