/* Chess rules for Panes Chess, shared by the app (window.PanesChessRules) and the Panes server (require), so the
 * server checks every move with the same rules the board shows.
 *
 * Squares are 0..63 with a1 = 0, h1 = 7, a8 = 56. A position is { b: [64 pieces], turn: 'w'|'b', castle: 'KQkq',
 * ep: en passant target square or -1, half: halfmove clock, full: move number }. Pieces are 'PNBRQK' for white and
 * 'pnbrqk' for black, '' for empty. Moves are { from, to, promo } and travel as UCI text ("e2e4", "e7e8q"). */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) module.exports = factory();
  else root.PanesChessRules = factory();
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  var START = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1';
  var FILES = 'abcdefgh';
  var N_OFF = [[1, 2], [2, 1], [2, -1], [1, -2], [-1, -2], [-2, -1], [-2, 1], [-1, 2]];
  var K_OFF = [[1, 0], [1, 1], [0, 1], [-1, 1], [-1, 0], [-1, -1], [0, -1], [1, -1]];
  var DIAG = [[1, 1], [1, -1], [-1, 1], [-1, -1]], ORTH = [[1, 0], [-1, 0], [0, 1], [0, -1]];

  function file(sq) { return sq & 7; }
  function rank(sq) { return sq >> 3; }
  function at(f, r) { return f < 0 || f > 7 || r < 0 || r > 7 ? -1 : r * 8 + f; }
  function color(p) { return !p ? '' : p === p.toUpperCase() ? 'w' : 'b'; }
  function sqName(sq) { return FILES[file(sq)] + (rank(sq) + 1); }
  function sqIndex(n) { return typeof n === 'string' && /^[a-h][1-8]$/.test(n) ? (n.charCodeAt(1) - 49) * 8 + (n.charCodeAt(0) - 97) : -1; }

  function fromFEN(fen) {
    var parts = String(fen || START).trim().split(/\s+/), b = new Array(64).fill(''), rows = parts[0].split('/');
    if (rows.length !== 8) throw new Error('Bad FEN');
    for (var r = 0; r < 8; r++) {
      var f = 0;
      for (var i = 0; i < rows[r].length; i++) {
        var c = rows[r][i];
        if (/[1-8]/.test(c)) f += +c;
        else if (/[pnbrqkPNBRQK]/.test(c)) b[at(f++, 7 - r)] = c;
        else throw new Error('Bad FEN');
      }
      if (f !== 8) throw new Error('Bad FEN');
    }
    return { b: b, turn: parts[1] === 'b' ? 'b' : 'w', castle: parts[2] && parts[2] !== '-' ? parts[2] : '',
      ep: parts[3] && parts[3] !== '-' ? sqIndex(parts[3]) : -1, half: +(parts[4] || 0), full: +(parts[5] || 1) };
  }
  function toFEN(s) {
    var out = [];
    for (var r = 7; r >= 0; r--) {
      var row = '', empty = 0;
      for (var f = 0; f < 8; f++) {
        var p = s.b[at(f, r)];
        if (!p) { empty++; continue; }
        if (empty) { row += empty; empty = 0; }
        row += p;
      }
      out.push(row + (empty || ''));
    }
    return out.join('/') + ' ' + s.turn + ' ' + (s.castle || '-') + ' ' + (s.ep >= 0 ? sqName(s.ep) : '-') + ' ' + s.half + ' ' + s.full;
  }
  // repetition key: placement, side, castling and a real en passant chance only
  function key(s) {
    var ep = '-';
    if (s.ep >= 0) {
      var pawn = s.turn === 'w' ? 'P' : 'p', dr = s.turn === 'w' ? -1 : 1, f = file(s.ep), r = rank(s.ep) + dr;
      if (s.b[at(f - 1, r)] === pawn || s.b[at(f + 1, r)] === pawn) ep = sqName(s.ep);
    }
    return toFEN(s).split(' ').slice(0, 3).join(' ') + ' ' + ep;
  }

  function attacked(s, sq, by) {   // is sq attacked by side `by`?
    var f = file(sq), r = rank(sq), i, t, p;
    var pawn = by === 'w' ? 'P' : 'p', dr = by === 'w' ? -1 : 1;
    if (s.b[at(f - 1, r + dr)] === pawn || s.b[at(f + 1, r + dr)] === pawn) return true;
    for (i = 0; i < 8; i++) {
      t = at(f + N_OFF[i][0], r + N_OFF[i][1]); if (t >= 0 && s.b[t] === (by === 'w' ? 'N' : 'n')) return true;
      t = at(f + K_OFF[i][0], r + K_OFF[i][1]); if (t >= 0 && s.b[t] === (by === 'w' ? 'K' : 'k')) return true;
    }
    function ray(dirs, a, bb) {
      for (var d = 0; d < 4; d++) {
        var x = f + dirs[d][0], y = r + dirs[d][1];
        while (x >= 0 && x < 8 && y >= 0 && y < 8) {
          p = s.b[y * 8 + x];
          if (p) { if (color(p) === by && (p.toUpperCase() === a || p.toUpperCase() === bb)) return true; break; }
          x += dirs[d][0]; y += dirs[d][1];
        }
      }
      return false;
    }
    return ray(DIAG, 'B', 'Q') || ray(ORTH, 'R', 'Q');
  }
  function kingSq(s, c) { var k = c === 'w' ? 'K' : 'k'; for (var i = 0; i < 64; i++) if (s.b[i] === k) return i; return -1; }
  function inCheck(s, c) { var k = kingSq(s, c || s.turn); return k >= 0 && attacked(s, k, (c || s.turn) === 'w' ? 'b' : 'w'); }

  function pseudo(s) {
    var out = [], me = s.turn, them = me === 'w' ? 'b' : 'w', b = s.b;
    function add(from, to) {
      var p = b[from];
      if ((p === 'P' && rank(to) === 7) || (p === 'p' && rank(to) === 0)) ['q', 'r', 'b', 'n'].forEach(function (q) { out.push({ from: from, to: to, promo: q }); });
      else out.push({ from: from, to: to });
    }
    for (var sq = 0; sq < 64; sq++) {
      var p = b[sq]; if (!p || color(p) !== me) continue;
      var f = file(sq), r = rank(sq), t, i, u = p.toUpperCase();
      if (u === 'P') {
        var dr = me === 'w' ? 1 : -1, home = me === 'w' ? 1 : 6;
        t = at(f, r + dr);
        if (t >= 0 && !b[t]) { add(sq, t); var t2 = at(f, r + 2 * dr); if (r === home && !b[t2]) out.push({ from: sq, to: t2 }); }
        [-1, 1].forEach(function (df) {
          var c = at(f + df, r + dr);
          if (c < 0) return;
          if (b[c] && color(b[c]) === them) add(sq, c);
          else if (c === s.ep) out.push({ from: sq, to: c, ep: true });
        });
      } else if (u === 'N' || u === 'K') {
        var offs = u === 'N' ? N_OFF : K_OFF;
        for (i = 0; i < 8; i++) { t = at(f + offs[i][0], r + offs[i][1]); if (t >= 0 && color(b[t]) !== me) out.push({ from: sq, to: t }); }
        if (u === 'K') {   // castling: king and rook unmoved (rights), squares between empty, king not passing through check
          var rr = me === 'w' ? 0 : 7, kh = at(4, rr);
          if (sq === kh && !attacked(s, kh, them)) {
            if (s.castle.indexOf(me === 'w' ? 'K' : 'k') >= 0 && !b[at(5, rr)] && !b[at(6, rr)] && b[at(7, rr)] === (me === 'w' ? 'R' : 'r')
              && !attacked(s, at(5, rr), them) && !attacked(s, at(6, rr), them)) out.push({ from: sq, to: at(6, rr), castle: 'k' });
            if (s.castle.indexOf(me === 'w' ? 'Q' : 'q') >= 0 && !b[at(3, rr)] && !b[at(2, rr)] && !b[at(1, rr)] && b[at(0, rr)] === (me === 'w' ? 'R' : 'r')
              && !attacked(s, at(3, rr), them) && !attacked(s, at(2, rr), them)) out.push({ from: sq, to: at(2, rr), castle: 'q' });
          }
        }
      } else {
        var dirs = u === 'B' ? DIAG : u === 'R' ? ORTH : DIAG.concat(ORTH);
        for (i = 0; i < dirs.length; i++) {
          var x = f + dirs[i][0], y = r + dirs[i][1];
          while (x >= 0 && x < 8 && y >= 0 && y < 8) {
            t = y * 8 + x;
            if (!b[t]) out.push({ from: sq, to: t });
            else { if (color(b[t]) === them) out.push({ from: sq, to: t }); break; }
            x += dirs[i][0]; y += dirs[i][1];
          }
        }
      }
    }
    return out;
  }

  function play(s, m) {   // a new position after move m (assumed legal)
    var b = s.b.slice(), p = b[m.from], me = s.turn, cap = b[m.to], u = p.toUpperCase();
    b[m.to] = m.promo ? (me === 'w' ? m.promo.toUpperCase() : m.promo.toLowerCase()) : p; b[m.from] = '';
    if (u === 'P' && m.to === s.ep && !cap) { b[m.to + (me === 'w' ? -8 : 8)] = ''; cap = me === 'w' ? 'p' : 'P'; }
    if (u === 'K' && Math.abs(m.to - m.from) === 2) {   // move the rook too
      var rr = rank(m.from);
      if (m.to > m.from) { b[at(5, rr)] = b[at(7, rr)]; b[at(7, rr)] = ''; } else { b[at(3, rr)] = b[at(0, rr)]; b[at(0, rr)] = ''; }
    }
    var castle = s.castle;
    if (castle) {
      if (p === 'K') castle = castle.replace(/[KQ]/g, ''); if (p === 'k') castle = castle.replace(/[kq]/g, '');
      [[0, 'Q'], [7, 'K'], [56, 'q'], [63, 'k']].forEach(function (c) { if (m.from === c[0] || m.to === c[0]) castle = castle.replace(c[1], ''); });
    }
    var ep = u === 'P' && Math.abs(m.to - m.from) === 16 ? (m.from + m.to) / 2 : -1;
    return { b: b, turn: me === 'w' ? 'b' : 'w', castle: castle, ep: ep, half: u === 'P' || cap ? 0 : s.half + 1, full: s.full + (me === 'b' ? 1 : 0), captured: cap || '' };
  }

  function legal(s) {
    var me = s.turn;
    return pseudo(s).filter(function (m) { return !inCheck(play(s, m), me); });
  }

  function uci(m) { return sqName(m.from) + sqName(m.to) + (m.promo || ''); }
  function findMove(s, text, list) {   // a legal move from UCI text, or null
    var t = String(text || '').toLowerCase(), from = sqIndex(t.slice(0, 2)), to = sqIndex(t.slice(2, 4)), promo = t[4] || '';
    var ms = list || legal(s);
    for (var i = 0; i < ms.length; i++) if (ms[i].from === from && ms[i].to === to && (ms[i].promo || '') === promo) return ms[i];
    return null;
  }

  function san(s, m, list) {   // standard algebraic notation, with + or #
    var p = s.b[m.from], u = p.toUpperCase(), out;
    if (u === 'K' && Math.abs(m.to - m.from) === 2) out = m.to > m.from ? 'O-O' : 'O-O-O';
    else {
      var cap = !!s.b[m.to] || (u === 'P' && m.to === s.ep);
      if (u === 'P') out = (cap ? FILES[file(m.from)] + 'x' : '') + sqName(m.to) + (m.promo ? '=' + m.promo.toUpperCase() : '');
      else {
        var others = (list || legal(s)).filter(function (o) { return o.to === m.to && o.from !== m.from && s.b[o.from] === p; });
        var dis = '';
        if (others.length) {
          var sameFile = others.some(function (o) { return file(o.from) === file(m.from); }), sameRank = others.some(function (o) { return rank(o.from) === rank(m.from); });
          dis = !sameFile ? FILES[file(m.from)] : !sameRank ? String(rank(m.from) + 1) : sqName(m.from);
        }
        out = u + dis + (cap ? 'x' : '') + sqName(m.to);
      }
    }
    var n = play(s, m);
    if (inCheck(n, n.turn)) out += legal(n).length ? '+' : '#';
    return out;
  }

  function insufficient(s) {
    var minors = [], other = false;
    for (var i = 0; i < 64; i++) {
      var p = s.b[i]; if (!p || p === 'K' || p === 'k') continue;
      var u = p.toUpperCase();
      if (u === 'B' || u === 'N') minors.push({ u: u, c: color(p), sq: (file(i) + rank(i)) % 2 }); else other = true;
    }
    if (other) return false;
    if (minors.length <= 1) return true;
    // only bishops, all on the same colour of square
    return minors.every(function (m) { return m.u === 'B' && m.sq === minors[0].sq; });
  }

  /* A game: a start position plus moves, with the draw rules that need history. */
  function Game(fen) {
    this.start = fen || START;
    this.s = fromFEN(this.start);
    this.moves = []; this.sans = []; this.counts = {};
    this.counts[key(this.s)] = 1;
  }
  Game.prototype.legal = function () { return legal(this.s); };
  Game.prototype.move = function (text) {   // play a move given as UCI; returns its SAN, or null if illegal
    var list = legal(this.s), m = findMove(this.s, text, list);
    if (!m) return null;
    var sn = san(this.s, m, list);
    this.s = play(this.s, m);
    this.moves.push(uci(m)); this.sans.push(sn);
    var k = key(this.s); this.counts[k] = (this.counts[k] || 0) + 1;
    return sn;
  };
  Game.prototype.status = function () {   // null while the game goes on
    var s = this.s, any = legal(s).length > 0;
    if (!any) return inCheck(s, s.turn) ? { result: s.turn === 'w' ? '0-1' : '1-0', reason: 'checkmate' } : { result: '1/2-1/2', reason: 'stalemate' };
    if (insufficient(s)) return { result: '1/2-1/2', reason: 'material' };
    if (this.counts[key(s)] >= 3) return { result: '1/2-1/2', reason: 'repetition' };
    if (s.half >= 100) return { result: '1/2-1/2', reason: 'fifty' };
    return null;
  };
  Game.replay = function (moves, fen) {   // rebuild a game from its move list; null if any move is illegal
    var g = new Game(fen);
    for (var i = 0; i < (moves || []).length; i++) if (g.move(moves[i]) === null) return null;
    return g;
  };

  function perft(s, depth) {
    if (depth === 0) return 1;
    var ms = legal(s), n = 0;
    if (depth === 1) return ms.length;
    for (var i = 0; i < ms.length; i++) n += perft(play(s, ms[i]), depth - 1);
    return n;
  }

  return { START: START, fromFEN: fromFEN, toFEN: toFEN, legal: legal, play: play, inCheck: inCheck, attacked: attacked,
    san: san, uci: uci, findMove: findMove, insufficient: insufficient, key: key, Game: Game, perft: perft,
    sqName: sqName, sqIndex: sqIndex, color: color };
});
