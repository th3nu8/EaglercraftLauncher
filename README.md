# Panes

<img src="images/apps/panes.png" width="96" alt="Panes logo">

A Windows-style desktop that opens in an `about:blank` window from a single bookmarklet: sign-in
screen, windows, taskbar and Start menu, with four apps: **Mist** (the game store and library),
**Concord** (chat), **Gleam** (web browser) and **Settings**. Everything is served from this GitHub
repo (the repo keeps its old name, EaglercraftLauncher, so existing bookmarks keep working).
The bookmark page is `/getpanes` on the server (the old `/getmist` still works).
The server hosts Panes itself at `/panesrepo/`: it keeps a copy of this repo (a bare git clone in
`DATA_DIR/panesrepo.git`, fetched from GitHub every minute) and serves its files, pinned to one commit per
session (`/panesrepo/@head`, `/panesrepo/<commit>/<path>`). The bookmark loads only from there, so GitHub can be
blocked. It opens the `/panes/` page on the server instead if the site blocks outside downloads (strict
Content-Security-Policy). The `/getpanes` page fills in its own domain, so a bookmark made there loads from it. The server needs `git` installed; without it,
`/panesrepo/` passes files through from GitHub. Games whose file is a `mirror` URL in versions.json also download
through the server (`/panesrepo/mirror?u=…`, limited to the mirror URLs listed there), so they work where GitHub is blocked. The default server address in the bookmark is `infoforscholars.com`.

```
eaglercraft-launcher/
├── loader.js          ← the bookmarklet loads this; set your repo here
├── versions.json      ← the list of versions the launcher shows
├── bookmarklet.txt    ← the one-line bookmark
├── launcher/
│   ├── index.html     ← launcher layout
│   ├── style.css      ← launcher look
│   ├── shell.js/.css  ← the Mist desktop (sign-in screen, windows, taskbar, Start)
│   ├── concord.js     ← Concord (chat app)
│   ├── gleam.js       ← Gleam (web browser app)
│   ├── settingsapp.js ← Settings app
│   ├── sync.js        ← cloud saves (world snapshot + sync)
│   └── app.js         ← launcher logic (download, cache, launch, accounts)
├── versions/          ← put your Eaglercraft .html builds here
├── ipad/              ← Panes for iPad (Swift Playgrounds app) with mouse lock for games
└── server/            ← cloud save server (runs on your own machine, NOT GitHub)
    ├── server.js
    ├── package.json
    └── eaglercraft-saves.service
```

## Install page

The save server also serves this page at https://mistserver.space/getmist (its front page,
https://mistserver.space/, is Grant Canyon from `sites/grantcanyon/`). Copy `docs/` into the server's
`public/` folder and `sites/grantcanyon/` into `public/grantcanyon/`, or just run
`sh server/grantcanyon-setup.sh` on the server, which does both and restarts it.
`docs/mist-qr.png` points to /getmist; `docs/mist-qr-github.png` points to the GitHub Pages copy.

`docs/index.html` is a page that installs the bookmarklet (drag-to-bookmarks button plus copy code),
and `docs/mist-qr.png` is a QR code that opens it. Turn on GitHub Pages once
(Settings → Pages → Deploy from a branch → `main` / `/docs`) and it's live at
https://th3nu8.github.io/EaglercraftLauncher/. Pages only publishes `docs/`, so the big game files
in `versions/` don't count toward its size limit.

## Setup

1. **Create a public GitHub repo**, e.g. `eaglercraft-launcher`, and push
   everything in this folder to the `main` branch.
2. **Edit `loader.js`**: set `REPO` to your username / repo / branch.
3. **Add your versions**: put each offline single-file build in `versions/`
   and list it in `versions.json` (see below).
4. **Edit `bookmarklet.txt`**: change `th3nu8/eaglercraft-launcher@main` to your
   `user/repo@branch`.
5. **Make the bookmark**: create a new bookmark, paste the whole line from
   `bookmarklet.txt` as the URL, and name it whatever you like.
6. Go to any normal web page and click the bookmark. The launcher opens in a new
   `about:blank` tab.

## Cloud saves (sign in to keep worlds on any site)

Browsers keep Eaglercraft worlds separately for each website, so a world made
while launching from one site isn't visible from another. Signing in fixes that:
the launcher backs up your worlds to your own save server and restores them on
whichever site you open it from.

### 1. Run the save server (on Sandpile)

It's a single Node 18+ file with no dependencies.

```bash
sudo mkdir -p /opt/eaglercraft-saves
sudo cp server/server.js server/merge-data.js server/package.json /opt/eaglercraft-saves/
sudo mkdir -p /opt/eaglercraft-saves/public/grantcanyon && sudo cp docs/* /opt/eaglercraft-saves/public/
sudo cp -r sites/grantcanyon/. /opt/eaglercraft-saves/public/grantcanyon/
sudo mkdir -p /opt/eaglercraft-saves/data && sudo chown -R www-data:www-data /opt/eaglercraft-saves
sudo cp server/eaglercraft-saves.service /etc/systemd/system/
sudo systemctl daemon-reload && sudo systemctl enable --now eaglercraft-saves
curl http://127.0.0.1:3100/api/health     # → {"ok":true,...}
```

It listens on `127.0.0.1:3100` by default. Settings are environment variables in the
service file:

| Variable        | Default        | Meaning |
|-----------------|----------------|---------|
| `PORT`          | `3100`         | Port to listen on. |
| `HOST`          | `127.0.0.1`    | Keep it local and expose it through the tunnel. |
| `DATA_DIR`      | `./data`       | Where accounts (`db.json`) and saves (`saves/`) live. **Back this folder up.** |
| `MAX_SAVE_MB`   | `256`          | Largest save upload allowed per account. |
| `ALLOW_SIGNUPS` | `true`         | Set `false` once your people have accounts. |
| `SESSION_DAYS`  | `180`          | How long a sign-in lasts. |
| `PUBLIC_DIR`    | `./public`     | Website: `/` serves `grantcanyon/index.html` (copy of `sites/grantcanyon/`), `/getmist` serves `index.html` (copy of the repo's `docs/`). |
| `ASSETS_DIR`    | `./assets`     | Game asset packs served at `/assets/<name>`. Counter Attack downloads `csattack.zip` from here (a zip containing `cstrike/` and `valve/` folders). Replace the file to push an update; players re-download only when it changes. |

### 2. Give it an HTTPS address

The launcher runs on HTTPS pages, so the server needs HTTPS too. With Cloudflare
Tunnel, add an ingress rule such as:

```yaml
- hostname: eaglersaves.noobscloud.org
  service: http://127.0.0.1:3100
```

then `cloudflared tunnel route dns <tunnel> eaglersaves.noobscloud.org` and restart
cloudflared.

### 3. Point the launcher at it

Set `"syncServer"` at the top of `versions.json`:

```json
{ "syncServer": "https://eaglersaves.noobscloud.org", "versions": [ ... ] }
```

(Players can also override it in **Settings → Save server**.)

### Friends & chat

Friends use the same server and accounts as cloud saves, so there's nothing extra to set up,
just run the updated `server/server.js`.

- **Add a friend:** Friends & Chat → ＋ → their account name. They get a request with ✓ / ✕.
- **Status:** friends show as *In-game* ("Playing Polytrack"), *Online* (launcher open) or
  *Offline* ("Last online 2 h ago"). Status is only visible to friends.
- **Chat:** click a friend. Messages are friends-only, up to 500 characters, and the last 300
  per conversation are kept. New messages and requests pop up a notification and a red badge.
- **Profiles:** click any name or your own to see member-since, friend count and recently played games.
- Limits: 300 friends, 100 pending requests, 30 messages a minute per person.

### Achievements & stats

The server tracks playtime (from the "Playing X" status Mist sends every minute while a game is
open in "Inside launcher" mode), games played, days active and streaks, friends, chat messages and
cloud saves. 20 achievements unlock from those, like *First Steps* (10 min played), *Explorer*
(5 games), *Squad Up* (5 friends), *Weekly Warrior* (7-day streak) and *Mist Legend* (100 hours).
Unlocks pop up in the top-right, even over a running game. Profiles show stats and badges, your own
profile shows progress bars, and the Users page shows each player's trophy count and playtime.
The list lives in `ACHIEVEMENTS` in `server/server.js`, so adding one is a single line.

### Profiles & game achievements

Click any player name (Users page, friends list, chat, store) or **My profile & achievements**
in the account menu to open a full profile page:
- header with avatar, status (friends only) and Add friend / Message buttons
- stats: playtime, games, achievements, game badges, best streak, days active
- every achievement with unlock date, **rarity** (% of players who have it) and, on your own
  profile, progress bars; filter All / Unlocked / Locked
- **Game achievements**: every game has 7 for time played (🌱 5 min, 🎈 15 min, 🎯 30 min, 🪝 1 h,
  🎮 2 h, 💪 5 h, 🛡️ 10 h), and many games also have their own achievements read from the game's
  save while it runs (levels beaten, best scores, ranks, medals...). Click a game to see them all.
- recently played games and friends (visible to you and your friends)

### Achievements page, rarity and levels

**ACHIEVEMENTS** in the top bar lists every achievement with its goal: a General tab (20) and a
Game achievements tab with every game (search, sort, click a game for its list).

Each achievement has a rarity worth XP: **Common 100 · Rare 250 · Epic 500 · Legendary 1,000**.
XP adds up to a level from 0 to **50**; level 50 means everything is unlocked (the curve rescales
itself when achievements are added). Your level shows in the top bar, on profiles and on the
Users page, and a pop-up appears when you level up.

### Adding achievements for a game

Game-specific achievements only work in **Inside launcher** mode, while signed in. Most games are
described in `tools/game-achievements.json`:

```json
"Some Game": {
  "spec": { "src": "ls", "key": "someGameSave", "stats": { "level": "progress.level", "wins": "stats.wins" } },
  "ach": [["l10", "🏁", "Getting Going", "Reach level 10.", "level", 10, "common"]]
}
```

- `src`: `ls` (localStorage), `flash` (Ruffle SharedObject, only saves written while the game runs
  count), `prefs` (Unity PlayerPrefs), `lf` (localforage / Construct 3 storage, set `db`), `idbfile`
  (a file in an engine's IndexedDB file system). `key` is a name or `/regex/`; `session: true`
  only counts saves changed while the game runs (for games that share key names).
- a stat is a path into the save, with optional `|len`, `|true`, `|bool`, `|sum`, `|tot`, `|cnt`,
  `|cntge:N`, `|ge:N`, `|keys:RE`, `|truekeys:RE`, `|keymax:RE`, `|csv`. `*` steps into every entry.
- then run `node tools/build-achievements.js`, which writes `launcher/specs.js` and the matching block
  in `server/server.js` (update the server afterwards). Odd formats have hand-written readers in
  `launcher/hooks.js`.

### If accounts go missing

The server now protects against the two ways accounts used to get lost:
- It **won't start** if it can't write its data folder, and prints the `chown` command to fix it.
- Only **one server per data folder**: a second copy refuses to start instead of fighting over the data.
- If saving fails while running, it retries, shows `"storage":"error"` on `/api/health`, and refuses
  sign-ups instead of accepting accounts that would vanish on restart.
- `db.json` is **backed up** to `data/backups/` on every start and every 6 hours (newest 28 kept).
- The log's first line says which data folder is in use and how many accounts it has.

To pull accounts back from another data folder (e.g. one a manually started copy was using):
```bash
sudo systemctl stop eaglercraft-saves
sudo node /opt/eaglercraft-saves/merge-data.js /path/to/other/data /opt/eaglercraft-saves/data
sudo chown -R www-data:www-data /opt/eaglercraft-saves/data
sudo systemctl start eaglercraft-saves
```

### How syncing works

- Click the profile box at the top of the sidebar to **create an account or sign in**.
  You sign in once per site; after that it remembers you there.
- **Pressing Play** syncs first: if the cloud has newer worlds, they're loaded
  before the game starts.
- **While you play** (inside-launcher mode), changes are backed up every 3 minutes
  and when you switch tabs. **Returning to the launcher** backs up immediately.
- If two sites both changed worlds since their last sync (e.g. you played on two
  sites at once), the launcher asks which copy to keep, with an option to export a
  backup file first. Nothing is overwritten without asking.
- **Settings → Backup file** exports or imports a `.eglsave` file, with or without an account.
- In "Replace page" launch mode the launcher isn't running during play, so your
  worlds are backed up the next time you open the launcher on that site.
- The server keeps the previous upload as `saves/<user-id>.bin.prev` as a safety net.

What gets synced: every IndexedDB database on the site whose name contains
"eagler" (worlds, profile, servers list; resource packs are skipped because they're
large), plus `localStorage` keys containing "eagler" (game settings). If a version
uses other database names, list them in that version's `"databases": ["name"]`.

### The Panes desktop

Panes opens as a desktop, like Windows, in dark mode by default:

- **Sign-in screen**: shows a clock. Click or press a key to sign in, create an account or
  **Continue as guest**. Guests can browse and play installed games. Concord and Gleam ask them to sign in.
  **Lock** in Start's power menu returns to it.
- **Windows**: every app and every game opens in a window you can drag by its title bar, resize from any
  edge or corner, snap (drag to the top to maximise, to a side for half the screen), minimise to the
  taskbar, maximise, make full screen (the ⛶ button; Esc leaves) and close. Double-clicking the title
  bar maximises.
- **Taskbar and Start**: pinned apps, running windows, unread badges, server status, clock and
  notifications. Start searches apps and your installed games, and can search the web in Gleam.
- **Desktop**: app icons plus a shortcut for every installed game. Drag them anywhere. Right-click for
  options.

The only apps are:

| App | What it does |
| --- | --- |
| **Mist** | The store and library. Install games here; they appear on the desktop and in Start. |
| **Concord** | Chat. Everyone is in the Mist Lounge. You can make your own servers with channels, invite friends with a code, and send DMs (the same messages as Mist's friends chat), all live. It also handles friends, mentions, replies, edits and server admin roles, kicks and bans. |
| **Gleam** | The web browser: tabs, back/forward, address bar, through the Mist server (see below). |
| **Settings** | Themes that make Panes look like Windows 1.0, 3.1, 95, 98, Me, 2000, XP, Vista, 7, 8, 10 and 11, Mac OS 9, Mac OS X Aqua, macOS, Ubuntu, GNOME or KDE Plasma (windows, buttons, taskbar or dock, Start, fonts and wallpaper); light/dark mode, accent colour, wallpaper (8 built-in, a solid colour, a gradient, your own photo or an image link), lock screen picture, transparency, animations, corners, size, taskbar position and alignment, auto-hide, clock, pinned apps, desktop icons, notifications, account, plus Mist's game and cloud-save settings. |

Playtime has an AFK check: after 10 minutes with no keyboard, mouse, touch or controller input in a game,
"Are you still there?" appears and playtime (and playtime achievements) pause until the player is back; friends
see them as Away. Every 2 hours a "Still playing?" box needs a click within 5 minutes (45 minutes for games
whose controls are in a frame Panes can't see into), so auto-clickers and mouse jigglers can't farm overnight.

Concord can send images and GIFs (PNG, JPEG, GIF, WebP; up to 4 per message, via the + button, paste or
drag and drop). Limits: images 8 MB and GIFs 10 MB, 20 MB / 25 MB for supporters; big photos are shrunk
in the browser to fit. Files are kept for 7 days and then deleted (the message stays and shows "image
expired"); uploads never sent go after an hour, and if uploads pass 5 GB the oldest go first. Change these with
`UPLOAD_DAYS`, `UPLOAD_MAX_IMAGE`, `UPLOAD_MAX_GIF`, `UPLOAD_MAX_IMAGE_SUPPORTER`, `UPLOAD_MAX_GIF_SUPPORTER`
(bytes) and `UPLOAD_TOTAL_GB`. Files are stored in `DATA_DIR/uploads`. nginx must allow request bodies that
size (`client_max_body_size`).

Everyone is automatically friends with the owner account **Th3Nu8** (set `OWNER_FRIEND=name` in the
server's environment to change it, or `OWNER_FRIEND=` to turn it off), so the owner can message anyone.
That friendship can't be removed and doesn't count towards friend achievements.

Personalisation is saved to your account (`/api/prefs` on the Mist server), so it follows you to any
computer. Guests' settings stay on that device.

### Panes Minecraft (Eaglercraft 1.12.2 server, open to 1.8)

`sudo sh server/eaglermc-setup.sh` installs a 1.12.2 server for Eaglercraft players on the Panes server:
Paper 1.12.2 (Java 8, 127.0.0.1:25566) behind BungeeCord + [EaglerXServer](https://github.com/lax1dude/eaglerxserver)
(Java 21, 127.0.0.1:25577), with Java, the jars and configs in `/opt/eaglermc`, services `eaglermc-paper` and
`eaglermc-proxy`, and the nginx route `wss://<domain>/mc` (real player IPs forwarded from Cloudflare or nginx).
Nothing listens on a public port, so only Eaglercraft players can join (the proxy is in offline mode, which
Eaglercraft needs). Eaglercraft 1.12 clients join natively; 1.8 clients join through ViaVersion, ViaBackwards
and ViaRewind on Paper (the last Java 8 releases, pinned and checksum-checked). `MC_VERSION=1.8.8` installs a plain
1.8.8 server instead. Moving an existing server up to 1.12.2 stops it and backs up `paper/` (minus logs and the jar)
to `/opt/eaglermc/backups/` first, since 1.12 converts the world; going back to 1.8.8 means restoring that backup
(the script refuses otherwise). `versions/eaglercraft1-8.html` and `versions/eaglercraft1-12.html` list it in
Multiplayer as "Panes Minecraft", using the Panes server you're connected to. Run console commands with `sudo mc <command>` (RCON on 127.0.0.1); re-run the
script to update BungeeCord and EaglerXServer. Paper runs with G1 garbage-collector settings (Aikar's flags) so memory cleanup
doesn't freeze everyone, and logs every pause to `paper/logs/gc.log*`. If the server lags or freezes, run
`sudo sh server/eaglermc-doctor.sh` soon after: it checks memory, swap, CPU steal, Paper's TPS and "Can't keep up" warnings,
those pauses, and the Cloudflare tunnel, and says which one looks responsible. In Panes, both clients play under your Panes name: before the game starts,
they set the username in their saved profile (`_eaglercraftX.p` for 1.8, `_eaglercraft_1.12.p` for 1.12; gzipped NBT)
to `MIST_USER` (cut to Minecraft's 16-character limit), keeping skins and capes.

Nobody can join as someone else: the PanesAuth BungeeCord plugin (`server/eaglermc/panesauth`, built by the
setup script) checks a join ticket on every login. Panes fetches one from `/api/mc/ticket` before launching
Eaglercraft (`name.expiry.HMAC-SHA256`, valid a day, signed with `DATA_DIR/mc-ticket.secret`, which the setup
script copies to the plugin) and the page adds it to the server address (`/mc?t=…`, hidden in the server list).
nginx moves it into the `Authorization` header and keeps it out of the logs. No ticket, a forged or expired one,
or a username other than the ticket's Panes name, and the player is turned away.

Players can also join from any other Eaglercraft 1.8 client at `wss://<your domain>/mc`. With no ticket, PanesAuth turns
on EaglerXServer's password screen (`enable_authentication_events`, set by the setup script) in Eaglercraft's
`EAGLER_SHA256` challenge-response mode: the client hashes the Panes password with the account's salt and a one-time
challenge, and the Panes server checks the answer (`POST /api/mc/password`, which needs the ticket secret). The
password itself never leaves the player's browser, and clients don't show a "plaintext" warning. The Panes server
keeps, per account, a random salt and the salted verifier encrypted with `eagler-auth.key` in its data folder; it is
set up whenever someone signs in to Panes, signs up or changes their password (Panes only ever receives hashes of
the password). Accounts are made in Panes; an account that hasn't signed in to Panes since this was added is asked to
do that once. Wrong passwords are limited to 20 tries per name and per
IP every 10 minutes. A Panes name longer than 16 characters is joined with its first 16.

Land claims come from [GriefPrevention3D](https://github.com/castledking/GriefPrevention3D) (a GriefPrevention
fork that runs on 1.8.8 through current versions; the setup script downloads a pinned, checksum-checked version into `paper/plugins`). Players
claim land by right-clicking two opposite corners with a golden shovel (placing your first chest also claims the
area around it), check land with a stick, and add friends with `/trust <name>` (build), `/containertrust`,
`/accesstrust` or `/permissiontrust` (lets them trust others too). Run `/trust` while standing outside your claims
to trust someone in all of them. `/trustlist`, `/untrust <name>`, `/abandonclaim`, `/claimslist`. Nobody else can
break, build, open chests, or hurt animals in a claim. Everyone gets 9 chunks' worth of claim blocks (2304; `MC_CLAIM_BLOCKS` to change): the setup
script sets GriefPrevention's starting amount and, once per amount, sets players who already joined to it too.
Players also earn more with play time; admins can give more with `/adjustbonusclaimblocks <name> <amount>`. Settings: `paper/plugins/GriefPreventionData/config.yml`.

Achievements earned on Panes Minecraft count in Mist like single-player ones. Single-player stats are read from the
browser's saves; for the server, the Panes server reads Paper's `world/stats/<uuid>.json` (1.8 achievements) and
`world/advancements/<uuid>.json` (1.12 advancements), matched by name through `usercache.json`, every 30 seconds
and unlocks the matching Eaglercraft achievements. Paper writes those files when
it autosaves (every 5 minutes) and when a player leaves. Set `MC_PAPER_DIR` if Paper isn't in `/opt/eaglermc/paper`.

#### Hub, Bedwars and SkyBlock

The setup script then runs `server/eaglermc-network.sh` (safe to run on its own too), which turns the server into a
small network behind the same BungeeCord proxy. Players land in a **hub** (a floating island with an NPC for each game
and a compass game menu), and `/hub` brings them back from anywhere; `/play bedwars|skyblock|survival` also works.

| Server | Port / RCON | Java | Plugins | Memory |
|---|---|---|---|---|
| hub | 25568 / 25578 | 8 | PanesNet (role hub) | `HUB_RAM=512M` |
| bedwars | 25569 / 25579 | 11 | PanesNet (role bedwars), BedWars1058 | `BW_RAM=1G` |
| skyblock | 25570 / 25580 | 8 | PanesNet, PanesSkyBlock | `SB_RAM=1536M` |
| main (Survival) | 25566 / 25575 | 8 | as before, plus PanesNet for `/hub` | `MC_RAM` |

Console: `sudo mc -s hub|bedwars|skyblock <command>` (plain `sudo mc` is still Survival). Each server gets its own
systemd service (`eaglermc-hub`, `eaglermc-bedwars`, `eaglermc-skyblock`) and copies of the Via plugins, so 1.8
clients can play everywhere. Plugins are built on the server against Paper's own classes (`server/eaglermc/plugins`).

**Bedwars** is [BedWars1058](https://github.com/andrei1058/BedWars1058) (GPL-3.0, from PaperMC's Hangar), set up with no
in-game work: on its first start PanesNet builds the lobby and four maps (Skyreach Solo, Frostfall Solo, Skyreach Doubles,
Emberkeep Squads), writes their arena files and sets BedWars1058 to multi-arena mode with the hub as its lobby server.
Picking Solo, Doubles or Squads in the hub menu sends you to the Bedwars server and straight into a game of that mode.

**SkyBlock** (`server/eaglermc/plugins/skyblock`, PanesSkyBlock) is a Hypixel-style SkyBlock:
- about 2,300 items with their own stats, rarities and lore: every resource with enchanted forms, 500+ weapons
  (swords, bows, wands with right-click abilities), 50+ armour sets with set bonuses, tools, 120+ accessories,
  550 minions (50 kinds, tiers I-XI), 190+ pets, enchanted books, potions, reforge stones; `/sbadmin items` lists them
- private islands (`/is`, `/is invite`, `/visit`) with minions that keep working while you're offline (fuel, upgrades)
- one big hand-designed hub island (world `sb_isle`): the Village in the middle (fountain plaza, clock tower, Bank,
  Auction House, Bazaar street, warp hall, forge, Library, Alchemist, weapon and armour smiths, tavern, Builder, Pet
  Shop, bakery, timber-frame homes with gardens), winding roads and bridges over a river that falls from the mountain
  lake to the sea, the Farm (fields, canal, red barn, silo, windmill, orchard, animal pens), the Forest's lumber camp,
  the Coal Mine (an open-pit quarry stepping up the mountain) with the Gold Mine and five Deep Caverns layers inside,
  the Graveyard (chapel, mausoleum over the crypt), the rocky Spider's Den with the queen's lair inside the hill,
  Howling Woods (ranger tower, wolves' den), the volcano with lava flows and the Blazing Fortress, a lighthouse on the
  south coast, and The End floating high above the sea. Resources grow back, fairy souls are hidden around the island
- the island is code (`HubMap` terrain, `HubDesign`/`HubKit` buildings and trees) that the world generator writes into
  each chunk as it is created, so a fresh world is ready right away
- NPCs are player models with their own skins (`images/skins`, drawn by `plugins/skyblock/skins.py`), served by the
  Panes server at `/panesrepo/images/skins/`; the network script adds `127.0.0.1` to EaglerXServer's
  `valid_skin_download_urls` so clients get them. If that ever fails, the NPCs fall back to villagers
- skills (Farming, Mining, Combat, Foraging, Fishing, Enchanting, Alchemy, Taming), 65 collections whose tiers unlock
  1,600+ recipes (crafted in any crafting table or the Recipe Book), 76 NPC quests plus 3 daily quests
- custom stats (Health, Defense, Strength, Crit, Intelligence/mana, Ferocity, Magic Find...), custom mobs with levels,
  world bosses (Brood Queen, Alpha Wolf, Magma Warden, Grave Lord, and the Void Dragon summoned with 8 Summoning Eyes)
- Bazaar (instant buy/sell, buy orders and sell offers) and Auction House (Buy It Now and bidding)
- slayer quests (Revenant, Tarantula, Sven, Voidgloom; tiers I-IV), enchanting table and anvil, reforging,
  hot potato books, recombobulators
- the Catacombs: dungeon floors I-VII for parties of up to 5 (`/party invite`), five classes, generated rooms with
  Wither Keys, secrets, a lever puzzle and the blood room, floor bosses, scores and reward chests. Key rooms are placed
  so a run can't lock itself whatever order the coal doors are opened in (each door's key is in the area in front of it)
- mob, boss, slayer and dungeon Health and damage all come from one power curve in `Mobs.balance()`: how much damage
  per second and effective health a player has on each gear tier, worked out from the item data. Each mob is tuned with
  `tune(id, gear tier, seconds to kill, hits to kill you)`, so retuning a zone is one line

The SkyBlock Menu (Nether Star, slot 9) has everything. Data is JSON under `skyblock/plugins/PanesSkyBlock/`.
To rebuild the SkyBlock hub island, stop the server and delete the `sb_isle` world folder.

### Eaglercraft 1.12 touch controls

The 1.12 port (`versions/eaglercraft1-12.html`) only understands keyboard and mouse, so on touch screens Panes adds
controls laid out like old Minecraft Pocket Edition: a D-pad (forward diagonals while walking, sneak toggle in the
middle), jump, a hold-to-use button, drag anywhere to look, tap to place/use (or hit, when the crosshair is on a mob),
hold to break/hit (or eat, drink, draw a bow or raise a shield when that's what you're holding; holding on a mob keeps
hitting), tap the hotbar to pick a slot, and buttons for the inventory, chat, pause and camera. In menus and the
inventory: tap = click, long-press = right click (split a stack, place one), drag = mouse drag (spread a stack; after a
long-press, one per slot), a Quick move toggle that makes taps Shift-clicks, a close (Esc) button and a keyboard button
for the on-screen keyboard. They work by sending the game key and mouse events, and by pretending the mouse is captured
(the game only turns the camera while it is). To know what's under the crosshair and what the held item does, the build
script also adds `window.panesGameInfo()` inside the game's code, reading this build's compiled fields (listed in
`build-touch.py`). The source is `versions/src/touch-1.12.js`; after editing it run `python3 versions/src/build-touch.py`, which
puts it into the 1.12 file between the `panes-touch` markers, and bump that version's `rev` in `versions.json`.
The same file also fixes the port's "Mobile Browser Detected" box, whose button did nothing.

### With Ourselves (online social deduction)

Mist's own multiplayer game: 4 to 12 players, crew vs. hidden Doubles, with tasks, vents, sabotage, meetings
and voting, quick play or private rooms with codes, and bots to fill seats. The game server lives in
`games/withourselves/` (see its README); install or update it on the Panes server with
`sudo sh server/withourselves-setup.sh` (service on 127.0.0.1:3210, nginx route `/withourselves/`).

### Email notifications (opt-in)

In **Settings › Notifications › Email notifications**, players can add an email address, confirm it from the
link they're sent, and choose what to hear about: direct messages, friend requests, Concord replies and
@mentions (all only while they're offline, and dropped if they've already read them), and Panes announcements.
Emails are batched: one every 15 minutes at most and 12 a day per player, each with a one-click unsubscribe link.
Panes asks players who haven't added an email ("Get emails when you're away?") after they sign in, and once for
everyone already signed in when the prompt first ships (`MAIL_ASK_V` in launcher/app.js; raise it to ask everyone
again). "Don't ask again" stops it. It only appears once email is set up on the server.
Confirm and unsubscribe links show a button, so email scanners opening them can't act on them.

The quickest setup is `bash server/mail-setup.sh`: it asks for the email address and password, picks the
mail server for Gmail, Yahoo, Zoho, iCloud and Outlook (or asks), saves the file and sends a test email.
Otherwise the server sends mail through any SMTP account. Put it in `server/mail.json` (next to server.js, not committed):

```json
{ "smtp": "smtps://user:password@smtp.example.com:465", "from": "Panes <noreply@example.com>", "publicUrl": "https://infoforscholars.com" }
```

or set `SMTP_URL`, `MAIL_FROM` and `PUBLIC_URL`. `smtp://…:587` upgrades with STARTTLS. URL-encode special
characters in the password (`@` → `%40`). Until it's set up, Settings says email isn't available on the server.

### Panes Store and Imitator (emulator)

The **Panes Store** (orange bag on the taskbar) holds optional apps. Mist, Concord, Gleam and Settings are always
installed; Store apps are installed per account (saved with your Panes settings) and get pinned to the taskbar.
The first Store app is **Imitator**, an all-in-one emulator where players bring their own games:

- Runs in the browser with [EmulatorJS](https://emulatorjs.org) (RetroArch cores in WebAssembly, GPL-3.0):
  NES, SNES, N64, Game Boy / Color / Advance, DS, Virtual Boy, PlayStation, PSP, Master System, Genesis,
  Game Gear, Sega CD, 32X, Saturn, PC Engine, PC-FX, Neo Geo Pocket, WonderSwan, Atari 2600/5200/7800/Lynx/Jaguar,
  ColecoVision, 3DO, arcade (FinalBurn Neo, MAME 2003+), Commodore 64, Amiga and MS-DOS.
- Games and BIOS files are kept in the browser (IndexedDB) and never uploaded. Imitator picks the console from
  the file type and asks when it's ambiguous (.zip, .bin, .iso, .cue, .chd…). A .cue with its .bin tracks is kept
  together as one game. In-game saves are written every 30 seconds and when you leave or close the window.
- PS2, PS3, Xbox, Xbox 360, GameCube, Wii and Wii U can't run in any browser. Imitator's **Play on your PC**
  page links the right PC emulator (PCSX2, RPCS3, xemu, Xenia, Dolphin, Cemu, Vita3K) and opens Mist PC Connect.
- PSP and DOS need threads, which browsers only allow in a cross-origin isolated tab, so they run when Imitator
  is opened in its own tab (`https://<server>/imitator/`), not inside the Panes window.
- The server serves the app at `/imitator/` and the emulator at `/imitator/data/`. Install the cores (≈300 MB)
  once with `bash server/imitator-setup.sh`; without them, files are fetched from the EmulatorJS CDN on first
  use and cached in `DATA_DIR/imitator-cache`.

### Gleam (web browser)

Gleam opens websites through the Mist server (Ultraviolet in the page, a wisp relay on the
server). Only signed-in players can open tabs: Mist asks the server for a 12-hour browser ticket, and the
relay refuses connections without a valid one.

Install or update it on the server (also updates the Mist server, which hands out the tickets):

```sh
cd ~/EaglercraftLauncher && git pull && sh server/browser-setup.sh
```

This runs `server/browser` as the `mist-browser` service on 127.0.0.1:3300 and serves it at `/browse/`
(through nginx, and through the Mist server for the tunnel). Rules it applies:

- **Signed in only.** Banning a player, or the **Browser off** button in the admin dashboard, ends their tickets and open tabs.
- **Blocklist** in `/opt/mist-browser/data/blocklist.txt` (one domain per line, re-read every 30 seconds). DNS goes through Cloudflare's family filter (1.1.1.3), which already drops adult and malware sites.
- **Logs**: `/opt/mist-browser/data/logs/YYYY-MM-DD.log` lists which account opened which site (one line per player, site and 10 minutes), kept 30 days (`LOG_DAYS`).
- **Transport**: tabs use libcurl (handles header-heavy sites like YouTube) and retry a site with epoxy when libcurl's TLS can't connect to it ("error code 35"). `TRANSPORT=libcurl` or `TRANSPORT=epoxy` in the service forces one.
- When a page fails, the tab asks the relay why and says so plainly: blocked, filtered by the family DNS, no such site, data limit used up, or site down.
- **Data limit** per player per day: `DAILY_MB` in the service (2048 by default, 0 for none).
- Only ports 80 and 443, no IP addresses and nothing on the server's own network, so it can't be used to reach the server's other services.

Everything people browse leaves from the server's IP address, so abuse reports for those sites come to
the server's host. Some sites (Google sign-in, sites behind heavy bot protection) won't work through it.
`cd server/browser && npm install && npm test` checks tickets, the relay, the blocklist, logs and the admin switch.

### GTA 5 at /gta5 on every domain

The GTA 5 server (`serve_https.py`/`serve_local.py`, on port 8080 or 8001) is reachable as `/gta5` on every
domain pointed at the server's IP, and on the IP itself, with no port in the address:

```sh
cd ~/EaglercraftLauncher && git pull && sh server/gta5-setup.sh
```

It adds `include snippets/mist-gta5.conf;` to every nginx server block (old copies are kept in
`/root/nginx-before-gta5`) and updates the Mist server, which finds the game on 8080/8001 (http or https),
sends root-path requests from the game's pages to the game, and rewrites `host:8080` links and redirects
to `/gta5`. HTTPS on a domain needs a certificate for that domain (or Cloudflare's proxy in front of it).

### Mist PC (stream your own PC into Mist, supporters only)

The **MY PC** page lets Mist Supporters play what's on their own computer from any device Mist runs on
(a Chromebook, a school laptop...). The PC runs **Mist PC** (`pc/mistpc.py`, built into `MistPC.exe` by the
GitHub Action in `.github/workflows/mistpc.yml` and published as the `mistpc` release). It opens a small window
in Chrome/Edge that shares the screen and sound over WebRTC, and presses the viewer's mouse and keyboard on the PC.

- Pairing: MY PC → **Add a PC** shows a one-time code (10 minutes); typing it into Mist PC links that PC to the
  account. Only that account can connect, and only while it's a supporter.
- The Mist server only passes connection messages (long polling through the tunnel); video goes directly between
  the PC and the viewer, or through the TURN relay when a network blocks direct connections.
- The Mist PC window shows when someone's connected, and can disconnect them or block the mouse and keyboard.

Set up the server side (updates the Mist server, publishes `/pc/`, installs the coturn relay on UDP/TCP 3478
and UDP 50000-50999 — open those in ZAP-Hosting's firewall if it has one):

```sh
cd ~/EaglercraftLauncher && git pull && sh server/pc-setup.sh
```

## versions.json

```json
{
  "versions": [
    {
      "id": "1.8.8",
      "name": "Eaglercraft 1.8.8",
      "type": "release",
      "file": "eaglercraft-1.8.8.html",
      "description": "Shown under the title on the Play screen.",
      "notes": ["Bullet points for the Patch Notes tab"],
      "sizeMB": 14,
      "rev": "1"
    }
  ]
}
```

| Field         | Required | What it does |
|---------------|----------|--------------|
| `id`          | yes      | Unique ID (also shown as the version number). |
| `name`        | yes      | Display name. |
| `file`        | yes      | File name inside `versions/`, **or** a full `https://` URL to a file hosted elsewhere (that host must allow CORS). |
| `type`        | no       | `release`, `old_beta`, `old_alpha`, `snapshot` or `modded`. Betas, alphas and snapshots hide when “Show betas” is unticked. |
| `description` | no       | Subtitle on the Play screen and in Installations. |
| `notes`       | no       | List of strings for the Patch Notes tab. |
| `sizeMB`      | no       | Used for the progress bar if the server doesn't send a file size. |
| `rev`         | no       | Change this when you replace a version's file, so players re-download it instead of using their cached copy. |
| `databases`   | no       | Extra IndexedDB names to include in cloud saves (only needed if they don't contain "eagler"). |

## How it works

- **Bookmarklet** opens an `about:blank` tab and loads `loader.js` from jsDelivr
  (jsDelivr serves it with a JavaScript content type; raw GitHub does not).
- **loader.js** fetches the launcher's HTML, CSS, JS and `versions.json` from
  `raw.githubusercontent.com` and writes them into the blank tab. Launcher
  updates show up within a few minutes of a push.
- **Pressing Play** downloads the version's HTML with a progress bar, stores it
  with the browser's Cache API, then runs it in a full-window frame. Later
  launches open instantly from the cache.
- **◀ Launcher** tab at the top of the screen takes you back (press Esc in-game
  first to free the mouse). Settings has a “Replace page” mode that runs the game
  as the whole tab instead.
- **Open local .html** in the sidebar launches a build from your computer
  without uploading it, which is handy for testing.

## Notes and gotchas

- **Use offline single-file builds.** The launcher expects one self-contained
  `.html` per version (the “offline download” builds). Builds split into
  `classes.js` + `assets.epk` won't work as-is.
- **Don't use Git LFS** for the version files; raw GitHub would return the LFS
  pointer instead of the file. Normal commits are fine up to 100 MB per file.
- **Some sites block bookmarklets.** Pages with a strict Content Security Policy
  (GitHub, Google search and similar) stop the bookmark from loading scripts. The
  tab will say so. Click the bookmark on a simpler page instead.
- **Without an account, saves are tied to the site you clicked the bookmark on.**
  The blank tab shares storage with the page that opened it. Sign in (see Cloud
  saves) to carry worlds between sites.
- **The save server must be reachable from the page.** A few sites restrict which
  servers their pages may talk to; on those, the launcher plays with local saves
  and says cloud saves are unavailable.
- **jsDelivr caches `loader.js`** for up to 12 hours (this update changed it, so purge once after pushing). If you change it, purge it at
  `https://purge.jsdelivr.net/gh/<user>/<repo>@main/loader.js`. Changes to
  everything else apply within a few minutes.
- **Bookmarklets can't run on the browser's new-tab page** or on `chrome://` pages.


## Mist Supporter ($5/month through PayPal)

Supporters get a gold avatar outline, 23 extra avatars and the Mist Supporter achievement (+2,500 XP while subscribed).
Mist asks on every 5th game launch (never for supporters) and from the account menu (💛 Support Mist).

Setup on the server: create a PayPal Business account, then a REST app at developer.paypal.com (Live). Put its keys in
`/opt/eaglercraft-saves/paypal.json` and restart the service:

```json
{ "clientId": "YOUR_CLIENT_ID", "secret": "YOUR_SECRET", "mode": "live" }
```

The server creates the $5/month plan on first use, tags each subscription with the player's account, and checks it with
PayPal when they subscribe and every 3 hours. Perks stop when a cancelled or unpaid subscription's paid month runs out.
Use `"mode": "sandbox"` with sandbox keys to test without real money.

## Counter Attack (bring your own files)

`versions/csattack.html` runs Counter-Strike 1.6 on the open-source Xash3D FWGS engine (loaded from jsDelivr), using a zip
of the player's **own** `cstrike` + `valve` folders that they choose on their device. The zip is kept in that browser's
storage only; nothing is uploaded to the server or the repo, and no game files are hosted by Mist.

## PolyTrack leaderboards (Mist only)

Games with `"mistLeaderboards": true` (PolyTrack) get a small script that sends their online leaderboard requests
(`vps.kodub.com/v6/leaderboard`, `leaderboardUserEntry`, `recordings`, `user`) to the Mist server (`/pt/v6/...`) instead,
so the in-game leaderboards list Mist players only, under their Mist names. The game gets a PolyTrack-only token
(`/api/polytrack/token`), never the player's Mist sign-in. Players must be signed in to Mist for times to upload.
Times are sanity-checked but replays aren't re-simulated like on the official server. Track of the Week and
multiplayer are untouched.
