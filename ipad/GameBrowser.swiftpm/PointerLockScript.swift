//
//  PointerLockScript.swift
//  Game Browser — the web side of the Pointer Lock bridge.
//
//  What's in here
//  ──────────────
//  • polyfillSource   Injected at document start into EVERY frame (WKUserScript, page world).
//                     Replaces the web Pointer Lock API with one that talks to Swift, turns the
//                     raw GCMouse / GCKeyboard data Swift sends into DOM events, and swallows the
//                     real (trusted) mouse events while locked so games never get double input.
//  • homePageHTML()   Built-in start page (gamebrowser://home): quick-launch tiles + a live
//                     Pointer Lock test pad that shows movementX/Y, buttons, wheel and keys.
//  • GameBrowserSchemeHandler  Serves gamebrowser:// pages.
//
//  Bridge protocol
//  ───────────────
//  JS → Swift  (window.webkit.messageHandlers.pointerLock.postMessage)
//      { type: "request", forced: Bool, fid: String }   page called requestPointerLock()
//      { type: "exit", fid: String }                    page called exitPointerLock() / unloaded
//      `fid` is a random per-frame id so Swift can tell frames apart.
//
//  Swift → JS  (evaluateJavaScript in the locked frame, page world)
//      __ipl.native(locked, userInitiated)   native lock engaged / released
//      __ipl.m(dx, dy)                       mouse movement (already scaled, Y already flipped)
//      __ipl.b(button, down)                 0 left · 1 middle · 2 right · 3 back · 4 forward
//      __ipl.w(dx, dy)                       wheel, in pixels
//      __ipl.k(hidUsage, down)               hardware key (USB HID usage code)
//      __ipl.force()                         lock the element under the screen centre
//      __ipl.cfg({ rawKeyboard })            live settings update
//

import Foundation
import WebKit

enum PointerLockScript {

    /// Name of the WKScriptMessageHandler the polyfill posts to.
    static let messageHandlerName = "pointerLock"

    /// Desktop Safari (macOS) user agent, so cloud-gaming and web-game sites serve their
    /// keyboard-and-mouse builds instead of touch builds.
    static let desktopUserAgent =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"

    /// Builds the user script with the current settings baked in.
    static func userScript(rawKeyboard: Bool, desktopMode: Bool) -> WKUserScript {
        let config = "{\"rawKeyboard\":\(rawKeyboard),\"desktopMode\":\(desktopMode)}"
        let source = polyfillSource.replacingOccurrences(of: "__IPL_CONFIG__", with: config)
        return WKUserScript(source: source,
                            injectionTime: .atDocumentStart,
                            forMainFrameOnly: false,   // games often live in iframes (itch.io, portals)
                            in: .page)                 // must be the page world to patch page prototypes
    }

    // MARK: - JavaScript polyfill

    static let polyfillSource = #"""
(function () {
  'use strict';
  if (window.__ipl) { return; }

  var CFG = __IPL_CONFIG__;
  var mh = window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.pointerLock;
  if (!mh) { return; }

  var FID = Math.random().toString(36).slice(2) + Date.now().toString(36);
  var rawKeyboard = !!CFG.rawKeyboard;

  function post(msg) {
    msg.fid = FID;
    msg.top = (window === window.top);
    try { mh.postMessage(msg); } catch (e) { /* handler gone (page unloading) */ }
  }
  function now() { return (window.performance && performance.now) ? performance.now() : Date.now(); }
  function define(obj, name, desc) {
    if (!obj) { return; }
    desc.configurable = true;
    if ('value' in desc) { desc.writable = true; }
    try { Object.defineProperty(obj, name, desc); } catch (e) { /* non-configurable on this engine */ }
  }

  // ───────────────────────── State ─────────────────────────
  var lockEl = null;          // current document.pointerLockElement
  var requestedEl = null;     // element waiting for Swift to confirm the lock
  var pending = [];           // promises returned by requestPointerLock()
  var pendingTimer = 0;
  var userExitAt = 0;         // when the USER (Esc / unlock button) last left pointer lock
  var lastGestureAt = 0;      // last trusted click / key / tap
  var lastX = -1, lastY = -1; // last real pointer position (used as the frozen lock position)
  var lockX = 0, lockY = 0;   // clientX/clientY reported while locked
  var buttons = 0;            // MouseEvent.buttons bitmask
  var pressedOn = {};         // button -> element it went down on (for click synthesis)
  var held = {};              // KeyboardEvent.code -> held?
  var mods = { shift: false, ctrl: false, alt: false, meta: false };
  var lockStyle = null;
  var handlerProps = { pointerlockchange: new WeakMap(), pointerlockerror: new WeakMap() };

  // ─────────────────── Document-level events ───────────────────
  function fireDoc(type) {
    // Spec fires these asynchronously; a microtask keeps ordering sane.
    Promise.resolve().then(function () {
      var ev = new Event(type, { bubbles: true, cancelable: false, composed: true });
      document.dispatchEvent(ev);
      var h = handlerProps[type].get(document);
      if (typeof h === 'function') {
        try { h.call(document, ev); } catch (err) { setTimeout(function () { throw err; }, 0); }
      }
    });
  }

  function settle(ok, reason) {
    var list = pending; pending = [];
    if (pendingTimer) { clearTimeout(pendingTimer); pendingTimer = 0; }
    list.forEach(function (p) {
      if (ok) { p.resolve(); }
      else { p.reject(new DOMException(reason || 'Pointer lock request was denied.', 'NotAllowedError')); }
    });
  }

  function computeLockPoint(el) {
    if (lastX >= 0 && lastY >= 0) { lockX = lastX; lockY = lastY; return; }
    var r = el && el.getBoundingClientRect ? el.getBoundingClientRect() : null;
    if (r && r.width && r.height) {
      lockX = Math.round(r.left + r.width / 2); lockY = Math.round(r.top + r.height / 2);
    } else {
      lockX = Math.round(window.innerWidth / 2); lockY = Math.round(window.innerHeight / 2);
    }
  }

  function setLockStyle(on) {
    if (on) {
      if (!lockStyle) {
        lockStyle = document.createElement('style');
        lockStyle.textContent = '*{cursor:none!important;-webkit-user-select:none!important;user-select:none!important;-webkit-touch-callout:none!important}';
      }
      (document.head || document.documentElement).appendChild(lockStyle);
    } else if (lockStyle && lockStyle.parentNode) {
      lockStyle.parentNode.removeChild(lockStyle);
    }
  }

  // ─────────────────── Pointer Lock API ───────────────────
  function requestPointerLock(options) {
    var el = this;
    var p = new Promise(function (resolve, reject) {
      if (!(el instanceof Element) || !el.isConnected) {
        fireDoc('pointerlockerror');
        reject(new DOMException('Element is not connected to a document.', 'WrongDocumentError'));
        return;
      }
      if (lockEl === el) { resolve(); return; }
      // Like Chrome: after the user presses Esc, the page needs a fresh click/key before re-locking.
      if (userExitAt && lastGestureAt <= userExitAt) {
        fireDoc('pointerlockerror');
        reject(new DOMException('A user gesture is required to re-enter pointer lock.', 'NotAllowedError'));
        return;
      }
      requestedEl = el;
      pending.push({ resolve: resolve, reject: reject });
      if (!pendingTimer) {
        pendingTimer = setTimeout(function () {
          pendingTimer = 0;
          if (pending.length) {
            requestedEl = null;
            settle(false, 'Pointer lock request timed out.');
            fireDoc('pointerlockerror');
          }
        }, 3000);
      }
      post({ type: 'request', forced: false });
    });
    p.catch(function () {}); // callers that ignore the promise shouldn't log unhandled rejections
    return p;
  }

  function exitPointerLock() {
    if (pending.length) { requestedEl = null; settle(false, 'Pointer lock request was cancelled.'); }
    if (!lockEl) { return; }
    releaseButtons();
    lockEl = null;
    setLockStyle(false);
    post({ type: 'exit' });
    fireDoc('pointerlockchange');
  }

  function userExit() {
    if (!lockEl) { return; }
    userExitAt = now();
    exitPointerLock();
  }

  // Swift tells us the native lock state.
  function nativeState(locked, userInitiated) {
    if (locked) {
      var el = requestedEl || lockEl;
      if (!el) { post({ type: 'exit' }); return; } // nobody here asked for it (stale/cancelled request)
      if (!el.isConnected) { el = document.body || document.documentElement; }
      requestedEl = null;
      var changed = (el !== lockEl);
      lockEl = el;
      if (changed) { computeLockPoint(el); setLockStyle(true); }
      settle(true);
      if (changed) { fireDoc('pointerlockchange'); }
    } else {
      var had = !!lockEl;
      releaseButtons();
      lockEl = null;
      requestedEl = null;
      setLockStyle(false);
      if (userInitiated) { userExitAt = now(); }
      if (pending.length) { settle(false); fireDoc('pointerlockerror'); }
      if (had) { fireDoc('pointerlockchange'); }
    }
  }

  // "Force Lock Cursor": lock whatever is under the screen centre; hand off into iframes.
  function force() {
    var x = Math.round(window.innerWidth / 2), y = Math.round(window.innerHeight / 2);
    var t = document.elementFromPoint(x, y);
    if (t && (t.tagName === 'IFRAME' || t.tagName === 'FRAME') && t.contentWindow) {
      try { t.contentWindow.postMessage({ __iplForce: true }, '*'); return; } catch (e) { /* fall through */ }
    }
    if (!t || t === document.body || t === document.documentElement) {
      var best = null, area = 0;
      Array.prototype.forEach.call(document.querySelectorAll('canvas'), function (c) {
        var r = c.getBoundingClientRect(), a = r.width * r.height;
        if (a > area) { area = a; best = c; }
      });
      t = best || t || document.body || document.documentElement;
    }
    requestedEl = t;
    userExitAt = 0;
    post({ type: 'request', forced: true });
  }

  window.addEventListener('message', function (e) {
    if (e.source && e.source === window.parent && e.source !== window && e.data && e.data.__iplForce === true) { force(); }
  }, true);

  // ─────────────────── Synthetic mouse input ───────────────────
  function baseInit(button, dx, dy, detail) {
    return {
      bubbles: true, cancelable: true, composed: true, view: window, detail: detail || 0,
      screenX: lockX, screenY: lockY, clientX: lockX, clientY: lockY,
      button: button, buttons: buttons, movementX: dx, movementY: dy, relatedTarget: null,
      shiftKey: mods.shift, ctrlKey: mods.ctrl, altKey: mods.alt, metaKey: mods.meta
    };
  }

  // WebKit may ignore movementX/Y in the init dictionary, so pin them on the instance.
  function patchMovement(ev, dx, dy) {
    if (ev.movementX !== dx) { define(ev, 'movementX', { value: dx }); }
    if (ev.movementY !== dy) { define(ev, 'movementY', { value: dy }); }
    define(ev, 'webkitMovementX', { value: dx });
    define(ev, 'webkitMovementY', { value: dy });
    define(ev, 'mozMovementX', { value: dx });
    define(ev, 'mozMovementY', { value: dy });
    return ev;
  }

  function firePointer(type, button, dx, dy) {
    var t = lockEl; if (!t) { return null; }
    var init = baseInit(button, dx, dy, 0);
    init.pointerId = 1; init.pointerType = 'mouse'; init.isPrimary = true;
    init.width = 1; init.height = 1; init.pressure = buttons ? 0.5 : 0;
    var ev;
    try { ev = new PointerEvent(type, init); } catch (e) { return null; }
    patchMovement(ev, dx, dy);
    t.dispatchEvent(ev);
    return ev;
  }

  function fireMouse(type, button, dx, dy, detail) {
    var t = lockEl; if (!t) { return true; }
    var ev = patchMovement(new MouseEvent(type, baseInit(button, dx, dy, detail)), dx, dy);
    return t.dispatchEvent(ev);
  }

  function move(dx, dy) {
    if (!lockEl) { return; }
    if (!lockEl.isConnected) { exitPointerLock(); return; } // spec: removing the element exits lock
    firePointer('pointermove', -1, dx, dy);
    fireMouse('mousemove', 0, dx, dy, 0);
  }

  var BIT = { 0: 1, 1: 4, 2: 2, 3: 8, 4: 16 };

  function button(btn, down, noClick) {
    var bit = BIT[btn] || 0;
    if (!bit) { return; }
    if (down) {
      if (!lockEl || (buttons & bit)) { return; }
      var first = (buttons === 0);
      buttons |= bit;
      var pe = firePointer(first ? 'pointerdown' : 'pointermove', btn, 0, 0);
      // A cancelled pointerdown suppresses the compatibility mousedown (Pointer Events spec).
      if (!(first && pe && pe.defaultPrevented)) { fireMouse('mousedown', btn, 0, 0, 1); }
      pressedOn[btn] = lockEl;
    } else {
      if (!(buttons & bit)) { return; }
      buttons &= ~bit;
      if (!lockEl) { pressedOn[btn] = null; return; }
      firePointer(buttons === 0 ? 'pointerup' : 'pointermove', btn, 0, 0);
      fireMouse('mouseup', btn, 0, 0, 1);
      if (!noClick && pressedOn[btn] && pressedOn[btn] === lockEl) {
        fireMouse(btn === 0 ? 'click' : 'auxclick', btn, 0, 0, 1);
      }
      pressedOn[btn] = null;
    }
  }

  function releaseButtons() {
    [0, 1, 2, 3, 4].forEach(function (b) { if (buttons & BIT[b]) { button(b, false, true); } });
    buttons = 0;
  }

  function wheel(dx, dy) {
    var t = lockEl; if (!t) { return; }
    var init = baseInit(0, 0, 0, 0);
    init.deltaX = dx; init.deltaY = dy; init.deltaZ = 0; init.deltaMode = 0; // pixels
    t.dispatchEvent(new WheelEvent('wheel', init));
  }

  // ─────────────────── Synthetic keyboard input ───────────────────
  // USB HID usage -> [code, key, shiftedKey, legacy keyCode, location]
  var KEYS = {};
  function K(hid, code, key, shifted, keyCode, loc) { KEYS[hid] = [code, key, shifted || null, keyCode, loc || 0]; }
  var i;
  for (i = 0; i < 26; i++) {
    var l = String.fromCharCode(97 + i);
    K(4 + i, 'Key' + l.toUpperCase(), l, l.toUpperCase(), 65 + i);
  }
  var digitShift = ')!@#$%^&*(';
  for (i = 1; i <= 9; i++) { K(0x1D + i, 'Digit' + i, String(i), digitShift[i], 48 + i); }
  K(0x27, 'Digit0', '0', ')', 48);
  K(0x28, 'Enter', 'Enter', null, 13);      K(0x29, 'Escape', 'Escape', null, 27);
  K(0x2A, 'Backspace', 'Backspace', null, 8); K(0x2B, 'Tab', 'Tab', null, 9);
  K(0x2C, 'Space', ' ', null, 32);
  K(0x2D, 'Minus', '-', '_', 189);          K(0x2E, 'Equal', '=', '+', 187);
  K(0x2F, 'BracketLeft', '[', '{', 219);    K(0x30, 'BracketRight', ']', '}', 221);
  K(0x31, 'Backslash', '\\', '|', 220);     K(0x33, 'Semicolon', ';', ':', 186);
  K(0x34, 'Quote', "'", '"', 222);          K(0x35, 'Backquote', '`', '~', 192);
  K(0x36, 'Comma', ',', '<', 188);          K(0x37, 'Period', '.', '>', 190);
  K(0x38, 'Slash', '/', '?', 191);          K(0x39, 'CapsLock', 'CapsLock', null, 20);
  for (i = 1; i <= 12; i++) { K(0x39 + i, 'F' + i, 'F' + i, null, 111 + i); }
  K(0x46, 'PrintScreen', 'PrintScreen', null, 44); K(0x47, 'ScrollLock', 'ScrollLock', null, 145);
  K(0x48, 'Pause', 'Pause', null, 19);      K(0x49, 'Insert', 'Insert', null, 45);
  K(0x4A, 'Home', 'Home', null, 36);        K(0x4B, 'PageUp', 'PageUp', null, 33);
  K(0x4C, 'Delete', 'Delete', null, 46);    K(0x4D, 'End', 'End', null, 35);
  K(0x4E, 'PageDown', 'PageDown', null, 34);
  K(0x4F, 'ArrowRight', 'ArrowRight', null, 39); K(0x50, 'ArrowLeft', 'ArrowLeft', null, 37);
  K(0x51, 'ArrowDown', 'ArrowDown', null, 40);   K(0x52, 'ArrowUp', 'ArrowUp', null, 38);
  K(0x53, 'NumLock', 'NumLock', null, 144);
  K(0x54, 'NumpadDivide', '/', null, 111, 3);   K(0x55, 'NumpadMultiply', '*', null, 106, 3);
  K(0x56, 'NumpadSubtract', '-', null, 109, 3); K(0x57, 'NumpadAdd', '+', null, 107, 3);
  K(0x58, 'NumpadEnter', 'Enter', null, 13, 3);
  for (i = 1; i <= 9; i++) { K(0x58 + i, 'Numpad' + i, String(i), null, 96 + i, 3); }
  K(0x62, 'Numpad0', '0', null, 96, 3);     K(0x63, 'NumpadDecimal', '.', null, 110, 3);
  K(0x64, 'IntlBackslash', '\\', '|', 220); K(0x65, 'ContextMenu', 'ContextMenu', null, 93);
  K(0xE0, 'ControlLeft', 'Control', null, 17, 1); K(0xE1, 'ShiftLeft', 'Shift', null, 16, 1);
  K(0xE2, 'AltLeft', 'Alt', null, 18, 1);         K(0xE3, 'MetaLeft', 'Meta', null, 91, 1);
  K(0xE4, 'ControlRight', 'Control', null, 17, 2); K(0xE5, 'ShiftRight', 'Shift', null, 16, 2);
  K(0xE6, 'AltRight', 'Alt', null, 18, 2);        K(0xE7, 'MetaRight', 'Meta', null, 93, 2);

  function recomputeMods() {
    mods.shift = !!(held.ShiftLeft || held.ShiftRight);
    mods.ctrl = !!(held.ControlLeft || held.ControlRight);
    mods.alt = !!(held.AltLeft || held.AltRight);
    mods.meta = !!(held.MetaLeft || held.MetaRight);
  }

  function keyTarget() {
    var ae = document.activeElement;
    if (ae && ae !== document.body && ae !== document.documentElement) { return ae; }
    return lockEl || document.body || document.documentElement;
  }

  function key(hid, down) {
    var info = KEYS[hid];
    if (!info) { return; }
    if (down && !lockEl) { return; } // key-ups always go through so nothing sticks
    var code = info[0];
    held[code] = !!down;
    recomputeMods();
    var keyVal = (mods.shift && info[2]) ? info[2] : info[1];
    var t = keyTarget();
    var init = {
      key: keyVal, code: code, location: info[4], repeat: false,
      bubbles: true, cancelable: true, composed: true, view: window,
      shiftKey: mods.shift, ctrlKey: mods.ctrl, altKey: mods.alt, metaKey: mods.meta
    };
    var ev = new KeyboardEvent(down ? 'keydown' : 'keyup', init);
    define(ev, 'keyCode', { value: info[3] });
    define(ev, 'which', { value: info[3] });
    define(ev, 'charCode', { value: 0 });
    var notCancelled = t.dispatchEvent(ev);
    if (down && notCancelled && !mods.ctrl && !mods.meta) {
      var cc = keyVal.length === 1 ? keyVal.charCodeAt(0) : (keyVal === 'Enter' ? 13 : 0);
      if (cc) {
        var kp = new KeyboardEvent('keypress', init);
        define(kp, 'keyCode', { value: cc });
        define(kp, 'which', { value: cc });
        define(kp, 'charCode', { value: cc });
        t.dispatchEvent(kp);
      }
    }
  }

  // ─────────────── Trusted-event guard (runs before any page listener) ───────────────
  // While locked, real mouse/pointer events (and keys, in raw-keyboard mode) are swallowed so
  // the game only sees the synthetic GameController-driven stream — no doubled clicks or keys.
  var MOUSE_T = { mousedown: 1, mouseup: 1, mousemove: 1, click: 1, dblclick: 1, auxclick: 1, contextmenu: 1,
                  mouseover: 1, mouseout: 1, mouseenter: 1, mouseleave: 1, wheel: 1, mousewheel: 1 };
  var POINTER_T = { pointerdown: 1, pointerup: 1, pointermove: 1, pointerover: 1, pointerout: 1,
                    pointerenter: 1, pointerleave: 1, pointercancel: 1 };
  var KEY_T = { keydown: 1, keyup: 1, keypress: 1 };

  function guard(e) {
    if (!e.isTrusted) { return; }
    var t = e.type;
    if (t === 'mousedown' || t === 'pointerdown' || t === 'touchend' || t === 'keydown' || t === 'click') {
      lastGestureAt = now();
    }
    if ((t === 'keydown' || t === 'keyup') && e.code) { held[e.code] = (t === 'keydown'); recomputeMods(); }
    if (!lockEl) {
      if ((t === 'mousemove' || t === 'pointermove') && typeof e.clientX === 'number') { lastX = e.clientX; lastY = e.clientY; }
      return;
    }
    var block = false;
    if (MOUSE_T[t]) { block = true; }
    else if (POINTER_T[t]) { block = (e.pointerType === 'mouse'); } // touches keep working
    else if (KEY_T[t]) {
      if (t === 'keydown' && e.key === 'Escape') { userExit(); block = true; }
      else { block = rawKeyboard; }
    }
    if (block) {
      e.stopImmediatePropagation();
      if (e.cancelable) { e.preventDefault(); }
    }
  }
  Object.keys(MOUSE_T).concat(Object.keys(POINTER_T), Object.keys(KEY_T), ['touchend']).forEach(function (t) {
    window.addEventListener(t, guard, { capture: true, passive: false });
  });

  window.addEventListener('pagehide', function () {
    if (lockEl) { lockEl = null; post({ type: 'exit' }); }
  }, true);

  // ─────────────────── Install the API ───────────────────
  var EP = Element.prototype, DP = Document.prototype;
  define(EP, 'requestPointerLock', { value: requestPointerLock });
  define(DP, 'exitPointerLock', { value: exitPointerLock });
  define(DP, 'pointerLockElement', {
    get: function () { return (lockEl && lockEl.ownerDocument === this) ? lockEl : null; }
  });
  if (window.ShadowRoot) {
    define(ShadowRoot.prototype, 'pointerLockElement', {
      get: function () { return (lockEl && lockEl.getRootNode && lockEl.getRootNode() === this) ? lockEl : null; }
    });
  }
  ['pointerlockchange', 'pointerlockerror'].forEach(function (t) {
    define(DP, 'on' + t, {
      get: function () { return handlerProps[t].get(this) || null; },
      set: function (fn) { handlerProps[t].set(this, typeof fn === 'function' ? fn : null); }
    });
  });

  // Desktop mode: iPad reports 5 touch points even with a Mac user agent, which makes many
  // sites switch to touch controls. Report 0 so they serve keyboard-and-mouse builds.
  if (CFG.desktopMode && window.Navigator) {
    define(Navigator.prototype, 'maxTouchPoints', { get: function () { return 0; } });
  }

  function cfg(o) {
    if (o && Object.prototype.hasOwnProperty.call(o, 'rawKeyboard')) { rawKeyboard = !!o.rawKeyboard; }
  }

  var api = Object.freeze({
    version: 1, native: nativeState, m: move, b: button, w: wheel, k: key, force: force, cfg: cfg
  });
  try {
    Object.defineProperty(window, '__ipl', { value: api, configurable: false, enumerable: false, writable: false });
  } catch (e) { window.__ipl = api; }
})();
"""#

    // MARK: - Built-in home page

    static func homePageHTML() -> String {
        let tiles = Bookmark.quickLaunch
            .filter { !$0.url.hasPrefix(GameBrowserSchemeHandler.scheme) }
            .map { b in
                "<a href=\"\(escapeHTML(b.url))\">\(escapeHTML(b.title))<small>\(escapeHTML(URL(string: b.url)?.host ?? b.url))</small></a>"
            }
            .joined(separator: "\n")

        return #"""
<!doctype html>
<html><head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>Game Browser</title>
<style>
:root{color-scheme:dark}
body{margin:0;font:15px -apple-system,system-ui,sans-serif;background:#0b0d12;color:#e8eaf0}
main{max-width:980px;margin:0 auto;padding:32px 24px 48px}
h1{font-size:28px;margin:0 0 4px}h2{font-size:18px;margin:28px 0 10px}
p.sub{color:#9aa3b2;margin:0 0 22px}
.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(210px,1fr));gap:12px}
.grid a{display:block;padding:14px 16px;border-radius:12px;background:#161a23;color:#e8eaf0;text-decoration:none;border:1px solid #232938}
.grid a small{display:block;color:#8a93a3;margin-top:4px;font-size:12px}
#pad{position:relative;height:380px;border-radius:14px;background:#11151d;border:1px dashed #2f3747;overflow:hidden;cursor:crosshair}
#pad canvas{width:100%;height:100%;display:block}
#hud{position:absolute;left:12px;top:10px;font:12px ui-monospace,Menlo,monospace;white-space:pre;color:#b9c2d0;pointer-events:none}
#msg{position:absolute;inset:0;display:flex;align-items:center;justify-content:center;font-size:17px;color:#cfd6e2;pointer-events:none}
</style></head>
<body><main>
<h1>Game Browser</h1>
<p class="sub">Pointer Lock for iPad · Esc or ⌘⇧L releases the cursor</p>
<div class="grid">
\#(tiles)
</div>
<h2>Pointer Lock test</h2>
<div id="pad"><canvas id="cv"></canvas><div id="hud"></div><div id="msg">Click here to lock the cursor</div></div>
</main>
<script>
(function () {
  var pad = document.getElementById('pad'), cv = document.getElementById('cv');
  var hud = document.getElementById('hud'), msg = document.getElementById('msg');
  var ctx = cv.getContext('2d');
  var yaw = 0, pitch = 0, x = 0, y = 0, mx = 0, my = 0, btn = 0, wheel = 0, keys = {}, last = '', moves = 0;
  function size() {
    var r = pad.getBoundingClientRect(), d = window.devicePixelRatio || 1;
    cv.width = r.width * d; cv.height = r.height * d; ctx.setTransform(d, 0, 0, d, 0, 0);
    x = r.width / 2; y = r.height / 2;
  }
  size(); window.addEventListener('resize', size);
  pad.addEventListener('click', function () {
    if (document.pointerLockElement === pad) return;
    var p = pad.requestPointerLock();
    if (p && p.catch) p.catch(function (e) { last = 'error: ' + e.message; });
  });
  document.addEventListener('pointerlockchange', function () {
    var on = document.pointerLockElement === pad;
    msg.textContent = on ? '' : 'Click here to lock the cursor';
    last = on ? 'locked' : 'unlocked';
  });
  document.addEventListener('pointerlockerror', function () { last = 'pointerlockerror'; });
  document.addEventListener('mousemove', function (e) {
    if (document.pointerLockElement !== pad) return;
    mx = e.movementX; my = e.movementY; moves++;
    var r = pad.getBoundingClientRect();
    x = Math.max(0, Math.min(r.width, x + e.movementX));
    y = Math.max(0, Math.min(r.height, y + e.movementY));
    yaw += e.movementX; pitch += e.movementY;
  });
  pad.addEventListener('mousedown', function (e) { btn = e.buttons; });
  document.addEventListener('mouseup', function (e) { btn = e.buttons; });
  pad.addEventListener('wheel', function (e) { wheel += e.deltaY; e.preventDefault(); }, { passive: false });
  pad.addEventListener('contextmenu', function (e) { e.preventDefault(); });
  window.addEventListener('keydown', function (e) {
    keys[e.code] = 1;
    if (document.pointerLockElement === pad && /^(Space|Arrow)/.test(e.code)) e.preventDefault();
  });
  window.addEventListener('keyup', function (e) { delete keys[e.code]; });
  function draw() {
    var w = cv.clientWidth, h = cv.clientHeight, s = 40, gx, gy;
    ctx.clearRect(0, 0, w, h);
    ctx.strokeStyle = '#1d2431'; ctx.lineWidth = 1;
    var ox = ((-yaw) % s + s) % s, oy = ((-pitch) % s + s) % s;
    for (gx = ox; gx < w; gx += s) { ctx.beginPath(); ctx.moveTo(gx, 0); ctx.lineTo(gx, h); ctx.stroke(); }
    for (gy = oy; gy < h; gy += s) { ctx.beginPath(); ctx.moveTo(0, gy); ctx.lineTo(w, gy); ctx.stroke(); }
    ctx.fillStyle = btn ? '#ff6b6b' : '#4cc2ff';
    ctx.beginPath(); ctx.arc(x, y, 9, 0, Math.PI * 2); ctx.fill();
    hud.textContent =
      'locked: ' + (document.pointerLockElement === pad) +
      '\nmovementX/Y: ' + mx + ', ' + my +
      '\nlook: ' + yaw.toFixed(0) + ', ' + pitch.toFixed(0) +
      '\nbuttons: ' + btn + '   wheel: ' + wheel.toFixed(0) +
      '\nkeys: ' + Object.keys(keys).join(' ') +
      '\nmove events: ' + moves + '   ' + last;
    requestAnimationFrame(draw);
  }
  draw();
})();
</script>
</body></html>
"""#
    }

    static func escapeHTML(_ s: String) -> String {
        s.replacingOccurrences(of: "&", with: "&amp;")
            .replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;")
            .replacingOccurrences(of: "\"", with: "&quot;")
    }
}

// MARK: - gamebrowser:// scheme

/// Serves the built-in pages (gamebrowser://home). Using a real scheme means Back/Forward,
/// Reload and the address bar all behave normally for the start page.
final class GameBrowserSchemeHandler: NSObject, WKURLSchemeHandler {
    static let scheme = "gamebrowser"

    func webView(_ webView: WKWebView, start urlSchemeTask: WKURLSchemeTask) {
        guard let url = urlSchemeTask.request.url else {
            urlSchemeTask.didFailWithError(URLError(.badURL))
            return
        }
        let html: String
        switch url.host?.lowercased() {
        case "home", nil, "":
            html = PointerLockScript.homePageHTML()
        default:
            html = "<!doctype html><meta name=viewport content='width=device-width'><body style='font:16px -apple-system;background:#0b0d12;color:#ddd;padding:40px'>Unknown page: \(PointerLockScript.escapeHTML(url.absoluteString))</body>"
        }
        let data = Data(html.utf8)
        let response = URLResponse(url: url, mimeType: "text/html",
                                   expectedContentLength: data.count, textEncodingName: "utf-8")
        urlSchemeTask.didReceive(response)
        urlSchemeTask.didReceive(data)
        urlSchemeTask.didFinish()
    }

    func webView(_ webView: WKWebView, stop urlSchemeTask: WKURLSchemeTask) {
        // Responses are delivered synchronously in start(), so there is nothing to cancel.
    }
}
