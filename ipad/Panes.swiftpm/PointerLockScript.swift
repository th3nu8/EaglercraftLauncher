//
//  PointerLockScript.swift
//  Panes for iPad — the web side of the Pointer Lock bridge.
//
//  polyfillSource is injected at document start into EVERY frame (Panes games run in iframes).
//  It replaces the web Pointer Lock API with one that talks to Swift, turns the raw GCMouse data
//  Swift sends into DOM mouse/pointer/wheel events, and swallows the real (trusted) mouse events
//  while locked so games never get double clicks.
//
//  Keyboard: in some hosts (Swift Playgrounds) iPadOS never hands hardware key presses to the web
//  view. Swift therefore also reads the keyboard through GameController and sends every key to
//  the frame the user last clicked or focused (__ipl.k). The polyfill waits a moment: if the real
//  key event arrives, the copy is dropped; otherwise it fires keydown/keypress/keyup and does the
//  editing itself (typing, Backspace, arrows, Enter, ⌘A/⌘Z) in text boxes. Nothing types twice.
//
//  Bridge protocol
//  ───────────────
//  JS → Swift  (window.webkit.messageHandlers.pointerLock.postMessage)
//      { type: "request", forced: Bool, fid: String }   page called requestPointerLock()
//      { type: "exit", fid: String }                    page called exitPointerLock() / Esc / unloaded
//      { type: "focus", fid: String }                   user clicked/focused this frame (keyboard target)
//      { type: "kdbg", ... }                            keyboard counters for the on-screen key monitor
//      { type: "edit", on: Bool }                       a text box gained/lost focus (built-in keyboard)
//      `fid` is a random per-frame id so Swift can tell frames apart.
//
//  Swift → JS  (evaluateJavaScript in the locked frame, page world)
//      __ipl.native(locked, userInitiated)   native lock engaged / released
//      __ipl.m(dx, dy)                       mouse movement (already scaled, Y already flipped)
//      __ipl.b(button, down)                 0 left · 1 middle · 2 right · 3 back · 4 forward
//      __ipl.w(dx, dy)                       wheel, in pixels
//      __ipl.k(hidUsage, down, immediate)    a key (USB HID usage code): from GCKeyboard, or with
//                                            immediate=true from the on-screen game keys
//      __ipl.t(text)                         type text from the built-in keyboard into the focused box
//      __ipl.force()                         lock the element under the screen centre
//

import Foundation
import WebKit

enum PointerLockScript {

    /// Name of the WKScriptMessageHandler the polyfill posts to.
    static let messageHandlerName = "pointerLock"

    /// Desktop Safari (macOS) user agent so Panes and its games serve keyboard-and-mouse controls.
    static let desktopUserAgent =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"

    /// builtInKeyboard: text boxes get inputmode="none" so iPadOS's own keyboard stays away and
    /// the app's built-in keyboard is used instead.
    static func userScript(builtInKeyboard: Bool) -> WKUserScript {
        WKUserScript(source: polyfillSource.replacingOccurrences(of: "__IPL_CONFIG__",
                                                                 with: "{\"builtInKeyboard\":\(builtInKeyboard)}"),
                     injectionTime: .atDocumentStart,
                     forMainFrameOnly: false,   // games live in iframes
                     in: .page)                 // must patch the page's own prototypes
    }

    // MARK: - JavaScript polyfill

    static let polyfillSource = #"""
(function iplMain() {
  'use strict';
  if (window.__ipl) { return; }
  var CFG = __IPL_CONFIG__;
  var SRC = '(' + iplMain + ')();';   // this whole script, to install into frames WebKit skips

  var mh = window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.pointerLock;
  if (!mh) { return; }

  var FID = Math.random().toString(36).slice(2) + Date.now().toString(36);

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
  var held = {};              // KeyboardEvent.code -> held? (for shiftKey/ctrlKey on mouse events)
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

  function onMessage(e) {
    if (e.source && e.source === window.parent && e.source !== window && e.data && e.data.__iplForce === true) { force(); }
  }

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

  function recomputeMods() {
    mods.shift = !!(held.ShiftLeft || held.ShiftRight);
    mods.ctrl = !!(held.ControlLeft || held.ControlRight);
    mods.alt = !!(held.AltLeft || held.AltRight);
    mods.meta = !!(held.MetaLeft || held.MetaRight);
  }

  // ─────────── Hardware keyboard fallback (GameController → DOM) ───────────
  // USB HID usage -> [code, key, shiftedKey, legacy keyCode, location]
  var KEYS = {};
  function K(hid, code, key, shifted, keyCode, loc) { KEYS[hid] = [code, key, shifted || null, keyCode, loc || 0]; }
  var ki;
  for (ki = 0; ki < 26; ki++) {
    var kl = String.fromCharCode(97 + ki);
    K(4 + ki, 'Key' + kl.toUpperCase(), kl, kl.toUpperCase(), 65 + ki);
  }
  var digitShift = ')!@#$%^&*(';
  for (ki = 1; ki <= 9; ki++) { K(0x1D + ki, 'Digit' + ki, String(ki), digitShift[ki], 48 + ki); }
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
  for (ki = 1; ki <= 12; ki++) { K(0x39 + ki, 'F' + ki, 'F' + ki, null, 111 + ki); }
  K(0x49, 'Insert', 'Insert', null, 45);    K(0x4A, 'Home', 'Home', null, 36);
  K(0x4B, 'PageUp', 'PageUp', null, 33);    K(0x4C, 'Delete', 'Delete', null, 46);
  K(0x4D, 'End', 'End', null, 35);          K(0x4E, 'PageDown', 'PageDown', null, 34);
  K(0x4F, 'ArrowRight', 'ArrowRight', null, 39); K(0x50, 'ArrowLeft', 'ArrowLeft', null, 37);
  K(0x51, 'ArrowDown', 'ArrowDown', null, 40);   K(0x52, 'ArrowUp', 'ArrowUp', null, 38);
  K(0x54, 'NumpadDivide', '/', null, 111, 3);   K(0x55, 'NumpadMultiply', '*', null, 106, 3);
  K(0x56, 'NumpadSubtract', '-', null, 109, 3); K(0x57, 'NumpadAdd', '+', null, 107, 3);
  K(0x58, 'NumpadEnter', 'Enter', null, 13, 3);
  for (ki = 1; ki <= 9; ki++) { K(0x58 + ki, 'Numpad' + ki, String(ki), null, 96 + ki, 3); }
  K(0x62, 'Numpad0', '0', null, 96, 3);     K(0x63, 'NumpadDecimal', '.', null, 110, 3);
  K(0x64, 'IntlBackslash', '\\', '|', 220);
  K(0xE0, 'ControlLeft', 'Control', null, 17, 1); K(0xE1, 'ShiftLeft', 'Shift', null, 16, 1);
  K(0xE2, 'AltLeft', 'Alt', null, 18, 1);         K(0xE3, 'MetaLeft', 'Meta', null, 91, 1);
  K(0xE4, 'ControlRight', 'Control', null, 17, 2); K(0xE5, 'ShiftRight', 'Shift', null, 16, 2);
  K(0xE6, 'AltRight', 'Alt', null, 18, 2);        K(0xE7, 'MetaRight', 'Meta', null, 93, 2);

  var lastTrusted = {};     // "code:keydown" -> { t: time, ev: the real event }
  var lastInputAt = 0;      // last real beforeinput/input (WebKit actually inserted text)
  var kstat = { gc: 0, real: 0, typed: 0, fixed: 0, dropped: 0, last: '' };
  var statTimer = 0;
  function sendStats() {
    if (statTimer) { return; }
    statTimer = setTimeout(function () {
      statTimer = 0;
      post({ type: 'kdbg', gc: kstat.gc, real: kstat.real, typed: kstat.typed, fixed: kstat.fixed,
             dropped: kstat.dropped, last: kstat.last, target: describe(keyTarget()) });
    }, 150);
  }
  function describe(el) {
    if (!el || !el.tagName) { return '?'; }
    return el.tagName.toLowerCase() + (el.id ? '#' + el.id : '') + (editable(el) ? ' (text)' : '');
  }
  var capsOn = false;
  var repeatTimer = 0, repeatCode = '';
  var lastClaim = 0;

  // Tell Swift this frame should receive the keyboard (throttled).
  function claimKeyboard() {
    var t = now();
    if (t - lastClaim < 150) { return; }
    lastClaim = t;
    post({ type: 'focus' });
  }
  function onFocusIn(e) {
    if (e.target && (e.target.tagName === 'IFRAME' || e.target.tagName === 'FRAME')) { return; } // the child claims it
    claimKeyboard();
    if (CFG.builtInKeyboard && editable(e.target) && !e.target.hasAttribute('data-ipl-im')) {
      // keep iPadOS's own keyboard away; the app shows its built-in one
      e.target.setAttribute('data-ipl-im', e.target.getAttribute('inputmode') || '');
      e.target.setAttribute('inputmode', 'none');
    }
    reportEdit();
  }
  function onFocusOut() { setTimeout(reportEdit, 0); }
  var editOn = false;
  function reportEdit() {
    var on = editable(document.activeElement);
    if (on !== editOn) { editOn = on; post({ type: 'edit', on: on }); }
  }

  // Built-in keyboard: type each character as a real key would (keydown/keypress/input/keyup).
  var REV = null;   // character -> [KEYS entry, needs Shift]
  function typeText(text) {
    if (!REV) {
      REV = {};
      Object.keys(KEYS).forEach(function (h) {
        var info = KEYS[h];
        if (info[4] === 3) { return; }   // keypad keys: prefer the main ones
        if (info[1].length === 1 && !REV[info[1]]) { REV[info[1]] = [info, false]; }
        if (info[2] && info[2].length === 1 && !REV[info[2]]) { REV[info[2]] = [info, true]; }
      });
    }
    var shiftInfo = KEYS[0xE1];
    Array.prototype.forEach.call(String(text), function (ch) {
      var r = REV[ch];
      if (!r) { var el = keyTarget(); if (editable(el)) { insertText(el, ch); } return; }
      var wantShift = r[1] || (/^Key/.test(r[0][0]) && ch !== ch.toLowerCase());
      var addShift = wantShift && !mods.shift;
      if (addShift) { synthKey(shiftInfo, true); }
      synthKey(r[0], true);
      synthKey(r[0], false);
      if (addShift) { synthKey(shiftInfo, false); }
    });
  }

  function keyTarget() {
    var ae = document.activeElement;
    if (ae && ae !== document.body && ae !== document.documentElement) { return ae; }
    return lockEl || document.body || document.documentElement;
  }

  var TEXT_TYPES = { '': 1, text: 1, search: 1, email: 1, url: 1, tel: 1, password: 1, number: 1 };
  function editable(el) {
    if (!el) { return false; }
    if (el.isContentEditable) { return true; }
    if (el.disabled || el.readOnly) { return false; }
    if (el.tagName === 'TEXTAREA') { return true; }
    return el.tagName === 'INPUT' && !!TEXT_TYPES[(el.getAttribute('type') || '').toLowerCase()];
  }

  function exec(cmd, arg) {
    try { return document.execCommand(cmd, false, arg); } catch (e) { return false; }
  }

  function insertText(el, text) {
    if (exec('insertText', text)) { return; }
    if (typeof el.selectionStart === 'number' && el.setRangeText) {   // fallback for value-based fields
      var a = el.selectionStart, b = el.selectionEnd;
      el.setRangeText(text, a, b, 'end');
      el.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText', data: text }));
    }
  }

  function deleteText(el, forward) {
    if (exec(forward ? 'forwardDelete' : 'delete')) { return; }
    if (typeof el.selectionStart === 'number' && el.setRangeText) {
      var a = el.selectionStart, b = el.selectionEnd;
      if (a === b) { if (forward) { b = Math.min(el.value.length, b + 1); } else { a = Math.max(0, a - 1); } }
      if (a === b) { return; }
      el.setRangeText('', a, b, 'end');
      el.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: forward ? 'deleteContentForward' : 'deleteContentBackward' }));
    }
  }

  function moveCaret(dir, granularity) {
    var sel = window.getSelection && window.getSelection();
    if (sel && sel.modify) { sel.modify(mods.shift ? 'extend' : 'move', dir, granularity); }
  }

  // The default actions a real key press would have had in a text box.
  function editDefault(el, code, keyVal) {
    if (mods.meta || mods.ctrl) {
      if (code === 'KeyA') { exec('selectAll'); }
      else if (code === 'KeyZ') { exec(mods.shift ? 'redo' : 'undo'); }
      else if (code === 'Backspace') { moveCaret('backward', 'lineboundary'); deleteText(el, false); }
      return;
    }
    switch (code) {
      case 'Backspace': deleteText(el, false); break;
      case 'Delete': deleteText(el, true); break;
      case 'ArrowLeft': moveCaret('backward', mods.alt ? 'word' : 'character'); break;
      case 'ArrowRight': moveCaret('forward', mods.alt ? 'word' : 'character'); break;
      case 'ArrowUp': moveCaret('backward', 'line'); break;
      case 'ArrowDown': moveCaret('forward', 'line'); break;
      case 'Home': moveCaret('backward', 'lineboundary'); break;
      case 'End': moveCaret('forward', 'lineboundary'); break;
      case 'Enter': case 'NumpadEnter':
        if (el.tagName === 'TEXTAREA') { insertText(el, '\n'); }
        else if (el.isContentEditable) { exec('insertParagraph'); }
        else if (el.form) { if (el.form.requestSubmit) { el.form.requestSubmit(); } else { el.form.submit(); } }
        break;
      default:
        if (keyVal.length === 1) { insertText(el, keyVal); }
    }
  }

  function fireKey(type, info, keyVal, charCode, repeat) {
    var t = keyTarget();
    var init = {
      key: keyVal, code: info[0], location: info[4], repeat: !!repeat,
      bubbles: true, cancelable: true, composed: true, view: window,
      shiftKey: mods.shift, ctrlKey: mods.ctrl, altKey: mods.alt, metaKey: mods.meta
    };
    var ev = new KeyboardEvent(type, init);
    var kc = type === 'keypress' ? charCode : info[3];
    define(ev, 'keyCode', { value: kc });
    define(ev, 'which', { value: kc });
    define(ev, 'charCode', { value: type === 'keypress' ? charCode : 0 });
    return t.dispatchEvent(ev);
  }

  function keyValue(info) {
    if (/^Key/.test(info[0])) { return (mods.shift !== capsOn) ? info[2] : info[1]; }
    return (mods.shift && info[2]) ? info[2] : info[1];
  }

  function pressKey(info, repeat) {
    var keyVal = keyValue(info);
    if (!fireKey('keydown', info, keyVal, 0, repeat)) { return; }   // page cancelled it
    var el = keyTarget();
    var printable = keyVal.length === 1 && !mods.ctrl && !mods.meta;
    if (printable || info[0] === 'Enter' || info[0] === 'NumpadEnter') {
      var cc = printable ? keyVal.charCodeAt(0) : 13;
      if (!fireKey('keypress', info, printable ? keyVal : 'Enter', cc, repeat)) { return; }
    }
    if (editable(el)) { editDefault(el, info[0], keyVal); }
  }

  function stopRepeat() { if (repeatTimer) { clearTimeout(repeatTimer); repeatTimer = 0; repeatCode = ''; } }

  function synthKey(info, down) {
    var code = info[0];
    if (down) {
      if (code === 'CapsLock') { capsOn = !capsOn; }
      held[code] = true; recomputeMods();
      pressKey(info, false);
      // Key repeat (held Backspace, arrows, letters) only matters for typing, not for games.
      stopRepeat();
      if (editable(keyTarget()) && !/^(Shift|Control|Alt|Meta|Caps)/.test(code)) {
        repeatCode = code;
        var tick = function () {
          if (repeatCode !== code || !held[code]) { return; }
          pressKey(info, true);
          repeatTimer = setTimeout(tick, 40);
        };
        repeatTimer = setTimeout(tick, 450);
      }
    } else {
      if (repeatCode === code) { stopRepeat(); }
      held[code] = false; recomputeMods();
      fireKey('keyup', info, keyValue(info), 0, false);
    }
  }

  // Called by Swift for every GameController key. Wait briefly to see what WebKit did:
  //  • no real key event       → fire the whole key (events + text editing) ourselves
  //  • real event, text went in → nothing to do, drop the copy
  //  • real event, but no text  → WebKit delivered the event without typing (no input session):
  //                               do just the text editing, so nothing is typed twice
  function key(hid, down, immediate) {
    var info = KEYS[hid];
    if (!info) { return; }
    if (immediate) { synthKey(info, !!down); return; }   // on-screen game keys: no real key to wait for
    kstat.gc++; kstat.last = info[0];
    var id = info[0] + (down ? ':keydown' : ':keyup'), sent = now();
    setTimeout(function () {
      var seen = lastTrusted[id];
      if (!seen || Math.abs(seen.t - sent) > 300) {
        kstat.typed++; sendStats();
        synthKey(info, down);
        return;
      }
      kstat.dropped++;
      if (down && !seen.ev.defaultPrevented && lastInputAt < seen.t && !mods.ctrl && !mods.meta) {
        var el = keyTarget(), keyVal = keyValue(info);
        var edits = keyVal.length === 1 || /^(Backspace|Delete|Enter|NumpadEnter|Arrow|Home|End)/.test(info[0]);
        if (edits && editable(el)) { kstat.fixed++; editDefault(el, info[0], keyVal); }
      }
      sendStats();
    }, 60);
  }

  // ─────────────── Trusted-event guard (runs before any page listener) ───────────────
  // While locked, real mouse/pointer events are swallowed so the game only sees the synthetic
  // GameController-driven stream (no doubled clicks). Keys pass through untouched, except Esc,
  // which releases the lock like it does in desktop browsers.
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
    if ((t === 'keydown' || t === 'keyup') && e.code) {
      held[e.code] = (t === 'keydown'); recomputeMods();
      lastTrusted[e.code + ':' + t] = { t: now(), ev: e };   // the real key arrived
      if (t === 'keydown') { kstat.real++; kstat.last = e.code; sendStats(); }
    }
    if (t === 'beforeinput' || t === 'input') { lastInputAt = now(); }
    if (t === 'mousedown' || t === 'pointerdown' || t === 'touchend') { claimKeyboard(); }
    if (!lockEl) {
      if ((t === 'mousemove' || t === 'pointermove') && typeof e.clientX === 'number') { lastX = e.clientX; lastY = e.clientY; }
      return;
    }
    var block = false;
    if (MOUSE_T[t]) { block = true; }
    else if (POINTER_T[t]) { block = (e.pointerType === 'mouse'); } // touches keep working
    else if (KEY_T[t]) {
      if (t === 'keydown' && e.key === 'Escape') { userExit(); block = true; }
    }
    if (block) {
      e.stopImmediatePropagation();
      if (e.cancelable) { e.preventDefault(); }
    }
  }
  function onPageHide() {
    if (lockEl) { lockEl = null; post({ type: 'exit' }); }
  }

  // ─────────────── Listeners, and keeping them alive ───────────────
  // document.open() (Panes' loader writes the whole desktop with it, and every game is written
  // into its frame the same way) erases all listeners on the window and document. So the
  // listeners are (re)attached right after every document.open().
  var GUARD_TYPES = Object.keys(MOUSE_T).concat(Object.keys(POINTER_T), Object.keys(KEY_T), ['touchend', 'beforeinput', 'input']);
  var CAP = { capture: true, passive: false };
  function attachListeners() {
    GUARD_TYPES.forEach(function (t) { window.removeEventListener(t, guard, CAP); window.addEventListener(t, guard, CAP); });
    window.removeEventListener('message', onMessage, true); window.addEventListener('message', onMessage, true);
    window.removeEventListener('pagehide', onPageHide, true); window.addEventListener('pagehide', onPageHide, true);
    window.removeEventListener('focus', claimKeyboard, true); window.addEventListener('focus', claimKeyboard, true);
    document.removeEventListener('focusin', onFocusIn, true); document.addEventListener('focusin', onFocusIn, true);
    document.removeEventListener('focusout', onFocusOut, true); document.addEventListener('focusout', onFocusOut, true);
  }
  attachListeners();

  var nativeOpen = Document.prototype.open;
  define(Document.prototype, 'open', {
    value: function () {
      var r = nativeOpen.apply(this, arguments);
      if (this === document) {
        lockEl = null; requestedEl = null; buttons = 0;   // the old page is gone
        attachListeners();
      }
      return r;
    }
  });

  // Same-origin frames that a page creates and writes itself (about:blank games) may not get
  // WebKit's user script, so install this script into them the moment the page touches them.
  function installInto(win) {
    try {
      if (!win || win === window || win.__ipl) { return; }
      void win.document;               // throws for cross-origin frames (they get the user script)
      win.eval(SRC);
    } catch (e) { /* cross-origin, or the frame forbids eval */ }
  }
  ['HTMLIFrameElement', 'HTMLFrameElement'].forEach(function (name) {
    var proto = window[name] && window[name].prototype;
    if (!proto) { return; }
    var winD = Object.getOwnPropertyDescriptor(proto, 'contentWindow');
    var docD = Object.getOwnPropertyDescriptor(proto, 'contentDocument');
    if (!winD || !winD.get || !docD || !docD.get) { return; }
    var getWin = winD.get, getDoc = docD.get;
    define(proto, 'contentWindow', { get: function () { var w = getWin.call(this); installInto(w); return w; } });
    define(proto, 'contentDocument', { get: function () { installInto(getWin.call(this)); return getDoc.call(this); } });
  });
  // Frames added without the page ever touching them get it as soon as they're in the document.
  try {
    new MutationObserver(function (list) {
      list.forEach(function (m) {
        Array.prototype.forEach.call(m.addedNodes, function (n) {
          if (n.tagName === 'IFRAME' || n.tagName === 'FRAME') { try { installInto(n.contentWindow); } catch (e) {} }
          else if (n.querySelectorAll) {
            Array.prototype.forEach.call(n.querySelectorAll('iframe,frame'), function (f) { try { installInto(f.contentWindow); } catch (e) {} });
          }
        });
      });
    }).observe(document, { childList: true, subtree: true });
  } catch (e) {}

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

  // iPad reports 5 touch points even with a Mac user agent, which makes many games switch to
  // touch controls. Report 0 so they serve keyboard-and-mouse builds.
  if (window.Navigator) {
    define(Navigator.prototype, 'maxTouchPoints', { get: function () { return 0; } });
  }

  var api = Object.freeze({
    version: 4, native: nativeState, m: move, b: button, w: wheel, k: key, t: typeText, force: force
  });
  try {
    Object.defineProperty(window, '__ipl', { value: api, configurable: false, enumerable: false, writable: false });
  } catch (e) { window.__ipl = api; }
})();
"""#
}
