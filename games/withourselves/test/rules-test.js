// Rules that a whole-round test rarely hits: voting a Double out, and the Doubles winning by kills.
process.env.WO_TEST_DOUBLE = 'Dee';
const { server } = require('../server.js');
const WebSocket = require('ws'), assert = require('assert'), M = require('../shared/map.js');
const sleep = ms => new Promise(r => setTimeout(r, ms));
server.listen(0, '127.0.0.1', async () => {
  const url = 'ws://127.0.0.1:' + server.address().port + '/ws';
  function client(name) {
    const ws = new WebSocket(url), c = { ws, last: {}, on: {}, x: 0, y: 0, name };
    ws.on('message', d => { const m = JSON.parse(d); c.last[m.t] = m; if (m.t === 'start' || m.t === 'resume' || m.t === 'pos') { c.x = m.x; c.y = m.y; } (c.on[m.t] || []).splice(0).forEach(f => f(m)); });
    c.send = m => ws.send(JSON.stringify(m));
    c.wait = t => new Promise((res, rej) => { const to = setTimeout(() => rej(new Error(name + ' timeout waiting for ' + t)), 60000); (c.on[t] = c.on[t] || []).push(m => { clearTimeout(to); res(m); }); });
    c.walkTo = async (x, y) => { const path = M.path(c.x, c.y, x, y) || []; for (const n of path) { while (Math.hypot(n.x - c.x, n.y - c.y) > 0.01) { const d = Math.hypot(n.x - c.x, n.y - c.y), s = Math.min(d, 0.2); c.x += (n.x - c.x) / d * s; c.y += (n.y - c.y) / d * s; c.send({ t: 'pos', x: c.x, y: c.y, m: 1 }); await sleep(50); } } };
    return new Promise(r => ws.on('open', () => { c.send({ t: 'hello', name }); setTimeout(() => r(c), 100); }));
  }
  async function room(names) {
    const cs = []; for (const n of names) cs.push(await client(n));
    cs[0].send({ t: 'create' }); const r = await cs[0].wait('room');
    for (const c of cs.slice(1)) { c.send({ t: 'join', code: r.code }); await c.wait('room'); }
    cs[0].send({ t: 'settings', s: { discuss: 0, vote: 15, killCd: 10 } }); await sleep(200);
    cs.forEach(c => c.wait('start')); cs[0].send({ t: 'start' }); await sleep(400);
    return cs;
  }
  // 1) the crew vote the Double out
  let [A, B, C, D] = await room(['Ann', 'Bo', 'Cy', 'Dee']);
  assert.strictEqual(D.last.start.role, 'double'); assert.strictEqual(A.last.start.role, 'crew');
  await sleep(15500);
  const meet = A.wait('meeting'); A.send({ t: 'emergency' }); await meet; await sleep(300);
  const res = A.wait('result'), over = A.wait('over');
  for (const c of [A, B, C]) c.send({ t: 'vote', id: D.last.start.players.find(p => p.name === 'Dee').id });
  D.send({ t: 'vote', id: 'skip' });
  const r1 = await res; assert(r1.ejected && r1.wasDouble === true, 'Dee ejected as a Double');
  const o1 = await over; assert.strictEqual(o1.winner, 'crew'); console.log('vote-out:', o1.winner, '-', o1.why);
  [A, B, C, D].forEach(c => c.ws.close()); await sleep(300);
  // 2) the Double catches the crew alone
  [A, B, C, D] = await room(['Ann', 'Bo', 'Cy', 'Dee']);
  const ids = Object.fromEntries(D.last.start.players.map(p => [p.name, p.id]));
  await sleep(12500);
  for (const v of [A, B]) {
    await D.walkTo(v.x, v.y);
    D.send({ t: 'kill', id: ids[v.name] }); await sleep(300);
    assert(v.last.killed, v.name + ' was killed');
    D.last.pos && (D.x = D.last.pos.x, D.y = D.last.pos.y);
    if (v === A) await sleep(10500);
  }
  const o2 = await D.wait('over').catch(() => D.last.over) || D.last.over;
  assert.strictEqual(o2.winner, 'doubles'); console.log('kills:', o2.winner, '-', o2.why);
  process.exit(0);
});
