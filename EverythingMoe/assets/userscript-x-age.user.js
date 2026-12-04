// ==UserScript==
// @name         X age verification bypass
// @namespace    https://github.com/0xHasan97/project-apps
// @version      1.1
// @description  Removes X/Twitter AgeVerificationPrompt responses and turns off the age assurance feature switches.
// @author       EverythingMoe
// @match        *://*.x.com/*
// @match        *://*.twitter.com/*
// @run-at       document-start
// @grant        none
// ==/UserScript==

(function () {
  "use strict";

  var TOKEN = "AgeVerificationPrompt";
  var API = /\/i\/api\/(?:graphql|1\.1|2)\/|^https?:\/\/api\.(?:x|twitter)\.com\//i;
  var SWITCH = "rweb_age_assurance_flow_enabled";

  function isApi(url) {
    return typeof url === "string" && API.test(url);
  }

  function clean(text) {
    return typeof text === "string" && text.indexOf(TOKEN) >= 0
      ? text.split(TOKEN).join("") : text;
  }

  function forcePath(root, path) {
    try {
      if (!root || typeof root !== "object") {
        return;
      }
      var node = root;
      for (var i = 0; i < path.length; i++) {
        var key = path[i];
        if (i === path.length - 1) {
          var leaf = node[key];
          if (leaf && typeof leaf === "object") {
            leaf.value = false;
          } else {
            node[key] = { value: false };
          }
          return;
        }
        if (!node[key] || typeof node[key] !== "object") {
          node[key] = {};
        }
        node = node[key];
      }
    } catch (ignored) {}
  }

  function patchState(state) {
    try {
      if (!state || typeof state !== "object") {
        return;
      }
      forcePath(state, ["featureSwitch", "defaultConfig", SWITCH]);
      forcePath(state, ["featureSwitch", "user", "config", SWITCH]);
    } catch (ignored) {}
  }

  function holdState(name) {
    var current;
    try {
      current = window[name];
      patchState(current);
      var desc = Object.getOwnPropertyDescriptor(window, name);
      if (!desc || desc.configurable) {
        Object.defineProperty(window, name, {
          configurable: true,
          enumerable: true,
          get: function () { return current; },
          set: function (value) { current = value; try { patchState(value); } catch (ignored) {} }
        });
      }
    } catch (ignored) {}
  }

  holdState("INITIAL_STATE");
  holdState("__INITIAL_STATE__");

  var tries = 0;
  var timer = setInterval(function () {
    patchState(window.INITIAL_STATE);
    patchState(window.__INITIAL_STATE__);
    if (++tries >= 40) {
      clearInterval(timer);
    }
  }, 250);
  if (timer && timer.unref) {
    timer.unref();
  }

  var nativeFetch = window.fetch;
  if (typeof nativeFetch === "function") {
    window.fetch = function (input, init) {
      var url = "";
      try {
        url = typeof input === "string" ? input : (input && input.url) || "";
      } catch (ignored) {}
      var pending = nativeFetch.apply(this, arguments);
      if (!isApi(url) || !pending || typeof pending.then !== "function") {
        return pending;
      }
      return pending.then(function (response) {
        try {
          if (!response || response.status === 204 || response.status === 304) {
            return response;
          }
          var type = response.headers && response.headers.get
            ? response.headers.get("content-type") || "" : "";
          if (type && type.indexOf("json") < 0) {
            return response;
          }
          return response.clone().text().then(function (text) {
            if (text.indexOf(TOKEN) < 0) {
              return response;
            }
            var headers = new Headers(response.headers);
            headers["delete"]("content-length");
            headers["delete"]("content-encoding");
            var copy = new Response(clean(text), {
              status: response.status,
              statusText: response.statusText,
              headers: headers
            });
            try {
              Object.defineProperty(copy, "url", { value: response.url });
            } catch (ignored) {}
            return copy;
          }).catch(function () {
            return response;
          });
        } catch (ignored) {
          return response;
        }
      });
    };
  }

  var XHR = window.XMLHttpRequest;
  if (XHR && XHR.prototype && !XHR.prototype.__emXAge) {
    var textDescriptor = Object.getOwnPropertyDescriptor(XHR.prototype, "responseText");
    var responseDescriptor = Object.getOwnPropertyDescriptor(XHR.prototype, "response");
    var nativeOpen = XHR.prototype.open;
    var nativeSend = XHR.prototype.send;

    XHR.prototype.open = function (method, url) {
      try {
        this.__emXAgeUrl = String(url);
      } catch (ignored) {}
      return nativeOpen.apply(this, arguments);
    };

    XHR.prototype.send = function () {
      var xhr = this;
      if (isApi(xhr.__emXAgeUrl)) {
        if (textDescriptor && textDescriptor.get) {
          try {
            Object.defineProperty(xhr, "responseText", {
              configurable: true,
              get: function () {
                return clean(textDescriptor.get.call(this));
              }
            });
          } catch (ignored) {}
        }
        if (responseDescriptor && responseDescriptor.get) {
          try {
            Object.defineProperty(xhr, "response", {
              configurable: true,
              get: function () {
                var value = responseDescriptor.get.call(this);
                if (typeof value === "string") {
                  return clean(value);
                }
                if (value && typeof value === "object") {
                  try {
                    var text = JSON.stringify(value);
                    if (text.indexOf(TOKEN) >= 0) {
                      return JSON.parse(clean(text));
                    }
                  } catch (ignored) {}
                }
                return value;
              }
            });
          } catch (ignored) {}
        }
      }
      return nativeSend.apply(this, arguments);
    };

    try {
      Object.defineProperty(XHR.prototype, "__emXAge", { value: true });
    } catch (ignored) {}
  }

  try {
    window.__emXAge = true;
  } catch (ignored) {}
})();
