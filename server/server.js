'use strict';
/*
 * Mist — account, cloud save and friends server
 * Node 18+, no dependencies. Stores accounts in data/db.json and one save
 * snapshot per account in data/saves/. Put it behind HTTPS (e.g. a Cloudflare Tunnel).
 */
const http = require('http');
const fs = require('fs');
const fsp = fs.promises;
const path = require('path');
const crypto = require('crypto');

const PORT = +process.env.PORT || 3100;
const HOST = process.env.HOST || '127.0.0.1';
const DATA_DIR = path.resolve(process.env.DATA_DIR || path.join(__dirname, 'data'));
const SAVES_DIR = path.join(DATA_DIR, 'saves');
const DB_FILE = path.join(DATA_DIR, 'db.json');
const MAX_SAVE_BYTES = (+process.env.MAX_SAVE_MB || 256) * 1048576;
const ALLOW_SIGNUPS = process.env.ALLOW_SIGNUPS !== 'false';
const SESSION_DAYS = +process.env.SESSION_DAYS || 180;
const TRUST_PROXY = process.env.TRUST_PROXY !== 'false';
// Website (the Mist install page) served at "/". Copy the repo's docs/ folder here.
const PUBLIC_DIR = path.resolve(process.env.PUBLIC_DIR || path.join(__dirname, 'public'));
const MIME = { '.html': 'text/html; charset=utf-8', '.css': 'text/css', '.js': 'text/javascript', '.png': 'image/png',
  '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg', '.svg': 'image/svg+xml', '.ico': 'image/x-icon', '.webp': 'image/webp', '.txt': 'text/plain' };
async function serveStatic(req, res, p) {
  let rel = decodeURIComponent(p);
  if (rel.endsWith('/')) rel += 'index.html';
  const file = path.join(PUBLIC_DIR, path.normalize(rel).replace(/^([/\\]|\.\.)+/, ''));
  if (!file.startsWith(PUBLIC_DIR + path.sep)) return false;
  const type = MIME[path.extname(file).toLowerCase()];
  if (!type) return false;
  let st; try { st = await fsp.stat(file); } catch (e) { return false; }
  if (!st.isFile()) return false;
  res.writeHead(200, { 'Content-Type': type, 'Content-Length': st.size, 'Cache-Control': 'public, max-age=300', 'X-Content-Type-Options': 'nosniff' });
  if (req.method === 'HEAD') { res.end(); return true; }
  fs.createReadStream(file).pipe(res);
  return true;
}

/* Game asset packs (e.g. Counter Attack's csattack.zip), downloaded by games running in Mist.
 * Drop the files in ASSETS_DIR; they're served at /assets/<name> with CORS, ETag and Range support. */
const ASSETS_DIR = path.resolve(process.env.ASSETS_DIR || path.join(__dirname, 'assets'));
async function serveAsset(req, res, name) {
  if (!/^[\w.-]+\.(zip|pk3|wad)$/i.test(name)) return false;
  const file = path.join(ASSETS_DIR, name);
  let st; try { st = await fsp.stat(file); } catch (e) { return false; }
  if (!st.isFile()) return false;
  const etag = '"' + st.size.toString(36) + '-' + Math.floor(st.mtimeMs).toString(36) + '"';
  const head = Object.assign({}, CORS, {
    'Content-Type': 'application/zip', 'Accept-Ranges': 'bytes', 'ETag': etag,
    'Last-Modified': st.mtime.toUTCString(), 'Cache-Control': 'no-cache',
    'Access-Control-Expose-Headers': 'ETag, Content-Length, Content-Range, Last-Modified'
  });
  if (req.headers['if-none-match'] === etag) { res.writeHead(304, head); return res.end(), true; }
  let start = 0, end = st.size - 1, status = 200;
  const m = /^bytes=(\d*)-(\d*)$/.exec(req.headers.range || '');
  if (m && (m[1] || m[2])) {
    if (m[1]) { start = +m[1]; if (m[2]) end = Math.min(+m[2], end); } else start = Math.max(0, st.size - +m[2]);
    if (start > end) { res.writeHead(416, Object.assign(head, { 'Content-Range': 'bytes */' + st.size })); return res.end(), true; }
    status = 206; head['Content-Range'] = 'bytes ' + start + '-' + end + '/' + st.size;
  }
  head['Content-Length'] = end - start + 1;
  res.writeHead(status, head);
  if (req.method === 'HEAD') { res.end(); return true; }
  fs.createReadStream(file, { start, end }).pipe(res);
  return true;
}

const BACKUP_DIR = path.join(DATA_DIR, 'backups');

/* ---------------- storage safety ----------------
 * Accounts used to vanish when the server couldn't write its data folder (it kept running with
 * everything only in memory) or when two copies ran with different data folders. Now:
 *  - it refuses to start if the data folder isn't writable,
 *  - only one server may use a data folder at a time (lock file),
 *  - failed saves are retried, reported on /api/health, and block new sign-ups,
 *  - db.json is backed up on start and every 6 hours (newest 28 kept). */
function fatal(msg) { console.error('\n*** ' + msg + '\n'); process.exit(1); }
try {
  fs.mkdirSync(SAVES_DIR, { recursive: true }); fs.mkdirSync(BACKUP_DIR, { recursive: true });
  const probe = path.join(DATA_DIR, '.write-test-' + process.pid);
  fs.writeFileSync(probe, 'ok'); fs.renameSync(probe, probe + '.x'); fs.unlinkSync(probe + '.x');
  if (fs.existsSync(DB_FILE)) fs.accessSync(DB_FILE, fs.constants.R_OK | fs.constants.W_OK);
} catch (e) {
  fatal(`Can't write to the data folder ${DATA_DIR} (${e.code}). Accounts would be lost on restart.\n` +
        `    Fix: sudo chown -R ${process.env.USER || 'www-data'}:${process.env.USER || 'www-data'} ${DATA_DIR}   (use the user the server runs as)`);
}
const LOCK_FILE = path.join(DATA_DIR, 'server.lock');
try {
  const other = parseInt(fs.readFileSync(LOCK_FILE, 'utf8'), 10);
  if (other && other !== process.pid) {
    let alive = false; try { process.kill(other, 0); alive = true; } catch (e) { alive = e.code === 'EPERM'; }
    // After a crash or reboot the old pid can belong to an unrelated process: only a running Mist server counts.
    if (alive) { try { const cmd = fs.readFileSync('/proc/' + other + '/cmdline', 'utf8'); if (!/node/.test(cmd) || !/server/.test(cmd)) alive = false; } catch (e) { if (e.code === 'ENOENT') alive = false; } }
    if (alive) fatal(`Another Mist server (pid ${other}) is already using ${DATA_DIR}. Stop it first, or two servers will overwrite each other's accounts.`);
  }
} catch (e) { /* no lock yet */ }
fs.writeFileSync(LOCK_FILE, String(process.pid));
const releaseLock = () => { try { if (fs.readFileSync(LOCK_FILE, 'utf8') === String(process.pid)) fs.unlinkSync(LOCK_FILE); } catch (e) {} };
process.on('exit', releaseLock);
['SIGINT', 'SIGTERM'].forEach(sig => process.on(sig, () => {
  if (saveSoonTimer) { clearTimeout(saveSoonTimer); saveSoonTimer = null; saveDb(); } // flush pending changes
  writeChain.finally(() => process.exit(0));
}));

/* ---------------- tiny JSON database ---------------- */
let db = { users: {}, sessions: {}, saves: {} };
try {
  db = Object.assign(db, JSON.parse(fs.readFileSync(DB_FILE, 'utf8')));
} catch (e) {
  if (e.code !== 'ENOENT') fatal(`Could not read ${DB_FILE}: ${e.message}\n    Restore the newest file from ${BACKUP_DIR} to db.json.`);
}
let storageError = null, writeChain = Promise.resolve(), writeQueued = false, saveSoonTimer = null;
function saveDb() {
  if (writeQueued) return writeChain;          // a write is already waiting; it will include these changes
  writeQueued = true;
  writeChain = writeChain.then(async () => {
    writeQueued = false;
    const tmp = DB_FILE + '.' + process.pid + '.tmp';
    for (let attempt = 1; ; attempt++) {
      try {
        const fh = await fsp.open(tmp, 'w');
        try { await fh.writeFile(JSON.stringify(db)); await fh.sync(); } finally { await fh.close(); }
        await fsp.rename(tmp, DB_FILE);
        if (storageError) console.error('Saving works again.');
        storageError = null; return;
      } catch (e) {
        storageError = e.code || e.message;
        console.error(`!!! Could not save ${DB_FILE} (attempt ${attempt}): ${e.message}`);
        if (attempt >= 3) return;
        await new Promise(r => setTimeout(r, 500 * attempt));
      }
    }
  });
  return writeChain;
}
function saveDbSoon() { if (!saveSoonTimer) saveSoonTimer = setTimeout(() => { saveSoonTimer = null; saveDb(); }, 15000); }
function backupDb() {
  if (!fs.existsSync(DB_FILE)) return;
  const stamp = new Date().toISOString().replace(/[:T]/g, '-').slice(0, 16);
  fs.copyFile(DB_FILE, path.join(BACKUP_DIR, 'db-' + stamp + '.json'), err => {
    if (err) return console.error('Backup failed:', err.message);
    const old = fs.readdirSync(BACKUP_DIR).filter(f => /^db-.*\.json$/.test(f)).sort().slice(0, -28);
    old.forEach(f => fs.unlink(path.join(BACKUP_DIR, f), () => {}));
  });
}
backupDb();
setInterval(backupDb, 6 * 3600e3).unref();
console.log(`Data folder: ${DATA_DIR} (${Object.keys(db.users).length} accounts)`);

/* per-user lock so two uploads can't interleave */
const locks = new Map();
function withLock(key, fn) {
  const prev = locks.get(key) || Promise.resolve();
  const next = prev.then(fn, fn);
  locks.set(key, next.catch(() => {}));
  return next;
}

/* ---------------- auth helpers ---------------- */
const sha256 = s => crypto.createHash('sha256').update(s).digest('hex');
function scrypt(pw, salt) {
  return new Promise((res, rej) =>
    crypto.scrypt(pw, salt, 64, { N: 16384, r: 8, p: 1, maxmem: 64 * 1024 * 1024 }, (e, k) => e ? rej(e) : res(k)));
}
// Passwords never travel as typed: the launcher sends PBKDF2(password, "mist-v1:" + lowercase name)
// and the server stores scrypt() of that. Accounts made before this are upgraded the next time they
// sign in (that one sign-in still sends the typed password, so the old hash can be checked).
const PWH_RE = /^[0-9a-f]{64}$/;
function prehash(pw, key) {
  return new Promise((res, rej) => crypto.pbkdf2(String(pw), 'mist-v1:' + key, 100000, 32, 'sha256', (e, k) => e ? rej(e) : res(k.toString('hex'))));
}
async function setPassword(user, pwh) {
  user.salt = crypto.randomBytes(16).toString('hex');
  user.hash = (await scrypt(pwh, user.salt)).toString('hex');
  user.pv = 2;
  delete user.eag;   // the game sign-in verifier belongs to the old password
}

/* Game sign-in from Eaglercraft clients (PanesAuth) uses Eaglercraft's EAGLER_SHA256 challenge-response, so the
 * password never travels to the Minecraft server. The client proves it knows
 *   h1 = SHA256(len16 | password as UTF-16BE | SALT_SAVE)
 * by answering SHA256(SHA256(h1 | salt | SALT_BASE) | challenge | SALT_BASE). Panes keeps, per account, a random salt
 * and base = SHA256(h1 | salt | SALT_BASE), encrypted with a key that never leaves this server's data folder.
 * h1 is worked out in the browser when someone signs in to Panes (only it is sent, never the password), or here
 * on the rare sign-in that still sends the typed password. */
const EAG_SALT_SAVE = Buffer.from([49, 25, 39, 38, 253, 85, 70, 245, 71, 150, 253, 206, 4, 26, 198, 249, 145, 251, 232, 174, 186, 98, 27, 232, 55, 144, 83, 21, 36, 55, 170, 118]);
const EAG_SALT_BASE = Buffer.from([117, 43, 1, 112, 75, 3, 188, 61, 121, 31, 34, 181, 234, 31, 247, 72, 12, 168, 138, 45, 143, 77, 118, 245, 187, 242, 188, 219, 160, 235, 235, 68]);
const EAG_H1_RE = /^[0-9a-f]{64}$/;
function eagH1(pw) {
  pw = String(pw);
  const b = Buffer.alloc(2 + pw.length * 2);
  b.writeUInt16BE(pw.length & 0xFFFF, 0);
  for (let i = 0; i < pw.length; i++) b.writeUInt16BE(pw.charCodeAt(i), 2 + i * 2);
  return crypto.createHash('sha256').update(b).update(EAG_SALT_SAVE).digest('hex');
}
let eagKeyCache = null;
function eagKey() {
  if (eagKeyCache) return eagKeyCache;
  const f = path.join(DATA_DIR, 'eagler-auth.key');
  try { const k = Buffer.from(fs.readFileSync(f, 'utf8').trim(), 'hex'); if (k.length === 32) return (eagKeyCache = k); } catch (e) { /* make one */ }
  const k = crypto.randomBytes(32);
  fs.writeFileSync(f, k.toString('hex') + '\n', { mode: 0o600 });
  return (eagKeyCache = k);
}
function eagSeal(buf) {
  const iv = crypto.randomBytes(12), c = crypto.createCipheriv('aes-256-gcm', eagKey(), iv);
  const ct = Buffer.concat([c.update(buf), c.final()]);
  return [iv, c.getAuthTag(), ct].map(x => x.toString('base64')).join('.');
}
function eagOpen(s) {
  try {
    const [iv, tag, ct] = String(s).split('.').map(x => Buffer.from(x, 'base64'));
    const d = crypto.createDecipheriv('aes-256-gcm', eagKey(), iv); d.setAuthTag(tag);
    return Buffer.concat([d.update(ct), d.final()]);
  } catch (e) { return null; }
}
/** Store the game sign-in verifier from h1 (hex). Returns true if it changed. */
function setEagler(user, h1) {
  if (!EAG_H1_RE.test(String(h1 || ''))) return false;
  if (user.eag) {
    const base = eagOpen(user.eag.base);
    const want = crypto.createHash('sha256').update(Buffer.from(h1, 'hex')).update(Buffer.from(user.eag.salt, 'hex')).update(EAG_SALT_BASE).digest();
    if (base && base.length === 32 && crypto.timingSafeEqual(base, want)) return false;
  }
  const salt = crypto.randomBytes(32);
  const base = crypto.createHash('sha256').update(Buffer.from(h1, 'hex')).update(salt).update(EAG_SALT_BASE).digest();
  user.eag = { salt: salt.toString('hex'), base: eagSeal(base) };
  return true;
}
/** Check an EAGLER_SHA256 answer: salting = stored salt (32) + challenge (32), response 32 bytes. */
function checkEagler(user, saltingHex, responseHex) {
  if (!user || !user.eag || !/^[0-9a-f]{128}$/.test(String(saltingHex)) || !/^[0-9a-f]{64}$/.test(String(responseHex))) return false;
  const salting = Buffer.from(saltingHex, 'hex');
  if (!crypto.timingSafeEqual(salting.subarray(0, 32), Buffer.from(user.eag.salt, 'hex'))) return false;
  const base = eagOpen(user.eag.base);
  if (!base || base.length !== 32) return false;
  const want = crypto.createHash('sha256').update(base).update(salting.subarray(32)).update(EAG_SALT_BASE).digest();
  return crypto.timingSafeEqual(want, Buffer.from(responseHex, 'hex'));
}
// -> { ok } or { ok: false, legacy: true } when the account still needs the typed password once
async function checkPassword(user, key, pw, pwh) {
  if (!user) { await scrypt('x', 'no-such-user-salt'); return { ok: false }; }
  pwh = PWH_RE.test(String(pwh || '')) ? String(pwh) : '';
  if (user.pv === 2) {
    if (!pwh) { if (!pw) return { ok: false }; pwh = await prehash(pw, key); }
    const h = await scrypt(pwh, user.salt);
    return { ok: crypto.timingSafeEqual(h, Buffer.from(user.hash, 'hex')) };
  }
  if (!pw) return { ok: false, legacy: true };
  const h = await scrypt(pw, user.salt);
  if (!crypto.timingSafeEqual(h, Buffer.from(user.hash, 'hex'))) return { ok: false };
  await setPassword(user, await prehash(pw, key)); setEagler(user, eagH1(pw)); await saveDb();
  return { ok: true };
}

/* ---------------- admins + announcements ----------------
 * admins.json (next to server.js) lists admin usernames. Edit it with mist-admin.js; no restart needed. */
const ADMINS_FILE = path.join(__dirname, 'admins.json');
let adminCache = { m: -1, set: new Set() };
function adminSet() {
  try {
    const m = fs.statSync(ADMINS_FILE).mtimeMs;
    if (m !== adminCache.m) adminCache = { m, set: new Set(JSON.parse(fs.readFileSync(ADMINS_FILE, 'utf8')).map(n => String(n).toLowerCase())) };
  } catch (e) { adminCache = { m: -1, set: new Set() }; }
  return adminCache.set;
}
function isAdmin(user) { return !!user && adminSet().has(user.name.toLowerCase()); }
const FORUM_CATS = [
  { id: 'news', name: 'News & Updates', icon: '📢', desc: 'Announcements from the Mist team.', adminOnly: true },
  { id: 'general', name: 'General', icon: '💬', desc: 'Talk about anything Mist.' },
  { id: 'games', name: 'Games', icon: '🎮', desc: 'Tips, high scores and favourite games.' },
  { id: 'lfg', name: 'Looking for Group', icon: '🤝', desc: 'Find people to play with.' },
  { id: 'help', name: 'Help & Bugs', icon: '🛠️', desc: 'Something broken? Ask here.' },
  { id: 'ideas', name: 'Suggestions', icon: '💡', desc: 'Games and features you’d like to see.' },
  { id: 'offtopic', name: 'Off-topic', icon: '🌀', desc: 'Everything else.' }
];
function forums() { return db.forums || (db.forums = { threads: {}, posts: {} }); }
const forumLast = new Map(); // uid -> last post time (anti-spam)
function currentAnnouncement() {
  const a = db.announcement;
  if (!a || (a.until && a.until < Date.now())) return null;
  return { id: a.id, text: a.text, by: a.by, at: a.at };
}

async function newSession(uid) {
  const token = crypto.randomBytes(32).toString('base64url');
  db.sessions[sha256(token)] = { uid, exp: Date.now() + SESSION_DAYS * 864e5 };
  await saveDb();
  return token;
}
/* ------------------------------------------------------------------ Mist Browser
 * The web browser (server/browser/, its own service behind /browse/) only lets signed-in players use it.
 * Mist asks for a browser ticket with the player's sign-in; the ticket, not the sign-in, travels to the
 * browser service, which checks it here (with a secret shared through a file) before opening a connection.
 * Tickets live in memory for 12 hours: a restart just makes Mist ask for a new one. */
const BROWSER_SECRET_FILE = process.env.BROWSER_SECRET_FILE || path.join(DATA_DIR, 'browser-secret');
const BROWSER_TICKET_MS = 12 * 3600e3;
const browserTickets = new Map();             // sha256(ticket) -> { uid, exp }
let browserSecret = null;
function getBrowserSecret() {
  if (browserSecret) return browserSecret;
  try { browserSecret = fs.readFileSync(BROWSER_SECRET_FILE, 'utf8').trim(); } catch (e) { /* not made yet */ }
  if (!browserSecret) {
    browserSecret = crypto.randomBytes(32).toString('hex');
    try { fs.writeFileSync(BROWSER_SECRET_FILE, browserSecret + '\n', { mode: 0o640 }); } catch (e) { console.error('could not write ' + BROWSER_SECRET_FILE + ': ' + e.message); }
  }
  return browserSecret;
}
function browserTicketFor(user) {
  const now = Date.now();
  for (const [k, t] of browserTickets) if (t.exp < now) browserTickets.delete(k);
  const ticket = crypto.randomBytes(24).toString('base64url');
  browserTickets.set(sha256(ticket), { uid: user.id, exp: now + BROWSER_TICKET_MS });
  return { ticket, exp: now + BROWSER_TICKET_MS };
}
function browserTicketUser(ticket) {
  const t = browserTickets.get(sha256(String(ticket || '')));
  if (!t || t.exp < Date.now()) return null;
  const u = Object.values(db.users).find(x => x.id === t.uid);
  return u && !u.banned && !u.noBrowser ? u : null;
}
function revokeBrowserTickets(uid) { for (const [k, t] of browserTickets) if (t.uid === uid) browserTickets.delete(k); }

/* ---------------- Mist PC Connect (supporters) ----------------
 * Stream your own PC into Mist on another device. The PC runs the Mist PC helper (pc/mistpc.py), which opens a
 * small page in Chrome/Edge that shares the screen over WebRTC and passes the viewer's mouse and keyboard back to
 * the helper. This server only pairs PCs with accounts and passes connection messages between the two ends
 * (long polling, so it works through the Cloudflare tunnel); the video goes straight between them, or through
 * the TURN relay from server/pc-setup.sh when a network blocks direct connections. */
db.pcs = db.pcs || {};                 // deviceId -> { uid, name, tokenHash, created, lastSeen }
const pcPairCodes = new Map();         // code -> { uid, exp }
const pcHosts = new Map();             // deviceId -> { q: [], wait: null, lastPoll }
const pcSessions = new Map();          // sid -> { uid, device, q: [], wait: null, at, lastView }
const PC_MAX_PER_USER = 5;
function pcTurn() {
  try {
    const t = JSON.parse(fs.readFileSync(process.env.TURN_CONFIG || path.join(DATA_DIR, 'turn.json'), 'utf8'));
    return t && t.secret && Array.isArray(t.urls) && t.urls.length ? t : null;
  } catch (e) { return null; }
}
function pcIce(uid) {
  const ice = [{ urls: ['stun:stun.cloudflare.com:3478', 'stun:stun.l.google.com:19302'] }];
  const t = pcTurn();
  if (t) {     // time-limited TURN credentials (coturn "use-auth-secret")
    const username = Math.floor(Date.now() / 1000 + 12 * 3600) + ':' + uid;
    ice.push({ urls: t.urls, username, credential: crypto.createHmac('sha1', t.secret).update(username).digest('base64') });
  }
  return ice;
}
function pcBox(map, key, make) { let b = map.get(key); if (!b) { b = make(); map.set(key, b); } return b; }
function pcHost(id) { return pcBox(pcHosts, id, () => ({ q: [], wait: null, lastPoll: 0 })); }
function pcPush(box, msg) {
  box.q.push(msg);
  if (box.q.length > 400) box.q.splice(0, box.q.length - 400);
  if (box.wait) { const w = box.wait; box.wait = null; clearTimeout(w.timer); w.res.writableEnded || send(w.res, 200, { msgs: box.q.splice(0) }); }
}
function pcWait(box, res, ms) {
  if (box.q.length) return send(res, 200, { msgs: box.q.splice(0) });
  if (box.wait) { clearTimeout(box.wait.timer); box.wait.res.writableEnded || send(box.wait.res, 200, { msgs: [] }); }
  const w = { res, timer: setTimeout(() => { if (box.wait === w) box.wait = null; res.writableEnded || send(res, 200, { msgs: [] }); }, ms || 25000) };
  box.wait = w;
  res.on('close', () => { if (box.wait === w) { clearTimeout(w.timer); box.wait = null; } });
}
function pcOnline(id) { const h = pcHosts.get(id); return !!h && (!!h.wait || Date.now() - h.lastPoll < 40e3); }
function pcDevice(body) {     // the helper proves it is a paired PC with its device token
  const d = db.pcs[String(body.device || '')];
  if (!d || !body.token || sha256(String(body.token)) !== d.tokenHash) return null;
  return d;
}
function pcEnd(sid, why) {
  const s = pcSessions.get(sid); if (!s) return;
  pcSessions.delete(sid);
  pcPush(s, { type: 'bye', why: why || 'ended' });
  pcPush(pcHost(s.device), { type: 'bye', sid, why: why || 'ended' });
  setTimeout(() => { if (s.wait) { clearTimeout(s.wait.timer); s.wait.res.writableEnded || send(s.wait.res, 200, { msgs: s.q.splice(0) }); s.wait = null; } }, 50);
}
function pcView(id) {
  const d = db.pcs[id]; if (!d) return null;
  const live = [...pcSessions.values()].find(s => s.device === id);
  return { id, name: d.name, online: pcOnline(id), lastSeen: d.lastSeen || null, created: d.created, inUse: !!live };
}
setInterval(() => {
  const now = Date.now();
  for (const [code, c] of pcPairCodes) if (c.exp < now) pcPairCodes.delete(code);
  for (const [sid, s] of pcSessions) if (now - s.lastView > 90e3 || now - s.at > 12 * 3600e3) pcEnd(sid, 'timeout');
}, 30e3).unref();

function authUser(req) {
  const m = /^Bearer\s+(\S+)$/i.exec(req.headers.authorization || '');
  if (!m) return null;
  const s = db.sessions[sha256(m[1])];
  if (!s || s.exp < Date.now()) return null;
  const user = Object.values(db.users).find(u => u.id === s.uid);
  return user && !user.banned ? user : null;
}
setInterval(() => {
  let n = 0; const now = Date.now();
  for (const [k, s] of Object.entries(db.sessions)) if (s.exp < now) { delete db.sessions[k]; n++; }
  if (n) saveDb();
}, 3600e3).unref();

/* brute-force guard: 20 auth attempts per IP per 10 minutes */
const hits = new Map();
function rateLimited(ip) {
  const now = Date.now();
  let h = hits.get(ip);
  if (!h || now - h.t > 600e3) { h = { t: now, n: 0 }; hits.set(ip, h); }
  return ++h.n > 20;
}
setInterval(() => { const now = Date.now(); for (const [k, h] of hits) if (now - h.t > 600e3) hits.delete(k); }, 600e3).unref();

/* ---------------- http helpers ---------------- */
const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': 'GET, POST, PUT, DELETE, OPTIONS',
  'Access-Control-Allow-Headers': 'Authorization, Content-Type, If-Match, X-Save-Hash',
  'Access-Control-Expose-Headers': 'X-Save-Rev, X-Save-Hash, X-Save-Updated',
  'Access-Control-Max-Age': '86400'
};
function send(res, status, obj, extra) {
  const body = JSON.stringify(obj);
  res.writeHead(status, Object.assign({ 'Content-Type': 'application/json', 'Cache-Control': 'no-store' }, CORS, extra || {}));
  res.end(body);
}
const fail = (res, status, error) => send(res, status, { error });
function clientIp(req) {
  if (TRUST_PROXY) return req.headers['cf-connecting-ip'] || (req.headers['x-forwarded-for'] || '').split(',')[0].trim() || req.socket.remoteAddress;
  return req.socket.remoteAddress;
}
function readJson(req, limit = 16384) {
  return new Promise((res, rej) => {
    let size = 0; const chunks = [];
    req.on('data', c => { size += c.length; if (size > limit) { rej(new Error('too large')); req.destroy(); } else chunks.push(c); });
    req.on('end', () => { try { res(JSON.parse(Buffer.concat(chunks).toString('utf8') || '{}')); } catch (e) { rej(e); } });
    req.on('error', rej);
  });
}
const saveFile = uid => path.join(SAVES_DIR, uid + '.bin');
const publicMeta = m => m ? { rev: m.rev, hash: m.hash, size: m.size, updatedAt: m.updatedAt } : null;

/* ---------------- social: friends, presence, chat ---------------- */
db.social = db.social || {};   // uid -> { friends:[uid], incoming:[uid], outgoing:[uid], recent:[{game,at}], lastSeen }
db.messages = db.messages || {}; // "uidA:uidB" (sorted) -> [{ id, from, text, at }]
db.reads = db.reads || {};       // uid -> { otherUid: lastReadMessageId }
db.msgSeq = db.msgSeq || 0;
const ONLINE_MS = 90e3, MAX_MSGS_PER_CHAT = 300, MAX_FRIENDS = 300;
const presence = new Map();      // uid -> { state: 'online'|'ingame', game, at }  (memory only)
const msgHits = new Map();
const soc = uid => db.social[uid] || (db.social[uid] = { friends: [], incoming: [], outgoing: [], recent: [], lastSeen: 0 });
const userByName = name => db.users[String(name || '').trim().toLowerCase()] || null;
function userById(id) { for (const u of Object.values(db.users)) if (u.id === id) return u; return null; }
// Everyone is automatically friends with the owner (OWNER_FRIEND, default Th3Nu8), so the owner can
// message anyone. It's added when the account is made, on start-up and whenever friends load, and
// can't be removed. It doesn't count towards friend achievements or the friend-list limit.
const OWNER_FRIEND = String(process.env.OWNER_FRIEND ?? 'Th3Nu8').trim();
const ownerUser = () => (OWNER_FRIEND ? userByName(OWNER_FRIEND) : null);
const isOwnerId = id => { const o = ownerUser(); return !!o && o.id === id; };
function ensureOwnerFriend(uid) {
  const o = ownerUser(); if (!o || !uid || uid === o.id) return false;
  const me = soc(uid), them = soc(o.id);
  if (me.friends.includes(o.id) && them.friends.includes(uid)) return false;
  if (!me.friends.includes(o.id)) me.friends.push(o.id);
  if (!them.friends.includes(uid)) them.friends.push(uid);
  pull(me.incoming, o.id); pull(me.outgoing, o.id); pull(them.incoming, uid); pull(them.outgoing, uid);
  return true;
}
function ensureOwnerFriends() { let n = 0; for (const u of Object.values(db.users)) if (ensureOwnerFriend(u.id)) n++; if (n) saveDbSoon(); return n; }
const friendCount = uid => soc(uid).friends.filter(id => isOwnerId(uid) || !isOwnerId(id)).length;   // the automatic owner friendship doesn't count
const pairKey = (a, b) => (a < b ? a + ':' + b : b + ':' + a);
const pull = (arr, v) => { const i = arr.indexOf(v); if (i >= 0) arr.splice(i, 1); };
function presenceOf(uid) {
  const p = presence.get(uid);
  if (p && Date.now() - p.at < ONLINE_MS) return { state: p.state, game: p.game || null, lastSeen: p.at };
  return { state: 'offline', game: null, lastSeen: soc(uid).lastSeen || 0 };
}
function unreadFrom(me, other) {
  const list = db.messages[pairKey(me, other)] || [];
  const read = (db.reads[me] || {})[other] || 0;
  let n = 0; for (let i = list.length - 1; i >= 0 && list[i].id > read; i--) if (list[i].from !== me) n++;
  return n;
}
/* ---------- profile look (icon + colour) and bio ---------- */
db.looks = db.looks || {};       // uid -> { icon, color, bio }
// Pre-made 12x12 pixel-art avatars (drawn in launcher/social.js, PIXEL_PRESETS).
/* ---------- Mist Supporter (older PayPal subscriptions; new supporters use Patreon, below) ----------
 * Perks while active (or until the last paid month runs out): gold outline, the supporter avatars and the
 * Mist Supporter achievement (+2500 XP). PayPal keys go in paypal.json next to server.js:
 *   { "clientId": "...", "secret": "...", "mode": "live" }      (mode "sandbox" for testing)
 * The server creates the product and $5/month plan on first use, then checks subscriptions with PayPal. */
db.support = db.support || {};     // uid -> { sub, status, since, paidThrough, checked, created }
db.meta = db.meta || {};
const SUPPORTER_ACH = { icon: '💛', name: 'Mist Supporter', desc: 'Support Mist on Patreon ($5/month tier or higher). Counts while you’re a patron.' };
const SUPPORT_PRICE = process.env.SUPPORT_PRICE || '5.00', SUPPORT_CURRENCY = process.env.SUPPORT_CURRENCY || 'USD';
function paypalConfig() {
  let c = null;
  try { c = JSON.parse(fs.readFileSync(path.join(__dirname, 'paypal.json'), 'utf8')); } catch (e) {}
  if (!c && process.env.PAYPAL_CLIENT_ID) c = { clientId: process.env.PAYPAL_CLIENT_ID, secret: process.env.PAYPAL_SECRET, mode: process.env.PAYPAL_MODE };
  if (!c || !c.clientId || !c.secret) return null;
  c.mode = c.mode === 'sandbox' ? 'sandbox' : 'live';
  c.api = process.env.PAYPAL_API || (c.mode === 'sandbox' ? 'https://api-m.sandbox.paypal.com' : 'https://api-m.paypal.com');
  return c;
}
const FOREVER = 8.64e15;           // manualUntil for a supporter grant with no end date
function isSupporter(uid) {
  const s = db.support && db.support[uid], pt = db.patreon && db.patreon[uid];
  if (pt && (pt.until || 0) > Date.now()) return true;
  return !!s && (s.status === 'ACTIVE' || (s.paidThrough || 0) > Date.now() || (s.manualUntil || 0) > Date.now());
}
function supporterCount() { return [...new Set(Object.keys(db.support || {}).concat(Object.keys(db.patreon || {})))].filter(isSupporter).length; }
// Call after anything that may change supporter status: unlocks the achievement / clears it.
function supportChanged(uid, was) {
  const now = isSupporter(uid), s = db.support[uid] || (db.support[uid] = {});
  if (now && !s.since) s.since = Date.now();
  if (now && !was) { (db.achNew[uid] = db.achNew[uid] || []).push('supporter'); lbCache = null; }
  if (!now && was) { s.since = null; lbCache = null; }
  saveDbSoon();
}

/* ---------- Mist Supporter through Patreon ----------
 * Players join the Patreon, then press "Link my Patreon" in Mist. The server reads their membership through
 * Patreon's API and turns perks on while they're an active patron at the $5 tier or higher.
 * Needs a Patreon API client (patreon.com/portal/registration/register-clients) in patreon.json next to server.js:
 *   { "clientId": "...", "clientSecret": "...", "redirect": "https://infoforscholars.com/support/patreon",
 *     "url": "https://www.patreon.com/ThatOneNoobie", "minCents": 500 }                                    */
db.patreon = db.patreon || {};     // uid -> { pid, access, refresh, exp, active, cents, until, checked }
const PATREON_URL = 'https://www.patreon.com/ThatOneNoobie';
// where Patreon sends players back after they approve the link; must match a Redirect URI on the Patreon client
const PATREON_REDIRECT = process.env.PATREON_REDIRECT || 'https://infoforscholars.com/support/patreon';
function patreonConfig() {
  let c = null;
  try { c = JSON.parse(fs.readFileSync(path.join(__dirname, 'patreon.json'), 'utf8')); } catch (e) {}
  if (!c && process.env.PATREON_CLIENT_ID) c = { clientId: process.env.PATREON_CLIENT_ID, clientSecret: process.env.PATREON_CLIENT_SECRET, redirect: process.env.PATREON_REDIRECT };
  if (!c || !c.clientId || !c.clientSecret) return null;
  c.url = c.url || PATREON_URL; c.minCents = +c.minCents || 500;
  c.vanity = String(c.url).replace(/[?#].*$/, '').replace(/\/+$/, '').split('/').pop().toLowerCase();
  return c;
}
function patreonRedirect(c, req) {
  if (c.redirect) return c.redirect;
  if (PATREON_REDIRECT) return PATREON_REDIRECT;
  const host = req.headers['x-forwarded-host'] || req.headers.host, proto = String(req.headers['x-forwarded-proto'] || 'https').split(',')[0];
  return proto + '://' + host + '/support/patreon';
}
const patreonStates = new Map();   // state -> { uid, at, redirect }
async function patreonTokens(c, form) {
  const r = await fetch('https://www.patreon.com/api/oauth2/token', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams(Object.assign({ client_id: c.clientId, client_secret: c.clientSecret }, form)).toString() });
  const j = await r.json().catch(() => ({}));
  if (!r.ok || !j.access_token) throw new Error('Patreon sign-in failed (' + (j.error || r.status) + ').');
  return j;
}
async function patreonCheck(uid) {
  const c = patreonConfig(), pt = db.patreon[uid];
  if (!c || !pt || !pt.access) return pt;
  const was = isSupporter(uid);
  if (pt.exp && pt.exp < Date.now() + 3600e3 && pt.refresh) {
    const t = await patreonTokens(c, { grant_type: 'refresh_token', refresh_token: pt.refresh });
    pt.access = t.access_token; pt.refresh = t.refresh_token || pt.refresh; pt.exp = Date.now() + (t.expires_in || 2592000) * 1000;
  }
  const q = 'include=memberships,memberships.campaign&fields%5Buser%5D=full_name' +
    '&fields%5Bmember%5D=patron_status,currently_entitled_amount_cents,next_charge_date,last_charge_date,last_charge_status&fields%5Bcampaign%5D=vanity,url';
  const r = await fetch('https://www.patreon.com/api/oauth2/v2/identity?' + q, { headers: { Authorization: 'Bearer ' + pt.access } });
  const j = await r.json().catch(() => ({}));
  if (r.status === 401) { pt.active = false; pt.until = 0; pt.access = null; supportChanged(uid, was); throw new Error('Your Patreon link expired. Link it again.'); }
  if (!r.ok || !j.data) throw new Error('Patreon didn’t answer (' + r.status + ').');
  const inc = j.included || [], camp = id => inc.find(x => x.type === 'campaign' && x.id === id);
  const members = inc.filter(x => x.type === 'member');
  const mine = members.find(m => {
    const cid = m.relationships && m.relationships.campaign && m.relationships.campaign.data && m.relationships.campaign.data.id;
    if (c.campaignId) return String(cid) === String(c.campaignId);
    const cp = cid && camp(cid), a = cp && cp.attributes || {};
    return String(a.vanity || '').toLowerCase() === c.vanity || String(a.url || '').toLowerCase().replace(/\/+$/, '').endsWith('/' + c.vanity);
  }) || (members.length === 1 && !c.campaignId ? members[0] : null);
  const a = mine ? mine.attributes || {} : {};
  pt.pid = j.data.id; pt.name = j.data.attributes && j.data.attributes.full_name || pt.name;
  pt.cents = a.currently_entitled_amount_cents || 0; pt.status = a.patron_status || null; pt.checked = Date.now();
  pt.active = a.patron_status === 'active_patron' && pt.cents >= c.minCents;
  const next = Date.parse(a.next_charge_date || ''), last = Date.parse(a.last_charge_date || '');
  if (pt.active) pt.until = Math.max(Date.now() + 2 * 864e5, (next || 0) + 864e5);       // through the next charge, plus a day
  else pt.until = last && /paid/i.test(a.last_charge_status || '') ? last + 31 * 864e5 : 0;   // a cancelled patron keeps the month they paid for
  supportChanged(uid, was);
  return pt;
}
// Re-check linked Patreon members every 6 hours.
setInterval(async () => {
  if (!patreonConfig()) return;
  for (const uid of Object.keys(db.patreon)) { try { await patreonCheck(uid); } catch (e) {} }
}, 6 * 3600e3).unref();
let ppToken = null;
async function paypal(method, p, body) {
  const c = paypalConfig(); if (!c) throw new Error('PayPal isn’t set up on this server.');
  if (!ppToken || ppToken.exp < Date.now() || ppToken.key !== c.clientId) {
    const r = await fetch(c.api + '/v1/oauth2/token', { method: 'POST', headers: { Authorization: 'Basic ' + Buffer.from(c.clientId + ':' + c.secret).toString('base64'), 'Content-Type': 'application/x-www-form-urlencoded' }, body: 'grant_type=client_credentials' });
    const j = await r.json().catch(() => ({}));
    if (!r.ok || !j.access_token) throw new Error('PayPal sign-in failed (' + r.status + '). Check paypal.json.');
    ppToken = { token: j.access_token, exp: Date.now() + (j.expires_in - 60) * 1000, key: c.clientId };
  }
  const r = await fetch(c.api + p, { method, headers: { Authorization: 'Bearer ' + ppToken.token, 'Content-Type': 'application/json', Prefer: 'return=representation' }, body: body ? JSON.stringify(body) : undefined });
  const j = await r.json().catch(() => ({}));
  if (!r.ok) { const e = new Error('PayPal: ' + (j.message || j.error_description || r.status)); e.status = r.status; throw e; }
  return j;
}
async function supportPlan() {
  const c = paypalConfig(), key = 'paypalPlan:' + c.mode + ':' + c.clientId.slice(0, 12) + ':' + SUPPORT_PRICE + SUPPORT_CURRENCY;
  if (db.meta[key]) return db.meta[key];
  const prod = await paypal('POST', '/v1/catalogs/products', { name: 'Mist Supporter', description: 'Monthly support for the Mist game launcher', type: 'SERVICE', category: 'SOFTWARE' });
  const plan = await paypal('POST', '/v1/billing/plans', { product_id: prod.id, name: 'Mist Supporter (monthly)', status: 'ACTIVE',
    billing_cycles: [{ frequency: { interval_unit: 'MONTH', interval_count: 1 }, tenure_type: 'REGULAR', sequence: 1, total_cycles: 0, pricing_scheme: { fixed_price: { value: SUPPORT_PRICE, currency_code: SUPPORT_CURRENCY } } }],
    payment_preferences: { auto_bill_outstanding: true, payment_failure_threshold: 1 } });
  db.meta[key] = plan.id; saveDbSoon();
  console.log('PayPal: created plan', plan.id);
  return plan.id;
}
async function refreshSupport(uid) {
  const s = db.support[uid]; if (!s || !s.sub) return s;
  const was = isSupporter(uid);
  const j = await paypal('GET', '/v1/billing/subscriptions/' + encodeURIComponent(s.sub));
  if (j.custom_id && j.custom_id !== uid) throw new Error('That subscription belongs to another account.');
  s.status = j.status; s.checked = Date.now();
  const last = j.billing_info && j.billing_info.last_payment && Date.parse(j.billing_info.last_payment.time);
  const next = j.billing_info && j.billing_info.next_billing_time && Date.parse(j.billing_info.next_billing_time);
  if (j.status === 'ACTIVE' && next) s.paidThrough = Math.max(s.paidThrough || 0, next + 864e5);   // a day of grace for the renewal
  else if (last) s.paidThrough = Math.max(s.paidThrough || 0, last + 31 * 864e5);
  const now = isSupporter(uid);
  if (now && !s.since) s.since = Date.now();
  if (now && !was) { (db.achNew[uid] = db.achNew[uid] || []).push('supporter'); lbCache = null; }
  if (!now && was) { s.since = null; lbCache = null; }
  saveDbSoon();
  return s;
}
function supportView(uid) {
  const s = db.support[uid] || {}, c = patreonConfig(), pt = db.patreon[uid] || {};
  return { enabled: !!c, provider: 'patreon', price: '$' + ((c ? c.minCents : 500) / 100).toFixed(2).replace(/\.00$/, '') + '/month',
    url: c ? c.url : PATREON_URL, linked: !!pt.access, patron: pt.status || null, cents: pt.cents || 0,
    supporter: isSupporter(uid), since: s.since || null, xp: SUPPORTER_XP,
    // given by an admin: gift = true, until = when it ends (null = no end date)
    gift: (s.manualUntil || 0) > Date.now(), until: (s.manualUntil || 0) > Date.now() ? (s.manualUntil >= FOREVER ? null : s.manualUntil) : (pt.until || s.paidThrough || null),
    manage: 'https://www.patreon.com/settings/memberships' };
}
// Re-check subscriptions every 3 hours (renewals, cancellations, failed payments).
setInterval(async () => {
  if (!paypalConfig()) return;
  for (const [uid, s] of Object.entries(db.support)) {
    if (!s.sub) continue;
    const pendingFresh = (s.status === 'APPROVAL_PENDING' || s.status === 'APPROVED') && Date.now() - (s.created || 0) < 3 * 864e5;
    if (s.status === 'ACTIVE' || pendingFresh || (s.paidThrough || 0) > Date.now() - 864e5) { try { await refreshSupport(uid); } catch (e) {} }
  }
}, 3 * 3600e3).unref();

/* ---------- PolyTrack leaderboards (Mist only) ----------
 * Mist redirects PolyTrack's online leaderboard requests (vps.kodub.com/v6/...) here, so its in-game
 * leaderboards show Mist players only. Same request/response format as the official server. Players are
 * identified by a PolyTrack-only token from /api/polytrack/token (never their Mist sign-in); names are
 * their Mist account names. Times are sanity-checked but replays aren't re-simulated. */
db.pt = db.pt || { seq: 0, tracks: {}, profiles: {} };   // tracks: trackId -> { uid -> entry }, profiles: tokenHash -> {...}
db.meta = db.meta || {};
if (!db.meta.ptSecret) db.meta.ptSecret = crypto.randomBytes(24).toString('hex');
const PT_MAX_FRAMES = 60 * 60 * 1000 * 2, PT_MAX_REC = 10000;
const ptById = new Map();      // record id -> [trackId, uid]
for (const [tid, ents] of Object.entries(db.pt.tracks)) for (const [uid, e] of Object.entries(ents)) ptById.set(e.id, [tid, uid]);
function ptTokenFor(uid) { return uid + '.' + crypto.createHmac('sha256', db.meta.ptSecret).update('pt:' + uid).digest('hex').slice(0, 32); }
function ptUid(tok) {
  const s = String(tok || ''), i = s.lastIndexOf('.'); if (i < 1) return null;
  const uid = s.slice(0, i);
  const want = ptTokenFor(uid);
  if (s.length !== want.length || !crypto.timingSafeEqual(Buffer.from(s), Buffer.from(want))) return null;
  return userById(uid) ? uid : null;
}
const ptHash = s => crypto.createHash('sha256').update(String(s)).digest('hex');
function ptSorted(tid) {
  return Object.values(db.pt.tracks[tid] || {}).sort((a, b) => a.frames - b.frames || a.at - b.at);
}
function ptName(uid) { const u = userById(uid); return u ? u.name : 'Player'; }
function ptMine(list, uid, tokenHash) { return list.findIndex(e => (uid && e.uid === uid) || (!uid && tokenHash && e.tokenHash === tokenHash)); }
function ptRead(req, limit) {
  return new Promise((res, rej) => {
    let size = 0; const chunks = [];
    req.on('data', c => { size += c.length; if (size > limit) { rej(new Error('too large')); req.destroy(); } else chunks.push(c); });
    req.on('end', () => res(new URLSearchParams(Buffer.concat(chunks).toString('utf8'))));
    req.on('error', rej);
  });
}
const ptRate = new Map();
async function handlePolytrack(req, res, p, url) {
  const q = url.searchParams, ep = p.slice('/pt/v6/'.length);
  const uid = ptUid(q.get('mist'));
  if (req.method === 'POST') console.log('polytrack:', ep, uid ? 'player ' + ptName(uid) : (q.get('mist') ? 'bad Mist token' : 'no Mist token (signed out?)'));
  const json = (o, code) => { res.writeHead(code || 200, { 'Content-Type': 'application/json', 'Access-Control-Allow-Origin': '*', 'Cache-Control': 'no-store' }); res.end(JSON.stringify(o)); };
  if (req.method === 'OPTIONS') { res.writeHead(204, { 'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Methods': 'GET, POST', 'Access-Control-Allow-Headers': 'Content-Type' }); return res.end(); }
  const tid = q.get('trackId');
  const tidOk = t => typeof t === 'string' && /^[A-Za-z0-9_-]{1,128}$/.test(t);
  if (req.method === 'GET' && ep === 'leaderboard') {
    if (!tidOk(tid)) return json({ error: 'bad track' }, 400);
    const skip = Math.max(0, Math.min(1e6, parseInt(q.get('skip'), 10) || 0)), amount = Math.max(1, Math.min(100, parseInt(q.get('amount'), 10) || 20));
    const th = q.get('userTokenHash') || '', list = ptSorted(tid), me = ptMine(list, uid, th);
    return json({ total: list.length,
      entries: list.slice(skip, skip + amount).map(e => ({ id: e.id, userId: (uid && e.uid === uid) || (!uid && e.tokenHash === th) ? th : 'mist-' + ptHash(e.uid).slice(0, 16),
        nickname: ptName(e.uid), frames: e.frames, time: new Date(e.at).toISOString(), carStyle: e.carStyle || '', verifiedState: 1, countryCode: e.countryCode || null })),
      userEntry: me >= 0 ? { position: me + 1, frames: list[me].frames, id: list[me].id } : null });
  }
  if (req.method === 'GET' && ep === 'leaderboardUserEntry') {
    if (!tidOk(tid)) return json(null);
    const list = ptSorted(tid), me = ptMine(list, uid, q.get('userTokenHash') || '');
    return json(me >= 0 ? { position: me + 1, frames: list[me].frames, id: list[me].id } : null);
  }
  if (req.method === 'GET' && ep === 'recordings') {
    const ids = String(q.get('ids') || '').split(',').slice(0, 20).map(Number);
    return json(ids.map(id => { const r = ptById.get(id), e = r && db.pt.tracks[r[0]] && db.pt.tracks[r[0]][r[1]];
      return e && e.id === id ? { recording: e.recording, frames: e.frames, verifiedState: 1, carStyle: e.carStyle || '' } : null; }));
  }
  if (req.method === 'POST' && ep === 'leaderboard') {
    let f; try { f = await ptRead(req, 64 * 1024); } catch (e) { return json({ error: 'too large' }, 413); }
    if (!uid) return json(null);                       // not signed in to Mist: the game keeps the time locally only
    console.log('polytrack: record', ptName(uid), f.get('trackId'), f.get('frames'), 'frames,', (f.get('recording') || '').length, 'chars');
    const now = Date.now(), r = (ptRate.get(uid) || []).filter(t => t > now - 60e3);
    if (r.length >= 30) return json({ error: 'slow down' }, 429);
    r.push(now); ptRate.set(uid, r);
    const t = f.get('trackId'), frames = Number(f.get('frames')), rec = f.get('recording') || '', car = f.get('carStyle') || '', cc = f.get('countryCode');
    if (!tidOk(t) || !Number.isSafeInteger(frames) || frames < 100 || frames > PT_MAX_FRAMES || !rec || rec.length >= PT_MAX_REC || car.length > 1024) return json({ error: 'bad record' }, 400);
    const ents = db.pt.tracks[t] || (db.pt.tracks[t] = {});
    const before = ptSorted(t), prevIdx = before.findIndex(e => e.uid === uid), prev = prevIdx + 1, old = ents[uid];
    if (old && old.frames <= frames) return json({ uploadId: old.id, previousPosition: prev, newPosition: prev });
    if (old) ptById.delete(old.id);
    const id = ++db.pt.seq;
    ents[uid] = { id, uid, frames, at: now, recording: rec, carStyle: car, countryCode: cc && /^[A-Za-z]{2,3}$/.test(cc) ? cc : null, tokenHash: ptHash(f.get('userToken') || '') };
    ptById.set(id, [t, uid]); saveDbSoon();
    const newPos = ptSorted(t).findIndex(e => e.uid === uid) + 1;
    return json({ uploadId: id, previousPosition: prev, newPosition: newPos });
  }
  if (req.method === 'GET' && ep === 'user') {
    const th = ptHash(q.get('userToken') || ''), pr = db.pt.profiles[th];
    if (!pr) return json(null);
    return json({ nickname: uid ? ptName(uid).slice(0, 50) : pr.nickname, countryCode: pr.countryCode || null, carStyle: pr.carStyle || '', isVerifier: false });
  }
  if (req.method === 'POST' && ep === 'user') {
    let f; try { f = await ptRead(req, 16 * 1024); } catch (e) { return json({ error: 'too large' }, 413); }
    const th = ptHash(f.get('userToken') || ''), nick = String(f.get('nickname') || '').slice(0, 50), cc = f.get('countryCode');
    if (nick && f.get('userToken')) { db.pt.profiles[th] = { nickname: nick, countryCode: cc && /^[A-Za-z]{2,3}$/.test(cc) ? cc : null, carStyle: String(f.get('carStyle') || '').slice(0, 1024) }; saveDbSoon(); }
    res.writeHead(200, { 'Access-Control-Allow-Origin': '*' }); return res.end();
  }
  if (ep === 'verifyRecordings') { res.writeHead(403, { 'Access-Control-Allow-Origin': '*' }); return res.end(); }
  return json({ error: 'not found' }, 404);
}

const AVATARS = ["Slime", "Ghost", "Skull", "Heart", "Cat", "Mushroom", "Robot", "Alien", "Potion", "Star", "Ninja", "Sword", "Fox", "Frog", "Penguin", "Crown", "Fire", "Bomb", "Diamond", "Shield", "Controller", "Pumpkin", "Cactus"];
const COLORS = ['#c0392b','#e67e22','#f1c40f','#27ae60','#16a085','#2980b9','#3d5afe','#8e44ad','#d81b60','#6d4c41','#455a64','#1b1f24'];
const AVATARS_PLUS = ["Panda", "Bunny", "Duck", "Owl", "Octopus", "Shark", "Bee", "Ladybug", "Planet", "Moon", "Sun", "Lightning", "Snowman", "Tree", "Flower", "Trophy", "Rocket", "Astronaut", "Knight", "Wizard", "Dragon", "Donut", "IceCream"];   // supporter-only avatars
function lookOf(uid) {
  const l = db.looks[uid], sup = isSupporter(uid);
  const ok = l && l.avatar && (AVATARS.includes(l.avatar) || (sup && AVATARS_PLUS.includes(l.avatar)));
  const o = ok ? { k: l.avatar, c: l.color || COLORS[11] } : null;
  return sup ? Object.assign(o || {}, { s: 1 }) : o;
}
// Drop the old emoji icons (replaced by pixel art).
(function dropEmojiIcons() { try { for (const l of Object.values(db.looks)) if (l) { delete l.icon; delete l.px; } } catch (e) {} })();
// Map of name -> look for the users in a response, so every avatar can show the chosen icon.
function looksFor(uids) { const out = {}; for (const id of uids) { const u = userById(id), l = lookOf(id); if (u && l) out[u.name] = l; } return out; }
function cleanBio(t) {
  return String(t || '').replace(/\r/g, '').replace(/[\u0000-\u0009\u000B-\u001F\u007F]/g, '').replace(/\n{3,}/g, '\n\n').trim().slice(0, 200);
}
function friendView(me, uid) {
  const u = userById(uid); if (!u) return null;
  const pr = presenceOf(uid);
  return { name: u.name, state: pr.state, game: pr.game, lastSeen: pr.lastSeen,
    unread: unreadFrom(me, uid), recent: soc(uid).recent.slice(0, 5).map(r => r.game) };
}
/* ---------------- stats & achievements ---------------- */
db.stats = db.stats || {};       // uid -> { play, perGame:{name:sec}, msgs, days, streak, best, lastDay, saves }
db.ach = db.ach || {};           // uid -> { achievementId: unlockedAt }
db.achNew = db.achNew || {};     // uid -> [achievementId] not yet shown to the player
const H = 3600;
const ACHIEVEMENTS = [
  { id: 'welcome',       icon: '👋', name: 'Welcome to Mist',  desc: 'Create a Mist account.',                  stat: s => 1, goal: 1 , rank: 'common' },
  { id: 'play-10m',      icon: '🎮', name: 'First Steps',      desc: 'Play for 10 minutes.',                    stat: s => s.play, goal: 600, fmt: 'time' , rank: 'common' },
  { id: 'play-1h',       icon: '⏱️', name: 'Getting Comfy',    desc: 'Play for 1 hour in total.',               stat: s => s.play, goal: H, fmt: 'time' , rank: 'common' },
  { id: 'play-10h',      icon: '🔥', name: 'Dedicated',        desc: 'Play for 10 hours in total.',             stat: s => s.play, goal: 10 * H, fmt: 'time' , rank: 'rare' },
  { id: 'play-50h',      icon: '💎', name: 'No Life',          desc: 'Play for 50 hours in total.',             stat: s => s.play, goal: 50 * H, fmt: 'time' , rank: 'epic' },
  { id: 'play-100h',     icon: '👑', name: 'Mist Legend',      desc: 'Play for 100 hours in total.',            stat: s => s.play, goal: 100 * H, fmt: 'time' , rank: 'legendary' },
  { id: 'one-game-2h',   icon: '🏃', name: 'Marathon',         desc: 'Spend 2 hours in a single game.',         stat: s => maxGame(s), goal: 2 * H, fmt: 'time' , rank: 'rare' },
  { id: 'one-game-10h',  icon: '🎯', name: 'Obsessed',         desc: 'Spend 10 hours in a single game.',        stat: s => maxGame(s), goal: 10 * H, fmt: 'time' , rank: 'epic' },
  { id: 'games-5',       icon: '🧭', name: 'Explorer',         desc: 'Play 5 different games.',                 stat: s => Object.keys(s.perGame).length, goal: 5 , rank: 'common' },
  { id: 'games-15',      icon: '🗺️', name: 'Game Hopper',      desc: 'Play 15 different games.',                stat: s => Object.keys(s.perGame).length, goal: 15 , rank: 'rare' },
  { id: 'games-40',      icon: '📚', name: 'Connoisseur',      desc: 'Play 40 different games.',                stat: s => Object.keys(s.perGame).length, goal: 40 , rank: 'epic' },
  { id: 'friends-1',     icon: '🤝', name: 'First Friend',     desc: 'Make your first friend.',                 stat: (s, u) => friendCount(u), goal: 1 , rank: 'common' },
  { id: 'friends-5',     icon: '👥', name: 'Squad Up',         desc: 'Have 5 friends.',                         stat: (s, u) => friendCount(u), goal: 5 , rank: 'rare' },
  { id: 'friends-15',    icon: '🌟', name: 'Popular',          desc: 'Have 15 friends.',                        stat: (s, u) => friendCount(u), goal: 15 , rank: 'epic' },
  { id: 'msg-1',         icon: '💬', name: 'Hello!',           desc: 'Send your first chat message.',           stat: s => s.msgs, goal: 1 , rank: 'common' },
  { id: 'msg-100',       icon: '🗣️', name: 'Chatterbox',       desc: 'Send 100 chat messages.',                 stat: s => s.msgs, goal: 100 , rank: 'rare' },
  { id: 'streak-3',      icon: '📅', name: 'Regular',          desc: 'Open Mist 3 days in a row.',              stat: s => s.best, goal: 3 , rank: 'common' },
  { id: 'streak-7',      icon: '🗓️', name: 'Weekly Warrior',   desc: 'Open Mist 7 days in a row.',              stat: s => s.best, goal: 7 , rank: 'rare' },
  { id: 'days-30',       icon: '🏅', name: 'Veteran',          desc: 'Open Mist on 30 different days.',         stat: s => s.days, goal: 30 , rank: 'epic' },
  { id: 'cloud-1',       icon: '☁️', name: 'Cloud Saver',      desc: 'Back up your worlds to the cloud.',       stat: s => s.saves, goal: 1 , rank: 'common' },
];
const ACH_BY_ID = Object.fromEntries(ACHIEVEMENTS.map(a => [a.id, a]));
const maxGame = s => Object.values(s.perGame).reduce((m, v) => Math.max(m, v), 0);
const stats = uid => db.stats[uid] || (db.stats[uid] = { play: 0, perGame: {}, msgs: 0, days: 0, streak: 0, best: 0, lastDay: '', saves: 0 });
const dayKey = t => new Date(t).toISOString().slice(0, 10);
function checkAch(uid) {
  const st = stats(uid), got = db.ach[uid] || (db.ach[uid] = {}), now = Date.now(), fresh = [];
  for (const a of ACHIEVEMENTS) if (!got[a.id] && a.stat(st, uid) >= a.goal) { got[a.id] = now; fresh.push(a.id); }
  if (fresh.length) { (db.achNew[uid] = db.achNew[uid] || []).push(...fresh); saveDb(); }
  return fresh;
}
/* Per-game achievements: ten playtime achievements for every game. */
db.gameAch = db.gameAch || {};   // uid -> { gameName: { tierId: unlockedAt } }
const M = 60;
const GAME_TIERS = [
  { id: 'm5',   icon: '🌱', name: 'First Look',       goal: 5 * M,   label: '5 minutes' , rank: 'common' },
  { id: 'm15',  icon: '🎈', name: 'Warming Up',       goal: 15 * M,  label: '15 minutes' , rank: 'common' },
  { id: 'm30',  icon: '🎯', name: 'Getting the Hang', goal: 30 * M,  label: '30 minutes' , rank: 'common' },
  { id: 'h1',   icon: '🪝', name: 'Hooked',           goal: H,       label: '1 hour' , rank: 'rare' },
  { id: 'h2',   icon: '🎮', name: 'Regular',          goal: 2 * H,   label: '2 hours' , rank: 'rare' },
  { id: 'h5',   icon: '💪', name: 'Dedicated',        goal: 5 * H,   label: '5 hours' , rank: 'epic' },
  { id: 'h10',  icon: '🛡️', name: 'Veteran',          goal: 10 * H,  label: '10 hours' , rank: 'legendary' },
];
// Convert badges from the earlier 4-badge version (bronze/silver/gold/platinum): keep the dates
// where a matching achievement exists, then fill in the rest from playtime.
(function migrateOldBadges() {
  try {
  const map = { bronze: ['m5'], silver: ['h1'], gold: ['h5'], platinum: [] };
  let changed = 0;
  for (const games of Object.values(db.gameAch)) for (const tiers of Object.values(games)) {
    for (const [old, news] of Object.entries(map)) if (tiers[old]) {
      for (const n of news) if (!tiers[n]) tiers[n] = tiers[old];
      delete tiers[old]; changed++;
    }
  }
  // The 25h/50h/100h per-game tiers were removed: drop them so counts and XP match what's shown.
  for (const games of Object.values(db.gameAch)) for (const tiers of Object.values(games)) for (const id of ['h25', 'h50', 'h100']) if (tiers[id]) { delete tiers[id]; changed++; }
  if (changed) { console.log(`Updated ${changed} old game badge(s) to the current 7-per-game set.`); saveDbSoon(); }
  } catch (e) { console.error("Startup cleanup skipped:", e.message); }
})();
const TIER_BY_ID = Object.fromEntries(GAME_TIERS.map(t => [t.id, t]));
function checkGameAch(uid, game, notify = true) {
  const sec = stats(uid).perGame[game] || 0, all = db.gameAch[uid] || (db.gameAch[uid] = {}), got = all[game] || (all[game] = {});
  const fresh = [];
  for (const t of GAME_TIERS) if (!got[t.id] && sec >= t.goal) { got[t.id] = Date.now(); fresh.push('g:' + t.id + ':' + game); }
  if (fresh.length) { if (notify) (db.achNew[uid] = db.achNew[uid] || []).push(...fresh); saveDb(); }
  return fresh;
}
function takeNewAch(uid) {
  const ids = db.achNew[uid]; if (!ids || !ids.length) return [];
  delete db.achNew[uid]; saveDbSoon();
  return ids.map(id => {
    if (id.startsWith('x:')) {
      const [, aid, ...rest] = id.split(':'), game = rest.join(':'), a = achDefs(game).find(x => x.id === aid);
      return a && { id, icon: a.icon, name: game + ': ' + a.name, desc: a.desc, game, rank: a.rank, xp: RANK_XP[a.rank] };
    }
    if (id.startsWith('g:')) {
      const [, tier, ...rest] = id.split(':'), game = rest.join(':'), t = TIER_BY_ID[tier];
      return t && { id, icon: t.icon, name: game + ': ' + t.name, desc: 'Play ' + game + ' for ' + t.label + '.', game, rank: t.rank, xp: RANK_XP[t.rank] };
    }
    if (id === 'supporter') return { id, icon: SUPPORTER_ACH.icon, name: SUPPORTER_ACH.name, desc: SUPPORTER_ACH.desc, rank: 'supporter', xp: SUPPORTER_XP };
    const a = ACH_BY_ID[id]; return a && { id: a.id, icon: a.icon, name: a.name, desc: a.desc, rank: a.rank, xp: RANK_XP[a.rank] };
  }).filter(Boolean);
}
/* ---------------- game hooks ----------------
 * Mist reads progress from a few games while they run (see launcher/hooks.js) and reports numbers
 * here. Each stat only ever goes up. These achievements sit alongside each game's 10 playtime ones. */
db.gstats = db.gstats || {};     // uid -> { gameName: { statKey: number } }
db.hookAch = db.hookAch || {};   // uid -> { gameName: { achId: unlockedAt } }
const fnafNights = (n, extra) => {
  const list = [];
  for (let i = 1; i <= n; i++) list.push({ id: 'night' + i, icon: i === 5 ? '🌅' : '🌙', name: 'Night ' + i, desc: 'Survive night ' + i + '.', stat: 'night' + i, goal: 1,
    rank: i === n ? 'legendary' : i === n - 1 ? 'epic' : i <= 2 ? 'common' : 'rare' });
  return list.concat(extra || []);
};
const HOOK_RANKS = {   // anything not listed is common
  'Eaglercraft': { diamonds: 'rare', nether: 'rare', blaze: 'rare', enchant: 'rare', ghast: 'epic', brew: 'epic', sniper: 'epic', end: 'epic', dragon: 'legendary' },
  'YoHoHo.io': { sailor: 'rare', win: 'rare', best5: 'rare', win10: 'epic', kills100: 'epic' },
  'Polytrack': { track5: 'rare', builder: 'rare', track10: 'epic' },
  'Bloons TD 5': { medal10: 'rare', xp25k: 'rare', mission: 'rare', challenge: 'rare', medal25: 'epic', xp100k: 'legendary' },
  'Cookie Clicker': { click1000: 'rare', bake1m: 'rare', bld100: 'rare', bake1b: 'epic', bld500: 'epic', cps1m: 'epic', golden50: 'epic', ach50: 'epic', ascend: 'epic', bake1t: 'legendary' },
  'Slope': { s100: 'rare', s200: 'epic', s400: 'legendary' },
};
/* (The visit-based basics - days played / launches - were removed; every game's extra achievements are game-specific.) */
const GENERIC_ACH = [];
const HOOK_ACH = {
  'Eaglercraft': [
    { id: 'wood', icon: '🪵', name: 'Getting Wood', desc: 'Punch a tree until a block of wood pops out.', stat: 'mineWood', goal: 1 },
    { id: 'mine', icon: '⛏️', name: 'Time to Mine!', desc: 'Make a pickaxe (1.12: mine stone).', stat: 'buildPickaxe', goal: 1 },
    { id: 'upgrade', icon: '🪨', name: 'Getting an Upgrade', desc: 'Make a better pickaxe.', stat: 'buildBetterPickaxe', goal: 1 },
    { id: 'iron', icon: '🔩', name: 'Acquire Hardware', desc: 'Smelt an iron ingot.', stat: 'acquireIron', goal: 1 },
    { id: 'hunter', icon: '🗡️', name: 'Monster Hunter', desc: 'Kill a hostile monster.', stat: 'killEnemy', goal: 1 },
    { id: 'breed', icon: '🐄', name: 'Repopulation', desc: 'Breed two animals.', stat: 'breedCow', goal: 1 },
    { id: 'diamonds', icon: '💎', name: 'DIAMONDS!', desc: 'Find diamonds.', stat: 'diamonds', goal: 1 },
    { id: 'nether', icon: '🔥', name: 'We Need to Go Deeper', desc: 'Enter the Nether.', stat: 'portal', goal: 1 },
    { id: 'ghast', icon: '👻', name: 'Return to Sender', desc: 'Kill a ghast with its own fireball.', stat: 'ghast', goal: 1 },
    { id: 'blaze', icon: '🔥', name: 'Into Fire', desc: 'Get a blaze rod.', stat: 'blazeRod', goal: 1 },
    { id: 'brew', icon: '🧪', name: 'Local Brewery', desc: 'Brew a potion.', stat: 'potion', goal: 1 },
    { id: 'enchant', icon: '📖', name: 'Enchanter', desc: 'Enchant an item.', stat: 'enchantments', goal: 1 },
    { id: 'sniper', icon: '🏹', name: 'Sniper Duel', desc: 'Kill a skeleton with an arrow from far away.', stat: 'snipeSkeleton', goal: 1 },
    { id: 'end', icon: '🌌', name: 'The End?', desc: 'Enter the End.', stat: 'theEnd', goal: 1 },
    { id: 'dragon', icon: '🐉', name: 'The End.', desc: 'Defeat the Ender Dragon.', stat: 'theEnd2', goal: 1 },
  ],
  'YoHoHo.io': [
    { id: 'sail', icon: '⛵', name: 'Set Sail', desc: 'Start your first game.', stat: 'gamesStarted', goal: 1 },
    { id: 'sailor', icon: '🧭', name: 'Seasoned Sailor', desc: 'Start 25 games.', stat: 'gamesStarted', goal: 25 },
    { id: 'win', icon: '🏴‍☠️', name: 'Captain', desc: 'Win a game.', stat: 'totalWins', goal: 1 },
    { id: 'win10', icon: '👑', name: 'Pirate King', desc: 'Win 10 games.', stat: 'totalWins', goal: 10 },
    { id: 'kills10', icon: '⚔️', name: 'Swashbuckler', desc: 'Get 10 kills in total.', stat: 'totalKills', goal: 10 },
    { id: 'kills100', icon: '☠️', name: 'Terror of the Seas', desc: 'Get 100 kills in total.', stat: 'totalKills', goal: 100 },
    { id: 'best5', icon: '💥', name: 'Rampage', desc: 'Get 5 kills in one game.', stat: 'bestKills', goal: 5 },
  ],
  'Polytrack': [
    { id: 'tutorial', icon: '🚦', name: 'Learner’s Permit', desc: 'Finish the tutorial.', stat: 'tutorial', goal: 1 },
    { id: 'track1', icon: '🏁', name: 'Finish Line', desc: 'Set a record on a track.', stat: 'records', goal: 1 },
    { id: 'track5', icon: '🛣️', name: 'Road Trip', desc: 'Set records on 5 tracks.', stat: 'records', goal: 5 },
    { id: 'track10', icon: '🏎️', name: 'Track Star', desc: 'Set records on 10 tracks.', stat: 'records', goal: 10 },
    { id: 'builder', icon: '🏗️', name: 'Track Builder', desc: 'Save a track you built.', stat: 'customTracks', goal: 1 },
  ],
  'Bloons TD 5': [
    { id: 'medal1', icon: '🥇', name: 'First Medal', desc: 'Earn a medal on any track.', stat: 'medals', goal: 1 },
    { id: 'medal10', icon: '🎖️', name: 'Medal Collector', desc: 'Earn medals on 10 tracks.', stat: 'medals', goal: 10 },
    { id: 'medal25', icon: '🏅', name: 'Decorated Monkey', desc: 'Earn medals on 25 tracks.', stat: 'medals', goal: 25 },
    { id: 'xp1k', icon: '📈', name: 'Rising Rank', desc: 'Earn 1,000 XP.', stat: 'xp', goal: 1000 },
    { id: 'xp25k', icon: '🎯', name: 'Seasoned Strategist', desc: 'Earn 25,000 XP.', stat: 'xp', goal: 25000 },
    { id: 'xp100k', icon: '🐵', name: 'Monkey Master', desc: 'Earn 100,000 XP.', stat: 'xp', goal: 100000 },
    { id: 'towers5', icon: '🗼', name: 'Varied Arsenal', desc: 'Use 5 different towers.', stat: 'towers', goal: 5 },
    { id: 'mission', icon: '🕵️', name: 'Special Agent', desc: 'Complete a special mission.', stat: 'missions', goal: 1 },
    { id: 'challenge', icon: '🧩', name: 'Challenger', desc: 'Complete a daily challenge.', stat: 'challenges', goal: 1 },
  ],
  'Cookie Clicker': [
    { id: 'click100', icon: '👆', name: 'Clicktastic', desc: 'Click the big cookie 100 times.', stat: 'clicks', goal: 100 },
    { id: 'click1000', icon: '🖱️', name: 'Clickathon', desc: 'Click the big cookie 1,000 times.', stat: 'clicks', goal: 1000 },
    { id: 'bake1k', icon: '🍪', name: 'Wake and Bake', desc: 'Bake 1,000 cookies in total.', stat: 'baked', goal: 1e3 },
    { id: 'bake1m', icon: '🥠', name: 'Millionaire Baker', desc: 'Bake 1 million cookies in total.', stat: 'baked', goal: 1e6 },
    { id: 'bake1b', icon: '🧁', name: 'Billionaire Baker', desc: 'Bake 1 billion cookies in total.', stat: 'baked', goal: 1e9 },
    { id: 'bake1t', icon: '🎂', name: 'Cookie Tycoon', desc: 'Bake 1 trillion cookies in total.', stat: 'baked', goal: 1e12 },
    { id: 'bld10', icon: '🏠', name: 'Small Business', desc: 'Own 10 buildings.', stat: 'buildings', goal: 10 },
    { id: 'bld100', icon: '🏭', name: 'Cookie Factory', desc: 'Own 100 buildings.', stat: 'buildings', goal: 100 },
    { id: 'bld500', icon: '🌆', name: 'Cookie Empire', desc: 'Own 500 buildings.', stat: 'buildings', goal: 500 },
    { id: 'cps100', icon: '💨', name: 'Steady Stream', desc: 'Make 100 cookies per second.', stat: 'cps', goal: 100 },
    { id: 'cps1m', icon: '🌪️', name: 'Cookie Torrent', desc: 'Make 1 million cookies per second.', stat: 'cps', goal: 1e6 },
    { id: 'golden1', icon: '✨', name: 'Lucky Find', desc: 'Click a golden cookie.', stat: 'golden', goal: 1 },
    { id: 'golden50', icon: '🌟', name: 'Golden Touch', desc: 'Click 50 golden cookies.', stat: 'golden', goal: 50 },
    { id: 'ach50', icon: '🏆', name: 'Overachiever', desc: 'Unlock 50 of Cookie Clicker’s own achievements.', stat: 'achievements', goal: 50 },
    { id: 'ascend', icon: '👼', name: 'Ascended', desc: 'Ascend for the first time.', stat: 'ascensions', goal: 1 },
  ],
  'Slope': [
    { id: 's25', icon: '🟢', name: 'Downhill', desc: 'Reach a best score of 25.', stat: 'best', goal: 25 },
    { id: 's50', icon: '🔵', name: 'Gaining Speed', desc: 'Reach a best score of 50.', stat: 'best', goal: 50 },
    { id: 's100', icon: '🟣', name: 'Centurion', desc: 'Reach a best score of 100.', stat: 'best', goal: 100 },
    { id: 's200', icon: '🔴', name: 'Neon Rider', desc: 'Reach a best score of 200.', stat: 'best', goal: 200 },
    { id: 's400', icon: '⚫', name: 'Slope Master', desc: 'Reach a best score of 400.', stat: 'best', goal: 400 },
  ],
  "Five Nights at Freddy's": fnafNights(6),
  "Five Nights at Freddy's 2": fnafNights(6),
  "Five Nights at Freddy's 3": fnafNights(6),
  "Five Nights at Freddy's 4": fnafNights(6),
  'FNAF: Sister Location': fnafNights(5),
  'Learn to Fly 3': [
    { id: 'alt1k', icon: '🐧', name: 'Liftoff', desc: 'Reach an altitude of 1,000 m.', stat: 'altitude', goal: 1000, rank: 'common' },
    { id: 'alt10k', icon: '☁️', name: 'Above the Clouds', desc: 'Reach an altitude of 10,000 m.', stat: 'altitude', goal: 10000, rank: 'rare' },
    { id: 'alt100k', icon: '🌙', name: 'Moon Bound', desc: 'Reach an altitude of 100,000 m.', stat: 'altitude', goal: 100000, rank: 'epic' },
    { id: 'days25', icon: '📅', name: 'Persistent Penguin', desc: 'Play 25 days in total.', stat: 'days', goal: 25, rank: 'common' },
    { id: 'medal10', icon: '🏅', name: 'Medal Collector', desc: 'Earn 10 of the game’s medals.', stat: 'medals', goal: 10, rank: 'rare' },
    { id: 'finish', icon: '👑', name: 'Penguins CAN Fly', desc: 'Finish a game.', stat: 'finished', goal: 1, rank: 'legendary' },
  ],
  /* ---- batch 2 (Flash) ---- */
  'Papa\'s Pizzeria': [
    { id: 'rank5', icon: '🍕', name: 'Slice of Life', desc: 'Reach rank 5 in Papa’s Pizzeria.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Dough Master', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '👑', name: 'Pizza Legend', desc: 'Reach the top rank (30).', stat: 'rank', goal: 30, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving pizzas.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
  ],
  'Papa\'s Burgeria': [
    { id: 'rank5', icon: '🍔', name: 'Flipping Out', desc: 'Reach rank 5 in Papa’s Burgeria.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Grill Master', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Burger Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Burger Baron', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving burgers.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Papa\'s Taco Mia!': [
    { id: 'rank5', icon: '🌮', name: 'Taco Tuesday', desc: 'Reach rank 5 in Papa’s Taco Mia!.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Salsa Supreme', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Taco Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Taco Titan', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving tacos.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Papa\'s Freezeria': [
    { id: 'rank5', icon: '🍨', name: 'Brain Freeze', desc: 'Reach rank 5 in Papa’s Freezeria.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Blend Master', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Sundae Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Sundae Supreme', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving sundaes.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Papa\'s Pancakeria': [
    { id: 'rank5', icon: '🥞', name: 'Short Stack', desc: 'Reach rank 5 in Papa’s Pancakeria.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Flapjack Pro', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Pancake Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Pancake Royalty', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving pancakes.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Papa\'s Wingeria': [
    { id: 'rank5', icon: '🍗', name: 'Winging It', desc: 'Reach rank 5 in Papa’s Wingeria.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Sauce Boss', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Wing Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Wing Commander', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving wings.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Papa\'s Hot Doggeria': [
    { id: 'rank5', icon: '🌭', name: 'Top Dog Rookie', desc: 'Reach rank 5 in Papa’s Hot Doggeria.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Ballpark Pro', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Hot Dog Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Top Dog', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving hot dogs.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Papa\'s Cupcakeria': [
    { id: 'rank5', icon: '🧁', name: 'Sprinkle Starter', desc: 'Reach rank 5 in Papa’s Cupcakeria.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Frosting Pro', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Cupcake Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Cupcake Queen', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving cupcakes.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Papa\'s Pastaria': [
    { id: 'rank5', icon: '🍝', name: 'Al Dente', desc: 'Reach rank 5 in Papa’s Pastaria.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Sauce Master', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Pasta Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Pasta Maestro', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving pasta dishes.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Papa\'s Donuteria': [
    { id: 'rank5', icon: '🍩', name: 'Glazed Over', desc: 'Reach rank 5 in Papa’s Donuteria.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Fry Master', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Donut Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Donut Royalty', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving donuts.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Papa\'s Cheeseria': [
    { id: 'rank5', icon: '🧀', name: 'Melted', desc: 'Reach rank 5 in Papa’s Cheeseria.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Cheese Whiz', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Cheese Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Big Cheese', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving grilled cheese.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Papa\'s Bakeria': [
    { id: 'rank5', icon: '🥧', name: 'Easy as Pie', desc: 'Reach rank 5 in Papa’s Bakeria.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Crust Master', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Pie Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Pie Perfection', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving pies.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Papa\'s Sushiria': [
    { id: 'rank5', icon: '🍣', name: 'Rolling Along', desc: 'Reach rank 5 in Papa’s Sushiria.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Rice Master', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Sushi Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Sushi Sensei', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving sushi rolls.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Papa\'s Scooperia': [
    { id: 'rank5', icon: '🍪', name: 'Scoop Starter', desc: 'Reach rank 5 in Papa’s Scooperia.', stat: 'rank', goal: 5, rank: 'common' },
    { id: 'rank15', icon: '⭐', name: 'Scoop Pro', desc: 'Reach rank 15.', stat: 'rank', goal: 15, rank: 'rare' },
    { id: 'rank30', icon: '🏅', name: 'Cookie Expert', desc: 'Reach rank 30.', stat: 'rank', goal: 30, rank: 'epic' },
    { id: 'rank60', icon: '👑', name: 'Scooperia Legend', desc: 'Reach rank 60.', stat: 'rank', goal: 60, rank: 'legendary' },
    { id: 'day10', icon: '📅', name: 'Open for Business', desc: 'Make it to day 10.', stat: 'day', goal: 10, rank: 'common' },
    { id: 'day50', icon: '🗓️', name: 'Regular Customers', desc: 'Make it to day 50 serving cookie sundaes.', stat: 'day', goal: 50, rank: 'rare' },
    { id: 'day100', icon: '🏪', name: 'Local Legend', desc: 'Make it to day 100.', stat: 'day', goal: 100, rank: 'epic' },
    { id: 'badge10', icon: '🎖️', name: 'Badge Collector', desc: 'Earn 10 of the game’s badges.', stat: 'badges', goal: 10, rank: 'rare' },
    { id: 'badge50', icon: '🏆', name: 'Decorated Chef', desc: 'Earn 50 of the game’s badges.', stat: 'badges', goal: 50, rank: 'epic' },
  ],
  'Duck Life': [
    { id: 'lv200', icon: '🐣', name: 'Fledgling', desc: 'Get every skill (run, swim, fly) to level 200.', stat: 'low', goal: 200, rank: 'common' },
    { id: 'lv800', icon: '🦆', name: 'Athletic Duck', desc: 'Get every skill to level 800.', stat: 'low', goal: 800, rank: 'rare' },
    { id: 'lv1500', icon: '🏆', name: 'Champion Duck', desc: 'Get every skill to level 1500.', stat: 'low', goal: 1500, rank: 'epic' },
    { id: 'one1000', icon: '💪', name: 'Specialist', desc: 'Get one skill to level 1000.', stat: 'top', goal: 1000, rank: 'common' },
    { id: 'money500', icon: '🪙', name: 'Seed Money', desc: 'Have 500 coins.', stat: 'money', goal: 500, rank: 'common' },
  ],
  'Duck Life 2': [
    { id: 'race3', icon: '🏁', name: 'Off the Mark', desc: 'Win 3 races.', stat: 'race', goal: 3, rank: 'common' },
    { id: 'race8', icon: '🥈', name: 'Contender', desc: 'Win 8 races.', stat: 'race', goal: 8, rank: 'rare' },
    { id: 'race14', icon: '🏆', name: 'World Champion', desc: 'Win every race.', stat: 'race', goal: 14, rank: 'legendary' },
    { id: 'lv500', icon: '🦆', name: 'Well Trained', desc: 'Get run, swim and fly to level 500.', stat: 'low', goal: 500, rank: 'rare' },
    { id: 'one1000', icon: '💪', name: 'Specialist', desc: 'Get one skill to level 1000.', stat: 'top', goal: 1000, rank: 'common' },
    { id: 'money1k', icon: '🪙', name: 'Nest Egg', desc: 'Have 1,000 coins.', stat: 'money', goal: 1000, rank: 'common' },
  ],
  'Duck Life 3: Evolution': [
    { id: 'race3', icon: '🏁', name: 'First Steps', desc: 'Win 3 races.', stat: 'race', goal: 3, rank: 'common' },
    { id: 'race10', icon: '🧬', name: 'Evolving', desc: 'Win 10 races.', stat: 'race', goal: 10, rank: 'rare' },
    { id: 'race19', icon: '🏆', name: 'Ultimate Duck', desc: 'Win every race.', stat: 'race', goal: 19, rank: 'legendary' },
    { id: 'lv500', icon: '🦆', name: 'All-Rounder', desc: 'Get run, swim, fly and climb to level 500.', stat: 'low', goal: 500, rank: 'rare' },
    { id: 'lv1500', icon: '💎', name: 'Peak Performance', desc: 'Get every skill to level 1500.', stat: 'low', goal: 1500, rank: 'epic' },
    { id: 'money1k', icon: '🪙', name: 'Nest Egg', desc: 'Have 1,000 coins.', stat: 'money', goal: 1000, rank: 'common' },
  ],
  'Duck Life 4': [
    { id: 'r1', icon: '🏁', name: 'Hatched a Win', desc: 'Win your first race.', stat: 'races', goal: 1, rank: 'common' },
    { id: 'r9', icon: '🥈', name: 'Halfway There', desc: 'Win 9 races.', stat: 'races', goal: 9, rank: 'rare' },
    { id: 'r18', icon: '🏆', name: 'Race Master', desc: 'Win all 18 races.', stat: 'races', goal: 18, rank: 'epic' },
    { id: 't1', icon: '🎪', name: 'Tournament Winner', desc: 'Win a tournament.', stat: 'tournaments', goal: 1, rank: 'rare' },
    { id: 't5', icon: '👑', name: 'Grand Champion', desc: 'Win all 5 tournaments.', stat: 'tournaments', goal: 5, rank: 'legendary' },
  ],
  'Duck Life 5: Treasure Hunt': [
    { id: 'c1k', icon: '🪙', name: 'Treasure Finder', desc: 'Have 1,000 coins.', stat: 'coins', goal: 1000, rank: 'common' },
    { id: 'c10k', icon: '💰', name: 'Treasure Hoarder', desc: 'Have 10,000 coins.', stat: 'coins', goal: 10000, rank: 'rare' },
    { id: 'd1k', icon: '🏃', name: 'Long Run', desc: 'Reach a best distance of 1,000.', stat: 'best', goal: 1000, rank: 'common' },
    { id: 'd5k', icon: '🚀', name: 'Marathon Duck', desc: 'Reach a best distance of 5,000.', stat: 'best', goal: 5000, rank: 'epic' },
    { id: 'pet5', icon: '🐾', name: 'Pet Trainer', desc: 'Get your pet to level 5.', stat: 'pet', goal: 5, rank: 'rare' },
    { id: 'story', icon: '🗺️', name: 'Treasure Found', desc: 'Finish the story.', stat: 'story', goal: 1, rank: 'legendary' },
  ],
  'Fireboy and Watergirl: Forest Temple': [
    { id: 'l1', icon: '🔥', name: 'Into the Temple', desc: 'Finish your first level.', stat: 'levels', goal: 1, rank: 'common' },
    { id: 'l10', icon: '💧', name: 'Teamwork', desc: 'Finish 10 levels.', stat: 'levels', goal: 10, rank: 'common' },
    { id: 'l20', icon: '🌿', name: 'Deep in the Forest', desc: 'Finish 20 levels.', stat: 'levels', goal: 20, rank: 'rare' },
    { id: 'l32', icon: '🏛️', name: 'Temple Conquered', desc: 'Finish all 32 levels.', stat: 'levels', goal: 32, rank: 'epic' },
    { id: 'p5', icon: '💎', name: 'Flawless', desc: 'Get the top grade on 5 levels.', stat: 'perfect', goal: 5, rank: 'rare' },
    { id: 'p32', icon: '👑', name: 'Perfect Temple', desc: 'Get the top grade on every level.', stat: 'perfect', goal: 32, rank: 'legendary' },
  ],
  'Bloons TD 2': [
    { id: 'bronze', icon: '🥉', name: 'Bronze Defender', desc: 'Earn the bronze medal.', stat: 'bronze', goal: 1, rank: 'common' },
    { id: 'silver', icon: '🥈', name: 'Silver Defender', desc: 'Earn the silver medal.', stat: 'silver', goal: 1, rank: 'rare' },
    { id: 'gold', icon: '🥇', name: 'Gold Defender', desc: 'Earn the gold medal.', stat: 'gold', goal: 1, rank: 'epic' },
  ],
  /* ---- batch 1 ---- */
  'OvO': [
    { id: 'l5', icon: '🟦', name: 'Warming Up', desc: 'Reach level 5.', stat: 'level', goal: 5, rank: 'common' },
    { id: 'l15', icon: '🏃', name: 'Parkour Pro', desc: 'Reach level 15.', stat: 'level', goal: 15, rank: 'common' },
    { id: 'l30', icon: '⚡', name: 'Speedy', desc: 'Reach level 30.', stat: 'level', goal: 30, rank: 'rare' },
    { id: 'l45', icon: '🔥', name: 'Unstoppable', desc: 'Reach level 45.', stat: 'level', goal: 45, rank: 'epic' },
    { id: 'c1', icon: '🪙', name: 'Shiny', desc: 'Collect a hidden coin.', stat: 'coins', goal: 1, rank: 'common' },
    { id: 'c5', icon: '💰', name: 'Coin Hunter', desc: 'Collect 5 hidden coins.', stat: 'coins', goal: 5, rank: 'rare' },
    { id: 'c40', icon: '🤑', name: 'Coin God', desc: 'Collect 40 hidden coins.', stat: 'coins', goal: 40, rank: 'legendary' },
    { id: 'g1', icon: '🥇', name: 'Gold Time', desc: 'Earn a gold medal.', stat: 'gold', goal: 1, rank: 'rare' },
    { id: 'g10', icon: '🏅', name: 'Golden Runner', desc: 'Earn 10 gold medals.', stat: 'gold', goal: 10, rank: 'epic' },
  ],
  'Drift Boss': [
    { id: 's100', icon: '🚗', name: 'Drifter', desc: 'Score 100 points.', stat: 'score', goal: 100, rank: 'common' },
    { id: 's500', icon: '💨', name: 'Smooth Operator', desc: 'Score 500 points.', stat: 'score', goal: 500, rank: 'rare' },
    { id: 's1000', icon: '🔥', name: 'Drift King', desc: 'Score 1,000 points.', stat: 'score', goal: 1000, rank: 'epic' },
    { id: 's2500', icon: '👑', name: 'Drift Boss', desc: 'Score 2,500 points.', stat: 'score', goal: 2500, rank: 'legendary' },
    { id: 'c500', icon: '🪙', name: 'Coin Collector', desc: 'Collect 500 coins.', stat: 'coins', goal: 500, rank: 'common' },
    { id: 'car3', icon: '🏎️', name: 'Garage', desc: 'Own 3 cars.', stat: 'cars', goal: 3, rank: 'rare' },
    { id: 'car6', icon: '🏁', name: 'Car Collector', desc: 'Own 6 cars.', stat: 'cars', goal: 6, rank: 'epic' },
  ],
  'Temple Run 2': [
    { id: 'g10', icon: '🏃', name: 'Runner', desc: 'Play 10 runs.', stat: 'games', goal: 10, rank: 'common' },
    { id: 'g100', icon: '👟', name: 'Marathoner', desc: 'Play 100 runs.', stat: 'games', goal: 100, rank: 'rare' },
    { id: 's100k', icon: '📈', name: 'Treasure Seeker', desc: 'Score 100,000 in one run.', stat: 'score', goal: 1e5, rank: 'common' },
    { id: 's1m', icon: '💎', name: 'Millionaire Explorer', desc: 'Score 1,000,000 in one run.', stat: 'score', goal: 1e6, rank: 'epic' },
    { id: 'r2k', icon: '🛤️', name: 'Long Way', desc: 'Run 2,000 m in one run.', stat: 'run', goal: 2000, rank: 'rare' },
    { id: 'r5k', icon: '🌋', name: 'Escape Artist', desc: 'Run 5,000 m in one run.', stat: 'run', goal: 5000, rank: 'legendary' },
    { id: 'd50k', icon: '🗺️', name: 'World Traveller', desc: 'Run 50,000 m in total.', stat: 'distance', goal: 5e4, rank: 'rare' },
    { id: 'c10k', icon: '🪙', name: 'Gold Hoard', desc: 'Collect 10,000 coins in total.', stat: 'coins', goal: 1e4, rank: 'epic' },
  ],
  'Vex 5': [
    { id: 'l1', icon: '🟢', name: 'First Act', desc: 'Finish your first level.', stat: 'levels', goal: 1, rank: 'common' },
    { id: 'l5', icon: '🧗', name: 'Halfway Vexed', desc: 'Finish 5 levels.', stat: 'levels', goal: 5, rank: 'rare' },
    { id: 'l11', icon: '🏆', name: 'Vex Champion', desc: 'Finish every level.', stat: 'levels', goal: 11, rank: 'epic' },
    { id: 'a5', icon: '⭐', name: 'Achiever', desc: 'Unlock 5 of Vex 5’s own achievements.', stat: 'achievements', goal: 5, rank: 'common' },
    { id: 'a20', icon: '🌟', name: 'Star Collector', desc: 'Unlock 20 of Vex 5’s own achievements.', stat: 'achievements', goal: 20, rank: 'epic' },
    { id: 'a39', icon: '👑', name: 'Perfectionist', desc: 'Unlock all 39 of Vex 5’s own achievements.', stat: 'achievements', goal: 39, rank: 'legendary' },
    { id: 'd100', icon: '💀', name: 'Persistent', desc: 'Die 100 times.', stat: 'deaths', goal: 100, rank: 'common' },
  ],
  'Idle Breakout': [
    { id: 'l10', icon: '🧱', name: 'Brick Breaker', desc: 'Reach level 10.', stat: 'level', goal: 10, rank: 'common' },
    { id: 'l50', icon: '🔨', name: 'Demolition Crew', desc: 'Reach level 50.', stat: 'level', goal: 50, rank: 'rare' },
    { id: 'l100', icon: '🏗️', name: 'Wrecking Ball', desc: 'Reach level 100.', stat: 'level', goal: 100, rank: 'epic' },
    { id: 'p1', icon: '✨', name: 'Prestige', desc: 'Prestige for the first time.', stat: 'prestige', goal: 1, rank: 'rare' },
    { id: 'click1k', icon: '👆', name: 'Hands On', desc: 'Click 1,000 bricks.', stat: 'clicks', goal: 1000, rank: 'common' },
    { id: 'a6', icon: '🏅', name: 'Half the Trophies', desc: 'Unlock 6 of Idle Breakout’s own achievements.', stat: 'achievements', goal: 6, rank: 'rare' },
    { id: 'a12', icon: '👑', name: 'Breakout Legend', desc: 'Unlock all 12 of Idle Breakout’s own achievements.', stat: 'achievements', goal: 12, rank: 'legendary' },
  ],
  'Geometry Dash Lite': [
    { id: 'stereo', icon: '🎵', name: 'Stereo Madness', desc: 'Beat Stereo Madness in normal mode.', stat: 'stereo', goal: 1, rank: 'common' },
    { id: 'lv3', icon: '🔷', name: 'On Track', desc: 'Beat 3 levels in normal mode.', stat: 'levels', goal: 3, rank: 'rare' },
    { id: 'lv7', icon: '🔶', name: 'Time Machine', desc: 'Beat 7 levels in normal mode.', stat: 'levels', goal: 7, rank: 'epic' },
    { id: 'lv15', icon: '👑', name: 'Geometry Master', desc: 'Beat every level in normal mode.', stat: 'levels', goal: 15, rank: 'legendary' },
    { id: 'coin3', icon: '🪙', name: 'Secret Coins', desc: 'Collect 3 secret coins.', stat: 'coins', goal: 3, rank: 'rare' },
    { id: 'att100', icon: '🔁', name: 'Try Again', desc: 'Make 100 attempts.', stat: 'attempts', goal: 100, rank: 'common' },
    { id: 'att1k', icon: '😤', name: 'Never Give Up', desc: 'Make 1,000 attempts.', stat: 'attempts', goal: 1000, rank: 'rare' },
    { id: 'j5k', icon: '⬆️', name: 'Jumper', desc: 'Jump 5,000 times.', stat: 'jumps', goal: 5000, rank: 'common' },
  ],
  'Tunnel Rush': [
    { id: 'd1k', icon: '🌀', name: 'Into the Tunnel', desc: 'Reach a distance of 1,000.', stat: 'distance', goal: 1000, rank: 'common' },
    { id: 'd2500', icon: '💫', name: 'Dizzy', desc: 'Reach a distance of 2,500.', stat: 'distance', goal: 2500, rank: 'rare' },
    { id: 'd5k', icon: '🚀', name: 'Hyperspeed', desc: 'Reach a distance of 5,000.', stat: 'distance', goal: 5000, rank: 'epic' },
    { id: 'd10k', icon: '👑', name: 'Tunnel Master', desc: 'Reach a distance of 10,000.', stat: 'distance', goal: 10000, rank: 'legendary' },
  ],
};
/* GENERATED-ACHIEVEMENTS-START */
// Generated by tools/build-achievements.js from tools/game-achievements.json - edit that file instead.
Object.assign(HOOK_ACH, {
  "2048": [
    { id: "t256", icon: "🟨", name: "Getting Started", desc: "Make a 256 tile.", stat: "tile", goal: 256, rank: "common" },
    { id: "t512", icon: "🟧", name: "Halfway There", desc: "Make a 512 tile.", stat: "tile", goal: 512, rank: "common" },
    { id: "t1024", icon: "🟥", name: "So Close", desc: "Make a 1024 tile.", stat: "tile", goal: 1024, rank: "rare" },
    { id: "t2048", icon: "🏆", name: "2048!", desc: "Make the 2048 tile.", stat: "tile", goal: 2048, rank: "epic" },
    { id: "t4096", icon: "👑", name: "Beyond 2048", desc: "Make a 4096 tile.", stat: "tile", goal: 4096, rank: "legendary" },
    { id: "s5k", icon: "📈", name: "High Scorer", desc: "Score 5,000 points in one game.", stat: "best", goal: 5000, rank: "common" },
    { id: "s20k", icon: "💯", name: "Number Cruncher", desc: "Score 20,000 points in one game.", stat: "best", goal: 20000, rank: "rare" },
  ],
  "Learn to Fly Idle": [
    { id: "ob5", icon: "🧱", name: "Wall Breaker", desc: "Smash through obstacle 5.", stat: "obstacle", goal: 5, rank: "common" },
    { id: "ob25", icon: "🏔️", name: "Unstoppable Penguin", desc: "Smash through obstacle 25.", stat: "obstacle", goal: 25, rank: "rare" },
    { id: "ob100", icon: "🌋", name: "Mountain Mover", desc: "Smash through obstacle 100.", stat: "obstacle", goal: 100, rank: "epic" },
    { id: "k100", icon: "💥", name: "Demolition", desc: "Destroy 100 obstacles.", stat: "kills", goal: 100, rank: "common" },
    { id: "l20", icon: "🚀", name: "Power Launch", desc: "Get launch power to level 20.", stat: "launch", goal: 20, rank: "rare" },
    { id: "space", icon: "🌌", name: "To Space!", desc: "Reach space.", stat: "space", goal: 1, rank: "legendary" },
    { id: "a5", icon: "🏅", name: "Achiever", desc: "Unlock 5 of the game’s own achievements.", stat: "ach", goal: 5, rank: "epic" },
  ],
  "Learn to Fly": [
    { id: "d5", icon: "🐧", name: "Flight School", desc: "Reach day 5.", stat: "day", goal: 5, rank: "common" },
    { id: "d20", icon: "🪂", name: "Frequent Flyer", desc: "Reach day 20.", stat: "day", goal: 20, rank: "rare" },
    { id: "d40", icon: "🛩️", name: "Ace Pilot", desc: "Reach day 40.", stat: "day", goal: 40, rank: "epic" },
    { id: "c5k", icon: "💵", name: "Savings", desc: "Have $5,000 at once.", stat: "cash", goal: 5000, rank: "rare" },
    { id: "done", icon: "🏔️", name: "Penguins Can Fly", desc: "Beat the game by smashing the iceberg.", stat: "done", goal: 1, rank: "legendary" },
  ],
  "Bloons TD 3": [
    { id: "b1", icon: "🥉", name: "Pop Goes the Bloon", desc: "Earn a bronze medal on any track.", stat: "bronze", goal: 1, rank: "common" },
    { id: "b4", icon: "🎈", name: "Track Explorer", desc: "Earn bronze medals on all 4 tracks.", stat: "bronze", goal: 4, rank: "rare" },
    { id: "s1", icon: "🥈", name: "Silver Strategy", desc: "Earn a silver medal.", stat: "silver", goal: 1, rank: "rare" },
    { id: "g1", icon: "🥇", name: "Golden Monkey", desc: "Earn a gold medal.", stat: "gold", goal: 1, rank: "epic" },
    { id: "g4", icon: "👑", name: "Bloon Master", desc: "Earn gold medals on all 4 tracks.", stat: "gold", goal: 4, rank: "legendary" },
  ],
  "2048 Cupcakes": [
    { id: "c64", icon: "🧁", name: "Sprinkles", desc: "Bake the 64 cupcake.", stat: "tile", goal: 64, rank: "common" },
    { id: "c256", icon: "🍰", name: "Layer Cake", desc: "Bake the 256 cupcake.", stat: "tile", goal: 256, rank: "common" },
    { id: "c1024", icon: "🎂", name: "Showstopper", desc: "Bake the 1024 cupcake.", stat: "tile", goal: 1024, rank: "rare" },
    { id: "c2048", icon: "👑", name: "Ultimate Cupcake", desc: "Bake the 2048 cupcake.", stat: "tile", goal: 2048, rank: "epic" },
    { id: "s10k", icon: "🍬", name: "Sugar Rush", desc: "Score 10,000 in one game.", stat: "best", goal: 10000, rank: "rare" },
  ],
  "Bad Ice Cream": [
    { id: "l5", icon: "🍦", name: "Brain Freeze", desc: "Unlock 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l20", icon: "🍨", name: "Fruit Collector", desc: "Unlock 20 levels.", stat: "levels", goal: 20, rank: "rare" },
    { id: "l40", icon: "👑", name: "Ice Cream King", desc: "Unlock all 40 levels.", stat: "levels", goal: 40, rank: "epic" },
    { id: "s50k", icon: "🍓", name: "Sweet Score", desc: "Get 50,000 points across all levels.", stat: "score", goal: 50000, rank: "rare" },
  ],
  "Bob the Robber": [
    { id: "l1", icon: "🕵️", name: "Sneaky", desc: "Complete the first level.", stat: "l1", goal: 2, rank: "common" },
    { id: "l3", icon: "💰", name: "Smooth Criminal", desc: "Complete level 3.", stat: "l3", goal: 2, rank: "rare" },
    { id: "l6", icon: "👑", name: "The Perfect Heist", desc: "Complete all 6 levels.", stat: "l6", goal: 2, rank: "epic" },
  ],
  "Bob the Robber 2": [
    { id: "l5", icon: "🔦", name: "Break-In", desc: "Unlock 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l11", icon: "🏦", name: "Heist Planner", desc: "Unlock all 11 levels.", stat: "levels", goal: 11, rank: "rare" },
    { id: "st20", icon: "⭐", name: "Star Thief", desc: "Collect 20 stars.", stat: "stars", goal: 20, rank: "rare" },
    { id: "m10k", icon: "💵", name: "Big Score", desc: "Steal $10,000 in total.", stat: "money", goal: 10000, rank: "epic" },
  ],
  "Chaos Faction 2": [
    { id: "l1", icon: "⚔️", name: "First Blood", desc: "Complete a level.", stat: "levels", goal: 1, rank: "common" },
    { id: "l10", icon: "💥", name: "Brawler", desc: "Complete 10 levels.", stat: "levels", goal: 10, rank: "rare" },
    { id: "l20", icon: "👑", name: "Chaos Master", desc: "Complete all 20 levels.", stat: "levels", goal: 20, rank: "epic" },
    { id: "w10", icon: "🔫", name: "Armory", desc: "Unlock 10 weapons.", stat: "weapons", goal: 10, rank: "rare" },
    { id: "c5", icon: "🧑‍🤝‍🧑", name: "Fighters Assemble", desc: "Unlock 5 characters.", stat: "chars", goal: 5, rank: "common" },
    { id: "a10", icon: "🏅", name: "Faction Hero", desc: "Unlock 10 of the game’s own achievements.", stat: "ach", goal: 10, rank: "epic" },
  ],
  "Fancy Pants Adventure": [
    { id: "lv2", icon: "👖", name: "Stylish Start", desc: "Unlock level 2.", stat: "level", goal: 2, rank: "common" },
    { id: "lv3", icon: "🌀", name: "Spiral Runner", desc: "Unlock the final level (3).", stat: "level", goal: 3, rank: "rare" },
    { id: "t1", icon: "🏆", name: "Trophy Hunter", desc: "Get a trophy.", stat: "trophies", goal: 1, rank: "rare" },
    { id: "t5", icon: "👑", name: "Fanciest Pants", desc: "Get all 5 trophies.", stat: "trophies", goal: 5, rank: "legendary" },
  ],
  "Flood Runner 2": [
    { id: "s5k", icon: "🌊", name: "Outrun the Wave", desc: "Score 5,000.", stat: "best", goal: 5000, rank: "common" },
    { id: "s20k", icon: "🏃", name: "Flood Dodger", desc: "Score 20,000.", stat: "best", goal: 20000, rank: "rare" },
    { id: "s50k", icon: "🏆", name: "Flood Legend", desc: "Score 50,000.", stat: "best", goal: 50000, rank: "epic" },
  ],
  "Flood Runner 4": [
    { id: "a1", icon: "🌊", name: "First Feat", desc: "Complete one of the game’s achievements.", stat: "ach", goal: 1, rank: "common" },
    { id: "a5", icon: "🐉", name: "Monster Masher", desc: "Complete 5 achievements.", stat: "ach", goal: 5, rank: "rare" },
    { id: "a12", icon: "⚡", name: "Storm Chaser", desc: "Complete 12 achievements.", stat: "ach", goal: 12, rank: "epic" },
    { id: "a20", icon: "👑", name: "Flood Master", desc: "Complete 20 achievements.", stat: "ach", goal: 20, rank: "legendary" },
  ],
  "8 Ball Classic": [
    { id: "g1", icon: "🎱", name: "Break Shot", desc: "Play a game.", stat: "games", goal: 1, rank: "common" },
    { id: "g10", icon: "🟢", name: "Pool Regular", desc: "Play 10 games.", stat: "games", goal: 10, rank: "common" },
    { id: "g50", icon: "🏆", name: "Pool Shark", desc: "Play 50 games.", stat: "games", goal: 50, rank: "rare" },
    { id: "g200", icon: "🏆", name: "Cue Master", desc: "Play 200 games.", stat: "games", goal: 200, rank: "epic" },
  ],
  "Infiltrating the Airship": [
    { id: "m1", icon: "🎖️", name: "Medal of Honor", desc: "Earn a medal.", stat: "medals", goal: 1, rank: "common" },
    { id: "m5", icon: "🏅", name: "Decorated Agent", desc: "Earn 5 medals.", stat: "medals", goal: 5, rank: "rare" },
    { id: "m10", icon: "👑", name: "Airship Legend", desc: "Earn 10 medals.", stat: "medals", goal: 10, rank: "epic" },
    { id: "i15", icon: "🛩️", name: "Covert Operative", desc: "Unlock 15 endings, medals or tools.", stat: "items", goal: 15, rank: "rare" },
    { id: "i40", icon: "🕵️", name: "Infiltration Expert", desc: "Unlock 40 endings, medals or tools.", stat: "items", goal: 40, rank: "legendary" },
  ],
  "Angry Birds Showdown": [
    { id: "m1", icon: "🐦", name: "Showdown!", desc: "Play a match.", stat: "matches", goal: 1, rank: "common" },
    { id: "m10", icon: "🐷", name: "Pig Popper", desc: "Play 10 matches.", stat: "matches", goal: 10, rank: "rare" },
    { id: "m30", icon: "👑", name: "Showdown Champ", desc: "Play 30 matches.", stat: "matches", goal: 30, rank: "epic" },
    { id: "p5", icon: "⚡", name: "Powered Up", desc: "Upgrade a power-up to level 5.", stat: "power", goal: 5, rank: "rare" },
  ],
  "Awesome Tanks": [
    { id: "l3", icon: "🛡️", name: "Rolling Out", desc: "Beat 3 levels.", stat: "levels", goal: 3, rank: "common" },
    { id: "l8", icon: "💣", name: "Tank Commander", desc: "Beat 8 of the 15 levels.", stat: "levels", goal: 8, rank: "rare" },
    { id: "done", icon: "🏆", name: "Awesome!", desc: "Beat the whole game.", stat: "done", goal: 1, rank: "epic" },
    { id: "t100", icon: "💥", name: "Tank Buster", desc: "Destroy 100 enemy tanks.", stat: "tanks", goal: 100, rank: "rare" },
    { id: "c500", icon: "🪙", name: "Scrap Collector", desc: "Collect 500 coins.", stat: "coins", goal: 500, rank: "common" },
    { id: "a5", icon: "👑", name: "Decorated Tank", desc: "Unlock all 5 of the game’s achievements.", stat: "ach", goal: 5, rank: "legendary" },
  ],
  "Big Tower Tiny Square": [
    { id: "j500", icon: "⬛", name: "Tiny Hops", desc: "Jump 500 times.", stat: "jumps", goal: 500, rank: "common" },
    { id: "j5k", icon: "🧗", name: "Tower Climber", desc: "Jump 5,000 times.", stat: "jumps", goal: 5000, rank: "rare" },
    { id: "d100", icon: "💀", name: "Pixel Perseverance", desc: "Die 100 times.", stat: "deaths", goal: 100, rank: "common" },
    { id: "d1000", icon: "☠️", name: "Not Giving Up", desc: "Die 1,000 times.", stat: "deaths", goal: 1000, rank: "epic" },
  ],
  "Big ICE Tower Tiny Square": [
    { id: "j500", icon: "⬛", name: "Tiny Hops", desc: "Jump 500 times.", stat: "jumps", goal: 500, rank: "common" },
    { id: "j5k", icon: "🧗", name: "Tower Climber", desc: "Jump 5,000 times.", stat: "jumps", goal: 5000, rank: "rare" },
    { id: "d100", icon: "💀", name: "Pixel Perseverance", desc: "Die 100 times.", stat: "deaths", goal: 100, rank: "common" },
    { id: "d1000", icon: "☠️", name: "Not Giving Up", desc: "Die 1,000 times.", stat: "deaths", goal: 1000, rank: "epic" },
  ],
  "Basketball Stars": [
    { id: "dunk10", icon: "🏀", name: "Slam Dunk", desc: "Make 10 dunks.", stat: "dunks", goal: 10, rank: "common" },
    { id: "three25", icon: "🎯", name: "Downtown", desc: "Hit 25 three-pointers.", stat: "threes", goal: 25, rank: "rare" },
    { id: "block25", icon: "✋", name: "Rejected!", desc: "Block 25 shots.", stat: "blocks", goal: 25, rank: "rare" },
    { id: "steal25", icon: "🦊", name: "Pickpocket", desc: "Make 25 steals.", stat: "steals", goal: 25, rank: "rare" },
    { id: "cup1", icon: "🏆", name: "Cup Winner", desc: "Win a cup (finish in the top 3 of a tournament).", stat: "cups", goal: 1, rank: "epic" },
    { id: "cup3", icon: "👑", name: "Basketball Star", desc: "Win 3 different cups. Each place (1st, 2nd, 3rd) in each tournament mode is its own cup, and so is winning on Hard; the same cup twice only counts once.", stat: "cups", goal: 3, rank: "legendary" },
  ],
  "Bank Robbery 3": [
    { id: "l3", icon: "🏦", name: "Inside Job", desc: "Reach level 3.", stat: "level", goal: 3, rank: "common" },
    { id: "l8", icon: "💎", name: "Vault Cracker", desc: "Reach level 8.", stat: "level", goal: 8, rank: "rare" },
    { id: "l10", icon: "👑", name: "Heist Legend", desc: "Reach level 10.", stat: "level", goal: 10, rank: "epic" },
    { id: "m5k", icon: "💰", name: "Loaded", desc: "Have $5,000.", stat: "money", goal: 5000, rank: "rare" },
  ],
  "Bit Planes": [
    { id: "k25", icon: "✈️", name: "Dogfighter", desc: "Shoot down 25 planes.", stat: "killed", goal: 25, rank: "common" },
    { id: "k250", icon: "🎖️", name: "Flying Ace", desc: "Shoot down 250 planes.", stat: "killed", goal: 250, rank: "rare" },
    { id: "m100", icon: "🚀", name: "Missile Command", desc: "Fire 100 missiles.", stat: "missiles", goal: 100, rank: "common" },
    { id: "cow", icon: "🐄", name: "Udderly Ridiculous", desc: "Take out a cow.", stat: "cows", goal: 1, rank: "epic" },
  ],
  "Riddle School 4": [
    { id: "beat", icon: "🎓", name: "Field Trip Over", desc: "Beat Riddle School 4.", stat: "beat", goal: 1, rank: "epic" },
  ],
  "Riddle School 5": [
    { id: "beat", icon: "🎓", name: "Graduated", desc: "Beat Riddle School 5.", stat: "beat", goal: 1, rank: "epic" },
  ],
  "Riddle Transfer": [
    { id: "beat", icon: "🚌", name: "Transferred", desc: "Beat Riddle Transfer.", stat: "beat", goal: 1, rank: "epic" },
  ],
  "Run": [
    { id: "a10", icon: "👽", name: "Space Jogger", desc: "Reach adventure level 10.", stat: "adv", goal: 10, rank: "common" },
    { id: "a30", icon: "🌌", name: "Tunnel Explorer", desc: "Reach adventure level 30.", stat: "adv", goal: 30, rank: "rare" },
    { id: "a50", icon: "👑", name: "Run Legend", desc: "Reach adventure level 50.", stat: "adv", goal: 50, rank: "epic" },
    { id: "i10", icon: "♾️", name: "Infinite Runner", desc: "Complete 10 infinite-mode tunnels.", stat: "inf", goal: 10, rank: "rare" },
  ],
  "Run 2": [
    { id: "l10", icon: "👽", name: "Back in the Tunnel", desc: "Reach level 10.", stat: "level", goal: 10, rank: "common" },
    { id: "l30", icon: "🌌", name: "Deep Space", desc: "Reach level 30.", stat: "level", goal: 30, rank: "rare" },
    { id: "l50", icon: "👑", name: "Tunnel Master", desc: "Reach level 50.", stat: "level", goal: 50, rank: "epic" },
    { id: "b5", icon: "🔋", name: "Bonus Round", desc: "Complete 5 bonus levels.", stat: "bonus", goal: 5, rank: "rare" },
  ],
  "Snail Bob": [
    { id: "l5", icon: "🐌", name: "Slow and Steady", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l12", icon: "🏡", name: "On the Move", desc: "Complete 12 levels.", stat: "levels", goal: 12, rank: "rare" },
    { id: "beat", icon: "👑", name: "Home Sweet Home", desc: "Complete the final level.", stat: "beat", goal: 1, rank: "rare" },
    { id: "s3k", icon: "⭐", name: "High Scorer", desc: "Score 3,000 points across all levels.", stat: "score", goal: 3000, rank: "rare" },
    { id: "all", icon: "🏆", name: "Every Level", desc: "Complete all 20 levels.", stat: "levels", goal: 20, rank: "epic" },
  ],
  "Snail Bob 2": [
    { id: "l5", icon: "🐌", name: "Slow and Steady", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l12", icon: "🏡", name: "On the Move", desc: "Complete 12 levels.", stat: "levels", goal: 12, rank: "rare" },
    { id: "beat", icon: "👑", name: "Grandpa’s Birthday", desc: "Complete the final level.", stat: "beat", goal: 1, rank: "rare" },
    { id: "s3k", icon: "⭐", name: "High Scorer", desc: "Score 3,000 points across all levels.", stat: "score", goal: 3000, rank: "rare" },
    { id: "all", icon: "🏆", name: "Every Level", desc: "Complete all 25 levels.", stat: "levels", goal: 25, rank: "epic" },
  ],
  "Snail Bob 3": [
    { id: "l5", icon: "🐌", name: "Slow and Steady", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l12", icon: "🏡", name: "On the Move", desc: "Complete 12 levels.", stat: "levels", goal: 12, rank: "rare" },
    { id: "beat", icon: "👑", name: "Egyptian Adventure", desc: "Complete the final level.", stat: "beat", goal: 1, rank: "rare" },
    { id: "s3k", icon: "⭐", name: "High Scorer", desc: "Score 3,000 points across all levels.", stat: "score", goal: 3000, rank: "rare" },
    { id: "all", icon: "🏆", name: "Every Level", desc: "Complete all 25 levels.", stat: "levels", goal: 25, rank: "epic" },
  ],
  "Snail Bob 4": [
    { id: "l5", icon: "🐌", name: "Slow and Steady", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l12", icon: "🏡", name: "On the Move", desc: "Complete 12 levels.", stat: "levels", goal: 12, rank: "rare" },
    { id: "beat", icon: "👑", name: "Space Explorer", desc: "Complete the final level.", stat: "beat", goal: 1, rank: "rare" },
    { id: "s3k", icon: "⭐", name: "High Scorer", desc: "Score 3,000 points across all levels.", stat: "score", goal: 3000, rank: "rare" },
    { id: "all", icon: "🏆", name: "Every Level", desc: "Complete all 25 levels.", stat: "levels", goal: 25, rank: "epic" },
  ],
  "Bouncy Motors": [
    { id: "l5", icon: "🚗", name: "Bouncing Along", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l20", icon: "🏁", name: "Road Warrior", desc: "Complete 20 levels.", stat: "levels", goal: 20, rank: "rare" },
    { id: "l30", icon: "👑", name: "Bouncy Legend", desc: "Complete 30 levels.", stat: "levels", goal: 30, rank: "epic" },
    { id: "k100", icon: "💥", name: "Stickman Smasher", desc: "Knock over 100 stickmen.", stat: "stickmen", goal: 100, rank: "rare" },
    { id: "m5k", icon: "💰", name: "Car Fund", desc: "Have 5,000 money.", stat: "money", goal: 5000, rank: "common" },
  ],
  "Bob the Robber 5": [
    { id: "l3", icon: "🔦", name: "Night Shift", desc: "Clear 3 stages.", stat: "levels", goal: 3, rank: "common" },
    { id: "s15", icon: "⭐", name: "Star Burglar", desc: "Earn 15 stars.", stat: "stars", goal: 15, rank: "rare" },
    { id: "d10", icon: "📁", name: "Secret Files", desc: "Steal 10 documents.", stat: "docs", goal: 10, rank: "rare" },
    { id: "end", icon: "👑", name: "The Last Job", desc: "Reach the ending.", stat: "end", goal: 1, rank: "epic" },
  ],
  "BitLife": [
    { id: "s5", icon: "👶", name: "New Beginnings", desc: "Start 5 lives.", stat: "started", goal: 5, rank: "common" },
    { id: "d1", icon: "⚰️", name: "A Full Life", desc: "Live a life to the end.", stat: "done", goal: 1, rank: "common" },
    { id: "d10", icon: "📖", name: "Many Lives", desc: "Complete 10 lives.", stat: "done", goal: 10, rank: "rare" },
    { id: "d50", icon: "👑", name: "Reincarnated", desc: "Complete 50 lives.", stat: "done", goal: 50, rank: "epic" },
  ],
  "Parking Fury": [
    { id: "l1", icon: "🅿️", name: "First Spot", desc: "Complete your first level.", stat: "levels", goal: 1, rank: "common" },
    { id: "l5", icon: "🚙", name: "Parallel Parker", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l10", icon: "🏁", name: "Parking Pro", desc: "Complete all 10 levels.", stat: "levels", goal: 10, rank: "rare" },
    { id: "p3", icon: "⭐", name: "Clean Park", desc: "Get 3 stars on 3 levels.", stat: "perfect", goal: 3, rank: "rare" },
    { id: "p10", icon: "👑", name: "Perfect Parker", desc: "Get 3 stars on all 10 levels.", stat: "perfect", goal: 10, rank: "epic" },
  ],
  "Parking Fury 2": [
    { id: "l1", icon: "🅿️", name: "First Spot", desc: "Complete your first level.", stat: "levels", goal: 1, rank: "common" },
    { id: "l5", icon: "🚙", name: "Parallel Parker", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l10", icon: "🏁", name: "Parking Pro II", desc: "Complete all 10 levels.", stat: "levels", goal: 10, rank: "rare" },
    { id: "p3", icon: "⭐", name: "Clean Park", desc: "Get 3 stars on 3 levels.", stat: "perfect", goal: 3, rank: "rare" },
    { id: "p10", icon: "👑", name: "Perfect Parker", desc: "Get 3 stars on all 10 levels.", stat: "perfect", goal: 10, rank: "epic" },
  ],
  "Parking Fury 3": [
    { id: "l1", icon: "🅿️", name: "First Spot", desc: "Complete your first level.", stat: "levels", goal: 1, rank: "common" },
    { id: "l5", icon: "🚙", name: "Parallel Parker", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l10", icon: "🏁", name: "Parking Pro III", desc: "Complete all 10 levels.", stat: "levels", goal: 10, rank: "rare" },
    { id: "p3", icon: "⭐", name: "Clean Park", desc: "Get 3 stars on 3 levels.", stat: "perfect", goal: 3, rank: "rare" },
    { id: "p10", icon: "👑", name: "Perfect Parker", desc: "Get 3 stars on all 10 levels.", stat: "perfect", goal: 10, rank: "epic" },
  ],
  "World's Hardest Game 3": [
    { id: "l5", icon: "🟥", name: "Still Hard", desc: "Reach level 5.", stat: "level", goal: 5, rank: "common" },
    { id: "l15", icon: "🟦", name: "Harder Still", desc: "Reach level 15.", stat: "level", goal: 15, rank: "rare" },
    { id: "l20", icon: "👑", name: "The Hardest", desc: "Reach level 20.", stat: "level", goal: 20, rank: "epic" },
    { id: "d500", icon: "💀", name: "Determined", desc: "Die 500 times.", stat: "deaths", goal: 500, rank: "common" },
  ],
  "Hanger 2": [
    { id: "b500", icon: "🪢", name: "Hanging On", desc: "Score 500 in one run.", stat: "best", goal: 500, rank: "common" },
    { id: "b2k", icon: "🕸️", name: "Swing King", desc: "Score 2,000 in one run.", stat: "best", goal: 2000, rank: "rare" },
    { id: "b5k", icon: "👑", name: "Rope Master", desc: "Score 5,000 in one run.", stat: "best", goal: 5000, rank: "epic" },
    { id: "sk5", icon: "🎨", name: "Wardrobe", desc: "Unlock 5 skins.", stat: "skins", goal: 5, rank: "rare" },
    { id: "c1k", icon: "🪙", name: "Coin Swinger", desc: "Collect 1,000 coins.", stat: "coins", goal: 1000, rank: "common" },
  ],
  "Spacebar Clicker": [
    { id: "p1k", icon: "⌨️", name: "Tap Tap Tap", desc: "Earn 1,000 points.", stat: "points", goal: 1000, rank: "common" },
    { id: "p1m", icon: "🚀", name: "Space Program", desc: "Earn 1,000,000 points.", stat: "points", goal: 1000000, rank: "rare" },
    { id: "p1b", icon: "🌌", name: "Galactic Clicker", desc: "Earn 1,000,000,000 points.", stat: "points", goal: 1000000000, rank: "epic" },
    { id: "u50", icon: "🛠️", name: "Upgraded", desc: "Buy 50 upgrade levels.", stat: "upgrades", goal: 50, rank: "rare" },
  ],
  "Google Baseball": [
    { id: "s10", icon: "⚾", name: "Batter Up", desc: "Score 10 runs.", stat: "best", goal: 10, rank: "common" },
    { id: "s50", icon: "🌭", name: "Home Run Derby", desc: "Score 50 runs.", stat: "best", goal: 50, rank: "rare" },
    { id: "s100", icon: "🏆", name: "Slugger", desc: "Score 100 runs.", stat: "best", goal: 100, rank: "epic" },
  ],
  "Capybara Clicker": [
    { id: "c100", icon: "🖱️", name: "Pet the Capybara", desc: "Click 100 times.", stat: "clicks", goal: 100, rank: "common" },
    { id: "c5k", icon: "👆", name: "Capy Clicker", desc: "Click 5,000 times.", stat: "clicks", goal: 5000, rank: "rare" },
    { id: "e1k", icon: "🦫", name: "Capybara Colony", desc: "Earn 1,000 capybaras.", stat: "capys", goal: 1000, rank: "common" },
    { id: "e1m", icon: "🌴", name: "Capybara Paradise", desc: "Earn 1,000,000 capybaras.", stat: "capys", goal: 1000000, rank: "epic" },
    { id: "a5", icon: "🏅", name: "Chill Achiever", desc: "Unlock 5 of the game’s achievements.", stat: "ach", goal: 5, rank: "rare" },
  ],
  "Choppy Orc": [
    { id: "l5", icon: "🪓", name: "Choppy Start", desc: "Reach level 5.", stat: "level", goal: 5, rank: "common" },
    { id: "l15", icon: "👹", name: "Orc Warrior", desc: "Reach level 15.", stat: "level", goal: 15, rank: "rare" },
    { id: "l20", icon: "👑", name: "Orc Chieftain", desc: "Reach level 20.", stat: "level", goal: 20, rank: "epic" },
  ],
  "Cleanup.io": [
    { id: "l5", icon: "🧹", name: "Tidy Up", desc: "Reach level 5.", stat: "level", goal: 5, rank: "common" },
    { id: "l20", icon: "🧽", name: "Neat Freak", desc: "Reach level 20.", stat: "level", goal: 20, rank: "rare" },
    { id: "b1k", icon: "🗑️", name: "Spotless", desc: "Get a best score of 1,000.", stat: "best", goal: 1000, rank: "rare" },
    { id: "b5k", icon: "👑", name: "Cleanup Champion", desc: "Get a best score of 5,000.", stat: "best", goal: 5000, rank: "epic" },
  ],
  "Crazy Cars": [
    { id: "d10k", icon: "🚗", name: "Road Trip", desc: "Drive 10,000 m in total.", stat: "dist", goal: 10000, rank: "common" },
    { id: "d100k", icon: "🛣️", name: "Long Haul", desc: "Drive 100,000 m in total.", stat: "dist", goal: 100000, rank: "rare" },
    { id: "air60", icon: "🛫", name: "Hang Time", desc: "Spend 60 seconds in the air in total.", stat: "air", goal: 60, rank: "rare" },
    { id: "car3", icon: "🏎️", name: "Car Collector", desc: "Own 3 vehicles.", stat: "cars", goal: 3, rank: "epic" },
  ],
  "Crazy Crash Landing": [
    { id: "l1", icon: "✈️", name: "Touchdown", desc: "Complete a level.", stat: "levels", goal: 1, rank: "common" },
    { id: "l5", icon: "🛬", name: "Rough Landing", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "rare" },
    { id: "l9", icon: "👑", name: "Crash Expert", desc: "Complete all 9 levels.", stat: "levels", goal: 9, rank: "epic" },
    { id: "e5", icon: "🔧", name: "Tuned Up", desc: "Upgrade the engine 5 times.", stat: "engine", goal: 5, rank: "rare" },
  ],
  "Cut the Rope 2": [
    { id: "l5", icon: "🍬", name: "Om Nom Nom", desc: "Unlock 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l25", icon: "🐸", name: "Candy Hunter", desc: "Unlock 25 levels.", stat: "levels", goal: 25, rank: "rare" },
    { id: "l60", icon: "🌳", name: "Rope Master", desc: "Unlock 60 levels.", stat: "levels", goal: 60, rank: "epic" },
    { id: "l100", icon: "👑", name: "Sweet Tooth", desc: "Unlock 100 levels.", stat: "levels", goal: 100, rank: "legendary" },
  ],
  "Snail Bob 5": [
    { id: "l5", icon: "🐌", name: "Slow and Steady", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l15", icon: "🏡", name: "On the Move", desc: "Complete 15 levels.", stat: "levels", goal: 15, rank: "rare" },
    { id: "beat", icon: "👑", name: "Love Story", desc: "Complete the whole game.", stat: "beat", goal: 1, rank: "rare" },
    { id: "cup", icon: "🏆", name: "Mini Champion", desc: "Win a cup in a mini-game.", stat: "cups", goal: 1, rank: "rare" },
    { id: "all", icon: "🏆", name: "Every Level", desc: "Complete all 25 levels.", stat: "levels", goal: 25, rank: "epic" },
  ],
  "Snail Bob 6": [
    { id: "l5", icon: "🐌", name: "Slow and Steady", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l15", icon: "🏡", name: "On the Move", desc: "Complete 15 levels.", stat: "levels", goal: 15, rank: "rare" },
    { id: "beat", icon: "👑", name: "Winter Story", desc: "Complete the whole game.", stat: "beat", goal: 1, rank: "rare" },
    { id: "cup", icon: "🏆", name: "Mini Champion", desc: "Win a cup in a mini-game.", stat: "cups", goal: 1, rank: "rare" },
    { id: "all", icon: "🏆", name: "Every Level", desc: "Complete all 25 levels.", stat: "levels", goal: 25, rank: "epic" },
  ],
  "Snail Bob 7": [
    { id: "l5", icon: "🐌", name: "Slow and Steady", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l15", icon: "🏡", name: "On the Move", desc: "Complete 15 levels.", stat: "levels", goal: 15, rank: "rare" },
    { id: "beat", icon: "👑", name: "Fantasy Story", desc: "Complete the whole game.", stat: "beat", goal: 1, rank: "rare" },
    { id: "cup", icon: "🏆", name: "Mini Champion", desc: "Win a cup in a mini-game.", stat: "cups", goal: 1, rank: "rare" },
    { id: "all", icon: "🏆", name: "Every Level", desc: "Complete all 30 levels.", stat: "levels", goal: 30, rank: "epic" },
  ],
  "Snail Bob 8": [
    { id: "l5", icon: "🐌", name: "Slow and Steady", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l15", icon: "🏡", name: "On the Move", desc: "Complete 15 levels.", stat: "levels", goal: 15, rank: "rare" },
    { id: "beat", icon: "👑", name: "Island Story", desc: "Complete the whole game.", stat: "beat", goal: 1, rank: "rare" },
    { id: "cup", icon: "🏆", name: "Mini Champion", desc: "Win a cup in a mini-game.", stat: "cups", goal: 1, rank: "rare" },
    { id: "all", icon: "🏆", name: "Every Level", desc: "Complete all 30 levels.", stat: "levels", goal: 30, rank: "epic" },
  ],
  "Deadly Descent": [
    { id: "c2", icon: "🚙", name: "Second Ride", desc: "Unlock a second car.", stat: "cars", goal: 2, rank: "common" },
    { id: "c5", icon: "🏎️", name: "Garage Full", desc: "Unlock 5 cars.", stat: "cars", goal: 5, rank: "rare" },
    { id: "c6", icon: "👑", name: "Collector", desc: "Unlock 6 cars.", stat: "cars", goal: 6, rank: "epic" },
  ],
  "Death Chase": [
    { id: "c1", icon: "🚗", name: "New Wheels", desc: "Buy a new car.", stat: "cars", goal: 1, rank: "common" },
    { id: "c5", icon: "🔥", name: "Fleet", desc: "Buy 5 cars.", stat: "cars", goal: 5, rank: "rare" },
    { id: "c13", icon: "👑", name: "Death Racer", desc: "Buy every car.", stat: "cars", goal: 13, rank: "epic" },
    { id: "a5", icon: "🛡️", name: "Armored Up", desc: "Buy 5 armor upgrades.", stat: "armor", goal: 5, rank: "rare" },
    { id: "g5", icon: "🔫", name: "Locked and Loaded", desc: "Buy 5 minigun upgrades.", stat: "guns", goal: 5, rank: "rare" },
  ],
  "Death Run 3D": [
    { id: "b1k", icon: "💀", name: "Run for Your Life", desc: "Get a best score of 1,000.", stat: "best", goal: 1000, rank: "common" },
    { id: "b5k", icon: "🌀", name: "Speed Demon", desc: "Get a best score of 5,000.", stat: "best", goal: 5000, rank: "rare" },
    { id: "b20k", icon: "👑", name: "Death Defier", desc: "Get a best score of 20,000.", stat: "best", goal: 20000, rank: "epic" },
  ],
  "Super Mario 63": [
    { id: "s1", icon: "⭐", name: "Here We Go!", desc: "Collect a Shine Sprite.", stat: "stars", goal: 1, rank: "common" },
    { id: "s16", icon: "🌟", name: "Shine Collector", desc: "Collect 16 Shine Sprites.", stat: "stars", goal: 16, rank: "rare" },
    { id: "s40", icon: "✨", name: "Super Star", desc: "Collect 40 Shine Sprites.", stat: "stars", goal: 40, rank: "epic" },
    { id: "s64", icon: "👑", name: "It’s-a Me!", desc: "Collect all 64 Shine Sprites.", stat: "stars", goal: 64, rank: "legendary" },
    { id: "k3", icon: "🔑", name: "Bowser’s Keys", desc: "Collect all 3 Bowser keys.", stat: "keys", goal: 3, rank: "epic" },
    { id: "c10", icon: "🪙", name: "Star Coins", desc: "Collect 10 Star Coins.", stat: "coins", goal: 10, rank: "rare" },
  ],
  "This is the Only Level": [
    { id: "l10", icon: "🐘", name: "Same Level, New Twist", desc: "Reach stage 10.", stat: "level", goal: 10, rank: "common" },
    { id: "l20", icon: "🔁", name: "Deja Vu", desc: "Reach stage 20.", stat: "level", goal: 20, rank: "rare" },
    { id: "l30", icon: "👑", name: "The Only Level, Beaten", desc: "Reach the final stage (30).", stat: "level", goal: 30, rank: "epic" },
    { id: "d100", icon: "💀", name: "Elephant Graveyard", desc: "Die 100 times.", stat: "deaths", goal: 100, rank: "common" },
  ],
  "Draw Climber": [
    { id: "l10", icon: "✏️", name: "Scribbler", desc: "Reach level 10.", stat: "level", goal: 10, rank: "common" },
    { id: "l50", icon: "🧗", name: "Climber", desc: "Reach level 50.", stat: "level", goal: 50, rank: "rare" },
    { id: "l100", icon: "👑", name: "Master Draftsman", desc: "Reach level 100.", stat: "level", goal: 100, rank: "epic" },
    { id: "h5", icon: "🎨", name: "Character Collection", desc: "Unlock 5 characters.", stat: "heroes", goal: 5, rank: "rare" },
  ],
  "Dreadhead Parkour": [
    { id: "l5", icon: "🏃", name: "Parkour Rookie", desc: "Reach level 5.", stat: "level", goal: 5, rank: "common" },
    { id: "l20", icon: "🧱", name: "Free Runner", desc: "Reach level 20.", stat: "level", goal: 20, rank: "rare" },
    { id: "l52", icon: "👑", name: "Dreadhead Legend", desc: "Reach level 52.", stat: "level", goal: 52, rank: "epic" },
    { id: "s50", icon: "⭐", name: "Star Runner", desc: "Earn 50 stars.", stat: "stars", goal: 50, rank: "rare" },
  ],
  "Wheely": [
    { id: "l3", icon: "🚗", name: "Rolling", desc: "Unlock level 3.", stat: "levels", goal: 3, rank: "common" },
    { id: "l8", icon: "🚦", name: "Road Trip", desc: "Unlock level 8.", stat: "levels", goal: 8, rank: "rare" },
    { id: "l15", icon: "👑", name: "Wheely Good", desc: "Unlock all 15 levels.", stat: "levels", goal: 15, rank: "epic" },
  ],
  "Wheely 2": [
    { id: "l3", icon: "🚗", name: "Rolling", desc: "Unlock level 3.", stat: "levels", goal: 3, rank: "common" },
    { id: "l8", icon: "🚦", name: "Road Trip", desc: "Unlock level 8.", stat: "levels", goal: 8, rank: "rare" },
    { id: "l16", icon: "👑", name: "Wheely Good", desc: "Unlock all 16 levels.", stat: "levels", goal: 16, rank: "epic" },
  ],
  "Wheely 3": [
    { id: "l3", icon: "🚗", name: "Rolling", desc: "Unlock level 3.", stat: "levels", goal: 3, rank: "common" },
    { id: "l8", icon: "🚦", name: "Road Trip", desc: "Unlock level 8.", stat: "levels", goal: 8, rank: "rare" },
    { id: "l12", icon: "👑", name: "Wheely Good", desc: "Unlock all 12 levels.", stat: "levels", goal: 12, rank: "epic" },
  ],
  "This is the Only Level Too": [
    { id: "l10", icon: "🐘", name: "Here We Go Again", desc: "Reach stage 10.", stat: "level", goal: 10, rank: "common" },
    { id: "l20", icon: "🔁", name: "Twice the Fun", desc: "Reach stage 20.", stat: "level", goal: 20, rank: "rare" },
    { id: "egg", icon: "🥚", name: "Easter Egg", desc: "Find the hidden egg.", stat: "egg", goal: 1, rank: "epic" },
  ],
  "Eggy Car": [
    { id: "b100", icon: "🥚", name: "Careful Driver", desc: "Drive 100 m without breaking the egg.", stat: "best", goal: 100, rank: "common" },
    { id: "b500", icon: "🚗", name: "Egg-cellent", desc: "Drive 500 m.", stat: "best", goal: 500, rank: "rare" },
    { id: "b1k", icon: "👑", name: "Eggspert", desc: "Drive 1,000 m.", stat: "best", goal: 1000, rank: "epic" },
    { id: "c500", icon: "🪙", name: "Nest Egg", desc: "Collect 500 coins.", stat: "coins", goal: 500, rank: "common" },
  ],
  "Wheely 4: Time Travel": [
    { id: "l3", icon: "🚗", name: "Rolling", desc: "Unlock level 3.", stat: "levels", goal: 3, rank: "common" },
    { id: "l8", icon: "🚦", name: "Road Trip", desc: "Unlock level 8.", stat: "levels", goal: 8, rank: "rare" },
    { id: "l16", icon: "👑", name: "Wheely Good", desc: "Unlock all 16 levels.", stat: "levels", goal: 16, rank: "epic" },
  ],
  "Wheely 5: Armageddon": [
    { id: "l3", icon: "🚗", name: "Rolling", desc: "Unlock level 3.", stat: "levels", goal: 3, rank: "common" },
    { id: "l8", icon: "🚦", name: "Road Trip", desc: "Unlock level 8.", stat: "levels", goal: 8, rank: "rare" },
    { id: "l16", icon: "👑", name: "Wheely Good", desc: "Unlock all 16 levels.", stat: "levels", goal: 16, rank: "epic" },
  ],
  "Eagle Ride": [
    { id: "j10", icon: "💎", name: "Shiny Things", desc: "Collect 10 jewels.", stat: "jewels", goal: 10, rank: "common" },
    { id: "j100", icon: "🦅", name: "Treasure Flyer", desc: "Collect 100 jewels.", stat: "jewels", goal: 100, rank: "rare" },
    { id: "j500", icon: "👑", name: "King of the Skies", desc: "Collect 500 jewels.", stat: "jewels", goal: 500, rank: "epic" },
  ],
  "Wheely 6: Fairytale": [
    { id: "l3", icon: "🚗", name: "Rolling", desc: "Unlock level 3.", stat: "levels", goal: 3, rank: "common" },
    { id: "l8", icon: "🚦", name: "Road Trip", desc: "Unlock level 8.", stat: "levels", goal: 8, rank: "rare" },
    { id: "l14", icon: "👑", name: "Wheely Good", desc: "Unlock all 14 levels.", stat: "levels", goal: 14, rank: "epic" },
  ],
  "Wheely 7: Detective": [
    { id: "l3", icon: "🚗", name: "Rolling", desc: "Unlock level 3.", stat: "levels", goal: 3, rank: "common" },
    { id: "l8", icon: "🚦", name: "Road Trip", desc: "Unlock level 8.", stat: "levels", goal: 8, rank: "rare" },
    { id: "l15", icon: "👑", name: "Wheely Good", desc: "Unlock all 15 levels.", stat: "levels", goal: 15, rank: "epic" },
  ],
  "Fireboy and Watergirl 2: Light Temple": [
    { id: "l1", icon: "🔥", name: "Into the Light Temple", desc: "Finish your first level.", stat: "levels", goal: 1, rank: "common" },
    { id: "l10", icon: "💧", name: "Teamwork", desc: "Finish 10 levels.", stat: "levels", goal: 10, rank: "common" },
    { id: "l20", icon: "🗝️", name: "Deep in the Temple", desc: "Finish 20 levels.", stat: "levels", goal: 20, rank: "rare" },
    { id: "l41", icon: "💎", name: "Every Room", desc: "Finish all 41 levels.", stat: "levels", goal: 41, rank: "epic" },
    { id: "done", icon: "👑", name: "Light Temple Conquered", desc: "Complete the game.", stat: "done", goal: 1, rank: "legendary" },
  ],
  "Fireboy and Watergirl 3: Ice Temple": [
    { id: "l1", icon: "🔥", name: "Into the Ice Temple", desc: "Finish your first level.", stat: "levels", goal: 1, rank: "common" },
    { id: "l10", icon: "💧", name: "Teamwork", desc: "Finish 10 levels.", stat: "levels", goal: 10, rank: "common" },
    { id: "l20", icon: "🗝️", name: "Deep in the Temple", desc: "Finish 20 levels.", stat: "levels", goal: 20, rank: "rare" },
    { id: "l37", icon: "💎", name: "Every Room", desc: "Finish all 37 levels.", stat: "levels", goal: 37, rank: "epic" },
    { id: "done", icon: "👑", name: "Ice Temple Conquered", desc: "Complete the game.", stat: "done", goal: 1, rank: "legendary" },
  ],
  "Fireboy and Watergirl 4: Crystal Temple": [
    { id: "l1", icon: "🔥", name: "Into the Crystal Temple", desc: "Finish your first level.", stat: "levels", goal: 1, rank: "common" },
    { id: "l10", icon: "💧", name: "Teamwork", desc: "Finish 10 levels.", stat: "levels", goal: 10, rank: "common" },
    { id: "l20", icon: "🗝️", name: "Deep in the Temple", desc: "Finish 20 levels.", stat: "levels", goal: 20, rank: "rare" },
    { id: "l39", icon: "💎", name: "Every Room", desc: "Finish all 39 levels.", stat: "levels", goal: 39, rank: "epic" },
    { id: "done", icon: "👑", name: "Crystal Temple Conquered", desc: "Complete the game.", stat: "done", goal: 1, rank: "legendary" },
  ],
  "Wheely 8: Aliens": [
    { id: "l3", icon: "🛸", name: "Close Encounter", desc: "Unlock level 3.", stat: "levels", goal: 3, rank: "common" },
    { id: "l8", icon: "👽", name: "Abducted", desc: "Unlock level 8.", stat: "levels", goal: 8, rank: "rare" },
    { id: "l12", icon: "👑", name: "Wheely Good", desc: "Unlock all 12 levels.", stat: "levels", goal: 12, rank: "epic" },
  ],
  "Bad Ice Cream 2": [
    { id: "l5", icon: "🍦", name: "Brain Freeze", desc: "Unlock 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l20", icon: "🍨", name: "Fruit Collector", desc: "Unlock 20 levels.", stat: "levels", goal: 20, rank: "rare" },
    { id: "l40", icon: "👑", name: "Scoop Supreme", desc: "Unlock all 40 levels.", stat: "levels", goal: 40, rank: "epic" },
    { id: "s50k", icon: "🍓", name: "Sweet Score", desc: "Get 50,000 points across all levels.", stat: "score", goal: 50000, rank: "rare" },
  ],
  "Bad Ice Cream 3": [
    { id: "l5", icon: "🍦", name: "Brain Freeze", desc: "Unlock 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l20", icon: "🍨", name: "Fruit Collector", desc: "Unlock 20 levels.", stat: "levels", goal: 20, rank: "rare" },
    { id: "l40", icon: "👑", name: "Ice Cream Royalty", desc: "Unlock all 40 levels.", stat: "levels", goal: 40, rank: "epic" },
    { id: "s50k", icon: "🍓", name: "Sweet Score", desc: "Get 50,000 points across all levels.", stat: "score", goal: 50000, rank: "rare" },
  ],
  "Angry Birds Space": [
    { id: "l1", icon: "🚀", name: "Liftoff", desc: "Clear a level.", stat: "levels", goal: 1, rank: "common" },
    { id: "l10", icon: "🪐", name: "Space Explorer", desc: "Clear 10 levels.", stat: "levels", goal: 10, rank: "common" },
    { id: "l29", icon: "🌌", name: "Galaxy Hopper", desc: "Clear all 29 levels.", stat: "levels", goal: 29, rank: "rare" },
    { id: "s60", icon: "⭐", name: "Star Gazer", desc: "Earn 60 stars.", stat: "stars", goal: 60, rank: "epic" },
    { id: "sc1m", icon: "👑", name: "Space Ace", desc: "Score 1,000,000 points in total.", stat: "score", goal: 1000000, rank: "legendary" },
  ],
  "Getaway Shootout": [
    { id: "c3", icon: "🕴️", name: "New Recruit", desc: "Unlock 3 characters.", stat: "chars", goal: 3, rank: "common" },
    { id: "c10", icon: "🎩", name: "Gang Leader", desc: "Unlock 10 characters.", stat: "chars", goal: 10, rank: "rare" },
    { id: "c15", icon: "👑", name: "Full Crew", desc: "Unlock 15 characters.", stat: "chars", goal: 15, rank: "epic" },
    { id: "m500", icon: "🪙", name: "Getaway Cash", desc: "Have 500 coins.", stat: "coins", goal: 500, rank: "rare" },
  ],
  "Highway Traffic": [
    { id: "c2", icon: "🚗", name: "Second Car", desc: "Own 2 cars.", stat: "cars", goal: 2, rank: "common" },
    { id: "c5", icon: "🚓", name: "Fleet", desc: "Own 5 cars.", stat: "cars", goal: 5, rank: "rare" },
    { id: "c6", icon: "👑", name: "Highway King", desc: "Own 6 cars.", stat: "cars", goal: 6, rank: "epic" },
  ],
  "Helix Jump": [
    { id: "b2", icon: "⚪", name: "New Ball", desc: "Unlock a new ball.", stat: "balls", goal: 2, rank: "common" },
    { id: "b5", icon: "🔴", name: "Ball Collector", desc: "Unlock 5 balls.", stat: "balls", goal: 5, rank: "rare" },
    { id: "b6", icon: "👑", name: "Helix Master", desc: "Unlock 6 balls.", stat: "balls", goal: 6, rank: "epic" },
  ],
  "Ice Dodo": [
    { id: "c1", icon: "🏆", name: "First Cup", desc: "Win a cup.", stat: "cups", goal: 1, rank: "common" },
    { id: "c5", icon: "❄️", name: "Slippery Champion", desc: "Win 5 cups.", stat: "cups", goal: 5, rank: "rare" },
    { id: "c10", icon: "👑", name: "Dodo Legend", desc: "Win 10 cups.", stat: "cups", goal: 10, rank: "epic" },
  ],
  "Idle Dice": [
    { id: "s1m", icon: "🎲", name: "Lucky Roll", desc: "Earn 1 million points.", stat: "score", goal: 1000000, rank: "common" },
    { id: "s1b", icon: "🎰", name: "High Roller", desc: "Earn 1 billion points.", stat: "score", goal: 1000000000, rank: "rare" },
    { id: "s1t", icon: "💎", name: "Dice Tycoon", desc: "Earn 1 trillion points.", stat: "score", goal: 1000000000000, rank: "epic" },
    { id: "s1q", icon: "👑", name: "Infinite Luck", desc: "Earn 1 quadrillion points.", stat: "score", goal: 1000000000000000, rank: "legendary" },
  ],
  "Johnny Trigger": [
    { id: "l10", icon: "🔫", name: "Trigger Happy", desc: "Reach level 10.", stat: "level", goal: 10, rank: "common" },
    { id: "l50", icon: "🕶️", name: "Hitman", desc: "Reach level 50.", stat: "level", goal: 50, rank: "rare" },
    { id: "l100", icon: "👑", name: "Johnny Legend", desc: "Reach level 100.", stat: "level", goal: 100, rank: "epic" },
    { id: "s5", icon: "🎨", name: "Wardrobe", desc: "Unlock 5 characters.", stat: "skins", goal: 5, rank: "rare" },
  ],
  "Moto X3M": [
    { id: "l5", icon: "🏍️", name: "Rev It Up", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l12", icon: "🔥", name: "Flip Master", desc: "Complete 12 levels.", stat: "levels", goal: 12, rank: "rare" },
    { id: "l25", icon: "👑", name: "Moto Legend", desc: "Complete all 25 levels.", stat: "levels", goal: 25, rank: "epic" },
  ],
  "Moto X3M 2": [
    { id: "l5", icon: "🏍️", name: "Rev It Up", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l12", icon: "🔥", name: "Flip Master", desc: "Complete 12 levels.", stat: "levels", goal: 12, rank: "rare" },
    { id: "l25", icon: "👑", name: "Moto Legend II", desc: "Complete all 25 levels.", stat: "levels", goal: 25, rank: "epic" },
  ],
  "Moto X3M 3": [
    { id: "l5", icon: "🏍️", name: "Rev It Up", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l12", icon: "🔥", name: "Flip Master", desc: "Complete 12 levels.", stat: "levels", goal: 12, rank: "rare" },
    { id: "l22", icon: "👑", name: "Moto Legend III", desc: "Complete all 22 levels.", stat: "levels", goal: 22, rank: "epic" },
  ],
  "Moto X3M: Pool Party": [
    { id: "l5", icon: "🏍️", name: "Rev It Up", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l12", icon: "🔥", name: "Flip Master", desc: "Complete 12 levels.", stat: "levels", goal: 12, rank: "rare" },
    { id: "l22", icon: "👑", name: "Pool Party Pro", desc: "Complete all 22 levels.", stat: "levels", goal: 22, rank: "epic" },
  ],
  "Moto X3M: Spooky Land": [
    { id: "l5", icon: "🏍️", name: "Rev It Up", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l12", icon: "🔥", name: "Flip Master", desc: "Complete 12 levels.", stat: "levels", goal: 12, rank: "rare" },
    { id: "l22", icon: "👑", name: "Spooky Rider", desc: "Complete all 22 levels.", stat: "levels", goal: 22, rank: "epic" },
  ],
  "Moto X3M: Winter": [
    { id: "l5", icon: "🏍️", name: "Rev It Up", desc: "Complete 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l12", icon: "🔥", name: "Flip Master", desc: "Complete 12 levels.", stat: "levels", goal: 12, rank: "rare" },
    { id: "l25", icon: "👑", name: "Winter Rider", desc: "Complete all 25 levels.", stat: "levels", goal: 25, rank: "epic" },
  ],
  "Plonky": [
    { id: "l5", icon: "🟢", name: "Bouncy Start", desc: "Reach level 5.", stat: "level", goal: 5, rank: "common" },
    { id: "l20", icon: "🎈", name: "Plonky Pro", desc: "Reach level 20.", stat: "level", goal: 20, rank: "rare" },
    { id: "l52", icon: "👑", name: "Plonky Legend", desc: "Reach level 52.", stat: "level", goal: 52, rank: "epic" },
    { id: "s50", icon: "⭐", name: "Star Bouncer", desc: "Earn 50 stars.", stat: "stars", goal: 50, rank: "rare" },
  ],
  "Snow Rider 3D": [
    { id: "p10", icon: "🛷", name: "Sledder", desc: "Go sledding 10 times.", stat: "plays", goal: 10, rank: "common" },
    { id: "p50", icon: "❄️", name: "Snow Day", desc: "Go sledding 50 times.", stat: "plays", goal: 50, rank: "rare" },
    { id: "p200", icon: "🏔️", name: "Winter Legend", desc: "Go sledding 200 times.", stat: "plays", goal: 200, rank: "epic" },
    { id: "skin", icon: "🎨", name: "New Ride", desc: "Switch to a different sled.", stat: "skin", goal: 1, rank: "common" },
  ],
  "Snow Road": [
    { id: "p10", icon: "🏂", name: "Downhill", desc: "Ride 10 times.", stat: "plays", goal: 10, rank: "common" },
    { id: "p50", icon: "⛷️", name: "Snow Day", desc: "Ride 50 times.", stat: "plays", goal: 50, rank: "rare" },
    { id: "p200", icon: "🏔️", name: "Mountain Legend", desc: "Ride 200 times.", stat: "plays", goal: 200, rank: "epic" },
    { id: "skin", icon: "🎨", name: "Fresh Look", desc: "Switch to a different skin.", stat: "skin", goal: 1, rank: "common" },
  ],
  "State.io": [
    { id: "w1", icon: "🗺️", name: "First Conquest", desc: "Win a battle.", stat: "wins", goal: 1, rank: "common" },
    { id: "w25", icon: "⚔️", name: "Warlord", desc: "Win 25 battles.", stat: "wins", goal: 25, rank: "rare" },
    { id: "w100", icon: "👑", name: "Emperor", desc: "Win 100 battles.", stat: "wins", goal: 100, rank: "epic" },
    { id: "l50", icon: "🌍", name: "World Domination", desc: "Reach level 50.", stat: "level", goal: 50, rank: "rare" },
  ],
  "Speed Stars": [
    { id: "s1k", icon: "🏃", name: "Off the Blocks", desc: "Reach a total score of 1,000.", stat: "score", goal: 1000, rank: "common" },
    { id: "s10k", icon: "⚡", name: "Sprinter", desc: "Reach a total score of 10,000.", stat: "score", goal: 10000, rank: "rare" },
    { id: "s50k", icon: "🥇", name: "Olympian", desc: "Reach a total score of 50,000.", stat: "score", goal: 50000, rank: "epic" },
    { id: "s200k", icon: "👑", name: "Speed Star", desc: "Reach a total score of 200,000.", stat: "score", goal: 200000, rank: "legendary" },
  ],
  "Stick Fighter": [
    { id: "c2", icon: "🥋", name: "New Fighter", desc: "Unlock a second fighter.", stat: "chars", goal: 2, rank: "common" },
    { id: "c4", icon: "🤺", name: "Dojo", desc: "Unlock 4 fighters.", stat: "chars", goal: 4, rank: "rare" },
    { id: "c6", icon: "👑", name: "Full Roster", desc: "Unlock all 6 fighters.", stat: "chars", goal: 6, rank: "epic" },
    { id: "m500", icon: "🪙", name: "Prize Money", desc: "Have 500 coins.", stat: "coins", goal: 500, rank: "rare" },
  ],
  "Super Liquid Soccer": [
    { id: "w1", icon: "⚽", name: "First Win", desc: "Win a match.", stat: "wins", goal: 1, rank: "common" },
    { id: "w25", icon: "🥅", name: "Winning Streak", desc: "Win 25 matches.", stat: "wins", goal: 25, rank: "rare" },
    { id: "g100", icon: "🎯", name: "Goal Machine", desc: "Score 100 goals.", stat: "goals", goal: 100, rank: "rare" },
    { id: "ac", icon: "🏆", name: "Amateur Champion", desc: "Win the amateur cup.", stat: "cups", goal: 1, rank: "common" },
    { id: "pc", icon: "🥇", name: "Pro Champion", desc: "Win the pro cup.", stat: "cups2", goal: 1, rank: "epic" },
    { id: "gc", icon: "👑", name: "World Champion", desc: "Win the global cup.", stat: "cups3", goal: 1, rank: "legendary" },
  ],
  "Crazy Cattle 3D": [
    { id: "b1", icon: "🐑", name: "Baa-ttle Won", desc: "Beat a level.", stat: "beaten", goal: 1, rank: "common" },
    { id: "b3", icon: "🐄", name: "Stampede", desc: "Beat 3 levels.", stat: "beaten", goal: 3, rank: "epic" },
    { id: "w10", icon: "🏆", name: "Last Sheep Standing", desc: "Win 10 rounds.", stat: "wins", goal: 10, rank: "rare" },
  ],
  "Super Star Car": [
    { id: "r10", icon: "🏎️", name: "Racer", desc: "Finish 10 races.", stat: "races", goal: 10, rank: "common" },
    { id: "r100", icon: "🏁", name: "Veteran Racer", desc: "Finish 100 races.", stat: "races", goal: 100, rank: "rare" },
    { id: "c1", icon: "🥇", name: "Champion", desc: "Win a championship.", stat: "champ", goal: 1, rank: "rare" },
    { id: "c10", icon: "👑", name: "Superstar", desc: "Win 10 championships.", stat: "champ", goal: 10, rank: "epic" },
    { id: "t5", icon: "🏆", name: "Trophy Case", desc: "Earn 5 trophies.", stat: "trophy", goal: 5, rank: "rare" },
  ],
  "Vex 4": [
    { id: "l1", icon: "🟢", name: "First Act", desc: "Finish your first level.", stat: "levels", goal: 1, rank: "common" },
    { id: "l5", icon: "🧗", name: "Halfway Vexed", desc: "Finish 5 levels.", stat: "levels", goal: 5, rank: "rare" },
    { id: "l11", icon: "🏆", name: "Vex Champion", desc: "Finish every level.", stat: "levels", goal: 11, rank: "epic" },
    { id: "a10", icon: "⭐", name: "Achiever", desc: "Unlock 10 of Vex 4’s own achievements.", stat: "ach", goal: 10, rank: "rare" },
    { id: "d100", icon: "💀", name: "Persistent", desc: "Die 100 times.", stat: "deaths", goal: 100, rank: "common" },
  ],
  "Vex 6": [
    { id: "l1", icon: "🟢", name: "First Act", desc: "Finish your first level.", stat: "levels", goal: 1, rank: "common" },
    { id: "l5", icon: "🧗", name: "Getting Vexed", desc: "Finish 5 levels.", stat: "levels", goal: 5, rank: "rare" },
    { id: "l10", icon: "🏆", name: "Vex Six Pack", desc: "Finish every level.", stat: "levels", goal: 10, rank: "epic" },
    { id: "d100", icon: "💀", name: "Persistent", desc: "Die 100 times.", stat: "deaths", goal: 100, rank: "common" },
    { id: "d1000", icon: "☠️", name: "Vexation", desc: "Die 1,000 times.", stat: "deaths", goal: 1000, rank: "rare" },
  ],
  "Vex 7": [
    { id: "l1", icon: "🟢", name: "First Act", desc: "Finish your first level.", stat: "levels", goal: 1, rank: "common" },
    { id: "l5", icon: "🧗", name: "Getting Vexed", desc: "Finish 5 levels.", stat: "levels", goal: 5, rank: "rare" },
    { id: "l10", icon: "🏆", name: "Lucky Seven", desc: "Finish every level.", stat: "levels", goal: 10, rank: "epic" },
    { id: "d100", icon: "💀", name: "Persistent", desc: "Die 100 times.", stat: "deaths", goal: 100, rank: "common" },
    { id: "d1000", icon: "☠️", name: "Vexation", desc: "Die 1,000 times.", stat: "deaths", goal: 1000, rank: "rare" },
  ],
  "Vex X3M": [
    { id: "l5", icon: "🏃", name: "Speedy Stickman", desc: "Finish 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l15", icon: "⚡", name: "X3M Runner", desc: "Finish 15 levels.", stat: "levels", goal: 15, rank: "rare" },
    { id: "s45", icon: "⭐", name: "Star Chaser", desc: "Earn 45 stars.", stat: "stars", goal: 45, rank: "epic" },
    { id: "a5", icon: "🏅", name: "X3M Achiever", desc: "Unlock 5 of the game’s own achievements.", stat: "ach", goal: 5, rank: "rare" },
    { id: "all", icon: "🏆", name: "X3M Finisher", desc: "Finish all 16 levels.", stat: "levels", goal: 16, rank: "epic" },
  ],
  "Vex X3M 2": [
    { id: "l5", icon: "🏃", name: "Speedy Stickman", desc: "Finish 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l15", icon: "⚡", name: "X3M Runner", desc: "Finish 15 levels.", stat: "levels", goal: 15, rank: "rare" },
    { id: "s45", icon: "⭐", name: "Star Chaser", desc: "Earn 45 stars.", stat: "stars", goal: 45, rank: "epic" },
    { id: "a5", icon: "🏅", name: "X3M Achiever", desc: "Unlock 5 of the game’s own achievements.", stat: "ach", goal: 5, rank: "rare" },
    { id: "all", icon: "🏆", name: "X3M Finisher", desc: "Finish all 24 levels.", stat: "levels", goal: 24, rank: "epic" },
  ],
  "Wheelie Bike": [
    { id: "l5", icon: "🚲", name: "Wheelie Rookie", desc: "Set a record on 5 levels.", stat: "levels", goal: 5, rank: "common" },
    { id: "l15", icon: "🔥", name: "Wheelie Pro", desc: "Set a record on 15 levels.", stat: "levels", goal: 15, rank: "rare" },
    { id: "b3", icon: "🏍️", name: "Bike Collector", desc: "Unlock 3 bikes.", stat: "bikes", goal: 3, rank: "rare" },
    { id: "c500", icon: "🪙", name: "Coin Rider", desc: "Have 500 coins.", stat: "coins", goal: 500, rank: "common" },
  ],
  "Zombie Rush": [
    { id: "w3", icon: "🧟", name: "Zone Clear", desc: "Unlock 3 worlds (including hard modes).", stat: "worlds", goal: 3, rank: "common" },
    { id: "w6", icon: "💀", name: "Horde Breaker", desc: "Unlock 6 worlds.", stat: "worlds", goal: 6, rank: "rare" },
    { id: "w8", icon: "👑", name: "Apocalypse Survivor", desc: "Unlock all 8 worlds.", stat: "worlds", goal: 8, rank: "epic" },
    { id: "s5", icon: "🎭", name: "Survivor Squad", desc: "Unlock 5 heroes.", stat: "skins", goal: 5, rank: "rare" },
    { id: "s14", icon: "🦸", name: "Full Roster", desc: "Unlock all 14 heroes.", stat: "skins", goal: 14, rank: "legendary" },
  ],
  "Earn to Die 2": [
    { id: "lv2", icon: "🚚", name: "Next Stop", desc: "Reach the second level.", stat: "level", goal: 2, rank: "common" },
    { id: "lv4", icon: "🏙️", name: "Almost There", desc: "Reach the fourth level.", stat: "level", goal: 4, rank: "rare" },
    { id: "d20", icon: "📅", name: "Survivor", desc: "Survive 20 days.", stat: "day", goal: 20, rank: "common" },
    { id: "z100", icon: "🧟", name: "Road Kill", desc: "Hit 100 zombies in one run.", stat: "zombies", goal: 100, rank: "rare" },
    { id: "z500", icon: "💀", name: "Zombie Plough", desc: "Hit 500 zombies in one run.", stat: "zombies", goal: 500, rank: "epic" },
    { id: "dist", icon: "🏁", name: "Long Haul", desc: "Drive 10,000 m in one run.", stat: "dist", goal: 10000, rank: "epic" },
  ],
  "Plants vs. Zombies": [
    { id: "l5", icon: "🌻", name: "Sunflower Power", desc: "Reach level 1-5.", stat: "level", goal: 5, rank: "common" },
    { id: "l10", icon: "🌙", name: "Night Shift", desc: "Reach the night levels (2-1).", stat: "level", goal: 11, rank: "common" },
    { id: "l21", icon: "🏊", name: "Pool Party", desc: "Reach the pool levels (3-1).", stat: "level", goal: 21, rank: "rare" },
    { id: "l31", icon: "🌫️", name: "Into the Fog", desc: "Reach the fog levels (4-1).", stat: "level", goal: 31, rank: "rare" },
    { id: "l41", icon: "🏠", name: "Roof Defender", desc: "Reach the roof levels (5-1).", stat: "level", goal: 41, rank: "epic" },
    { id: "l50", icon: "👑", name: "Zombie Boss Slayer", desc: "Reach the final level (5-10).", stat: "level", goal: 50, rank: "legendary" },
  ],
  "Riddle Transfer 2": [
    { id: "cp2", icon: "🚌", name: "On the Way", desc: "Reach checkpoint 2.", stat: "cp", goal: 2, rank: "common" },
    { id: "cp4", icon: "🧩", name: "Puzzle Solver", desc: "Reach checkpoint 4.", stat: "cp", goal: 4, rank: "rare" },
    { id: "cp5", icon: "🎓", name: "Transferred Again", desc: "Reach the last checkpoint (5).", stat: "cp", goal: 5, rank: "epic" },
  ],
});
/* GENERATED-ACHIEVEMENTS-END */
for (const [g, defs] of Object.entries(HOOK_ACH)) for (const a of defs) if (!a.rank) a.rank = (HOOK_RANKS[g] || {})[a.id] || 'common';
const achDefs = game => GENERIC_ACH.concat(HOOK_ACH[game] || []);
// Drop the removed visit-based achievements from existing accounts.
(function dropVisitAch() {
  try {
  let n = 0;
  for (const games of Object.values(db.hookAch)) for (const got of Object.values(games)) for (const id of ['days3', 'days7', 'launch25']) if (got[id]) { delete got[id]; n++; }
  for (const games of Object.values(db.gstats)) for (const st of Object.values(games)) { delete st._launches; delete st._days; delete st._lastDay; }
  if (n) { console.log(`Removed ${n} visit achievement(s).`); saveDbSoon(); }
  } catch (e) { console.error("Startup cleanup skipped:", e.message); }
})();
function hookList(game, uid) {
  const defs = achDefs(game);
  const got = ((db.hookAch[uid] || {})[game]) || {}, st = ((db.gstats[uid] || {})[game]) || {}, r = rarity();
  return defs.map(a => {
    const o = { id: 'h:' + a.id, icon: a.icon, name: a.name, desc: a.desc, goal: a.goal, special: true, rank: a.rank, basic: !!a.basic,
      unlocked: got[a.id] || null, rarity: pct(((r.hooks[game] || {})[a.id]), r.players) };
    if (!o.unlocked && a.goal > 1) o.progress = Math.min(a.goal, st[a.stat] || 0);
    return o;
  });
}
function checkHookAch(uid, game) {
  const defs = achDefs(game);
  const st = ((db.gstats[uid] || {})[game]) || {}, all = db.hookAch[uid] || (db.hookAch[uid] = {}), got = all[game] || (all[game] = {});
  const fresh = [];
  for (const a of defs) if (!got[a.id] && (st[a.stat] || 0) >= a.goal) { got[a.id] = Date.now(); fresh.push('x:' + a.id + ':' + game); }
  if (fresh.length) { (db.achNew[uid] = db.achNew[uid] || []).push(...fresh); saveDb(); }
  return fresh;
}
const hookCount = uid => Object.values(db.hookAch[uid] || {}).reduce((n, g) => n + Object.keys(g).length, 0);

/* How many players have each achievement (cached for a minute). */
let rarityCache = null, rarityAt = 0;
function rarity() {
  if (rarityCache && Date.now() - rarityAt < 60e3) return rarityCache;
  const players = Math.max(1, Object.keys(db.users).length), general = {}, games = {};
  for (const u of Object.values(db.users)) {
    for (const id of Object.keys(db.ach[u.id] || {})) general[id] = (general[id] || 0) + 1;
    for (const [g, tiers] of Object.entries(db.gameAch[u.id] || {})) {
      const row = games[g] || (games[g] = { players: 0 });
      if (stats(u.id).perGame[g]) row.players++;
      for (const t of Object.keys(tiers)) row[t] = (row[t] || 0) + 1;
    }
  }
  const hooks = {};
  for (const u of Object.values(db.users)) for (const [g, a] of Object.entries(db.hookAch[u.id] || {})) {
    const row = hooks[g] || (hooks[g] = {}); for (const id of Object.keys(a)) row[id] = (row[id] || 0) + 1;
  }
  rarityCache = { players, general, games, hooks }; rarityAt = Date.now();
  return rarityCache;
}
const pct = (n, of) => Math.round(1000 * (n || 0) / Math.max(1, of)) / 10;
function tierList(game, got, sec) {
  const r = rarity();
  return GAME_TIERS.map(t => {
    const o = { id: t.id, icon: t.icon, name: t.name, desc: 'Play ' + game + ' for ' + t.label + '.', label: t.label, goal: t.goal, rank: t.rank,
      unlocked: got[t.id] || null, rarity: pct((r.games[game] || {})[t.id], r.players) };
    if (sec !== null && sec !== undefined && !o.unlocked) o.progress = Math.min(t.goal, Math.round(sec));
    return o;
  });
}
function gameList(uid, withProgress) {
  const st = stats(uid), all = db.gameAch[uid] || {}, r = rarity(), recent = {};
  for (const x of soc(uid).recent) recent[x.game] = x.at;
  const per = Object.assign({}, st.perGame);
  for (const g of Object.keys((db.gstats && db.gstats[uid]) || {})) if (!(g in per) && Object.keys(db.gstats[uid][g]).some(k => k[0] !== '_')) per[g] = 0;   // challenge progress before the first playtime ping
  return Object.entries(per).sort((a, b) => b[1] - a[1]).map(([game, sec]) => {
    const got = all[game] || {}, next = GAME_TIERS.find(t => !got[t.id]);
    return {
      name: game, seconds: Math.round(sec), lastPlayed: recent[game] || null,
      tiers: tierList(game, got, withProgress ? sec : null),
      special: hookList(game, uid),
      next: withProgress && next ? { name: next.name, goal: next.goal, progress: Math.min(next.goal, Math.round(sec)) } : null
    };
  });
}
function markActiveDay(uid, now) {
  const st = stats(uid), today = dayKey(now);
  if (st.lastDay === today) return false;
  st.streak = st.lastDay === dayKey(now - 864e5) ? st.streak + 1 : 1;
  st.best = Math.max(st.best, st.streak); st.days++; st.lastDay = today;
  return true;
}
function achList(uid, withProgress) {
  const st = stats(uid), got = db.ach[uid] || {};
  const list = ACHIEVEMENTS.map(a => {
    const o = { id: a.id, icon: a.icon, name: a.name, desc: a.desc, rank: a.rank, unlocked: got[a.id] || null, rarity: pct(rarity().general[a.id], rarity().players),
      goal: a.goal, fmt: a.fmt || null };
    if (withProgress && !o.unlocked) o.progress = Math.min(a.goal, a.stat(st, uid));
    return o;
  });
  const sup = db.support[uid];
  list.push({ id: 'supporter', icon: SUPPORTER_ACH.icon, name: SUPPORTER_ACH.name, desc: SUPPORTER_ACH.desc, rank: 'supporter', xp: SUPPORTER_XP,
    unlocked: isSupporter(uid) ? (sup.since || Date.now()) : null, goal: 1, fmt: null, rarity: pct(supporterCount(), rarity().players) });
  return list;
}
/* XP and levels. Each achievement gives XP by rarity. There are 50 levels; they are rescaled automatically so that
 * level 50 means every achievement for every game in versions.json is unlocked. */
const RANK_XP = { common: 100, rare: 250, epic: 500, legendary: 1000 };
const SUPPORTER_XP = 2500;
const MAX_LEVEL = 50;
let GAME_NAMES = null, LEVELS = null;                    // from versions.json (local copy, else GitHub)
const VERSIONS_URL = process.env.VERSIONS_URL || 'https://raw.githubusercontent.com/th3nu8/EaglercraftLauncher/main/versions.json';
function setGames(json) {
  try { const v = JSON.parse(json); const list = (v.games || v).map(g => g.name).filter(Boolean); if (list.length) { GAME_NAMES = list; LEVELS = null; } } catch (e) {}
}
function loadGames() {
  for (const f of [path.join(PUBLIC_DIR, 'versions.json'), path.join(__dirname, '..', 'versions.json')]) {
    try { setGames(fs.readFileSync(f, 'utf8')); if (GAME_NAMES) return; } catch (e) {}
  }
  if (typeof fetch === 'function') fetch(VERSIONS_URL).then(r => r.ok ? r.text() : '').then(setGames).catch(() => {});
}
loadGames(); setInterval(loadGames, 6 * 3600e3).unref();
const sumXp = list => list.reduce((n, a) => n + RANK_XP[a.rank], 0);
function totalXp() {
  const names = GAME_NAMES || [], perGame = sumXp(GAME_TIERS) + sumXp(GENERIC_ACH);
  let t = sumXp(ACHIEVEMENTS) + Math.max(names.length, 345) * perGame;
  for (const [g, defs] of Object.entries(HOOK_ACH)) t += sumXp(defs);
  return t;
}
/* Level curve: each level costs more than the last (roughly 1 : 60 from level 1 to 50), rounded to 50 XP. */
/* Levels are uncapped. XP to go from level L to L+1: 1,000 (levels 0-19), 2,000 (20-49), 3,000 (50-99), 5,000 after. */
function levelCost(l) { return l < 20 ? 1000 : l < 50 ? 2000 : l < 100 ? 3000 : 5000; }
function levels() { const out = []; for (let i = 0; i < 150; i++) out.push(levelCost(i)); return out; }
function achCount(uid) {
  return Object.keys(db.ach[uid] || {}).length + Object.values(db.gameAch[uid] || {}).reduce((n, g) => n + Object.keys(g).length, 0) + hookCount(uid);
}
function userXp(uid) {
  let xp = isSupporter(uid) ? SUPPORTER_XP : 0;
  for (const id of Object.keys(db.ach[uid] || {})) if (ACH_BY_ID[id]) xp += RANK_XP[ACH_BY_ID[id].rank];
  for (const tiers of Object.values(db.gameAch[uid] || {})) for (const id of Object.keys(tiers)) if (TIER_BY_ID[id]) xp += RANK_XP[TIER_BY_ID[id].rank];
  for (const [g, got] of Object.entries(db.hookAch[uid] || {})) { const defs = achDefs(g); for (const id of Object.keys(got)) { const a = defs.find(x => x.id === id); if (a) xp += RANK_XP[a.rank]; } }
  return xp;
}
function levelInfo(uid) {
  const xp = userXp(uid); let level = 0, left = xp;
  while (left >= levelCost(level)) { left -= levelCost(level); level++; }
  return { xp, level, maxLevel: null, into: left, need: levelCost(level) };
}
function statSummary(uid) {
  const st = stats(uid), top = Object.entries(st.perGame).sort((a, b) => b[1] - a[1])[0];
  return { playtime: Math.round(st.play), games: Object.keys(st.perGame).length, topGame: top ? { name: top[0], seconds: Math.round(top[1]) } : null,
    streak: st.lastDay === dayKey(Date.now()) || st.lastDay === dayKey(Date.now() - 864e5) ? st.streak : 0, bestStreak: st.best, daysActive: st.days,
    achievements: Object.keys(db.ach[uid] || {}).length, achievementsTotal: ACHIEVEMENTS.length,
    gameBadges: Object.values(db.gameAch[uid] || {}).reduce((n, g) => n + Object.keys(g).length, 0) + hookCount(uid),
    gameBadgesTotal: Object.keys(st.perGame).length * GAME_TIERS.length, level: levelInfo(uid) };
}
let lbCache = null;
const lastIngame = new Map(); // uid -> { game, at } for playtime counting

function messageRateLimited(uid) {
  const now = Date.now(); let h = msgHits.get(uid);
  if (!h || now - h.t > 60e3) { h = { t: now, n: 0 }; msgHits.set(uid, h); }
  return ++h.n > 30;
}

/* ---------------- Concord (the Mist desktop's chat app) ----------------
 * Servers with text channels, members and invites, plus live updates over long polling (works through the
 * Cloudflare tunnel). Friends' DMs use /api/messages; new DMs are announced here too. Everyone is in the
 * official "Panes Lounge"; site admins moderate it (and can delete messages anywhere). */
db.concord = db.concord || { servers: {}, msgs: {}, seq: 0, left: {} };
const CC = db.concord;
CC.left = CC.left || {};
const CC_MAX_MSGS = 400, CC_MAX_OWNED = 10, CC_MAX_JOINED = 100, CC_MAX_CHANNELS = 30, CC_LOUNGE = 'lounge';
const ccIdCache = new Map();
function ccUser(uid) { let u = ccIdCache.get(uid); if (!u || !db.users[u.name.toLowerCase()]) { u = userById(uid); if (u) ccIdCache.set(uid, u); } return u; }
function ccName(uid) { const u = ccUser(uid); return u ? u.name : 'Deleted player'; }
function ccChan(name, topic, readOnly) { return { id: crypto.randomBytes(6).toString('base64url'), name, topic: topic || '', readOnly: !!readOnly, created: Date.now() }; }
function ccCleanName(n, max) { return String(n || '').replace(/[\u0000-\u001f​-‏‪-‮]/g, '').replace(/\s+/g, ' ').trim().slice(0, max || 40); }
function ccChanName(n) { return String(n || '').toLowerCase().replace(/[^a-z0-9\-_ ]/g, '').trim().replace(/\s+/g, '-').slice(0, 30); }
(function ccLounge() {
  const L = CC.servers[CC_LOUNGE];
  if (L) { if (L.name === 'Mist Lounge') { L.name = 'Panes Lounge'; L.emoji = '🔷'; L.color = '#5b68f0'; } return; }   // the project is called Panes now
  CC.servers[CC_LOUNGE] = { id: CC_LOUNGE, name: 'Panes Lounge', emoji: '🔷', color: '#5b68f0', owner: null, official: true, created: Date.now(), members: {}, invites: {},
    channels: [ccChan('announcements', 'News from the Panes team', true), ccChan('general', 'Talk about anything'), ccChan('looking-for-group', 'Find people to play with'),
      ccChan('game-help', 'Stuck? Ask here'), ccChan('off-topic', 'Everything else')] };
})();
function ccRole(sv, user) {
  if (!sv || !user) return null;
  const m = sv.members[user.id];
  if (!m) return null;
  return sv.owner === user.id ? 'owner' : m.role || 'member';
}
function ccCanManage(sv, user) { const r = ccRole(sv, user); return r === 'owner' || r === 'admin' || isAdmin(user); }
function ccFindChannel(cid) {
  for (const sv of Object.values(CC.servers)) { const c = sv.channels.find(x => x.id === cid); if (c) return { sv, c }; }
  return null;
}
/* ---------------- Concord uploads: images and GIFs ----------------
   Files live in DATA_DIR/uploads under a random name and are deleted after UPLOAD_DAYS (7) days to
   save space; the messages stay and show "image expired". Uploads never sent are removed after an hour. */
const UPLOAD_DIR = path.join(DATA_DIR, 'uploads');
const UPLOAD_DAYS = Math.max(1, +process.env.UPLOAD_DAYS || 7);
const UPLOAD_LIMITS = {   // bytes
  image: +process.env.UPLOAD_MAX_IMAGE || 8 * 1048576, gif: +process.env.UPLOAD_MAX_GIF || 10 * 1048576,
  imageSupporter: +process.env.UPLOAD_MAX_IMAGE_SUPPORTER || 20 * 1048576, gifSupporter: +process.env.UPLOAD_MAX_GIF_SUPPORTER || 25 * 1048576
};
const UPLOAD_TOTAL_MAX = (+process.env.UPLOAD_TOTAL_GB || 5) * 1073741824;   // oldest files go first past this
const MAX_ATTACH = 4;
db.uploads = db.uploads || {};   // id -> { uid, ext, type, size, w, h, name, at, used }
try { fs.mkdirSync(UPLOAD_DIR, { recursive: true }); } catch (e) {}
function uploadLimits(uid) { const s = isSupporter(uid); return { image: s ? UPLOAD_LIMITS.imageSupporter : UPLOAD_LIMITS.image, gif: s ? UPLOAD_LIMITS.gifSupporter : UPLOAD_LIMITS.gif, count: MAX_ATTACH, days: UPLOAD_DAYS }; }
function sniffImage(b) {   // trust the bytes, not the browser's content type
  if (b.length > 8 && b[0] === 0x89 && b[1] === 0x50 && b[2] === 0x4e && b[3] === 0x47) return { ext: 'png', type: 'image/png', w: b.readUInt32BE(16), h: b.readUInt32BE(20) };
  if (b.length > 10 && b.toString('latin1', 0, 4) === 'GIF8') return { ext: 'gif', type: 'image/gif', w: b.readUInt16LE(6), h: b.readUInt16LE(8) };
  if (b.length > 3 && b[0] === 0xff && b[1] === 0xd8 && b[2] === 0xff) {
    let w = 0, h = 0;
    for (let i = 2; i < b.length - 9;) {   // walk the JPEG segments to the frame header
      if (b[i] !== 0xff) { i++; continue; }
      const mk = b[i + 1], len = b.readUInt16BE(i + 2);
      if (mk >= 0xc0 && mk <= 0xcf && mk !== 0xc4 && mk !== 0xc8 && mk !== 0xcc) { h = b.readUInt16BE(i + 5); w = b.readUInt16BE(i + 7); break; }
      i += 2 + len;
    }
    return { ext: 'jpg', type: 'image/jpeg', w, h };
  }
  if (b.length > 30 && b.toString('latin1', 0, 4) === 'RIFF' && b.toString('latin1', 8, 12) === 'WEBP') {
    const k = b.toString('latin1', 12, 16); let w = 0, h = 0;
    if (k === 'VP8X') { w = 1 + b.readUIntLE(24, 3); h = 1 + b.readUIntLE(27, 3); }
    else if (k === 'VP8 ') { w = b.readUInt16LE(26) & 0x3fff; h = b.readUInt16LE(28) & 0x3fff; }
    else if (k === 'VP8L') { const v = b.readUInt32LE(21); w = 1 + (v & 0x3fff); h = 1 + ((v >> 14) & 0x3fff); }
    return { ext: 'webp', type: 'image/webp', w, h };
  }
  return null;
}
function readRaw(req, limit) {
  return new Promise((res, rej) => {
    let size = 0; const chunks = [];
    req.on('data', c => { size += c.length; if (size > limit) { const e = new Error('too large'); e.tooLarge = true; rej(e); req.destroy(); } else chunks.push(c); });
    req.on('end', () => res(Buffer.concat(chunks))); req.on('error', rej);
  });
}
const uploadFile = u => path.join(UPLOAD_DIR, u.id + '.' + u.ext);
function attView(id) {
  const u = db.uploads[id];
  if (!u) return { id, expired: true };
  return { id, url: '/api/concord/file/' + id + '.' + u.ext, type: u.type, size: u.size, w: u.w || 0, h: u.h || 0, name: u.name || '', expires: u.at + UPLOAD_DAYS * 864e5 };
}
// the user's own, not-yet-sent uploads named in a message
function takeAttachments(uid, list) {
  if (!Array.isArray(list)) return [];
  const out = [];
  for (const id of list.slice(0, MAX_ATTACH)) { const u = db.uploads[String(id)]; if (u && u.uid === uid && !u.used) { u.used = Date.now(); out.push(String(id)); } }
  return out;
}
function deleteUpload(id) { const u = db.uploads[id]; if (!u) return; fs.promises.unlink(uploadFile(Object.assign({ id }, u))).catch(() => {}); delete db.uploads[id]; }
function cleanUploads() {
  const now = Date.now(), maxAge = UPLOAD_DAYS * 864e5; let n = 0, total = 0;
  for (const [id, u] of Object.entries(db.uploads)) {
    if (now - u.at > maxAge || (!u.used && now - u.at > 3600e3)) { deleteUpload(id); n++; } else total += u.size;
  }
  if (total > UPLOAD_TOTAL_MAX) {   // over the disk budget: drop the oldest first
    for (const [id, u] of Object.entries(db.uploads).sort((a, b) => a[1].at - b[1].at)) { if (total <= UPLOAD_TOTAL_MAX * 0.9) break; total -= u.size; deleteUpload(id); n++; }
  }
  // files left behind with no record (e.g. after a crash)
  fs.promises.readdir(UPLOAD_DIR).then(names => { for (const f of names) { const id = f.split('.')[0]; if (!db.uploads[id]) fs.promises.stat(path.join(UPLOAD_DIR, f)).then(st => { if (now - st.mtimeMs > 3600e3) fs.promises.unlink(path.join(UPLOAD_DIR, f)).catch(() => {}); }).catch(() => {}); } }).catch(() => {});
  if (n) { console.log('Deleted ' + n + ' old upload(s)'); saveDbSoon(); }
  return n;
}
setInterval(cleanUploads, 3600e3).unref();
setTimeout(cleanUploads, 20e3).unref();
const uploadHits = new Map();
function uploadRateLimited(uid) {   // 30 files / 10 minutes
  const now = Date.now(), h = (uploadHits.get(uid) || []).filter(t => now - t < 600e3);
  if (h.length >= 30) { uploadHits.set(uid, h); return true; }
  h.push(now); uploadHits.set(uid, h); return false;
}

function ccMsgView(m) {
  const r = m.reply ? (CC_reply(m)) : null;
  return { id: m.id, from: ccName(m.uid), text: m.text, at: m.at, edited: m.edited || null, reply: r, att: m.att && m.att.length ? m.att.map(attView) : undefined };
}
function CC_reply(m) { return m.reply ? { id: m.reply.id, from: ccName(m.reply.uid), text: m.reply.text } : null; }
function ccServerView(sv, user) {
  const msgs = CC.msgs;
  return { id: sv.id, name: sv.name, emoji: sv.emoji || '', color: sv.color || '#5865f2', official: !!sv.official, owner: sv.owner ? ccName(sv.owner) : null,
    role: ccRole(sv, user) || (isAdmin(user) ? 'admin' : 'member'), manage: ccCanManage(sv, user), members: Object.keys(sv.members).length,
    channels: sv.channels.map(c => { const l = msgs[c.id]; return { id: c.id, name: c.name, topic: c.topic, readOnly: !!c.readOnly, last: l && l.length ? l[l.length - 1].id : 0 }; }) };
}
// live updates: an event log, read by long-polling clients
const ccLog = []; let ccEvSeq = 0; const ccWaiters = new Map(), ccTyping = new Map();
function ccSees(ev, uid) {
  if (ev.to) return ev.to.includes(uid);
  if (ev.server) { const sv = CC.servers[ev.server]; return !!(sv && sv.members[uid]); }
  return false;
}
function ccEmit(aud, data) {
  const ev = Object.assign({ seq: ++ccEvSeq, data }, aud);
  ccLog.push(ev); if (ccLog.length > 4000) ccLog.splice(0, ccLog.length - 4000);
  for (const [uid, set] of ccWaiters) {
    if (!ccSees(ev, uid)) continue;
    for (const w of set) w.wake();
  }
}
function ccEventsFor(uid, cursor) {
  const out = [];
  for (let i = ccLog.length - 1; i >= 0 && ccLog[i].seq > cursor; i--) if (ccSees(ccLog[i], uid)) out.push(ccLog[i].data);
  return out.reverse();
}
function ccPoll(user, cursor, res) {
  const tooOld = ccLog.length && cursor < ccLog[0].seq - 1;
  if (!cursor || cursor > ccEvSeq || tooOld) return send(res, 200, { cursor: ccEvSeq, events: [], reset: !!cursor });
  const now = ccEventsFor(user.id, cursor);
  if (now.length) return send(res, 200, { cursor: ccEvSeq, events: now });
  let set = ccWaiters.get(user.id); if (!set) { set = new Set(); ccWaiters.set(user.id, set); }
  const w = { wake: () => { finish(); } };
  const timer = setTimeout(() => finish(), 25000);
  function finish() {
    clearTimeout(timer); set.delete(w); if (!set.size) ccWaiters.delete(user.id);
    if (res.writableEnded) return;
    send(res, 200, { cursor: ccEvSeq, events: ccEventsFor(user.id, cursor) });
  }
  set.add(w);
  res.on('close', () => { clearTimeout(timer); set.delete(w); if (!set.size) ccWaiters.delete(user.id); });
}
const ccHits = new Map();
function ccRateLimited(uid, n, ms) {
  const now = Date.now(); let h = ccHits.get(uid);
  if (!h || now - h.t > ms) { h = { t: now, n: 0 }; ccHits.set(uid, h); }
  return ++h.n > n;
}

/* ---------------- email notifications (opt-in) ----------------
 * Players add an email address in Settings › Notifications, confirm it from a link, and choose what they hear
 * about: direct messages, friend requests, Concord replies/@mentions (only while they're offline) and Panes
 * announcements. Emails are batched: at most one every MAIL_GAP minutes and MAIL_DAY_MAX a day per player,
 * and every email has a one-click unsubscribe link.
 * Sending needs an SMTP account (any provider: Gmail app password, Zoho, Resend, Brevo, your own server…),
 * given as environment variables or in mail.json next to server.js:
 *   { "smtp": "smtps://user:password@smtp.example.com:465", "from": "Panes <noreply@example.com>",
 *     "publicUrl": "https://infoforscholars.com" }
 * (smtp:// on port 587 upgrades with STARTTLS.) Env: SMTP_URL, MAIL_FROM, PUBLIC_URL. */
const mailNet = require('net'), mailTls = require('tls');
db.mail = db.mail || {};   // uid -> { addr, ok, tok, want: {dm, friend, mention, news}, base, last, day: {d, n}, q: [], vsent: [] }
const MAIL_KINDS = { dm: 'Direct messages', friend: 'Friend requests', mention: 'Concord replies and @mentions', news: 'Panes announcements' };
const MAIL_GAP = (+process.env.MAIL_GAP_MIN || 15) * 60e3, MAIL_DELAY = (process.env.MAIL_DELAY_MIN != null ? +process.env.MAIL_DELAY_MIN : 3) * 60e3, MAIL_DAY_MAX = 12;
function mailConfig() {
  let f = {}; try { f = JSON.parse(fs.readFileSync(path.join(__dirname, 'mail.json'), 'utf8')); } catch (e) {}
  const smtp = process.env.SMTP_URL || f.smtp || '', from = process.env.MAIL_FROM || f.from || '';
  return smtp && from ? { smtp, from, publicUrl: String(process.env.PUBLIC_URL || f.publicUrl || '').replace(/\/+$/, '') } : null;
}
const mailRec = uid => db.mail[uid] || null;
const validEmail = a => /^[^\s@<>()",;:\\]{1,64}@[a-z0-9-]+(\.[a-z0-9-]+)+$/i.test(a) && a.length <= 254;
function mailBase(rec) { const c = mailConfig(); return (c && c.publicUrl) || rec.base || ''; }
function mailEsc(s) { return String(s).replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[ch]); }

// A small SMTP client (implicit TLS on 465, or STARTTLS), so the server needs no extra packages.
function smtpSend(cfg, to, subject, text, html, extraHeaders) {
  return new Promise((resolve, reject) => {
    let u; try { u = new URL(cfg.smtp); } catch (e) { return reject(new Error('Bad SMTP URL')); }
    const secure = u.protocol === 'smtps:', host = u.hostname, port = +u.port || (secure ? 465 : 587);
    const local = host === 'localhost' || host === '127.0.0.1';
    let sock, buf = '', waiting = null, done = false;
    const fromAddr = (/<([^>]+)>/.exec(cfg.from) || [, cfg.from])[1].trim();
    function finish(err) { if (done) return; done = true; try { sock.end(); } catch (e) {} err ? reject(err) : resolve(); }
    function onData(d) {
      buf += d.toString('utf8');
      if (!waiting) return;
      // a reply is one or more "250-..." lines ending with a complete "250 ..." line
      const lines = buf.split(/\r?\n/);
      for (let i = 0; i < lines.length - 1; i++) {
        if (!/^\d{3}[ -]?/.test(lines[i])) continue;
        if (lines[i][3] === '-') continue;
        const reply = lines.slice(0, i + 1);
        buf = lines.slice(i + 1).join('\r\n');
        const w = waiting; waiting = null;
        return w({ code: +lines[i].slice(0, 3), text: reply.map(l => l.slice(4)).join('\n') });
      }
    }
    function read() { return new Promise(r => { waiting = r; onData(Buffer.alloc(0)); }); }
    async function cmd(line, ok) {
      if (line !== null) sock.write(line + '\r\n');
      const r = await read();
      if (!(ok || [250]).includes(r.code)) throw new Error('SMTP ' + r.code + ' ' + r.text.split('\n')[0]);
      return r;
    }
    function attach(s) { sock = s; s.setTimeout(30000, () => finish(new Error('SMTP timed out'))); s.on('data', onData); s.on('error', e => finish(e)); }
    (async () => {
      attach(secure ? mailTls.connect({ host, port, servername: host }) : mailNet.connect({ host, port }));
      await cmd(null, [220]);
      let ehlo = await cmd('EHLO panes.local');
      if (!secure) {
        if (/STARTTLS/i.test(ehlo.text)) {
          await cmd('STARTTLS', [220]);
          sock.removeAllListeners('data'); buf = '';
          await new Promise((res2, rej2) => { const t = mailTls.connect({ socket: sock, servername: host }, res2); t.on('error', rej2); attach(t); });
          ehlo = await cmd('EHLO panes.local');
        } else if (!local && !process.env.SMTP_ALLOW_PLAIN) throw new Error('The SMTP server doesn’t offer STARTTLS (use smtps:// on port 465)');
      }
      if (u.username) {
        const user = decodeURIComponent(u.username), pass = decodeURIComponent(u.password);
        if (/AUTH[ =][^\n]*PLAIN/i.test(ehlo.text)) await cmd('AUTH PLAIN ' + Buffer.from('\0' + user + '\0' + pass).toString('base64'), [235]);
        else { await cmd('AUTH LOGIN', [334]); await cmd(Buffer.from(user).toString('base64'), [334]); await cmd(Buffer.from(pass).toString('base64'), [235]); }
      }
      await cmd('MAIL FROM:<' + fromAddr + '>');
      await cmd('RCPT TO:<' + to + '>', [250, 251]);
      await cmd('DATA', [354]);
      const b = 'b' + crypto.randomBytes(12).toString('hex'), enc = s => '=?UTF-8?B?' + Buffer.from(s).toString('base64') + '?=';
      const b64 = s => Buffer.from(s).toString('base64').replace(/.{76}/g, '$&\r\n');
      const head = Object.assign({ From: cfg.from, To: to, Subject: enc(subject), Date: new Date().toUTCString(),
        'Message-ID': '<' + crypto.randomBytes(12).toString('hex') + '@' + (fromAddr.split('@')[1] || 'panes') + '>', 'MIME-Version': '1.0',
        'Content-Type': 'multipart/alternative; boundary="' + b + '"' }, extraHeaders || {});
      const msg = Object.keys(head).map(k => k + ': ' + head[k]).join('\r\n') + '\r\n\r\n' +
        '--' + b + '\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Transfer-Encoding: base64\r\n\r\n' + b64(text) + '\r\n' +
        '--' + b + '\r\nContent-Type: text/html; charset=utf-8\r\nContent-Transfer-Encoding: base64\r\n\r\n' + b64(html) + '\r\n--' + b + '--';
      await cmd(msg.replace(/^\./gm, '..') + '\r\n.');
      sock.write('QUIT\r\n'); finish();
    })().catch(finish);
  });
}
function mailLinks(uid, rec) {
  const base = mailBase(rec), q = '?u=' + encodeURIComponent(uid) + '&t=' + rec.tok;
  return { open: base + '/panes/', stop: base + '/email/stop' + q, verify: base + '/email/verify' + q };
}
function mailHtml(title, bodyHtml, links, footer) {
  return '<!doctype html><html><body style="margin:0;background:#f1f3f7;font:15px/1.5 -apple-system,Segoe UI,Roboto,sans-serif;color:#1f2430">' +
    '<div style="max-width:520px;margin:0 auto;padding:28px 18px"><div style="font-weight:800;font-size:18px;color:#5b68f0;margin-bottom:14px">◭ Panes</div>' +
    '<div style="background:#fff;border-radius:12px;padding:22px 24px"><h2 style="margin:0 0 12px;font-size:19px">' + mailEsc(title) + '</h2>' + bodyHtml +
    '<p style="margin:20px 0 0"><a href="' + mailEsc(links.open) + '" style="display:inline-block;background:#5b68f0;color:#fff;text-decoration:none;font-weight:600;padding:10px 18px;border-radius:8px">Open Panes</a></p></div>' +
    '<p style="font-size:12px;color:#6b7280;margin:14px 4px">' + footer + '</p></div></body></html>';
}
async function sendVerify(uid) {
  const cfg = mailConfig(), rec = mailRec(uid), u = userById(uid);
  if (!cfg || !rec || !u) return false;
  const L = mailLinks(uid, rec);
  const text = 'Hi ' + u.name + ',\n\nConfirm this address to get Panes email notifications:\n' + L.verify + '\n\nIf you didn’t ask for this, ignore this email and you won’t hear from us.';
  const html = mailHtml('Confirm your email', '<p>Hi ' + mailEsc(u.name) + ', confirm this address to get Panes email notifications.</p>' +
    '<p><a href="' + mailEsc(L.verify) + '" style="color:#5b68f0;font-weight:600">Confirm my email</a></p>', { open: L.verify }, 'If you didn’t ask for this, ignore this email and you won’t hear from us.');
  await smtpSend(cfg, rec.addr, 'Confirm your email for Panes', text, html.replace('>Open Panes<', '>Confirm<'));
  return true;
}
// Something happened that a player may want an email about. Only kept if they opted in and are offline.
function mailQueue(uid, kind, item) {
  const rec = mailRec(uid);
  if (!rec || !rec.ok || !rec.want || !rec.want[kind] || !mailConfig()) return;
  if (kind !== 'news' && presenceOf(uid).state !== 'offline') return;
  rec.q = rec.q || [];
  if (rec.q.length >= 60) rec.q.shift();
  rec.q.push(Object.assign({ k: kind, at: Date.now() }, item));
  saveDbSoon();
}
let mailBusy = false;
async function mailTick() {
  const cfg = mailConfig(); if (!cfg || mailBusy) return;
  mailBusy = true;
  try {
    const now = Date.now(), today = new Date().toISOString().slice(0, 10);
    for (const [uid, rec] of Object.entries(db.mail)) {
      if (!rec.ok || !rec.q || !rec.q.length) continue;
      const u = userById(uid); if (!u) { delete db.mail[uid]; continue; }
      if (now - (rec.last || 0) < MAIL_GAP || now - rec.q[0].at < MAIL_DELAY) continue;
      if (rec.day && rec.day.d === today && rec.day.n >= MAIL_DAY_MAX) continue;
      // drop whatever they've seen since: read DMs, handled friend requests, anything before they came back
      const seen = presenceOf(uid).state !== 'offline' ? now : (soc(uid).lastSeen || 0);
      const me = soc(uid);
      const items = rec.q.filter(x => x.k === 'news' || (x.at > seen &&
        (x.k !== 'dm' || unreadFrom(uid, x.from) > 0) && (x.k !== 'friend' || me.incoming.includes(x.from))));
      rec.q = [];
      if (!items.length) { saveDbSoon(); continue; }
      const dms = {}, friends = [], mentions = [], news = [];
      for (const x of items) {
        if (x.k === 'dm') (dms[x.from] = dms[x.from] || []).push(x);
        else if (x.k === 'friend') { if (!friends.includes(x.from)) friends.push(x.from); }
        else if (x.k === 'mention') mentions.push(x); else if (x.k === 'news') news.push(x);
      }
      const t = [], h = [], line = (plain, rich) => { t.push(plain); h.push('<p style="margin:0 0 10px">' + rich + '</p>'); };
      const quote = s => s ? ' “' + String(s).slice(0, 140) + (String(s).length > 140 ? '…' : '') + '”' : '';
      const dmCount = Object.values(dms).reduce((n, l) => n + l.length, 0);
      for (const [from, l] of Object.entries(dms)) {
        const last = l[l.length - 1].text || (l[l.length - 1].att ? '(image)' : '');
        line(ccName(from) + ' sent you ' + (l.length > 1 ? l.length + ' messages' : 'a message') + ':' + quote(last),
          '<b>' + mailEsc(ccName(from)) + '</b> sent you ' + (l.length > 1 ? l.length + ' messages' : 'a message') + (last ? ': <span style="color:#4b5563">' + mailEsc(quote(last)) + '</span>' : ''));
      }
      for (const f of friends) line(ccName(f) + ' sent you a friend request.', '<b>' + mailEsc(ccName(f)) + '</b> sent you a friend request.');
      for (const m of mentions.slice(-5)) line(ccName(m.from) + (m.reply ? ' replied to you' : ' mentioned you') + ' in #' + m.chan + ' (' + m.server + '):' + quote(m.text),
        '<b>' + mailEsc(ccName(m.from)) + '</b> ' + (m.reply ? 'replied to you' : 'mentioned you') + ' in <b>#' + mailEsc(m.chan) + '</b> · ' + mailEsc(m.server) + ': <span style="color:#4b5563">' + mailEsc(quote(m.text)) + '</span>');
      if (mentions.length > 5) line('…and ' + (mentions.length - 5) + ' more in Concord.', '…and ' + (mentions.length - 5) + ' more in Concord.');
      for (const n of news) line('Announcement: ' + n.text, '📣 <b>Announcement:</b> ' + mailEsc(n.text));
      const parts = [];
      if (dmCount) parts.push(dmCount + ' new message' + (dmCount > 1 ? 's' : ''));
      if (friends.length) parts.push(friends.length + ' friend request' + (friends.length > 1 ? 's' : ''));
      if (mentions.length) parts.push(mentions.length + ' Concord mention' + (mentions.length > 1 ? 's' : ''));
      const subject = parts.length ? parts.join(', ').replace(/^./, c => c.toUpperCase()) + ' on Panes' : 'News from Panes';
      const L = mailLinks(uid, rec);
      const foot = 'You get these because you turned on email notifications in Panes (Settings › Notifications). ';
      try {
        await smtpSend(cfg, rec.addr, subject, 'Hi ' + u.name + ',\n\n' + t.join('\n') + '\n\nOpen Panes: ' + L.open + '\n\n' + foot + 'Unsubscribe: ' + L.stop,
          mailHtml(subject, h.join(''), L, mailEsc(foot) + '<a href="' + mailEsc(L.stop) + '" style="color:#6b7280">Unsubscribe</a>'),
          { 'List-Unsubscribe': '<' + L.stop + '>', 'List-Unsubscribe-Post': 'List-Unsubscribe=One-Click' });
        rec.last = now; rec.day = rec.day && rec.day.d === today ? { d: today, n: rec.day.n + 1 } : { d: today, n: 1 };
      } catch (e) { console.error('mail to ' + u.name + ': ' + e.message); rec.last = now; }
      saveDbSoon();
    }
  } finally { mailBusy = false; }
}
setInterval(() => { mailTick().catch(e => console.error('mail: ' + e.message)); }, +process.env.MAIL_TICK_MS || 30e3).unref();
function mailView(uid) {
  const rec = mailRec(uid) || {};
  const want = {}; for (const k of Object.keys(MAIL_KINDS)) want[k] = !!(rec.want && rec.want[k]);
  return { configured: !!mailConfig(), addr: rec.addr || '', verified: !!rec.ok, want, kinds: MAIL_KINDS };
}
const mailPage = (title, text, form) => '<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>' + mailEsc(title) + ' · Panes</title>' +
  '<body style="margin:0;min-height:100vh;display:grid;place-items:center;background:#0f1117;color:#e6e8ee;font:16px/1.5 system-ui,-apple-system,sans-serif;text-align:center;padding:20px">' +
  '<div style="max-width:440px"><div style="font-size:40px">◭</div><h2>' + mailEsc(title) + '</h2><p style="color:#9aa1ad">' + text + '</p>' + (form || '') + '</div>';
// /email/verify and /email/stop: a button confirms (so email scanners opening the link don't act on it)
async function serveEmailLink(req, res, p, url) {
  const uid = url.searchParams.get('u') || '', tok = url.searchParams.get('t') || '', rec = mailRec(uid);
  const html = (s, b) => { res.writeHead(s, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store', 'Referrer-Policy': 'no-referrer' }); res.end(b); };
  const good = rec && tok && rec.tok && tok.length === rec.tok.length && crypto.timingSafeEqual(Buffer.from(tok), Buffer.from(rec.tok));
  if (!good) return html(404, mailPage('Link expired', 'This link is no longer valid. You can manage email notifications in Panes, under Settings › Notifications.'));
  const verify = p === '/email/verify';
  if (req.method === 'POST') {
    if (verify) { rec.ok = true; rec.q = []; } else { rec.want = {}; rec.q = []; }
    await saveDb();
    return html(200, verify ? mailPage('Email confirmed', 'You’ll get the Panes notifications you picked at ' + mailEsc(rec.addr) + '. Change them any time in Settings › Notifications.')
      : mailPage('Unsubscribed', 'You won’t get any more Panes emails at ' + mailEsc(rec.addr) + '. You can turn them back on in Settings › Notifications.'));
  }
  const btn = '<form method="post"><button style="font:inherit;font-weight:600;color:#fff;background:#5b68f0;border:0;border-radius:9px;padding:11px 22px;cursor:pointer">' + (verify ? 'Confirm my email' : 'Unsubscribe') + '</button></form>';
  return html(200, verify ? mailPage('Confirm your email', 'Get Panes notifications at ' + mailEsc(rec.addr) + '?', btn) : mailPage('Unsubscribe from Panes emails?', 'Stop all Panes notification emails to ' + mailEsc(rec.addr) + '.', btn));
}

/* ---------------- Panes Minecraft tickets ----------------
 * The secret is shared with the PanesAuth plugin on the Eaglercraft server (server/eaglermc-setup.sh copies
 * it there). It's made on first start so the setup script can find it. */
const MC_SECRET_FILE = path.join(DATA_DIR, 'mc-ticket.secret');
let mcSecretCache = null;
function mcSecret() {
  if (mcSecretCache) return mcSecretCache;
  try { mcSecretCache = fs.readFileSync(MC_SECRET_FILE, 'utf8').trim(); } catch (e) {}
  if (!mcSecretCache) {
    mcSecretCache = crypto.randomBytes(32).toString('hex');
    try { fs.mkdirSync(DATA_DIR, { recursive: true }); fs.writeFileSync(MC_SECRET_FILE, mcSecretCache + '\n', { mode: 0o640 }); } catch (e) { console.error('mc ticket secret: ' + e.message); }
  }
  return mcSecretCache;
}
mcSecret();

/* Panes Minecraft achievements: Paper (same machine) keeps each player's progress in <world>/stats/<uuid>.json
 * (1.8 achievements) and <world>/advancements/<uuid>.json (1.12 advancements), and its usercache.json maps names
 * to those UUIDs. Every 30s, files that changed are read and counted toward the player's Eaglercraft achievements
 * in Mist, the same as single-player ones (advancements map to them as in launcher/hooks.js). Paper writes the
 * files when it autosaves (every 5 minutes) and when a player leaves. */
const MC_ADV = { 'minecraft:story/root': 'mineWood', 'minecraft:story/mine_stone': 'buildPickaxe', 'minecraft:story/upgrade_tools': 'buildBetterPickaxe',
  'minecraft:story/smelt_iron': 'acquireIron', 'minecraft:adventure/kill_a_mob': 'killEnemy', 'minecraft:husbandry/breed_an_animal': 'breedCow',
  'minecraft:story/mine_diamond': 'diamonds', 'minecraft:story/enter_the_nether': 'portal', 'minecraft:nether/return_to_sender': 'ghast',
  'minecraft:nether/obtain_blaze_rod': 'blazeRod', 'minecraft:nether/brew_potion': 'potion', 'minecraft:story/enchant_item': 'enchantments',
  'minecraft:adventure/sniper_duel': 'snipeSkeleton', 'minecraft:story/enter_the_end': 'theEnd', 'minecraft:end/kill_dragon': 'theEnd2' };
const MC_PAPER_DIR = process.env.MC_PAPER_DIR || '/opt/eaglermc/paper';
const mcStatsSeen = {};
let mcStatsWarned = false;
function sweepMcStats() {
  let cache, world = 'world';
  try { cache = JSON.parse(fs.readFileSync(path.join(MC_PAPER_DIR, 'usercache.json'), 'utf8')); } catch (e) {
    if (e.code === 'EACCES' && !mcStatsWarned) { mcStatsWarned = true; console.error('Panes Minecraft achievements: can\'t read ' + MC_PAPER_DIR + ' (' + e.message + ')'); }
    return;
  }
  try { const m = /^level-name=(.+)$/m.exec(fs.readFileSync(path.join(MC_PAPER_DIR, 'server.properties'), 'utf8')); if (m && m[1].trim()) world = m[1].trim(); } catch (e) {}
  if (!Array.isArray(cache) || !HOOK_ACH.Eaglercraft) return;
  const uuidOf = new Map(cache.map(e => [String(e.name || '').toLowerCase(), String(e.uuid || '')]));
  const allowed = new Set(HOOK_ACH.Eaglercraft.map(a => a.stat));
  // Minecraft names are Panes names cut to 16 characters (as PanesAuth does); skip any two users that would share one
  const mcName = n => String(n).slice(0, 16).toLowerCase(), taken = {};
  for (const u of Object.values(db.users)) taken[mcName(u.name)] = (taken[mcName(u.name)] || 0) + 1;
  for (const u of Object.values(db.users)) {
    const key = mcName(u.name), uuid = uuidOf.get(key);
    if (!uuid || taken[key] > 1 || !/^[0-9a-f-]{32,36}$/i.test(uuid)) continue;
    let changed = false, st = null;
    const earn = stat => {
      if (!allowed.has(stat)) return;
      if (!st) { const all = db.gstats[u.id] || (db.gstats[u.id] = {}); st = all.Eaglercraft || (all.Eaglercraft = {}); }
      if (!(st[stat] >= 1)) { st[stat] = 1; changed = true; }
    };
    for (const kind of ['stats', 'advancements']) {
      const f = path.join(MC_PAPER_DIR, world, kind, uuid + '.json');
      let mt; try { mt = fs.statSync(f).mtimeMs; } catch (e) { continue; }
      if (mcStatsSeen[f] === mt) continue;
      mcStatsSeen[f] = mt;
      let j; try { j = JSON.parse(fs.readFileSync(f, 'utf8')); } catch (e) { continue; }
      for (const [k, v] of Object.entries(j)) {
        if (kind === 'advancements') { if (MC_ADV[k] && v && v.done) earn(MC_ADV[k]); continue; }
        const m = /^achievement\.(.+)$/.exec(k);
        if (m && Number(v) > 0) earn(m[1]);
      }
    }
    if (changed) { saveDbSoon(); checkHookAch(u.id, 'Eaglercraft'); }
  }
}
if (fs.existsSync(MC_PAPER_DIR)) { setTimeout(sweepMcStats, 5000); setInterval(sweepMcStats, 30e3); }

/* ---------------- Panes Chess ----------------
 * Online chess between anyone on Panes: quick matches (matchmaking by time control), challenges to a named player,
 * rematches, clocks, draws, resigning and an Elo rating with a leaderboard. Every move is checked on the server with
 * the same rules file the app uses (launcher/chess-rules.js). The app keeps one long-poll open (/api/chess/poll)
 * and gets its whole view back whenever something that concerns the player changes. */
let chessRulesLib = null;
function chessRules() {
  if (chessRulesLib) return chessRulesLib;
  const load = file => { try { return require(file); } catch (e) { return null; } };
  chessRulesLib = load(path.join(__dirname, 'chess-rules.js')) || load(path.join(__dirname, '..', 'launcher', 'chess-rules.js'));
  if (!chessRulesLib) {   // only server.js was copied: use the server's own copy of the repo
    try {
      const src = require('child_process').execFileSync('git', ['--git-dir', PANES_GIT, 'show', 'HEAD:launcher/chess-rules.js'], { maxBuffer: 1 << 20, timeout: 10000 }).toString();
      const m = { exports: {} }; new Function('module', 'exports', src)(m, m.exports); chessRulesLib = m.exports;
    } catch (e) { console.error('Panes Chess: can\'t find launcher/chess-rules.js (' + e.message + ')'); }
  }
  return chessRulesLib;
}
db.chess = db.chess || {};
const CH = db.chess;
CH.seq = CH.seq || 0; CH.games = CH.games || {}; CH.challenges = CH.challenges || {}; CH.ratings = CH.ratings || {};
const CHESS_TC = { '3+2': [180e3, 2e3], '5+0': [300e3, 0], '10+0': [600e3, 0], '15+10': [900e3, 10e3], 'untimed': null };
const CHESS_FIRST_MOVE_MS = 60e3, CHESS_UNTIMED_MOVE_MS = 7 * 864e5, CHESS_UNTIMED_FIRST_MS = 3 * 864e5;
const chessWaiters = new Map(), chessVer = new Map(), chessSeeks = new Map(), chessLastPoll = new Map();
const chessOpp = c => c === 'w' ? 'b' : 'w';
function chessRating(uid) { return CH.ratings[uid] || (CH.ratings[uid] = { r: 1200, n: 0, w: 0, l: 0, d: 0 }); }
function chessWake(uid) {
  chessVer.set(uid, (chessVer.get(uid) || 0) + 1);
  const set = chessWaiters.get(uid); if (set) for (const w of [...set]) w.wake();
}
function chessActiveTimed(uid) { return Object.values(CH.games).find(g => g.status === 'active' && g.tc && (g.w === uid || g.b === uid)); }
function chessClockNow(g, now) {   // remaining time on each clock right now
  const c = { w: g.clock.w, b: g.clock.b };
  if (g.tc && g.status === 'active' && g.moves.length >= 2) c[g.moves.length % 2 ? 'b' : 'w'] -= now - g.turnAt;
  return c;
}
function chessNewGame(white, black, tc, rematchOf) {
  const t = CHESS_TC[tc], now = Date.now();
  const g = { id: 'g' + (++CH.seq) + crypto.randomBytes(3).toString('hex'), w: white, b: black, tc: t ? tc : null,
    moves: [], sans: [], clock: { w: t ? t[0] : 0, b: t ? t[0] : 0 }, turnAt: now, started: now, updated: now,
    status: 'active', result: null, reason: null, drawOffer: null, rematchOf: rematchOf || null };
  CH.games[g.id] = g;
  // starting a timed game withdraws the players' other timed challenges (one timed game at a time)
  for (const uid of [white, black]) {
    chessSeeks.delete(uid);
    if (t) for (const [id, ch] of Object.entries(CH.challenges)) if (ch.tc !== 'untimed' && ch.from === uid) { delete CH.challenges[id]; chessWake(ch.to); }
  }
  saveDbSoon(); chessWake(white); chessWake(black);
  return g;
}
function chessEnd(g, result, reason) {
  if (g.status !== 'active') return;
  g.status = 'over'; g.result = result; g.reason = reason; g.drawOffer = null; g.updated = Date.now();
  if (reason !== 'aborted') {   // Elo: K 40 for a player's first 20 games, then 20
    const a = chessRating(g.w), b = chessRating(g.b), sa = result === '1-0' ? 1 : result === '0-1' ? 0 : 0.5;
    const ea = 1 / (1 + Math.pow(10, (b.r - a.r) / 400));
    const ka = a.n < 20 ? 40 : 20, kb = b.n < 20 ? 40 : 20;
    const da = Math.round(ka * (sa - ea)), dbb = Math.round(kb * ((1 - sa) - (1 - ea)));
    a.r += da; b.r += dbb; a.n++; b.n++;
    if (sa === 1) { a.w++; b.l++; } else if (sa === 0) { a.l++; b.w++; } else { a.d++; b.d++; }
    g.ratingChange = { w: da, b: dbb };
  }
  saveDbSoon(); chessWake(g.w); chessWake(g.b);
}
function chessCheckTime(g, now) {   // flags, and games where nobody made their first move
  if (g.status !== 'active') return;
  const turn = g.moves.length % 2 ? 'b' : 'w';
  if (g.moves.length < 2) {
    if (now - g.turnAt > (g.tc ? CHESS_FIRST_MOVE_MS : CHESS_UNTIMED_FIRST_MS)) chessEnd(g, null, 'aborted');
    return;
  }
  if (!g.tc) { if (now - g.turnAt > CHESS_UNTIMED_MOVE_MS) chessEnd(g, turn === 'w' ? '0-1' : '1-0', 'timeout'); return; }
  if (chessClockNow(g, now)[turn] <= 0) {
    g.clock[turn] = 0;
    // out of time, but a draw if the other side can't possibly checkmate
    const R = chessRules(), game = R && R.Game.replay(g.moves), s = game && game.s;
    let canMate = true;
    if (s) {   // the other side has only a king, or a king and one bishop or knight
      const them = chessOpp(turn), theirs = s.b.filter(x => x && R.color(x) === them && x.toUpperCase() !== 'K');
      canMate = !(theirs.length === 0 || (theirs.length === 1 && /[bn]/i.test(theirs[0])));
    }
    chessEnd(g, !canMate ? '1/2-1/2' : turn === 'w' ? '0-1' : '1-0', !canMate ? 'timeout-draw' : 'timeout');
  }
}
setInterval(() => {
  const now = Date.now();
  for (const g of Object.values(CH.games)) chessCheckTime(g, now);
  // matchmaking seeks from players who stopped polling go away
  for (const [uid, s] of chessSeeks) if (now - (chessLastPoll.get(uid) || 0) > 45e3 && !chessWaiters.has(uid)) { chessSeeks.delete(uid); chessWake(uid); }
  // tidy: finished games after 30 days, challenges after 2 days
  for (const [id, g] of Object.entries(CH.games)) if (g.status === 'over' && now - g.updated > 30 * 864e5) delete CH.games[id];
  for (const [id, c] of Object.entries(CH.challenges)) if (now - c.at > 2 * 864e5) { delete CH.challenges[id]; chessWake(c.from); chessWake(c.to); }
}, 1000);
function chessPlayer(uid) { const u = userById(uid); const r = chessRating(uid); return { name: u ? u.name : '?', rating: r.r, look: lookOf(uid) }; }
function chessGameView(g, uid, now) {
  const v = { id: g.id, white: chessPlayer(g.w), black: chessPlayer(g.b), you: g.w === uid ? 'w' : 'b', tc: g.tc || 'untimed',
    moves: g.moves, sans: g.sans, clock: chessClockNow(g, now), running: !!(g.tc && g.status === 'active' && g.moves.length >= 2),
    status: g.status, result: g.result, reason: g.reason, drawOffer: g.drawOffer, started: g.started, updated: g.updated, ratingChange: g.ratingChange || null, rematchOf: g.rematchOf || null };
  if (g.status === 'active' && g.moves.length < 2) v.firstMoveBy = g.turnAt + (g.tc ? CHESS_FIRST_MOVE_MS : CHESS_UNTIMED_FIRST_MS);
  if (g.status === 'over') {
    const re = Object.values(CH.challenges).find(c => c.rematch === g.id);
    if (re) v.rematch = re.from === uid ? 'sent' : 'received';
  }
  return v;
}
function chessChallengeView(c) { return { id: c.id, from: chessPlayer(c.from), to: chessPlayer(c.to), tc: c.tc, color: c.color, at: c.at, rematch: !!c.rematch }; }
function chessView(uid) {
  const now = Date.now(), mine = Object.values(CH.games).filter(g => g.w === uid || g.b === uid);
  const active = mine.filter(g => g.status === 'active').sort((a, b) => b.updated - a.updated);
  const done = mine.filter(g => g.status === 'over').sort((a, b) => b.updated - a.updated).slice(0, 12);
  const chs = Object.values(CH.challenges);
  const r = chessRating(uid);
  return { ver: chessVer.get(uid) || 0, now, me: { name: (userById(uid) || {}).name, rating: r.r, played: r.n, won: r.w, lost: r.l, drawn: r.d },
    games: active.concat(done).map(g => chessGameView(g, uid, now)),
    incoming: chs.filter(c => c.to === uid).map(chessChallengeView), outgoing: chs.filter(c => c.from === uid).map(chessChallengeView),
    seeking: chessSeeks.has(uid) ? chessSeeks.get(uid).tc : null,
    seekers: [...chessSeeks.values()].reduce((o, s) => { o[s.tc] = (o[s.tc] || 0) + 1; return o; }, {}) };
}
function chessPoll(uid, since, res) {
  chessLastPoll.set(uid, Date.now());
  if ((chessVer.get(uid) || 0) !== since) return send(res, 200, chessView(uid));
  let set = chessWaiters.get(uid); if (!set) { set = new Set(); chessWaiters.set(uid, set); }
  const w = { wake: () => finish() }, timer = setTimeout(() => finish(), 25000);
  function finish() {
    clearTimeout(timer); set.delete(w); if (!set.size) chessWaiters.delete(uid);
    chessLastPoll.set(uid, Date.now());
    if (!res.writableEnded) send(res, 200, chessView(uid));
  }
  set.add(w);
  res.on('close', () => { clearTimeout(timer); set.delete(w); if (!set.size) chessWaiters.delete(uid); });
}
function chessAccept(c) {
  delete CH.challenges[c.id];
  const color = c.color === 'w' || c.color === 'b' ? c.color : (crypto.randomInt(2) ? 'w' : 'b');
  const white = color === 'w' ? c.from : c.to, black = color === 'w' ? c.to : c.from;
  return chessNewGame(white, black, c.tc, c.rematch || null);
}
async function chessRoute(req, res, p, user) {
  chessLastPoll.set(user.id, Date.now());   // any chess request counts as being around (matchmaking)
  if (req.method === 'GET' && p === '/api/chess/leaderboard') {
    const rows = Object.entries(CH.ratings).filter(([, r]) => r.n > 0).map(([uid, r]) => ({ uid, r })).sort((a, b) => b.r.r - a.r.r);
    const me = rows.findIndex(x => x.uid === user.id);
    return send(res, 200, { top: rows.slice(0, 25).map((x, i) => { const u = userById(x.uid); return { rank: i + 1, name: u ? u.name : '?', rating: x.r.r, played: x.r.n, won: x.r.w, look: lookOf(x.uid) }; }).filter(x => x.name !== '?'),
      me: me >= 0 ? me + 1 : null });
  }
  if (req.method !== 'POST') return fail(res, 405, 'Method not allowed.');
  let body; try { body = await readJson(req, 8192); } catch (e) { return fail(res, 400, 'Bad request.'); }
  if (p === '/api/chess/poll') return chessPoll(user.id, +body.since || 0, res);
  if (!chessRules()) return fail(res, 503, 'Chess isn’t set up on this server yet.');
  const uid = user.id, ok = () => send(res, 200, chessView(uid));
  if (ccRateLimited('chess:' + uid, 40, 10e3)) return fail(res, 429, 'Slow down a little.');

  if (p === '/api/chess/seek') {
    const tc = String(body.tc || '');
    if (!(tc in CHESS_TC)) return fail(res, 400, 'Pick a time control.');
    if (tc !== 'untimed' && chessActiveTimed(uid)) return fail(res, 409, 'Finish your game first.');
    const other = [...chessSeeks.entries()].find(([o, s]) => o !== uid && s.tc === tc && (Date.now() - (chessLastPoll.get(o) || 0) < 45e3 || chessWaiters.has(o)));
    if (other) { chessNewGame(...(crypto.randomInt(2) ? [uid, other[0]] : [other[0], uid]), tc); return ok(); }
    chessSeeks.set(uid, { tc, at: Date.now() });
    for (const o of chessSeeks.keys()) if (o !== uid) chessWake(o);   // others see someone waiting
    chessWake(uid); return ok();
  }
  if (p === '/api/chess/unseek') { chessSeeks.delete(uid); for (const o of chessSeeks.keys()) chessWake(o); chessWake(uid); return ok(); }

  if (p === '/api/chess/challenge') {
    const to = userByName(body.to), tc = String(body.tc || ''), color = ['w', 'b'].includes(body.color) ? body.color : 'random';
    if (!to) return fail(res, 404, 'There’s nobody on Panes called that.');
    if (to.id === uid) return fail(res, 400, 'You can’t challenge yourself. Try the computer!');
    if (!(tc in CHESS_TC)) return fail(res, 400, 'Pick a time control.');
    if (Object.values(CH.challenges).filter(c => c.from === uid).length >= 10) return fail(res, 429, 'You have 10 challenges waiting already.');
    if (Object.values(CH.challenges).some(c => c.from === uid && c.to === to.id)) return fail(res, 409, 'You’ve already challenged ' + to.name + '.');
    // they challenged us with the same settings? Then just start
    const mutual = Object.values(CH.challenges).find(c => c.from === to.id && c.to === uid && c.tc === tc);
    if (mutual) { chessAccept(mutual); return ok(); }
    const id = 'c' + (++CH.seq) + crypto.randomBytes(3).toString('hex');
    CH.challenges[id] = { id, from: uid, to: to.id, tc, color, at: Date.now() };
    saveDbSoon(); chessWake(uid); chessWake(to.id); return ok();
  }
  if (p === '/api/chess/answer' || p === '/api/chess/cancel') {
    const c = CH.challenges[String(body.id || '')];
    if (!c || (p === '/api/chess/answer' ? c.to : c.from) !== uid) { chessWake(uid); return fail(res, 404, 'That challenge is gone.'); }
    if (p === '/api/chess/answer' && body.accept) {
      if (c.tc !== 'untimed' && (chessActiveTimed(uid) || chessActiveTimed(c.from))) return fail(res, 409, chessActiveTimed(uid) ? 'Finish your game first.' : 'They’re in a game right now.');
      chessAccept(c); return ok();
    }
    delete CH.challenges[c.id]; saveDbSoon(); chessWake(c.from); chessWake(c.to); return ok();
  }

  const g = CH.games[String(body.game || '')];
  if (!g || (g.w !== uid && g.b !== uid)) return fail(res, 404, 'No such game.');
  const me = g.w === uid ? 'w' : 'b', now = Date.now();
  chessCheckTime(g, now);

  if (p === '/api/chess/rematch') {
    if (g.status !== 'over') return fail(res, 409, 'The game isn’t over.');
    const opp = me === 'w' ? g.b : g.w;
    const theirs = Object.values(CH.challenges).find(c => c.rematch === g.id && c.from === opp);
    if (theirs) { chessAccept(theirs); return ok(); }
    if (!Object.values(CH.challenges).some(c => c.rematch === g.id)) {
      const id = 'c' + (++CH.seq) + crypto.randomBytes(3).toString('hex');
      CH.challenges[id] = { id, from: uid, to: opp, tc: g.tc || 'untimed', color: me === 'w' ? 'b' : 'w', at: now, rematch: g.id };
      saveDbSoon(); chessWake(uid); chessWake(opp);
    }
    return ok();
  }
  if (g.status !== 'active') return ok();

  if (p === '/api/chess/move') {
    const turn = g.moves.length % 2 ? 'b' : 'w';
    if (turn !== me || +body.ply !== g.moves.length) return ok();   // not your turn or out of date: here's the current game
    const game = chessRules().Game.replay(g.moves);
    const sn = game && game.move(String(body.move || ''));
    if (!sn) return fail(res, 400, 'That move isn’t allowed.');
    if (g.tc && g.moves.length >= 2) {
      g.clock[me] -= now - g.turnAt;
      if (g.clock[me] <= 0) { chessCheckTime(g, now); return ok(); }
      g.clock[me] += CHESS_TC[g.tc][1];
    }
    g.moves.push(game.moves[game.moves.length - 1]); g.sans.push(sn);
    g.turnAt = now; g.updated = now;
    if (g.drawOffer && g.drawOffer !== me) g.drawOffer = null;   // moving declines their offer
    const st = game.status();
    if (st) chessEnd(g, st.result, st.reason);
    else { saveDbSoon(); chessWake(g.w); chessWake(g.b); }
    return ok();
  }
  if (p === '/api/chess/resign') {
    if (g.moves.length < 2) chessEnd(g, null, 'aborted');
    else chessEnd(g, me === 'w' ? '0-1' : '1-0', 'resigned');
    return ok();
  }
  if (p === '/api/chess/abort') {
    if (g.moves.length >= 2) return fail(res, 409, 'It’s too late to abort; you can resign.');
    chessEnd(g, null, 'aborted'); return ok();
  }
  if (p === '/api/chess/draw') {
    const a = String(body.action || '');
    if (a === 'accept' && g.drawOffer === chessOpp(me)) chessEnd(g, '1/2-1/2', 'agreed');
    else if (a === 'decline' && g.drawOffer === chessOpp(me)) { g.drawOffer = null; chessWake(g.w); chessWake(g.b); }
    else if (a === 'offer' && !g.drawOffer && g.moves.length >= 2) { g.drawOffer = me; chessWake(g.w); chessWake(g.b); }
    return ok();
  }
  return fail(res, 404, 'Not found.');
}

/* ---------------- routes ---------------- */
async function handle(req, res) {
  const url = new URL(req.url, 'http://x');
  const p = url.pathname;

  if (req.method === 'OPTIONS') { res.writeHead(204, CORS); return res.end(); }
  if ((req.method === 'GET' || req.method === 'HEAD') && p.startsWith('/assets/')) {
    if (await serveAsset(req, res, decodeURIComponent(p.slice(8)))) return;
    return fail(res, 404, 'No such asset on this server.');
  }
  if (/^\/panesrepo(\/|$)/.test(p)) return servePanesRepo(req, res, p, url);
  if (p === '/panes' || p === '/panes/') return servePanesStart(req, res);
  if ((p === '/email/verify' || p === '/email/stop') && (req.method === 'GET' || req.method === 'POST')) return serveEmailLink(req, res, p, url);
  if (req.method === 'GET' || req.method === 'HEAD') {
    // Front page is Grant Canyon (public/grantcanyon/); the Mist bookmark page (public/index.html) lives at /getmist.
    if (p === '/' && await serveStatic(req, res, '/grantcanyon/index.html')) return;
    if (/^\/get(mist|panes)\/?$/.test(p) && await serveStatic(req, res, '/index.html')) return;   // /getpanes (and the old /getmist)
  }
  if ((req.method === 'GET' || req.method === 'HEAD') && !p.startsWith('/api/') && await serveStatic(req, res, p)) return;
  if (p.startsWith('/pt/v6/')) return handlePolytrack(req, res, p, url);
  if (req.method === 'GET' && p === '/support/patreon') {
    const page = (icon, title, text) => { res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      return res.end('<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><title>Mist</title><body style="margin:0;height:100vh;display:grid;place-items:center;background:#1b2838;color:#dcdedf;font:16px system-ui,sans-serif;text-align:center;padding:0 20px"><div><div style="font-size:48px">' + icon + '</div><h2>' + title + '</h2><p>' + text + '</p></div>'); };
    const c = patreonConfig(), st = patreonStates.get(String(url.searchParams.get('state') || ''));
    if (!c) return page('⚠️', 'Patreon isn’t set up', 'Ask the server owner to add patreon.json.');
    if (url.searchParams.get('error') || !st || Date.now() - st.at > 15 * 60e3) return page('👋', 'Not linked', 'That link expired or was cancelled. Go back to Mist and press “Link my Patreon” again.');
    patreonStates.delete(String(url.searchParams.get('state')));
    try {
      const t = await patreonTokens(c, { grant_type: 'authorization_code', code: String(url.searchParams.get('code') || ''), redirect_uri: st.redirect });
      const was = isSupporter(st.uid);
      db.patreon[st.uid] = { access: t.access_token, refresh: t.refresh_token, exp: Date.now() + (t.expires_in || 2592000) * 1000 };
      const pt = await patreonCheck(st.uid);
      // one Patreon account can only back one Mist account
      for (const [uid, o] of Object.entries(db.patreon)) if (uid !== st.uid && o.pid && o.pid === pt.pid) { const w = isSupporter(uid); delete db.patreon[uid]; supportChanged(uid, w); }
      supportChanged(st.uid, was);
      return pt.active ? page('💛', 'Thank you for supporting Mist!', 'Your Patreon is linked. Close this tab and go back to Mist; your perks are on.')
        : page('🔗', 'Patreon linked', 'We couldn’t find an active $' + (c.minCents / 100) + '+ membership yet. Join on Patreon, then press “Check again” in Mist.');
    } catch (e) { return page('⚠️', 'Couldn’t link Patreon', String(e.message).replace(/[<>&]/g, '')); }
  }
  if (req.method === 'GET' && p === '/support/done') {
    const cancelled = /cancelled=1/.test(req.url || '');
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    return res.end('<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><title>Mist</title><body style="margin:0;height:100vh;display:grid;place-items:center;background:#1b2838;color:#dcdedf;font:16px system-ui,sans-serif;text-align:center;padding:0 20px"><div><div style="font-size:48px">' +
      (cancelled ? '👋' : '💛') + '</div><h2>' + (cancelled ? 'No problem' : 'Thank you for supporting Mist!') + '</h2><p>' +
      (cancelled ? 'Nothing was charged. You can close this tab.' : 'You can close this tab and go back to Mist. Your perks turn on in a few seconds.') + '</p></div>');
  }
  if (p === '/' || p === '/api/health') return send(res, storageError ? 503 : 200, { ok: !storageError, service: 'eaglercraft-saves', version: 13, social: true, signups: ALLOW_SIGNUPS, accounts: Object.keys(db.users).length, storage: storageError ? 'error: ' + storageError : 'ok' });

  if (req.method === 'POST' && (p === '/api/register' || p === '/api/login')) {
    if (rateLimited(clientIp(req))) return fail(res, 429, 'Too many attempts. Wait a few minutes and try again.');
    let body; try { body = await readJson(req); } catch (e) { return fail(res, 400, 'Bad request.'); }
    const name = String(body.username || '').trim(), pw = String(body.password || ''), pwh = String(body.pwh || '');
    const key = name.toLowerCase();

    if (p === '/api/register') {
      if (storageError) return fail(res, 503, 'The server can’t save new accounts right now. Ask the owner to check the server.');
      if (!ALLOW_SIGNUPS) return fail(res, 403, 'Sign-ups are closed on this server.');
      if (!/^[A-Za-z0-9_]{3,20}$/.test(name)) return fail(res, 400, 'Username must be 3–20 letters, numbers or underscores.');
      if (!PWH_RE.test(pwh) && (pw.length < 6 || pw.length > 200)) return fail(res, 400, 'Password must be at least 6 characters.');
      if (db.users[key]) return fail(res, 409, 'That username is taken.');
      const user = { id: crypto.randomUUID(), name, created: Date.now() };
      await setPassword(user, PWH_RE.test(pwh) ? pwh : await prehash(pw, key));
      setEagler(user, EAG_H1_RE.test(String(body.eag || '')) ? String(body.eag) : (pw ? eagH1(pw) : ''));
      if (db.users[key]) return fail(res, 409, 'That username is taken.');
      db.users[key] = user;
      if (isOwnerId(user.id)) ensureOwnerFriends(); else ensureOwnerFriend(user.id);
      const token = await newSession(user.id);
      if (storageError) { // don't hand out an account that won't survive a restart
        delete db.users[key];
        for (const [k, v] of Object.entries(db.sessions)) if (v.uid === user.id) delete db.sessions[k];
        return fail(res, 503, 'The server can’t save new accounts right now. Ask the owner to check the server.');
      }
      checkAch(user.id);
      return send(res, 200, { token, user: { name }, save: null });
    }

    const user = db.users[key];
    const chk = await checkPassword(user, key, pw, pwh);
    if (chk.legacy) return send(res, 428, { error: 'Send the password once to upgrade this account.', legacy: true });
    if (!chk.ok) return fail(res, 401, 'Wrong username or password.');
    if (user.banned) return fail(res, 403, 'This account has been banned.');
    // keep the game sign-in verifier in step with the password they just proved
    if (setEagler(user, EAG_H1_RE.test(String(body.eag || '')) ? String(body.eag) : (pw ? eagH1(pw) : ''))) await saveDb();
    const token = await newSession(user.id);
    return send(res, 200, { token, user: { name: user.name }, save: publicMeta(db.saves[user.id]), admin: isAdmin(user), announcement: currentAnnouncement() });
  }

  if (req.method === 'GET' && p === '/api/announcement') return send(res, 200, { announcement: currentAnnouncement() });

  /* Panes Minecraft password sign-in, for players who join from a regular Eaglercraft client instead of Mist.
   * Only PanesAuth calls this (it sends the ticket secret). The password never reaches it: the game uses
   * EAGLER_SHA256 challenge-response (see setEagler). mode "check": is there a Panes account for this Minecraft
   * name, and the salt for its challenge. mode "verify": check the client's answer to the challenge.
   * Minecraft names are Panes names cut to 16 characters, so a longer Panes name is found by its first 16. */
  if (req.method === 'POST' && p === '/api/mc/password') {
    const given = Buffer.from(String(req.headers['x-mc-secret'] || '')), want = Buffer.from(mcSecret());
    if (given.length !== want.length || !crypto.timingSafeEqual(given, want)) return fail(res, 403, 'Forbidden.');
    let body; try { body = await readJson(req); } catch (e) { return fail(res, 400, 'Bad request.'); }
    const mcName = String(body.name || '').trim(), mode = String(body.mode || ''), ip = String(body.ip || '').slice(0, 64);
    if (!/^[A-Za-z0-9_]{1,16}$/.test(mcName)) return send(res, 200, { ok: false, reason: 'bad-name', message: 'Minecraft names can only use letters, numbers and underscores.' });
    const lower = mcName.toLowerCase();
    let user = db.users[lower] || null;
    if (!user) { const hits = Object.values(db.users).filter(u => u.name.length > 16 && u.name.slice(0, 16).toLowerCase() === lower); if (hits.length === 1) user = hits[0]; }
    const site = (mailConfig() || {}).publicUrl || process.env.PUBLIC_URL || '';
    if (mode === 'check') {
      if (!user) return send(res, 200, { ok: true, exists: false, name: mcName,
        message: 'There\'s no Panes account called ' + mcName + '. Make one in Panes' + (site ? ' (' + site + ')' : '') + ', then join with that name.' });
      if (user.banned) return send(res, 200, { ok: true, exists: true, name: user.name, banned: true });
      if (!user.eag) return send(res, 200, { ok: true, exists: true, name: user.name, salt: null,
        message: 'Sign in to Panes once as ' + user.name + (site ? ' at ' + site : '') + ' to turn on password sign-in from other Eaglercraft clients.' });
      return send(res, 200, { ok: true, exists: true, name: user.name, salt: user.eag.salt });
    }
    if (mode !== 'verify') return fail(res, 400, 'Bad request.');
    if (rateLimited('mcip:' + ip) || rateLimited('mcname:' + lower)) return send(res, 200, { ok: false, reason: 'slow-down', message: 'Too many tries. Wait 10 minutes and try again.' });
    if (!user || !checkEagler(user, String(body.salting || ''), String(body.response || ''))) {
      return send(res, 200, { ok: false, reason: 'wrong-password', message: user ? 'Wrong password for the Panes account ' + user.name + '.' : 'There\'s no Panes account called ' + mcName + '.' });
    }
    if (user.banned) return send(res, 200, { ok: false, reason: 'banned', message: 'This Panes account has been banned.' });
    return send(res, 200, { ok: true, name: user.name, created: false });
  }

  // the browser service checks a ticket (never called by players: it needs the shared secret)
  if (req.method === 'GET' && p === '/api/browser/verify') {
    const given = Buffer.from(String(req.headers['x-browser-secret'] || '')), want = Buffer.from(getBrowserSecret());
    if (given.length !== want.length || !crypto.timingSafeEqual(given, want)) return fail(res, 403, 'Forbidden.');
    const u = browserTicketUser(url.searchParams.get('k'));
    if (!u) return fail(res, 401, 'Ticket expired or not allowed.');
    return send(res, 200, { ok: true, uid: u.id, name: u.name });
  }

  // Mist PC Connect: calls from the helper on the player's PC (it signs in with its device token, not an account)
  if (req.method === 'POST' && p === '/api/pc/claim') {
    if (rateLimited(clientIp(req))) return fail(res, 429, 'Too many attempts. Wait a few minutes and try again.');
    let body; try { body = await readJson(req); } catch (e) { return fail(res, 400, 'Bad request.'); }
    const code = String(body.code || '').toUpperCase().replace(/[^A-Z0-9]/g, ''), c = pcPairCodes.get(code);
    if (!c || c.exp < Date.now()) return fail(res, 404, 'That code is wrong or has expired. Make a new one in Mist.');
    pcPairCodes.delete(code);
    const owner = userById(c.uid);
    if (!owner || owner.banned) return fail(res, 403, 'That account can’t add PCs.');
    if (!isSupporter(c.uid)) return fail(res, 403, 'Mist PC Connect is for Mist supporters.');
    const mine = Object.entries(db.pcs).filter(([, d]) => d.uid === c.uid);
    if (mine.length >= PC_MAX_PER_USER) return fail(res, 400, 'You already have ' + PC_MAX_PER_USER + ' PCs. Remove one in Mist first.');
    const id = crypto.randomBytes(6).toString('base64url'), token = crypto.randomBytes(32).toString('base64url');
    const name = String(body.name || 'My PC').replace(/[\u0000-\u001f]/g, '').trim().slice(0, 40) || 'My PC';
    db.pcs[id] = { uid: c.uid, name, tokenHash: sha256(token), created: Date.now(), lastSeen: Date.now() };
    await saveDb();
    return send(res, 200, { device: id, token, name, owner: owner.name });
  }
  if (req.method === 'POST' && (p === '/api/pc/host/poll' || p === '/api/pc/host/send' || p === '/api/pc/host/forget')) {
    let body; try { body = await readJson(req, 262144); } catch (e) { return fail(res, 400, 'Bad request.'); }
    const d = pcDevice(body);
    if (!d) return fail(res, 401, 'This PC isn’t paired any more. Pair it again from Mist.');
    const id = String(body.device), owner = userById(d.uid);
    if (!owner || owner.banned) return fail(res, 403, 'This account can’t use Mist PC Connect.');
    if (p === '/api/pc/host/forget') { delete db.pcs[id]; saveDbSoon(); return send(res, 200, { ok: true }); }
    if (p === '/api/pc/host/send') {
      const s = pcSessions.get(String(body.sid || ''));
      if (!s || s.device !== id) return send(res, 200, { ok: false, gone: true });
      if (body.msg && body.msg.type === 'bye') { pcEnd(s.sid, body.msg.why || 'host'); return send(res, 200, { ok: true }); }
      pcPush(s, body.msg || {});
      return send(res, 200, { ok: true });
    }
    const h = pcHost(id); h.lastPoll = Date.now();
    if (Date.now() - (d.lastSeen || 0) > 60e3) { d.lastSeen = Date.now(); saveDbSoon(); }
    if (body.name && typeof body.name === 'string') d.name = body.name.replace(/[\u0000-\u001f]/g, '').trim().slice(0, 40) || d.name;
    return pcWait(h, res, 25000);
  }

  // Concord images/GIFs: public by their unguessable name (so <img> tags work), deleted after a week
  if (req.method === 'GET' && p.startsWith('/api/concord/file/')) {
    const m = /^\/api\/concord\/file\/([a-f0-9]{32})\.(png|jpg|gif|webp)$/.exec(p), u = m && db.uploads[m[1]];
    if (!u || u.ext !== m[2]) return fail(res, 404, 'This image has expired.');
    const file = path.join(UPLOAD_DIR, m[1] + '.' + u.ext);
    let st; try { st = fs.statSync(file); } catch (e) { return fail(res, 404, 'This image has expired.'); }
    const left = Math.max(60, Math.floor((u.at + UPLOAD_DAYS * 864e5 - Date.now()) / 1000));
    res.writeHead(200, { 'Content-Type': u.type, 'Content-Length': st.size, 'Cache-Control': 'public, max-age=' + left + ', immutable',
      'X-Content-Type-Options': 'nosniff', 'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; sandbox", 'Access-Control-Allow-Origin': '*', 'Cross-Origin-Resource-Policy': 'cross-origin' });
    if (req.method === 'HEAD') return res.end();
    return fs.createReadStream(file).pipe(res);
  }

  const user = authUser(req);
  if (p.startsWith('/api/') && !user) return fail(res, 401, 'Signed out. Please sign in again.');

  // Email notifications: GET shows them, POST { addr, want } saves (a new address gets a confirmation email)
  if (p === '/api/email') {
    if (req.method === 'GET') return send(res, 200, mailView(user.id));
    if (req.method === 'POST') {
      let body; try { body = await readJson(req); } catch (e) { return fail(res, 400, 'Bad request.'); }
      const cfg = mailConfig();
      let rec = mailRec(user.id);
      const addr = String(body.addr ?? (rec ? rec.addr : '')).trim().toLowerCase();
      if (!addr) { delete db.mail[user.id]; await saveDb(); return send(res, 200, mailView(user.id)); }
      if (!cfg) return fail(res, 503, 'Email isn’t set up on this server yet.');
      if (!validEmail(addr)) return fail(res, 400, 'That doesn’t look like an email address.');
      if (!rec) rec = db.mail[user.id] = { want: { dm: true, friend: true, mention: true, news: true } };
      if (body.want && typeof body.want === 'object') for (const k of Object.keys(MAIL_KINDS)) if (k in body.want) rec.want[k] = !!body.want[k];
      const host = req.headers['x-forwarded-host'] || req.headers.host, proto = String(req.headers['x-forwarded-proto'] || 'https').split(',')[0];
      if (host && !/^(localhost|127\.)/.test(host) || !rec.base) rec.base = proto + '://' + host;
      let sent = false;
      if (addr !== rec.addr || body.resend) {
        const now = Date.now(); rec.vsent = (rec.vsent || []).filter(t => now - t < 3600e3);
        if (rec.vsent.length >= 3) return fail(res, 429, 'Too many confirmation emails. Try again in an hour.');
        if (addr !== rec.addr) { rec.addr = addr; rec.ok = false; rec.q = []; rec.tok = crypto.randomBytes(18).toString('base64url'); }
        rec.vsent.push(now);
        try { sent = await sendVerify(user.id); } catch (e) { console.error('mail verify: ' + e.message); await saveDb(); return fail(res, 502, 'Couldn’t send the confirmation email. Check the address and try again.'); }
      }
      await saveDb();
      return send(res, 200, Object.assign(mailView(user.id), { sent }));
    }
  }

  // Panes Minecraft join ticket: proves to the Eaglercraft server (its PanesAuth plugin) which Panes account
  // is connecting, so nobody can join as someone else. "name.expiry.signature", valid for a day.
  if (p === '/api/mc/ticket' && req.method === 'GET') {
    const exp = Math.floor(Date.now() / 1000) + 86400, body = user.name + '.' + exp;
    return send(res, 200, { ticket: body + '.' + crypto.createHmac('sha256', mcSecret()).update(body).digest('base64url'), name: user.name, exp });
  }

  // Desktop settings (wallpaper, colours, taskbar...) that follow the account
  if (p === '/api/prefs') {
    db.prefs = db.prefs || {};
    if (req.method === 'GET') return send(res, 200, { prefs: db.prefs[user.id] || null });
    if (req.method === 'POST') {
      let body; try { body = await readJson(req, 1600000); } catch (e) { return fail(res, 413, 'Too big.'); }
      if (!body || typeof body.prefs !== 'object' || Array.isArray(body.prefs)) return fail(res, 400, 'Bad request.');
      const raw = JSON.stringify(body.prefs);
      if (raw.length > 1500000) return fail(res, 413, 'Your settings are too big to sync (try a smaller wallpaper).');
      db.prefs[user.id] = body.prefs; saveDbSoon();
      return send(res, 200, { ok: true });
    }
  }

  // Concord
  if (p.startsWith('/api/concord/')) {
    const q = url.searchParams;
    const lounge = CC.servers[CC_LOUNGE];
    if (lounge && !lounge.members[user.id] && !CC.left[user.id]) { lounge.members[user.id] = { role: 'member', joined: Date.now() }; saveDbSoon(); }
    if (req.method === 'GET' && p === '/api/concord/state') {
      const mine = Object.values(CC.servers).filter(sv => sv.members[user.id]).sort((a, b) => (b.official ? 1 : 0) - (a.official ? 1 : 0) || a.created - b.created);
      return send(res, 200, { cursor: ccEvSeq, me: user.name, admin: isAdmin(user), servers: mine.map(sv => ccServerView(sv, user)), uploads: uploadLimits(user.id) });
    }
    // upload one image or GIF (raw bytes); returns an id to attach to the next message
    if (req.method === 'POST' && p === '/api/concord/upload') {
      const lim = uploadLimits(user.id), max = Math.max(lim.image, lim.gif);
      const declared = +req.headers['content-length'] || 0;
      if (declared > max) { req.resume(); return fail(res, 413, 'That file is too big. Images can be up to ' + Math.round(lim.image / 1048576) + ' MB and GIFs up to ' + Math.round(lim.gif / 1048576) + ' MB' + (isSupporter(user.id) ? '.' : ' (more for supporters).')); }
      if (uploadRateLimited(user.id)) { req.resume(); return fail(res, 429, 'Too many uploads. Try again in a few minutes.'); }
      if (storageError) { req.resume(); return fail(res, 503, 'The server can’t save files right now.'); }
      let buf; try { buf = await readRaw(req, max); } catch (e) { return fail(res, e.tooLarge ? 413 : 400, e.tooLarge ? 'That file is too big.' : 'Upload failed.'); }
      const info = sniffImage(buf);
      if (!info) return fail(res, 415, 'Only PNG, JPEG, GIF and WebP images can be uploaded.');
      const cap = info.ext === 'gif' ? lim.gif : lim.image;
      if (buf.length > cap) return fail(res, 413, (info.ext === 'gif' ? 'GIFs' : 'Images') + ' can be up to ' + Math.round(cap / 1048576) + ' MB' + (isSupporter(user.id) ? '.' : ' (more for supporters).'));
      const id = crypto.randomBytes(16).toString('hex');
      const name = String(q.get('name') || '').replace(/[^\w.\- ()]/g, '').slice(0, 80);
      const rec = { uid: user.id, ext: info.ext, type: info.type, size: buf.length, w: Math.min(info.w || 0, 20000), h: Math.min(info.h || 0, 20000), name, at: Date.now(), used: 0 };
      try { await fs.promises.writeFile(path.join(UPLOAD_DIR, id + '.' + info.ext), buf); } catch (e) { return fail(res, 500, 'Couldn’t save the file.'); }
      db.uploads[id] = rec; saveDbSoon();
      return send(res, 200, { upload: attView(id) });
    }
    if (req.method === 'GET' && p === '/api/concord/members') {
      const sv = CC.servers[q.get('server')];
      if (!sv || !sv.members[user.id]) return fail(res, 404, 'No such server.');
      const rows = Object.keys(sv.members).map(uid => { const pr = presenceOf(uid); return { uid, name: ccName(uid), role: sv.owner === uid ? 'owner' : sv.members[uid].role || 'member', state: pr.state, game: pr.game }; })
        .filter(r => ccUser(r.uid));
      const rank = r => (r.state === 'offline' ? 10 : 0) + (r.role === 'owner' ? 0 : r.role === 'admin' ? 1 : 2);
      rows.sort((a, b) => rank(a) - rank(b) || a.name.localeCompare(b.name));
      const shown = rows.slice(0, 200);
      return send(res, 200, { total: rows.length, online: rows.filter(r => r.state !== 'offline').length, members: shown.map(r => ({ name: r.name, role: r.role, state: r.state, game: r.game })), looks: looksFor(shown.map(r => r.uid)) });
    }
    if (req.method === 'GET' && p === '/api/concord/messages') {
      const f = ccFindChannel(q.get('channel'));
      if (!f || !f.sv.members[user.id]) return fail(res, 404, 'No such channel.');
      const list = CC.msgs[f.c.id] || [], before = +q.get('before') || Infinity;
      const page = list.filter(m => m.id < before).slice(-50);
      return send(res, 200, { messages: page.map(ccMsgView), more: list.length && page.length && list[0].id < page[0].id, looks: looksFor([...new Set(page.map(m => m.uid))]) });
    }
    if (req.method === 'POST' && p === '/api/concord/poll') {
      let body; try { body = await readJson(req); } catch (e) { body = {}; }
      return ccPoll(user, +body.cursor || 0, res);
    }
    if (req.method !== 'POST') return fail(res, 405, 'Method not allowed.');
    let body; try { body = await readJson(req, 65536); } catch (e) { return fail(res, 400, 'Bad request.'); }
    const svOf = () => { const sv = CC.servers[String(body.server || '')]; return sv && sv.members[user.id] ? sv : null; };
    const emitServer = sv => ccEmit({ server: sv.id }, { type: 'server', server: sv.id });

    if (p === '/api/concord/send') {
      const f = ccFindChannel(String(body.channel || ''));
      if (!f || !f.sv.members[user.id]) return fail(res, 404, 'No such channel.');
      if (f.c.readOnly && !ccCanManage(f.sv, user)) return fail(res, 403, 'Only admins can post in #' + f.c.name + '.');
      if (ccRateLimited(user.id, 12, 10e3) || messageRateLimited(user.id)) return fail(res, 429, 'Slow down a little.');
      const text = String(body.text || '').replace(/\s+$/, '').slice(0, 2000);
      const att = takeAttachments(user.id, body.att);
      if (!text.trim() && !att.length) return fail(res, 400, 'Empty message.');
      const list = CC.msgs[f.c.id] || (CC.msgs[f.c.id] = []);
      const msg = { id: ++CC.seq, uid: user.id, text, at: Date.now() };
      if (att.length) msg.att = att;
      if (body.reply) { const r = list.find(m => m.id === +body.reply); if (r) msg.reply = { id: r.id, uid: r.uid, text: r.text.slice(0, 140) }; }
      list.push(msg); if (list.length > CC_MAX_MSGS) list.splice(0, list.length - CC_MAX_MSGS);
      stats(user.id).msgs++; checkAch(user.id);
      ccTyping.delete(user.id + ':' + f.c.id);
      ccEmit({ server: f.sv.id }, { type: 'msg', server: f.sv.id, channel: f.c.id, message: ccMsgView(msg), look: lookOf(user.id), lookName: user.name });
      // email: the person replied to, and anyone @mentioned who's in this server
      const told = new Set([user.id]), mailIt = (uid, reply) => { if (told.has(uid) || !f.sv.members[uid]) return; told.add(uid); mailQueue(uid, 'mention', { from: user.id, reply, text: text.slice(0, 200), chan: f.c.name, server: f.sv.name }); };
      if (msg.reply) mailIt(msg.reply.uid, true);
      for (const m of text.matchAll(/(?:^|\W)@([\w.-]{2,24})/g)) { const t = userByName(m[1]); if (t) mailIt(t.id, false); }
      saveDbSoon();
      return send(res, 200, { message: ccMsgView(msg) });
    }
    if (p === '/api/concord/edit' || p === '/api/concord/delete') {
      const f = ccFindChannel(String(body.channel || ''));
      if (!f || !f.sv.members[user.id]) return fail(res, 404, 'No such channel.');
      const list = CC.msgs[f.c.id] || [], i = list.findIndex(m => m.id === +body.id);
      if (i < 0) return fail(res, 404, 'That message is gone.');
      const m = list[i];
      if (p === '/api/concord/edit') {
        if (m.uid !== user.id) return fail(res, 403, 'You can only edit your own messages.');
        const text = String(body.text || '').replace(/\s+$/, '').slice(0, 2000);
        if (!text.trim() && !(m.att && m.att.length)) return fail(res, 400, 'Empty message.');
        m.text = text; m.edited = Date.now();
        ccEmit({ server: f.sv.id }, { type: 'edit', server: f.sv.id, channel: f.c.id, message: ccMsgView(m) });
      } else {
        if (m.uid !== user.id && !ccCanManage(f.sv, user)) return fail(res, 403, 'You can’t delete that.');
        list.splice(i, 1);
        (m.att || []).forEach(deleteUpload);   // deleting a message deletes its images
        ccEmit({ server: f.sv.id }, { type: 'del', server: f.sv.id, channel: f.c.id, id: m.id });
      }
      saveDbSoon();
      return send(res, 200, { ok: true });
    }
    if (p === '/api/concord/typing') {
      const f = ccFindChannel(String(body.channel || ''));
      if (!f || !f.sv.members[user.id]) return send(res, 200, { ok: false });
      const k = user.id + ':' + f.c.id, last = ccTyping.get(k) || 0;
      if (Date.now() - last > 2500) { ccTyping.set(k, Date.now()); ccEmit({ server: f.sv.id }, { type: 'typing', server: f.sv.id, channel: f.c.id, name: user.name }); }
      return send(res, 200, { ok: true });
    }
    if (p === '/api/concord/server/create') {
      const owned = Object.values(CC.servers).filter(sv => sv.owner === user.id).length;
      if (owned >= CC_MAX_OWNED) return fail(res, 400, 'You can own up to ' + CC_MAX_OWNED + ' servers.');
      if (Object.values(CC.servers).filter(sv => sv.members[user.id]).length >= CC_MAX_JOINED) return fail(res, 400, 'You’re in too many servers.');
      const name = ccCleanName(body.name, 40);
      if (name.length < 2) return fail(res, 400, 'Give your server a name.');
      const id = crypto.randomBytes(6).toString('base64url');
      CC.servers[id] = { id, name, emoji: ccCleanName(body.emoji, 4), color: /^#[0-9a-f]{6}$/i.test(body.color) ? body.color : '#5865f2', owner: user.id, created: Date.now(),
        members: { [user.id]: { role: 'owner', joined: Date.now() } }, invites: {}, channels: [ccChan('general', 'Say hi!'), ccChan('games', 'What are we playing?'), ccChan('clips', 'Share your best moments')] };
      await saveDb();
      ccEmit({ to: [user.id] }, { type: 'server', server: id });
      return send(res, 200, { server: ccServerView(CC.servers[id], user) });
    }
    if (p === '/api/concord/join') {
      const code = String(body.code || '').trim().replace(/^.*\//, '');
      const sv = Object.values(CC.servers).find(x => x.invites && x.invites[code]);
      if (!sv) return fail(res, 404, 'That invite is wrong or has expired.');
      const inv = sv.invites[code];
      if (inv.exp && inv.exp < Date.now()) { delete sv.invites[code]; return fail(res, 404, 'That invite has expired.'); }
      if (sv.bans && sv.bans[user.id]) return fail(res, 403, 'You’re banned from that server.');
      if (!sv.members[user.id]) {
        if (Object.values(CC.servers).filter(x => x.members[user.id]).length >= CC_MAX_JOINED) return fail(res, 400, 'You’re in too many servers.');
        sv.members[user.id] = { role: 'member', joined: Date.now() }; inv.uses = (inv.uses || 0) + 1;
        if (sv.official) delete CC.left[user.id];
        await saveDb();
        ccEmit({ server: sv.id }, { type: 'member', server: sv.id, name: user.name, joined: true });
      }
      ccEmit({ to: [user.id] }, { type: 'server', server: sv.id });
      return send(res, 200, { server: ccServerView(sv, user) });
    }
    const sv = svOf();
    if (!sv) return fail(res, 404, 'No such server.');
    if (p === '/api/concord/invite') {
      if (sv.official && !ccCanManage(sv, user)) return send(res, 200, { code: 'lounge' });
      const code = crypto.randomBytes(5).toString('base64url');
      sv.invites = sv.invites || {};
      for (const [k, v] of Object.entries(sv.invites)) if (v.exp && v.exp < Date.now()) delete sv.invites[k];
      sv.invites[code] = { by: user.id, at: Date.now(), exp: Date.now() + 7 * 86400e3, uses: 0 };
      saveDbSoon();
      return send(res, 200, { code });
    }
    if (p === '/api/concord/leave') {
      if (sv.owner === user.id) return fail(res, 400, 'You own this server. Delete it instead, or make someone else the owner first.');
      delete sv.members[user.id];
      if (sv.official) CC.left[user.id] = Date.now();
      await saveDb();
      ccEmit({ to: [user.id] }, { type: 'gone', server: sv.id });
      ccEmit({ server: sv.id }, { type: 'member', server: sv.id, name: user.name, joined: false });
      return send(res, 200, { ok: true });
    }
    if (!ccCanManage(sv, user)) return fail(res, 403, 'Only the server’s owner and admins can do that.');
    if (p === '/api/concord/server/edit') {
      if (body.name != null) { const nm = ccCleanName(body.name, 40); if (nm.length >= 2 && !sv.official) sv.name = nm; }
      if (body.emoji != null) sv.emoji = ccCleanName(body.emoji, 4);
      if (body.color && /^#[0-9a-f]{6}$/i.test(body.color)) sv.color = body.color;
      saveDbSoon(); emitServer(sv);
      return send(res, 200, { server: ccServerView(sv, user) });
    }
    if (p === '/api/concord/server/delete') {
      if (sv.official) return fail(res, 400, 'The Panes Lounge can’t be deleted.');
      if (sv.owner !== user.id && !isAdmin(user)) return fail(res, 403, 'Only the owner can delete this server.');
      const members = Object.keys(sv.members);
      sv.channels.forEach(c => delete CC.msgs[c.id]);
      delete CC.servers[sv.id];
      await saveDb();
      ccEmit({ to: members }, { type: 'gone', server: sv.id, deleted: true });
      return send(res, 200, { ok: true });
    }
    if (p === '/api/concord/channel/create') {
      if (sv.channels.length >= CC_MAX_CHANNELS) return fail(res, 400, 'A server can have up to ' + CC_MAX_CHANNELS + ' channels.');
      const nm = ccChanName(body.name); if (!nm) return fail(res, 400, 'Give the channel a name.');
      const c = ccChan(nm, ccCleanName(body.topic, 120), !!body.readOnly);
      sv.channels.push(c); saveDbSoon(); emitServer(sv);
      return send(res, 200, { channel: c.id });
    }
    if (p === '/api/concord/channel/edit' || p === '/api/concord/channel/delete') {
      const c = sv.channels.find(x => x.id === body.channel); if (!c) return fail(res, 404, 'No such channel.');
      if (p.endsWith('delete')) {
        if (sv.channels.length <= 1) return fail(res, 400, 'A server needs at least one channel.');
        sv.channels = sv.channels.filter(x => x !== c); delete CC.msgs[c.id];
      } else {
        if (body.name != null) { const nm = ccChanName(body.name); if (nm) c.name = nm; }
        if (body.topic != null) c.topic = ccCleanName(body.topic, 120);
        if (body.readOnly != null) c.readOnly = !!body.readOnly;
      }
      saveDbSoon(); emitServer(sv);
      return send(res, 200, { ok: true });
    }
    if (p === '/api/concord/kick' || p === '/api/concord/ban' || p === '/api/concord/role') {
      const t = userByName(body.name);
      if (!t || !sv.members[t.id]) return fail(res, 404, 'They aren’t in this server.');
      if (t.id === sv.owner || (isAdmin(t) && !isAdmin(user))) return fail(res, 403, 'You can’t do that to them.');
      if (p === '/api/concord/role') {
        if (sv.owner !== user.id && !isAdmin(user)) return fail(res, 403, 'Only the owner can change roles.');
        sv.members[t.id].role = body.role === 'admin' ? 'admin' : 'member';
      } else {
        if (sv.members[t.id].role === 'admin' && sv.owner !== user.id && !isAdmin(user)) return fail(res, 403, 'Only the owner can remove an admin.');
        delete sv.members[t.id];
        if (p.endsWith('ban')) { sv.bans = sv.bans || {}; sv.bans[t.id] = { by: user.id, at: Date.now() }; }
        if (sv.official) CC.left[t.id] = Date.now();
        ccEmit({ to: [t.id] }, { type: 'gone', server: sv.id, kicked: true });
      }
      await saveDb(); emitServer(sv);
      return send(res, 200, { ok: true });
    }
    return fail(res, 404, 'Not found.');
  }

  // Mist PC Connect: calls from Mist (the viewer)
  if (p.startsWith('/api/pc/')) {
    const sup = isSupporter(user.id);
    const needSup = () => fail(res, 403, 'Mist PC Connect is a Mist Supporter perk.');
    if (req.method === 'GET' && p === '/api/pc/devices') {
      const list = Object.keys(db.pcs).filter(id => db.pcs[id].uid === user.id).map(pcView).sort((a, b) => b.online - a.online || a.name.localeCompare(b.name));
      return send(res, 200, { supporter: sup, devices: list, turn: !!pcTurn() });
    }
    let body; try { body = await readJson(req, 262144); } catch (e) { return fail(res, 400, 'Bad request.'); }
    const mineDev = () => { const d = db.pcs[String(body.device || '')]; return d && d.uid === user.id ? d : null; };
    if (req.method === 'POST' && p === '/api/pc/pair') {
      if (!sup) return needSup();
      for (const [k, c] of pcPairCodes) if (c.uid === user.id) pcPairCodes.delete(k);
      const abc = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'; let code;
      do { code = ''; for (let i = 0; i < 6; i++) code += abc[crypto.randomInt(abc.length)]; } while (pcPairCodes.has(code));
      const exp = Date.now() + 10 * 60e3;
      pcPairCodes.set(code, { uid: user.id, exp });
      return send(res, 200, { code, exp });
    }
    if (req.method === 'POST' && p === '/api/pc/rename') {
      const d = mineDev(); if (!d) return fail(res, 404, 'No such PC.');
      d.name = String(body.name || '').replace(/[\u0000-\u001f]/g, '').trim().slice(0, 40) || d.name; saveDbSoon();
      return send(res, 200, pcView(String(body.device)));
    }
    if (req.method === 'POST' && p === '/api/pc/remove') {
      const id = String(body.device || ''); if (!mineDev()) return fail(res, 404, 'No such PC.');
      for (const [sid, s] of pcSessions) if (s.device === id) pcEnd(sid, 'removed');
      pcPush(pcHost(id), { type: 'removed' });
      delete db.pcs[id]; await saveDb();
      return send(res, 200, { ok: true });
    }
    if (req.method === 'POST' && p === '/api/pc/connect') {
      if (!sup) return needSup();
      const id = String(body.device || ''), d = mineDev();
      if (!d) return fail(res, 404, 'No such PC.');
      if (!pcOnline(id)) return fail(res, 409, d.name + ' is offline. Start Mist PC on it first.');
      for (const [sid, s] of pcSessions) if (s.device === id) pcEnd(sid, 'replaced');
      const sid = crypto.randomBytes(9).toString('base64url'), ice = pcIce(user.id);
      pcSessions.set(sid, { sid, uid: user.id, device: id, q: [], wait: null, at: Date.now(), lastView: Date.now() });
      pcPush(pcHost(id), { type: 'session', sid, ice, viewer: user.name });
      return send(res, 200, { sid, ice, name: d.name });
    }
    if (req.method === 'POST' && (p === '/api/pc/view/send' || p === '/api/pc/view/poll')) {
      const s = pcSessions.get(String(body.sid || ''));
      if (!s || s.uid !== user.id) return send(res, 200, { msgs: [{ type: 'bye', why: 'gone' }] });
      s.lastView = Date.now();
      if (p === '/api/pc/view/poll') return pcWait(s, res, 25000);
      if (body.msg && body.msg.type === 'bye') { pcEnd(s.sid, 'viewer'); return send(res, 200, { ok: true }); }
      pcPush(pcHost(s.device), { type: 'signal', sid: s.sid, msg: body.msg || {} });
      return send(res, 200, { ok: true });
    }
    return fail(res, 404, 'Not found.');
  }

  if (req.method === 'POST' && p === '/api/browser/ticket') {
    if (user.noBrowser) return fail(res, 403, 'An admin has turned the browser off for your account.');
    return send(res, 200, Object.assign({ path: process.env.BROWSER_PATH || '/browse/' }, browserTicketFor(user)));
  }

  if (req.method === 'POST' && p === '/api/logout') {
    const m = /^Bearer\s+(\S+)$/i.exec(req.headers.authorization || '');
    delete db.sessions[sha256(m[1])]; await saveDb();
    return send(res, 200, { ok: true });
  }

  if (req.method === 'GET' && p === '/api/me') {
    return send(res, 200, { user: { name: user.name }, save: publicMeta(db.saves[user.id]), admin: isAdmin(user), announcement: currentAnnouncement() });
  }

  if (req.method === 'POST' && p === '/api/password') {
    if (rateLimited(clientIp(req))) return fail(res, 429, 'Too many attempts. Wait a few minutes and try again.');
    let body; try { body = await readJson(req); } catch (e) { return fail(res, 400, 'Bad request.'); }
    const key = user.name.toLowerCase();
    const chk = await checkPassword(user, key, String(body.current || ''), body.currentH);
    if (chk.legacy) return send(res, 428, { error: 'Send the current password once to upgrade this account.', legacy: true });
    if (!chk.ok) return fail(res, 401, 'Current password is wrong.');
    const pw = String(body.password || ''), newH = String(body.passwordH || '');
    if (!PWH_RE.test(newH) && (pw.length < 6 || pw.length > 200)) return fail(res, 400, 'Password must be at least 6 characters.');
    await setPassword(user, PWH_RE.test(newH) ? newH : await prehash(pw, key));
    setEagler(user, EAG_H1_RE.test(String(body.eag || '')) ? String(body.eag) : (pw ? eagH1(pw) : ''));
    for (const [k, s] of Object.entries(db.sessions)) if (s.uid === user.id) delete db.sessions[k];
    const token = await newSession(user.id);
    return send(res, 200, { token });
  }

  if (req.method === 'GET' && p === '/api/save') {
    const meta = db.saves[user.id];
    if (!meta) return fail(res, 404, 'No cloud save yet.');
    let stat; try { stat = await fsp.stat(saveFile(user.id)); } catch (e) { return fail(res, 404, 'No cloud save yet.'); }
    res.writeHead(200, Object.assign({
      'Content-Type': 'application/octet-stream', 'Content-Length': stat.size, 'Cache-Control': 'no-store',
      'X-Save-Rev': String(meta.rev), 'X-Save-Hash': meta.hash, 'X-Save-Updated': String(meta.updatedAt)
    }, CORS));
    return fs.createReadStream(saveFile(user.id)).pipe(res);
  }

  if (req.method === 'PUT' && p === '/api/save') {
    const ifRev = parseInt(req.headers['if-match'], 10);
    const hash = String(req.headers['x-save-hash'] || '');
    if (!Number.isFinite(ifRev)) return fail(res, 428, 'Missing If-Match revision.');
    if (!/^[a-f0-9]{64}$/.test(hash)) return fail(res, 400, 'Missing or bad X-Save-Hash.');
    if (+req.headers['content-length'] > MAX_SAVE_BYTES) return fail(res, 413, 'Save is larger than this server allows.');
    const curRev = () => (db.saves[user.id] ? db.saves[user.id].rev : 0);
    if (curRev() !== ifRev) return send(res, 409, { error: 'Cloud saves changed on another site.', save: publicMeta(db.saves[user.id]) });

    const tmp = saveFile(user.id) + '.' + crypto.randomBytes(6).toString('hex') + '.upload';
    let size = 0, tooBig = false;
    try {
      await new Promise((resolve, reject) => {
        const out = fs.createWriteStream(tmp);
        req.on('data', c => {
          size += c.length;
          if (size > MAX_SAVE_BYTES) { tooBig = true; req.unpipe(out); out.destroy(); req.resume(); resolve(); }
        });
        req.pipe(out);
        out.on('finish', resolve); out.on('error', reject); req.on('error', reject);
      });
    } catch (e) { fsp.unlink(tmp).catch(() => {}); return fail(res, 500, 'Upload failed.'); }
    if (tooBig) { fsp.unlink(tmp).catch(() => {}); return fail(res, 413, 'Save is larger than this server allows.'); }
    if (!size) { fsp.unlink(tmp).catch(() => {}); return fail(res, 400, 'Empty upload.'); }

    return withLock(user.id, async () => {
      if (curRev() !== ifRev) { fsp.unlink(tmp).catch(() => {}); return send(res, 409, { error: 'Cloud saves changed on another site.', save: publicMeta(db.saves[user.id]) }); }
      const file = saveFile(user.id);
      await fsp.rename(file, file + '.prev').catch(() => {}); // keep one previous copy as a safety net
      await fsp.rename(tmp, file);
      db.saves[user.id] = { rev: ifRev + 1, hash, size, updatedAt: Date.now() };
      stats(user.id).saves++; checkAch(user.id);
      await saveDb();
      return send(res, 200, { save: publicMeta(db.saves[user.id]) });
    });
  }

  /* ----- social ----- */
  if (p.startsWith('/api/chess/')) return chessRoute(req, res, p, user);

  if (req.method === 'GET' && p === '/api/social') {
    if (isOwnerId(user.id) ? ensureOwnerFriends() : ensureOwnerFriend(user.id)) saveDbSoon();
    const me = soc(user.id);
    const order = { ingame: 0, online: 1, away: 1.5, offline: 2 };
    const friends = me.friends.map(id => friendView(user.id, id)).filter(Boolean)
      .sort((a, b) => order[a.state] - order[b.state] || (b.state === 'offline' ? b.lastSeen - a.lastSeen : 0) || a.name.localeCompare(b.name));
    const names = ids => ids.map(userById).filter(Boolean).map(u => u.name);
    return send(res, 200, { me: { name: user.name }, friends, incoming: names(me.incoming), outgoing: names(me.outgoing), newAchievements: takeNewAch(user.id), level: levelInfo(user.id),
      looks: looksFor([user.id].concat(me.friends, me.incoming, me.outgoing)) });
  }


  /* ---------------- forums ---------------- */
  if (p.startsWith('/api/forums')) {
    const F = forums(), now = Date.now();
    const nameOfUid = uid => { const u = userById(uid); return u ? u.name : 'Deleted user'; };
    const admin = isAdmin(user);
    const threadView = t => ({ id: t.id, cat: t.cat, title: t.title, author: nameOfUid(t.uid), at: t.at, last: t.last, lastBy: nameOfUid(t.lastUid),
      replies: Math.max(0, (F.posts[t.id] || []).length - 1), pinned: !!t.pinned, locked: !!t.locked });
    if (req.method === 'GET' && p === '/api/forums') {
      const cats = FORUM_CATS.map(c => {
        const ts = Object.values(F.threads).filter(t => t.cat === c.id);
        const latest = ts.sort((a, b) => b.last - a.last)[0];
        return Object.assign({}, c, { threads: ts.length, posts: ts.reduce((n, t) => n + (F.posts[t.id] || []).length, 0), latest: latest ? threadView(latest) : null });
      });
      return send(res, 200, { cats, admin });
    }
    if (req.method === 'GET' && p === '/api/forums/threads') {
      const cat = String(url.searchParams.get('cat') || ''), q = String(url.searchParams.get('q') || '').trim().toLowerCase().slice(0, 60);
      const page = Math.max(0, parseInt(url.searchParams.get('page'), 10) || 0), per = 30;
      let ts = Object.values(F.threads).filter(t => (!cat || t.cat === cat) && (!q || t.title.toLowerCase().includes(q)));
      ts.sort((a, b) => (!!b.pinned - !!a.pinned) || (b.last - a.last));
      const pageTs = ts.slice(page * per, page * per + per);
      return send(res, 200, { threads: pageTs.map(threadView), pages: Math.max(1, Math.ceil(ts.length / per)), page, admin,
        looks: looksFor(pageTs.map(t => t.uid)) });
    }
    if (req.method === 'GET' && p === '/api/forums/thread') {
      const t = F.threads[String(url.searchParams.get('id') || '')];
      if (!t) return fail(res, 404, 'That thread was deleted.');
      const posts = (F.posts[t.id] || []).map(x => ({ id: x.id, author: nameOfUid(x.uid), at: x.at, edited: x.edited || 0, text: x.text,
        likes: (x.likes || []).length, liked: (x.likes || []).includes(user.id), mine: x.uid === user.id }));
      return send(res, 200, { thread: threadView(t), posts, admin, mine: t.uid === user.id,
        looks: looksFor([...new Set((F.posts[t.id] || []).map(x => x.uid))]) });
    }
    let body; try { body = await readJson(req); } catch (e) { return fail(res, 400, 'Bad request.'); }
    const slow = () => { const last = forumLast.get(user.id) || 0; if (now - last < 5e3 && !admin) return true; forumLast.set(user.id, now); return false; };
    const cleanText = v => String(v || '').replace(/\r/g, '').replace(/\n{4,}/g, '\n\n\n').trim().slice(0, 4000);
    if (req.method === 'POST' && p === '/api/forums/thread') {
      const cat = FORUM_CATS.find(c => c.id === body.cat);
      if (!cat) return fail(res, 400, 'Pick a category.');
      if (cat.adminOnly && !admin) return fail(res, 403, 'Only admins can post in ' + cat.name + '.');
      const title = String(body.title || '').replace(/\s+/g, ' ').trim().slice(0, 80), text = cleanText(body.text);
      if (title.length < 3) return fail(res, 400, 'Give your thread a title (3+ characters).');
      if (!text) return fail(res, 400, 'Write something first.');
      if (slow()) return fail(res, 429, 'Slow down a little: wait a few seconds between posts.');
      const id = crypto.randomBytes(6).toString('hex');
      F.threads[id] = { id, cat: cat.id, title, uid: user.id, at: now, last: now, lastUid: user.id };
      F.posts[id] = [{ id: crypto.randomBytes(6).toString('hex'), uid: user.id, at: now, text, likes: [] }];
      saveDbSoon();
      return send(res, 200, { id });
    }
    const t = F.threads[String(body.thread || '')];
    if (!t) return fail(res, 404, 'That thread was deleted.');
    const list = F.posts[t.id] || (F.posts[t.id] = []);
    const post = body.post ? list.find(x => x.id === String(body.post)) : null;
    if (req.method === 'POST' && p === '/api/forums/reply') {
      if (t.locked && !admin) return fail(res, 403, 'This thread is locked.');
      const text = cleanText(body.text);
      if (!text) return fail(res, 400, 'Write something first.');
      if (slow()) return fail(res, 429, 'Slow down a little: wait a few seconds between posts.');
      list.push({ id: crypto.randomBytes(6).toString('hex'), uid: user.id, at: now, text, likes: [] });
      t.last = now; t.lastUid = user.id;
      saveDbSoon();
      return send(res, 200, { ok: true });
    }
    if (req.method === 'POST' && p === '/api/forums/like') {
      if (!post) return fail(res, 404, 'That post was deleted.');
      post.likes = post.likes || [];
      const i = post.likes.indexOf(user.id);
      if (i >= 0) post.likes.splice(i, 1); else post.likes.push(user.id);
      saveDbSoon();
      return send(res, 200, { likes: post.likes.length, liked: i < 0 });
    }
    if (req.method === 'POST' && p === '/api/forums/edit') {
      if (!post) return fail(res, 404, 'That post was deleted.');
      if (post.uid !== user.id) return fail(res, 403, 'You can only edit your own posts.');
      const text = cleanText(body.text); if (!text) return fail(res, 400, 'Write something first.');
      post.text = text; post.edited = now; saveDbSoon();
      return send(res, 200, { ok: true });
    }
    if (req.method === 'POST' && p === '/api/forums/delete') {
      const first = list[0] && (!post || post.id === list[0].id);
      const owner = first ? t.uid : post && post.uid;
      if (owner !== user.id && !admin) return fail(res, 403, 'You can only delete your own posts.');
      if (first) { delete F.threads[t.id]; delete F.posts[t.id]; }
      else if (post) list.splice(list.indexOf(post), 1);
      else return fail(res, 404, 'That post was deleted.');
      if (admin && owner !== user.id) console.log('admin: ' + user.name + ' deleted a forum ' + (first ? 'thread "' + t.title + '"' : 'post in "' + t.title + '"'));
      saveDbSoon();
      return send(res, 200, { ok: true, threadDeleted: !!first });
    }
    if (req.method === 'POST' && p === '/api/forums/mod') {
      if (!admin) return fail(res, 403, 'Admins only.');
      if ('pinned' in body) t.pinned = !!body.pinned;
      if ('locked' in body) t.locked = !!body.locked;
      if (body.cat && FORUM_CATS.some(c => c.id === body.cat)) t.cat = body.cat;
      saveDbSoon();
      console.log('admin: ' + user.name + ' moderated "' + t.title + '" ' + JSON.stringify({ pinned: t.pinned, locked: t.locked, cat: t.cat }));
      return send(res, 200, { thread: threadView(t) });
    }
    return fail(res, 404, 'Unknown forum action.');
  }

  /* ---------------- activity feed: you + friends ---------------- */
  if (req.method === 'GET' && p === '/api/activity') {
    const me = soc(user.id), uids = [user.id].concat(me.friends), cutoff = Date.now() - 30 * 864e5, ev = [];
    const achById = Object.fromEntries(ACHIEVEMENTS.map(a => [a.id, a]));
    const tierById = Object.fromEntries(GAME_TIERS.map(t => [t.id, t]));
    for (const uid of uids) {
      const u = userById(uid); if (!u) continue;
      for (const [id, at] of Object.entries(db.ach[uid] || {})) { const a = achById[id]; if (a && at > cutoff) ev.push({ type: 'ach', who: u.name, at, icon: a.icon, name: a.name, rank: a.rank }); }
      for (const [game, tiers] of Object.entries(db.gameAch[uid] || {})) for (const [id, at] of Object.entries(tiers || {})) {
        const tr = tierById[id]; if (tr && typeof at === 'number' && at > cutoff) ev.push({ type: 'gameach', who: u.name, at, icon: tr.icon, name: tr.name, game, rank: tr.rank });
      }
      for (const r of soc(uid).recent || []) if (r.at > cutoff) ev.push({ type: 'play', who: u.name, at: r.at, game: r.game });
      if (uid !== user.id && u.created > cutoff && me.friends.includes(uid)) ev.push({ type: 'joined', who: u.name, at: u.created });
    }
    const F = forums();
    for (const t of Object.values(F.threads)) if (uids.includes(t.uid) && t.at > cutoff) ev.push({ type: 'thread', who: (userById(t.uid) || {}).name, at: t.at, id: t.id, title: t.title, cat: t.cat });
    ev.sort((a, b) => b.at - a.at);
    return send(res, 200, { events: ev.slice(0, 80), looks: looksFor(uids) });
  }

  if (p.startsWith('/api/admin/')) {
    if (!isAdmin(user)) return fail(res, 403, 'Admins only.');
    const now = Date.now();
    const onlineNow = uid => { const pr = presence.get(uid); return !!pr && now - pr.at < 180e3; };
    if (req.method === 'GET' && p === '/api/admin/overview') {
      const users = Object.values(db.users).map(u => {
        const s = db.support[u.id] || {}, gift = (s.manualUntil || 0) > now;
        return { name: u.name, created: u.created || 0, banned: !!u.banned, admin: isAdmin(u), online: onlineNow(u.id),
          supporter: isSupporter(u.id), noBrowser: !!u.noBrowser, gift, giftUntil: gift && s.manualUntil < FOREVER ? s.manualUntil : null, giftBy: gift ? s.manualBy || null : null };
      })
        .sort((a, b) => (b.online - a.online) || a.name.localeCompare(b.name));
      return send(res, 200, { accounts: users.length, online: users.filter(u => u.online).length, announcement: currentAnnouncement(), users });
    }
    let body; try { body = await readJson(req); } catch (e) { return fail(res, 400, 'Bad request.'); }
    if (req.method === 'POST' && p === '/api/admin/announce') {
      const text = String(body.text || '').trim().slice(0, 500);
      if (!text || body.clear) {
        db.announcement = null; await saveDb();
        console.log('admin: ' + user.name + ' cleared the announcement');
        return send(res, 200, { announcement: null });
      }
      const hours = Math.max(0, Math.min(24 * 30, +body.hours || 0));
      db.announcement = { id: crypto.randomBytes(6).toString('hex'), text, by: user.name, at: now, until: hours ? now + hours * 3600e3 : 0 };
      await saveDb();
      console.log('admin: ' + user.name + ' announced: ' + text);
      for (const uid of Object.keys(db.mail)) mailQueue(uid, 'news', { text: text.slice(0, 500) });
      return send(res, 200, { announcement: currentAnnouncement() });
    }
    if (req.method === 'POST' && p === '/api/admin/user') {
      const target = db.users[String(body.name || '').toLowerCase()];
      if (!target) return fail(res, 404, 'No such user.');
      const action = String(body.action || '');
      if ((action === 'ban' || action === 'signout') && (target.id === user.id || isAdmin(target))) return fail(res, 400, 'You can’t do that to an admin.');
      const killSessions = () => { for (const [k, s] of Object.entries(db.sessions)) if (s.uid === target.id) delete db.sessions[k]; presence.delete(target.id); revokeBrowserTickets(target.id); };
      if (action === 'ban') { target.banned = { by: user.name, at: now }; killSessions(); revokeBrowserTickets(target.id); }
      else if (action === 'browser-off') { target.noBrowser = { by: user.name, at: now }; revokeBrowserTickets(target.id); }
      else if (action === 'browser-on') delete target.noBrowser;
      else if (action === 'unban') delete target.banned;
      else if (action === 'signout') killSessions();
      else if (action === 'support') {           // give supporter perks: body.days (1-3650), or 0 / missing for no end date
        const days = Math.floor(+body.days || 0), was = isSupporter(target.id);
        if (days < 0 || days > 3650) return fail(res, 400, 'Days must be from 1 to 3650, or 0 for no end date.');
        const s = db.support[target.id] || (db.support[target.id] = {});
        s.manualUntil = days ? now + days * 864e5 : FOREVER; s.manualBy = user.name; s.manualAt = now;
        supportChanged(target.id, was);
      } else if (action === 'unsupport') {       // takes back an admin grant only; a paying patron keeps their perks
        const s = db.support[target.id], was = isSupporter(target.id);
        if (!s || !s.manualUntil) return fail(res, 400, target.name + ' wasn’t given supporter by an admin.');
        delete s.manualUntil; delete s.manualBy; delete s.manualAt;
        supportChanged(target.id, was);
      }
      else return fail(res, 400, 'Unknown action.');
      await saveDb();
      console.log('admin: ' + user.name + ' ' + action + ' ' + target.name);
      return send(res, 200, { ok: true });
    }
    return fail(res, 404, 'Unknown admin action.');
  }

  if (req.method === 'POST' && p === '/api/presence') {
    let body; try { body = await readJson(req); } catch (e) { return fail(res, 400, 'Bad request.'); }
    const state = body.state === 'ingame' ? 'ingame' : body.state === 'offline' ? 'offline' : 'online';
    const game = state === 'ingame' ? String(body.game || '').slice(0, 60) : null;
    const afk = state === 'ingame' && !!body.afk;   // the AFK check: game open but nobody there, so no playtime
    const me = soc(user.id), now = Date.now();
    if (state === 'offline') presence.delete(user.id); else presence.set(user.id, { state: afk ? 'away' : state, game, at: now });
    // playtime: count the time since the previous "playing" ping for the same game (pings come every minute)
    const prev = lastIngame.get(user.id);
    if (state === 'ingame' && game) {
      if (prev && prev.game === game && now - prev.at < 150e3 && !afk && !prev.afk) {
        const sec = (now - prev.at) / 1000, st = stats(user.id);
        st.play += sec; st.perGame[game] = (st.perGame[game] || 0) + sec; saveDbSoon();
        checkGameAch(user.id, game);
      }
      lastIngame.set(user.id, { game, at: now, afk });
    } else lastIngame.delete(user.id);
    if (state !== 'offline' && markActiveDay(user.id, now)) saveDbSoon();
    if (state !== 'offline') checkAch(user.id);
    let dirty = false;
    if (game && (!me.recent[0] || me.recent[0].game !== game)) {
      me.recent = [{ game, at: now }].concat(me.recent.filter(r => r.game !== game)).slice(0, 8); dirty = true;
    }
    if (now - (me.lastSeen || 0) > 5 * 60e3 || state === 'offline') { me.lastSeen = now; dirty = true; }
    if (dirty) saveDb();
    return send(res, 200, { ok: true, newAchievements: takeNewAch(user.id), level: levelInfo(user.id) });
  }

  if (req.method === 'POST' && p.startsWith('/api/friends/')) {
    const action = p.slice('/api/friends/'.length);
    let body; try { body = await readJson(req); } catch (e) { return fail(res, 400, 'Bad request.'); }
    const other = userByName(body.username);
    if (!other) return fail(res, 404, 'No player with that name.');
    if (other.id === user.id) return fail(res, 400, 'That’s you!');
    const me = soc(user.id), them = soc(other.id);
    const ping = () => ccEmit({ to: [user.id, other.id] }, { type: 'social' });   // Concord refreshes friends at once
    if (action === 'request') {
      if (me.friends.includes(other.id)) return fail(res, 409, 'You’re already friends.');
      if (me.incoming.includes(other.id)) { // they already asked: accept
        pull(me.incoming, other.id); pull(them.outgoing, user.id);
        me.friends.push(other.id); them.friends.push(user.id); checkAch(user.id); checkAch(other.id); await saveDb(); ping();
        return send(res, 200, { ok: true, accepted: true });
      }
      if (me.outgoing.includes(other.id)) return fail(res, 409, 'Request already sent.');
      if (!isOwnerId(user.id) && friendCount(user.id) >= MAX_FRIENDS) return fail(res, 400, 'Friend list is full.');
      if (them.incoming.length >= 100) return fail(res, 400, 'They have too many pending requests.');
      me.outgoing.push(other.id); them.incoming.push(user.id); await saveDb(); ping();
      mailQueue(other.id, 'friend', { from: user.id });
      return send(res, 200, { ok: true });
    }
    if (action === 'accept') {
      if (!me.incoming.includes(other.id)) return fail(res, 404, 'No request from that player.');
      pull(me.incoming, other.id); pull(them.outgoing, user.id);
      if (!me.friends.includes(other.id)) me.friends.push(other.id);
      if (!them.friends.includes(user.id)) them.friends.push(user.id);
      checkAch(user.id); checkAch(other.id);
      await saveDb(); ping(); return send(res, 200, { ok: true });
    }
    if (action === 'decline' || action === 'cancel' || action === 'remove') {
      pull(me.incoming, other.id); pull(them.outgoing, user.id);
      pull(me.outgoing, other.id); pull(them.incoming, user.id);
      if (action === 'remove' && (isOwnerId(other.id) || isOwnerId(user.id))) return fail(res, 403, 'Everyone stays friends with ' + ownerUser().name + ', the owner of this server.');
      if (action === 'remove') { pull(me.friends, other.id); pull(them.friends, user.id); }
      await saveDb(); ping(); return send(res, 200, { ok: true });
    }
    return fail(res, 404, 'Not found.');
  }

  if (req.method === 'GET' && p === '/api/users') {
    // Everyone signed in can browse players. Online/playing status is only included for friends (and you).
    const q = String(url.searchParams.get('q') || '').trim().toLowerCase().slice(0, 40);
    const sort = url.searchParams.get('sort') === 'name' ? 'name' : 'new';
    const page = Math.max(0, parseInt(url.searchParams.get('page'), 10) || 0), per = 48;
    const me = soc(user.id);
    let all = Object.values(db.users);
    const total = all.length;
    if (q) all = all.filter(u => u.name.toLowerCase().includes(q));
    all.sort(sort === 'name' ? (a, b) => a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }) : (a, b) => (b.created || 0) - (a.created || 0));
    const users = all.slice(page * per, page * per + per).map(u => {
      const isMe = u.id === user.id, isFriend = me.friends.includes(u.id);
      const out = { name: u.name, created: u.created, friendCount: friendCount(u.id),
        achievements: achCount(u.id), level: levelInfo(u.id).level,
        playtime: Math.round(stats(u.id).play),
        relation: isMe ? 'me' : isFriend ? 'friend' : me.outgoing.includes(u.id) ? 'requested' : me.incoming.includes(u.id) ? 'requestedYou' : 'none' };
      if (isMe || isFriend) { const pr = presenceOf(u.id); out.state = pr.state; out.game = pr.game; out.lastSeen = pr.lastSeen; }
      return out;
    });
    return send(res, 200, { total, matches: all.length, page, pages: Math.max(1, Math.ceil(all.length / per)), users,
      looks: looksFor(all.slice(page * per, page * per + per).map(u => u.id)) });
  }

  if (req.method === 'GET' && p === '/api/game-achievements') {
    const game = String(url.searchParams.get('game') || '').slice(0, 60);
    if (!game) return fail(res, 400, 'Missing game.');
    const sec = stats(user.id).perGame[game] || 0, got = (db.gameAch[user.id] || {})[game] || {};
    const tiers = tierList(game, got, sec);
    const r = rarity();
    const special = hookList(game, user.id);
    return send(res, 200, { game, seconds: Math.round(sec), unlocked: tiers.filter(t => t.unlocked).length + special.filter(t => t.unlocked).length,
      total: tiers.length + special.length, players: (r.games[game] || {}).players || 0, tiers, special });
  }

  /* stats reported by a game hook while it runs */
  if (req.method === 'POST' && p === '/api/game-stats') {
    let body; try { body = await readJson(req); } catch (e) { return fail(res, 400, 'Bad request.'); }
    const game = String(body.game || ''), defs = HOOK_ACH[game];
    if (!defs) return fail(res, 404, 'No hooks for that game.');
    const allowed = new Set(defs.map(a => a.stat)), all = db.gstats[user.id] || (db.gstats[user.id] = {}), st = all[game] || (all[game] = {});
    let changed = false;
    for (const [k, v] of Object.entries(body.stats || {})) {
      const n = Number(v);
      if (!allowed.has(k) || !Number.isFinite(n) || n < 0 || n > 1e30) continue;
      if (n > (st[k] || 0)) { st[k] = n; changed = true; }  // stats only go up
    }
    if (changed) { saveDbSoon(); checkHookAch(user.id, game); }
    return send(res, 200, { ok: true, newAchievements: takeNewAch(user.id), level: levelInfo(user.id) });
  }

  if (req.method === 'GET' && p === '/api/leaderboard') {
    // Everyone ranked by XP (level), or by achievements / playtime. Cached briefly; XP is summed per player.
    const by = ['achievements', 'playtime'].includes(url.searchParams.get('by')) ? url.searchParams.get('by') : 'xp';
    if (!lbCache || Date.now() - lbCache.at > 30e3) {
      lbCache = { at: Date.now(), rows: Object.values(db.users).map(u => {
        const li = levelInfo(u.id);
        return { id: u.id, name: u.name, xp: li.xp, level: li.level, into: li.into, need: li.need, achievements: achCount(u.id), playtime: Math.round(stats(u.id).play) };
      }) };
    }
    const key = by === 'xp' ? 'xp' : by;
    const rows = lbCache.rows.slice().sort((a, b) => b[key] - a[key] || b.xp - a.xp || a.name.localeCompare(b.name));
    let rank = 0, prev = null;
    rows.forEach((r, i) => { if (r[key] !== prev) { rank = i + 1; prev = r[key]; } r.rank = rank; });
    const friends = soc(user.id).friends;
    const view = r => ({ rank: r.rank, name: r.name, level: r.level, xp: r.xp, into: r.into, need: r.need, achievements: r.achievements, playtime: r.playtime,
      isMe: r.id === user.id, isFriend: friends.includes(r.id) });
    const me = rows.find(r => r.id === user.id);
    return send(res, 200, { by, total: rows.length, maxLevel: null, players: rows.slice(0, 100).map(view), me: me ? view(me) : null,
      looks: looksFor(rows.slice(0, 100).map(r => r.id).concat(user.id)) });
  }

  if (req.method === 'POST' && p === '/api/polytrack/token') return send(res, 200, { token: ptTokenFor(user.id) });
  if (req.method === 'GET' && p === '/api/support') return send(res, 200, supportView(user.id));
  if (req.method === 'POST' && p === '/api/support/subscribe') {
    if (!paypalConfig()) return fail(res, 503, 'Supporter subscriptions aren’t set up on this server yet.');
    if ((db.support[user.id] || {}).status === 'ACTIVE') return fail(res, 400, 'You’re already a supporter. Thank you!');
    try {
      const plan = await supportPlan();
      const host = req.headers['x-forwarded-host'] || req.headers.host, proto = String(req.headers['x-forwarded-proto'] || 'https').split(',')[0];
      const back = proto + '://' + host + '/support/done';
      const sub = await paypal('POST', '/v1/billing/subscriptions', { plan_id: plan, custom_id: user.id,
        application_context: { brand_name: 'Mist', user_action: 'SUBSCRIBE_NOW', shipping_preference: 'NO_SHIPPING', return_url: back, cancel_url: back + '?cancelled=1' } });
      const link = (sub.links || []).find(l => l.rel === 'approve');
      if (!link) throw new Error('PayPal didn’t return a checkout link.');
      const cur = db.support[user.id] || (db.support[user.id] = {});
      cur.sub = sub.id; cur.status = sub.status || 'APPROVAL_PENDING'; cur.created = Date.now(); saveDbSoon();
      return send(res, 200, { url: link.href });
    } catch (e) { return fail(res, 502, e.message); }
  }
  if (req.method === 'POST' && p === '/api/support/link') {
    const c = patreonConfig(); if (!c) return fail(res, 503, 'Supporter perks aren’t set up on this server yet.');
    const state = crypto.randomBytes(18).toString('hex'), redirect = patreonRedirect(c, req);
    for (const [k, v] of patreonStates) if (Date.now() - v.at > 15 * 60e3) patreonStates.delete(k);
    patreonStates.set(state, { uid: user.id, at: Date.now(), redirect });
    return send(res, 200, { url: 'https://www.patreon.com/oauth2/authorize?' + new URLSearchParams({ response_type: 'code', client_id: c.clientId,
      redirect_uri: redirect, scope: 'identity identity.memberships campaigns', state }).toString() });
  }
  if (req.method === 'POST' && p === '/api/support/unlink') {
    const was = isSupporter(user.id); delete db.patreon[user.id]; supportChanged(user.id, was);
    return send(res, 200, supportView(user.id));
  }
  if (req.method === 'POST' && p === '/api/support/check') {
    try {
      if (db.patreon[user.id]) await patreonCheck(user.id);
      else if (paypalConfig() && (db.support[user.id] || {}).sub) await refreshSupport(user.id);
    } catch (e) { return fail(res, 502, e.message); }
    return send(res, 200, Object.assign(supportView(user.id), { newAchievements: takeNewAch(user.id), level: levelInfo(user.id) }));
  }
  if (req.method === 'GET' && p === '/api/look-options') return send(res, 200, { colors: COLORS });
  if (req.method === 'POST' && p === '/api/profile/edit') {
    let body; try { body = await readJson(req); } catch (e) { return fail(res, 400, 'Bad request.'); }
    const cur = db.looks[user.id] || (db.looks[user.id] = {});
    if ('avatar' in body) {
      if (body.avatar && AVATARS_PLUS.includes(body.avatar) && !isSupporter(user.id)) return fail(res, 403, 'That avatar is for Mist supporters.');
      if (body.avatar && !AVATARS.includes(body.avatar) && !AVATARS_PLUS.includes(body.avatar)) return fail(res, 400, 'Pick one of the listed avatars.');
      cur.avatar = body.avatar || '';
    }
    if ('color' in body) {
      if (body.color && !COLORS.includes(body.color)) return fail(res, 400, 'Pick one of the listed colours.');
      cur.color = body.color || '';
    }
    if ('bio' in body) cur.bio = cleanBio(body.bio);
    saveDbSoon();
    return send(res, 200, { ok: true, look: lookOf(user.id), bio: cur.bio || '' });
  }
  if (req.method === 'GET' && p === '/api/hook-defs') {
    const out = {};
    const view = a => ({ id: 'h:' + a.id, icon: a.icon, name: a.name, desc: a.desc, goal: a.goal, rank: a.rank, basic: !!a.basic });
    for (const [g, defs] of Object.entries(HOOK_ACH)) out[g] = defs.map(view);
    return send(res, 200, { games: out, generic: GENERIC_ACH.map(view), rankXp: RANK_XP, levels: levels() });
  }

  if (req.method === 'GET' && p === '/api/profile') {
    const other = userByName(url.searchParams.get('name')) || user;
    const isMe = other.id === user.id, isFriend = soc(user.id).friends.includes(other.id);
    const out = { name: other.name, created: other.created, friendCount: friendCount(other.id), isMe, isFriend,
      requested: soc(user.id).outgoing.includes(other.id), requestedYou: soc(user.id).incoming.includes(other.id) };
    if (isMe || isFriend) Object.assign(out, presenceOf(other.id), { recent: soc(other.id).recent.slice(0, 6) });
    out.stats = statSummary(other.id); out.level = out.stats.level;
    out.bio = (db.looks[other.id] && db.looks[other.id].bio) || '';
    out.supporter = isSupporter(other.id);
    out.looks = looksFor([other.id].concat(soc(other.id).friends));
    out.achievements = achList(other.id, isMe);
    out.games = gameList(other.id, isMe);
    out.players = Object.keys(db.users).length;
    if (isMe || isFriend) {
      const mine = soc(user.id).friends;
      out.friends = soc(other.id).friends.map(userById).filter(Boolean).map(f => {
        const o = { name: f.name };
        if (f.id === user.id || mine.includes(f.id)) Object.assign(o, presenceOf(f.id));
        return o;
      }).sort((a, b) => a.name.localeCompare(b.name));
    }
    return send(res, 200, out);
  }

  if (p === '/api/messages') {
    if (req.method === 'GET') {
      const other = userByName(url.searchParams.get('with'));
      if (!other || !soc(user.id).friends.includes(other.id)) return fail(res, 403, 'You can only chat with friends.');
      const after = +url.searchParams.get('after') || 0;
      const list = (db.messages[pairKey(user.id, other.id)] || []).filter(m => m.id > after).slice(-100);
      const last = list.length ? list[list.length - 1].id : 0;
      if (last) { db.reads[user.id] = db.reads[user.id] || {}; if ((db.reads[user.id][other.id] || 0) < last) { db.reads[user.id][other.id] = last; saveDb(); } }
      return send(res, 200, { messages: list.map(m => ({ id: m.id, from: m.from === user.id ? user.name : other.name, mine: m.from === user.id, text: m.text, at: m.at, att: m.att ? m.att.map(attView) : undefined })) });
    }
    if (req.method === 'POST') {
      if (messageRateLimited(user.id)) return fail(res, 429, 'Slow down a little.');
      let body; try { body = await readJson(req); } catch (e) { return fail(res, 400, 'Bad request.'); }
      const other = userByName(body.to);
      if (!other || !soc(user.id).friends.includes(other.id)) return fail(res, 403, 'You can only chat with friends.');
      const text = String(body.text || '').replace(/\s+$/, '').slice(0, 500);
      const att = takeAttachments(user.id, body.att);
      if (!text.trim() && !att.length) return fail(res, 400, 'Empty message.');
      const key = pairKey(user.id, other.id), list = db.messages[key] || (db.messages[key] = []);
      const msg = { id: ++db.msgSeq, from: user.id, text, at: Date.now() };
      if (att.length) msg.att = att;
      const av = att.length ? att.map(attView) : undefined;
      list.push(msg); if (list.length > MAX_MSGS_PER_CHAT) list.splice(0, list.length - MAX_MSGS_PER_CHAT);
      db.reads[user.id] = db.reads[user.id] || {}; db.reads[user.id][other.id] = msg.id;
      stats(user.id).msgs++; checkAch(user.id);
      await saveDb();
      ccEmit({ to: [other.id] }, { type: 'dm', with: user.name, message: { id: msg.id, from: user.name, mine: false, text, at: msg.at, att: av } });
      mailQueue(other.id, 'dm', { from: user.id, text: text.slice(0, 200), att: !!att.length });
      ccEmit({ to: [user.id] }, { type: 'dm', with: other.name, message: { id: msg.id, from: user.name, mine: true, text, at: msg.at, att: av } });
      return send(res, 200, { message: { id: msg.id, from: user.name, mine: true, text, at: msg.at, att: av } });
    }
  }

  return fail(res, 404, 'Not found.');
}

// Backfill achievements for accounts that existed before achievements were added.
(function backfill() {
  let n = 0;
  for (const u of Object.values(db.users)) {
    const st = stats(u.id);
    if (db.saves[u.id] && !st.saves) st.saves = 1;
    n += checkAch(u.id).length;
    for (const g of Object.keys(st.perGame)) n += checkGameAch(u.id, g, false).length;
  }
  if (n) console.log(`Unlocked ${n} achievement(s) for existing accounts.`);
})();

/* ---------------- Mist Browser pass-through ----------------
 * The browser service (server/browser, port 3300) answers /browse/. nginx can route there directly, but
 * the tunnel may point straight at this server, so /browse/ (pages and the relay's WebSocket) is passed
 * on from here too. BROWSER_UPSTREAM= (empty) turns this off. */
const BROWSER_UPSTREAM = process.env.BROWSER_UPSTREAM === undefined ? 'http://127.0.0.1:3300' : process.env.BROWSER_UPSTREAM;
const browserUp = BROWSER_UPSTREAM ? new URL(BROWSER_UPSTREAM) : null;
const isBrowserPath = u => browserUp && /^\/browse(\/|$|\?)/.test(u || '');
function browserHeaders(req) {
  const h = Object.assign({}, req.headers);
  h['x-forwarded-for'] = (req.headers['x-forwarded-for'] ? req.headers['x-forwarded-for'] + ', ' : '') + (req.socket.remoteAddress || '');
  return h;
}
function passToBrowser(req, res) {
  if (req.url === '/browse' || req.url.startsWith('/browse?')) { res.writeHead(301, { Location: '/browse/' + req.url.slice(7) }); return res.end(); }
  const up = http.request({ host: browserUp.hostname, port: browserUp.port, method: req.method, path: req.url.slice(7), headers: browserHeaders(req) }, r => {
    res.writeHead(r.statusCode, r.headers); r.pipe(res);
  });
  up.on('error', () => {
    if (res.headersSent) return res.destroy();
    res.writeHead(502, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' });
    res.end('<!doctype html><body style="font:15px system-ui;background:#1b2838;color:#c7d5e0;display:grid;place-items:center;height:100vh;margin:0"><p>The Mist Browser isn’t running on this server.</p>');
  });
  req.pipe(up);
}

/* ---------------- games run by other programs, at a path on every domain ----------------
 * /gta5/ goes to the GTA 5 server running on this machine. Being a path instead of a port, it works on
 * every name this server answers to (mistserver.space/gta5, infoforscholars.com/gta5, the IP...), and
 * nobody has to type :8080 or :8001.
 *  - The game server is looked for on each address in GTA5_UPSTREAM (default: 8001 and 8080, https and
 *    http) and the one that answers is used; GTA5_UPSTREAM= (empty) turns /gta5 off.
 *  - Requests a game page makes to root paths (/main.js) go to the game too, going by the Referer.
 *  - Redirects and links in the game's pages that point at host:8080 / host:8001 are rewritten to /gta5,
 *    so the address bar never shows the port. */
const https = require('https'), tls = require('tls');
const PATH_APPS = [
  { prefix: '/gta5', name: 'GTA 5', upstream: process.env.GTA5_UPSTREAM === undefined
      ? 'https://127.0.0.1:8001,http://127.0.0.1:8080,https://127.0.0.1:8080,http://127.0.0.1:8001' : process.env.GTA5_UPSTREAM }
].filter(a => a.upstream.trim()).map(a => {
  a.candidates = a.upstream.split(',').map(x => x.trim()).filter(Boolean).map(x => new URL(x));
  a.ports = [...new Set(a.candidates.map(u => u.port || (u.protocol === 'https:' ? '443' : '80')))];
  // http://anything:8080/... (also https, ws, wss and //host:8080) -> /gta5/...
  a.portLinks = new RegExp('(?:(?:https?|wss?):)?//[A-Za-z0-9.-]+:(?:' + a.ports.join('|') + ')(?=[/"\'`?#\\s)]|$)', 'g');
  return a;
});
/* ---------------- Panes repo (/panesrepo/) and start page (/panes/) ----------------
 * The server hosts Panes itself: it keeps a copy of the GitHub repo (a bare clone in DATA_DIR/panesrepo.git,
 * fetched every minute) and serves its files, so the bookmark never needs GitHub.
 *   /panesrepo/@head            the commit the server has now (the loader pins every file to it)
 *   /panesrepo/<commit>/<path>  a file at that commit (cached forever: commits never change)
 *   /panesrepo/<path>           a file at the newest commit
 * If git isn't installed or the clone fails, the same URLs are fetched from raw.githubusercontent.com.
 * /panes/ is a normal page that starts Panes, for when a site blocks the bookmark (strict Content-Security-Policy). */
const { execFile, spawn } = require('child_process');
const PANES_REPO = process.env.PANES_REPO || 'th3nu8/EaglercraftLauncher';
const PANES_BRANCH = process.env.PANES_BRANCH || 'main';
const PANES_GIT = path.join(DATA_DIR, 'panesrepo.git');
const repo = { ok: false, head: '', busy: false, apiSha: '', apiT: 0 };
const PR_TYPES = { '.html': 'text/html; charset=utf-8', '.htm': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8', '.json': 'application/json; charset=utf-8', '.txt': 'text/plain; charset=utf-8', '.md': 'text/plain; charset=utf-8',
  '.png': 'image/png', '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg', '.gif': 'image/gif', '.webp': 'image/webp', '.svg': 'image/svg+xml', '.ico': 'image/x-icon',
  '.wasm': 'application/wasm', '.mp3': 'audio/mpeg', '.ogg': 'audio/ogg', '.wav': 'audio/wav', '.mp4': 'video/mp4', '.webm': 'video/webm',
  '.woff': 'font/woff', '.woff2': 'font/woff2', '.ttf': 'font/ttf', '.zip': 'application/zip' };
function git(args, opts) {
  return new Promise((resolve, reject) => execFile('git', args, Object.assign({ maxBuffer: 1 << 20, timeout: 120000 }, opts || {}),
    (e, out, err) => e ? reject(new Error(String(err || e.message).trim().split('\n').pop())) : resolve(String(out).trim())));
}
async function syncRepo() {
  if (repo.busy || process.env.PANES_REPO_SYNC === '0') return;
  repo.busy = true;
  try {
    const url = process.env.PANES_REPO_URL || 'https://github.com/' + PANES_REPO + '.git';
    if (!fs.existsSync(path.join(PANES_GIT, 'HEAD'))) {
      await fsp.mkdir(DATA_DIR, { recursive: true });
      const tmp = PANES_GIT + '.tmp'; await fsp.rm(tmp, { recursive: true, force: true });
      await git(['clone', '--bare', '--single-branch', '--branch', PANES_BRANCH, url, tmp], { timeout: 600000 });
      await fsp.rename(tmp, PANES_GIT);
      console.log('Panes repo: cloned ' + PANES_REPO);
    } else {
      await git(['--git-dir', PANES_GIT, 'fetch', '--quiet', url, '+refs/heads/' + PANES_BRANCH + ':refs/heads/' + PANES_BRANCH]);
    }
    const head = await git(['--git-dir', PANES_GIT, 'rev-parse', 'refs/heads/' + PANES_BRANCH]);
    if (/^[0-9a-f]{40}$/.test(head)) { if (head !== repo.head && repo.head) console.log('Panes repo: now at ' + head.slice(0, 7)); repo.head = head; repo.ok = true; }
  } catch (e) {
    if (!repo.ok) console.error('Panes repo: ' + e.message + ' (serving files from GitHub instead)');
  } finally { repo.busy = false; }
}
setTimeout(syncRepo, 1000);
setInterval(syncRepo, 60000).unref();
async function githubHead() {   // only used when there is no local copy
  if (Date.now() - repo.apiT < 90000 && repo.apiSha) return repo.apiSha;
  try {
    const r = await fetch('https://api.github.com/repos/' + PANES_REPO + '/commits/' + PANES_BRANCH,
      { headers: { Accept: 'application/vnd.github.sha', 'User-Agent': 'panes-server' }, signal: AbortSignal.timeout(6000) });
    const sha = r.ok ? (await r.text()).trim() : '';
    if (/^[0-9a-f]{40}$/.test(sha)) { repo.apiSha = sha; repo.apiT = Date.now(); }
  } catch (e) {}
  return repo.apiSha;
}
const PR_OPEN = { 'Access-Control-Allow-Origin': '*', 'Cross-Origin-Resource-Policy': 'cross-origin', 'X-Content-Type-Options': 'nosniff' };
// /panesrepo/mirror?u=<url>: games whose file lives on another site (their "mirror" in versions.json) are fetched
// by this server, so they download on networks that block raw.githubusercontent.com. Only URLs listed in
// versions.json are allowed, so this can't be used as an open proxy.
const mirrorSet = { key: '', set: null, t: 0 };
async function mirrorAllowed(u) {
  const key = repo.ok ? repo.head : 'gh';
  if (mirrorSet.key !== key || !mirrorSet.set || (!repo.ok && Date.now() - mirrorSet.t > 300e3)) {
    let text = '';
    try {
      if (repo.ok) text = await git(['--git-dir', PANES_GIT, 'show', repo.head + ':versions.json'], { maxBuffer: 64 << 20 });
      else { const r = await fetch('https://raw.githubusercontent.com/' + PANES_REPO + '/' + PANES_BRANCH + '/versions.json', { signal: AbortSignal.timeout(15000) }); text = r.ok ? await r.text() : ''; }
    } catch (e) { text = ''; }
    const set = new Set();
    try { for (const g of JSON.parse(text).games || []) for (const v of g.versions || []) { if (v.mirror) set.add(v.mirror); if (/^https?:\/\//.test(v.file || '')) set.add(v.file); } } catch (e) {}
    if (set.size) { mirrorSet.key = key; mirrorSet.set = set; mirrorSet.t = Date.now(); }
  }
  return !!(mirrorSet.set && mirrorSet.set.has(u));
}
async function serveMirror(req, res, u) {
  if (!u || !/^https:\/\//.test(u) || !(await mirrorAllowed(u))) return fail(res, 403, 'That file isn’t a Panes game mirror.');
  let up;
  try { up = await fetch(u, { headers: { 'User-Agent': 'panes-server', 'Accept-Encoding': 'identity' }, signal: AbortSignal.timeout(120000) }); }
  catch (e) { return fail(res, 502, 'Couldn’t reach the game’s mirror.'); }
  if (!up.ok) { try { up.body && up.body.cancel(); } catch (e) {} return fail(res, up.status === 404 ? 404 : 502, up.status === 404 ? 'Not found.' : 'Mirror error (HTTP ' + up.status + ').'); }
  const h = Object.assign({ 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'public, max-age=3600' }, PR_OPEN);
  if (up.headers.get('content-length') && !up.headers.get('content-encoding')) h['Content-Length'] = up.headers.get('content-length');
  res.writeHead(200, h);
  if (req.method === 'HEAD' || !up.body) { try { up.body && up.body.cancel(); } catch (e) {} return res.end(); }
  require('stream').Readable.fromWeb(up.body).on('error', () => res.destroy()).pipe(res);
}
async function servePanesRepo(req, res, p, url) {
  if (req.method === 'OPTIONS') { res.writeHead(204, CORS); return res.end(); }
  if (req.method !== 'GET' && req.method !== 'HEAD') return fail(res, 405, 'Method not allowed.');
  let rest; try { rest = decodeURIComponent(p.replace(/^\/panesrepo\/?/, '')); } catch (e) { return fail(res, 400, 'Bad path.'); }
  if (rest === 'mirror') return serveMirror(req, res, url ? url.searchParams.get('u') : '');
  if (rest === '@head') {
    const sha = repo.ok ? repo.head : await githubHead();
    res.writeHead(sha ? 200 : 503, Object.assign({ 'Content-Type': 'text/plain; charset=utf-8', 'Cache-Control': 'no-store' }, PR_OPEN));
    return res.end(sha);
  }
  let ref = null, m = /^([0-9a-f]{40})\/(.+)$/.exec(rest);
  if (m) { ref = m[1]; rest = m[2]; }
  if (!rest || rest.split('/').some(x => !x || x === '.' || x === '..' || x === '.git') || /[\\\0]/.test(rest)) return fail(res, 400, 'Bad path.');
  const type = PR_TYPES[path.extname(rest).toLowerCase()] || 'application/octet-stream';
  const cache = ref ? 'public, max-age=31536000, immutable' : 'no-cache';
  if (repo.ok) {
    const commit = ref || repo.head;
    let entry = '';
    try { entry = await git(['--git-dir', PANES_GIT, 'ls-tree', '-l', commit, '--', rest]); } catch (e) { entry = ''; }
    const e = /^\d+ blob ([0-9a-f]{40}) +(\d+)\t/.exec(entry);
    if (!e) return fail(res, 404, 'Not found.');
    const etag = '"' + e[1] + '"';
    if (req.headers['if-none-match'] === etag) { res.writeHead(304, Object.assign({ ETag: etag, 'Cache-Control': cache }, PR_OPEN)); return res.end(); }
    res.writeHead(200, Object.assign({ 'Content-Type': type, 'Content-Length': e[2], ETag: etag, 'Cache-Control': cache }, PR_OPEN));
    if (req.method === 'HEAD') return res.end();
    const cat = spawn('git', ['--git-dir', PANES_GIT, 'cat-file', 'blob', e[1]], { stdio: ['ignore', 'pipe', 'ignore'] });
    cat.stdout.pipe(res); cat.on('error', () => res.destroy());
    res.on('close', () => { if (cat.exitCode === null) cat.kill(); });
    return;
  }
  // no local copy (yet): pass the file through from GitHub
  let up;
  try {
    up = await fetch('https://raw.githubusercontent.com/' + PANES_REPO + '/' + (ref || PANES_BRANCH) + '/' + rest.split('/').map(encodeURIComponent).join('/'),
      { headers: { 'User-Agent': 'panes-server' }, signal: AbortSignal.timeout(60000) });
  } catch (e) { return fail(res, 502, 'Couldn’t reach GitHub.'); }
  if (!up.ok) { try { up.body && up.body.cancel(); } catch (e) {} return fail(res, up.status === 404 ? 404 : 502, up.status === 404 ? 'Not found.' : 'GitHub error.'); }
  // (no Content-Length: fetch() has already un-gzipped the body, so GitHub's length would be wrong)
  res.writeHead(200, Object.assign({ 'Content-Type': type, 'Cache-Control': cache }, PR_OPEN));
  if (req.method === 'HEAD' || !up.body) { try { up.body && up.body.cancel(); } catch (e) {} return res.end(); }
  require('stream').Readable.fromWeb(up.body).on('error', () => res.destroy()).pipe(res);
}
const PANES_PAGE = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Panes</title></head>
<body id="el-blank" style="margin:0;height:100vh;display:grid;place-items:center;background:#1b1b1b;color:#cfcfcf;font:15px system-ui,-apple-system,sans-serif;text-align:center;padding:0 24px">
<div id="m">Loading Panes…</div>
<script>
(function () {
  function load(base, code) { window.EAGLER_LAUNCHER_BASE = base; var s = document.createElement('script'); s.textContent = code; document.body.appendChild(s); }
  function text(u) { return fetch(u, { cache: 'no-store' }).then(function (r) { if (!r.ok) throw 'HTTP ' + r.status; return r.text(); }); }
  var here = location.origin + '/panesrepo/';
  text(here + 'loader.js').then(function (c) { load(here, c); }, function () {
    return text('https://raw.githubusercontent.com/${PANES_REPO}/${PANES_BRANCH}/loader.js?' + Date.now()).then(function (c) { load('', c); });
  }).catch(function (e) { document.getElementById('m').textContent = 'Panes couldn’t load (' + e + '). Check your connection, then reload this page.'; });
})();
</script></body></html>`;
function servePanesStart(req, res) {
  if (req.method !== 'GET' && req.method !== 'HEAD') return fail(res, 405, 'Method not allowed.');
  res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-cache', 'Referrer-Policy': 'no-referrer' });
  res.end(req.method === 'HEAD' ? undefined : PANES_PAGE);
}

/* ---------------- Imitator (the emulator app in the Panes Store) ----------------
 * /imitator/        the app (IMITATOR_DIR/app: library, BIOS files, player)
 * /imitator/data/   EmulatorJS and its cores (RetroArch in WebAssembly). Served from IMITATOR_DIR/node_modules when
 *                   server/imitator-setup.sh has installed them, otherwise fetched once from the EmulatorJS CDN and
 *                   kept in DATA_DIR/imitator-cache, so players only ever talk to this server.
 * Every response is cross-origin isolated (COOP/COEP) so PSP and DOS, which need threads, work in their own tab. */
const IMITATOR_DIR = path.resolve(process.env.IMITATOR_DIR || path.join(__dirname, 'imitator'));
const IMITATOR_CDN = (process.env.IMITATOR_CDN || 'https://cdn.emulatorjs.org/4.2.3/data/').replace(/\/?$/, '/');
const IMITATOR_CACHE = path.join(DATA_DIR, 'imitator-cache');
const IMI_TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.json': 'application/json',
  '.png': 'image/png', '.svg': 'image/svg+xml', '.wasm': 'application/wasm', '.data': 'application/octet-stream', '.zip': 'application/zip', '.7z': 'application/octet-stream', '.txt': 'text/plain; charset=utf-8' };
const IMI_SCRIPTS = ['emulator.js', 'nipplejs.js', 'shaders.js', 'storage.js', 'gamepad.js', 'GameManager.js', 'socket.io.min.js', 'compression.js'];
let imiMin = null;   // the npm package has no emulator.min.js: join its scripts in the same order the loader would
const imiFetching = new Map();
function imiHeaders(type, long, extra) {
  return Object.assign({ 'Content-Type': type, 'Cross-Origin-Opener-Policy': 'same-origin', 'Cross-Origin-Embedder-Policy': 'require-corp',
    'Cross-Origin-Resource-Policy': 'same-origin', 'X-Content-Type-Options': 'nosniff', 'Cache-Control': long ? 'public, max-age=604800' : 'no-cache' }, extra || {});
}
async function imiSendFile(req, res, file, type, long) {
  let st; try { st = await fsp.stat(file); } catch (e) { return false; }
  if (!st.isFile()) return false;
  const etag = '"' + st.size.toString(36) + '-' + Math.floor(st.mtimeMs).toString(36) + '"';
  if (req.headers['if-none-match'] === etag) { res.writeHead(304, imiHeaders(type, long, { ETag: etag })); res.end(); return true; }
  res.writeHead(200, imiHeaders(type, long, { 'Content-Length': st.size, ETag: etag }));
  if (req.method === 'HEAD') { res.end(); return true; }
  fs.createReadStream(file).pipe(res); return true;
}
// where a data/ file lives in the npm install (@emulatorjs/emulatorjs + @emulatorjs/core-*)
function imiLocal(rel) {
  const nm = path.join(IMITATOR_DIR, 'node_modules', '@emulatorjs');
  let m = /^cores\/reports\/([\w-]+)\.json$/.exec(rel); if (m) return path.join(nm, 'core-' + m[1], 'reports', m[1] + '.json');
  m = /^cores\/([\w]+?)(-thread)?(-legacy)?-wasm\.data$/.exec(rel); if (m) return path.join(nm, 'core-' + m[1], rel.slice(6));
  return path.join(nm, 'emulatorjs', 'data', rel);
}
async function imiData(req, res, rel) {
  const type = IMI_TYPES[path.extname(rel).toLowerCase()] || 'application/octet-stream';
  if (rel === 'emulator.min.js' || rel === 'emulator.min.css') {
    const base = path.join(IMITATOR_DIR, 'node_modules', '@emulatorjs', 'emulatorjs', 'data');
    if (fs.existsSync(path.join(base, 'src', 'emulator.js'))) {
      if (rel === 'emulator.min.css') return imiSendFile(req, res, path.join(base, 'emulator.css'), type, true) || fail(res, 404, 'Not found.');
      // (its update check calls a third-party site on every game start; Imitator is pinned to one version, so skip it)
      if (!imiMin) imiMin = Buffer.from(IMI_SCRIPTS.map(f => fs.readFileSync(path.join(base, 'src', f), 'utf8')).join('\n;\n').replace('checkForUpdates() {', 'checkForUpdates() { return;'));
      res.writeHead(200, imiHeaders(type, true, { 'Content-Length': imiMin.length })); return res.end(req.method === 'HEAD' ? undefined : imiMin);
    }
  }
  if (await imiSendFile(req, res, imiLocal(rel), type, true)) return;
  const cached = path.join(IMITATOR_CACHE, rel);
  if (await imiSendFile(req, res, cached, type, true)) return;
  if (!IMITATOR_CDN || process.env.IMITATOR_CDN === '') return fail(res, 404, 'Not installed on this server.');
  // fetch it once from the CDN (one download shared by everyone asking at the same time), then serve from disk
  let job = imiFetching.get(rel);
  if (!job) {
    job = (async () => {
      const r = await fetch(IMITATOR_CDN + rel.split('/').map(encodeURIComponent).join('/'));
      if (!r.ok) return r.status;
      const buf = Buffer.from(await r.arrayBuffer());
      await fsp.mkdir(path.dirname(cached), { recursive: true });
      const tmp = cached + '.' + process.pid + '.tmp'; await fsp.writeFile(tmp, buf); await fsp.rename(tmp, cached);
      return 200;
    })().catch(e => { console.error('imitator cdn ' + rel + ': ' + e.message); return 502; }).finally(() => imiFetching.delete(rel));
    imiFetching.set(rel, job);
  }
  const status = await job;
  if (status === 200 && await imiSendFile(req, res, cached, type, true)) return;
  return fail(res, status === 404 ? 404 : 502, status === 404 ? 'Not found.' : 'Couldn’t download the emulator files.');
}
async function serveImitator(req, res) {
  if (req.method !== 'GET' && req.method !== 'HEAD') return fail(res, 405, 'Method not allowed.');
  const u = new URL(req.url, 'http://x');
  let rel; try { rel = decodeURIComponent(u.pathname.slice('/imitator'.length)); } catch (e) { return fail(res, 400, 'Bad path.'); }
  if (rel === '') { res.writeHead(301, { Location: '/imitator/' + u.search }); return res.end(); }
  rel = rel.replace(/^\/+/, '');
  if (rel.split('/').some(x => x === '..' || x.startsWith('.')) || rel.includes('\\') || rel.includes('\0')) return fail(res, 400, 'Bad path.');
  if (rel.startsWith('data/')) return imiData(req, res, rel.slice(5));
  if (rel === '') rel = 'index.html';
  const type = IMI_TYPES[path.extname(rel).toLowerCase()];
  if (type && await imiSendFile(req, res, path.join(IMITATOR_DIR, 'app', rel), type, false)) return;
  if (rel === 'index.html') { res.writeHead(503, imiHeaders('text/html; charset=utf-8', false)); return res.end('<!doctype html><title>Imitator</title><body style="font:16px system-ui;background:#0e1015;color:#eee;display:grid;place-items:center;height:100vh;margin:0;text-align:center"><div><h2>Imitator isn’t set up on this server yet</h2><p>Run <code>server/imitator-setup.sh</code> on the Panes server.</p></div>'); }
  return fail(res, 404, 'Not found.');
}

const MIST_ONLY = /^\/(api|browse|assets|pt|getmist|getpanes|panes|panesrepo|overboost|withourselves|imitator)(\/|$|\?)/;      // never handed to a game
function pathAppFor(req) {
  const u = req.url || '';
  for (const a of PATH_APPS) {
    if (u === a.prefix || u.startsWith(a.prefix + '?')) return { app: a, redirect: a.prefix + '/' + u.slice(a.prefix.length) };
    if (u.startsWith(a.prefix + '/')) return { app: a, path: u.slice(a.prefix.length) };
  }
  if (!PATH_APPS.length || MIST_ONLY.test(u) || !req.headers.referer) return null;
  let ref; try { ref = new URL(req.headers.referer); } catch (e) { return null; }
  if (ref.hostname !== String(req.headers.host || '').replace(/:\d+$/, '')) return null;   // same site (the port can differ behind nginx)
  for (const a of PATH_APPS) if (ref.pathname.startsWith(a.prefix + '/')) return { app: a, path: u };
  return null;
}

// which address the game server is on: the first candidate that answers properly (checked again on errors)
function probe(U) {
  return new Promise(resolve => {
    const secure = U.protocol === 'https:';
    const r = (secure ? https : http).request({ host: U.hostname, port: U.port || (secure ? 443 : 80), method: 'GET', path: '/', timeout: 4000, rejectUnauthorized: false }, res => {
      res.resume();
      // serve_https.py answers plain http with a redirect to https: that's the wrong scheme, not the game
      const loc = res.headers.location || '';
      if (res.statusCode >= 300 && res.statusCode < 400 && /^https:/i.test(loc) && !secure) return resolve('wants https');
      resolve(res.statusCode < 500 ? 'ok ' + res.statusCode : 'answered ' + res.statusCode);
    });
    r.on('timeout', () => { r.destroy(new Error('no answer in 4 s')); });
    r.on('error', e => resolve(e.code === 'ECONNREFUSED' ? 'nothing listening' : (e.code || e.message)));
    r.end();
  });
}
function upstreamFor(a) {
  if (a.found && Date.now() - a.foundAt < 5 * 60e3) return Promise.resolve(a.found);
  if (!a.finding) a.finding = (async () => {
    a.checks = [];
    for (const U of a.candidates) {
      const r = await probe(U);
      a.checks.push({ address: U.href, result: r });
      if (/^ok/.test(r)) { a.found = U; a.foundAt = Date.now(); return U; }
    }
    a.found = null;
    return null;
  })().finally(() => { a.finding = null; });
  return a.finding;
}
function appRequestHeaders(req, a, U) {
  const h = Object.assign({}, req.headers);
  h['x-forwarded-host'] = req.headers.host || '';
  h['x-forwarded-proto'] = req.headers['x-forwarded-proto'] || 'https';
  h['x-forwarded-prefix'] = a.prefix;
  h['x-forwarded-for'] = (req.headers['x-forwarded-for'] ? req.headers['x-forwarded-for'] + ', ' : '') + (req.socket.remoteAddress || '');
  h.host = U.host;
  return h;
}
function appLocation(loc, a, U) {
  try {
    const l = new URL(loc, U);
    const port = l.port || (/^(https|wss):$/.test(l.protocol) ? '443' : '80');
    if (l.host !== U.host && !a.ports.includes(port)) return loc;   // somewhere else entirely
    return (l.pathname.startsWith(a.prefix + '/') ? '' : a.prefix) + l.pathname + l.search + l.hash;
  } catch (e) { return loc; }
}
const REWRITE_TYPES = /text\/html|javascript|json|text\/css|text\/plain|xml/i;
function appDown(res, a) {
  if (res.headersSent) return res.destroy();
  // 503, not 502: Cloudflare swaps an origin's 502 for its own "Bad gateway" page, hiding this one
  res.writeHead(503, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store', 'Retry-After': '30' });
  const esc = t => String(t).replace(/[&<>]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;' }[c]));
  const tried = (a.checks || []).map(c => '<li>' + esc(c.address) + ' — ' + esc(c.result) + '</li>').join('');
  res.end('<!doctype html><body style="font:15px system-ui;background:#0b0b12;color:#ccc;display:grid;place-items:center;min-height:100vh;margin:0"><div style="max-width:560px;padding:20px">' +
    '<h2 style="color:#fff;margin:0 0 8px">' + a.name + ' isn’t running on the server right now</h2><p>Try again in a minute.</p>' +
    (tried ? '<p style="color:#888;font-size:13px">The Mist server looked for it here:</p><ul style="color:#888;font-size:13px">' + tried + '</ul>' : '') + '</div>');
}
async function passToApp(req, res, m) {
  const a = m.app;
  if (m.redirect) { res.writeHead(301, { Location: m.redirect }); return res.end(); }
  const U = await upstreamFor(a);
  if (!U) { req.resume(); return appDown(res, a); }
  const secure = U.protocol === 'https:';
  const headers = appRequestHeaders(req, a, U);
  delete headers['accept-encoding'];      // plain bodies, so links to :8080 can be rewritten
  const up = (secure ? https : http).request({
    host: U.hostname, port: U.port || (secure ? 443 : 80), method: req.method, path: m.path || '/',
    headers, rejectUnauthorized: false      // it's on this machine; its certificate is for the domain, not 127.0.0.1
  }, r => {
    const h = Object.assign({}, r.headers);
    // plain http reached a server that now wants https (serve_https.py does that): switch and ask again
    if (!secure && r.statusCode >= 300 && r.statusCode < 400 && h.location && !m.retried) {
      let l = null; try { l = new URL(h.location, U); } catch (e) {}
      if (l && l.protocol === 'https:' && (l.port || '443') === (U.port || '80')) {
        r.resume(); a.found = null; m.retried = true;
        return passToApp(req, res, m).catch(() => appDown(res, a));
      }
    }
    if (h.location) h.location = appLocation(h.location, a, U);
    // lets the game use SharedArrayBuffer inside Mist's frame (Chrome/Edge 137+)
    if (!h['document-isolation-policy'] && /html/.test(h['content-type'] || '')) h['document-isolation-policy'] = 'isolate-and-require-corp';
    const len = +(h['content-length'] || 0);
    if (req.method !== 'HEAD' && !h['content-encoding'] && REWRITE_TYPES.test(h['content-type'] || '') && len < 30e6 && r.statusCode !== 206) {
      const chunks = []; let size = 0;
      r.on('data', c => { chunks.push(c); size += c.length; if (size > 30e6) r.destroy(); });
      r.on('end', () => {
        let body = Buffer.concat(chunks);
        const text = body.toString('utf8');
        a.portLinks.lastIndex = 0;
        if (a.portLinks.test(text)) body = Buffer.from(text.replace(a.portLinks, a.prefix), 'utf8');
        delete h['transfer-encoding'];
        h['content-length'] = body.length;
        res.writeHead(r.statusCode, r.statusMessage, h); res.end(body);
      });
      r.on('error', () => res.destroy());
      return;
    }
    res.writeHead(r.statusCode, r.statusMessage, h); r.pipe(res);
  });
  up.on('error', () => {
    a.found = null;
    // the game server moved (other port or http/https): look again once for requests that can be repeated
    if (!m.retried && !res.headersSent && (req.method === 'GET' || req.method === 'HEAD')) { m.retried = true; return passToApp(req, res, m).catch(() => appDown(res, a)); }
    appDown(res, a);
  });
  req.on('aborted', () => up.destroy());
  req.pipe(up);
}
async function appUpgrade(req, socket, head, m) {
  const a = m.app, U = await upstreamFor(a);
  if (!U) return socket.destroy();
  const secure = U.protocol === 'https:', port = +U.port || (secure ? 443 : 80);
  const onConnect = () => {
    const h = appRequestHeaders(req, a, U);
    up.write(`${req.method} ${m.path || '/'} HTTP/1.1\r\n` + Object.keys(h).map(k => `${k}: ${h[k]}`).join('\r\n') + '\r\n\r\n');
    if (head && head.length) up.write(head);
    socket.pipe(up); up.pipe(socket);
  };
  const up = secure ? tls.connect({ host: U.hostname, port, rejectUnauthorized: false }, onConnect) : require('net').connect(port, U.hostname, onConnect);
  up.on('error', () => socket.destroy()); socket.on('error', () => up.destroy());
}

const mainServer = http.createServer((req, res) => {
  if (isBrowserPath(req.url)) return passToBrowser(req, res);
  if (/^\/imitator(\/|$|\?)/.test(req.url || '')) return serveImitator(req, res).catch(e => { console.error('imitator:', e.message); if (!res.headersSent) fail(res, 500, 'Imitator error.'); else res.destroy(); });
  if (req.url === '/gta5/__status' || req.url === '/api/gta5-status') {
    // what /gta5 is doing: which address the game was found on, or what each one answered
    const a = PATH_APPS[0];
    if (!a) { res.writeHead(200, { 'Content-Type': 'application/json' }); return res.end('{"enabled":false}'); }
    a.found = null;
    return upstreamFor(a).then(U => {
      res.writeHead(200, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
      res.end(JSON.stringify({ enabled: true, using: U ? U.href : null, checked: a.checks, host: req.headers.host || null }, null, 1));
    });
  }
  const app = pathAppFor(req);
  if (app) return passToApp(req, res, app).catch(() => appDown(res, app.app));
  handle(req, res).catch(e => {
    console.error(e);
    if (!res.headersSent) fail(res, 500, 'Server error.'); else res.destroy();
  });
});
mainServer.on('upgrade', (req, socket, head) => {
  if (!isBrowserPath(req.url)) { const app = pathAppFor(req); return app && !app.redirect ? appUpgrade(req, socket, head, app).catch(() => socket.destroy()) : socket.destroy(); }
  const up = require('net').connect(+browserUp.port || 80, browserUp.hostname, () => {
    const h = browserHeaders(req);
    up.write(`${req.method} ${req.url.slice(7)} HTTP/1.1\r\n` + Object.keys(h).map(k => `${k}: ${h[k]}`).join('\r\n') + '\r\n\r\n');
    if (head && head.length) up.write(head);
    socket.pipe(up); up.pipe(socket);
  });
  up.on('error', () => socket.destroy()); socket.on('error', () => up.destroy());
  up.setTimeout(0); socket.setTimeout(0);
});
mainServer.listen(PORT, HOST, () => {
  console.log(`Eaglercraft save server on http://${HOST}:${PORT}  (data: ${DATA_DIR}, signups: ${ALLOW_SIGNUPS})`);
  getBrowserSecret();      // make sure the browser service can find the shared secret
  const added = ensureOwnerFriends();
  if (OWNER_FRIEND) console.log(ownerUser() ? `Everyone is friends with ${ownerUser().name}` + (added ? ` (added ${added})` : '') : `OWNER_FRIEND ${OWNER_FRIEND} has no account yet`);
});
