#!/bin/sh
# Finds out why Panes Minecraft lags or freezes. Run it soon after a freeze, as root:
#   sudo sh server/eaglermc-doctor.sh          (looks at the last 3 hours; HOURS=12 to look further back)
DIR=${EAGLERMC_DIR:-/opt/eaglermc}
H=${HOURS:-3}
SINCE=$(date -d "-$H hours" +%Y-%m-%dT%H:%M:%S)
LOG="$DIR/paper/logs/latest.log"
[ "$(id -u)" = 0 ] || { echo "Run as root: sudo sh $0"; exit 1; }

echo "== Machine =="
echo "CPU cores: $(nproc)    load (1, 5, 15 min): $(cut -d' ' -f1-3 /proc/loadavg)"
free -m | awk 'NR==1 || /Mem|Swap/'
SWAP_USED=$(free -m | awk '/Swap/ {print $3+0}')
STEAL=$(top -bn2 -d1 | awk -F, '/Cpu\(s\)/ {for (i=1;i<=NF;i++) if ($i ~ / st/) {gsub(/[^0-9.]/,"",$i); s=$i}} END {print s+0}')
echo "CPU stolen by the host: ${STEAL}%"

echo; echo "== Programs killed for lack of memory (last ${H}h) =="
OOM=$(journalctl -k --since "-${H}h" -o cat 2>/dev/null | grep -i "killed process" | tail -5)
[ -n "$OOM" ] && echo "$OOM" || echo "none"

echo; echo "== Services =="
for s in eaglermc-paper eaglermc-proxy cloudflared; do
  systemctl list-unit-files "$s.service" >/dev/null 2>&1 || continue
  st=$(systemctl show "$s" -p ActiveState --value); r=$(systemctl show "$s" -p NRestarts --value)
  since=$(systemctl show "$s" -p ActiveEnterTimestamp --value)
  mem=$(systemctl show "$s" -p MemoryCurrent --value); case "$mem" in ''|*[!0-9]*) mem="?";; *) mem="$((mem/1048576)) MB";; esac
  echo "$s: $st since $since, restarted $r times, using $mem"
done
JAVA_FLAGS=$(systemctl show eaglermc-paper -p ExecStart --value)
echo "$JAVA_FLAGS" | grep -q UseG1GC || echo "Paper is still on the old memory settings. Re-run: sudo sh server/eaglermc-setup.sh"

echo; echo "== Paper ticks per second (20 is perfect) =="
T=$(timeout 10 /usr/local/bin/mc tps 2>&1) && echo "$T" | sed 's/§.//g' || echo "couldn't ask Paper (is it running?)"

echo; echo "== 'Can't keep up' warnings in Paper's logs, last ${H}h (server fell behind) =="
# latest.log plus the logs Paper archived when it restarted in that time (each log file is one Paper run)
LAG=0
OLD=$(find "$DIR/paper/logs" -name '*.log.gz' -mmin -$((H * 60)) 2>/dev/null | sort)
LINES=$( { for f in $OLD; do zcat "$f" 2>/dev/null | sed "s|^|$(basename "$f" .log.gz) |"; done; [ -f "$LOG" ] && sed 's|^|now |' "$LOG"; } | grep "Can't keep up")
if [ -n "$LINES" ]; then
  LAG=$(echo "$LINES" | wc -l)
  echo "$LINES" | tail -8 | sed -E 's/Did the system time change, or is the server overloaded\? //'
fi
echo "$LAG warning(s)   (lines starting \"now\" are from the current run, the others from the archived log named)"

echo; echo "== Freezes from Java memory cleanup (pauses of 0.3s or more, last ${H}h) =="
GC_FILES=$(ls "$DIR"/paper/logs/gc.log* 2>/dev/null)
GC=0; GCMAX=0
if [ -n "$GC_FILES" ]; then
  OUT=$(cat $GC_FILES | awk -v since="$SINCE" '
    /Total time for which application threads were stopped/ {
      t = substr($1, 1, 19); if (t < since) next
      match($0, /stopped: [0-9.]+/); s = substr($0, RSTART + 9, RLENGTH - 9) + 0
      if (s > max) max = s
      if (s >= 0.3) { n++; last[n % 8] = t "  " s "s" }
    }
    END { for (i = (n > 8 ? n - 7 : 1); i <= n; i++) print last[i % 8]; printf "COUNT %d MAX %.2f\n", n, max }')
  echo "$OUT" | grep -v '^COUNT'
  GC=$(echo "$OUT" | awk '/^COUNT/ {print $2}'); GCMAX=$(echo "$OUT" | awk '/^COUNT/ {print $4}')
  echo "$GC pauses; the longest was ${GCMAX}s"
else
  echo "no pause log yet (it starts once the server runs on the new settings from eaglermc-setup.sh)"
fi

if systemctl list-unit-files cloudflared.service >/dev/null 2>&1; then
  echo; echo "== Cloudflare tunnel problems (last ${H}h) =="
  # "context canceled" just means a visitor closed a page or a long poll was cut off by its own browser: not a tunnel fault
  CF=$(journalctl -u cloudflared --since "-${H}h" -o cat 2>/dev/null | grep -Ei "ERR|error|failed|retrying" | grep -v "context canceled")
  [ -n "$CF" ] && { echo "$CF" | tail -5; CFN=$(echo "$CF" | wc -l); } || { echo "none"; CFN=0; }
fi

echo; echo "== What it looks like =="
FOUND=0
[ -n "$OOM" ] && { echo "* The machine ran out of memory and killed programs. Give Paper less (MC_RAM=1G sudo -E sh server/eaglermc-setup.sh) or add memory."; FOUND=1; }
[ "${SWAP_USED:-0}" -gt 300 ] && { echo "* ${SWAP_USED} MB of swap in use: the machine is short of memory, and anything swapped out stalls when it's needed. Lower MC_RAM or add memory."; FOUND=1; }
[ "$(awk -v s="$STEAL" 'BEGIN {print (s > 10)}')" = 1 ] && { echo "* The host is taking ${STEAL}% of the CPU (other customers on the same machine). That's on the hosting side."; FOUND=1; }
[ "${GC:-0}" -gt 0 ] && { echo "* Java memory cleanup froze the server for 0.3s or more $GC time(s) (up to ${GCMAX}s). If this keeps happening on the new settings, send me this output."; FOUND=1; }
[ "$LAG" -gt 0 ] && [ "${GC:-0}" = 0 ] && { echo "* Paper fell behind $LAG time(s) without logged memory-cleanup pauses (no pause log before the new settings, so older warnings may still be cleanup). If it happens on the new settings: it's short of CPU, usually from generating new terrain as players explore. Pre-generating the world fixes that."; FOUND=1; }
[ "${CFN:-0}" -gt 0 ] && { echo "* The Cloudflare tunnel logged $CFN problems; a tunnel hiccup freezes everyone at once even when the server is fine."; FOUND=1; }
[ "$FOUND" = 0 ] && echo "* Nothing on the server side. If it froze within the last ${H}h, the stall was probably on the network path (Cloudflare or the players' connections)."
exit 0
