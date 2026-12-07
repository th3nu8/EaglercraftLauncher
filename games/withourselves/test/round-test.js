// Plays whole rounds: one connected player with bots, until someone wins. Checks the core rules hold up.
process.env.QUICK_WAIT = '3';
const { server, rooms } = require('../server.js');
const WebSocket = require('ws');
const assert = require('assert');
const M = require('../shared/map.js');
server.listen(0, '127.0.0.1', async () => {
  const port = server.address().port, url = 'ws://127.0.0.1:' + port + '/ws';
  function client(name) {
    const ws = new WebSocket(url), c = { ws, msgs: [], last: {}, on: {} };
    ws.on('message', d => { const m = JSON.parse(d); c.msgs.push(m); c.last[m.t] = m; (c.on[m.t] || []).forEach(f => f(m)); });
    c.send = m => ws.send(JSON.stringify(m));
    c.wait = (t, ms = 300000) => new Promise((res, rej) => { const to = setTimeout(() => rej(new Error('timeout waiting for ' + t)), ms); (c.on[t] = c.on[t] || []).push(m => { clearTimeout(to); res(m); }); });
    return new Promise(r => ws.on('open', () => { c.send({ t: 'hello', name }); r(c); }));
  }
  const results = {};
  for (let round = 0; round < 3; round++) {
    const a = await client('Tester'), b = await client('Second');
    a.send({ t: 'create' }); const room = await a.wait('room');
    b.send({ t: 'join', code: room.code }); await b.wait('room');
    a.send({ t: 'settings', s: { discuss: 0, vote: 15, killCd: 10, tasks: 3, doubles: round === 2 ? 2 : 1 } });
    for (let i = 0; i < 6; i++) a.send({ t: 'bot', add: true });
    await new Promise(r => setTimeout(r, 300));
    assert.strictEqual(a.last.room.players.length, 8, 'eight players');
    a.send({ t: 'start' });
    const sa = await a.wait('start'), sb = await b.wait('start');
    assert(['crew', 'double'].includes(sa.role));
    if (sa.role === 'crew') assert.deepStrictEqual(sa.doubles, [], 'crew must not learn the doubles');
    let meetings = 0, ejects = 0;
    for (const c of [a, b]) {
      c.on.meeting = [() => { meetings += c === a ? 1 : 0; setTimeout(() => c.send({ t: 'vote', id: 'skip' }), 200); }];
      c.on.result = [m => { if (c === a && m.ejected) ejects++; }];
    }
    // the two connected players walk to their tasks and do them, like a person would (20 position updates a second)
    const walkers = [[a, sa], [b, sb]].map(([c, st]) => {
      const me = { x: st.x, y: st.y, tasks: st.tasks.map(t => t.id), path: null, doing: null, until: 0, alive: true };
      c.on.pos = [m => { me.x = m.x; me.y = m.y; me.path = null; }];
      c.on.resume = [m => { me.x = m.x; me.y = m.y; me.path = null; me.doing = null; }];
      c.on.killed = [() => { me.alive = false; }];
      c.on.taskOk = [m => { me.tasks = me.tasks.filter(x => x !== m.id); }];
      return setInterval(() => {
        if (st.role !== 'crew' || !me.tasks.length) return;
        const t = Date.now();
        if (me.doing) { if (t >= me.until) { c.send({ t: 'taskDone', id: me.doing }); me.doing = null; } return; }
        const tk = M.TASK_BY[me.tasks[0]];
        if (Math.hypot(tk.x - me.x, tk.y - me.y) < 0.9) { c.send({ t: 'taskStart', id: tk.id }); me.doing = tk.id; me.until = t + M.TASK_TYPES[tk.type].min * 1000 + 300; return; }
        if (!me.path || !me.path.length) me.path = me.alive ? M.path(me.x, me.y, tk.x, tk.y) : [{ x: tk.x, y: tk.y }];
        let step = 4.2 * 0.05;
        while (step > 0 && me.path && me.path.length) { const n = me.path[0], d = Math.hypot(n.x - me.x, n.y - me.y); if (d <= step) { me.x = n.x; me.y = n.y; me.path.shift(); step -= d; } else { me.x += (n.x - me.x) / d * step; me.y += (n.y - me.y) / d * step; step = 0; } }
        c.send({ t: 'pos', x: me.x, y: me.y, m: 1 });
      }, 50);
    });
    const t0 = Date.now(), prog = setInterval(() => {
      const r = [...rooms.values()].find(x => x.players.some(p => p.name === 'Tester'));
      if (r) console.log('   ', Math.round((Date.now() - t0) / 1000) + 's', r.state, r.players.map(p => p.name[0] + (p.role === 'double' ? '*' : '') + (p.alive ? '' : '†') + p.tasks.filter(t => t.done).length).join(' '));
    }, 20000);
    const over = await a.wait('over');
    walkers.forEach(clearInterval); clearInterval(prog);
    console.log('round', round + 1, '→', over.winner, '-', over.why, '| meetings', meetings, 'ejections', ejects, '| alive', over.roles.filter(r => r.alive).length + '/' + over.roles.length);
    results[over.winner] = (results[over.winner] || 0) + 1;
    a.ws.close(); b.ws.close();
  }
  console.log('wins:', results);
  process.exit(0);
});
