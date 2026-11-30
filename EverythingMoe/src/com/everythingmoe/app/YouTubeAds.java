package com.everythingmoe.app;

import android.webkit.WebView;

import java.util.Locale;

/**
 * YouTube ads come from the same hosts as the video, so the host lists cannot catch them.
 * Their breaks arrive inside the player response and as promoted blocks in the page, so both
 * are stripped: the response is cleaned as it is read and the promoted cards are removed as
 * they appear.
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
            + "rer,ytd-in-feed-ad-layout-renderer,.ytp-ad-module,.ytp-ad-overlay-container{display:none!important;}"
            + "';function style(){if(document.getElementById('em-yt-css'))return;var s=document.createElement('styl"
            + "e');s.id='em-yt-css';s.textContent=css;(document.head||document.documentElement||document).appendChi"
            + "ld(s);}function sweep(){try{clean(window.ytInitialPlayerResponse);}catch(e){}try{var els=document.qu"
            + "erySelectorAll('ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,ytm-promoted-item-ren"
            + "derer,ytd-display-ad-renderer,ytd-ad-slot-renderer,ytd-in-feed-ad-layout-renderer,#player-ads');for("
            + "var i=0;i<els.length;i++){els[i].remove();}}catch(e){}try{var b=document.querySelectorAll('.ytp-ad-s"
            + "kip-button,.ytp-ad-skip-button-modern');for(var j=0;j<b.length;j++){b[j].click();}}catch(e){}}style("
            + ");if(document.readyState==='loading'){document.addEventListener('DOMContentLoaded',function(){style("
            + ");sweep();});}try{setInterval(sweep,1000);}catch(e){}})();"
            + ";";
}
