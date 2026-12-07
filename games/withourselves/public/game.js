/* With Ourselves: browser client. Menus, the station view (with line-of-sight fog), task mini-games,
 * meetings and voting. The server decides everything that matters; this draws it and sends what you do. */
(function () {
  'use strict';
  var M = window.WOMap;
  var $ = function (id) { return document.getElementById(id); };
  function el(tag, cls, text) { var e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; }
  var USE_RANGE = 1.5, KILL_RANGE = 1.5, REPORT_RANGE = 2.6;
  var touch = matchMedia('(pointer: coarse)').matches;
  if (touch) document.body.classList.add('touch');

  /* ---------------- sound (tiny synth, no files) ---------------- */
  var actx = null;
  function beep(freqs, dur, type, vol) {
    try {
      actx = actx || new (window.AudioContext || window.webkitAudioContext)();
      var t = actx.currentTime;
      freqs.forEach(function (f, i) {
        var o = actx.createOscillator(), g = actx.createGain();
        o.type = type || 'sine'; o.frequency.value = f;
        g.gain.setValueAtTime(0.0001, t + i * dur); g.gain.exponentialRampToValueAtTime(vol || 0.12, t + i * dur + 0.01); g.gain.exponentialRampToValueAtTime(0.0001, t + (i + 1) * dur);
        o.connect(g); g.connect(actx.destination); o.start(t + i * dur); o.stop(t + (i + 1) * dur + 0.02);
      });
    } catch (e) {}
  }
  var SND = {
    task: function () { beep([660, 880, 1320], 0.09, 'triangle'); },
    click: function () { beep([520], 0.05, 'square', 0.05); },
    kill: function () { beep([220, 110, 70], 0.12, 'sawtooth', 0.15); },
    meeting: function () { beep([880, 660, 880, 660], 0.16, 'square', 0.1); },
    alarm: function () { beep([440, 330, 440, 330], 0.22, 'sawtooth', 0.08); },
    vote: function () { beep([400, 600], 0.07, 'triangle'); },
    bad: function () { beep([180, 140], 0.1, 'square', 0.08); }
  };

  /* ---------------- characters (original design: round sprout critters) ---------------- */
  var COLORS = [['Red', '#e5484d'], ['Blue', '#3e63dd'], ['Green', '#30a46c'], ['Pink', '#e93d82'], ['Orange', '#f76b15'], ['Yellow', '#ffc53d'],
    ['Black', '#3a3f4b'], ['White', '#e8eaee'], ['Purple', '#8e4ec6'], ['Brown', '#8d6748'], ['Cyan', '#12a5b8'], ['Lime', '#99d52a']];
  function shade(hex, f) {
    var n = parseInt(hex.slice(1), 16), r = n >> 16, g = (n >> 8) & 255, b = n & 255;
    function c(v) { return Math.max(0, Math.min(255, Math.round(f < 0 ? v * (1 + f) : v + (255 - v) * f))); }
    return 'rgb(' + c(r) + ',' + c(g) + ',' + c(b) + ')';
  }
  // x, y: feet centre in pixels; s: one tile in pixels
  function critter(ctx, x, y, s, color, o) {
    o = o || {};
    var col = COLORS[color] ? COLORS[color][1] : '#888', t = o.t || 0, bob = o.moving ? Math.abs(Math.sin(t * 12)) * s * 0.06 : 0;
    var w = s * 0.38, h = s * 0.36, cy = y - h - bob;
    ctx.save();
    if (o.left) { ctx.translate(x, 0); ctx.scale(-1, 1); ctx.translate(-x, 0); }
    if (o.ghost) ctx.globalAlpha = 0.5;
    if (!o.ghost) {   // shadow + feet
      ctx.fillStyle = 'rgba(0,0,0,.28)'; ctx.beginPath(); ctx.ellipse(x, y, w * 0.95, h * 0.28, 0, 0, Math.PI * 2); ctx.fill();
      var step = o.moving ? Math.sin(t * 12) * s * 0.07 : 0;
      ctx.fillStyle = shade(col, -0.45);
      ctx.beginPath(); ctx.ellipse(x - w * 0.42 + step, y - s * 0.03, w * 0.3, h * 0.2, 0, 0, Math.PI * 2); ctx.fill();
      ctx.beginPath(); ctx.ellipse(x + w * 0.42 - step, y - s * 0.03, w * 0.3, h * 0.2, 0, 0, Math.PI * 2); ctx.fill();
    }
    // sprout
    ctx.strokeStyle = '#4f9a5a'; ctx.lineWidth = Math.max(1.5, s * 0.04); ctx.lineCap = 'round';
    ctx.beginPath(); ctx.moveTo(x - w * 0.1, cy - h * 0.92); ctx.quadraticCurveTo(x - w * 0.15, cy - h * 1.25, x - w * 0.02, cy - h * 1.42); ctx.stroke();
    ctx.fillStyle = '#7bd389';
    ctx.beginPath(); ctx.ellipse(x + w * 0.2, cy - h * 1.45, w * 0.3, h * 0.14, -0.5, 0, Math.PI * 2); ctx.fill();
    ctx.beginPath(); ctx.ellipse(x - w * 0.26, cy - h * 1.4, w * 0.22, h * 0.11, 0.6, 0, Math.PI * 2); ctx.fill();
    // body
    var g = ctx.createRadialGradient(x - w * 0.35, cy - h * 0.4, w * 0.1, x, cy, w * 1.2);
    g.addColorStop(0, shade(col, 0.25)); g.addColorStop(0.7, col); g.addColorStop(1, shade(col, -0.3));
    ctx.fillStyle = g; ctx.strokeStyle = 'rgba(10,12,20,.75)'; ctx.lineWidth = Math.max(1.2, s * 0.03);
    ctx.beginPath();
    if (o.ghost) {
      ctx.moveTo(x - w, cy); ctx.bezierCurveTo(x - w, cy - h * 1.35, x + w, cy - h * 1.35, x + w, cy);
      for (var i = 0; i <= 4; i++) { var px = x + w - i * w / 2; ctx.quadraticCurveTo(px - w / 4, cy + h * (0.95 + 0.15 * Math.sin(t * 6 + i)), px - w / 2, cy + h * 0.7); }
      ctx.closePath();
    } else ctx.ellipse(x, cy, w, h, 0, 0, Math.PI * 2);
    ctx.fill(); ctx.stroke();
    // eyes (looking the way they walk)
    var ex = x + w * 0.22, ey = cy - h * 0.22;
    ctx.fillStyle = '#fff';
    ctx.beginPath(); ctx.ellipse(ex - w * 0.3, ey, w * 0.2, h * 0.27, 0, 0, Math.PI * 2); ctx.fill();
    ctx.beginPath(); ctx.ellipse(ex + w * 0.2, ey, w * 0.2, h * 0.27, 0, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = '#141824';
    ctx.beginPath(); ctx.arc(ex - w * 0.24, ey + h * 0.04, w * 0.1, 0, Math.PI * 2); ctx.fill();
    ctx.beginPath(); ctx.arc(ex + w * 0.26, ey + h * 0.04, w * 0.1, 0, Math.PI * 2); ctx.fill();
    // cheeks
    ctx.fillStyle = 'rgba(255,140,150,.35)';
    ctx.beginPath(); ctx.ellipse(ex + w * 0.42, ey + h * 0.4, w * 0.12, h * 0.08, 0, 0, Math.PI * 2); ctx.fill();
    ctx.restore();
  }
  function bodyAt(ctx, x, y, s, color) {
    var col = COLORS[color] ? COLORS[color][1] : '#888', w = s * 0.42, h = s * 0.2;
    ctx.fillStyle = 'rgba(0,0,0,.3)'; ctx.beginPath(); ctx.ellipse(x, y + h * 0.3, w * 1.1, h * 0.8, 0, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = col; ctx.strokeStyle = 'rgba(10,12,20,.8)'; ctx.lineWidth = Math.max(1.2, s * 0.03);
    ctx.beginPath(); ctx.ellipse(x, y, w, h, 0, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
    ctx.strokeStyle = '#141824'; ctx.lineWidth = Math.max(1.5, s * 0.035);
    [[-0.3, 0], [0.15, 0]].forEach(function (e) {
      var cx = x + e[0] * w * 1.2, cy = y - h * 0.15, r = w * 0.12;
      ctx.beginPath(); ctx.moveTo(cx - r, cy - r); ctx.lineTo(cx + r, cy + r); ctx.moveTo(cx + r, cy - r); ctx.lineTo(cx - r, cy + r); ctx.stroke();
    });
    ctx.fillStyle = '#7bd389'; ctx.beginPath(); ctx.ellipse(x + w * 1.1, y - h * 0.6, w * 0.25, h * 0.3, 0.8, 0, Math.PI * 2); ctx.fill();
  }
  function critterIcon(color, size, o) {
    var c = document.createElement('canvas'), d = window.devicePixelRatio || 1;
    c.width = c.height = size * d; var x = c.getContext('2d'); x.scale(d, d);
    if (o && o.dead) bodyAt(x, size / 2, size * 0.62, size * 0.9, color);
    else critter(x, size / 2, size * 0.95, size * 1.05, color, o);
    return c;
  }

  /* ---------------- connection ---------------- */
  var ws = null, me = { id: null, name: '' }, room = null, G = null;
  var qs = new URLSearchParams(location.search);
  var nameIn = $('nameIn');
  nameIn.value = qs.get('name') || localStorage.getItem('wo:name') || 'Player' + Math.floor(Math.random() * 900 + 100);
  if (qs.get('name')) nameIn.disabled = true;
  var pending = null;
  function connect(then) {
    if (ws && ws.readyState === 1) return then && then();
    if (ws && ws.readyState === 0) { pending = then; return; }
    pending = then;
    ws = new WebSocket((location.protocol === 'https:' ? 'wss://' : 'ws://') + location.host + location.pathname.replace(/[^/]*$/, '') + 'ws');
    ws.onopen = function () { sendMsg({ t: 'hello', name: nameIn.value, color: +localStorage.getItem('wo:color') || null }); };
    ws.onmessage = function (e) { var m; try { m = JSON.parse(e.data); } catch (x) { return; } onMsg(m); };
    ws.onclose = function () { ws = null; if (room || G) { toMenu(); $('menuErr').textContent = 'Lost connection to the server.'; } };
  }
  function sendMsg(m) { if (ws && ws.readyState === 1) ws.send(JSON.stringify(m)); }
  function show(id) { ['menu', 'lobby', 'hud'].forEach(function (s) { $(s).classList.toggle('on', s === id); }); }
  function toMenu() { room = null; G = null; closeOv(); hideBig(); show('menu'); document.body.classList.remove('dead', 'alarming'); }
  function toast(t, ms) { var x = $('toast'); x.textContent = t; x.classList.add('on'); clearTimeout(x._t); x._t = setTimeout(function () { x.classList.remove('on'); }, ms || 2600); }

  function onMsg(m) {
    switch (m.t) {
      case 'welcome': me.id = m.id; me.name = m.name; var f = pending; pending = null; if (f) f(); return;
      case 'err': $('menuErr').textContent = m.text; toast(m.text); return;
      case 'left': toMenu(); if (m.text) $('menuErr').textContent = m.text; return;
      case 'room': room = m; if (m.state === 'lobby') { if (G && G.over) return; G = null; hideBig(); closeOv(); show('lobby'); drawLobby(); } return;
      case 'chat': return onChat(m);
      case 'start': return startGame(m);
    }
    if (!G) return;
    switch (m.t) {
      case 's': return onState(m);
      case 'pos': G.x = m.x; G.y = m.y; return;
      case 'taskOk': G.tasks.forEach(function (t) { if (t.id === m.id) t.done = true; }); SND.task(); drawTasks(); return;
      case 'killed': G.alive = false; document.body.classList.add('dead'); SND.kill(); closeOv(); bigFlash('You were taken out', 'by ' + COLORS[m.by][0] + '. Keep helping as a ghost.', '#a12d3a', 2600); drawTasks(); return;
      case 'alarm': SND.alarm(); return;
      case 'fixed': if (ovKind === 'panel' || ovKind === 'lights') closeOv(); toast('Sabotage fixed'); return;
      case 'meeting': return onMeeting(m);
      case 'voted': return onVoted(m);
      case 'result': return onResult(m);
      case 'resume': G.x = m.x; G.y = m.y; G.inMeeting = false; closeOv(); hideBig(); G.others = {}; return;
      case 'over': return onOver(m);
    }
  }

  /* ---------------- menu ---------------- */
  function saveName() { localStorage.setItem('wo:name', nameIn.value.trim()); }
  $('quickBtn').onclick = function () { saveName(); $('menuErr').textContent = ''; connect(function () { sendMsg({ t: 'quick' }); }); };
  $('createBtn').onclick = function () { saveName(); $('menuErr').textContent = ''; connect(function () { sendMsg({ t: 'create' }); }); };
  $('joinBtn').onclick = function () {
    var c = $('codeIn').value.trim().toUpperCase(); if (c.length !== 4) { $('menuErr').textContent = 'Room codes are 4 letters.'; return; }
    saveName(); $('menuErr').textContent = ''; connect(function () { sendMsg({ t: 'join', code: c }); });
  };
  $('codeIn').onkeydown = function (e) { if (e.key === 'Enter') $('joinBtn').onclick(); };
  if (qs.get('room')) { $('codeIn').value = qs.get('room'); }
  (function logo() {
    var c = $('logoArt'), x = c.getContext('2d');
    [[1, 60, 0.9], [4, 130, 1.05], [0, 200, 1.25], [10, 270, 1.05], [7, 330, 0.85]].forEach(function (a, i) {
      critter(x, a[1], 108, 70 * a[2], a[0], { left: i > 2, t: i });
    });
  })();

  /* ---------------- lobby ---------------- */
  var SETTINGS = [
    ['doubles', 'Doubles', [1, 2, 3]], ['killCd', 'Kill cooldown', [10, 15, 20, 25, 30, 45, 60], 's'], ['speed', 'Speed', [0.75, 1, 1.25, 1.5], '×'],
    ['vision', 'Crew vision', [3, 4, 5, 6, 7, 8, 9]], ['tasks', 'Tasks each', [2, 3, 4, 5, 6, 8, 10]], ['discuss', 'Discussion', [0, 15, 30, 45, 60, 90, 120], 's'],
    ['vote', 'Voting', [15, 30, 45, 60, 90, 120], 's'], ['emergencies', 'Emergency calls', [0, 1, 2, 3]], ['confirm', 'Reveal ejected roles', [true, false]], ['anon', 'Anonymous votes', [false, true]]
  ];
  function drawLobby() {
    var r = room, host = r.host === me.id;
    $('lobKind').textContent = r.pub ? 'Quick play' : 'Private room';
    $('lobCode').textContent = r.code;
    $('lobCount').textContent = r.players.length + '/' + r.max;
    var lp = $('lobPlayers'); lp.textContent = '';
    r.players.forEach(function (p) {
      var row = el('div', 'lp'); row.appendChild(critterIcon(p.color, 34));
      row.appendChild(el('b', null, p.name));
      if (p.id === r.host) row.appendChild(el('small', null, 'host'));
      if (p.bot) row.appendChild(el('small', null, 'bot'));
      if (p.id === me.id) row.appendChild(el('small', null, 'you'));
      if (host && p.id !== me.id && !r.pub) { var x = el('button', 'x', '✕'); x.title = 'Remove'; x.onclick = function () { sendMsg({ t: 'kick', id: p.id }); }; row.appendChild(x); }
      lp.appendChild(row);
    });
    $('hostBots').style.display = host && !r.pub ? '' : 'none';
    var sw = $('swatches'); sw.textContent = '';
    var mine = (r.players.find(function (p) { return p.id === me.id; }) || {}).color;
    COLORS.forEach(function (c, i) {
      var taken = r.players.some(function (p) { return p.color === i && p.id !== me.id; });
      var b = el('button', 'sw' + (i === mine ? ' mine' : '') + (taken ? ' taken' : '')); b.style.background = c[1]; b.title = c[0];
      b.onclick = function () { if (!taken) { sendMsg({ t: 'color', c: i }); localStorage.setItem('wo:color', i); } };
      sw.appendChild(b);
    });
    var st = $('lobSettings'); st.textContent = '';
    SETTINGS.forEach(function (d) {
      var row = el('label', 'setr' + (host && !r.pub ? '' : ' ro')); row.appendChild(el('span', null, d[1]));
      var s = el('select'); s.disabled = !(host && !r.pub);
      d[2].forEach(function (v) { var o = el('option', null, typeof v === 'boolean' ? (v ? 'On' : 'Off') : v + (d[3] || '')); o.value = String(v); if (String(r.settings[d[0]]) === String(v)) o.selected = true; s.appendChild(o); });
      s.onchange = function () { var o = {}; o[d[0]] = s.value === 'true' ? true : s.value === 'false' ? false : +s.value; sendMsg({ t: 'settings', s: o }); };
      row.appendChild(s); st.appendChild(row);
    });
    var sb = $('startBtn');
    sb.style.display = host && !r.pub ? '' : 'none';
    sb.disabled = r.players.length < r.min;
    sb.textContent = r.players.length < r.min ? 'Need ' + r.min + ' players (add bots)' : 'Start (' + r.players.length + ' players)';
    lobbyStatus();
  }
  function lobbyStatus() {
    if (!room) return;
    var s = $('lobStatus');
    if (room.state !== 'lobby') s.textContent = 'A game is in progress…';
    else if (room.pub && room.startAt > 0) {
      var left = Math.max(0, Math.ceil((room._startT - Date.now()) / 1000));
      s.textContent = 'Starting in ' + left + 's · more players can still join, bots fill the rest';
    } else s.textContent = room.pub ? 'Waiting for players…' : (room.host === me.id ? 'Share the code, add bots, and start when ready.' : 'Waiting for the host to start…');
  }
  setInterval(lobbyStatus, 500);
  var _drawLobby = drawLobby;
  drawLobby = function () { if (room && room.startAt) room._startT = Date.now() + room.startAt; _drawLobby(); };
  $('addBot').onclick = function () { sendMsg({ t: 'bot', add: true }); };
  $('rmBot').onclick = function () { sendMsg({ t: 'bot', add: false }); };
  $('startBtn').onclick = function () { sendMsg({ t: 'start' }); };
  $('leaveBtn').onclick = function () { sendMsg({ t: 'leave' }); toMenu(); };
  $('copyCode').onclick = function () { try { navigator.clipboard.writeText(room.code); toast('Code copied'); } catch (e) {} };
  $('lobChatForm').onsubmit = function (e) { e.preventDefault(); var i = $('lobChatIn'); if (i.value.trim()) sendMsg({ t: 'chat', text: i.value }); i.value = ''; };
  $('ghostForm').onsubmit = function (e) { e.preventDefault(); var i = $('ghostIn'); if (i.value.trim()) sendMsg({ t: 'chat', text: i.value }); i.value = ''; };
  function chatLine(m) {
    var d = el('div', 'cm' + (m.sys ? ' sys' : '') + (m.ghost ? ' gh' : ''));
    if (m.sys) d.textContent = m.text;
    else { var b = el('b', null, (m.ghost ? '👻 ' : '') + m.name); b.style.color = COLORS[m.color] ? COLORS[m.color][1] : '#fff'; d.appendChild(b); d.appendChild(document.createTextNode(m.text)); }
    return d;
  }
  function onChat(m) {
    var logs = [];
    if (!G) logs.push($('lobChat'));
    else if (G.inMeeting && $('meetLog')) logs.push($('meetLog'));
    else if (G.inMeeting && meet) { meet.early.push(m); return; }
    else if (!G.alive || m.ghost) logs.push($('ghostLog'));
    logs.forEach(function (l) { l.appendChild(chatLine(m)); l.scrollTop = l.scrollHeight; while (l.children.length > 120) l.firstChild.remove(); });
  }

  /* ---------------- game state ---------------- */
  function startGame(m) {
    closeOv(); hideBig();
    G = { role: m.role, doubles: m.doubles, tasks: m.tasks, x: m.x, y: m.y, settings: m.settings, speed: m.speed, alive: true, players: {}, others: {}, bodies: [],
      sab: null, bar: 0, kc: 10, sc: 15, ec: 15, em: m.settings.emergencies, vent: null, moving: false, left: false, inMeeting: false, over: false, t0: performance.now() };
    m.players.forEach(function (p) { G.players[p.id] = p; });
    G.myColor = G.players[me.id] ? G.players[me.id].color : 0;
    document.body.classList.remove('dead', 'alarming');
    $('ghostLog').textContent = '';
    show('hud'); drawTasks(); resize();
    var dbl = m.role === 'double';
    var mates = dbl ? m.doubles.filter(function (id) { return id !== me.id; }).map(function (id) { return G.players[id]; }) : [];
    var n = m.settings.doubles;
    bigReveal(dbl ? 'Double' : 'Crew', dbl ? (mates.length ? 'Your partner' + (mates.length > 1 ? 's: ' : ': ') + mates.map(function (p) { return p.name; }).join(', ') : 'Blend in. Take out the crew without being seen.')
      : 'Finish your tasks. ' + (Math.min(n, 3)) + ' Double' + (n > 1 ? 's are' : ' is') + ' hiding among the crew.', dbl ? '#ff5b5b' : '#7bd389', dbl ? [me.id].concat(mates.map(function (p) { return p.id; })) : Object.keys(G.players));
  }
  function onState(m) {
    var t = performance.now(), seen = {};
    m.p.forEach(function (a) {
      var o = G.others[a[0]];
      if (!o) o = G.others[a[0]] = { x: a[1], y: a[2], fx: a[1], fy: a[2] };
      o.px = o.x; o.py = o.y; o.tx = a[1]; o.ty = a[2]; o.at = t; o.moving = a[3]; o.left = a[4]; o.ghost = !!(a[5] & 1); o.scan = !!(a[5] & 2); o.vent = !!(a[5] & 4);
      if (Math.hypot(o.tx - o.x, o.ty - o.y) > 3) { o.x = o.tx; o.y = o.ty; }
      seen[a[0]] = 1;
    });
    for (var id in G.others) if (!seen[id]) delete G.others[id];
    G.bodies = m.b; G.bar = m.bar; G.kc = m.kc; G.sc = m.sc; G.ec = m.ec; G.em = m.em; G.vent = m.vent;
    if (G.alive && !m.alive) { G.alive = false; document.body.classList.add('dead'); drawTasks(); }
    var was = G.sab; G.sab = m.sab;
    if (!was && m.sab) { if (ovKind && ovKind !== 'map') closeOv(); }
    alarmUi();
  }
  function alarmUi() {
    var a = $('alarm'), s = G && G.sab;
    document.body.classList.toggle('alarming', !!s);
    if (!s) { a.classList.remove('on'); return; }
    a.classList.add('on');
    a.textContent = s.k === 'lights' ? '💡 The lights are out. Fix them in Power.' : '☢ Reactor meltdown in ' + Math.ceil(s.left) + 's! Two people must hold both panels in Reactor. (' + (s.a + s.b) + '/2)';
  }
  function drawTasks() {
    if (!G) return;
    var l = $('taskList'); l.textContent = '';
    var dbl = G.role === 'double';
    $('tpTitle').textContent = dbl ? 'Fake tasks (blend in)' : G.alive ? 'Tasks' : 'Tasks (as a ghost)';
    if (dbl) l.appendChild(el('div', 'ti alert', G.alive ? 'Take out the crew. Don’t get caught.' : 'You’re out. Your partner can still win.'));
    if (G.sab) l.appendChild(el('div', 'ti alert', G.sab.k === 'lights' ? 'Power: fix the lights' : 'Reactor: stop the meltdown'));
    G.tasks.forEach(function (t) { var d = M.TASK_BY[t.id]; l.appendChild(el('div', 'ti' + (t.done ? ' done' : '') + (dbl ? ' fake' : ''), M.ROOMS.find(function (r) { return r.id === d.room; }).name + ': ' + d.name)); });
  }
  $('tpTitle').onclick = function () { $('taskPanel').classList.toggle('min'); };

  /* ---------------- input ---------------- */
  var keys = {}, stick = { x: 0, y: 0, id: null };
  addEventListener('keydown', function (e) {
    if (e.target.tagName === 'INPUT') return;
    keys[e.key.toLowerCase()] = true;
    if (!G || G.inMeeting) return;
    var k = e.key.toLowerCase();
    if (k === 'escape') { if (ovKind && ovKind !== 'meeting') closeOv(); return; }
    if (ovKind && ovKind !== 'map') return;
    if (k === 'e' || k === ' ') { e.preventDefault(); $('useBtn').onclick(); }
    else if (k === 'q') $('killBtn').onclick();
    else if (k === 'r') $('reportBtn').onclick();
    else if (k === 'm') { if (ovKind === 'map') closeOv(); else openMap(); }
    else if (k === 'tab') { e.preventDefault(); $('taskPanel').classList.toggle('min'); }
  });
  addEventListener('keyup', function (e) { keys[e.key.toLowerCase()] = false; });
  addEventListener('blur', function () { keys = {}; });
  (function () {
    var s = $('stick'), knob = s.firstChild;
    function upd(e) {
      var r = s.getBoundingClientRect(), cx = r.left + r.width / 2, cy = r.top + r.height / 2, dx = e.clientX - cx, dy = e.clientY - cy, d = Math.hypot(dx, dy), max = r.width / 2;
      if (d > max) { dx *= max / d; dy *= max / d; }
      stick.x = dx / max; stick.y = dy / max; knob.style.transform = 'translate(' + dx + 'px,' + dy + 'px)';
    }
    s.addEventListener('pointerdown', function (e) { stick.id = e.pointerId; s.setPointerCapture(e.pointerId); upd(e); });
    s.addEventListener('pointermove', function (e) { if (e.pointerId === stick.id) upd(e); });
    function end(e) { if (e.pointerId !== stick.id) return; stick.id = null; stick.x = stick.y = 0; knob.style.transform = ''; }
    s.addEventListener('pointerup', end); s.addEventListener('pointercancel', end);
  })();
  function inputDir() {
    var x = 0, y = 0;
    if (keys.a || keys.arrowleft) x--; if (keys.d || keys.arrowright) x++;
    if (keys.w || keys.arrowup) y--; if (keys.s || keys.arrowdown) y++;
    if (stick.id != null) { x = stick.x; y = stick.y; if (Math.hypot(x, y) < 0.18) x = y = 0; }
    var d = Math.hypot(x, y); if (d > 1) { x /= d; y /= d; }
    return { x: x, y: y };
  }

  /* ---------------- what can I do here? ---------------- */
  function near(x, y, r) { return Math.hypot(x - G.x, y - G.y) <= r; }
  function useTarget() {
    if (!G || G.inMeeting) return null;
    if (G.vent) return null;
    var best = null, bd = 99;
    function cand(o, d) { if (d < bd) { bd = d; best = o; } }
    if (G.sab && G.alive) {
      if (G.sab.k === 'lights') { var L = M.PANELS.lights, dl = Math.hypot(L.x - G.x, L.y - G.y); if (dl <= USE_RANGE) cand({ k: 'lights', label: 'Fix' }, dl); }
      else ['A', 'B'].forEach(function (p) { var P = M.PANELS[p], d = Math.hypot(P.x - G.x, P.y - G.y); if (d <= USE_RANGE) cand({ k: 'panel', p: p, label: 'Hold' }, d); });
    }
    G.tasks.forEach(function (t) {
      if (t.done) return; var d0 = M.TASK_BY[t.id], d = Math.hypot(d0.x - G.x, d0.y - G.y);
      if (d <= USE_RANGE && (G.role === 'crew' || G.alive)) cand({ k: 'task', id: t.id, label: 'Use' }, d);
    });
    if (G.alive) { var db = Math.hypot(M.BUTTON.x - G.x, M.BUTTON.y - G.y); if (db <= M.BUTTON.range) cand({ k: 'button', label: 'Call' }, db - 0.6); }
    if (G.alive && G.role === 'double') M.VENTS.forEach(function (v) { var d = Math.hypot(v.x - G.x, v.y - G.y); if (d <= USE_RANGE) cand({ k: 'vent', id: v.id, label: 'Vent' }, d - 0.2); });
    return best;
  }
  function reportTarget() {
    if (!G || !G.alive || G.vent) return null;
    var best = null, bd = REPORT_RANGE;
    G.bodies.forEach(function (b) { var d = Math.hypot(b[1] - G.x, b[2] - G.y); if (d <= bd) { bd = d; best = b; } });
    return best;
  }
  function killTarget() {
    if (!G || !G.alive || G.role !== 'double' || G.vent || G.kc > 0) return null;
    var best = null, bd = KILL_RANGE;
    for (var id in G.others) {
      var o = G.others[id]; if (o.ghost || o.vent || G.doubles.indexOf(id) >= 0) continue;
      var d = Math.hypot(o.x - G.x, o.y - G.y); if (d <= bd) { bd = d; best = id; }
    }
    return best;
  }
  $('useBtn').onclick = function () {
    var u = useTarget(); if (!u) return;
    SND.click();
    if (u.k === 'task') openTask(u.id);
    else if (u.k === 'button') {
      if (G.em <= 0) return toast('You have no emergency calls left.');
      if (G.ec > 0) return toast('The button works again in ' + Math.ceil(G.ec) + 's.');
      if (G.sab && G.sab.k === 'meltdown') return toast('You can’t call a meeting during a meltdown.');
      sendMsg({ t: 'emergency' });
    }
    else if (u.k === 'vent') sendMsg({ t: 'vent', go: 'enter' });
    else if (u.k === 'lights') openSwitches(true);
    else if (u.k === 'panel') openPanel(u.p);
  };
  $('reportBtn').onclick = function () { var b = reportTarget(); if (b) sendMsg({ t: 'report', id: b[0] }); };
  $('killBtn').onclick = function () { var k = killTarget(); if (k) { sendMsg({ t: 'kill', id: k }); SND.kill(); } };
  $('sabBtn').onclick = function () { if (G && G.role === 'double' && G.alive) openMap(); };
  $('mapBtn').onclick = function () { if (ovKind === 'map') closeOv(); else openMap(); };
  function hudButtons() {
    var u = useTarget(), r = reportTarget(), dbl = G.role === 'double' && G.alive, k = killTarget();
    var ub = $('useBtn'); ub.classList.toggle('ready', !!u); ub.querySelector('span').textContent = u ? u.label : 'Use';
    ub.querySelector('b').textContent = u && u.k === 'vent' ? '🕳' : u && u.k === 'button' ? '🚨' : '✋';
    $('reportBtn').classList.toggle('ready', !!r);
    $('reportBtn').classList.toggle('hide', !G.alive);
    var kb = $('killBtn'); kb.classList.toggle('hide', !dbl); kb.classList.toggle('ready', !!k); kb.querySelector('em').textContent = dbl && G.kc > 0 ? Math.ceil(G.kc) : '';
    var sb = $('sabBtn'); sb.classList.toggle('hide', !dbl); sb.classList.toggle('ready', dbl && !G.sab && G.sc <= 0);
    // vents: where can I go from here?
    var vu = $('ventUi');
    if (G.vent) {
      if (vu.dataset.v !== G.vent) {
        vu.textContent = ''; vu.dataset.v = G.vent;
        M.VENT_BY[G.vent].links.forEach(function (id) { var v = M.VENT_BY[id], b = el('button', 'btn', '→ ' + M.roomName(v.x, v.y)); b.onclick = function () { sendMsg({ t: 'vent', go: id }); }; vu.appendChild(b); });
        var x = el('button', 'btn acc', 'Climb out'); x.onclick = function () { sendMsg({ t: 'vent', go: 'exit' }); }; vu.appendChild(x);
      }
      vu.classList.add('on');
    } else { vu.classList.remove('on'); vu.dataset.v = ''; }
    $('roomLbl').textContent = M.roomName(G.x, G.y);
    $('barFill').style.width = Math.round(G.bar * 100) + '%';
  }

  /* ---------------- overlays: tasks and mini-games ---------------- */
  var ovKind = null, ovCleanup = null;
  function openOv(kind, build, wide) {
    closeOv();
    ovKind = kind; var box = $('ovBox'); box.textContent = ''; box.className = 'ovbox' + (wide ? ' wide' : '');
    if (kind !== 'meeting') { var x = el('button', 'ovclose', '✕'); x.onclick = closeOv; box.appendChild(x); }
    ovCleanup = build(box) || null;
    $('ov').classList.add('on');
  }
  function closeOv() {
    if (ovCleanup) { var f = ovCleanup; ovCleanup = null; try { f(); } catch (e) {} }
    ovKind = null; $('ov').classList.remove('on');
  }
  $('ov').addEventListener('pointerdown', function (e) { if (e.target === $('ov') && ovKind && ovKind !== 'meeting') closeOv(); });
  function finishTask(id) { sendMsg({ t: 'taskDone', id: id }); ovCleanup = null; closeOv(); }
  function openTask(id) {
    var d = M.TASK_BY[id], fake = G.role === 'double';
    sendMsg({ t: 'taskStart', id: id });
    openOv('task', function (box) {
      box.appendChild(el('h2', null, d.name));
      box.appendChild(el('p', null, M.ROOMS.find(function (r) { return r.id === d.room; }).name + (fake ? ' · it’s a fake task, but play along' : '')));
      var wrap = el('div', 'mg'); box.appendChild(wrap);
      var done = function () { if (fake) { closeOv(); toast('Looks convincing.'); } else finishTask(id); };
      var stop = (GAMES[d.type] || GAMES.hold)(wrap, done);
      return function () { if (stop) stop(); sendMsg({ t: 'taskStop' }); };
    });
  }
  function holdGame(wrap, done, secs, label) {
    var b = el('button', 'holdbtn', label || 'HOLD'), pr = el('div', 'prog'), bar = el('i'); pr.appendChild(bar);
    wrap.appendChild(b); wrap.appendChild(pr); wrap.appendChild(el('div', 'hint', 'Hold the button until the bar fills.'));
    var held = false, prog = 0, last = 0, raf = 0;
    function tick(t) { if (held) { prog += (t - (last || t)) / 1000 / secs; last = t; } else last = 0; bar.style.width = Math.min(100, prog * 100) + '%'; if (prog >= 1) return done(); raf = requestAnimationFrame(tick); }
    function on(e) { e.preventDefault(); held = true; b.classList.add('down'); }
    function off() { held = false; last = 0; b.classList.remove('down'); }
    b.addEventListener('pointerdown', on); addEventListener('pointerup', off); addEventListener('pointercancel', off);
    raf = requestAnimationFrame(tick);
    return function () { cancelAnimationFrame(raf); removeEventListener('pointerup', off); removeEventListener('pointercancel', off); };
  }
  var GAMES = {
    hold: function (wrap, done) { return holdGame(wrap, done, 3.8); },
    download: function (wrap, done) {
      var pr = el('div', 'prog'), bar = el('i'), txt = el('div', 'hint', 'Downloading… keep this open.'); pr.appendChild(bar);
      wrap.appendChild(el('div', null, '📡 → 💾')); wrap.appendChild(pr); wrap.appendChild(txt);
      var t0 = performance.now(), raf;
      (function tick(t) { var p = (t - t0) / 6800; bar.style.width = Math.min(100, p * 100) + '%'; txt.textContent = 'Downloading… ' + Math.min(100, Math.floor(p * 100)) + '%'; if (p >= 1) return done(); raf = requestAnimationFrame(tick); })(t0);
      return function () { cancelAnimationFrame(raf); };
    },
    scan: function (wrap, done) {
      var pr = el('div', 'prog'), bar = el('i'), txt = el('div', 'hint', 'Scanning… stand still.'); pr.appendChild(bar);
      wrap.appendChild(critterIcon(G.myColor, 110)); wrap.appendChild(pr); wrap.appendChild(txt);
      var t0 = performance.now(), raf;
      (function tick(t) { var p = (t - t0) / 6800; bar.style.width = Math.min(100, p * 100) + '%'; if (p >= 1) { txt.textContent = 'All clear.'; return setTimeout(done, 300); } raf = requestAnimationFrame(tick); })(t0);
      return function () { cancelAnimationFrame(raf); };
    },
    sequence: function (wrap, done) {
      var nums = [1, 2, 3, 4, 5, 6, 7, 8].sort(function () { return Math.random() - 0.5; }), next = 1, g = el('div', 'seq');
      nums.forEach(function (n) {
        var b = el('button', null, n);
        b.onclick = function () {
          if (n === next) { b.classList.add('ok'); next++; SND.click(); if (next > 8) setTimeout(done, 250); }
          else { SND.bad(); next = 1; g.querySelectorAll('button').forEach(function (x) { x.classList.remove('ok'); x.classList.add('bad'); setTimeout(function () { x.classList.remove('bad'); }, 300); }); }
        };
        g.appendChild(b);
      });
      wrap.appendChild(g); wrap.appendChild(el('div', 'hint', 'Press 1 to 8 in order.'));
    },
    switches: function (wrap, done) { return switchesGame(wrap, done); },
    wires: function (wrap, done) {
      var cols = ['#e5484d', '#3e63dd', '#ffc53d', '#e93d82'], right = cols.slice().sort(function () { return Math.random() - 0.5; });
      var c = el('canvas'); c.width = 340; c.height = 260; wrap.appendChild(c); wrap.appendChild(el('div', 'hint', 'Drag each wire to the matching colour.'));
      var x = c.getContext('2d'), links = {}, drag = null;
      function ly(i) { return 40 + i * 60; }
      function draw() {
        x.clearRect(0, 0, 340, 260);
        cols.forEach(function (col, i) {
          x.fillStyle = col; x.fillRect(10, ly(i) - 10, 34, 20); var j = right.indexOf(col); x.fillRect(296, ly(j) - 10, 34, 20);
          if (links[col] != null) { x.strokeStyle = col; x.lineWidth = 10; x.lineCap = 'round'; x.beginPath(); x.moveTo(44, ly(i)); x.bezierCurveTo(170, ly(i), 170, ly(links[col]), 296, ly(links[col])); x.stroke(); }
        });
        if (drag) { x.strokeStyle = drag.col; x.lineWidth = 10; x.lineCap = 'round'; x.beginPath(); x.moveTo(44, ly(drag.i)); x.lineTo(drag.x, drag.y); x.stroke(); }
      }
      function pt(e) { var r = c.getBoundingClientRect(); return { x: (e.clientX - r.left) * 340 / r.width, y: (e.clientY - r.top) * 260 / r.height }; }
      c.addEventListener('pointerdown', function (e) { var p = pt(e); if (p.x > 90) return; var i = Math.round((p.y - 40) / 60); if (i < 0 || i > 3) return; drag = { i: i, col: cols[i], x: p.x, y: p.y }; c.setPointerCapture(e.pointerId); delete links[cols[i]]; draw(); });
      c.addEventListener('pointermove', function (e) { if (!drag) return; var p = pt(e); drag.x = p.x; drag.y = p.y; draw(); });
      c.addEventListener('pointerup', function (e) {
        if (!drag) return; var p = pt(e), j = Math.round((p.y - 40) / 60);
        if (p.x > 250 && j >= 0 && j < 4 && right[j] === drag.col) { links[drag.col] = j; SND.click(); }
        drag = null; draw();
        if (Object.keys(links).length === 4) setTimeout(done, 300);
      });
      draw();
    },
    dial: function (wrap, done) {
      var c = el('canvas'); c.width = 260; c.height = 260; wrap.appendChild(c);
      var hint = el('div', 'hint', 'Turn the dial (drag, or ← →) until it lines up with the green mark, then hold it there.'); wrap.appendChild(hint);
      var x = c.getContext('2d'), target = Math.random() * Math.PI * 2, ang = target + Math.PI * (0.6 + Math.random()), good = 0, last = performance.now(), raf, drag = false;
      function draw() {
        x.clearRect(0, 0, 260, 260); x.fillStyle = '#1b2033'; x.beginPath(); x.arc(130, 130, 110, 0, 7); x.fill();
        x.strokeStyle = '#3fb760'; x.lineWidth = 8; x.beginPath(); x.arc(130, 130, 104, target - 0.12, target + 0.12); x.stroke();
        x.strokeStyle = '#2a3047'; x.lineWidth = 2; for (var i = 0; i < 24; i++) { var a = i / 24 * Math.PI * 2; x.beginPath(); x.moveTo(130 + Math.cos(a) * 88, 130 + Math.sin(a) * 88); x.lineTo(130 + Math.cos(a) * 98, 130 + Math.sin(a) * 98); x.stroke(); }
        x.fillStyle = '#3a4260'; x.beginPath(); x.arc(130, 130, 70, 0, 7); x.fill();
        x.strokeStyle = aligned() ? '#7bd389' : '#ffd34d'; x.lineWidth = 8; x.lineCap = 'round'; x.beginPath(); x.moveTo(130, 130); x.lineTo(130 + Math.cos(ang) * 92, 130 + Math.sin(ang) * 92); x.stroke();
      }
      function aligned() { var d = Math.atan2(Math.sin(ang - target), Math.cos(ang - target)); return Math.abs(d) < 0.12; }
      function setFrom(e) { var r = c.getBoundingClientRect(); ang = Math.atan2(e.clientY - r.top - r.height / 2, e.clientX - r.left - r.width / 2); }
      c.addEventListener('pointerdown', function (e) { drag = true; c.setPointerCapture(e.pointerId); setFrom(e); });
      c.addEventListener('pointermove', function (e) { if (drag) setFrom(e); });
      c.addEventListener('pointerup', function () { drag = false; });
      function key(e) { if (e.key === 'ArrowLeft') ang -= 0.05; if (e.key === 'ArrowRight') ang += 0.05; }
      addEventListener('keydown', key);
      (function tick(t) { var dt = (t - last) / 1000; last = t; good = aligned() ? good + dt : 0; draw(); if (good >= 0.9) return done(); raf = requestAnimationFrame(tick); })(last);
      return function () { cancelAnimationFrame(raf); removeEventListener('keydown', key); };
    },
    slider: function (wrap, done) {
      var c = el('canvas'); c.width = 360; c.height = 140; wrap.appendChild(c);
      var hint = el('div', 'hint', 'Drag the badge through the reader, not too fast and not too slow.'); wrap.appendChild(hint);
      var x = c.getContext('2d'), bx = 20, drag = null, t0 = 0;
      function draw() {
        x.clearRect(0, 0, 360, 140); x.fillStyle = '#2a3047'; x.fillRect(10, 70, 340, 30); x.fillStyle = '#141824'; x.fillRect(10, 80, 340, 10);
        x.fillStyle = '#e8eaee'; x.fillRect(bx, 30, 90, 56); x.fillStyle = '#3e63dd'; x.fillRect(bx + 8, 38, 26, 26); x.fillStyle = '#9aa2b6'; x.fillRect(bx + 40, 42, 40, 6); x.fillRect(bx + 40, 54, 30, 6);
      }
      function px(e) { var r = c.getBoundingClientRect(); return (e.clientX - r.left) * 360 / r.width; }
      c.addEventListener('pointerdown', function (e) { var p = px(e); if (p < bx || p > bx + 90) return; drag = p - bx; t0 = performance.now(); c.setPointerCapture(e.pointerId); });
      c.addEventListener('pointermove', function (e) { if (drag == null) return; bx = Math.max(20, Math.min(250, px(e) - drag)); draw(); });
      c.addEventListener('pointerup', function () {
        if (drag == null) return; drag = null;
        var dt = (performance.now() - t0) / 1000;
        if (bx >= 245) { if (dt < 0.45) { hint.textContent = 'Too fast. Try again.'; SND.bad(); } else if (dt > 1.6) { hint.textContent = 'Too slow. Try again.'; SND.bad(); } else { hint.textContent = 'Accepted.'; draw(); return setTimeout(done, 300); } }
        else hint.textContent = 'Swipe it all the way through.';
        bx = 20; draw();
      });
      draw();
    }
  };
  function switchesGame(wrap, done) {
    var g = el('div', 'sws'), st = [];
    for (var i = 0; i < 5; i++) st.push(Math.random() < 0.5);
    if (st.every(Boolean)) st[2] = false;
    st.forEach(function (on, i) {
      var b = el('button', 'swc' + (on ? ' on' : '')); b.appendChild(el('i'));
      b.onclick = function () { st[i] = !st[i]; b.classList.toggle('on', st[i]); SND.click(); if (st.every(Boolean)) setTimeout(done, 300); };
      g.appendChild(b);
    });
    wrap.appendChild(g); wrap.appendChild(el('div', 'hint', 'Flip every switch up to green.'));
  }
  function openSwitches() {
    openOv('lights', function (box) {
      box.appendChild(el('h2', null, 'Light switches')); box.appendChild(el('p', null, 'Power'));
      var w = el('div', 'mg'); box.appendChild(w);
      switchesGame(w, function () { sendMsg({ t: 'fixLights' }); closeOv(); });
    });
  }
  function openPanel(p) {
    openOv('panel', function (box) {
      box.appendChild(el('h2', null, M.PANELS[p].name)); box.appendChild(el('p', null, 'Keep your hand on the scanner. Someone else must hold the other panel at the same time.'));
      var w = el('div', 'panelhold mg'), b = el('button', 'holdbtn', '✋ HOLD'), hands = el('div', 'hands'), ha = el('span', null, 'Panel A'), hb = el('span', null, 'Panel B');
      hands.appendChild(ha); hands.appendChild(hb); w.appendChild(b); w.appendChild(hands); box.appendChild(w);
      var held = false;
      function on(e) { e.preventDefault(); held = true; b.classList.add('down'); sendMsg({ t: 'panel', p: p, on: true }); }
      function off() { if (!held) return; held = false; b.classList.remove('down'); sendMsg({ t: 'panel', p: p, on: false }); }
      b.addEventListener('pointerdown', on); addEventListener('pointerup', off); addEventListener('pointercancel', off);
      var iv = setInterval(function () { if (!G || !G.sab) return; ha.classList.toggle('on', !!G.sab.a); hb.classList.toggle('on', !!G.sab.b); }, 150);
      return function () { off(); clearInterval(iv); removeEventListener('pointerup', off); removeEventListener('pointercancel', off); };
    });
  }
  function openMap() {
    if (!G) return;
    openOv('map', function (box) {
      box.appendChild(el('h2', null, G.role === 'double' && G.alive ? 'Map · Sabotage' : 'Map'));
      var c = el('canvas'), sc = 9; c.width = M.W * sc; c.height = (M.H - 1) * sc; c.style.width = '100%'; box.appendChild(c);
      var x = c.getContext('2d'), raf;
      function draw() {
        x.clearRect(0, 0, c.width, c.height);
        x.fillStyle = '#4a5270'; M.HALLS.forEach(function (h) { x.fillRect(h.x * sc, h.y * sc, h.w * sc, h.h * sc); });
        M.ROOMS.forEach(function (r) { x.fillStyle = '#5c6688'; x.fillRect(r.x * sc, r.y * sc, r.w * sc, r.h * sc); x.fillStyle = '#e8eaf2'; x.font = 'bold 11px system-ui'; x.textAlign = 'center'; x.fillText(r.name, (r.x + r.w / 2) * sc, (r.y + r.h / 2) * sc + 4); });
        G.tasks.forEach(function (t) { if (t.done) return; var d = M.TASK_BY[t.id]; x.fillStyle = G.role === 'double' ? '#ff9a9a' : '#ffd34d'; x.beginPath(); x.arc(d.x * sc, d.y * sc, 4, 0, 7); x.fill(); });
        if (G.sab) { x.fillStyle = (performance.now() / 300 | 0) % 2 ? '#ff5b5b' : '#fff'; (G.sab.k === 'lights' ? ['lights'] : ['A', 'B']).forEach(function (k) { var P = M.PANELS[k]; x.beginPath(); x.arc(P.x * sc, P.y * sc, 6, 0, 7); x.fill(); }); }
        x.fillStyle = COLORS[G.myColor][1]; x.strokeStyle = '#fff'; x.lineWidth = 2; x.beginPath(); x.arc(G.x * sc, G.y * sc, 6, 0, 7); x.fill(); x.stroke();
        raf = requestAnimationFrame(draw);
      }
      draw();
      if (G.role === 'double' && G.alive) {
        var row = el('div', 'row2'); row.style.marginTop = '10px';
        [['lights', '💡 Cut the lights'], ['meltdown', '☢ Reactor meltdown']].forEach(function (s) {
          var b = el('button', 'btn', s[1]); b.disabled = !!G.sab || G.sc > 0;
          if (G.sc > 0 && !G.sab) b.textContent += ' (' + Math.ceil(G.sc) + 's)';
          b.onclick = function () { sendMsg({ t: 'sabotage', k: s[0] }); closeOv(); };
          row.appendChild(b);
        });
        box.appendChild(row);
      }
      return function () { cancelAnimationFrame(raf); };
    }, true);
  }

  /* ---------------- meetings ---------------- */
  var meet = null;
  function onMeeting(m) {
    G.inMeeting = true; SND.meeting();
    var ends1 = Date.now() + m.discuss * 1000, ends2 = ends1 + m.vote * 1000;
    meet = { m: m, sel: null, voted: {}, myVote: null, ends1: ends1, ends2: ends2, early: [] };
    var caller = G.players[m.caller] || { name: '?' };
    var dead = m.bodyId && G.players[m.bodyId] ? G.players[m.bodyId].name : m.body != null ? COLORS[m.body][0] : '';
    bigFlash(m.body != null ? 'Body reported!' : 'Emergency meeting!', m.body != null ? caller.name + ' found ' + dead + ' in ' + m.where + '.' : caller.name + ' pressed the button.', m.body != null ? '#ffb347' : '#ff5b5b', 2000);
    setTimeout(drawMeeting, 2000);
  }
  function drawMeeting() {
    if (!meet || !G || !G.inMeeting) return;
    var m = meet.m;
    openOv('meeting', function (box) {
      box.classList.add('meet');
      var h = el('div', 'mhead'), title = el('h2', null, m.body != null ? 'Who did it?' : 'Emergency meeting'), timer = el('span', 'mtimer');
      h.appendChild(title); h.appendChild(timer); box.appendChild(h);
      var who = m.bodyId && G.players[m.bodyId] ? G.players[m.bodyId].name : m.body != null ? COLORS[m.body][0] : '';
      var sub = el('p', null, m.body != null ? (G.players[m.caller] || {}).name + ' found ' + who + '’s body in ' + m.where + '.' : (G.players[m.caller] || {}).name + ' called a meeting.');
      box.appendChild(sub);
      var grid = el('div', 'mgrid'); box.appendChild(grid);
      var cards = {};
      m.players.forEach(function (p) {
        var c = el('button', 'mcard' + (p.alive ? '' : ' dead')); c.appendChild(critterIcon(p.color, 38, { dead: !p.alive }));
        c.appendChild(el('b', null, p.name + (p.id === me.id ? ' (you)' : '')));
        var dots = el('span', 'dots'); c.appendChild(dots); c.appendChild(el('span', 'vb', 'VOTED'));
        c.onclick = function () { if (!canVote() || !p.alive) return; meet.sel = p.id; Object.keys(cards).forEach(function (k) { cards[k].classList.toggle('sel', k === p.id); }); confirm.disabled = false; confirm.textContent = 'Vote ' + p.name; };
        cards[p.id] = c; c.dots = dots; grid.appendChild(c);
      });
      meet.cards = cards;
      var foot = el('div', 'mfoot'), skip = el('button', 'btn', 'Skip vote'), confirm = el('button', 'btn acc', 'Pick someone');
      confirm.disabled = true;
      skip.onclick = function () { if (canVote()) { meet.myVote = 'skip'; sendMsg({ t: 'vote', id: 'skip' }); SND.vote(); upd(); } };
      confirm.onclick = function () { if (canVote() && meet.sel) { meet.myVote = meet.sel; sendMsg({ t: 'vote', id: meet.sel }); SND.vote(); upd(); } };
      foot.appendChild(skip); foot.appendChild(confirm); box.appendChild(foot);
      var chat = el('div', 'mchat'), log = el('div', 'chatlog'); log.id = 'meetLog';
      var f = el('form', 'chatin'), inp = el('input'); inp.maxLength = 140; inp.placeholder = G.alive ? 'Talk it out…' : 'Ghosts can only talk to ghosts'; inp.autocomplete = 'off';
      f.appendChild(inp); f.appendChild(el('button', 'btn', 'Send'));
      f.onsubmit = function (e) { e.preventDefault(); if (inp.value.trim()) sendMsg({ t: 'chat', text: inp.value }); inp.value = ''; };
      chat.appendChild(log); chat.appendChild(f); box.appendChild(chat);
      meet.early.forEach(function (c) { log.appendChild(chatLine(c)); }); meet.early = [];
      function canVote() { return G.alive && !meet.myVote && Date.now() >= meet.ends1; }
      function upd() {
        var t = Date.now();
        timer.textContent = t < meet.ends1 ? 'Discuss: ' + Math.ceil((meet.ends1 - t) / 1000) + 's' : 'Vote: ' + Math.max(0, Math.ceil((meet.ends2 - t) / 1000)) + 's';
        var on = canVote(); skip.disabled = !on; if (!on) confirm.disabled = true;
        if (meet.myVote) { confirm.textContent = meet.myVote === 'skip' ? '—' : 'Voted'; skip.textContent = meet.myVote === 'skip' ? 'Skipped' : 'Skip vote'; }
        else if (!G.alive) { confirm.textContent = 'Ghosts can’t vote'; }
        else if (t < meet.ends1) confirm.textContent = 'Voting opens soon';
        else if (!meet.sel) confirm.textContent = 'Pick someone';
        Object.keys(meet.voted).forEach(function (id) { if (cards[id]) cards[id].classList.add('hasvoted'); });
      }
      var iv = setInterval(upd, 250); upd();
      setTimeout(function () { if (touch) return; inp.focus(); }, 100);
      return function () { clearInterval(iv); };
    }, true);
  }
  function onVoted(m) { if (!meet) return; meet.voted[m.id] = 1; if (meet.cards && meet.cards[m.id]) meet.cards[m.id].classList.add('hasvoted'); SND.click(); }
  function onResult(m) {
    // show the votes on the cards for a moment, then the ejection
    if (meet && meet.cards && m.votes) {
      Object.keys(m.votes).forEach(function (target) { var c = meet.cards[target]; if (!c) return; m.votes[target].forEach(function (v) { var d = el('i'); d.style.background = COLORS[(G.players[v] || {}).color || 0][1]; c.dots.appendChild(d); }); });
    } else if (meet && meet.cards) Object.keys(m.counts).forEach(function (target) { var c = meet.cards[target]; if (c) c.dots.textContent = m.counts[target] + ' votes'; });
    setTimeout(function () {
      closeOv(); meet = null;
      var p = m.ejected ? G.players[m.ejected] : null;
      if (p && m.ejected === me.id) { G.alive = false; document.body.classList.add('dead'); }
      var title = p ? p.name + (m.wasDouble === true ? ' was a Double.' : m.wasDouble === false ? ' was not a Double.' : ' was ejected.') : m.tie ? 'No one was ejected. (Tie)' : 'No one was ejected. (Skipped)';
      var sub = m.left != null && p ? m.left + ' Double' + (m.left === 1 ? '' : 's') + ' remain' + (m.left === 1 ? 's' : '') + '.' : '';
      bigEject(title, sub, p ? p.color : null);
    }, m.votes || m.counts ? 2200 : 300);
  }
  function onOver(m) {
    G.over = true; G.inMeeting = false; closeOv(); meet = null;
    var mine = m.roles.find(function (r) { return r.id === me.id; }), won = mine && ((m.winner === 'crew') === (mine.role === 'crew'));
    var s = $('big'); showBig(m.winner === 'crew' ? '#16351f' : '#3a1218', function (txt) {
      txt.appendChild(el('h1', null, won ? 'Victory' : 'Defeat')).style.color = won ? '#7bd389' : '#ff5b5b';
      txt.appendChild(el('p', null, (m.winner === 'crew' ? 'The crew wins. ' : 'The Doubles win. ') + m.why));
      var roles = el('div', 'roles');
      m.roles.forEach(function (r) { var d = el('div', r.role === 'double' ? 'double' : ''); d.appendChild(critterIcon(r.color, 48, { dead: !r.alive })); d.appendChild(el('b', null, r.name)); d.appendChild(el('span', null, r.role === 'double' ? 'Double' : 'Crew')); roles.appendChild(d); });
      txt.appendChild(roles);
      txt.appendChild(el('p', null, 'Back to the lobby in a few seconds…'));
    });
    setTimeout(function () { if (G && G.over) { G = null; hideBig(); if (room) { show('lobby'); drawLobby(); } } }, 9000);
  }

  /* ---------------- full-screen moments ---------------- */
  var big = el('div', 'big-screen'); big.id = 'big'; document.body.appendChild(big);
  var bigTimer = null;
  function showBig(bg, build) {
    clearTimeout(bigTimer); big.textContent = ''; big.style.background = bg;
    var txt = el('div', 'txt'); build(txt); big.appendChild(txt); big.classList.add('on');
  }
  function hideBig() { clearTimeout(bigTimer); big.classList.remove('on'); }
  function bigFlash(title, sub, color, ms) {
    showBig('radial-gradient(circle,' + color + '55,transparent 70%),#05060c', function (t) { t.appendChild(el('h1', null, title)).style.color = color; t.appendChild(el('p', null, sub)); });
    bigTimer = setTimeout(hideBig, ms);
  }
  function bigReveal(title, sub, color, ids) {
    showBig('radial-gradient(circle at 50% 70%,' + color + '44,transparent 70%),#05060c', function (t) {
      t.appendChild(el('p', null, 'You are')); t.appendChild(el('h1', null, title)).style.color = color;
      var r = el('div', 'roles'); ids.slice(0, 12).forEach(function (id) { var p = G.players[id]; if (!p) return; var d = el('div'); d.appendChild(critterIcon(p.color, 48)); d.appendChild(el('b', null, p.name)); r.appendChild(d); });
      t.appendChild(r); t.appendChild(el('p', null, sub));
    });
    bigTimer = setTimeout(hideBig, 4200);
  }
  function bigEject(title, sub, color) {
    showBig('#05060c', function (t) {
      var c = el('canvas'); big.insertBefore(c, big.firstChild);
      var d = window.devicePixelRatio || 1; c.width = innerWidth * d; c.height = innerHeight * d;
      var x = c.getContext('2d'), t0 = performance.now(), stars = [];
      for (var i = 0; i < 160; i++) stars.push([Math.random(), Math.random(), Math.random() * 1.6 + 0.3]);
      var h1 = el('h1'), p = el('p', null, ''); t.appendChild(h1); t.appendChild(p);
      (function frame(now) {
        if (!big.contains(c)) return;
        var k = (now - t0) / 1000; x.setTransform(d, 0, 0, d, 0, 0); x.fillStyle = '#05060c'; x.fillRect(0, 0, innerWidth, innerHeight);
        x.fillStyle = '#fff'; stars.forEach(function (s) { x.globalAlpha = 0.6; x.fillRect(((s[0] * innerWidth - k * 40 * s[2]) % innerWidth + innerWidth) % innerWidth, s[1] * innerHeight, s[2], s[2]); });
        x.globalAlpha = 1;
        if (color != null) { var px = -80 + k * (innerWidth + 160) / 5; x.save(); x.translate(px, innerHeight * 0.32); x.rotate(k * 2); critter(x, 0, 30, 80, color, {}); x.restore(); }
        var n = Math.min(title.length, Math.floor(k * 22)); h1.textContent = title.slice(0, n); if (n >= title.length) p.textContent = sub;
        requestAnimationFrame(frame);
      })(t0);
    });
    bigTimer = setTimeout(hideBig, 6800);
  }

  /* ---------------- drawing the station ---------------- */
  var cv = $('cv'), ctx = cv.getContext('2d'), TS = 48, DPR = 1, world = null, WT = 40, fog = document.createElement('canvas'), fctx = fog.getContext('2d');
  function resize() {
    DPR = Math.min(2, window.devicePixelRatio || 1);
    cv.width = innerWidth * DPR; cv.height = innerHeight * DPR;
    fog.width = cv.width; fog.height = cv.height;
    TS = Math.max(30, Math.min(56, Math.min(innerWidth / 23, innerHeight / 13.5))) * DPR;
  }
  addEventListener('resize', resize); resize();
  function buildWorld() {
    var c = document.createElement('canvas'); c.width = M.W * WT; c.height = M.H * WT;
    var x = c.getContext('2d'), T = WT;
    var roomOf = {}; M.ROOMS.forEach(function (r) { for (var yy = r.y; yy < r.y + r.h; yy++) for (var xx = r.x; xx < r.x + r.w; xx++) roomOf[yy * M.W + xx] = r; });
    for (var y = 0; y < M.H; y++) for (var xx2 = 0; xx2 < M.W; xx2++) {
      var t = M.tile(xx2, y); if (!t) continue;
      var r = roomOf[y * M.W + xx2];
      if (r) { x.fillStyle = (xx2 + y) % 2 ? r.floor : r.alt; x.fillRect(xx2 * T, y * T, T, T); x.strokeStyle = 'rgba(0,0,0,.18)'; x.strokeRect(xx2 * T + 0.5, y * T + 0.5, T - 1, T - 1); }
      else { x.fillStyle = '#2b3042'; x.fillRect(xx2 * T, y * T, T, T); x.fillStyle = '#323850'; x.fillRect(xx2 * T + 4, y * T + T / 2 - 2, T - 8, 4); }
    }
    // walls: every empty tile touching floor
    for (y = 0; y < M.H; y++) for (var xw = 0; xw < M.W; xw++) {
      if (M.tile(xw, y)) continue;
      var nb = M.tile(xw, y + 1) || M.tile(xw, y - 1) || M.tile(xw + 1, y) || M.tile(xw - 1, y) || M.tile(xw + 1, y + 1) || M.tile(xw - 1, y + 1) || M.tile(xw + 1, y - 1) || M.tile(xw - 1, y - 1);
      if (!nb) continue;
      x.fillStyle = '#1a1e2c'; x.fillRect(xw * T, y * T, T, T);
      if (M.tile(xw, y + 1)) { x.fillStyle = '#4b5370'; x.fillRect(xw * T, y * T + T * 0.35, T, T * 0.65); x.fillStyle = '#5d6687'; x.fillRect(xw * T, y * T + T * 0.35, T, 4); }
    }
    M.PROPS.forEach(function (p) {
      var px = p.x * T, py = p.y * T, pw = p.w * T, ph = p.h * T;
      x.save();
      if (p.kind === 'table') {
        x.fillStyle = '#1d2232'; x.beginPath(); x.ellipse(px + pw / 2, py + ph / 2 + 6, pw / 2, ph / 2, 0, 0, 7); x.fill();
        x.fillStyle = '#8a93ad'; x.beginPath(); x.ellipse(px + pw / 2, py + ph / 2, pw / 2, ph / 2, 0, 0, 7); x.fill();
        x.fillStyle = '#9ea7c2'; x.beginPath(); x.ellipse(px + pw / 2, py + ph / 2, pw / 2 - 8, ph / 2 - 8, 0, 0, 7); x.fill();
        x.fillStyle = '#5b0f16'; x.beginPath(); x.arc(px + pw / 2, py + ph / 2 + 3, T * 0.42, 0, 7); x.fill();
        x.fillStyle = '#e5484d'; x.beginPath(); x.arc(px + pw / 2, py + ph / 2, T * 0.4, 0, 7); x.fill();
        x.fillStyle = 'rgba(255,255,255,.35)'; x.beginPath(); x.arc(px + pw / 2 - 6, py + ph / 2 - 6, T * 0.14, 0, 7); x.fill();
      } else if (p.kind === 'crate') {
        x.fillStyle = '#7a5a36'; x.fillRect(px + 2, py + 2, pw - 4, ph - 4); x.strokeStyle = '#4e3920'; x.lineWidth = 4; x.strokeRect(px + 4, py + 4, pw - 8, ph - 8);
        x.beginPath(); x.moveTo(px + 4, py + 4); x.lineTo(px + pw - 4, py + ph - 4); x.moveTo(px + pw - 4, py + 4); x.lineTo(px + 4, py + ph - 4); x.stroke();
      } else if (p.kind === 'core') {
        var g = x.createRadialGradient(px + pw / 2, py + ph / 2, 4, px + pw / 2, py + ph / 2, pw / 2);
        g.addColorStop(0, '#d9fbff'); g.addColorStop(0.4, '#36c5d8'); g.addColorStop(1, '#173a48');
        x.fillStyle = '#2b3042'; x.fillRect(px, py, pw, ph); x.fillStyle = g; x.beginPath(); x.arc(px + pw / 2, py + ph / 2, pw / 2 - 4, 0, 7); x.fill();
      } else if (p.kind === 'planter') {
        x.fillStyle = '#5b4030'; x.fillRect(px + 3, py + 3, pw - 6, ph - 6); x.fillStyle = '#3c2a1e'; x.fillRect(px + 7, py + 7, pw - 14, ph - 14);
        for (var i = 0; i < p.h * 2; i++) { x.fillStyle = i % 2 ? '#4fb36a' : '#7bd389'; x.beginPath(); x.arc(px + pw / 2 + (i % 2 ? 7 : -7), py + 14 + i * (ph - 28) / (p.h * 2 - 1), 11, 0, 7); x.fill(); }
      } else if (p.kind === 'bench') {
        x.fillStyle = '#9aa2b6'; x.fillRect(px, py + 4, pw, ph - 8); x.fillStyle = '#c9cfdd'; x.fillRect(px, py + 4, pw, 5);
        for (var j = 0; j < p.w; j++) { x.fillStyle = ['#8e4ec6', '#12a5b8', '#99d52a'][j % 3]; x.fillRect(px + j * T + T * 0.35, py - 2, T * 0.3, T * 0.5); }
      } else if (p.kind === 'bed') {
        x.fillStyle = '#c9cfdd'; x.fillRect(px + 3, py + 3, pw - 6, ph - 6); x.fillStyle = '#3e63dd'; x.fillRect(px + 3, py + ph * 0.4, pw - 6, ph * 0.55);
      } else if (p.kind === 'engine') {
        x.fillStyle = '#5a4a3a'; x.fillRect(px, py, pw, ph); x.fillStyle = '#f76b15'; x.beginPath(); x.arc(px + pw / 2, py + ph / 2, pw / 2 - 8, 0, 7); x.fill(); x.fillStyle = '#ffd34d'; x.beginPath(); x.arc(px + pw / 2, py + ph / 2, pw / 4, 0, 7); x.fill();
      } else if (p.kind === 'scope') {
        x.fillStyle = '#3a4260'; x.fillRect(px + 4, py + ph * 0.4, pw - 8, ph * 0.5); x.fillStyle = '#c9cfdd'; x.save(); x.translate(px + pw / 2, py + ph / 2); x.rotate(-0.4); x.fillRect(-pw * 0.45, -10, pw * 0.9, 20); x.restore();
      }
      x.restore();
    });
    // consoles for tasks, panels and vents
    M.TASKS.forEach(function (t) { x.fillStyle = '#20263a'; x.fillRect(t.x * T - 13, t.y * T - 11, 26, 20); x.fillStyle = '#46d1e8'; x.fillRect(t.x * T - 10, t.y * T - 8, 20, 12); });
    ['lights', 'A', 'B'].forEach(function (k) { var P = M.PANELS[k]; x.fillStyle = '#20263a'; x.fillRect(P.x * T - 12, P.y * T - 14, 24, 26); x.fillStyle = k === 'lights' ? '#ffd34d' : '#ff7a59'; x.fillRect(P.x * T - 8, P.y * T - 10, 16, 16); });
    M.VENTS.forEach(function (v) { x.fillStyle = '#151927'; x.fillRect(v.x * T - 16, v.y * T - 11, 32, 22); x.strokeStyle = '#4b5370'; x.lineWidth = 3; for (var i = 0; i < 4; i++) { x.beginPath(); x.moveTo(v.x * T - 13, v.y * T - 7 + i * 5); x.lineTo(v.x * T + 13, v.y * T - 7 + i * 5); x.stroke(); } });
    // room names on the floor
    x.font = 'bold 22px system-ui'; x.textAlign = 'center'; x.fillStyle = 'rgba(255,255,255,.1)';
    M.ROOMS.forEach(function (r) { x.fillText(r.name.toUpperCase(), (r.x + r.w / 2) * T, (r.y + r.h - 0.6) * T); });
    return c;
  }
  var stars = []; for (var si = 0; si < 220; si++) stars.push([Math.random() * M.W * 1.6 - M.W * 0.3, Math.random() * M.H * 1.6 - M.H * 0.3, Math.random()]);
  var lastSend = 0, lastFrame = performance.now();
  function frame(now) {
    requestAnimationFrame(frame);
    var dt = Math.min(0.1, (now - lastFrame) / 1000); lastFrame = now;
    if (!G || !$('hud').classList.contains('on')) return;
    if (!world) world = buildWorld();
    // move myself
    var d = inputDir(), canMove = !G.inMeeting && !G.vent && (!ovKind || ovKind === 'map') && !big.classList.contains('on');
    var mv = canMove && (d.x || d.y);
    if (mv) {
      var sp = G.speed * (G.alive ? 1 : 1.15);
      if (G.alive) M.move(G, d.x * sp * dt, d.y * sp * dt);
      else { G.x = Math.max(1, Math.min(M.W - 1, G.x + d.x * sp * dt)); G.y = Math.max(1, Math.min(M.H - 1, G.y + d.y * sp * dt)); }
      if (Math.abs(d.x) > 0.1) G.left = d.x < 0;
    }
    if ((mv || G.moving) && now - lastSend > 50) { sendMsg({ t: 'pos', x: +G.x.toFixed(3), y: +G.y.toFixed(3), m: mv ? 1 : 0, l: G.left ? 1 : 0 }); lastSend = now; G.moving = !!mv; }
    // others glide toward their latest position
    for (var id in G.others) { var o = G.others[id], k = Math.min(1, dt * 12); o.x += (o.tx - o.x) * k; o.y += (o.ty - o.y) * k; }
    var W = cv.width, H = cv.height, cx = G.x, cy = G.y, s = TS;
    function sx(wx) { return (wx - cx) * s + W / 2; } function sy(wy) { return (wy - cy) * s + H / 2; }
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.fillStyle = '#05060c'; ctx.fillRect(0, 0, W, H);
    ctx.fillStyle = '#cfd6ff';
    stars.forEach(function (st) { ctx.globalAlpha = 0.25 + st[2] * 0.5; ctx.fillRect(sx(st[0] * 0.6 + cx * 0.4), sy(st[1] * 0.6 + cy * 0.4), 1.5 * DPR, 1.5 * DPR); });
    ctx.globalAlpha = 1;
    ctx.imageSmoothingEnabled = true;
    ctx.drawImage(world, sx(0), sy(0), M.W * s, M.H * s);
    // highlights: my tasks, sabotage panels, the button
    var pulse = 0.5 + 0.5 * Math.sin(now / 250);
    if (G.alive || G.role === 'crew') G.tasks.forEach(function (t) {
      if (t.done) return; var dd = M.TASK_BY[t.id];
      ctx.strokeStyle = 'rgba(255,211,77,' + (0.45 + pulse * 0.5) + ')'; ctx.lineWidth = 3 * DPR; ctx.strokeRect(sx(dd.x) - s * 0.36, sy(dd.y) - s * 0.3, s * 0.72, s * 0.55);
    });
    if (G.sab) (G.sab.k === 'lights' ? ['lights'] : ['A', 'B']).forEach(function (k) { var P = M.PANELS[k]; ctx.strokeStyle = 'rgba(255,91,91,' + (0.4 + pulse * 0.6) + ')'; ctx.lineWidth = 4 * DPR; ctx.strokeRect(sx(P.x) - s * 0.4, sy(P.y) - s * 0.45, s * 0.8, s * 0.8); });
    var ut = useTarget();
    if (ut && ut.k === 'vent') { var V = M.VENT_BY[ut.id]; ctx.strokeStyle = '#ff5b5b'; ctx.lineWidth = 3 * DPR; ctx.strokeRect(sx(V.x) - s * 0.45, sy(V.y) - s * 0.32, s * 0.9, s * 0.64); }
    // bodies, then everyone sorted by depth
    G.bodies.forEach(function (b) { bodyAt(ctx, sx(b[1]), sy(b[2]), s, b[3]); });
    var list = [];
    for (var id2 in G.others) { var o2 = G.others[id2]; if (o2.ghost && G.alive) continue; list.push({ id: id2, x: o2.x, y: o2.y, o: o2 }); }
    if (!G.vent) list.push({ id: me.id, x: G.x, y: G.y, mine: true });
    list.sort(function (a, b) { return a.y - b.y; });
    var tsec = now / 1000;
    list.forEach(function (it) {
      var p = G.players[it.id] || { color: 0, name: '?' }, o3 = it.o || {}, X = sx(it.x), Y = sy(it.y) + s * 0.3;
      var ghost = it.mine ? !G.alive : o3.ghost;
      if (o3.vent) { ctx.globalAlpha = 0.45; }
      if (o3.scan) { ctx.fillStyle = 'rgba(70,209,232,' + (0.25 + pulse * 0.3) + ')'; ctx.beginPath(); ctx.ellipse(X, Y - s * 0.3, s * 0.55, s * 0.7, 0, 0, 7); ctx.fill(); }
      critter(ctx, X, Y, s, p.color, { left: it.mine ? G.left : o3.left, moving: it.mine ? G.moving : o3.moving, t: tsec + it.id.length, ghost: ghost });
      ctx.globalAlpha = 1;
      ctx.font = '700 ' + Math.round(s * 0.27) + 'px system-ui'; ctx.textAlign = 'center';
      var named = G.role === 'double' && G.doubles.indexOf(it.id) >= 0;
      ctx.lineWidth = 3 * DPR; ctx.strokeStyle = 'rgba(0,0,0,.7)'; ctx.strokeText(p.name, X, Y - s * 1.12);
      ctx.fillStyle = named ? '#ff7a7a' : '#fff'; ctx.fillText(p.name, X, Y - s * 1.12);
    });
    // vision: darkness everywhere you can't see from where you stand
    if (G.alive) {
      var vis = G.role === 'double' ? G.settings.vision * 1.4 : G.sab && G.sab.k === 'lights' ? 2.2 : G.settings.vision;
      fctx.setTransform(1, 0, 0, 1, 0, 0); fctx.globalCompositeOperation = 'source-over';
      fctx.clearRect(0, 0, W, H); fctx.fillStyle = 'rgba(4,5,10,.93)'; fctx.fillRect(0, 0, W, H);
      fctx.globalCompositeOperation = 'destination-out';
      var n = 220, R = vis + 0.6;
      fctx.beginPath();
      for (var i = 0; i <= n; i++) { var a = i / n * Math.PI * 2, r = M.ray(G.x, G.y, a, R) + 0.5; var px = sx(G.x + Math.cos(a) * r), py = sy(G.y + Math.sin(a) * r); if (i) fctx.lineTo(px, py); else fctx.moveTo(px, py); }
      var g = fctx.createRadialGradient(W / 2, H / 2, s * vis * 0.55, W / 2, H / 2, s * R);
      g.addColorStop(0, 'rgba(0,0,0,1)'); g.addColorStop(1, 'rgba(0,0,0,0)');
      fctx.fillStyle = g; fctx.fill();
      ctx.drawImage(fog, 0, 0);
    }
    hudButtons();
    if (G.sab && G.sab.k === 'meltdown') alarmUi();
  }
  requestAnimationFrame(frame);
  show('menu');
  if (/[?&]debug=1/.test(location.search) || navigator.webdriver) window.__wo = { get G() { return G; }, get room() { return room; } };
})();
