#!/usr/bin/env node
// Sends one console command to a Panes Eaglercraft server over RCON and prints the reply.
//   sudo mc list      sudo mc op Steve      sudo mc say Server restarting soon      (the survival server)
//   sudo mc -s skyblock op Steve      sudo mc -s hub list      sudo mc -s bedwars bw list
'use strict';
const net = require('net'), fs = require('fs');
const PORTS = { survival: 25575, main: 25575, hub: 25578, bedwars: 25579, skyblock: 25580 };
let args = process.argv.slice(2), server = 'survival';
if (args[0] === '-s' || args[0] === '--server') { server = (args[1] || '').toLowerCase(); args = args.slice(2); }
if (!PORTS[server]) { console.error('Unknown server "' + server + '". Use one of: survival, hub, bedwars, skyblock'); process.exit(1); }
const cmd = args.join(' ').trim();
if (!cmd) { console.log('Usage: mc [-s survival|hub|bedwars|skyblock] <command>   e.g.  mc list  |  mc op <name>  |  mc -s skyblock op <name>'); process.exit(1); }
let pass;
try { pass = fs.readFileSync(process.env.EAGLERMC_RCON_FILE || '/opt/eaglermc/rcon.pass', 'utf8').trim(); }
catch (e) { console.error('Can’t read the RCON password (run with sudo).'); process.exit(1); }
const port = +process.env.EAGLERMC_RCON_PORT || PORTS[server];
function packet(id, type, body) {
  const b = Buffer.from(body, 'utf8'), p = Buffer.alloc(14 + b.length);
  p.writeInt32LE(10 + b.length, 0); p.writeInt32LE(id, 4); p.writeInt32LE(type, 8); b.copy(p, 12); return p;
}
const sock = net.connect(port, '127.0.0.1');
let buf = Buffer.alloc(0), authed = false;
const fail = m => { console.error(m); process.exit(1); };
sock.setTimeout(8000, () => fail('The server didn’t answer. Is it running?  systemctl status ' + (server === 'survival' || server === 'main' ? 'eaglermc-paper' : 'eaglermc-' + server)));
sock.on('error', e => fail(e.code === 'ECONNREFUSED' ? 'The server isn’t running (or is still starting).' : e.message));
sock.on('connect', () => sock.write(packet(1, 3, pass)));
sock.on('data', d => {
  buf = Buffer.concat([buf, d]);
  while (buf.length >= 4) {
    const len = buf.readInt32LE(0); if (buf.length < len + 4) return;
    const id = buf.readInt32LE(4), body = buf.slice(12, 4 + len - 2).toString('utf8');
    buf = buf.slice(len + 4);
    if (!authed) { if (id === -1) fail('Wrong RCON password.'); authed = true; sock.write(packet(2, 2, cmd)); continue; }
    if (id === 2) { const out = body.replace(/§./g, '').trim(); if (out) console.log(out); sock.end(); process.exit(0); }
  }
});
