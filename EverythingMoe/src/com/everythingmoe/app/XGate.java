package com.everythingmoe.app;

import android.webkit.WebView;

/**
 * X blocks logged-out readers from age-restricted profiles and keeps offering its
 * app over the web page. This runs on every X page: it removes the app sheet and,
 * when X shows the age gate for a profile, asks the app to open that profile in
 * the reader built on the public FxEmbed API. Normal profiles are left untouched.
 */
final class XGate {

    static boolean matches(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase();
        return lower.startsWith("https://x.com/") || lower.startsWith("https://www.x.com/")
                || lower.startsWith("https://twitter.com/")
                || lower.startsWith("https://www.twitter.com/")
                || lower.startsWith("https://mobile.twitter.com/");
    }

    static void inject(WebView web) {
        if (web == null) return;
        web.evaluateJavascript(SCRIPT, null);
    }

    /**
     * X builds its pages with script, so a failed boot leaves an empty shell. One
     * reload recovers the page the session was already signed in for.
     */
    static void watchBlank(WebView web) {
        if (web == null) return;
        web.evaluateJavascript(BLANK_JS, null);
    }

    private static final String BLANK_JS =
            "(function(){"
            + "try{"
            + "var n=parseInt(sessionStorage.getItem('__emXReload')||'0',10);"
            + "if(n>=2)return;"
            + "setTimeout(function(){"
            + "var b=document.body;"
            + "if(!b)return;"
            + "var root=document.getElementById('react-root');"
            + "var text=(b.innerText||'').replace(/\\s+/g,'');"
            + "var imgs=b.querySelectorAll('img,svg,video,article').length;"
            + "if(!root||text.length>0||imgs>0)return;"
            + "sessionStorage.setItem('__emXReload',String(n+1));"
            + "location.reload();"
            + "},4000);"
            + "}catch(e){}"
            + "})();";

    private static final String SCRIPT =
            "(function(){"
            + "if(window.__emXGate)return;window.__emXGate=1;"
            + "var timer=0,last=0;"
            + "function hide(){"
            + "var d=document.querySelectorAll('[role=\"dialog\"]'),i,t,e;"
            + "for(i=0;i<d.length;i++){t=(d[i].innerText||'');"
            + "if(t.indexOf('Get the full app experience')>=0"
            + "||t.indexOf('Unlock more features and see what people are talking about')>=0){"
            + "d[i].style.setProperty('display','none','important');}}}"
            + "function profile(){"
            + "var p=location.pathname.replace(/^\\/+|\\/+$/g,'');"
            + "if(!p||p.indexOf('/')>=0)return;"
            + "if(!/^[A-Za-z0-9_]{1,20}$/.test(p))return;"
            + "if(/^(home|explore|notifications|messages|settings|search|login|logout|signup|compose|premium|verified|account|privacy|terms|help|about|download|tos|i)$/i.test(p))return;"
            + "var b=document.body;if(!b)return;"
            + "var t=b.innerText||'';"
            + "if(t.indexOf('Age-restricted account')<0"
            + "&&t.indexOf('Age-restricted adult content')<0)return;"
            + "if(window.__emXOpen)return;window.__emXOpen=1;"
            + "try{if(window.EMApp&&EMApp.openX){EMApp.openX(p,window.__emBridgeToken||'');return;}}catch(e){}"
            + "window.__emXOpen=0;}"
            + "function tick(){hide();profile();}"
            + "function soon(){var n=Date.now();if(n-last<300&&timer)return;last=n;"
            + "if(timer)clearTimeout(timer);"
            + "timer=setTimeout(function(){timer=0;tick();},300);}"
            + "function boot(){hide();profile();"
            + "try{new MutationObserver(soon).observe(document.documentElement,"
            + "{childList:true,subtree:true});}catch(e){}"
            + "setInterval(tick,1500);}"
            + "if(document.readyState==='loading')"
            + "document.addEventListener('DOMContentLoaded',boot);else boot();"
            + "})();";

    private XGate() {
    }
}