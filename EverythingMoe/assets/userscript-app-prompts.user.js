// ==UserScript==
// @name         App prompt hider
// @namespace    https://github.com/0xHasan97/project-apps
// @version      1.2
// @description  Hides the TikTok and Threads app-install sheets so the web page stays usable.
// @author       EverythingMoe
// @match        *://*.tiktok.com/*
// @match        *://*.threads.com/*
// @match        *://*.threads.net/*
// @run-at       document-start
// @grant        none
// ==/UserScript==

(function () {
  "use strict";

  var host = (location.hostname || "").toLowerCase();
  var tiktok = /(^|\.)tiktok\.com$/.test(host);
  var threads = /(^|\.)threads\.(com|net)$/.test(host);
  if (!tiktok && !threads) {
    return;
  }

  var THREADS_TEXT = [
    "get the full app experience",
    "thread on threads",
    "get the full experience on threads",
    "conversations are better in the app",
    "there's more to do, see, and chat about in the app",
    "unlock more features and see what people are talking about right now"
  ];
  var scheduled = false;

  function clean(value) {
    return (value || "")
      .replace(/[\u2018\u2019]/g, "'")
      .replace(/\s+/g, " ")
      .trim()
      .toLowerCase();
  }

  function visible(el) {
    if (!el || !el.getBoundingClientRect) {
      return false;
    }
    var box = el.getBoundingClientRect();
    if (box.width < 2 || box.height < 2) {
      return false;
    }
    var style = getComputedStyle(el);
    return style.display !== "none" && style.visibility !== "hidden" && style.opacity !== "0";
  }

  function hide(el) {
    if (!el || el.__emAppPrompt) {
      return;
    }
    el.__emAppPrompt = 1;
    el.style.setProperty("display", "none", "important");
  }

  function unlock() {
    var body = document.body;
    var root = document.documentElement;
    if (body) {
      body.classList.remove("hidden");
      body.style.setProperty("overflow", "auto", "important");
    }
    if (root) {
      root.style.setProperty("overflow", "auto", "important");
    }
  }

  // A sheet can be a dialog, a fixed overlay or an absolutely placed panel.
  // Climb from the text to the widest fixed/absolute ancestor that still sits
  // inside the page, and stop before the page itself.
  function overlayFor(el) {
    var node = el;
    for (var i = 0; node && node !== document.body && i < 18; i++, node = node.parentElement) {
      var role = (node.getAttribute("role") || "").toLowerCase();
      var modal = (node.getAttribute("aria-modal") || "").toLowerCase();
      if (role === "dialog" || modal === "true") {
        return node;
      }
      var style = getComputedStyle(node);
      var box = node.getBoundingClientRect();
      if (style.position === "fixed" && box.width >= innerWidth * 0.6 && box.height >= 100) {
        return node;
      }
      if (style.position === "absolute" && box.width >= innerWidth * 0.7
          && box.height >= 100 && box.height < innerHeight * 0.9) {
        return node;
      }
    }
    return null;
  }

  function hideTikTok() {
    var found = false;
    var nodes = document.querySelectorAll("div[class*='DivModalContainer'],div[role='dialog']");
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!visible(el)) {
        continue;
      }
      var text = clean(el.innerText || el.textContent);
      if (text.indexOf("get the full app experience") < 0) {
        continue;
      }
      if (text.indexOf("open tiktok") < 0 && text.indexOf("not now") < 0) {
        continue;
      }
      hide(el);
      found = true;
    }
    if (found) {
      var masks = document.querySelectorAll("div[class*='DivModalMask']");
      for (var j = 0; j < masks.length; j++) {
        if (visible(masks[j])) {
          hide(masks[j]);
        }
      }
      unlock();
    }
    return found;
  }

  function hideThreads() {
    if (!document.body) {
      return false;
    }
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null, false);
    var found = false;
    var node;
    while ((node = walker.nextNode())) {
      var text = clean(node.nodeValue);
      if (!text || text.length > 220) {
        continue;
      }
      for (var i = 0; i < THREADS_TEXT.length; i++) {
        if (text.indexOf(THREADS_TEXT[i]) >= 0) {
          var sheet = overlayFor(node.parentElement);
          if (sheet) {
            hide(sheet);
            found = true;
          }
          break;
        }
      }
    }
    if (found) {
      unlock();
    }
    return found;
  }

  function tick() {
    if (tiktok) {
      hideTikTok();
    } else {
      hideThreads();
    }
  }

  function schedule() {
    if (scheduled) {
      return;
    }
    scheduled = true;
    setTimeout(function () {
      scheduled = false;
      tick();
    }, 100);
  }

  function start() {
    var root = document.documentElement;
    if (!root) {
      document.addEventListener("DOMContentLoaded", start);
      return;
    }
    new MutationObserver(schedule).observe(root, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ["class", "style", "role", "aria-modal"]
    });
    tick();
    setInterval(tick, 1500);
  }

  start();
})();
