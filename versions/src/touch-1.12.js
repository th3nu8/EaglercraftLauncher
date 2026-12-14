// Panes touch controls for Eaglercraft 1.12, laid out like old Minecraft Pocket Edition.
// This 1.12 port only understands keyboard and mouse, so on touch screens these controls send it key and mouse
// events: a D-pad (with the forward diagonals while you walk, and sneak in the middle), a jump button, drag
// anywhere to look, tap to place/use (or hit, when the crosshair is on a mob), hold to break/hit (or eat, drink,
// draw a bow or raise a shield, when that's what you're holding; holding on a mob keeps hitting), tap the hotbar to pick a slot, and buttons for the
// inventory, chat, pause and camera. In menus and the inventory: tap = click, long-press = right click (split a
// stack, place one item), drag = mouse drag (spread a stack over slots; after a long-press, one item per slot), and
// the Quick move toggle makes taps Shift-clicks. The ⌨ button brings up the on-screen keyboard.
// Built into versions/eaglercraft1-12.html by versions/src/build-touch.py (between the panes-touch markers).
(function () {
	var touch = (navigator.maxTouchPoints || 0) > 0 || "ontouchstart" in window;
	var finePointer = window.matchMedia && window.matchMedia("(hover: hover) and (pointer: fine)").matches;
	if (!touch || finePointer) return;

	/* ---- the game can't capture a mouse on a touch screen, so pretend it did ---- */
	var locked = null;
	try {
		Object.defineProperty(Document.prototype, "pointerLockElement", { configurable: true, get: function () { return locked; } });
	} catch (e) {}
	function lockChanged() { try { document.dispatchEvent(new Event("pointerlockchange")); } catch (e) {} setMode(); }
	Element.prototype.requestPointerLock = function () { locked = this; setTimeout(lockChanged, 0); return Promise.resolve(); };
	Document.prototype.exitPointerLock = function () { if (locked) { locked = null; setTimeout(lockChanged, 0); } };

	/* ---- sending input to the game ---- */
	var KEYS = {
		W: [87, "w", "KeyW"], A: [65, "a", "KeyA"], S: [83, "s", "KeyS"], D: [68, "d", "KeyD"],
		SPACE: [32, " ", "Space"], SHIFT: [16, "Shift", "ShiftLeft", 1], ESC: [27, "Escape", "Escape"],
		E: [69, "e", "KeyE"], T: [84, "t", "KeyT"], F5: [116, "F5", "F5"], ENTER: [13, "Enter", "Enter"], BACK: [8, "Backspace", "Backspace"]
	};
	for (var n = 1; n <= 9; n++) KEYS["N" + n] = [48 + n, String(n), "Digit" + n];
	var down = {};
	function keyEvent(type, k) {
		var e;
		try { e = new KeyboardEvent(type, { key: k[1], code: k[2], location: k[3] || 0, bubbles: true, cancelable: true }); }
		catch (x) { e = document.createEvent("Event"); e.initEvent(type, true, true); }
		try { Object.defineProperty(e, "keyCode", { get: function () { return k[0]; } }); } catch (x) {}
		try { Object.defineProperty(e, "which", { get: function () { return k[0]; } }); } catch (x) {}
		window.dispatchEvent(e);
	}
	function press(name, on) {
		if (!!down[name] === on) return;
		down[name] = on;
		keyEvent(on ? "keydown" : "keyup", KEYS[name]);
	}
	function tapKey(name) {
		if (down[name]) press(name, false);
		press(name, true); setTimeout(function () { press(name, false); }, 70);
	}
	function typeKey(name) { keyEvent("keydown", KEYS[name]); keyEvent("keyup", KEYS[name]); }   // Backspace/Enter in text
	function typeChar(ch) {   // a character from the on-screen keyboard
		var up = ch.toUpperCase(), code = /[A-Z]/.test(up) ? up.charCodeAt(0) : /[0-9]/.test(ch) ? ch.charCodeAt(0) : ch === " " ? 32 : 0;
		var k = [code, ch, ""];
		keyEvent("keydown", k);
		if (code) keyEvent("keyup", k);   // the game types a key-code-0 character again on its key-up, so only send its key-down
	}

	function canvas() {
		var best = null, area = 0, all = document.getElementsByTagName("canvas");
		for (var i = 0; i < all.length; i++) { var c = all[i], a = c.clientWidth * c.clientHeight; if (a > area) { area = a; best = c; } }
		return best;
	}
	function mouseEvent(type, button, dx, dy) {
		var c = canvas(); if (!c) return;
		var r = c.getBoundingClientRect(), x = r.left + r.width / 2, y = r.top + r.height / 2;
		var e = new MouseEvent(type, { bubbles: true, cancelable: true, clientX: x, clientY: y, button: button || 0,
			buttons: type === "mouseup" ? 0 : (button === 2 ? 2 : 1), movementX: dx || 0, movementY: dy || 0 });
		try { Object.defineProperty(e, "movementX", { get: function () { return dx || 0; } }); } catch (x) {}
		try { Object.defineProperty(e, "movementY", { get: function () { return dy || 0; } }); } catch (x) {}
		c.dispatchEvent(e);
	}
	function mouseAt(type, x, y, button) {   // a mouse event at a screen point, for menus and the inventory
		var c = canvas(); if (!c) return;
		var r = c.getBoundingClientRect();
		var e = new MouseEvent(type, { bubbles: true, cancelable: true, clientX: x, clientY: y, button: button || 0,
			buttons: type === "mouseup" ? 0 : (button === 2 ? 2 : 1) });
		try { Object.defineProperty(e, "offsetX", { get: function () { return x - r.left; } }); } catch (q) {}
		try { Object.defineProperty(e, "offsetY", { get: function () { return y - r.top; } }); } catch (q) {}
		try { Object.defineProperty(e, "movementX", { get: function () { return 0; } }); } catch (q) {}
		try { Object.defineProperty(e, "movementY", { get: function () { return 0; } }); } catch (q) {}
		c.dispatchEvent(e);
	}
	var buttonsDown = {};
	function mouseButton(b, on) {
		if (!!buttonsDown[b] === on) return;
		buttonsDown[b] = on;
		mouseEvent(on ? "mousedown" : "mouseup", b);
	}

	/* ---- the controls ---- */
	var css = ""
		+ "#panesTouch{position:fixed;inset:0;z-index:2147483000;touch-action:none;-webkit-user-select:none;user-select:none;-webkit-touch-callout:none;font-family:sans-serif}"
		+ "#panesTouch.gui{pointer-events:none}"
		+ "#panesTouch .pt-world{position:absolute;inset:0}"
		+ "#panesTouch.gui .pt-world{display:none}"
		+ "#panesTouch .pt-b{position:absolute;box-sizing:border-box;background:rgba(160,160,160,.32);border:2px solid rgba(255,255,255,.38);"
		+ "border-radius:4px;display:flex;align-items:center;justify-content:center;color:rgba(255,255,255,.85);pointer-events:auto}"
		+ "#panesTouch .pt-b.on{background:rgba(220,220,220,.55);border-color:rgba(255,255,255,.75)}"
		+ "#panesTouch .pt-arrow{width:0;height:0;border-left:var(--a) solid transparent;border-right:var(--a) solid transparent;border-bottom:calc(var(--a)*1.3) solid rgba(255,255,255,.85)}"
		+ "#panesTouch .pt-dpad{position:absolute;pointer-events:auto}"
		+ "#panesTouch .pt-diag{display:none}"
		+ "#panesTouch.fwd .pt-diag{display:flex}"
		+ "#panesTouch .pt-sm{font-size:calc(var(--c)*.32);font-weight:bold}"
		+ "#panesTouch .pt-gui{position:absolute;pointer-events:auto;display:none}"
		+ "#panesTouch.gui .pt-gui{display:flex}"
		+ "#panesTouch .pt-guilayer{position:absolute;inset:0;display:none;pointer-events:auto}"
		+ "#panesTouch.gui .pt-guilayer{display:block}"
		+ "#panesTouch .pt-quick{display:none!important;width:auto!important;padding:0 .7em;font-size:calc(var(--c)*.24)}"
		+ "#panesTouch.gui.ingame .pt-quick{display:flex!important}"
		+ "#panesTouchKb{position:fixed;left:0;top:0;width:1px;height:1px;opacity:0;border:0;padding:0;font-size:16px}";
	var st = document.createElement("style"); st.textContent = css;

	var root = document.createElement("div"); root.id = "panesTouch"; root.className = "gui";
	var world = document.createElement("div"); world.className = "pt-world"; root.appendChild(world);
	function el(cls, parent, html) { var d = document.createElement("div"); d.className = cls; if (html) d.innerHTML = html; (parent || world).appendChild(d); return d; }

	// D-pad, bottom left: 3x3 grid. Up-left/up-right only show while walking forward, like Pocket Edition.
	var dpad = el("pt-dpad");
	var CELLS = { "1,0": ["W"], "0,1": ["A"], "2,1": ["D"], "1,2": ["S"], "0,0": ["W", "A"], "2,0": ["W", "D"] };
	var cellEls = {};
	function arrow(rot) { return '<div class="pt-arrow" style="transform:rotate(' + rot + 'deg)"></div>'; }
	cellEls["1,0"] = el("pt-b", dpad, arrow(0)); cellEls["0,1"] = el("pt-b", dpad, arrow(-90));
	cellEls["2,1"] = el("pt-b", dpad, arrow(90)); cellEls["1,2"] = el("pt-b", dpad, arrow(180));
	cellEls["0,0"] = el("pt-b pt-diag", dpad, arrow(-45)); cellEls["2,0"] = el("pt-b pt-diag", dpad, arrow(45));
	var sneakEl = el("pt-b pt-sm", dpad, "&#9660;"); sneakEl.title = "Sneak";

	var jumpEl = el("pt-b", null, '<div style="width:46%;height:46%;border-radius:50%;border:3px solid rgba(255,255,255,.85);box-sizing:border-box"></div>');
	var useEl = el("pt-b pt-sm", null, "USE");
	var pauseEl = el("pt-b pt-sm", null, "II");
	var chatEl = el("pt-b pt-sm", null, "&#128172;");
	var camEl = el("pt-b pt-sm", null, "&#128065;");
	var invEl = el("pt-b pt-sm", null, "&bull;&bull;&bull;");
	// in menus: a layer that turns touches into clicks/drags, close (Esc), Quick move (Shift) and the keyboard
	var guiLayer = el("pt-guilayer", root);
	var closeEl = el("pt-b pt-sm pt-gui", root, "&#10005;");
	var quickEl = el("pt-b pt-gui pt-quick", root, "&#8679; Quick move");
	var kbEl = el("pt-b pt-sm pt-gui", root, "&#9000;");
	var kb = document.createElement("input"); kb.id = "panesTouchKb"; kb.setAttribute("autocomplete", "off");
	kb.setAttribute("autocorrect", "off"); kb.setAttribute("autocapitalize", "off"); kb.setAttribute("spellcheck", "false");

	var C = 60;   // cell size in CSS pixels
	function layout() {
		var w = window.innerWidth, h = window.innerHeight;
		C = Math.round(Math.max(44, Math.min(78, Math.min(w, h) * 0.12)));
		root.style.setProperty("--c", C + "px"); root.style.setProperty("--a", Math.round(C * 0.2) + "px");
		var pad = Math.round(C * 0.35), gap = Math.round(C * 0.06);
		function place(e, x, y, s) { e.style.left = x + "px"; e.style.top = y + "px"; e.style.width = e.style.height = (s || C) + "px"; }
		dpad.style.left = pad + "px"; dpad.style.top = (h - pad - 3 * C) + "px";
		dpad.style.width = dpad.style.height = 3 * C + "px";
		for (var k in cellEls) { var p = k.split(","); place(cellEls[k], p[0] * C + gap / 2, p[1] * C + gap / 2, C - gap); }
		place(sneakEl, C + gap / 2, C + gap / 2, C - gap);
		place(jumpEl, w - pad - C * 1.25, h - pad - C * 1.25, C * 1.25);
		place(useEl, w - pad - C * 1.1, h - pad - C * 2.6, C * 0.95);
		var s = Math.round(C * 0.72);
		place(pauseEl, pad, pad, s); place(chatEl, w / 2 - s - 4, pad * 0.6, s); place(camEl, w / 2 + 4, pad * 0.6, s);
		place(closeEl, pad, pad, s); place(kbEl, w - pad - s, pad, s);
		place(quickEl, pad + s + 8, pad, s); quickEl.style.width = "";
		var hb = hotbar(); place(invEl, hb ? hb.right + 6 : w / 2 + 200, hb ? hb.bottom - s : h - s - 4, s);
	}

	// where the hotbar is, from Minecraft's automatic GUI scale (the largest scale that leaves at least 320x240)
	function hotbar() {
		var c = canvas(); if (!c || !c.width) return null;
		var ratio = c.width / (c.clientWidth || c.width), r = c.getBoundingClientRect();
		var f = 1; while (c.width / (f + 1) >= 320 && c.height / (f + 1) >= 240) f++;
		var cx = r.left + r.width / 2, slot = 20 * f / ratio;
		var left = cx - 91 * f / ratio, bottom = r.top + c.height / ratio, top = bottom - 22 * f / ratio;
		return { left: left, right: left + 182 * f / ratio, top: top, bottom: bottom, slot: slot };
	}

	/* ---- input handling ---- */
	function hold(elm, onDown, onUp) {
		elm.addEventListener("pointerdown", function (e) {
			e.preventDefault(); e.stopPropagation();
			try { elm.setPointerCapture(e.pointerId); } catch (x) {}
			elm.classList.add("on"); onDown(e);
		});
		function end(e) { if (!elm.classList.contains("on")) return; elm.classList.remove("on"); if (onUp) onUp(e); }
		elm.addEventListener("pointerup", end); elm.addEventListener("pointercancel", end);
	}
	hold(jumpEl, function () { press("SPACE", true); }, function () { press("SPACE", false); });
	hold(useEl, function () { mouseButton(2, true); }, function () { mouseButton(2, false); });
	hold(pauseEl, function () { tapKey("ESC"); });
	hold(invEl, function () { tapKey("E"); });
	hold(camEl, function () { tapKey("F5"); });
	hold(chatEl, function () { tapKey("T"); setTimeout(showKeyboard, 120); });
	hold(closeEl, function () { kb.blur(); tapKey("ESC"); });
	hold(kbEl, function () { showKeyboard(); });
	// Quick move: Shift held while on, so taps are Shift-clicks (inventory <-> hotbar, craft as many as you can)
	var quick = false, inGame = false;
	function setQuick(on) { quick = on; quickEl.classList.toggle("on", on); press("SHIFT", on); }
	quickEl.addEventListener("pointerdown", function (e) { e.preventDefault(); e.stopPropagation(); setQuick(!quick); });

	// menus and the inventory: tap = click, long-press = right click, drag = mouse drag
	var g = null, LONG = 380;
	guiLayer.addEventListener("pointerdown", function (e) {
		e.preventDefault();
		if (g) return;   // one finger at a time
		// a page element over the game (such as the port's own mobile box) gets the tap instead
		guiLayer.style.pointerEvents = "none"; root.style.pointerEvents = "none";
		var under = document.elementFromPoint(e.clientX, e.clientY);
		guiLayer.style.pointerEvents = ""; root.style.pointerEvents = "";
		if (under && under.tagName !== "CANVAS" && under !== document.body && under !== document.documentElement && !root.contains(under)) {
			if (typeof under.click === "function") under.click();
			return;
		}
		try { guiLayer.setPointerCapture(e.pointerId); } catch (x) {}
		var t = g = { id: e.pointerId, sx: e.clientX, sy: e.clientY, x: e.clientX, y: e.clientY, button: -1 };
		mouseAt("mousemove", t.x, t.y);
		t.timer = setTimeout(function () {
			if (g === t && t.button < 0) { t.button = 2; mouseAt("mousedown", t.sx, t.sy, 2); }   // long-press: right button
		}, LONG);
	});
	guiLayer.addEventListener("pointermove", function (e) {
		var t = g; if (!t || e.pointerId !== t.id) return;
		t.x = e.clientX; t.y = e.clientY;
		if (t.button < 0 && Math.abs(t.x - t.sx) + Math.abs(t.y - t.sy) > 8) {   // a drag with the left button
			clearTimeout(t.timer); t.button = 0; mouseAt("mousedown", t.sx, t.sy, 0);
		}
		mouseAt("mousemove", t.x, t.y, t.button > 0 ? 2 : 0);
	});
	function guiEnd(e) {
		var t = g; if (!t || e.pointerId !== t.id) return;
		g = null; clearTimeout(t.timer);
		if (t.button >= 0) mouseAt("mouseup", t.x, t.y, t.button);
		else if (e.type === "pointerup") { mouseAt("mousedown", t.x, t.y, 0); mouseAt("mouseup", t.x, t.y, 0); }   // tap
	}
	guiLayer.addEventListener("pointerup", guiEnd); guiLayer.addEventListener("pointercancel", guiEnd);

	// sneak in the middle of the D-pad stays on until tapped again, like Pocket Edition
	var sneaking = false;
	sneakEl.addEventListener("pointerdown", function (e) {
		e.preventDefault(); e.stopPropagation();
		sneaking = !sneaking; sneakEl.classList.toggle("on", sneaking); press("SHIFT", sneaking);
	});

	// D-pad: one finger, slide between arrows
	var dpadId = null, dpadKeys = [];
	function dpadSet(keys) {
		["W", "A", "S", "D"].forEach(function (k) { press(k, keys.indexOf(k) >= 0); });
		for (var c in cellEls) cellEls[c].classList.toggle("on", CELLS[c].join() === keys.join());
		root.classList.toggle("fwd", keys.indexOf("W") >= 0);
		dpadKeys = keys;
	}
	function dpadAt(e) {
		var r = dpad.getBoundingClientRect(), col = Math.floor((e.clientX - r.left) / C), row = Math.floor((e.clientY - r.top) / C);
		var key = col + "," + row;
		if ((key === "0,0" || key === "2,0") && dpadKeys.indexOf("W") < 0) key = "1,0";   // diagonals only while walking
		return CELLS[key] || (row < 0 ? ["W"] : []);
	}
	dpad.addEventListener("pointerdown", function (e) {
		if (e.target === sneakEl || dpadId !== null) return;
		e.preventDefault(); dpadId = e.pointerId;
		try { dpad.setPointerCapture(e.pointerId); } catch (x) {}
		dpadSet(dpadAt(e));
	});
	dpad.addEventListener("pointermove", function (e) { if (e.pointerId === dpadId) dpadSet(dpadAt(e)); });
	function dpadEnd(e) { if (e.pointerId === dpadId) { dpadId = null; dpadSet([]); } }
	dpad.addEventListener("pointerup", dpadEnd); dpad.addEventListener("pointercancel", dpadEnd);

	// what the crosshair is on and what the held item does (window.panesGameInfo, built into the game by build-touch.py)
	function info() { try { return (window.panesGameInfo && window.panesGameInfo()) || {}; } catch (x) { return {}; } }

	// the rest of the screen: drag to look, tap to place/use or hit, hold to break/hit or eat/drink/draw a bow,
	// tap the hotbar to pick a slot
	var looks = {}, LOOK = 1.6;
	world.addEventListener("pointerdown", function (e) {
		if (e.target !== world) return;
		e.preventDefault();
		var hb = hotbar();
		if (hb && e.clientY >= hb.top - 4 && e.clientX >= hb.left && e.clientX < hb.right) {
			var i = Math.min(8, Math.max(0, Math.floor((e.clientX - hb.left) / hb.slot)));
			tapKey("N" + (i + 1)); return;
		}
		try { world.setPointerCapture(e.pointerId); } catch (x) {}
		var t = looks[e.pointerId] = { x: e.clientX, y: e.clientY, sx: e.clientX, sy: e.clientY, at: Date.now(), moved: false, breaking: false };
		t.timer = setTimeout(function () {
			if (t.moved || looks[e.pointerId] !== t) return;
			var i = info();
			if (i.action && i.action !== "none") { t.using = true; mouseButton(2, true); return; }   // eat, drink, bow, shield
			t.breaking = true; mouseButton(0, true);
			// holding on a mob keeps hitting it, about as fast as a full-strength sword swing
			t.repeat = setInterval(function () {
				if (looks[e.pointerId] !== t || info().target !== "entity") return;
				mouseButton(0, false); mouseButton(0, true);
			}, 650);
		}, 280);
	});
	world.addEventListener("pointermove", function (e) {
		var t = looks[e.pointerId]; if (!t) return;
		var dx = e.clientX - t.x, dy = e.clientY - t.y;
		t.x = e.clientX; t.y = e.clientY;
		if (!t.moved && Math.abs(e.clientX - t.sx) + Math.abs(e.clientY - t.sy) > 12) t.moved = true;
		if (t.moved && (dx || dy)) mouseEvent("mousemove", 0, Math.round(dx * LOOK), Math.round(dy * LOOK));
	});
	function lookEnd(e) {
		var t = looks[e.pointerId]; if (!t) return;
		delete looks[e.pointerId]; clearTimeout(t.timer); clearInterval(t.repeat);
		if (t.breaking) mouseButton(0, false);
		else if (t.using) mouseButton(2, false);
		else if (!t.moved && e.type === "pointerup") {   // tap: hit a mob under the crosshair, otherwise place/use
			var b = info().target === "entity" ? 0 : 2;
			mouseButton(b, true); setTimeout(function () { mouseButton(b, false); }, 60);
		}
	}
	world.addEventListener("pointerup", lookEnd); world.addEventListener("pointercancel", lookEnd);
	// no page scrolling, zooming or long-press menus while playing, and no copied mouse clicks reaching the game
	root.addEventListener("touchstart", function (e) { if (e.target !== kb) e.preventDefault(); }, { passive: false });
	root.addEventListener("contextmenu", function (e) { e.preventDefault(); });

	// on-screen keyboard: what's typed in a hidden box goes to the game as key presses
	function showKeyboard() { kb.value = ""; try { kb.focus(); } catch (x) {} }
	kb.addEventListener("keydown", function (e) {
		e.stopPropagation();
		if (e.key === "Enter") { e.preventDefault(); typeKey("ENTER"); setTimeout(function () { if (locked) kb.blur(); }, 150); }
		else if (e.key === "Backspace" && !kb.value) { e.preventDefault(); typeKey("BACK"); }
	});
	kb.addEventListener("keyup", function (e) { e.stopPropagation(); });
	kb.addEventListener("keypress", function (e) { e.stopPropagation(); });
	kb.addEventListener("input", function (e) {
		if (e.inputType === "deleteContentBackward") typeKey("BACK");
		else if (e.data) for (var i = 0; i < e.data.length; i++) typeChar(e.data[i]);
		kb.value = "";
	});

	// in the world the controls show; in menus and the inventory they step aside so taps reach the game
	function setMode() {
		var inWorld = !!locked;
		if (inWorld) inGame = true;
		if (g) { clearTimeout(g.timer); if (g.button >= 0) mouseAt("mouseup", g.x, g.y, g.button); g = null; }
		if (quick) setQuick(false);
		root.className = (inWorld ? (dpadKeys.indexOf("W") >= 0 ? "fwd" : "") : "gui") + (inGame ? " ingame" : "");
		if (!inWorld) {
			dpadId = null; dpadSet([]);
			for (var id in looks) { clearTimeout(looks[id].timer); clearInterval(looks[id].repeat); if (looks[id].breaking) mouseButton(0, false); }
			mouseButton(0, false);
			looks = {}; press("SPACE", false); mouseButton(2, false);
			press("SHIFT", false);   // held Shift would turn inventory taps into shift-clicks
		} else { press("SHIFT", sneaking); layout(); }
	}
	function mount() {
		if (!document.body) return setTimeout(mount, 50);
		document.head.appendChild(st);
		if (!root.parentNode) { document.body.appendChild(root); document.body.appendChild(kb); }
		layout();
	}
	window.addEventListener("resize", function () { layout(); });
	// the game empties the page when it starts, so keep the controls attached
	setInterval(function () {
		if (document.body && (!root.parentNode || !kb.parentNode || !st.parentNode)) mount();
		else if (locked) layout();
	}, 1000);
	mount();
})();
