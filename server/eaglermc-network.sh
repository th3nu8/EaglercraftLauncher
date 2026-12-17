#!/bin/sh
# The Panes Minecraft network: a hub with a game menu, plus Bedwars, SkyBlock and the original Survival server,
# all behind the same BungeeCord proxy. Called by eaglermc-setup.sh after the Survival server is running
# (it borrows that server's Paper jar and Java), and safe to run again on its own:
#     sudo sh server/eaglermc-network.sh
#
#   hub       127.0.0.1:25568  RCON 25578  Java 8   PanesNet (role hub)                      HUB_RAM=512M
#   bedwars   127.0.0.1:25569  RCON 25579  Java 11  PanesNet (role bedwars) + BedWars1058     BW_RAM=1G
#   skyblock  127.0.0.1:25570  RCON 25580  Java 8   PanesNet + PanesSkyBlock                  SB_RAM=1536M
#   main      127.0.0.1:25566  RCON 25575  (Survival, set up by eaglermc-setup.sh)            MC_RAM
# Players land in the hub; /hub goes back from anywhere. Console: sudo mc -s skyblock <command>
set -e
DIR=/opt/eaglermc
[ "$(id -u)" = 0 ] || { echo "Run as root: sudo sh $0"; exit 1; }
REPO=$(cd "$(dirname "$0")/.." && pwd)
ARCH=$(uname -m); case "$ARCH" in x86_64|amd64) JARCH=x64;; aarch64|arm64) JARCH=aarch64;; *) echo "Unsupported CPU: $ARCH"; exit 1;; esac
[ -f "$DIR/paper/paper.jar" ] || { echo "Set up the Survival server first: sudo sh server/eaglermc-setup.sh"; exit 1; }

ram_of() {   # keep the memory chosen on an earlier run
  sed -n 's/.*-Xmx\([0-9]*[MG]\).*/\1/p' "/etc/systemd/system/eaglermc-$1.service" 2>/dev/null | head -1
}
[ -n "$HUB_RAM" ] || HUB_RAM=$(ram_of hub); HUB_RAM=${HUB_RAM:-512M}
[ -n "$BW_RAM" ] || BW_RAM=$(ram_of bedwars); BW_RAM=${BW_RAM:-1G}
[ -n "$SB_RAM" ] || SB_RAM=$(ram_of skyblock); SB_RAM=${SB_RAM:-1536M}

getjava() {   # $1 = major version, $2 = jre or jdk
  [ -x "$DIR/java$1/bin/java" ] && { [ "$2" != jdk ] || [ -x "$DIR/java$1/bin/javac" ]; } && return
  echo "Downloading Java $1 ($2)..."
  curl -fsSL "https://api.adoptium.net/v3/binary/latest/$1/ga/linux/$JARCH/$2/hotspot/normal/eclipse" -o /tmp/eaglermc-java.tgz
  rm -rf "$DIR/java$1" && mkdir -p "$DIR/java$1"
  tar -xzf /tmp/eaglermc-java.tgz -C "$DIR/java$1" --strip-components=1 && rm -f /tmp/eaglermc-java.tgz
}
getjava 8 jre
getjava 11 jre     # BedWars1058 needs Java 11 or newer
getjava 21 jdk     # compiles the plugins

# --- build the plugins against the Paper 1.12.2 server classes (Paper makes the patched jar on its first start) ---
PATCHED=$(ls "$DIR"/paper/cache/patched*.jar 2>/dev/null | head -1)
if [ -z "$PATCHED" ]; then
  echo "Waiting for the Survival server's first start to finish (it makes the jar the plugins are built against)..."
  i=0; while [ $i -lt 240 ] && [ -z "$PATCHED" ]; do sleep 2; i=$((i+2)); PATCHED=$(ls "$DIR"/paper/cache/patched*.jar 2>/dev/null | head -1); done
fi
[ -n "$PATCHED" ] || { echo "No $DIR/paper/cache/patched*.jar. Start the Survival server once (systemctl start eaglermc-paper) and run this again."; exit 1; }
mkdir -p "$DIR/build"
build() {   # $1 = plugin folder in server/eaglermc/plugins, $2 = jar name
  echo "Building $2..."
  B=$(mktemp -d); mkdir -p "$B/out"
  if ! "$DIR/java21/bin/javac" --release 8 -proc:none -nowarn -encoding UTF-8 -cp "$PATCHED" -d "$B/out" $(find "$REPO/server/eaglermc/plugins/$1/src" -name '*.java') > "$B/log" 2>&1; then
    grep -v "^Picked up\|^Note:\|warning: \[options\]" "$B/log" | head -40; echo "$2 didn't build. Stopping."; rm -rf "$B"; exit 1
  fi
  cp "$REPO/server/eaglermc/plugins/$1/plugin.yml" "$B/out/"
  [ -d "$REPO/server/eaglermc/plugins/$1/res" ] && cp -r "$REPO/server/eaglermc/plugins/$1/res/." "$B/out/"
  "$DIR/java21/bin/jar" cf "$DIR/build/$2" -C "$B/out" .
  rm -rf "$B"
}
build panesnet PanesNet.jar
[ -d "$REPO/server/eaglermc/plugins/skyblock" ] && build skyblock PanesSkyBlock.jar

# --- BedWars1058 (GPL-3.0), from PaperMC's Hangar; checked to be the real plugin before it's used ---
BW_VER=23.12.2
if [ "$(cat "$DIR/build/BedWars1058.version" 2>/dev/null)" != "$BW_VER" ]; then
  echo "Downloading BedWars1058 $BW_VER..."
  ok=0
  for u in "https://hangar.papermc.io/api/v1/projects/BedWars1058_OpenSource/versions/$BW_VER/PAPER/download" \
           "https://hangar.papermc.io/api/v1/projects/andrei1058/BedWars1058_OpenSource/versions/$BW_VER/PAPER/download"; do
    if curl -fsSL "$u" -o /tmp/eaglermc-bw.jar 2>/dev/null && "$DIR/java21/bin/jar" tf /tmp/eaglermc-bw.jar 2>/dev/null | grep -q "com/andrei1058/bedwars/BedWars.class"; then ok=1; break; fi
  done
  if [ "$ok" = 1 ]; then mv /tmp/eaglermc-bw.jar "$DIR/build/BedWars1058.jar"; echo "$BW_VER" > "$DIR/build/BedWars1058.version"
  else echo "WARNING: couldn't download BedWars1058. Put BedWars1058.jar (version $BW_VER, from https://hangar.papermc.io/andrei1058/BedWars1058_OpenSource) in $DIR/build/ and run this again."; fi
fi

RCON_PASS=$(cat "$DIR/rcon.pass")
JVM_FLAGS="-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC \
-XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 \
-XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 \
-XX:G1RSetUpdatingPauseTimePercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1"
mkdir -p "$DIR/shared/join"

server() {   # $1 name, $2 port, $3 rcon port, $4 RAM, $5 java, $6 motd
  S="$DIR/$1"; mkdir -p "$S/plugins/PanesNet"
  cp "$DIR/paper/paper.jar" "$S/paper.jar"
  [ -d "$S/cache" ] || cp -r "$DIR/paper/cache" "$S/cache"
  echo "eula=true" > "$S/eula.txt"
  f="$S/server.properties"; first=0; [ -f "$f" ] || first=1; touch "$f"
  sp() { if grep -q "^$1=" "$f"; then sed -i "s|^$1=.*|$1=$2|" "$f"; else echo "$1=$2" >> "$f"; fi; }
  sp server-ip 127.0.0.1; sp server-port "$2"; sp online-mode false
  sp enable-rcon true; sp rcon.port "$3"; sp rcon.password "$RCON_PASS"
  if [ "$first" = 1 ]; then
    sp motd "$6"; sp max-players 100; sp view-distance 6; sp difficulty 2; sp spawn-protection 0
    sp allow-nether false; sp generate-structures false; sp spawn-npcs false; sp spawn-animals false; sp spawn-monsters false
    sp announce-player-achievements false
    # an empty (void) main world; the plugins build the hub, lobby or SkyBlock hub on it
    sp level-type FLAT; sp generator-settings "3;minecraft:air;127;"
  fi
  [ -f "$S/spigot.yml" ] || printf "settings:\n  bungeecord: true\n" > "$S/spigot.yml"
  sed -i 's/^\(\s*bungeecord:\s*\)false/\1true/' "$S/spigot.yml"
  for v in ViaVersion ViaBackwards ViaRewind; do [ -f "$DIR/paper/plugins/$v.jar" ] && cp "$DIR/paper/plugins/$v.jar" "$S/plugins/"; done
  cp "$DIR/build/PanesNet.jar" "$S/plugins/"
  echo "$1" > "$S/plugins/PanesNet/role"
  mkdir -p "$S/logs"
  cat > "/etc/systemd/system/eaglermc-$1.service" <<UNIT
[Unit]
Description=Panes Eaglercraft server: $1
After=network.target

[Service]
User=minecraft
WorkingDirectory=$S
ExecStart=$DIR/java$5/bin/java -Xms$4 -Xmx$4 $JVM_FLAGS -Dpanes.shared=$DIR/shared -jar paper.jar nogui
ExecStop=/usr/local/bin/mc -s $1 stop
TimeoutStopSec=60
Restart=always
RestartSec=5

[Install]
WantedBy=multi-user.target
UNIT
}
server hub 25568 25578 "$HUB_RAM" 8 "Panes Hub"
server bedwars 25569 25579 "$BW_RAM" 11 "Panes Bedwars"
server skyblock 25570 25580 "$SB_RAM" 8 "Panes SkyBlock"
[ -f "$DIR/build/BedWars1058.jar" ] && cp "$DIR/build/BedWars1058.jar" "$DIR/bedwars/plugins/"
[ -f "$DIR/build/PanesSkyBlock.jar" ] && cp "$DIR/build/PanesSkyBlock.jar" "$DIR/skyblock/plugins/"
# Survival gets /hub too
mkdir -p "$DIR/paper/plugins/PanesNet"
cp "$DIR/build/PanesNet.jar" "$DIR/paper/plugins/"
echo survival > "$DIR/paper/plugins/PanesNet/role"
grep -q "panes.shared" /etc/systemd/system/eaglermc-paper.service || sed -i "s|-jar paper.jar|-Dpanes.shared=$DIR/shared -jar paper.jar|" /etc/systemd/system/eaglermc-paper.service

# --- BungeeCord: add the servers, and send everyone to the hub first (Survival if the hub is down) ---
C="$DIR/proxy/config.yml"
add_server() {   # $1 name, $2 port, $3 motd
  grep -q "^  $1:" "$C" && return
  awk -v n="$1" -v p="$2" -v m="$3" '{print} /^servers:/ {print "  " n ":"; print "    motd: '"'"'" m "'"'"'"; print "    address: 127.0.0.1:" p; print "    restricted: false"}' "$C" > "$C.new" && mv "$C.new" "$C"
}
add_server hub 25568 '&6Panes Hub'
add_server bedwars 25569 '&cPanes Bedwars'
add_server skyblock 25570 '&bPanes SkyBlock'
awk 'BEGIN{skip=0} /^  priorities:/ {print; print "  - hub"; print "  - main"; skip=1; next} skip && /^  - / {next} {skip=0; print}' "$C" > "$C.new" && mv "$C.new" "$C"
chown -R minecraft:minecraft "$DIR"

# --- NPC skins: SkyBlock's NPCs wear skins served by the Panes server (images/skins in the repo). EaglerXServer only
# downloads skins from hosts on its list, so 127.0.0.1 (the Panes server, on this machine) is added to it. ---
mkdir -p "$DIR/skyblock/plugins/PanesSkyBlock"
echo "http://127.0.0.1:${PANES_PORT:-3100}/panesrepo/images/skins/" > "$DIR/skyblock/plugins/PanesSkyBlock/skin-url.txt"
NODE=$(command -v node || echo /usr/bin/node)
"$NODE" - "$DIR/proxy/plugins/EaglercraftXServer" <<'JS' || echo "WARNING: couldn't add 127.0.0.1 to EaglerXServer's valid_skin_download_urls; NPCs will show default skins until you add it."
const fs = require('fs'), path = require('path');
const walk = d => fs.existsSync(d) ? fs.readdirSync(d).flatMap(f => { const p = path.join(d, f); return fs.statSync(p).isDirectory() ? walk(p) : [p]; }) : [];
let found = false;
for (const f of walk(process.argv[2])) {
  let t = fs.readFileSync(f, 'utf8');
  const k = t.indexOf('valid_skin_download_urls');
  if (k < 0) continue;
  found = true;
  const rest = t.slice(k), m = rest.match(/^valid_skin_download_urls["']?[ \t]*[:=][ \t]*/);
  if (!m) continue;
  const after = k + m[0].length;
  if (t[after] === '[') {                       // inline list: [ "textures.minecraft.net" ]
    const end = t.indexOf(']', after);
    const list = t.slice(after, end);
    if (list.includes('127.0.0.1')) continue;
    const q = (list.match(/["']/) || ['"'])[0];
    t = t.slice(0, end).replace(/\s*$/, '') + (list.trim() === '[' ? '' : ', ') + q + '127.0.0.1' + q + t.slice(end);
  } else {                                      // YAML block list on the following lines
    const lines = t.slice(after).split('\n');
    let i = lines[0].trim() === '' ? 1 : 0, last = -1, indent = '  ', has = false;
    for (; i < lines.length; i++) {
      const mm = lines[i].match(/^(\s*)-\s*(.*)$/);
      if (!mm) { if (lines[i].trim() === '' || lines[i].trim().startsWith('#')) continue; break; }
      indent = mm[1]; last = i; if (mm[2].includes('127.0.0.1')) has = true;
    }
    if (has) continue;
    if (last < 0) continue;
    lines.splice(last + 1, 0, indent + '- 127.0.0.1');
    t = t.slice(0, after) + lines.join('\n');
  }
  fs.writeFileSync(f, t);
  console.log('NPC skins: allowed 127.0.0.1 in ' + f);
}
if (!found) console.log('NPC skins: EaglerXServer has no valid_skin_download_urls setting yet; run this again after the proxy has started once.');
JS

# --- memory check ---
to_mb() { echo "$1" | awk '/G$/ {print int($0)*1024; next} {print int($0)}'; }
MC_RAM=$(ram_of paper); MC_RAM=${MC_RAM:-2G}
NEED=$(( $(to_mb "$MC_RAM") + $(to_mb "$HUB_RAM") + $(to_mb "$BW_RAM") + $(to_mb "$SB_RAM") + 512 ))
MEM_MB=$(awk '/MemTotal/ {print int($2/1024)}' /proc/meminfo)
echo "Minecraft servers use about ${NEED} MB of the ${MEM_MB} MB this machine has."
[ "$MEM_MB" -gt $((NEED + 1536)) ] || echo "WARNING: that leaves little for everything else. Lower it with e.g. MC_RAM=1536M SB_RAM=1G BW_RAM=768M HUB_RAM=384M (MC_RAM through eaglermc-setup.sh)."

install -m 755 "$REPO/server/eaglermc/mc.js" /usr/local/lib/eaglermc-rcon.js
systemctl daemon-reload
systemctl enable eaglermc-hub eaglermc-bedwars eaglermc-skyblock >/dev/null 2>&1
systemctl restart eaglermc-paper eaglermc-hub eaglermc-bedwars eaglermc-skyblock
echo "Starting the hub, Bedwars and SkyBlock (the first start builds their worlds, which takes a minute or two)..."
for s in hub bedwars skyblock; do
  i=0; while [ $i -lt 300 ] && ! journalctl -u eaglermc-$s --since "-6min" -o cat | grep -q 'Done ('; do sleep 2; i=$((i+2)); done
  if journalctl -u eaglermc-$s --since "-6min" -o cat | grep -q 'Done ('; then echo "  $s is up"; else echo "  $s hasn't finished starting; check: journalctl -u eaglermc-$s -n 80"; fi
done
systemctl restart eaglermc-proxy
journalctl -u eaglermc-bedwars --since "-6min" -o cat | grep -iE "BedWars1058.*(enabl|error)|Loading arena|severe" | tail -6
journalctl -u eaglermc-skyblock --since "-6min" -o cat | grep -iE "PanesSkyBlock|severe" | tail -6
echo "Network ready: players start in the hub. Console: sudo mc -s hub|bedwars|skyblock <command>"
