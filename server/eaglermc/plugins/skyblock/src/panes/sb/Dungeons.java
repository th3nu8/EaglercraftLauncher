package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * The Catacombs: instanced dungeon floors 1-7. Each run builds a fresh grid of rooms: mob rooms (some hold
 * Wither Keys), secret chests, a lever puzzle, a fairy room, and the blood room, whose waves open the way to the
 * floor boss. Score (skill, exploration, speed) decides the rank and the reward chests.
 */
public final class Dungeons implements Listener {
    public static World w;
    static final String[] CLASSES = {"HEALER", "MAGE", "BERSERK", "ARCHER", "TANK"};
    static final int[] FLOOR_REQ = {0, 2, 5, 9, 14, 19, 24};
    static final String[] THEME = {"Cryptkeeper", "Scarlet", "Clockwork", "Thornwarden", "Hollow", "Colossus", "Withered"};
    static final String[] BOSS_NAME = {"The Gravekeeper", "Scarlet Duchess", "The Tinkerer", "Thornwarden", "Lord Hollow", "The Colossus", "The Withered King"};
    static final EntityType[] BOSS_TYPE = {EntityType.ZOMBIE, EntityType.WITCH, EntityType.IRON_GOLEM, EntityType.VINDICATOR, EntityType.WITHER_SKELETON, EntityType.IRON_GOLEM, EntityType.WITHER};
    static final int R = 31;   // room size

    // ---------------------------------------------------------------- parties

    public static final class Party { public UUID leader; public final List<UUID> members = new ArrayList<>(); }
    static final Map<UUID, Party> PARTY = new HashMap<>();
    static final Map<UUID, UUID> INVITES = new HashMap<>();

    public static Party party(Player p) { return PARTY.get(p.getUniqueId()); }

    public static void partyCmd(Player p, String[] a) {
        if (a.length == 0) { p.sendMessage(ChatColor.YELLOW + "/party invite <name>, /party accept <name>, /party leave, /party list"); return; }
        Party pt = party(p);
        switch (a[0].toLowerCase()) {
            case "invite": {
                if (a.length < 2) return;
                Player o = Bukkit.getPlayer(a[1]);
                if (o == null || o == p) { U.no(p, "That player isn't on SkyBlock."); return; }
                if (pt == null) { pt = new Party(); pt.leader = p.getUniqueId(); pt.members.add(p.getUniqueId()); PARTY.put(p.getUniqueId(), pt); }
                if (!pt.leader.equals(p.getUniqueId())) { U.no(p, "Only the party leader can invite."); return; }
                if (pt.members.size() >= 5) { U.no(p, "Parties are up to 5 players."); return; }
                INVITES.put(o.getUniqueId(), p.getUniqueId());
                o.sendMessage(ChatColor.BLUE + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
                o.sendMessage(ChatColor.YELLOW + p.getName() + ChatColor.GOLD + " invited you to their party! Type " + ChatColor.GREEN + "/party accept " + p.getName());
                o.sendMessage(ChatColor.BLUE + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
                p.sendMessage(ChatColor.GREEN + "Invited " + o.getName() + ".");
                break;
            }
            case "accept": {
                UUID from = INVITES.remove(p.getUniqueId());
                Party target = from == null ? null : PARTY.get(from);
                if (target == null) { U.no(p, "You don't have a party invite."); return; }
                if (pt != null) leave(p);
                target.members.add(p.getUniqueId());
                PARTY.put(p.getUniqueId(), target);
                for (UUID u : target.members) { Player m = Bukkit.getPlayer(u); if (m != null) m.sendMessage(ChatColor.YELLOW + p.getName() + ChatColor.GREEN + " joined the party."); }
                break;
            }
            case "leave": case "disband": leave(p); break;
            case "list": {
                if (pt == null) { p.sendMessage(ChatColor.GRAY + "You're not in a party."); return; }
                StringBuilder b = new StringBuilder();
                for (UUID u : pt.members) { Player m = Bukkit.getPlayer(u); b.append(m == null ? "?" : m.getName()).append(u.equals(pt.leader) ? " (leader)" : "").append("  "); }
                p.sendMessage(ChatColor.BLUE + "Party: " + ChatColor.WHITE + b);
                break;
            }
        }
    }

    public static void leave(Player p) {
        Party pt = PARTY.remove(p.getUniqueId());
        if (pt == null) return;
        pt.members.remove(p.getUniqueId());
        for (UUID u : pt.members) { Player m = Bukkit.getPlayer(u); if (m != null) m.sendMessage(ChatColor.YELLOW + p.getName() + ChatColor.RED + " left the party."); }
        if (pt.leader.equals(p.getUniqueId()) && !pt.members.isEmpty()) pt.leader = pt.members.get(0);
        if (pt.members.size() <= 1) for (UUID u : new ArrayList<>(pt.members)) PARTY.remove(u);
        p.sendMessage(ChatColor.GRAY + "You left the party.");
    }

    // ---------------------------------------------------------------- runs

    static final class Room {
        int gx, gz; String type = "MOB"; boolean entered, cleared, key; final Set<UUID> mobs = new HashSet<>();
        final List<Location> levers = new ArrayList<>(); int pulled; long puzzleStart;
    }
    static final class Run {
        String id; int floor, slot, n; final List<UUID> players = new ArrayList<>();
        int ox, oz, keys, deaths, secrets, secretsTotal, wave; boolean bloodKey, bloodOpen, bloodDone, bossUp, over;
        Room[][] grid; final Set<String> doors = new HashSet<>(), witherDoors = new HashSet<>(); String bloodDoor;
        long start = System.currentTimeMillis();
        final Set<Location> chests = new HashSet<>();
        Location entrance, arena;
        Mobs.Mob boss;
    }
    static final Map<String, Run> RUNS = new HashMap<>();
    static final Map<UUID, Run> IN = new HashMap<>();
    static int nextSlot;

    public static boolean isDungeonWorld(World x) { return x != null && x == w; }
    public static boolean inDungeon(Player p) { return IN.containsKey(p.getUniqueId()); }

    public static void init() {
        w = Bukkit.getWorld("sb_dungeons");
        if (w == null) w = Bukkit.createWorld(new WorldCreator("sb_dungeons").generator(new EmptyGen()).generateStructures(false));
        w.setGameRuleValue("doMobSpawning", "false"); w.setGameRuleValue("keepInventory", "true"); w.setGameRuleValue("doDaylightCycle", "false");
        w.setGameRuleValue("mobGriefing", "false"); w.setGameRuleValue("announceAdvancements", "false");
        w.setTime(18000);
        Bukkit.getScheduler().runTaskTimer(SB.p, Dungeons::tick, 20, 20);
    }

    public static void menu(Player p) {
        Profile pr = Data.get(p);
        Gui g = new Gui("The Catacombs", 6);
        g.set(4, U.icon(Material.SKULL_ITEM, 1, "&cThe Catacombs", "&7Catacombs Level: &c" + pr.cata(), "&7Class: &a" + U.title(pr.dClass), "",
                "&7Play with a party: &e/party invite <name>", "&7The leader picks the floor."));
        Material[] ci = {Material.POTION, Material.BLAZE_ROD, Material.IRON_SWORD, Material.BOW, Material.LEATHER_CHESTPLATE};
        String[] cd = {"Heals the party; better regeneration.", "More Intelligence and ability damage.", "More Strength and melee damage.", "More Crit Damage with bows.", "More Health and Defense."};
        for (int i = 0; i < 5; i++) {
            final String c = CLASSES[i];
            double cx = pr.classXp.getOrDefault(c, 0.0);
            g.set(19 + i, U.icon(ci[i], 0, (c.equals(pr.dClass) ? "&a&l" : "&a") + U.title(c), "&7" + cd[i], "&7Level: &e" + Skills.cataLevel(cx), "", c.equals(pr.dClass) ? "&aSelected" : "&eClick to select!"),
                    e -> { pr.dClass = c; menu(p); });
        }
        for (int f = 1; f <= 7; f++) {
            final int fl = f;
            boolean ok = pr.cata() >= FLOOR_REQ[f - 1];
            g.set(36 + f, U.icon(ok ? Material.SKULL_ITEM : Material.BARRIER, ok ? 0 : 0, (ok ? "&c" : "&8") + "Floor " + U.roman(f) + " - " + BOSS_NAME[f - 1],
                    "&7Requires Catacombs " + FLOOR_REQ[f - 1], "&7Completed: &e" + pr.floorsDone.getOrDefault(String.valueOf(f), 0) + " times", "", ok ? "&eClick to start!" : "&cLocked"), e -> {
                if (!ok) { U.no(p, "You need Catacombs " + FLOOR_REQ[fl - 1] + "."); return; }
                p.closeInventory();
                start(p, fl);
            });
        }
        g.close(49);
        g.fill();
        g.open(p);
    }

    static void start(Player leader, int floor) {
        Party pt = party(leader);
        List<Player> ps = new ArrayList<>();
        if (pt != null) {
            if (!pt.leader.equals(leader.getUniqueId())) { U.no(leader, "Only the party leader can start a dungeon."); return; }
            for (UUID u : pt.members) { Player m = Bukkit.getPlayer(u); if (m != null && !inDungeon(m)) ps.add(m); }
        } else ps.add(leader);
        for (Player m : ps) if (Data.get(m).cata() < FLOOR_REQ[floor - 1]) { U.no(leader, m.getName() + " needs Catacombs " + FLOOR_REQ[floor - 1] + " for this floor."); return; }
        Run r = new Run();
        r.id = UUID.randomUUID().toString().substring(0, 8); r.floor = floor; r.slot = nextSlot++ % 60; r.n = floor <= 2 ? 4 : floor <= 5 ? 5 : 6;
        r.ox = r.slot * 1200; r.oz = 0;
        for (Player m : ps) { r.players.add(m.getUniqueId()); IN.put(m.getUniqueId(), r); m.sendMessage(ChatColor.RED + "Entering The Catacombs, Floor " + U.roman(floor) + "..."); }
        RUNS.put(r.id, r);
        build(r);
        for (Player m : ps) { m.teleport(r.entrance); m.setGameMode(GameMode.SURVIVAL); Stats.St st = Stats.of(m); st.hp = st.maxHp(); Stats.refresh(m); }
        for (Player m : ps) {
            m.sendTitle(ChatColor.RED + "Floor " + U.roman(floor), ChatColor.GRAY + "Find the Wither Keys, open the Blood Room, defeat " + BOSS_NAME[floor - 1], 10, 70, 20);
            m.sendMessage(ChatColor.GRAY + "Clear rooms, open secret chests, pull every lever in the puzzle room. Coal doors need a Wither Key; the red door needs the Blood Key.");
        }
    }

    static Location roomCenter(Run r, int gx, int gz) { return new Location(w, r.ox + gx * R + R / 2 + 0.5, 61, r.oz + gz * R + R / 2 + 0.5); }

    static String edge(int ax, int az, int bx, int bz) { return ax < bx || ax == bx && az < bz ? ax + "," + az + ">" + bx + "," + bz : bx + "," + bz + ">" + ax + "," + az; }

    @SuppressWarnings("deprecation")
    static void build(Run r) {
        int n = r.n;
        Random rnd = new Random();
        r.grid = new Room[n][n];
        for (int x = 0; x < n; x++) for (int z = 0; z < n; z++) { r.grid[x][z] = new Room(); r.grid[x][z].gx = x; r.grid[x][z].gz = z; }
        // maze of connections (random DFS) plus a few extra loops
        boolean[][] seen = new boolean[n][n];
        Deque<int[]> st = new ArrayDeque<>();
        st.push(new int[]{0, 0}); seen[0][0] = true;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!st.isEmpty()) {
            int[] c = st.peek();
            List<int[]> next = new ArrayList<>();
            for (int[] d : dirs) { int x = c[0] + d[0], z = c[1] + d[1]; if (x >= 0 && z >= 0 && x < n && z < n && !seen[x][z]) next.add(new int[]{x, z}); }
            if (next.isEmpty()) { st.pop(); continue; }
            int[] t = next.get(rnd.nextInt(next.size()));
            seen[t[0]][t[1]] = true;
            r.doors.add(edge(c[0], c[1], t[0], t[1]));
            st.push(t);
        }
        for (int k = 0; k < n; k++) { int x = rnd.nextInt(n - 1), z = rnd.nextInt(n); r.doors.add(edge(x, z, x + 1, z)); }
        // distances from the entrance; the farthest room is the blood room
        int[][] dist = new int[n][n];
        for (int[] row : dist) Arrays.fill(row, -1);
        Map<String, String> parent = new HashMap<>();
        Deque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{0, 0}); dist[0][0] = 0;
        int[] far = {0, 0};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] d : dirs) {
                int x = c[0] + d[0], z = c[1] + d[1];
                if (x < 0 || z < 0 || x >= n || z >= n || dist[x][z] >= 0 || !r.doors.contains(edge(c[0], c[1], x, z))) continue;
                dist[x][z] = dist[c[0]][c[1]] + 1; parent.put(x + "," + z, c[0] + "," + c[1]);
                if (dist[x][z] > dist[far[0]][far[1]]) far = new int[]{x, z};
                q.add(new int[]{x, z});
            }
        }
        r.grid[0][0].type = "ENTRANCE";
        r.grid[far[0]][far[1]].type = "BLOOD";
        // the path from the entrance to the blood room gets the locked doors
        List<String> path = new ArrayList<>();
        String cur = far[0] + "," + far[1];
        while (parent.containsKey(cur)) { String par = parent.get(cur); String[] a = cur.split(","), b = par.split(","); path.add(edge(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(b[0]), Integer.parseInt(b[1]))); cur = par; }
        r.bloodDoor = path.isEmpty() ? null : path.get(0);
        int wd = Math.min(path.size() - 1, 1 + r.floor / 2);
        for (int i = 1; i <= wd; i++) r.witherDoors.add(path.get(path.size() - i));
        List<Room> others = new ArrayList<>();
        for (Room[] row : r.grid) for (Room rm : row) if (rm.type.equals("MOB")) others.add(rm);
        Collections.shuffle(others, rnd);
        if (others.size() > 3) { others.get(0).type = "PUZZLE"; others.get(1).type = "FAIRY"; others.get(2).type = "TRAP"; }
        // wither keys sit in mob rooms reachable before the doors they open (rooms closer to the entrance)
        List<Room> keyRooms = new ArrayList<>();
        for (Room rm : others) if (rm.type.equals("MOB") || rm.type.equals("TRAP")) keyRooms.add(rm);
        keyRooms.sort(Comparator.comparingInt(rm -> dist[rm.gx][rm.gz]));
        for (int i = 0; i < wd + 1 && i < keyRooms.size(); i++) keyRooms.get(i).key = true;   // one extra key is the blood key
        // build blocks
        int y = 60;
        for (int gx = 0; gx < n; gx++) for (int gz = 0; gz < n; gz++) {
            Room rm = r.grid[gx][gz];
            int x0 = r.ox + gx * R, z0 = r.oz + gz * R;
            Material wall = rm.type.equals("BLOOD") ? Material.NETHER_BRICK : Material.SMOOTH_BRICK;
            for (int dx = 0; dx < R; dx++) for (int dz = 0; dz < R; dz++) {
                boolean edgeB = dx == 0 || dz == 0 || dx == R - 1 || dz == R - 1;
                World2.set(w, x0 + dx, y, z0 + dz, rm.type.equals("BLOOD") ? Material.NETHERRACK : Material.SMOOTH_BRICK, rm.type.equals("BLOOD") ? 0 : rnd.nextInt(3));
                World2.set(w, x0 + dx, y + 9, z0 + dz, wall, 0);
                for (int k = 1; k <= 8; k++) World2.set(w, x0 + dx, y + k, z0 + dz, edgeB ? wall : Material.AIR, edgeB && wall == Material.SMOOTH_BRICK ? rnd.nextInt(3) : 0);
                if (!edgeB && dx % 6 == 3 && dz % 6 == 3) World2.set(w, x0 + dx, y + 9, z0 + dz, Material.GLOWSTONE, 0);
            }
            // decoration
            for (int k = 0; k < 6; k++) {
                int dx = 4 + rnd.nextInt(R - 8), dz = 4 + rnd.nextInt(R - 8);
                if (Math.abs(dx - R / 2) < 4 && Math.abs(dz - R / 2) < 4) continue;
                if (rnd.nextBoolean()) for (int h = 1; h <= 8; h++) World2.set(w, x0 + dx, y + h, z0 + dz, Material.SMOOTH_BRICK, 3);
                else { World2.set(w, x0 + dx, y + 1, z0 + dz, Material.LOG, 0); World2.set(w, x0 + dx, y + 2, z0 + dz, Material.WEB, 0); }
            }
            if (rm.type.equals("TRAP")) for (int k = 0; k < 5; k++) { int dx = 5 + rnd.nextInt(R - 10), dz = 5 + rnd.nextInt(R - 10); for (int a = 0; a < 3; a++) for (int b = 0; b < 3; b++) World2.set(w, x0 + dx + a, y, z0 + dz + b, Material.STATIONARY_LAVA, 0); }
            if (rm.type.equals("FAIRY")) { World2.set(w, x0 + R / 2, y + 1, z0 + R / 2, Material.RED_ROSE, 0); for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) World2.set(w, x0 + R / 2 + a, y, z0 + R / 2 + b, Material.GRASS, 0); }
            if (rm.type.equals("PUZZLE")) {
                for (int k = 0; k < 5; k++) {
                    int dx = 3 + rnd.nextInt(R - 6), dz = 3 + rnd.nextInt(R - 6);
                    World2.set(w, x0 + dx, y + 1, z0 + dz, Material.SMOOTH_BRICK, 0);
                    Block lv = w.getBlockAt(x0 + dx, y + 2, z0 + dz);
                    lv.setType(Material.LEVER, false); lv.setData((byte) 5, false);
                    rm.levers.add(lv.getLocation());
                }
            }
            // secret chests in some rooms
            if ((rm.type.equals("MOB") || rm.type.equals("TRAP")) && rnd.nextInt(3) > 0) {
                int dx = 2 + rnd.nextInt(R - 4), dz = rnd.nextBoolean() ? 1 : R - 2;
                Block c = w.getBlockAt(x0 + dx, y + 1, z0 + dz);
                c.setType(Material.CHEST, false);
                r.chests.add(c.getLocation());
                r.secretsTotal++;
            }
        }
        // doors
        for (String e : r.doors) {
            String[] ab = e.split(">"), a = ab[0].split(","), b = ab[1].split(",");
            int ax = Integer.parseInt(a[0]), az = Integer.parseInt(a[1]), bx = Integer.parseInt(b[0]), bz = Integer.parseInt(b[1]);
            Material fillM = r.witherDoors.contains(e) ? Material.COAL_BLOCK : e.equals(r.bloodDoor) ? Material.STAINED_CLAY : Material.AIR;
            int d = e.equals(r.bloodDoor) ? 14 : 0;
            if (ax != bx) { int x = r.ox + bx * R; int zc = r.oz + az * R + R / 2; for (int k = 1; k <= 4; k++) for (int s = -1; s <= 1; s++) { World2.set(w, x, 60 + k, zc + s, fillM, d); World2.set(w, x - 1, 60 + k, zc + s, fillM, d); } }
            else { int z = r.oz + bz * R; int xc = r.ox + ax * R + R / 2; for (int k = 1; k <= 4; k++) for (int s = -1; s <= 1; s++) { World2.set(w, xc + s, 60 + k, z, fillM, d); World2.set(w, xc + s, 60 + k, z - 1, fillM, d); } }
        }
        r.entrance = roomCenter(r, 0, 0);
        // boss arena to the side
        int ax0 = r.ox, az0 = r.oz - 60;
        for (int dx = 0; dx < 45; dx++) for (int dz = 0; dz < 45; dz++) {
            boolean edgeB = dx == 0 || dz == 0 || dx == 44 || dz == 44;
            World2.set(w, ax0 + dx, y, az0 + dz, r.floor >= 5 ? Material.OBSIDIAN : Material.SMOOTH_BRICK, 0);
            for (int k = 1; k <= 14; k++) World2.set(w, ax0 + dx, y + k, az0 + dz, edgeB ? Material.SMOOTH_BRICK : Material.AIR, edgeB ? 2 : 0);
            World2.set(w, ax0 + dx, y + 15, az0 + dz, dx % 8 == 4 && dz % 8 == 4 ? Material.GLOWSTONE : Material.SMOOTH_BRICK, 0);
        }
        r.arena = new Location(w, ax0 + 22.5, y + 1, az0 + 8.5);
    }

    static Room roomAt(Run r, Location l) {
        int gx = (int) Math.floor((l.getX() - r.ox) / R), gz = (int) Math.floor((l.getZ() - r.oz) / R);
        if (gx < 0 || gz < 0 || gx >= r.n || gz >= r.n || l.getY() < 55) return null;
        return r.grid[gx][gz];
    }

    // ---------------------------------------------------------------- mobs

    static Mobs.Def mobDef(Run r, boolean strong) {
        int f = r.floor;
        double hp = 300 * Math.pow(2.2, f - 1) * (strong ? 3 : 1) * (1 + 0.25 * (r.players.size() - 1)), dmg = 80 * Math.pow(1.8, f - 1) * (strong ? 1.5 : 1);
        String[] names = {"Crypt Lurker", "Skeleton Soldier", "Withered Archer", "Zombie Knight", "Skeleton Master", "Lonely Spider", "Undead Grunt"};
        EntityType[] types = {EntityType.ZOMBIE, EntityType.SKELETON, EntityType.STRAY, EntityType.ZOMBIE, EntityType.WITHER_SKELETON, EntityType.SPIDER, EntityType.HUSK};
        int i = U.R.nextInt(types.length);
        Mobs.Def d = new Mobs.Def("dungeon_" + f, (strong ? "Elite " : "") + names[i], types[i], 10 * f + (strong ? 15 : 0), hp, dmg, 20 * f, 5 * f, 0);
        d.family = types[i] == EntityType.SPIDER ? "arthropod" : "undead";
        d.drops.add(new Mobs.Drop("UNDEAD_ESSENCE", 0.15 + f * 0.03, 1, 2));
        if (f >= 5) d.drops.add(new Mobs.Drop("WITHER_ESSENCE", 0.03 * f, 1, 1));
        if (types[i] == EntityType.ZOMBIE || types[i] == EntityType.HUSK) { d.helmet = Material.IRON_HELMET; d.hand = Material.IRON_SWORD; }
        if (types[i] == EntityType.SKELETON || types[i] == EntityType.STRAY) d.hand = Material.BOW;
        d.skill = "COMBAT";
        return d;
    }

    static void spawnRoom(Run r, Room rm) {
        rm.entered = true;
        if (rm.type.equals("FAIRY")) {
            for (UUID u : r.players) { Player p = Bukkit.getPlayer(u); if (p != null) { Stats.St st = Stats.of(p); st.hp = st.maxHp(); Stats.syncHearts(p); p.sendMessage(ChatColor.LIGHT_PURPLE + "A fairy heals the whole party!"); } }
            rm.cleared = true; return;
        }
        if (rm.type.equals("ENTRANCE") || rm.type.equals("PUZZLE")) { if (rm.type.equals("ENTRANCE")) rm.cleared = true; else msg(r, ChatColor.AQUA + "Puzzle room! Pull all 5 levers within 20 seconds."); return; }
        if (rm.type.equals("BLOOD")) return;
        Location c = roomCenter(r, rm.gx, rm.gz);
        int count = 4 + U.R.nextInt(3) + r.players.size();
        for (int i = 0; i < count; i++) {
            Location l = Mobs.ground(c, 11);
            if (l == null) continue;
            Mobs.Mob m = Mobs.spawn(mobDef(r, false), l, 1, 1);
            m.dungeon = r.id; rm.mobs.add(m.e.getUniqueId());
        }
        if (rm.key) {
            Location l = Mobs.ground(c, 4);
            Mobs.Mob m = Mobs.spawn(mobDef(r, true), l == null ? c : l, 1, 1);
            m.dungeon = r.id; rm.mobs.add(m.e.getUniqueId());
            m.e.setGlowing(true);
            final boolean blood = r.keys >= r.witherDoors.size() || countKeyRooms(r) == 1;
            m.onDeath = () -> giveKey(r);
        }
    }

    static int countKeyRooms(Run r) { int n = 0; for (Room[] row : r.grid) for (Room rm : row) if (rm.key && !rm.cleared) n++; return n; }

    static int keysFound;
    static void giveKey(Run r) {
        int opened = 0;
        for (String e : r.witherDoors) if (e.startsWith("open:")) opened++;
        if (r.keys + countOpened(r) < r.witherDoors.size()) { r.keys++; msg(r, ChatColor.DARK_GRAY + "" + ChatColor.BOLD + "WITHER KEY " + ChatColor.GRAY + "picked up! Right click a coal door to open it."); }
        else { r.bloodKey = true; msg(r, ChatColor.RED + "" + ChatColor.BOLD + "BLOOD KEY " + ChatColor.GRAY + "picked up! Right click the red door."); }
        sound(r, Sound.ENTITY_PLAYER_LEVELUP);
    }
    static int countOpened(Run r) { int n = 0; for (String e : opened) if (e.startsWith(r.id)) n++; return n; }
    static final Set<String> opened = new HashSet<>();

    static void msg(Run r, String s) { for (UUID u : r.players) { Player p = Bukkit.getPlayer(u); if (p != null) p.sendMessage(s); } }
    static void sound(Run r, Sound s) { for (UUID u : r.players) { Player p = Bukkit.getPlayer(u); if (p != null) p.playSound(p.getLocation(), s, 1, 1); } }

    public static void onKill(Player p, Mobs.Mob m) {
        if (m.dungeon == null) return;
        Run r = RUNS.get(m.dungeon);
        if (r == null) return;
        for (Room[] row : r.grid) for (Room rm : row) {
            if (rm.mobs.remove(m.e.getUniqueId()) && rm.mobs.isEmpty() && !rm.cleared && !rm.type.equals("BLOOD")) { rm.cleared = true; msg(r, ChatColor.GREEN + "Room cleared!"); }
        }
        if (m == r.boss) finish(r, true);
    }

    static void tick() {
        for (Run r : new ArrayList<>(RUNS.values())) {
            r.players.removeIf(u -> Bukkit.getPlayer(u) == null);
            if (r.players.isEmpty() || r.over) { cleanup(r); continue; }
            if (System.currentTimeMillis() - r.start > 30 * 60_000L) { msg(r, ChatColor.RED + "You ran out of time!"); finish(r, false); continue; }
            for (UUID u : r.players) {
                Player p = Bukkit.getPlayer(u);
                Room rm = roomAt(r, p.getLocation());
                if (rm != null && !rm.entered) spawnRoom(r, rm);
                if (Data.get(p).dClass.equals("HEALER") && p.getGameMode() != GameMode.SPECTATOR)
                    for (Player o : Mobs.near(p.getLocation(), 8)) Stats.heal(o, Stats.of(o).maxHp() * 0.01);
            }
            for (Room[] row : r.grid) for (Room rm : row)
                if (rm.type.equals("PUZZLE") && rm.puzzleStart > 0 && !rm.cleared && System.currentTimeMillis() - rm.puzzleStart > 20000) {
                    rm.puzzleStart = 0; rm.pulled = 0;
                    for (Location l : rm.levers) { Block b = l.getBlock(); b.setData((byte) (b.getData() & 7), true); }
                    msg(r, ChatColor.RED + "Too slow! The levers reset.");
                }
            if (r.bloodOpen && !r.bloodDone) bloodWaves(r);
        }
    }

    static void bloodWaves(Run r) {
        Room b = null;
        for (Room[] row : r.grid) for (Room rm : row) if (rm.type.equals("BLOOD")) b = rm;
        if (b == null) return;
        b.mobs.removeIf(u -> !Mobs.LIVE.containsKey(u));
        if (!b.mobs.isEmpty()) return;
        if (r.wave >= 3) {
            r.bloodDone = true;
            Location c = roomCenter(r, b.gx, b.gz);
            c.getBlock().getRelative(BlockFace.DOWN).setType(Material.GOLD_BLOCK);
            c.getBlock().setType(Material.GOLD_PLATE);
            msg(r, ChatColor.RED + "" + ChatColor.BOLD + "The Blood Room is clear! " + ChatColor.GRAY + "Step on the gold plate to face " + BOSS_NAME[r.floor - 1] + ".");
            return;
        }
        r.wave++;
        msg(r, ChatColor.RED + "[The Watcher] " + ChatColor.WHITE + (r.wave == 1 ? "Ah, you've opened the door. Let's see how you like my friends." : r.wave == 2 ? "Not bad. More!" : "Last ones. Then you can go."));
        Location c = roomCenter(r, b.gx, b.gz);
        for (int i = 0; i < 3 + r.players.size() + r.wave; i++) {
            Location l = Mobs.ground(c, 10);
            Mobs.Mob m = Mobs.spawn(mobDef(r, i == 0), l == null ? c : l, 1, 1);
            m.dungeon = r.id; b.mobs.add(m.e.getUniqueId());
        }
    }

    static void spawnBoss(Run r) {
        r.bossUp = true;
        for (UUID u : r.players) { Player p = Bukkit.getPlayer(u); if (p != null) { p.teleport(r.arena); p.setGameMode(GameMode.SURVIVAL); } }
        int f = r.floor;
        double hp = 20000 * Math.pow(2.6, f - 1) * (1 + 0.4 * (r.players.size() - 1)), dmg = 300 * Math.pow(1.9, f - 1);
        Mobs.Def d = new Mobs.Def("dboss_" + f, BOSS_NAME[f - 1], BOSS_TYPE[f - 1], 50 + 40 * f, hp, dmg, 500 * f, 0, 20 + 10 * f);
        d.family = "undead"; d.boss = true;
        String minion = "summon_d";
        d.abilities = f <= 2 ? new String[]{"slam:5:1", "leap", "heal:3"} : f <= 4 ? new String[]{"slam:6:1.2", "leap", "lightning:2", "heal:3"} : new String[]{"slam:7:1.4", "lightning:3", "fireball", "shield:5", "heal:2", "pull"};
        if (BOSS_TYPE[f - 1] == EntityType.ZOMBIE) { d.helmet = Material.GOLD_HELMET; d.chest = Material.GOLD_CHESTPLATE; d.hand = Material.GOLD_SWORD; }
        if (BOSS_TYPE[f - 1] == EntityType.WITHER_SKELETON) { d.helmet = Material.DIAMOND_HELMET; d.hand = Material.DIAMOND_SWORD; }
        Location at = r.arena.clone().add(0, 0, 25);
        Mobs.Mob m = Mobs.spawn(d, at, 1, 1);
        m.dungeon = r.id;
        r.boss = m;
        msg(r, ChatColor.RED + "[BOSS] " + BOSS_NAME[f - 1] + ChatColor.WHITE + ": " + new String[]{"You dare disturb my rest?", "How rude of you to come uninvited.", "My machines will make short work of you.",
                "The garden does not forgive trespassers.", "There is nothing in here. Nothing but me.", "You are very, very small.", "I am the end of your journey."}[f - 1]);
        // adds every so often
        new org.bukkit.scheduler.BukkitRunnable() {
            public void run() {
                if (!Mobs.LIVE.containsKey(m.e.getUniqueId()) || r.over) { cancel(); return; }
                for (int i = 0; i < Math.min(4, 1 + f / 2); i++) { Location l = Mobs.ground(m.e.getLocation(), 6); Mobs.Mob a = Mobs.spawn(mobDef(r, false), l == null ? at : l, 1, 1); a.dungeon = r.id; }
            }
        }.runTaskTimer(SB.p, 300, 400);
    }

    public static void died(Player p, String how) {
        Run r = IN.get(p.getUniqueId());
        if (r == null) return;
        r.deaths++;
        msg(r, ChatColor.RED + "☠ " + p.getName() + " " + how + " and became a ghost. (" + r.deaths + " deaths)");
        p.setGameMode(GameMode.SPECTATOR);
        Bukkit.getScheduler().runTaskLater(SB.p, () -> {
            if (!p.isOnline() || IN.get(p.getUniqueId()) != r) return;
            p.teleport(r.bossUp ? r.arena : r.entrance);
            p.setGameMode(GameMode.SURVIVAL);
            Stats.St st = Stats.of(p); st.hp = st.maxHp(); Stats.syncHearts(p);
            p.sendMessage(ChatColor.GREEN + "You've been revived!");
        }, 200);
    }

    static void finish(Run r, boolean won) {
        if (r.over) return;
        r.over = true;
        int cleared = 0, total = 0;
        for (Room[] row : r.grid) for (Room rm : row) { if (rm.type.equals("ENTRANCE")) continue; total++; if (rm.cleared) cleared++; }
        double skill = Math.max(20, 100 - r.deaths * 4);
        double explore = 60.0 * cleared / Math.max(1, total) + 40.0 * r.secrets / Math.max(1, r.secretsTotal);
        long mins = (System.currentTimeMillis() - r.start) / 60000, par = 8 + r.floor * 2;
        double speed = mins <= par ? 100 : Math.max(20, 100 - (mins - par) * 5);
        double bonus = won ? 0 : -100;
        int score = (int) Math.max(0, skill + explore + speed + bonus);
        String rank = score >= 300 ? "S+" : score >= 270 ? "S" : score >= 230 ? "A" : score >= 160 ? "B" : score >= 100 ? "C" : "D";
        for (UUID u : r.players) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            Profile pr = Data.get(p);
            p.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
            p.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "  The Catacombs " + ChatColor.GRAY + "- " + ChatColor.YELLOW + "Floor " + U.roman(r.floor) + (won ? ChatColor.GREEN + " DEFEATED" : ChatColor.RED + " FAILED"));
            p.sendMessage(ChatColor.GRAY + "  Team Score: " + ChatColor.GOLD + score + " (" + rank + ")");
            p.sendMessage(ChatColor.GRAY + "  Skill " + (int) skill + " | Explore " + (int) explore + " | Speed " + (int) speed);
            p.sendMessage(ChatColor.GRAY + "  Rooms " + cleared + "/" + total + " | Secrets " + r.secrets + "/" + r.secretsTotal + " | Deaths " + r.deaths);
            if (won) {
                double xp = new double[]{50, 80, 150, 250, 400, 600, 900}[r.floor - 1] * Math.max(0.3, score / 300.0) * 3;
                Skills.addCata(p, xp);
                pr.classXp.merge(pr.dClass, xp, Double::sum);
                pr.floorsDone.merge(String.valueOf(r.floor), 1, Integer::sum);
                pr.purse += 500 * r.floor;
                p.sendMessage(ChatColor.GRAY + "  +" + ChatColor.RED + U.nInt(xp) + " Catacombs XP" + ChatColor.GRAY + ", +" + ChatColor.GREEN + U.nInt(xp) + " " + U.title(pr.dClass) + " XP");
                Quests.event(p, "DUNGEON", String.valueOf(r.floor), 1);
            }
            p.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
            if (won) { final int fs = score; Bukkit.getScheduler().runTaskLater(SB.p, () -> rewards(p, r.floor, fs), 40); }
        }
        Bukkit.getScheduler().runTaskLater(SB.p, () -> cleanup(r), won ? 20 * 25 : 60);
    }

    static void rewards(Player p, int floor, int score) {
        Gui g = new Gui("Reward Chests", 3);
        boolean[] opened = {false, false};
        g.set(11, U.icon(Material.CHEST, "&aWood Chest", "&7Free!", "", "&eClick to open!"), e -> { if (opened[0]) return; opened[0] = true; roll(p, floor, score, 1); g.set(11, U.icon(Material.ENDER_CHEST, "&7Opened")); });
        long cost = 25000L * floor;
        g.set(15, U.icon(Material.ENDER_CHEST, "&6Gold Chest", "&7Better loot.", "&7Cost: &6" + U.n(cost) + " coins", "", "&eClick to open!"), e -> {
            if (opened[1]) return;
            Profile pr = Data.get(p);
            if (pr.purse + pr.bank < cost) { U.no(p, "You need " + U.n(cost) + " coins (purse or bank)."); return; }
            double fromPurse = Math.min(pr.purse, cost); pr.purse -= fromPurse; pr.bank -= cost - fromPurse;
            opened[1] = true; roll(p, floor, score, 2.5); g.set(15, U.icon(Material.ENDER_CHEST, "&7Opened"));
        });
        g.close(22);
        g.fill();
        g.open(p);
    }

    static void roll(Player p, int floor, int score, double luck) {
        double k = luck * Math.max(0.5, score / 250.0) * (1 + Stats.get(p, Stat.MAGIC_FIND) / 200);
        List<String> got = new ArrayList<>();
        got.add("UNDEAD_ESSENCE:" + (5 + floor * 3));
        if (floor >= 5) got.add("WITHER_ESSENCE:" + (floor * 2));
        String th = Items.idOf(THEME[floor - 1]);
        String[] gear = {th + "_SWORD", th + "_KATANA", th + "_SHORTBOW", th + "_STAFF", th + "_SCYTHE", th + "_DAGGER", th + "_HELMET", th + "_CHESTPLATE", th + "_LEGGINGS", th + "_BOOTS"};
        if (U.chance(0.25 * k)) got.add(gear[U.R.nextInt(gear.length)] + ":1");
        if (U.chance(0.12 * k)) got.add("HOT_POTATO_BOOK:1");
        String[] stones = {"STONE_ANCIENT", "STONE_NECROTIC", "STONE_RENOWNED", "STONE_GIANT", "STONE_SPIRITUAL", "STONE_PRECISE", "STONE_LOVING"};
        if (U.chance(0.06 * k * floor / 3)) got.add(stones[U.R.nextInt(stones.length)] + ":1");
        if (floor >= 4 && U.chance(0.02 * k)) got.add("RECOMBOBULATOR_3000:1");
        String[] books = {"BOOK_SHARPNESS_6", "BOOK_CRITICAL_6", "BOOK_GIANT_KILLER_6", "BOOK_EXECUTE_6", "BOOK_GROWTH_6", "BOOK_PROTECTION_6", "BOOK_LIFE_STEAL_4", "BOOK_FIRST_STRIKE_5"};
        if (U.chance(0.1 * k)) got.add(books[U.R.nextInt(books.length)] + ":1");
        String[] rare = {"ANCIENT_ROSE", "CLOCKWORK_GEAR", "HOLLOW_SHARD", "GIANT_FRAGMENT", "WITHERED_HEART"};
        if (floor >= 3 && U.chance(0.15 * k)) got.add(rare[Math.min(rare.length - 1, Math.max(0, floor - 3))] + ":1");
        if (U.chance(0.01 * k * floor)) got.add("PET_" + (floor >= 6 ? "WITHER_SKELETON_LEGENDARY" : "SKELETON_EPIC") + ":1");
        if (floor >= 3) got.add("CATACOMB_" + (floor >= 6 ? "ARTIFACT" : floor >= 4 ? "RING" : "TALISMAN") + ":" + (U.chance(0.1 * k) ? 1 : 0));
        double coins = 2000 * floor * k;
        Data.get(p).purse += coins;
        p.sendMessage(ChatColor.GOLD + "Chest opened! " + ChatColor.GRAY + "+" + ChatColor.GOLD + U.n(coins) + " coins");
        for (String s : got) {
            String id = s.substring(0, s.lastIndexOf(':'));
            int n = Integer.parseInt(s.substring(s.lastIndexOf(':') + 1));
            if (n <= 0 || Items.get(id) == null) continue;
            Gui.give(p, Items.make(id, n));
            ItemDef d = Items.get(id);
            p.sendMessage(ChatColor.GRAY + "  + " + d.rarity.color + d.name + (n > 1 ? ChatColor.GRAY + " x" + n : ""));
        }
        p.playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 1, 1);
    }

    static void cleanup(Run r) {
        RUNS.remove(r.id);
        for (Mobs.Mob m : new ArrayList<>(Mobs.LIVE.values())) if (r.id.equals(m.dungeon)) Mobs.remove(m);
        for (UUID u : new ArrayList<>(r.players)) {
            IN.remove(u);
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.getWorld() == w) { p.setGameMode(GameMode.SURVIVAL); World2.spawn(p); }
        }
        r.players.clear();
    }

    public static void leaveRun(Player p) {
        Run r = IN.remove(p.getUniqueId());
        if (r == null) return;
        r.players.remove(p.getUniqueId());
        p.setGameMode(GameMode.SURVIVAL);
        World2.spawn(p);
        msg(r, ChatColor.YELLOW + p.getName() + ChatColor.RED + " left the dungeon.");
    }

    // ---------------------------------------------------------------- class bonuses

    public static void classBonus(Player p, Profile pr, Map<Stat, Double> m) {
        if (!inDungeon(p)) return;
        int lvl = Skills.cataLevel(pr.classXp.getOrDefault(pr.dClass, 0.0));
        switch (pr.dClass) {
            case "HEALER": m.merge(Stat.HEALTH_REGEN, 50.0 + lvl * 2, Double::sum); m.merge(Stat.HEALTH, 50.0 + lvl * 5, Double::sum); break;
            case "MAGE": m.merge(Stat.INTELLIGENCE, 50.0 + lvl * 5, Double::sum); m.merge(Stat.ABILITY_DAMAGE, 5.0 + lvl, Double::sum); break;
            case "BERSERK": m.merge(Stat.STRENGTH, 20.0 + lvl * 2, Double::sum); m.merge(Stat.SPEED, 10.0, Double::sum); break;
            case "ARCHER": m.merge(Stat.CRIT_DAMAGE, 20.0 + lvl * 2, Double::sum); m.merge(Stat.CRIT_CHANCE, 5.0, Double::sum); break;
            case "TANK": m.merge(Stat.DEFENSE, 50.0 + lvl * 5, Double::sum); m.merge(Stat.HEALTH, 100.0 + lvl * 10, Double::sum); break;
        }
        // dungeon items are stronger inside the Catacombs
        for (ItemStack it : new ItemStack[]{p.getInventory().getItemInMainHand(), p.getInventory().getHelmet(), p.getInventory().getChestplate(), p.getInventory().getLeggings(), p.getInventory().getBoots()}) {
            Inst x = Inst.of(it);
            ItemDef d = x == null ? null : x.def();
            if (d != null && d.dungeon) for (Map.Entry<Stat, Double> e : Items.stats(x, d).entrySet()) m.merge(e.getKey(), e.getValue() * 0.25, Double::sum);
        }
    }

    public static double meleeBonus(Player p) {
        Profile pr = Data.get(p);
        return pr.dClass.equals("BERSERK") ? 0.2 + Skills.cataLevel(pr.classXp.getOrDefault("BERSERK", 0.0)) * 0.01 : 0;
    }

    // ---------------------------------------------------------------- events

    @SuppressWarnings("deprecation")
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Run r = IN.get(p.getUniqueId());
        if (r == null || e.getClickedBlock() == null) return;
        Block b = e.getClickedBlock();
        if (e.getAction() == Action.PHYSICAL) {
            if (b.getType() == Material.GOLD_PLATE && r.bloodDone && !r.bossUp) spawnBoss(r);
            return;
        }
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (b.getType() == Material.CHEST && r.chests.remove(b.getLocation())) {
            e.setCancelled(true);
            b.setType(Material.AIR);
            r.secrets++;
            msg(r, ChatColor.GREEN + p.getName() + " found a secret! (" + r.secrets + "/" + r.secretsTotal + ")");
            Gui.give(p, Items.make(U.chance(0.5) ? "UNDEAD_ESSENCE" : "ANCIENT_COIN", 1 + U.R.nextInt(3)));
            Data.get(p).purse += 300 * r.floor;
            p.playSound(b.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1, 1.6f);
            return;
        }
        if (b.getType() == Material.LEVER) {
            Room rm = roomAt(r, b.getLocation());
            if (rm == null || !rm.type.equals("PUZZLE") || rm.cleared) return;
            if ((b.getData() & 8) != 0) { e.setCancelled(true); return; }
            if (rm.puzzleStart == 0) rm.puzzleStart = System.currentTimeMillis();
            rm.pulled++;
            if (rm.pulled >= rm.levers.size()) {
                rm.cleared = true;
                msg(r, ChatColor.AQUA + "" + ChatColor.BOLD + "PUZZLE SOLVED! " + ChatColor.GRAY + p.getName() + " pulled the last lever.");
                Gui.give(p, Items.make("UNDEAD_ESSENCE", 5));
                sound(r, Sound.ENTITY_PLAYER_LEVELUP);
            }
            return;
        }
        if (b.getType() == Material.COAL_BLOCK || b.getType() == Material.STAINED_CLAY) {
            boolean blood = b.getType() == Material.STAINED_CLAY;
            if (blood ? !r.bloodKey : r.keys <= 0) { U.no(p, blood ? "You need the Blood Key." : "You need a Wither Key. Elite mobs (glowing) drop them."); return; }
            if (blood) { r.bloodKey = false; r.bloodOpen = true; } else { r.keys--; opened.add(r.id + ":" + UUID.randomUUID()); }
            Material m = b.getType();
            List<Block> q = new ArrayList<>(); q.add(b);
            Set<Block> seen = new HashSet<>(q);
            for (int i = 0; i < q.size() && i < 40; i++) for (BlockFace f : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                Block n = q.get(i).getRelative(f);
                if (n.getType() == m && seen.add(n)) q.add(n);
            }
            for (Block x : q) x.setType(Material.AIR);
            msg(r, blood ? ChatColor.RED + "" + ChatColor.BOLD + "The Blood Door is open!" : ChatColor.DARK_GRAY + "" + ChatColor.BOLD + p.getName() + " opened a Wither Door!");
            sound(r, Sound.ENTITY_WITHER_BREAK_BLOCK);
        }
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) { if (inDungeon(e.getPlayer())) leaveRun(e.getPlayer()); leave(e.getPlayer()); }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (e.getTo().getWorld() != w) return;
        if (e.getTo().getY() < 40) { Run r = IN.get(e.getPlayer().getUniqueId()); if (r != null) e.getPlayer().teleport(r.bossUp ? r.arena : r.entrance); else World2.spawn(e.getPlayer()); }
    }
}
