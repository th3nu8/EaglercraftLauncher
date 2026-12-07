'use strict';
/* With Ourselves: game server. Serves the client from ./public and runs the rooms over a WebSocket at /ws.
 * The server owns the rules (roles, kills, meetings, votes, sabotage, win checks) and only tells each player
 * what they could see, so roles and hidden players can't be read out of the network traffic. */
const http = require('http'), fs = require('fs'), path = require('path');
const { WebSocketServer } = require('ws');
const M = require('./shared/map.js');

const PORT = +process.env.PORT || 3000, HOST = process.env.HOST || '0.0.0.0';
const QUICK_WAIT = (+process.env.QUICK_WAIT || 40) * 1000;   // quick play: start this long after the first player joins
const QUICK_FILL = +process.env.QUICK_FILL || 6;               // ...topping up with bots to this many
const MIN_PLAYERS = +process.env.MIN_PLAYERS || 4;
const MAX_PLAYERS = 12, TICK = 50;
const AFK_MS = (+process.env.AFK_SECS || 150) * 1000;   // idle this long during a round and you're removed (an idle crewmate would block the task win)

const COLORS = [['Red', '#e5484d'], ['Blue', '#3e63dd'], ['Green', '#30a46c'], ['Pink', '#e93d82'], ['Orange', '#f76b15'], ['Yellow', '#ffc53d'],
  ['Black', '#3a3f4b'], ['White', '#e8eaee'], ['Purple', '#8e4ec6'], ['Brown', '#8d6748'], ['Cyan', '#12a5b8'], ['Lime', '#99d52a']];
const DEFAULTS = { doubles: 1, killCd: 25, speed: 1, vision: 6, discuss: 30, vote: 45, tasks: 5, confirm: true, emergencies: 1, anon: false };
const LIMITS = { doubles: [1, 3], killCd: [10, 60], speed: [0.75, 1.5], vision: [3, 9], discuss: [0, 120], vote: [15, 120], tasks: [2, 10], emergencies: [0, 3] };
const SPEED = 4.2, KILL_RANGE = 1.5, USE_RANGE = 1.5, REPORT_RANGE = 2.6, LIGHTS_VISION = 2.2, MELTDOWN_SECS = 45, SAB_CD = 30;
const BOT_NAMES = ['Pip', 'Moss', 'Juniper', 'Basil', 'Pico', 'Nova', 'Clove', 'Sprout', 'Fern', 'Taro', 'Ripple', 'Mochi', 'Quill', 'Biscuit'];

/* ---------------- static files ---------------- */
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.png': 'image/png', '.svg': 'image/svg+xml', '.json': 'application/json' };
const server = http.createServer((req, res) => {
  let p; try { p = decodeURIComponent(new URL(req.url, 'http://x').pathname); } catch (e) { res.writeHead(400); return res.end(); }
  if (p === '/healthz') { res.writeHead(200, { 'Content-Type': 'application/json' }); return res.end(JSON.stringify({ rooms: rooms.size, players: clients.size })); }
  let file = p === '/shared/map.js' ? path.join(__dirname, 'shared', 'map.js') : path.join(__dirname, 'public', p === '/' ? 'index.html' : p);
  if (!file.startsWith(path.join(__dirname, 'public')) && !file.endsWith(path.join('shared', 'map.js'))) { res.writeHead(404); return res.end(); }
  fs.stat(file, (e, st) => {
    if (e || !st.isFile()) { res.writeHead(404, { 'Content-Type': 'text/plain' }); return res.end('Not found'); }
    res.writeHead(200, { 'Content-Type': TYPES[path.extname(file)] || 'application/octet-stream', 'Cache-Control': 'no-cache' });
    fs.createReadStream(file).pipe(res);
  });
});

/* ---------------- rooms ---------------- */
const rooms = new Map(), clients = new Set();
let nextId = 1;
const now = () => Date.now();
const rnd = n => Math.floor(Math.random() * n);
const shuffle = a => { for (let i = a.length - 1; i > 0; i--) { const j = rnd(i + 1); [a[i], a[j]] = [a[j], a[i]]; } return a; };
const dist = (a, b) => Math.hypot(a.x - b.x, a.y - b.y);
const clamp = (v, lo, hi) => Math.max(lo, Math.min(hi, v));
function code() { const L = 'BCDFGHJKLMNPQRSTVWXZ'; let c; do { c = ''; for (let i = 0; i < 4; i++) c += L[rnd(L.length)]; } while (rooms.has(c)); return c; }
function send(p, msg) { if (p.ws && p.ws.readyState === 1) p.ws.send(JSON.stringify(msg)); }
function sendAll(room, msg, filter) { for (const p of room.players) if (!filter || filter(p)) send(p, msg); }
const colorName = p => COLORS[p.color][0];

function makeRoom(pub) {
  const room = { code: code(), pub, state: 'lobby', players: [], settings: Object.assign({}, DEFAULTS), host: null, chat: [], startAt: 0,
    bodies: [], sab: null, sabCd: 0, emCd: 0, meeting: null, over: null, timer: null, firstJoin: 0 };
  rooms.set(room.code, room);
  return room;
}
function freeColor(room, want) {
  const used = new Set(room.players.map(p => p.color));
  if (want != null && !used.has(want)) return want;
  for (let i = 0; i < COLORS.length; i++) if (!used.has(i)) return i;
  return 0;
}
function addPlayer(room, p) {
  p.room = room; p.color = freeColor(room, p.want); p.ready = true;
  room.players.push(p);
  if (!room.host || room.host.bot) room.host = room.players.find(x => !x.bot) || p;
  if (!p.bot && !room.firstJoin) room.firstJoin = now();
  sysChat(room, p.name + ' joined.');
  lobbyUpdate(room);
}
function removePlayer(p) {
  const room = p.room; if (!room) return;
  room.players = room.players.filter(x => x !== p);
  p.room = null;
  if (!room.players.some(x => !x.bot)) { clearTimeout(room.timer); rooms.delete(room.code); return; }
  if (room.host === p) room.host = room.players.find(x => !x.bot);
  sysChat(room, p.name + ' left.');
  if (room.state === 'lobby') return lobbyUpdate(room);
  if (room.state === 'meeting' && room.meeting) maybeEndVoting(room);
  checkWin(room);
  lobbyUpdate(room);
}
function lobbyView(room) {
  return { t: 'room', code: room.code, pub: room.pub, state: room.state, host: room.host && room.host.id, settings: room.settings,
    startAt: room.startAt ? room.startAt - now() : 0, min: MIN_PLAYERS, max: MAX_PLAYERS,
    players: room.players.map(p => ({ id: p.id, name: p.name, color: p.color, bot: !!p.bot })), colors: COLORS };
}
function lobbyUpdate(room) {
  if (room.pub && room.state === 'lobby') scheduleQuick(room);
  sendAll(room, lobbyView(room));
}
function sysChat(room, text) { const m = { t: 'chat', sys: true, text, at: now() }; sendAll(room, m); }
// quick-play rooms start on their own: when full, or QUICK_WAIT after the first player arrives (bots fill in)
function scheduleQuick(room) {
  if (room.state !== 'lobby') return;
  const humans = room.players.filter(p => !p.bot).length;
  if (!humans) return;
  const at = room.players.length >= 8 ? now() + 8000 : room.firstJoin + QUICK_WAIT;
  if (room.startAt && Math.abs(room.startAt - at) < 500) return;
  room.startAt = Math.max(at, now() + 3000);
  clearTimeout(room.timer);
  room.timer = setTimeout(() => {
    if (room.state !== 'lobby' || !rooms.has(room.code)) return;
    while (room.players.length < QUICK_FILL) addBot(room);
    startGame(room);
  }, room.startAt - now());
}
function addBot(room) {
  if (room.players.length >= MAX_PLAYERS) return null;
  const used = new Set(room.players.map(p => p.name));
  const name = shuffle(BOT_NAMES.slice()).find(n => !used.has(n)) || 'Bot ' + (room.players.length + 1);
  const b = { id: 'b' + nextId++, name, bot: true, ws: null, ai: {} };
  addPlayer(room, b);
  return b;
}

/* ---------------- a round ---------------- */
function startGame(room) {
  const n = room.players.length;
  if (n < MIN_PLAYERS) return false;
  clearTimeout(room.timer); room.startAt = 0;
  const s = room.settings, doubles = clamp(s.doubles, 1, Math.max(1, Math.floor((n - 1) / 3)));
  const order = shuffle(room.players.slice());
  if (process.env.WO_TEST_DOUBLE) order.sort((a, b) => (b.name === process.env.WO_TEST_DOUBLE) - (a.name === process.env.WO_TEST_DOUBLE));   // tests only
  const spawns = M.spawnPoints(n);
  room.state = 'play'; room.bodies = []; room.sab = null; room.sabCd = now() + 15000; room.emCd = now() + 15000; room.meeting = null; room.over = null;
  room.players.forEach((p, i) => {
    p.role = order.indexOf(p) < doubles ? 'double' : 'crew';
    p.alive = true; p.x = spawns[i].x; p.y = spawns[i].y; p.moving = 0; p.left = 0; p.vent = null; p.task = null; p.scan = 0; p.hold = null;
    p.killAt = now() + 12000; p.em = s.emergencies; p.lastPos = now(); p.vote = undefined; p.lastChat = 0;
    p.tasks = shuffle(M.TASKS.slice()).slice(0, s.tasks).map(t => ({ id: t.id, done: false }));
    p.ai = { path: null, wait: 0, sus: {}, said: false };
  });
  const dbl = room.players.filter(p => p.role === 'double');
  for (const p of room.players) {
    send(p, { t: 'start', role: p.role, doubles: p.role === 'double' ? dbl.map(d => d.id) : [], tasks: p.tasks, x: p.x, y: p.y, settings: s,
      players: room.players.map(q => ({ id: q.id, name: q.name, color: q.color })), speed: SPEED * s.speed });
  }
  lobbyUpdate(room);
  return true;
}
const visionOf = (room, p) => !p.alive ? 99 : p.role === 'double' ? room.settings.vision * 1.4 : room.sab && room.sab.k === 'lights' ? LIGHTS_VISION : room.settings.vision;
function canSee(room, viewer, q) {
  if (!viewer.alive) return true;
  if (!q.alive) return false;                       // ghosts are only seen by ghosts
  if (q.vent) return viewer.role === 'double' && q.role === 'double';
  const d = Math.hypot(q.x - viewer.x, q.y - viewer.y);
  return d <= visionOf(room, viewer) + 0.5 && M.los(viewer.x, viewer.y, q.x, q.y);
}
function taskProgress(room) {
  let all = 0, done = 0;
  for (const p of room.players) if (p.role === 'crew') for (const t of p.tasks) { all++; if (t.done) done++; }
  return all ? done / all : 0;
}
function stateFor(room, p) {
  const others = [];
  for (const q of room.players) {
    if (q === p || !canSee(room, p, q)) continue;
    others.push([q.id, +q.x.toFixed(2), +q.y.toFixed(2), q.moving ? 1 : 0, q.left ? 1 : 0, (q.alive ? 0 : 1) | (q.scan ? 2 : 0) | (q.vent ? 4 : 0)]);
  }
  const bodies = room.bodies.filter(b => !p.alive || (Math.hypot(b.x - p.x, b.y - p.y) <= visionOf(room, p) + 0.5 && M.los(p.x, p.y, b.x, b.y)))
    .map(b => [b.id, +b.x.toFixed(2), +b.y.toFixed(2), b.color]);
  const sab = room.sab ? { k: room.sab.k, left: room.sab.k === 'meltdown' ? Math.max(0, (room.sab.ends - now()) / 1000) : 0, a: room.sab.a ? 1 : 0, b: room.sab.b ? 1 : 0 } : null;
  return { t: 's', p: others, b: bodies, sab, bar: taskProgress(room), kc: p.role === 'double' ? Math.max(0, (p.killAt - now()) / 1000) : 0,
    sc: Math.max(0, (room.sabCd - now()) / 1000), ec: Math.max(0, (room.emCd - now()) / 1000), em: p.em, vent: p.vent, alive: p.alive };
}
function nearestCrewTarget(room, k) {
  let best = null, bd = KILL_RANGE;
  for (const q of room.players) if (q !== k && q.alive && q.role !== 'double' && !q.vent) { const d = dist(k, q); if (d <= bd && M.los(k.x, k.y, q.x, q.y)) { bd = d; best = q; } }
  return best;
}
function doKill(room, k, v) {
  v.alive = false; v.task = null; v.scan = 0; v.hold = null;
  room.bodies.push({ id: v.id, x: v.x, y: v.y, color: v.color });
  k.x = v.x; k.y = v.y; k.killAt = now() + room.settings.killCd * 1000;
  send(v, { t: 'killed', by: k.color });
  send(k, { t: 'pos', x: k.x, y: k.y });
  // bots who could see it happen remember who did it
  for (const b of room.players) if (b.bot && b.alive && b !== k && b.role === 'crew' && dist(b, k) <= visionOf(room, b) && M.los(b.x, b.y, k.x, k.y)) b.ai.sus[k.id] = (b.ai.sus[k.id] || 0) + 5;
  checkWin(room);
}
function callMeeting(room, caller, body) {
  room.state = 'meeting'; room.sab = null;
  for (const p of room.players) { p.task = null; p.scan = 0; p.hold = null; p.vote = undefined; if (p.vent) { const v = M.VENT_BY[p.vent]; p.x = v.x; p.y = v.y; p.vent = null; } }
  const s = room.settings, t = now();
  room.meeting = { caller: caller.id, body: body ? body.color : null, bodyId: body ? body.id : null, where: body ? M.roomName(body.x, body.y) : null, discussEnds: t + s.discuss * 1000, voteEnds: t + (s.discuss + s.vote) * 1000, chats: [] };
  room.bodies = [];
  sendAll(room, { t: 'meeting', caller: caller.id, body: room.meeting.body, bodyId: room.meeting.bodyId, where: room.meeting.where, discuss: s.discuss, vote: s.vote,
    players: room.players.map(p => ({ id: p.id, name: p.name, color: p.color, alive: p.alive })) });
  clearTimeout(room.timer);
  room.timer = setTimeout(() => endVoting(room), (s.discuss + s.vote) * 1000);
  botsMeeting(room);
}
function maybeEndVoting(room) {
  if (!room.meeting) return;
  if (room.players.filter(p => p.alive).every(p => p.vote !== undefined)) endVoting(room);
}
function endVoting(room) {
  if (room.state !== 'meeting' || !room.meeting) return;
  clearTimeout(room.timer);
  const tally = {}, skip = [];
  for (const p of room.players) if (p.alive) {
    if (p.vote && p.vote !== 'skip' && room.players.some(q => q.id === p.vote && q.alive)) (tally[p.vote] = tally[p.vote] || []).push(p.id); else skip.push(p.id);
  }
  let top = null, topN = 0, tie = false;
  for (const [id, l] of Object.entries(tally)) { if (l.length > topN) { top = id; topN = l.length; tie = false; } else if (l.length === topN) tie = true; }
  if (top && (tie || skip.length >= topN)) top = null;
  const ej = top ? room.players.find(p => p.id === top) : null;
  room.state = 'eject'; room.meeting = null;
  if (ej) { ej.alive = false; }
  const anon = room.settings.anon;
  sendAll(room, { t: 'result', votes: anon ? null : tally, skip: anon ? null : skip, counts: Object.fromEntries(Object.entries(tally).map(([k, v]) => [k, v.length])), skips: skip.length,
    ejected: ej ? ej.id : null, tie: !ej && tie, wasDouble: ej && room.settings.confirm ? ej.role === 'double' : null,
    left: room.settings.confirm ? room.players.filter(p => p.alive && p.role === 'double').length : null });
  room.timer = setTimeout(() => {
    if (checkWin(room)) return;
    room.state = 'play';
    const alive = room.players.filter(p => p.alive), spawns = M.spawnPoints(alive.length);
    alive.forEach((p, i) => { p.x = spawns[i].x; p.y = spawns[i].y; p.killAt = now() + room.settings.killCd * 1000; p.ai.path = null; p.ai.wait = 0; });
    room.emCd = now() + 15000; room.sabCd = now() + 15000;
    for (const p of room.players) send(p, { t: 'resume', x: p.x, y: p.y });
  }, 7000);
}
function checkWin(room) {
  if (room.state === 'lobby' || room.state === 'over') return false;
  const alive = room.players.filter(p => p.alive), d = alive.filter(p => p.role === 'double').length, c = alive.length - d;
  let w = null, why = '';
  if (!room.players.some(p => p.role === 'double')) { w = 'crew'; why = 'The Doubles left.'; }
  else if (d === 0) { w = 'crew'; why = 'Every Double was found.'; }
  else if (taskProgress(room) >= 1 && room.state !== 'eject') { w = 'crew'; why = 'The crew finished every task.'; }
  else if (d >= c) { w = 'doubles'; why = 'The Doubles outnumber the crew.'; }
  else if (room.sab && room.sab.k === 'meltdown' && now() >= room.sab.ends) { w = 'doubles'; why = 'The reactor melted down.'; }
  if (!w) return false;
  room.state = 'over'; clearTimeout(room.timer); room.sab = null; room.meeting = null;
  sendAll(room, { t: 'over', winner: w, why, roles: room.players.map(p => ({ id: p.id, name: p.name, color: p.color, role: p.role, alive: p.alive })) });
  room.timer = setTimeout(() => {
    room.state = 'lobby'; room.firstJoin = room.players.some(p => !p.bot) ? now() : 0; room.startAt = 0;
    for (const p of room.players) { p.role = null; p.alive = true; }
    lobbyUpdate(room);
  }, 9000);
  return true;
}

/* ---------------- messages ---------------- */
function sanitizeName(n) { return String(n || '').replace(/[^\w .'-]/g, '').trim().slice(0, 16); }
function onMessage(p, m) {
  const room = p.room;
  switch (m.t) {
    case 'hello': { p.name = sanitizeName(m.name) || 'Player' + rnd(1000); p.want = Number.isInteger(m.color) ? m.color : null; return send(p, { t: 'welcome', id: p.id, name: p.name }); }
    case 'quick': {
      if (room) removePlayer(p);
      let r = [...rooms.values()].find(x => x.pub && x.state === 'lobby' && x.players.length < 10);
      if (!r) r = makeRoom(true);
      return addPlayer(r, p);
    }
    case 'create': { if (room) removePlayer(p); return addPlayer(makeRoom(false), p); }
    case 'join': {
      const r = rooms.get(String(m.code || '').toUpperCase().trim());
      if (!r) return send(p, { t: 'err', text: 'No room with that code.' });
      if (r.state !== 'lobby') return send(p, { t: 'err', text: 'That room is in a game. Try again when it ends.' });
      if (r.players.length >= MAX_PLAYERS) return send(p, { t: 'err', text: 'That room is full.' });
      if (room) removePlayer(p);
      return addPlayer(r, p);
    }
    case 'leave': if (room) { removePlayer(p); send(p, { t: 'left' }); } return;
  }
  if (!room) return;
  const host = room.host === p;
  if (m.t === 'chat') return chat(room, p, m.text);
  if (room.state === 'lobby') {
    if (m.t === 'color' && Number.isInteger(m.c) && m.c >= 0 && m.c < COLORS.length && !room.players.some(q => q !== p && q.color === m.c)) { p.color = m.c; return lobbyUpdate(room); }
    if (!host) return;
    if (m.t === 'settings' && !room.pub && m.s && typeof m.s === 'object') {
      for (const k of Object.keys(DEFAULTS)) if (k in m.s) {
        if (typeof DEFAULTS[k] === 'boolean') room.settings[k] = !!m.s[k];
        else if (Number.isFinite(+m.s[k])) room.settings[k] = clamp(+m.s[k], LIMITS[k][0], LIMITS[k][1]);
      }
      return lobbyUpdate(room);
    }
    if (m.t === 'bot') { if (m.add) addBot(room); else { const b = [...room.players].reverse().find(x => x.bot); if (b) removePlayer(b); } return lobbyUpdate(room); }
    if (m.t === 'kick') { const k = room.players.find(x => x.id === m.id && x !== p); if (k) { removePlayer(k); send(k, { t: 'left', text: 'The host removed you from the room.' }); } return; }
    if (m.t === 'start') { if (!startGame(room)) send(p, { t: 'err', text: 'You need at least ' + MIN_PLAYERS + ' players (add bots).' }); return; }
    return;
  }
  if (room.state === 'meeting') {
    if (m.t === 'vote' && p.alive && p.vote === undefined && now() >= room.meeting.discussEnds && (m.id === 'skip' || room.players.some(q => q.id === m.id && q.alive))) {
      p.vote = m.id; sendAll(room, { t: 'voted', id: p.id }); maybeEndVoting(room);
    }
    return;
  }
  if (room.state !== 'play') return;
  switch (m.t) {
    case 'pos': {   // the client moves itself; the server checks it's a possible move
      if (p.vent || !Number.isFinite(m.x) || !Number.isFinite(m.y)) return;
      const dt = Math.min(1, (now() - p.lastPos) / 1000), maxd = SPEED * room.settings.speed * dt * 1.6 + 0.35;
      const d = Math.hypot(m.x - p.x, m.y - p.y);
      if (d > maxd || (p.alive && !M.canStand(m.x, m.y, M.R * 0.8)) || m.x < 0 || m.y < 0 || m.x > M.W || m.y > M.H) { p.lastPos = now(); return send(p, { t: 'pos', x: p.x, y: p.y }); }
      p.x = m.x; p.y = m.y; p.moving = m.m ? 1 : 0; if (m.m) p.left = m.l ? 1 : 0; p.lastPos = now();
      if (d > 0.05) { p.scan = 0; if (p.hold) releasePanel(room, p); }
      return;
    }
    case 'taskStart': {
      const t = M.TASK_BY[m.id], mine = p.tasks.find(x => x.id === m.id && !x.done);
      if (!t || !mine || Math.hypot(t.x - p.x, t.y - p.y) > USE_RANGE + 0.3) return;
      p.task = { id: t.id, at: now() };
      if (t.type === 'scan' && p.role === 'crew') p.scan = 1;
      return;
    }
    case 'taskStop': { p.task = null; p.scan = 0; return; }
    case 'taskDone': {
      const t = M.TASK_BY[m.id], mine = p.tasks.find(x => x.id === m.id && !x.done);
      p.scan = 0;
      if (!t || !mine || !p.task || p.task.id !== t.id || p.role !== 'crew') { p.task = null; return; }
      if ((now() - p.task.at) / 1000 < M.TASK_TYPES[t.type].min * 0.9 || Math.hypot(t.x - p.x, t.y - p.y) > USE_RANGE + 0.5) { p.task = null; return; }
      mine.done = true; p.task = null;
      send(p, { t: 'taskOk', id: t.id });
      checkWin(room);
      return;
    }
    case 'kill': {
      if (!p.alive || p.role !== 'double' || p.vent || now() < p.killAt) return;
      const v = room.players.find(q => q.id === m.id);
      if (!v || !v.alive || v.role === 'double' || v.vent || dist(p, v) > KILL_RANGE + 0.3 || !M.los(p.x, p.y, v.x, v.y)) return;
      return doKill(room, p, v);
    }
    case 'report': {
      if (!p.alive) return;
      const b = room.bodies.find(x => x.id === m.id);
      if (!b || Math.hypot(b.x - p.x, b.y - p.y) > REPORT_RANGE + 0.3 || !M.los(p.x, p.y, b.x, b.y)) return;
      return callMeeting(room, p, b);
    }
    case 'emergency': {
      if (!p.alive || p.em <= 0 || now() < room.emCd || (room.sab && room.sab.k === 'meltdown') || Math.hypot(M.BUTTON.x - p.x, M.BUTTON.y - p.y) > M.BUTTON.range + 0.3) return;
      p.em--; return callMeeting(room, p, null);
    }
    case 'vent': {
      if (!p.alive || p.role !== 'double') return;
      if (m.go === 'exit') { if (p.vent) { p.vent = null; send(p, { t: 'pos', x: p.x, y: p.y }); } return; }
      if (!p.vent) {   // enter the vent you're standing at
        const v = M.VENTS.find(v => Math.hypot(v.x - p.x, v.y - p.y) <= USE_RANGE);
        if (v) { p.vent = v.id; p.x = v.x; p.y = v.y; p.task = null; send(p, { t: 'pos', x: p.x, y: p.y }); }
        return;
      }
      const cur = M.VENT_BY[p.vent];
      if (cur.links.includes(m.go)) { const v = M.VENT_BY[m.go]; p.vent = v.id; p.x = v.x; p.y = v.y; send(p, { t: 'pos', x: p.x, y: p.y }); }
      return;
    }
    case 'sabotage': {
      if (!p.alive || p.role !== 'double' || room.sab || now() < room.sabCd || (m.k !== 'lights' && m.k !== 'meltdown')) return;
      room.sab = m.k === 'lights' ? { k: 'lights' } : { k: 'meltdown', ends: now() + MELTDOWN_SECS * 1000, a: null, b: null };
      room.sabCd = now() + 1e9;
      sendAll(room, { t: 'alarm', k: m.k });
      return;
    }
    case 'fixLights': {
      const pl = M.PANELS.lights;
      if (!p.alive || !room.sab || room.sab.k !== 'lights' || Math.hypot(pl.x - p.x, pl.y - p.y) > USE_RANGE + 0.5) return;
      return endSabotage(room);
    }
    case 'panel': {
      if (!p.alive || !room.sab || room.sab.k !== 'meltdown' || (m.p !== 'A' && m.p !== 'B')) return;
      const pl = M.PANELS[m.p];
      if (m.on && Math.hypot(pl.x - p.x, pl.y - p.y) <= USE_RANGE + 0.5) { releasePanel(room, p); p.hold = m.p; room.sab[m.p.toLowerCase()] = p.id; checkPanels(room); }
      else if (!m.on) releasePanel(room, p);
      return;
    }
  }
}
function releasePanel(room, p) {
  if (room.sab && room.sab.k === 'meltdown') { if (room.sab.a === p.id) room.sab.a = null; if (room.sab.b === p.id) room.sab.b = null; }
  p.hold = null;
}
function checkPanels(room) { if (room.sab && room.sab.k === 'meltdown' && room.sab.a && room.sab.b) endSabotage(room); }
function endSabotage(room) {
  for (const p of room.players) p.hold = null;
  room.sab = null; room.sabCd = now() + SAB_CD * 1000;
  sendAll(room, { t: 'fixed' });
}
function chat(room, p, text) {
  text = String(text || '').replace(/\s+/g, ' ').trim().slice(0, 140);
  if (!text || now() - (p.lastChat || 0) < 700) return;
  // during a round you can only chat in meetings; ghosts only talk to ghosts
  if (room.state === 'play' || room.state === 'eject') { if (p.alive) return; }
  p.lastChat = now();
  const ghost = room.state !== 'lobby' && room.state !== 'over' && !p.alive;
  const msg = { t: 'chat', from: p.id, name: p.name, color: p.color, text, ghost, at: now() };
  if (room.meeting) room.meeting.chats.push({ from: p.id, text, ghost });
  sendAll(room, msg, q => !ghost || !q.alive || room.state === 'lobby');
}

/* ---------------- bots ---------------- */
const pick = a => a[rnd(a.length)];
function botGoto(room, b, x, y) { b.ai.path = M.path(b.x, b.y, x, y) || null; }
function botStep(room, b, dt) {
  const ai = b.ai;
  if (ai.path && ai.path.length) {
    let step = SPEED * room.settings.speed * dt * 0.92;
    while (step > 0 && ai.path.length) {
      const n = ai.path[0], dx = n.x - b.x, dy = n.y - b.y, d = Math.hypot(dx, dy);
      if (d <= step) { b.x = n.x; b.y = n.y; ai.path.shift(); step -= d; }
      else { b.x += dx / d * step; b.y += dy / d * step; if (Math.abs(dx) > 0.05) b.left = dx < 0 ? 1 : 0; step = 0; }
    }
    b.moving = 1;
    return true;
  }
  b.moving = 0;
  return false;
}
function botTick(room, b, dt) {
  const ai = b.ai, t = now();
  if (botStep(room, b, dt)) return;
  if (ai.wait > t) return;
  if (ai.doing) {   // finished standing at a task
    const task = b.tasks.find(x => x.id === ai.doing);
    if (task && b.role === 'crew' && Math.hypot(M.TASK_BY[task.id].x - b.x, M.TASK_BY[task.id].y - b.y) < 1) { task.done = true; checkWin(room); }
    ai.doing = null; b.scan = 0;
    if (room.state !== 'play') return;
  }
  if (!b.alive) {   // ghost crew still finish tasks
    if (b.role !== 'crew') return;
    const next = b.tasks.find(x => !x.done); if (!next) return;
    const tk = M.TASK_BY[next.id];
    if (Math.hypot(tk.x - b.x, tk.y - b.y) < 0.6) { ai.doing = next.id; ai.wait = t + 3000 + rnd(3000); return; }
    ai.path = [{ x: tk.x, y: tk.y }]; return;
  }
  // sabotage duty
  if (room.sab && b.role === 'crew' && ai.duty) {
    const pl = M.PANELS[ai.duty];
    if (Math.hypot(pl.x - b.x, pl.y - b.y) < 1.2) {
      if (ai.duty === 'lights') { endSabotage(room); ai.duty = null; }
      else { b.hold = ai.duty; room.sab[ai.duty.toLowerCase()] = b.id; checkPanels(room); ai.wait = t + 500; }
      return;
    }
    return botGoto(room, b, pl.x, pl.y);
  }
  // next task (doubles pretend)
  const todo = b.tasks.filter(x => !x.done);
  let next = todo.length ? M.TASK_BY[todo[0].id] : pick(M.TASKS);
  if (b.role === 'double' && Math.random() < 0.5) next = pick(M.TASKS);
  if (Math.hypot(next.x - b.x, next.y - b.y) < 0.8) {
    ai.doing = b.role === 'crew' && todo.length ? next.id : null;
    if (next.type === 'scan' && b.role === 'crew') b.scan = 1;
    ai.wait = t + (next.type === 'download' || next.type === 'scan' ? 7000 : 2500) + rnd(3000);
    return;
  }
  botGoto(room, b, next.x, next.y);
  if (!ai.path) ai.wait = t + 1000;
}
function botsThink(room, dt) {
  const t = now();
  // sabotage duties: nearest crew bots go fix it
  if (room.sab) {
    const need = room.sab.k === 'lights' ? ['lights'] : ['A', 'B'];
    for (const k of need) {
      if (room.players.some(b => b.bot && b.ai.duty === k)) continue;
      if (k !== 'lights' && room.sab[k.toLowerCase()] && !room.players.find(p => p.id === room.sab[k.toLowerCase()] && p.bot)) continue;
      const pl = M.PANELS[k];
      const free = room.players.filter(b => b.bot && b.alive && b.role === 'crew' && !b.ai.duty).sort((a, c) => Math.hypot(a.x - pl.x, a.y - pl.y) - Math.hypot(c.x - pl.x, c.y - pl.y));
      if (free[0]) { free[0].ai.duty = k; free[0].ai.path = null; free[0].ai.wait = 0; free[0].ai.doing = null; free[0].scan = 0; }
    }
  } else for (const b of room.players) if (b.bot) { b.ai.duty = null; b.hold = null; }
  for (const b of room.players) {
    if (!b.bot || room.state !== 'play') continue;
    if (b.alive) {
      // crew bots report bodies they see
      if (b.role === 'crew') {
        const body = room.bodies.find(x => Math.hypot(x.x - b.x, x.y - b.y) <= visionOf(room, b) && M.los(b.x, b.y, x.x, x.y));
        if (body) {
          if (Math.hypot(body.x - b.x, body.y - b.y) <= REPORT_RANGE - 0.3) { b.ai.reported = true; callMeeting(room, b, body); return; }
          if (!b.ai.toBody) { b.ai.toBody = body.id; botGoto(room, b, body.x, body.y); b.ai.wait = 0; b.ai.doing = null; }
        } else b.ai.toBody = null;
      }
      // double bots kill when nobody else can see, and sometimes sabotage
      if (b.role === 'double' && t >= b.killAt) {
        const v = nearestCrewTarget(room, b);
        if (v) {
          const seen = room.players.some(o => o !== b && o !== v && o.alive && o.role === 'crew' && Math.hypot(o.x - b.x, o.y - b.y) <= visionOf(room, o) && M.los(o.x, o.y, b.x, b.y));
          if (!seen) { doKill(room, b, v); b.ai.path = null; b.ai.wait = 0; b.ai.doing = null; if (room.state !== 'play') return; continue; }
        }
      }
      if (b.role === 'double' && !room.sab && t >= room.sabCd && Math.random() < dt / 30) {
        room.sab = Math.random() < 0.65 ? { k: 'lights' } : { k: 'meltdown', ends: t + MELTDOWN_SECS * 1000, a: null, b: null };
        room.sabCd = t + 1e9; sendAll(room, { t: 'alarm', k: room.sab.k });
      }
    }
    botTick(room, b, dt);
    if (room.state !== 'play') return;
  }
}
function botsMeeting(room) {
  const mt = room.meeting, s = room.settings;
  const bots = room.players.filter(b => b.bot && b.alive);
  for (const b of bots) {
    const sus = Object.entries(b.ai.sus || {}).filter(([id]) => room.players.some(p => p.id === id && p.alive)).sort((x, y) => y[1] - x[1])[0];
    const lines = [];
    if (mt.caller === b.id && mt.body != null) lines.push('Body in ' + mt.where + '.');
    if (sus) lines.push('It was ' + colorName(room.players.find(p => p.id === sus[0])) + '! I saw it.');
    else if (Math.random() < 0.5) lines.push(pick(['I was in ' + M.roomName(b.x, b.y) + '.', 'Where was it?', 'I didn’t see anything.', 'Skip?', 'Doing tasks in ' + M.roomName(b.x, b.y) + '.']));
    lines.forEach((l, i) => setTimeout(() => { if (room.meeting === mt) chat(room, b, l); }, 1500 + i * 2500 + rnd(3500)));
    // vote once voting opens: what they saw, else what the room is saying, else skip
    setTimeout(() => {
      if (room.meeting !== mt || !b.alive || b.vote !== undefined) return;
      let target = sus ? sus[0] : null;
      if (!target) {
        const counts = {};
        for (const c of mt.chats) for (const p of room.players) if (p.alive && p.id !== b.id && new RegExp('\\b' + colorName(p) + '\\b', 'i').test(c.text) && c.from !== p.id) counts[p.id] = (counts[p.id] || 0) + 1;
        const top = Object.entries(counts).sort((x, y) => y[1] - x[1])[0];
        if (top && !(b.role === 'double' && room.players.find(p => p.id === top[0]).role === 'double')) target = top[0];
      }
      b.vote = target || 'skip';
      sendAll(room, { t: 'voted', id: b.id });
      maybeEndVoting(room);
    }, s.discuss * 1000 + 1500 + rnd(Math.max(1, s.vote * 1000 - 4000)));
  }
}

/* ---------------- loop ---------------- */
let last = now();
setInterval(() => {
  const t = now(), dt = Math.min(0.2, (t - last) / 1000); last = t;
  for (const room of rooms.values()) {
    if (room.state !== 'play') continue;
    if (room.sab && room.sab.k === 'meltdown') {
      for (const k of ['a', 'b']) { const id = room.sab[k], h = id && room.players.find(p => p.id === id), pl = M.PANELS[k.toUpperCase()]; if (!h || !h.alive || Math.hypot(pl.x - h.x, pl.y - h.y) > USE_RANGE + 0.6) room.sab[k] = null; }
      checkPanels(room);
      if (checkWin(room)) continue;
    }
    for (const p of room.players.slice()) if (!p.bot && t - (p.lastInput || t) > AFK_MS) { send(p, { t: 'left', text: 'You were removed from the game for being idle.' }); removePlayer(p); }
    if (!rooms.has(room.code) || room.state !== 'play') continue;
    botsThink(room, dt);
    if (room.state !== 'play') continue;
    for (const p of room.players) if (!p.bot) send(p, stateFor(room, p));
  }
}, TICK);

const wss = new WebSocketServer({ server, path: '/ws', maxPayload: 8 * 1024 });
wss.on('connection', ws => {
  const p = { id: 'p' + nextId++, name: 'Player', ws, room: null };
  clients.add(p);
  ws.on('message', d => { p.lastInput = now(); let m; try { m = JSON.parse(d); } catch (e) { return; } if (m && typeof m.t === 'string') { try { onMessage(p, m); } catch (e) { console.error(e); } } });
  ws.on('close', () => { clients.delete(p); if (p.room) removePlayer(p); });
});
if (require.main === module) server.listen(PORT, HOST, () => console.log('With Ourselves on http://' + HOST + ':' + PORT));
module.exports = { server, rooms };
