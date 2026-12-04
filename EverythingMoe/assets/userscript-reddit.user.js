// ==UserScript==
// @name         Remove Reddit Login Requirement
// @namespace    socuul.reddit_rem_loginreq
// @version      1.1.0
// @description  Remove Reddit's mature-content and login prompts.
// @author       SoCuul
// @license      MIT
// @match        http://*.reddit.com/*
// @match        https://*.reddit.com/*
// @icon         https://reddit.com/favicon.ico
// @grant        GM_addStyle
// @grant        GM_cookie
// @run-at       document-start
// @downloadURL  https://raw.githubusercontent.com/0xHasan97/project-apps/main/EverythingMoe/assets/userscript-reddit.user.js
// @updateURL    https://raw.githubusercontent.com/0xHasan97/project-apps/main/EverythingMoe/assets/userscript-reddit.user.js
// ==/UserScript==

// Patched build maintained by EverythingMoe. Upstream by SoCuul, MIT licensed:
// https://greasyfork.org/en/scripts/463802-remove-reddit-login-requirement

(function () {
    "use strict";

    var cookieName = "over18";

    function stripScrollLock() {
        try {
            var body = document.body;
            if (!body) {
                return;
            }
            body.classList.remove("rpl-scroll-lock");
            var style = body.getAttribute("style");
            if (!style) {
                return;
            }
            var next = style
                    .replace(/pointer-events\s*:\s*none\s*;?/gi, "")
                    .replace(/overflow\s*:\s*hidden\s*;?/gi, "");
            if (next !== style) {
                if (next.trim().length === 0) {
                    body.removeAttribute("style");
                } else {
                    body.setAttribute("style", next);
                }
            }
        } catch (ignored) {}
    }

    function clearSidebarBlur() {
        try {
            var mainContent = document.querySelector(".sidebar-grid");
            if (!mainContent) {
                return;
            }
            var style = mainContent.getAttribute("style");
            if (style && /filter\s*:\s*blur\(4px\)/i.test(style)) {
                var next = style.replace(/filter\s*:\s*blur\(4px\)\s*;?/gi, "");
                if (next.trim().length === 0) {
                    mainContent.removeAttribute("style");
                } else {
                    mainContent.setAttribute("style", next);
                }
            }
        } catch (ignored) {}
    }

    function removeOverlays() {
        try {
            var overlays = [
                document.querySelectorAll('[class*="xpromo" i][class*="modal" i]'),
                document.querySelectorAll("#blocking-modal-contents:has(.text-category-nsfw)"),
                document.querySelectorAll("#nsfw-qr-dialog"),
                document.querySelectorAll('div[style*="position: fixed"][style*="inset: 0px"][style*="backdrop-filter: blur(4px)"]'),
                document.querySelectorAll("faceplate-modal:has(> div.text-category-nsfw)")
            ];
            overlays.forEach(function (list) {
                Array.prototype.forEach.call(list, function (element) {
                    element.remove();
                });
            });

            // Reddit now uses a bottom sheet for the mature-content prompt.
            var sheets = document.querySelectorAll(
                    '[class*="xpromo" i][class*="bottom-sheet" i], .rpl-bottom-sheet.configured-xpromo');
            Array.prototype.forEach.call(sheets, function (sheet) {
                var text = (sheet.shadowRoot ? sheet.shadowRoot.textContent : "")
                        + (sheet.textContent || "");
                if (/mature content|nsfw|adult content|not intended for minors/i.test(text)) {
                    sheet.remove();
                }
            });

            Array.prototype.forEach.call(
                    document.querySelectorAll("xpromo-nsfw-blocking-container"),
                    function (container) {
                        var prompt = container.shadowRoot
                                && container.shadowRoot.querySelector(".prompt");
                        if (prompt) {
                            prompt.style = "display: none !important";
                        }
                    });

            Array.prototype.forEach.call(
                    document.querySelectorAll("shreddit-blurred-container"),
                    function (container) {
                        try {
                            if (!container.isNsfwAllowed) {
                                container.isNsfwAllowed = true;
                            }
                            if (typeof container.handleClick === "function") {
                                container.handleClick();
                            }
                        } catch (ignored) {}
                    });

            Array.prototype.forEach.call(
                    document.querySelectorAll("shreddit-embed[data-embed-obscured-deferred]"),
                    function (container) {
                        try {
                            if (!container.html) {
                                return;
                            }
                            var fragment = document.createRange()
                                    .createContextualFragment(container.html);
                            container.replaceWith(fragment);
                        } catch (ignored) {}
                    });

            Array.prototype.forEach.call(
                    document.querySelectorAll("devvit2-custom-post"),
                    function (container) {
                        try {
                            var dialog = container.querySelector("devvit2-surface")
                                    && container.querySelector("devvit2-surface").shadowRoot
                                    && container.querySelector("devvit2-surface").shadowRoot
                                            .querySelector("devvit2-dialog");
                            var card = dialog && dialog.querySelector("devvit2-modal-card");
                            var gate = card && card.querySelector("devvit2-blur-gate");
                            if (gate) {
                                gate.remove();
                            }
                        } catch (ignored) {}
                    });
        } catch (ignored) {}

        stripScrollLock();
        clearSidebarBlur();
    }

    try {
        if (typeof GM_cookie !== "undefined" && GM_cookie && GM_cookie.list) {
            GM_cookie.list({ name: cookieName }, function (cookies) {
                var domains = ["reddit.com", "www.reddit.com"];
                domains.forEach(function (domain) {
                    try {
                        GM_cookie.set({
                            name: "over18",
                            value: "true",
                            domain: domain,
                            path: "/",
                            httpOnly: false
                        });
                    } catch (ignored) {}
                });
                if (cookies && cookies.length) {
                    return;
                }
                var attempted = false;
                try {
                    attempted = sessionStorage.getItem("em-over18-reloaded") === "1";
                } catch (ignored) {}
                if (!attempted) {
                    try {
                        sessionStorage.setItem("em-over18-reloaded", "1");
                    } catch (ignored) {}
                    location.reload();
                }
            });
        }
    } catch (ignored) {}

    var scheduled = false;
    function scheduleSweep() {
        if (scheduled) {
            return;
        }
        scheduled = true;
        setTimeout(function () {
            scheduled = false;
            removeOverlays();
        }, 50);
    }

    try {
        var observer = new MutationObserver(scheduleSweep);
        observer.observe(document, { subtree: true, childList: true });
        scheduleSweep();
    } catch (ignored) {}
})();
