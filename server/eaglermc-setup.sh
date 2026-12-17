#!/bin/sh
# Installs or updates the Panes Minecraft server (Paper 1.12.2, for Eaglercraft 1.12 and 1.8 players) on the Mist server.
#
#   Eaglercraft players  ->  wss://<your domain>/mc  (nginx)
#                        ->  BungeeCord + EaglerXServer on 127.0.0.1:25577   (Java 21, service eaglermc-proxy)
#                        ->  Paper 1.12.2 on 127.0.0.1:25566                  (Java 8,  service eaglermc-paper)
#                            with ViaVersion + ViaBackwards + ViaRewind so Eaglercraft 1.8 clients can join too
#
# Moving an existing 1.8.8 server to 1.12.2 stops it and backs up the world and plugins to /opt/eaglermc/backups
# first: 1.12 converts the world, and 1.8.8 can't load it afterwards.
#
# Nothing listens on a public port: players only get in through nginx, and Java Edition clients can't
# connect (the proxy runs in offline mode, as Eaglercraft needs, so a public Java port would let anyone
# pick any name).
#
# Names are protected by PanesAuth (server/eaglermc/panesauth), a BungeeCord plugin built here: Panes gives the
# Eaglercraft page a ticket signed with a secret shared with the Panes server (DATA_DIR/mc-ticket.secret), and
# the plugin only lets a player in as the Panes account named in a valid ticket. Update and restart the Panes
# server (server.js) before running this, so the secret exists.
#
# Run from the repo, as root:   sudo sh server/eaglermc-setup.sh
# Re-run it any time to update BungeeCord and EaglerXServer; the world and your settings are kept.
# Then it sets up the rest of the network (server/eaglermc-network.sh): a hub with a game menu, Bedwars and SkyBlock.
# Options (environment): MC_VERSION=1.12.2 (or 1.8.8), MC_RAM=2G (Paper memory; an earlier run's value is kept), MC_CLAIM_BLOCKS=2304 (9 chunks), PANES_PORT=3100 (Panes server)   ACCEPT_EULA=1 (skip the EULA question)
set -e
DIR=/opt/eaglermc
# keep the memory chosen on an earlier run unless MC_RAM is given
[ -n "$MC_RAM" ] || MC_RAM=$(sed -n 's/.*-Xmx\([0-9]*[MG]\).*/\1/p' /etc/systemd/system/eaglermc-paper.service 2>/dev/null | head -1)
MC_RAM=${MC_RAM:-2G}
[ "$(id -u)" = 0 ] || { echo "Run as root: sudo sh $0"; exit 1; }
REPO=$(cd "$(dirname "$0")/.." && pwd)

# --- the Minecraft EULA has to be accepted by whoever runs the server ---
if [ ! -f "$DIR/paper/eula.txt" ] || ! grep -q "eula=true" "$DIR/paper/eula.txt"; then
  if [ "$ACCEPT_EULA" != 1 ]; then
    if [ -t 0 ]; then
      printf "Running a Minecraft server means accepting the Minecraft EULA (https://aka.ms/MinecraftEULA).\nDo you accept it? [y/N] "
      read ans; case "$ans" in y|Y|yes|YES) ;; *) echo "Not installed."; exit 1;; esac
    else echo "Set ACCEPT_EULA=1 to accept the Minecraft EULA (https://aka.ms/MinecraftEULA)."; exit 1; fi
  fi
fi

ARCH=$(uname -m); case "$ARCH" in x86_64|amd64) JARCH=x64;; aarch64|arm64) JARCH=aarch64;; *) echo "Unsupported CPU: $ARCH"; exit 1;; esac
command -v curl >/dev/null || { apt-get update -qq && apt-get install -y -qq curl; }
id minecraft >/dev/null 2>&1 || useradd --system --home "$DIR" --shell /usr/sbin/nologin minecraft
mkdir -p "$DIR/paper" "$DIR/proxy/plugins"

# --- Java 8 for Paper, Java 21 for BungeeCord + EaglerXServer (Eclipse Temurin, kept inside /opt/eaglermc) ---
getjava() {   # $1 = major version, $2 = jre or jdk (the JDK also compiles the PanesAuth plugin)
  [ -x "$DIR/java$1/bin/java" ] && { [ "$2" != jdk ] || [ -x "$DIR/java$1/bin/javac" ]; } && return
  echo "Downloading Java $1 ($2)..."
  curl -fsSL "https://api.adoptium.net/v3/binary/latest/$1/ga/linux/$JARCH/$2/hotspot/normal/eclipse" -o /tmp/eaglermc-java.tgz
  rm -rf "$DIR/java$1" && mkdir -p "$DIR/java$1"
  tar -xzf /tmp/eaglermc-java.tgz -C "$DIR/java$1" --strip-components=1 && rm -f /tmp/eaglermc-java.tgz
}
getjava 8 jre
getjava 21 jdk

# --- Paper (1.12.2 by default; the first start also downloads the vanilla jar from Mojang) ---
MC_VERSION=${MC_VERSION:-1.12.2}
case "$MC_VERSION" in 1.12.2) PAPER_FALLBACK=1620;; 1.8.8) PAPER_FALLBACK=445;; *) echo "MC_VERSION can be 1.12.2 or 1.8.8."; exit 1;; esac
HAVE=$(cat "$DIR/paper/.panes-version" 2>/dev/null || true)
[ -n "$HAVE" ] || { [ -f "$DIR/paper/paper.jar" ] && HAVE=1.8.8; }   # installs from before versions were recorded ran 1.8.8
if [ -n "$HAVE" ] && [ "$HAVE" != "$MC_VERSION" ]; then
  if [ "$MC_VERSION" = 1.8.8 ] && [ "$MC_FORCE" != 1 ]; then
    echo "This server has run $HAVE, and 1.8.8 can't load a world converted to it. To go back, restore a backup from"
    echo "$DIR/backups into $DIR/paper, then run this with MC_VERSION=1.8.8 MC_FORCE=1."; exit 1
  fi
  echo "Moving Panes Minecraft from $HAVE to $MC_VERSION. Stopping it and backing up the world first..."
  systemctl stop eaglermc-paper 2>/dev/null || true
  mkdir -p "$DIR/backups"; B="$DIR/backups/paper-$HAVE-$(date +%Y%m%d-%H%M%S).tar.gz"
  ( cd "$DIR/paper" && tar -czf "$B" --exclude='./logs' --exclude='./cache' --exclude='./paper.jar' . )
  chmod 600 "$B"; echo "Backup: $B ($(du -h "$B" | cut -f1))"
  rm -f "$DIR/paper/paper.jar"; rm -rf "$DIR/paper/cache"
fi
if [ ! -f "$DIR/paper/paper.jar" ]; then
  echo "Downloading Paper $MC_VERSION..."
  URL=$(curl -fsSL "https://fill.papermc.io/v3/projects/paper/versions/$MC_VERSION/builds" 2>/dev/null | \
    node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>{let b=JSON.parse(s);b=b.builds||b;b.sort((x,y)=>(y.id||0)-(x.id||0));console.log(b[0].downloads["server:default"].url)})' 2>/dev/null || true)
  [ -n "$URL" ] || URL="https://api.papermc.io/v2/projects/paper/versions/$MC_VERSION/builds/$PAPER_FALLBACK/downloads/paper-$MC_VERSION-$PAPER_FALLBACK.jar"
  curl -fsSL "$URL" -o "$DIR/paper/paper.jar"
fi
echo "$MC_VERSION" > "$DIR/paper/.panes-version"
echo "eula=true" > "$DIR/paper/eula.txt"
RCON_PASS_FILE="$DIR/rcon.pass"
[ -s "$RCON_PASS_FILE" ] || head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' > "$RCON_PASS_FILE"
chmod 600 "$RCON_PASS_FILE"
setprop() {   # set a server.properties value, keeping everything else
  f="$DIR/paper/server.properties"; touch "$f"
  if grep -q "^$1=" "$f"; then sed -i "s|^$1=.*|$1=$2|" "$f"; else echo "$1=$2" >> "$f"; fi
}
FIRST=0; [ -f "$DIR/paper/server.properties" ] || FIRST=1
setprop server-ip 127.0.0.1
setprop server-port 25566
setprop online-mode false
setprop enable-rcon true
setprop rcon.port 25575
setprop rcon.password "$(cat "$RCON_PASS_FILE")"
if [ "$FIRST" = 1 ]; then   # defaults for a new server; change them later in /opt/eaglermc/paper/server.properties
  setprop motd "Panes Minecraft"
  setprop max-players 50
  setprop view-distance 6
  setprop difficulty 2
  setprop spawn-protection 8
fi
# only accept players who come through BungeeCord (it forwards their real names and IPs)
if [ ! -f "$DIR/paper/spigot.yml" ]; then printf "settings:\n  bungeecord: true\n" > "$DIR/paper/spigot.yml"
else sed -i 's/^\(\s*bungeecord:\s*\)false/\1true/' "$DIR/paper/spigot.yml"; fi

# --- land claims: GriefPrevention3D (claim land with a golden shovel, /trust friends) ---
# A fork of GriefPrevention that runs on 1.8.8 through current versions. Its Bukkit classes are built for Java 8, which Paper runs on.
# Pinned to a version that was checked, with its checksum, since new builds come out every few days.
GP_VER=19.2.8
GP_SHA=80728f32f98cec75690d1d407d176bdf6ebc01567fbc95fe0e72586d7d17722c
mkdir -p "$DIR/paper/plugins"
if [ "$(sha256sum "$DIR/paper/plugins/GriefPrevention3D.jar" 2>/dev/null | cut -d' ' -f1)" != "$GP_SHA" ]; then
  echo "Downloading GriefPrevention3D $GP_VER (land claims)..."
  curl -fsSL "https://github.com/castledking/GriefPrevention3D/releases/download/v$GP_VER/GriefPrevention3D.jar" -o /tmp/eaglermc-gp.jar
  [ "$(sha256sum /tmp/eaglermc-gp.jar | cut -d' ' -f1)" = "$GP_SHA" ] || { echo "The GriefPrevention3D download wasn't the expected file. Stopping."; exit 1; }
  mv /tmp/eaglermc-gp.jar "$DIR/paper/plugins/GriefPrevention3D.jar"
fi

# --- 1.8 players on the 1.12.2 server: ViaVersion + ViaBackwards + ViaRewind translate between the versions ---
# The last releases that run on Java 8 (Paper 1.12.2's Java), pinned with their checksums.
via() {   # $1 = plugin, $2 = version, $3 = sha256
  if [ "$MC_VERSION" = 1.8.8 ]; then rm -f "$DIR/paper/plugins/$1.jar"; return; fi
  [ "$(sha256sum "$DIR/paper/plugins/$1.jar" 2>/dev/null | cut -d' ' -f1)" = "$3" ] && return
  echo "Downloading $1 $2 (lets 1.8 players join)..."
  curl -fsSL "https://github.com/ViaVersion/$1/releases/download/$2/$1-$2.jar" -o /tmp/eaglermc-via.jar
  [ "$(sha256sum /tmp/eaglermc-via.jar | cut -d' ' -f1)" = "$3" ] || { echo "The $1 download wasn't the expected file. Stopping."; exit 1; }
  mv /tmp/eaglermc-via.jar "$DIR/paper/plugins/$1.jar"
}
via ViaVersion 4.10.2 3c29485514775c748f6b0145101c8418a5a38f35064ffabb059df10691f49b17
via ViaBackwards 4.10.2 4733d8f3ab78008af6572eb7f80f29af8104f045bf5d8e1eb796fd68da91d001
via ViaRewind 3.1.2 4b7d9274176ebcd831f0dcf25b6697104fa7a3d74a3c0e6d91ea64b2f7562ecf

# --- BungeeCord + EaglerXServer ---
echo "Downloading BungeeCord and EaglerXServer..."
curl -fsSL https://ci.md-5.net/job/BungeeCord/lastSuccessfulBuild/artifact/bootstrap/target/BungeeCord.jar -o "$DIR/proxy/BungeeCord.jar.new" && mv "$DIR/proxy/BungeeCord.jar.new" "$DIR/proxy/BungeeCord.jar"
curl -fsSL https://github.com/lax1dude/eaglerxserver/releases/latest/download/EaglerXServer.jar -o "$DIR/proxy/plugins/EaglerXServer.jar.new" && mv "$DIR/proxy/plugins/EaglerXServer.jar.new" "$DIR/proxy/plugins/EaglerXServer.jar"
# PanesAuth: built against the BungeeCord and EaglerXServer jars just downloaded, plus the Panes ticket secret
echo "Building PanesAuth..."
B=$(mktemp -d); mkdir -p "$B/stubs" "$B/out"
# compile-only stand-ins for the BungeeCord API (not packaged; the real classes are used at runtime)
"$DIR/java21/bin/javac" --release 17 -nowarn -d "$B/stubs" $(find "$REPO/server/eaglermc/panesauth/stubs" -name '*.java')
"$DIR/java21/bin/javac" --release 17 -nowarn -cp "$B/stubs:$DIR/proxy/plugins/EaglerXServer.jar" -d "$B/out" "$REPO"/server/eaglermc/panesauth/src/panes/mcauth/*.java
cp "$REPO/server/eaglermc/panesauth/bungee.yml" "$B/out/"
"$DIR/java21/bin/jar" cf "$DIR/proxy/plugins/PanesAuth.jar" -C "$B/out" .
rm -rf "$B"
PANES_DATA=${PANES_DATA:-/opt/eaglercraft-saves/data}
if [ ! -s "$PANES_DATA/mc-ticket.secret" ]; then
  echo "The Panes server hasn't made its ticket secret yet; restarting it..."
  systemctl restart eaglercraft-saves 2>/dev/null || true; sleep 4
fi
[ -s "$PANES_DATA/mc-ticket.secret" ] || { echo "No $PANES_DATA/mc-ticket.secret. Update the Panes server first:  sudo cp server/server.js /opt/eaglercraft-saves/ && sudo systemctl restart eaglercraft-saves  (or set PANES_DATA)"; exit 1; }
mkdir -p "$DIR/proxy/plugins/PanesAuth"
cp "$PANES_DATA/mc-ticket.secret" "$DIR/proxy/plugins/PanesAuth/secret"
chmod 600 "$DIR/proxy/plugins/PanesAuth/secret"
# where PanesAuth checks passwords for players joining from other Eaglercraft clients (the Panes server)
echo "http://127.0.0.1:${PANES_PORT:-3100}" > "$DIR/proxy/plugins/PanesAuth/panes-url"

if [ ! -f "$DIR/proxy/config.yml" ]; then
cat > "$DIR/proxy/config.yml" <<'YML'
listeners:
- host: 127.0.0.1:25577
  query_port: 25577
  motd: '&aPanes Minecraft'
  max_players: 50
  force_default_server: true
  priorities:
  - main
  bind_local_address: true
  tab_list: GLOBAL_PING
  query_enabled: false
  proxy_protocol: false
  forced_hosts: {}
  ping_passthrough: false
  tab_size: 60
servers:
  main:
    motd: '&aPanes Minecraft'
    address: 127.0.0.1:25566
    restricted: false
online_mode: false
ip_forward: true
player_limit: -1
prevent_proxy_connections: false
connection_throttle: 4000
connection_throttle_limit: 3
timeout: 30000
network_compression_threshold: 256
log_commands: false
log_pings: false
permissions:
  default:
  - bungeecord.command.server
  - bungeecord.command.list
  admin:
  - bungeecord.command.alert
  - bungeecord.command.end
  - bungeecord.command.ip
  - bungeecord.command.reload
groups: {}
YML
fi
chown -R minecraft:minecraft "$DIR"

# --- services ---
# Java 8's default garbage collector stops the whole server for a second or more now and then, which freezes
# every player at once. These are the usual G1 settings for Minecraft servers (Aikar's flags), which keep
# pauses short. Every pause is logged to paper/logs/gc.log*, which server/eaglermc-doctor.sh reads.
mkdir -p "$DIR/paper/logs"
PAPER_JVM="-Xms$MC_RAM -Xmx$MC_RAM -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 \
-XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 \
-XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4 \
-XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 -XX:G1RSetUpdatingPauseTimePercent=5 \
-XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1 \
-Xloggc:logs/gc.log -XX:+PrintGCDetails -XX:+PrintGCDateStamps -XX:+PrintGCApplicationStoppedTime \
-XX:+UseGCLogFileRotation -XX:NumberOfGCLogFiles=5 -XX:GCLogFileSize=10M"
MEM_MB=$(awk '/MemTotal/ {print int($2/1024)}' /proc/meminfo)
RAM_MB=$(echo "$MC_RAM" | awk '/G$/ {print int($0)*1024; next} {print int($0)}')
[ "$MEM_MB" -gt $((RAM_MB + 1536)) ] || echo "WARNING: this machine has ${MEM_MB} MB of memory and Paper gets $MC_RAM plus the proxy and your other services. If it runs short the server will stall; try MC_RAM=1G."
cat > /etc/systemd/system/eaglermc-paper.service <<UNIT
[Unit]
Description=Panes Eaglercraft server: Paper
After=network.target

[Service]
User=minecraft
WorkingDirectory=$DIR/paper
ExecStart=$DIR/java8/bin/java $PAPER_JVM -jar paper.jar nogui
ExecStop=/usr/local/bin/mc stop
TimeoutStopSec=60
Restart=always
RestartSec=5

[Install]
WantedBy=multi-user.target
UNIT
cat > /etc/systemd/system/eaglermc-proxy.service <<UNIT
[Unit]
Description=Panes Eaglercraft server: BungeeCord + EaglerXServer
After=network.target eaglermc-paper.service

[Service]
User=minecraft
WorkingDirectory=$DIR/proxy
ExecStart=$DIR/java21/bin/java -Xms128M -Xmx512M -jar BungeeCord.jar
Restart=always
RestartSec=5

[Install]
WantedBy=multi-user.target
UNIT
install -m 755 "$REPO/server/eaglermc/mc.js" /usr/local/lib/eaglermc-rcon.js
NODE=$(command -v node || echo /usr/bin/node)
printf '#!/bin/sh\n# Run a Minecraft console command on the Panes Eaglercraft server, e.g.  sudo mc op Steve\nexec %s /usr/local/lib/eaglermc-rcon.js "$@"\n' "$NODE" > /usr/local/bin/mc
chmod 755 /usr/local/bin/mc
systemctl daemon-reload
systemctl enable eaglermc-paper eaglermc-proxy >/dev/null 2>&1

# --- EaglerXServer settings: it writes its config on first start, then we point it at our listener ---
CONF="$DIR/proxy/plugins/EaglercraftXServer"
if ! grep -Rqs "inject_address.*127.0.0.1:25577" "$CONF" 2>/dev/null; then
  echo "Starting BungeeCord once so EaglerXServer writes its settings..."
  systemctl restart eaglermc-proxy
  i=0; while [ $i -lt 90 ] && ! grep -Rqs "inject_address" "$CONF" 2>/dev/null; do sleep 1; i=$((i+1)); done
  sleep 3; systemctl stop eaglermc-proxy
fi
FILES=$(grep -Rls "inject_address\|forward_ip" "$CONF" 2>/dev/null || true)
[ -n "$FILES" ] || { echo "EaglerXServer didn't write its settings to $CONF. Check: journalctl -u eaglermc-proxy -n 80"; exit 1; }
for f in $FILES; do
  sed -i -E \
    -e "s/(inject_address[\"']?[[:space:]]*[:=][[:space:]]*)[\"']?[^\"'[:space:],]+[\"']?/\1\"127.0.0.1:25577\"/" \
    -e "s/(forward_ip[\"']?[[:space:]]*[:=][[:space:]]*)false/\1true/" \
    -e "s/An EaglercraftX server/Panes Minecraft/" "$f"
done
grep -Rqs "inject_address.*127.0.0.1:25577" "$CONF" || echo "WARNING: couldn't set inject_address in $CONF; set it to 127.0.0.1:25577 by hand."
grep -RqsE "forward_ip[\"']?[[:space:]]*[:=][[:space:]]*true" "$CONF" || echo "WARNING: couldn't turn on forward_ip in $CONF; turn it on by hand (header X-Real-IP)."
# the isEaglerPlayer profile property is known to crash ViaVersion; every player here uses Eaglercraft anyway
for f in $(grep -Rls "enable_is_eagler_player_property" "$CONF" 2>/dev/null); do
  sed -i -E "s/(enable_is_eagler_player_property[\"']?[[:space:]]*[:=][[:space:]]*)true/\1false/" "$f"
done
# password sign-in for players not coming from Mist (PanesAuth handles EaglerXServer's authentication events)
for f in $(grep -Rls "enable_authentication_events" "$CONF" 2>/dev/null); do
  sed -i -E "s/(enable_authentication_events[\"']?[[:space:]]*[:=][[:space:]]*)false/\1true/" "$f"
done
grep -RqsE "enable_authentication_events[\"']?[[:space:]]*[:=][[:space:]]*true" "$CONF" || echo "WARNING: couldn't turn on enable_authentication_events in $CONF, so only players coming from Mist can join. Turn it on by hand."
chown -R minecraft:minecraft "$DIR"

# --- nginx: wss://<domain>/mc -> EaglerXServer, passing the player's real IP (Cloudflare's header when present) ---
cat > /etc/nginx/conf.d/eaglermc-ip.conf <<'NGX'
map $http_cf_connecting_ip $eaglermc_real_ip { "" $remote_addr; default $http_cf_connecting_ip; }
NGX
cat > /etc/nginx/snippets/eaglermc.conf <<'NGX'
location = /mc {
  # the Panes ticket arrives as ?t=...; PanesAuth reads it from this header, and it stays out of the logs
  set $panes_ticket $arg_t;
  set $args "";
  access_log off;
  proxy_set_header Authorization "Panes $panes_ticket";
  proxy_pass http://127.0.0.1:25577/;
  proxy_http_version 1.1;
  proxy_set_header Upgrade $http_upgrade;
  proxy_set_header Connection "upgrade";
  proxy_set_header Host $host;
  proxy_set_header X-Real-IP $eaglermc_real_ip;
  proxy_read_timeout 3600s;
  proxy_send_timeout 3600s;
  proxy_buffering off;
}
NGX
F=$(grep -Rl "3100" /etc/nginx/sites-enabled/ | head -1)
grep -q "snippets/eaglermc.conf" "$F" || sed -i --follow-symlinks '0,/location \/ {/s//include snippets\/eaglermc.conf;\n    location \/ {/' "$F"
nginx -t && systemctl reload nginx

systemctl restart eaglermc-paper
echo "Waiting for Paper to start (the first start downloads and patches the vanilla server, about a minute)..."
i=0; while [ $i -lt 240 ] && ! journalctl -u eaglermc-paper --since "-5min" -o cat | grep -q 'Done ('; do sleep 2; i=$((i+2)); done
systemctl restart eaglermc-proxy
sleep 4
systemctl is-active eaglermc-paper eaglermc-proxy

# --- claim blocks: everyone starts with 9 chunks (9 x 16 x 16 = 2304 blocks; MC_CLAIM_BLOCKS to change) ---
# Applied once per amount: GriefPrevention's starting amount for new players, then everyone who already joined
# (from Paper's usercache.json) is set to it too, since the starting amount only counts for first joins.
CLAIM_BLOCKS=${MC_CLAIM_BLOCKS:-2304}
GPC="$DIR/paper/plugins/GriefPreventionData/config.yml"
if [ -f "$GPC" ] && [ "$(cat "$DIR/claim-blocks.applied" 2>/dev/null)" != "$CLAIM_BLOCKS" ]; then
  if grep -q "InitialBlocks:" "$GPC"; then
    sed -i "s/^\(\s*InitialBlocks:\s*\).*/\1$CLAIM_BLOCKS/" "$GPC"; chown minecraft:minecraft "$GPC"
    /usr/local/bin/mc gpreload >/dev/null 2>&1 || true
    n=0
    for name in $(grep -o '"name" *: *"[A-Za-z0-9_]*"' "$DIR/paper/usercache.json" 2>/dev/null | sed 's/.*"\([A-Za-z0-9_]*\)"$/\1/' | sort -u); do
      /usr/local/bin/mc setaccruedclaimblocks "$name" "$CLAIM_BLOCKS" >/dev/null 2>&1 && n=$((n+1))
    done
    echo "$CLAIM_BLOCKS" > "$DIR/claim-blocks.applied"
    echo "Land claims: everyone starts with $CLAIM_BLOCKS claim blocks ($((CLAIM_BLOCKS / 256)) chunks); set $n existing player(s) to it."
  else
    echo "Couldn't find InitialBlocks in $GPC, so claim blocks are unchanged."
  fi
fi
# --- the rest of the network: hub (game menu), Bedwars and SkyBlock (NO_NETWORK=1 to skip) ---
if [ "$NO_NETWORK" != 1 ] && [ "$MC_VERSION" = 1.12.2 ]; then sh "$REPO/server/eaglermc-network.sh"; fi
echo
echo "Done: Paper $MC_VERSION. Eaglercraft 1.12 and 1.8.8 players join from Mist (Panes Minecraft is in their Multiplayer list) as their Panes name, or from any Eaglercraft client with their Panes password."
journalctl -u eaglermc-proxy --since "-2min" -o cat | grep -i "panesauth" | tail -3
journalctl -u eaglermc-paper --since "-6min" -o cat | grep -iE "Enabling GriefPrevention|GriefPrevention.*(error|exception)" | tail -3
echo "Lag or freezes?  sudo sh server/eaglermc-doctor.sh"
echo "Console commands:  sudo mc <command>   e.g.  sudo mc list   |  logs: journalctl -u eaglermc-paper -f"
