package com.everythingmoe.app;

/** Reader mode: one small script that strips the page around the article; run again to undo. */
final class BrowserReader {

    private BrowserReader() {
    }

    static String script() {
        return "(function(){"
                + "var id='em-reader-style';var old=document.getElementById(id);"
                + "if(old){old.parentNode.removeChild(old);return 'Reader off';}"
                + "var css='body{background:#ffffff!important;color:#111111!important;}'"
                + "+'nav,header,footer,aside,[role=navigation],.sidebar,.ads,.ad{display:none!important;}'"
                + "+'article,main,[role=main]{max-width:720px!important;margin:0 auto!important;'"
                + "padding:18px!important;font-size:18px!important;line-height:1.6!important;}'"
                + "+'img,video{max-width:100%!important;height:auto!important;}'"
                + "+'p,li,h1,h2,h3,h4,span,div{color:#111111!important;}'"
                + "+'a{color:#0645ad!important;}';"
                + "var s=document.createElement('style');s.id=id;s.textContent=css;"
                + "document.head.appendChild(s);return 'Reader on';})()";
    }
}
