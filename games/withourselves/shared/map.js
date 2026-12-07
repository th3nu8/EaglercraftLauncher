/* With Ourselves: the station map and the geometry rules shared by the server and the browser.
 * Units are tiles (the client draws a tile at whatever pixel size fits the screen). Tile (x, y) covers
 * [x, x+1) × [y, y+1). Layout, names and art are original to this game. */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) module.exports = factory();
  else root.WOMap = factory();
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';
  var W = 64, H = 44;
  var ROOMS = [
    { id: 'commons', name: 'Commons', x: 26, y: 15, w: 13, h: 13, floor: '#3b4256', alt: '#353b4e' },
    { id: 'observatory', name: 'Observatory', x: 23, y: 2, w: 19, h: 8, floor: '#2e3550', alt: '#29304a' },
    { id: 'power', name: 'Power', x: 4, y: 2, w: 10, h: 9, floor: '#4a4430', alt: '#433d2b' },
    { id: 'comms', name: 'Comms', x: 51, y: 2, w: 10, h: 9, floor: '#30454a', alt: '#2b3f44' },
    { id: 'greenhouse', name: 'Greenhouse', x: 5, y: 15, w: 11, h: 13, floor: '#2f4a35', alt: '#2a4330' },
    { id: 'medbay', name: 'Medbay', x: 17, y: 12, w: 7, h: 6, floor: '#3f5560', alt: '#394d57' },
    { id: 'lab', name: 'Lab', x: 49, y: 15, w: 11, h: 13, floor: '#46405a', alt: '#403a52' },
    { id: 'reactor', name: 'Reactor', x: 4, y: 33, w: 11, h: 9, floor: '#4d3434', alt: '#462f2f' },
    { id: 'engines', name: 'Engines', x: 50, y: 33, w: 11, h: 9, floor: '#47392d', alt: '#403428' },
    { id: 'cargo', name: 'Cargo', x: 24, y: 33, w: 17, h: 9, floor: '#3d3a33', alt: '#37352e' }
  ];
  var HALLS = [
    { x: 31, y: 10, w: 3, h: 5 }, { x: 16, y: 20, w: 10, h: 3 }, { x: 19, y: 18, w: 3, h: 2 }, { x: 39, y: 20, w: 10, h: 3 },
    { x: 31, y: 28, w: 3, h: 5 }, { x: 14, y: 5, w: 9, h: 3 }, { x: 42, y: 5, w: 9, h: 3 }, { x: 8, y: 11, w: 3, h: 4 },
    { x: 54, y: 11, w: 3, h: 4 }, { x: 8, y: 28, w: 3, h: 5 }, { x: 54, y: 28, w: 3, h: 5 }, { x: 15, y: 36, w: 9, h: 3 },
    { x: 41, y: 36, w: 9, h: 3 }
  ];
  // furniture you can't walk through (drawn by the client by kind)
  var PROPS = [
    { kind: 'table', x: 31, y: 20, w: 3, h: 3 },
    { kind: 'crate', x: 27, y: 36, w: 2, h: 2 }, { kind: 'crate', x: 36, y: 35, w: 2, h: 3 }, { kind: 'crate', x: 30, y: 39, w: 2, h: 1 },
    { kind: 'core', x: 8, y: 36, w: 3, h: 3 },
    { kind: 'planter', x: 7, y: 18, w: 2, h: 6 }, { kind: 'planter', x: 11, y: 19, w: 2, h: 4 },
    { kind: 'bench', x: 52, y: 20, w: 5, h: 1 }, { kind: 'bench', x: 52, y: 23, w: 5, h: 1 },
    { kind: 'bed', x: 22, y: 13, w: 1, h: 2 },
    { kind: 'engine', x: 55, y: 36, w: 3, h: 3 },
    { kind: 'scope', x: 31, y: 4, w: 3, h: 2 }
  ];
  // type: how the task is played; min: the least time it can take (the server checks it)
  var TASK_TYPES = {
    wires: { min: 1.5 }, hold: { min: 3.5 }, dial: { min: 1 }, sequence: { min: 2 }, download: { min: 6.5 },
    scan: { min: 6.5, visual: true }, slider: { min: 0.4 }, switches: { min: 0.8 }
  };
  var TASKS = [
    { id: 'wires-power', name: 'Fix wiring', room: 'power', x: 6.5, y: 2.6, type: 'wires' },
    { id: 'breakers', name: 'Reset breakers', room: 'power', x: 12.5, y: 9.4, type: 'switches' },
    { id: 'wires-gh', name: 'Fix wiring', room: 'greenhouse', x: 14.5, y: 15.6, type: 'wires' },
    { id: 'water', name: 'Water plants', room: 'greenhouse', x: 6.5, y: 26.4, type: 'hold' },
    { id: 'telescope', name: 'Align telescope', room: 'observatory', x: 27.5, y: 2.6, type: 'dial' },
    { id: 'course', name: 'Chart course', room: 'observatory', x: 39.5, y: 2.6, type: 'sequence' },
    { id: 'download', name: 'Download logs', room: 'comms', x: 56.5, y: 2.6, type: 'download' },
    { id: 'antenna', name: 'Tune antenna', room: 'comms', x: 59.5, y: 9.4, type: 'dial' },
    { id: 'samples', name: 'Run samples', room: 'lab', x: 50.5, y: 15.6, type: 'sequence' },
    { id: 'wires-lab', name: 'Fix wiring', room: 'lab', x: 58.5, y: 26.4, type: 'wires' },
    { id: 'scan', name: 'Body scan', room: 'medbay', x: 19.5, y: 13.5, type: 'scan' },
    { id: 'fuel', name: 'Refuel engines', room: 'engines', x: 58.5, y: 40.4, type: 'hold' },
    { id: 'calibrate', name: 'Calibrate core', room: 'reactor', x: 5.5, y: 33.6, type: 'dial' },
    { id: 'badge', name: 'Swipe badge', room: 'commons', x: 37.5, y: 15.6, type: 'slider' },
    { id: 'trash', name: 'Empty trash', room: 'commons', x: 27.5, y: 26.4, type: 'hold' },
    { id: 'manifest', name: 'Check manifest', room: 'cargo', x: 25.5, y: 40.4, type: 'sequence' }
  ];
  var BUTTON = { x: 32.5, y: 21.5, range: 3.4 };
  var PANELS = {
    lights: { x: 4.6, y: 6.5, room: 'power', name: 'Light switches' },
    A: { x: 4.6, y: 40.4, room: 'reactor', name: 'Reactor panel A' },
    B: { x: 14.4, y: 33.6, room: 'reactor', name: 'Reactor panel B' }
  };
  var VENTS = [
    { id: 'v1', x: 11.5, y: 3.5, g: 1 }, { id: 'v2', x: 13.5, y: 26.5, g: 1 }, { id: 'v3', x: 13.5, y: 40.5, g: 1 },
    { id: 'v4', x: 52.5, y: 9.5, g: 2 }, { id: 'v5', x: 50.5, y: 26.5, g: 2 }, { id: 'v6', x: 51.5, y: 40.5, g: 2 },
    { id: 'v7', x: 27.5, y: 16.5, g: 3 }, { id: 'v8', x: 39.5, y: 34.5, g: 3 }, { id: 'v9', x: 22.5, y: 16.5, g: 3 }, { id: 'v10', x: 24.5, y: 8.5, g: 3 }
  ];
  VENTS.forEach(function (v) { v.links = VENTS.filter(function (o) { return o.g === v.g && o !== v; }).map(function (o) { return o.id; }); });
  var VENT_BY = {}; VENTS.forEach(function (v) { VENT_BY[v.id] = v; });
  var TASK_BY = {}; TASKS.forEach(function (t) { TASK_BY[t.id] = t; });

  // 0 = space/wall, 1 = room floor, 2 = hall floor, 3 = furniture (blocks)
  var grid = new Uint8Array(W * H);
  function fill(r, v) { for (var y = r.y; y < r.y + r.h; y++) for (var x = r.x; x < r.x + r.w; x++) grid[y * W + x] = v; }
  ROOMS.forEach(function (r) { fill(r, 1); });
  HALLS.forEach(function (r) { fill(r, 2); });
  PROPS.forEach(function (r) { fill(r, 3); });
  function tile(x, y) { x = Math.floor(x); y = Math.floor(y); return x < 0 || y < 0 || x >= W || y >= H ? 0 : grid[y * W + x]; }
  function open(x, y) { var t = tile(x, y); return t === 1 || t === 2; }
  var R = 0.34;   // player radius
  function canStand(x, y, r) {
    r = r || R;
    for (var ty = Math.floor(y - r); ty <= Math.floor(y + r); ty++)
      for (var tx = Math.floor(x - r); tx <= Math.floor(x + r); tx++) {
        if (open(tx, ty)) continue;
        var cx = Math.max(tx, Math.min(x, tx + 1)), cy = Math.max(ty, Math.min(y, ty + 1));
        if ((x - cx) * (x - cx) + (y - cy) * (y - cy) < r * r) return false;
      }
    return true;
  }
  // move with sliding along walls; small steps so fast movement can't tunnel
  function move(p, dx, dy) {
    var n = Math.max(1, Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)) / 0.15)), sx = dx / n, sy = dy / n;
    for (var i = 0; i < n; i++) {
      if (canStand(p.x + sx, p.y)) p.x += sx;
      if (canStand(p.x, p.y + sy)) p.y += sy;
    }
  }
  // line of sight: walls and space block it, furniture doesn't (you can see over a table)
  function los(ax, ay, bx, by) {
    var dx = bx - ax, dy = by - ay, d = Math.sqrt(dx * dx + dy * dy), n = Math.ceil(d / 0.2);
    for (var i = 1; i < n; i++) { var t = tile(ax + dx * i / n, ay + dy * i / n); if (t === 0) return false; }
    return true;
  }
  // distance a ray from (x, y) at angle a travels before a wall, up to max
  function ray(x, y, a, max) {
    var cx = Math.cos(a), cy = Math.sin(a), d = 0;
    while (d < max) { d += 0.12; if (tile(x + cx * d, y + cy * d) === 0) return Math.max(0, d - 0.06); }
    return max;
  }
  function roomAt(x, y) {
    for (var i = 0; i < ROOMS.length; i++) { var r = ROOMS[i]; if (x >= r.x && x < r.x + r.w && y >= r.y && y < r.y + r.h) return r; }
    return null;
  }
  function roomName(x, y) { var r = roomAt(x, y); return r ? r.name : 'a hallway'; }
  // breadth-first path between tile centres (for bots)
  function path(sx, sy, tx, ty) {
    var s = Math.floor(sy) * W + Math.floor(sx), goal = Math.floor(ty) * W + Math.floor(tx);
    if (!open(tx, ty)) return null;
    var prev = new Int32Array(W * H).fill(-1), q = [s], qi = 0; prev[s] = s;
    while (qi < q.length) {
      var c = q[qi++]; if (c === goal) break;
      var x = c % W, y = (c - x) / W, nb = [[1, 0], [-1, 0], [0, 1], [0, -1]];
      for (var k = 0; k < 4; k++) {
        var nx = x + nb[k][0], ny = y + nb[k][1], ni = ny * W + nx;
        if (nx < 0 || ny < 0 || nx >= W || ny >= H || prev[ni] >= 0 || !open(nx, ny)) continue;
        prev[ni] = c; q.push(ni);
      }
    }
    if (prev[goal] < 0) return null;
    var out = [], c2 = goal;
    while (c2 !== s) { out.push({ x: c2 % W + 0.5, y: Math.floor(c2 / W) + 0.5 }); c2 = prev[c2]; }
    out.reverse();
    if (out.length) { out[out.length - 1] = { x: tx, y: ty }; }
    return out;
  }
  function spawnPoints(n) {
    var out = [];
    for (var i = 0; i < n; i++) { var a = -Math.PI / 2 + i * 2 * Math.PI / Math.max(n, 1); out.push({ x: BUTTON.x + Math.cos(a) * 2.9, y: BUTTON.y + Math.sin(a) * 2.9 }); }
    return out;
  }
  return { W: W, H: H, ROOMS: ROOMS, HALLS: HALLS, PROPS: PROPS, TASKS: TASKS, TASK_BY: TASK_BY, TASK_TYPES: TASK_TYPES, BUTTON: BUTTON,
    PANELS: PANELS, VENTS: VENTS, VENT_BY: VENT_BY, R: R, grid: grid, tile: tile, open: open, canStand: canStand, move: move, los: los,
    ray: ray, roomAt: roomAt, roomName: roomName, path: path, spawnPoints: spawnPoints };
});
