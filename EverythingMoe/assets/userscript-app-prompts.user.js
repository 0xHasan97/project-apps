// ==UserScript==
// @name         App prompt hider
// @namespace    https://github.com/0xHasan97/project-apps
// @version      2.4
// @description  Hides the TikTok and Threads app-install sheets so the website stays usable.
// @author       EverythingMoe
// @match        *://*.tiktok.com/*
// @match        *://*.threads.com/*
// @match        *://*.threads.net/*
// @run-at       document-start
// @grant        none
// ==/UserScript==

(function () {
  "use strict";

  // Wording the sites use inside their app-install sheets.
  var PHRASES = [
    "get the full app experience",
    "get the full experience on the app",
    "thread on threads",
    "conversations are better in the app",
    "unlock more features and see what people are talking about",
    "try out more features"
  ];

  // Button labels that only appear in an app-install sheet, never in a login form.
  var LABELS = [
    "open app", "open in app", "open tiktok", "open in tiktok",
    "open threads", "open in threads", "get the app", "get app",
    "install app", "download app", "continue in app", "use the app"
  ];

  var DIALOGS = "[role=\"dialog\"],[aria-modal=\"true\"],[class*=\"Modal\"],[class*=\"modal\"],[class*=\"Sheet\"],[class*=\"sheet\"]";
  var APP_LINK = /play\.google\.com|apps\.apple\.com|itunes\.apple\.com|app\.link|instagram\.com\/app|threads\.net\/app/i;
  var PAGE_SHELL = /fixedpage|pagecontainer|appcontainer|rootcontainer/i;

  function clean(value) {
    return (value || "").replace(/[\u2018\u2019]/g, "'").replace(/\s+/g, " ").trim().toLowerCase();
  }

  function visible(el) {
    if (!el || !el.getBoundingClientRect) { return false; }
    var box = el.getBoundingClientRect();
    if (box.width < 40 || box.height < 30) { return false; }
    var style = getComputedStyle(el);
    return style.display !== "none" && style.visibility !== "hidden" && style.opacity !== "0";
  }

  function hasPromoMarker(el) {
    var links = el.querySelectorAll("a[href],button,[role=\"button\"]");
    for (var i = 0; i < links.length; i++) {
      var link = links[i];
      var href = link.getAttribute("href") || "";
      if (href && APP_LINK.test(href)) { return true; }
      var label = clean(link.innerText || link.textContent);
      for (var j = 0; j < LABELS.length; j++) {
        if (label === LABELS[j]) { return true; }
      }
    }
    return false;
  }

  function hasPhrase(el) {
    var text = clean(el.textContent);
    if (!text || text.length > 600) { return false; }
    for (var i = 0; i < PHRASES.length; i++) {
      if (text.indexOf(PHRASES[i]) >= 0) { return true; }
    }
    return false;
  }

  // Credentials mean this is the site's own login dialog, which has to stay.
  function isLogin(el) {
    if (el.querySelector("input[type=\"password\"],input[type=\"email\"],input[name=\"username\"]")) { return true; }
    var text = clean(el.textContent);
    return text.indexOf("forgot password") >= 0 || text.indexOf("sign in with google") >= 0;
  }

  function isPromo(el) {
    if (!el || !el.isConnected) { return false; }
    if (isLogin(el)) { return false; }
    return hasPromoMarker(el) || hasPhrase(el);
  }

  function parentOf(node) {
    if (node.parentElement) { return node.parentElement; }
    var parent = node.parentNode;
    return parent && parent.host ? parent.host : null;
  }

  // The sheet sits in the overlay that also paints the dimmed backdrop, so hiding
  // the wrapper clears both. Never climb into the page shell or into any player.
  function shellFor(el) {
    var best = el;
    var node = parentOf(el);
    for (var i = 0; node && node !== document.body && i < 12; i++, node = parentOf(node)) {
      if (node.querySelector("video,canvas")) { break; }
      if (clean(node.textContent).length > 900) { break; }
      if (!visible(node)) { break; }
      var name = (node.className && node.className.toString ? node.className.toString() : "") + " " + (node.id || "");
      if (PAGE_SHELL.test(name)) { break; }
      var style = getComputedStyle(node);
      if (style.position === "static") { break; }
      var box = node.getBoundingClientRect();
      if (box.width < 40 || box.height < 30) { break; }
      best = node;
    }
    return best;
  }

  function alpha(color) {
    var parts = /rgba?\(([^)]+)\)/.exec(color || "");
    if (!parts) { return 0; }
    var values = parts[1].split(",");
    return values.length > 3 ? parseFloat(values[3]) : 1;
  }

  // The dimmed backdrop lives beside the sheet, not inside it, so it survives the
  // sheet being hidden. It is only ever paint: blank, full-screen and semi-opaque.
  function clearScrims(force) {
    if (!document.body) { return false; }
    var all = document.body.querySelectorAll("div,section,aside");
    var cleared = false;
    for (var i = 0; i < all.length; i++) {
      var el = all[i];
      if (!visible(el) || el.querySelector("video,canvas")) { continue; }
      var style = getComputedStyle(el);
      if (style.position !== "fixed" && style.position !== "absolute") { continue; }
      var box = el.getBoundingClientRect();
      if (box.width < innerWidth * 0.6 || box.height < innerHeight * 0.5) { continue; }
      if (clean(el.textContent).length > 40) { continue; }
      var name = (el.className && el.className.toString ? el.className.toString() : "") + " " + (el.id || "");
      if (PAGE_SHELL.test(name)) { continue; }
      var named = /mask|backdrop|scrim|overlay|dimmer/i.test(name);
      if (!named) {
        if (!force || el.children.length > 3 || alpha(style.backgroundColor) < 0.15) { continue; }
      }
      if (named) {
        el.style.setProperty("display", "none", "important");
      } else {
        el.style.setProperty("background-color", "transparent", "important");
        el.style.setProperty("backdrop-filter", "none", "important");
        el.style.setProperty("pointer-events", "none", "important");
      }
      cleared = true;
    }
    return cleared;
  }

  function unlock() {
    if (document.body) {
      document.body.style.setProperty("overflow", "auto", "important");
      document.body.style.setProperty("pointer-events", "auto", "important");
    }
    if (document.documentElement) {
      document.documentElement.style.setProperty("overflow", "auto", "important");
    }
  }

  // A hidden sheet is released again if the site reuses the same box for a login
  // dialog, so the user can still sign in on the website itself.
  var tracked = [];

  function track(node, shell) {
    if (!shell) { return; }
    for (var i = 0; i < tracked.length; i++) {
      if (tracked[i].shell === shell) {
        tracked[i].node = node;
        return;
      }
    }
    tracked.push({ node: node, shell: shell, display: shell.style.display || "" });
  }

  function release(rec) {
    rec.shell.style.removeProperty("display");
    if (rec.display) {
      rec.shell.style.display = rec.display;
    }
  }

  function fromText(root) {
    var found = null;
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null, false);
    var node;
    while ((node = walker.nextNode())) {
      var text = clean(node.nodeValue);
      if (!text || text.length > 200) { continue; }
      var match = false;
      for (var i = 0; i < PHRASES.length; i++) {
        if (text.indexOf(PHRASES[i]) >= 0) { match = true; break; }
      }
      if (!match) { continue; }
      var inside = parentOf(node);
      if (inside) {
        track(inside, shellFor(inside));
        found = inside;
      }
    }
    var hosts = root.querySelectorAll ? root.querySelectorAll("*") : [];
    for (var h = 0; h < hosts.length; h++) {
      if (hosts[h].shadowRoot) { fromText(hosts[h].shadowRoot); }
    }
    return found;
  }

  function tick() {
    if (!document.body) { return; }
    var hit = false;
    for (var i = tracked.length - 1; i >= 0; i--) {
      var rec = tracked[i];
      if (!isPromo(rec.node)) {
        if (rec.node && rec.node.isConnected) { release(rec); }
        tracked.splice(i, 1);
      }
    }
    var candidates = document.querySelectorAll(DIALOGS);
    for (var j = 0; j < candidates.length; j++) {
      var el = candidates[j];
      if (!visible(el) || el.querySelector("video,canvas")) { continue; }
      if (!isPromo(el)) { continue; }
      track(el, shellFor(el));
      hit = true;
    }
    for (var k = 0; k < tracked.length; k++) {
      tracked[k].shell.style.setProperty("display", "none", "important");
    }
    if (hit || tracked.length > 0) {
      if (clearScrims(hit)) { hit = true; }
      unlock();
    }
  }

  // "Open app" buttons in a site header lead to a link this browser turns straight
  // back into the website, so they only reload the page. They are hidden instead.
  var APP_TEXT = /^(open|get|install|download|continue in|use|try)\s+(the\s+)?(app|tiktok|threads|instagram|facebook|messenger|zoom|x|twitter)\b/i;
  var APP_HREF = /^(intent|market|snssdk|tiktok|instagram|barcelona|threads|fb|fb-messenger|zoomus|zoommtg|twitter|x|whatsapp|tg):/i;

  function hideAppButtons() {
    if (!document.body) { return false; }
    var found = false;
    var nodes = document.querySelectorAll("a[href],button,[role=\"button\"]");
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (el.getAttribute("data-em-app") === "1") { continue; }
      var href = el.getAttribute("href") || "";
      var text = clean(el.innerText || el.textContent);
      var byLink = href && APP_HREF.test(href);
      if (!byLink && !(text && text.length <= 24 && APP_TEXT.test(text))) { continue; }
      var box = el.getBoundingClientRect();
      if (box.width > 300 || box.height > 90) { continue; }
      if (el.querySelector("video,canvas,input")) { continue; }
      el.setAttribute("data-em-app", "1");
      el.style.setProperty("display", "none", "important");
      found = true;
    }
    return found;
  }

  // Walking every text node is far more expensive, so it runs less often.
  function heavy() {
    if (!document.body) { return; }
    var node = null;
    try { node = fromText(document.body); } catch (ignored) {}
    hideAppButtons();
    if (node) {
      for (var k = 0; k < tracked.length; k++) {
        tracked[k].shell.style.setProperty("display", "none", "important");
      }
      clearScrims(true);
      unlock();
    }
  }

  var queued = false;
  function schedule() {
    if (queued) { return; }
    queued = true;
    setTimeout(function () { queued = false; tick(); }, 120);
  }

  function start() {
    if (!document.documentElement) {
      document.addEventListener("DOMContentLoaded", start);
      return;
    }
    try {
      new MutationObserver(schedule).observe(document.documentElement, {
        childList: true, subtree: true,
        attributes: true, attributeFilter: ["class", "style", "aria-hidden"]
      });
    } catch (ignored) {}
    tick();
    setTimeout(tick, 500);
    setTimeout(tick, 1500);
    setInterval(tick, 1000);
    setInterval(heavy, 2500);
  }

  start();
})();