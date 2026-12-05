/*!
 * Settings — the Mist desktop's settings app: personalisation (theme, accent, wallpaper, lock screen,
 * transparency, size), taskbar, desktop icons, notifications, account, Mist's game & save settings, about.
 * Changes apply immediately and follow the account to any computer (guests keep them on this one).
 */
(function () {
  'use strict';
  window.MistSettings = function (o) {
    var el = o.el, shell = o.shell, toast = o.toast;
    var win = null, nav = null, pane = null, page = 'personal';
    var ACCENTS = ['#5b68f0', '#3d8bfd', '#0ea5e9', '#14b8a6', '#22c55e', '#84cc16', '#eab308', '#f97316', '#ef4444', '#ec4899', '#a855f7', '#94a3b8'];
    var SOLIDS = ['#0f172a', '#1b2838', '#1f2937', '#111827', '#3b0764', '#14532d', '#7c2d12', '#0c4a6e', '#831843', '#374151', '#000000', '#e5e7eb'];
    var PAGES = [['themes', '🪟', 'Themes'], ['personal', '🎨', 'Personalisation'], ['taskbar', '▭', 'Taskbar & Start'], ['desktop', '🖥', 'Desktop'], ['notifs', '🔔', 'Notifications'],
      ['account', '👤', 'Account'], ['games', '🎮', 'Games & saves'], ['about', 'ℹ', 'About']];

    function P() { return shell.prefs(); }
    function set(k, v) { shell.setPref(k, v); if (win) draw(); }

    function open(which) {
      if (typeof which === 'string') page = which;
      if (win && document.body.contains(win.el)) { win.show(); draw(); return win; }
      win = shell.openWindow({ app: 'settings', title: 'Settings', width: 920, height: 640, minW: 520, minH: 380, cls: 'win-settings',
        onClosed: function () { if (o.onGamesClosed) o.onGamesClosed(); win = null; } });
      var wrap = el('div', 'st'); nav = el('nav', 'st-nav'); pane = el('div', 'st-pane');
      wrap.appendChild(nav); wrap.appendChild(pane); win.body.appendChild(wrap);
      draw();
      return win;
    }
    shell.onPrefs(function () { /* redraw lazily when other places change prefs */ });

    function draw() {
      if (!win) return;
      nav.textContent = '';
      var who = el('div', 'st-who');
      var e = o.getEngine(), signed = e && e.signedIn();
      if (signed && o.avatar) who.appendChild(o.avatar(e.user, 44)); else who.appendChild(el('span', 'st-gav', '👤'));
      var wt = el('div'); wt.appendChild(el('b', null, signed ? e.user : 'Guest')); wt.appendChild(el('small', null, signed ? 'Panes account' : 'Not signed in')); who.appendChild(wt);
      nav.appendChild(who);
      PAGES.forEach(function (p) {
        var b = el('button', 'st-nb' + (p[0] === page ? ' on' : ''));
        b.appendChild(el('span', 'st-ni', p[1])); b.appendChild(el('span', null, p[2]));
        b.onclick = function () { page = p[0]; draw(); pane.scrollTop = 0; };
        nav.appendChild(b);
      });
      if (o.onGamesClosed && page !== 'games') o.onGamesClosed();
      pane.textContent = '';
      ({ themes: themes, personal: personal, taskbar: taskbar, desktop: desktop, notifs: notifs, account: account, games: games, about: about })[page]();
    }

    /* ---------------- building blocks ---------------- */
    function h(t, sub) { pane.appendChild(el('h1', null, t)); if (sub) pane.appendChild(el('p', 'st-sub', sub)); }
    function section(t) { var s = el('section', 'st-sec'); if (t) s.appendChild(el('h3', null, t)); pane.appendChild(s); return s; }
    function row(parent, title, sub, control) {
      var r = el('div', 'st-row'), t = el('div', 'st-rt');
      t.appendChild(el('b', null, title)); if (sub) t.appendChild(el('small', null, sub));
      r.appendChild(t); if (control) r.appendChild(control); parent.appendChild(r); return r;
    }
    function toggle(on, fn) {
      var b = el('button', 'st-tog' + (on ? ' on' : '')); b.setAttribute('role', 'switch'); b.setAttribute('aria-checked', on ? 'true' : 'false');
      b.appendChild(el('i')); b.appendChild(el('span', null, on ? 'On' : 'Off'));
      b.onclick = function () { fn(!on); };
      return b;
    }
    function seg(options, value, fn) {
      var s = el('div', 'st-seg');
      options.forEach(function (op) { var b = el('button', op[0] === value ? 'on' : '', op[1]); b.onclick = function () { fn(op[0]); }; s.appendChild(b); });
      return s;
    }
    function swatches(list, value, fn, cls) {
      var s = el('div', 'st-sw' + (cls ? ' ' + cls : ''));
      list.forEach(function (c) { var b = el('button', c.toLowerCase() === String(value).toLowerCase() ? 'on' : ''); b.style.background = c; b.title = c; b.onclick = function () { fn(c); }; s.appendChild(b); });
      return s;
    }
    function colorPick(value, fn) {
      var l = el('label', 'st-cp'); var i = el('input'); i.type = 'color'; i.value = /^#[0-9a-f]{6}$/i.test(value) ? value : '#3d8bfd';
      i.onchange = function () { fn(i.value); }; l.appendChild(i); l.appendChild(el('span', null, 'Custom…')); return l;
    }

    /* ---------------- Personalisation ---------------- */
    /* ---------------- Themes: look like another OS ---------------- */
    // [window, title bar, taskbar] colours for the little previews
    var PV = {
      panes: ['#1d2026', '#15171b', 'rgba(28,31,37,.85)'], win1: ['#fff', '#0000aa', '#fff'], win31: ['#fff', '#000080', '#c0c0c0'],
      win95: ['#c0c0c0', '#000080', '#c0c0c0'], win98: ['#c0c0c0', 'linear-gradient(90deg,#000080,#1084d0)', '#c0c0c0'], winme: ['#c0c0c0', 'linear-gradient(90deg,#0a246a,#1084d0)', '#c0c0c0'],
      win2k: ['#d4d0c8', 'linear-gradient(90deg,#0a246a,#a6caf0)', '#d4d0c8'], winxp: ['#ece9d8', 'linear-gradient(#0997ff,#0053ee 25%,#06f)', 'linear-gradient(#3168d5,#2663e0)'],
      winvista: ['#f0f0f0', 'rgba(24,36,48,.75)', 'rgba(0,0,0,.85)'], win7: ['#f0f0f0', 'rgba(160,198,232,.9)', 'rgba(20,45,70,.75)'], win8: ['#fff', '#8a2be2', 'rgba(16,16,16,.9)'],
      win10: ['#fff', '#fff', '#101010'], win11: ['#f3f3f3', '#e9ecf0', 'rgba(243,245,248,.88)'],
      mac9: ['#eee', 'repeating-linear-gradient(#ddd 0 1px,#999 1px 2px)', '#ddd'], macaqua: ['#ececec', 'repeating-linear-gradient(#f1f1f1 0 2px,#e2e2e2 2px 4px)', 'rgba(255,255,255,.6)'],
      macos: ['#1e1e1e', '#2c2c2e', 'rgba(60,60,64,.7)'], ubuntu: ['#2c2c2c', '#303030', 'rgba(30,30,30,.9)'], gnome: ['#242424', '#303030', 'rgba(48,48,48,.92)'], kde: ['#1b1e20', '#2a2e32', 'rgba(35,38,41,.95)']
    };
    function themes() {
      var cur = shell.theme();
      h('Themes', 'Make Panes look like another computer. A theme brings its own wallpaper and accent colour; you can change those afterwards in Personalisation.');
      ['Panes', 'Windows', 'Mac', 'Linux'].forEach(function (g) {
        var sec = section(g === 'Panes' ? null : g), grid = el('div', 'st-themes'); sec.appendChild(grid);
        shell.themes.filter(function (t) { return t.group === g; }).forEach(function (t) {
          var c = PV[t.id] || PV.panes, b = el('button', 'st-theme' + (t.id === cur.id ? ' on' : ''));
          var pv = el('i', 'st-tprev l-' + t.layout); pv.style.background = shell.wallCss({ type: 'preset', id: t.wall });
          var w = el('b', 'st-tw'); w.style.background = c[0]; var tb = el('u'); tb.style.background = c[1]; w.appendChild(tb); pv.appendChild(w);
          var bar = el('s', 'st-tbar'); bar.style.background = c[2]; pv.appendChild(bar);
          if (t.layout !== 'bar') { var top = el('em', 'st-ttop'); pv.appendChild(top); }
          b.appendChild(pv); b.appendChild(el('span', null, t.name + (t.id === 'panes' ? ' (default)' : '')));
          b.onclick = function () { shell.setTheme(t.id); draw(); toast(t.name + ' theme'); };
          grid.appendChild(b);
        });
      });
      var s2 = section('Notes');
      s2.appendChild(el('p', 'st-tip', 'Every theme keeps the same controls: drag windows by the title bar, resize from any edge, and use minimise, maximise, full screen and close (on the Mac themes those are the coloured buttons on the left). The older Windows and Mac themes have fixed colours, so light/dark mode doesn’t change them.'));
    }

    function personal() {
      var p = P();
      h('Personalisation', 'Wallpaper, colours and how the desktop looks. Changes save to your account.');
      var prev = el('div', 'st-prev'); prev.style.background = shell.wallCss(p.wallpaper);
      var mini = el('div', 'st-prev-bar'); mini.style.background = p.theme === 'light' ? 'rgba(243,245,248,.85)' : 'rgba(28,31,37,.8)'; prev.appendChild(mini);
      var mw = el('div', 'st-prev-win'); mw.style.background = p.theme === 'light' ? '#f7f8fa' : '#1d2026'; var mwb = el('i'); mwb.style.background = p.accent; mw.appendChild(mwb); prev.appendChild(mw);
      pane.appendChild(prev);

      var th = section('Theme');
      row(th, shell.theme().name, 'Look like Windows, Mac or Linux.', btn('Change theme', function () { page = 'themes'; draw(); }));

      var s1 = section('Colours');
      row(s1, 'Mode', 'Dark is easier on the eyes; light suits bright rooms.', seg([['dark', '🌙 Dark'], ['light', '☀️ Light']], p.theme, function (v) { set('theme', v); }));
      var acc = el('div', 'st-col'); acc.appendChild(swatches(ACCENTS, p.accent, function (c) { set('accent', c); }, 'round')); acc.appendChild(colorPick(p.accent, function (c) { set('accent', c); }));
      row(s1, 'Accent colour', 'Used for the Start button, highlights, buttons and the active window.', acc);
      row(s1, 'Transparency effects', 'Frosted-glass taskbar, Start menu and notifications.', toggle(p.transparency, function (v) { set('transparency', v); }));
      row(s1, 'Animations', 'Windows and menus fade and slide.', toggle(p.animations, function (v) { set('animations', v); }));
      row(s1, 'Rounded corners', null, toggle(p.corners !== 'square', function (v) { set('corners', v ? 'round' : 'square'); }));
      var sz = el('div', 'st-range'), rr = el('input'); rr.type = 'range'; rr.min = 80; rr.max = 130; rr.step = 5; rr.value = p.scale || 100;
      var rv = el('span', null, (p.scale || 100) + '%'); rr.oninput = function () { rv.textContent = rr.value + '%'; }; rr.onchange = function () { set('scale', +rr.value); };
      sz.appendChild(rr); sz.appendChild(rv);
      row(s1, 'Text and icon size', 'For the taskbar, Start, windows and these settings.', sz);

      var s2 = section('Wallpaper');
      var kind = p.wallpaper.type || 'preset';
      row(s2, 'Background', null, seg([['preset', 'Picture'], ['color', 'Solid colour'], ['gradient', 'Gradient'], ['image', 'Your photo']], kind, function (v) {
        if (v === 'preset') set('wallpaper', { type: 'preset', id: 'mist' });
        else if (v === 'color') set('wallpaper', { type: 'color', color: '#1b2838' });
        else if (v === 'gradient') set('wallpaper', { type: 'gradient', a: '#1d4ed8', b: '#9333ea', angle: 135 });
        else { var w = p.wallpaper; set('wallpaper', { type: 'image', data: w.type === 'image' ? w.data : '', url: w.type === 'image' ? w.url : '', fit: 'fill' }); }
      }));
      if (kind === 'preset') {
        var g = el('div', 'st-walls');
        Object.keys(shell.walls).forEach(function (id) {
          var b = el('button', 'st-wall' + (p.wallpaper.id === id ? ' on' : '')); var th = el('i'); th.style.background = shell.wallCss({ type: 'preset', id: id }); b.appendChild(th);
          b.appendChild(el('span', null, shell.walls[id].name)); b.onclick = function () { set('wallpaper', { type: 'preset', id: id }); }; g.appendChild(b);
        });
        s2.appendChild(g);
      } else if (kind === 'color') {
        var cc = el('div', 'st-col'); cc.appendChild(swatches(SOLIDS, p.wallpaper.color, function (c) { set('wallpaper', { type: 'color', color: c }); })); cc.appendChild(colorPick(p.wallpaper.color, function (c) { set('wallpaper', { type: 'color', color: c }); }));
        row(s2, 'Colour', null, cc);
      } else if (kind === 'gradient') {
        var w = p.wallpaper;
        row(s2, 'From', null, colorPick(w.a, function (c) { set('wallpaper', Object.assign({}, w, { a: c })); }));
        row(s2, 'To', null, colorPick(w.b, function (c) { set('wallpaper', Object.assign({}, w, { b: c })); }));
        var ang = el('div', 'st-range'), ar = el('input'); ar.type = 'range'; ar.min = 0; ar.max = 360; ar.step = 15; ar.value = w.angle || 135;
        var av = el('span', null, (w.angle || 135) + '°'); ar.oninput = function () { av.textContent = ar.value + '°'; }; ar.onchange = function () { set('wallpaper', Object.assign({}, w, { angle: +ar.value })); };
        ang.appendChild(ar); ang.appendChild(av); row(s2, 'Angle', null, ang);
      } else {
        var wi = p.wallpaper;
        var up = el('button', 'st-btn acc', 'Choose a photo…');
        var file = el('input'); file.type = 'file'; file.accept = 'image/*'; file.hidden = true;
        file.onchange = function () { var f = file.files[0]; file.value = ''; if (f) shrink(f).then(function (data) { set('wallpaper', { type: 'image', data: data, fit: wi.fit || 'fill' }); toast('Wallpaper set'); }, function (e) { toast(e.message); }); };
        up.onclick = function () { file.click(); };
        var uc = el('div', 'st-col'); uc.appendChild(up); uc.appendChild(file);
        row(s2, 'Photo from this computer', 'Shrunk to fit your screen so it syncs to your account.', uc);
        var url = el('input', 'st-in'); url.placeholder = 'https://… (link to an image)'; url.value = wi.url || ''; url.spellcheck = false;
        url.onchange = function () { var v = url.value.trim(); if (v && !/^https:\/\//i.test(v)) { toast('Use an https:// link'); return; } set('wallpaper', { type: 'image', url: v, data: '', fit: wi.fit || 'fill' }); };
        row(s2, 'Or a link to an image', null, url);
        var fit = el('select', 'st-sel'); [['fill', 'Fill'], ['fit', 'Fit'], ['stretch', 'Stretch'], ['center', 'Centre'], ['tile', 'Tile']].forEach(function (f) { var op = el('option', null, f[1]); op.value = f[0]; if ((wi.fit || 'fill') === f[0]) op.selected = true; fit.appendChild(op); });
        fit.onchange = function () { set('wallpaper', Object.assign({}, wi, { fit: fit.value })); };
        row(s2, 'Fit', null, fit);
      }

      var s3 = section('Lock screen');
      var lw = p.lockWallpaper === 'same' || !p.lockWallpaper ? 'same' : p.lockWallpaper.id;
      var lsel = el('select', 'st-sel'); var o1 = el('option', null, 'Same as the desktop'); o1.value = 'same'; lsel.appendChild(o1);
      Object.keys(shell.walls).forEach(function (id) { var op = el('option', null, shell.walls[id].name); op.value = id; if (lw === id) op.selected = true; lsel.appendChild(op); });
      lsel.onchange = function () { set('lockWallpaper', lsel.value === 'same' ? 'same' : { type: 'preset', id: lsel.value }); };
      row(s3, 'Lock screen picture', 'Shown when Panes starts and when you lock it.', lsel);
      row(s3, '24-hour clock', null, toggle(p.clock24, function (v) { set('clock24', v); }));
    }
    // Make a photo small enough to store and sync (max 1920×1080, JPEG)
    function shrink(file) {
      return new Promise(function (res, rej) {
        if (!/^image\//.test(file.type)) return rej(new Error('That isn’t a picture.'));
        var img = new Image(), u = URL.createObjectURL(file);
        img.onload = function () {
          var s = Math.min(1, 1920 / img.naturalWidth, 1080 / img.naturalHeight), c = document.createElement('canvas');
          c.width = Math.round(img.naturalWidth * s); c.height = Math.round(img.naturalHeight * s);
          c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
          URL.revokeObjectURL(u);
          var q = 0.85, d = c.toDataURL('image/jpeg', q);
          while (d.length > 900000 && q > 0.4) { q -= 0.1; d = c.toDataURL('image/jpeg', q); }
          res(d);
        };
        img.onerror = function () { URL.revokeObjectURL(u); rej(new Error('Couldn’t open that picture.')); };
        img.src = u;
      });
    }

    /* ---------------- Taskbar ---------------- */
    function taskbar() {
      var p = P();
      h('Taskbar & Start');
      var s = section('Taskbar');
      row(s, 'Position', null, seg([['bottom', 'Bottom'], ['top', 'Top']], p.taskbarPos, function (v) { set('taskbarPos', v); }));
      row(s, 'Alignment', 'Where the Start button and app icons sit.', seg([['center', 'Centre'], ['left', 'Left']], p.taskbarAlign, function (v) { set('taskbarAlign', v); }));
      row(s, 'Hide the taskbar automatically', 'It slides back when you point at the edge of the screen.', toggle(p.autoHide, function (v) { set('autoHide', v); }));
      var s2 = section('Clock');
      row(s2, '24-hour clock', null, toggle(p.clock24, function (v) { set('clock24', v); }));
      row(s2, 'Show seconds', null, toggle(p.clockSeconds, function (v) { set('clockSeconds', v); }));
      row(s2, 'Show the date', null, toggle(p.showDate, function (v) { set('showDate', v); }));
      var s3 = section('Pinned apps');
      ['mist', 'concord', 'gleam', 'settings'].forEach(function (id) {
        var pinned = (p.pinned || []).indexOf(id) >= 0;
        var r = row(s3, ({ mist: 'Mist', concord: 'Concord', gleam: 'Gleam', settings: 'Settings' })[id], null, toggle(pinned, function (v) {
          var list = (p.pinned || []).filter(function (x) { return x !== id; }); if (v) list.push(id); set('pinned', list); shell.refreshDesktop();
        }));
        r.insertBefore(shell.appIcon(id, 28), r.firstChild);
      });
    }

    /* ---------------- Desktop ---------------- */
    function desktop() {
      var p = P();
      h('Desktop');
      var s = section('Icons');
      row(s, 'Icon size', null, seg([['small', 'Small'], ['medium', 'Medium'], ['large', 'Large']], p.iconSize, function (v) { set('iconSize', v); shell.refreshDesktop(); }));
      row(s, 'Game shortcuts', 'Put every game you’ve installed in Mist on the desktop.', toggle(p.gameIcons, function (v) { set('gameIcons', v); shell.refreshDesktop(); }));
      row(s, 'Show names under icons', null, toggle(p.iconLabels, function (v) { set('iconLabels', v); }));
      row(s, 'Arrange icons', 'Put every icon back in a tidy column.', btn('Arrange', function () { shell.setPref('iconPos', {}, true); shell.refreshDesktop(); toast('Icons arranged'); }));
      var s2 = section('Windows');
      row(s2, 'Open Mist when you sign in', null, toggle(p.openMist !== false, function (v) { set('openMist', v); }));
      row(s2, 'Forget window sizes', 'Apps open at their normal size and place next time.', btn('Reset', function () { shell.setPref('windows', {}, true); toast('Window sizes reset'); }));
      var s3 = section('Tips');
      ['Drag a window by its title bar. Drag it to the top of the screen to maximise it, or to the left or right edge to fill half the screen.',
       'Double-click a title bar to maximise or restore it. The ⛶ button makes a window fill your whole screen (Esc to leave).',
       'Drag desktop icons anywhere; right-click the desktop to tidy them.'].forEach(function (t) { s3.appendChild(el('p', 'st-tip', t)); });
    }
    function btn(t, fn, cls) { var b = el('button', 'st-btn' + (cls ? ' ' + cls : ''), t); b.onclick = fn; return b; }

    /* ---------------- Notifications ---------------- */
    function notifs() {
      var p = P();
      h('Notifications');
      var s = section();
      row(s, 'Do not disturb', 'Notifications still collect in the clock panel, but don’t pop up.', toggle(p.dnd, function (v) { set('dnd', v); }));
      row(s, 'Play a sound', null, toggle(p.notifSound, function (v) { set('notifSound', v); }));
      row(s, 'Concord messages', 'Which Concord messages pop up when Concord isn’t in front.', seg([['all', 'All'], ['mentions', 'DMs & mentions'], ['off', 'None']], p.concordNotif || 'mentions', function (v) { set('concordNotif', v); }));
      emailSection();
    }

    /* Email notifications (opt-in): an address confirmed by email, then which things to hear about while offline */
    var mailState = null;
    function emailSection() {
      var e = o.getEngine(), s = section('Email notifications');
      if (!e || !e.signedIn()) { row(s, 'Get emails when you’re away', 'Sign in to turn on email notifications.', null); return; }
      var body = el('div'); s.appendChild(body);
      function api(json) { return json ? e.api('POST', '/api/email', { json: json }) : e.api('GET', '/api/email'); }
      function paint(d) {
        mailState = d; body.textContent = '';
        if (!d.configured && !d.addr) { row(body, 'Get emails when you’re away', 'Email isn’t set up on this Panes server yet.', null); return; }
        if (!d.addr) {
          var inp = el('input', 'st-in'); inp.type = 'email'; inp.placeholder = 'you@example.com'; inp.autocomplete = 'email';
          var go = btn('Turn on', function () {
            var v = inp.value.trim(); if (!v) { inp.focus(); return; }
            go.disabled = true; go.textContent = 'Sending…';
            api({ addr: v }).then(function (r) { paint(r); toast('Check ' + r.addr + ' for a confirmation email.'); }, function (err) { go.disabled = false; go.textContent = 'Turn on'; toast(err.message); });
          }, 'acc');
          inp.onkeydown = function (ev) { if (ev.key === 'Enter') go.onclick(); };
          var wrap = el('div', 'st-mailin'); wrap.appendChild(inp); wrap.appendChild(go);
          row(body, 'Get emails when you’re away', 'Direct messages, friend requests, Concord mentions and announcements, sent at most every 15 minutes. Off unless you turn it on.', wrap);
          return;
        }
        var acts = el('div', 'st-mailin');
        if (!d.verified) acts.appendChild(btn('Resend', function () { api({ addr: d.addr, resend: true }).then(function (r) { paint(r); toast('Sent another confirmation email.'); }, function (err) { toast(err.message); }); }));
        acts.appendChild(btn('Change', function () { var v = prompt('New email address', d.addr); if (v && v.trim() && v.trim().toLowerCase() !== d.addr) api({ addr: v.trim() }).then(function (r) { paint(r); toast('Check ' + r.addr + ' for a confirmation email.'); }, function (err) { toast(err.message); }); }));
        acts.appendChild(btn('Turn off', function () { if (confirm('Stop all Panes emails and remove ' + d.addr + '?')) api({ addr: '' }).then(paint, function (err) { toast(err.message); }); }, 'danger'));
        row(body, d.addr, d.verified ? 'Confirmed. Emails only come while you’re offline, and each one has an unsubscribe link.' : '⚠ Not confirmed yet. Open the link in the email we sent to start getting notifications.', acts);
        Object.keys(d.kinds).forEach(function (k) {
          var r = row(body, d.kinds[k], null, toggle(d.want[k], function (v) { var w = {}; w[k] = v; api({ want: w }).then(paint, function (err) { toast(err.message); }); }));
          if (!d.verified) r.classList.add('st-dim');
        });
      }
      if (mailState) paint(mailState);
      api().then(paint, function (err) { body.textContent = ''; row(body, 'Email notifications', err.message, null); });
    }

    /* ---------------- Account ---------------- */
    function account() {
      var e = o.getEngine(), signed = e && e.signedIn();
      h('Account');
      var card = el('div', 'st-acct');
      if (signed && o.avatar) card.appendChild(o.avatar(e.user, 72)); else card.appendChild(el('span', 'st-gav big', '👤'));
      var t = el('div'); t.appendChild(el('b', null, signed ? e.user : 'Guest'));
      t.appendChild(el('small', null, signed ? 'Your games, saves, friends and settings follow this account.' : 'Sign in to sync saves, use Concord and Gleam, and keep these settings everywhere.'));
      card.appendChild(t); pane.appendChild(card);
      var s = section();
      if (!signed) {
        row(s, 'Sign in', null, btn('Sign in', function () { shell.switchUser('login'); }, 'acc'));
        row(s, 'Create a free account', null, btn('Create account', function () { shell.switchUser('register'); }));
        return;
      }
      row(s, 'Profile', 'Avatar, colour, bio and favourite game.', btn('Edit profile', function () { if (o.editProfile) o.editProfile(); }));
      row(s, 'Mist Supporter', '$5/month: Mist PC, gold outline, extra avatars and more.', btn('💛 Support Panes', function () { if (o.openSupport) o.openSupport(); }));
      row(s, 'Password', null, btn('Change password', function () { if (o.changePassword) o.changePassword(); }));
      row(s, 'Cloud saves', 'Back up this computer’s game saves now.', btn('Sync now', function () { if (o.syncNow) o.syncNow(); }));
      var adminRow = row(s, 'Admin dashboard', 'Announcements, players, bans.', btn('Open', function () { if (o.openAdmin) o.openAdmin(); }));
      adminRow.style.display = 'none';
      e.api('GET', '/api/me').then(function (d) { if (d && d.admin) adminRow.style.display = ''; }, function () {});
      var s2 = section();
      row(s2, 'Lock', 'Go back to the sign-in screen without signing out.', btn('Lock', function () { shell.lock(); }));
      row(s2, 'Sign out', 'Games and saves on this computer stay here.', btn('Sign out', function () { shell.signOut(); }, 'danger'));
    }

    /* ---------------- Games & saves (Mist's own settings) ---------------- */
    function games() {
      h('Games & saves', 'How Mist runs games and where your saves go.');
      if (o.gamesPanel) { var host = el('div', 'st-games'); pane.appendChild(host); o.gamesPanel(host); }
    }

    /* ---------------- About ---------------- */
    function about() {
      h('About');
      var card = el('div', 'st-acct'); card.appendChild(shell.appIcon('panes', 64));
      var t = el('div'); t.appendChild(el('b', null, 'Panes')); t.appendChild(el('small', null, 'A desktop for your games, friends and the web. Runs in a browser tab.')); card.appendChild(t);
      pane.appendChild(card);
      var s = section();
      var e = o.getEngine();
      row(s, 'Panes server', e ? e.server : 'Not set', null);
      row(s, 'Version', o.version || '', null);
      row(s, 'Apps', 'Mist (games), Concord (chat), Gleam (web), Settings', null);
      var s2 = section('Reset');
      row(s2, 'Reset personalisation', 'Wallpaper, colours, taskbar and icons go back to normal.', btn('Reset', function () {
        if (!confirm('Reset wallpaper, colours, taskbar and icon settings?')) return;
        var d = shell.defaults; Object.keys(d).forEach(function (k) { shell.setPref(k, JSON.parse(JSON.stringify(d[k])), true); }); shell.setPref('_reset', Date.now()); shell.refreshDesktop(); draw();
      }, 'danger'));
    }

    return { open: open, isOpen: function () { return !!win; }, redraw: function () { if (win) draw(); } };
  };
})();
