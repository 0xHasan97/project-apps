package com.everythingmoe.app;

/**
 * Pages pause their own player when the document turns hidden, which is what the WebView
 * looks like once the activity is off screen, and some players stop on the resize that
 * the floating window causes. Both are hidden from the page while these features are on.
 */
final class StayVisible {

    private StayVisible() {
    }

    static final String SCRIPT = "(function(){\n  if (window.__emStayVisible) { return; }\n  window.__emStayVisible = true;\n  var hide = function (event) { event.stopImmediatePropagation(); };\n  try {\n    Object.defineProperty(document, \"hidden\", { configurable: true, get: function () { return false; } });\n    Object.defineProperty(document, \"visibilityState\", { configurable: true, get: function () { return \"visible\"; } });\n    Object.defineProperty(document, \"webkitHidden\", { configurable: true, get: function () { return false; } });\n    Object.defineProperty(document, \"webkitVisibilityState\", { configurable: true, get: function () { return \"visible\"; } });\n  } catch (error) {}\n  var names = [\"visibilitychange\", \"webkitvisibilitychange\", \"freeze\"];\n  names.forEach(function (name) {\n    window.addEventListener(name, hide, true);\n    document.addEventListener(name, hide, true);\n  });\n  window.addEventListener(\"blur\", hide, true);\n  window.addEventListener(\"resize\", function (event) {\n    if (window.__emBlockResizeUntil && Date.now() < window.__emBlockResizeUntil) {\n      event.stopImmediatePropagation();\n    }\n  }, true);\n})();";

    static void inject(android.webkit.WebView web) {
        web.evaluateJavascript(SCRIPT, null);
    }
}
