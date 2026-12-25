/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
(function () {
  if (window.__cryndalShieldActive) return;
  window.__cryndalShieldActive = true;

  var isCrossOriginFrame = false;
  try {
    isCrossOriginFrame = (window.self !== window.top) && (window.top.location.origin !== window.location.origin);
  } catch (e) {
    isCrossOriginFrame = (window.self !== window.top);
  }

  var origOpen = window.open;
  if (typeof origOpen === 'function') {
    window.open = function (url, target, features) {
      var u = '';
      try { u = url ? String(url) : ''; } catch (e) { u = ''; }
      var activeGesture = false;
      try {
        activeGesture = !!(navigator.userActivation && navigator.userActivation.isActive);
      } catch (e) {
        activeGesture = false;
      }
      var shouldBlock = false;
      var reason = '';
      if (isCrossOriginFrame && u && /^https?:\/\//i.test(u)) {
        shouldBlock = true;
        reason = 'Cross-origin iframe window.open';
      } else if (!activeGesture && u && /^https?:\/\//i.test(u)) {
        shouldBlock = true;
        reason = 'Scripted popup without user gesture';
      } else if (u === '' || u === 'about:blank') {
        if (!activeGesture || isCrossOriginFrame) {
          shouldBlock = true;
          reason = 'Blank popunder blocked';
        }
      }
      if (shouldBlock) {
        try {
          if (window.BBShield && typeof window.BBShield.onPopupBlocked === 'function') {
            var tok = (typeof __bbTok === 'string') ? __bbTok : '';
            window.BBShield.onPopupBlocked(tok, u, reason);
          }
        } catch (e) {}
        return null;
      }
      return origOpen.apply(window, arguments);
    };
  }

  // Neutralize common popunder/anti-adblock window property traps safely
  try {
    if (!('__cryndalAdblockNoop' in window)) {
      window.__cryndalAdblockNoop = true;
      var noop = function () {};
      var fakeAdFlag = function () { return false; };
      ['popunder', 'betterJsPop'].forEach(function (name) {
        try {
          if (typeof window[name] === 'function') window[name] = noop;
        } catch (e) {}
      });
      try {
        if (window.canRunAds === undefined) {
          Object.defineProperty(window, 'canRunAds', { get: function () { return true; }, configurable: true });
        }
        if (window.adblockDetector === undefined) {
          Object.defineProperty(window, 'adblockDetector', { value: { check: fakeAdFlag }, configurable: true });
        }
      } catch (e) {}
    }
  } catch (e) {}
})();
