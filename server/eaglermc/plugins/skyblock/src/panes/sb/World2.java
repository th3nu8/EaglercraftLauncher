package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** The SkyBlock hub: one landmass (HubGen terrain) with the Village in the middle and the zones around it, joined by roads. */
public final class World2 implements Listener {
    public static World w;

    public static final class Zone {
        public final String name, req; public final int x, y, z, r; public final ChatColor color; public boolean under; public int wx, wz;
        Zone(String name, int x, int y, int z, int r, ChatColor c, String req) { this.name = name; this.x = x; this.y = y; this.z = z; this.r = r; this.color = c; this.req = req; }
        public Location top() { return new Location(w, x + wx + 0.5, y + 1, z + wz + 0.5); }
    }
    public static final Map<String, Zone> ZONES = new LinkedHashMap<>();
    static Zone zone(String n, int x, int y, int z, int r, ChatColor c, String req) { Zone zz = new Zone(n, x, y, z, r, c, req); ZONES.put(n, zz); return zz; }
    static {
        zone("Village", 0, 70, 0, 82, ChatColor.AQUA, null);
        zone("Farm", 240, 69, 20, 85, ChatColor.YELLOW, null).wx = -40;
        zone("Forest", -240, 70, 20, 90, ChatColor.DARK_GREEN, null).wx = 8;
        zone("Coal Mine", HubGen.QX, HubGen.GY, HubGen.QZ, 46, ChatColor.GRAY, null);
        zone("Gold Mine", HubGen.MX, HubGen.GY, HubGen.MZ, 34, ChatColor.GOLD, "MINING:2").under = true;
        String[] deep = {"Lapis Quarry", "Redstone Pit", "Emerald Cave", "Diamond Reserve", "Obsidian Sanctuary"};
        ChatColor[] dc = {ChatColor.BLUE, ChatColor.RED, ChatColor.GREEN, ChatColor.AQUA, ChatColor.DARK_PURPLE};
        for (int i = 0; i < 5; i++) zone("Deep Caverns: " + deep[i], HubGen.MX, HubGen.DEEP[i], HubGen.MZ, 25, dc[i], "MINING:" + (5 + i * 2)).under = true;
        zone("Graveyard", 210, 69, 220, 70, ChatColor.DARK_GRAY, null).wz = -40;
        zone("Spider's Den", -210, 70, 220, 75, ChatColor.DARK_RED, "COMBAT:1").wx = 45;
        zone("Howling Woods", -230, 72, -230, 85, ChatColor.WHITE, "COMBAT:5").wx = 6;
        Zone bf = zone("Blazing Fortress", 235, 70, -230, 80, ChatColor.RED, "COMBAT:10"); bf.wx = -20; bf.wz = 15;
        zone("The End", 0, 70, 620, 50, ChatColor.LIGHT_PURPLE, "COMBAT:12");
    }

    public static String zoneAt(Location l) {
        if (l.getWorld() == Islands.world) return "Your Island";
        if (Dungeons.isDungeonWorld(l.getWorld())) return "The Catacombs";
        if (l.getWorld() != w) return "";
        for (Zone z : ZONES.values()) {
            if (!z.under) continue;
            double dx = l.getX() - z.x, dz = l.getZ() - z.z;
            int top = z.name.equals("Gold Mine") ? z.y + 12 : z.y + 6;
            if (dx * dx + dz * dz <= (z.r + 4) * (z.r + 4) && l.getY() >= z.y - 1 && l.getY() <= top) return z.name;
        }
        for (Zone z : ZONES.values()) {
            if (z.under) continue;
            double dx = l.getX() - z.x, dz = l.getZ() - z.z;
            if (dx * dx + dz * dz <= z.r * z.r && (!z.name.equals("The End") || l.getY() > 40)) return z.name;
        }
        return "Wilderness";
    }

    /** How far above a point to look for ground (only a little underground, so mobs and warps stay in the caves). */
    public static int scanUp(Location c) {
        if (c.getWorld() != w) return 30;
        if (c.getX() >= 212 && c.getX() <= 238 && c.getZ() >= 228 && c.getZ() <= 248 && c.getY() < 66) return 3;
        for (Zone z : ZONES.values()) if (z.under && zoneAt(c).equals(z.name)) return 3;
        return 30;
    }

    public static Location spawnLoc() { return new Location(w, 0.5, 71, 8.5, 180, 0); }
    public static void spawn(Player p) { p.teleport(spawnLoc()); p.setFallDistance(0); }

    public static boolean warp(Player p, String zone) {
        Zone z = ZONES.get(zone);
        if (z == null) return false;
        if (z.req != null && !Reqs.ok(Data.get(p), z.req)) { U.no(p, "You need " + Reqs.label(z.req) + " to go to " + z.name + "."); return false; }
        Location l = z.top();
        Location g = Mobs.ground(l, 1);
        p.teleport(g != null ? g : l.add(0, 1, 0));
        p.setFallDistance(0);
        p.sendTitle(z.color + z.name, ChatColor.GRAY + "Warped", 5, 30, 10);
        p.playSound(p.getLocation(), Sound.ENTITY_ENDERMEN_TELEPORT, 0.6f, 1);
        Quests.event(p, "VISIT", z.name, 1);
        return true;
    }

    /** Warp pads in the Village's warp hall, one per zone. */
    static int[] pad(int i) { return new int[]{-26 + i * 4, -66}; }

    // ---------------------------------------------------------------- shapes

    @SuppressWarnings("deprecation")
    public static void set(World w, int x, int y, int z, Material m, int d) {
        if (y < 0 || y > 255) return;
        Block b = w.getBlockAt(x, y, z);
        b.setType(m, false);
        if (d != 0) b.setData((byte) d, false);
    }
    static void set(int x, int y, int z, Material m) { set(w, x, y, z, m, 0); }
    static void set(int x, int y, int z, Material m, int d) { set(w, x, y, z, m, d); }
    static void fill(int x1, int y1, int z1, int x2, int y2, int z2, Material m, int d) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(w, x, y, z, m, d);
    }

    static double hash(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h ^= (h >>> 33); h *= 0xff51afd7ed558ccdL; h ^= (h >>> 33);
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    /** Floating island: disk of radius r with its top at y, ragged edge and tapered underside. */
    public static void island(World w, int cx, int y, int cz, int r, Material top, int topD, Material under, int underD, long seed) {
        Random rnd = new Random(seed);
        double[] edge = new double[48];
        for (int i = 0; i < edge.length; i++) edge[i] = 0.85 + rnd.nextDouble() * 0.15;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                double ang = Math.atan2(dz, dx), d = Math.sqrt(dx * dx + dz * dz);
                int ai = (int) (((ang + Math.PI) / (2 * Math.PI)) * edge.length) % edge.length;
                double er = r * (edge[ai] + edge[(ai + 1) % edge.length]) / 2;
                if (d > er) continue;
                set(w, cx + dx, y, cz + dz, top, topD);
                int depth = (int) Math.round((1 - d / er) * Math.min(14, r * 0.5)) + 1 + (int) (hash(seed, dx, dz) * 2);
                for (int k = 1; k <= depth; k++) {
                    boolean soil = k <= 2 && top == Material.GRASS;
                    set(w, cx + dx, y - k, cz + dz, soil ? Material.DIRT : under, soil ? 0 : underD);
                }
            }
    }

    /** wood 0-3: oak, spruce, birch, jungle; 4-5: acacia, dark oak. */
    public static void tree(World w, int x, int y, int z, int wood, int height) {
        Material log = wood >= 4 ? Material.LOG_2 : Material.LOG, leaves = wood >= 4 ? Material.LEAVES_2 : Material.LEAVES;
        int d = wood >= 4 ? wood - 4 : wood;
        int lr = Math.max(2, height / 2);
        for (int dx = -lr; dx <= lr; dx++) for (int dy = -lr; dy <= lr; dy++) for (int dz = -lr; dz <= lr; dz++)
            if (dx * dx + dy * dy * 1.6 + dz * dz <= lr * lr + 0.5) {
                Block b = w.getBlockAt(x + dx, y + height + dy - 1, z + dz);
                if (b.getType() == Material.AIR) set(w, x + dx, y + height + dy - 1, z + dz, leaves, d | 4);
            }
        for (int i = 0; i < height; i++) set(w, x, y + i, z, log, d);
    }

    static void house(int x, int y, int z, int wx, int wz, int h, Material wall, int wallD, Material roof, int roofD, int doorSide) {
        fill(x, y, z, x + wx - 1, y, z + wz - 1, Material.WOOD, 1);
        for (int k = 1; k <= h; k++)
            for (int i = 0; i < wx; i++) for (int j = 0; j < wz; j++)
                if (i == 0 || j == 0 || i == wx - 1 || j == wz - 1) {
                    boolean corner = (i == 0 || i == wx - 1) && (j == 0 || j == wz - 1);
                    boolean window = !corner && k == 2 && (i + j) % 3 == 1;
                    set(x + i, y + k, z + j, corner ? Material.LOG : window ? Material.GLASS : wall, corner ? 0 : window ? 0 : wallD);
                } else set(x + i, y + k, z + j, Material.AIR);
        for (int layer = 0; layer <= Math.min(wx, wz) / 2; layer++)
            for (int i = layer - 1; i <= wx - layer; i++) for (int j = layer - 1; j <= wz - layer; j++)
                if (i == layer - 1 || j == layer - 1 || i == wx - layer || j == wz - layer) set(x + i, y + h + 1 + layer, z + j, roof, roofD);
        // a wide doorway on one side
        int mx = x + wx / 2, mz = z + wz / 2;
        int[][] door = {{mx, z}, {x + wx - 1, mz}, {mx, z + wz - 1}, {x, mz}};
        int[] dd = door[doorSide];
        for (int k = 1; k <= 3; k++) for (int s = -1; s <= 1; s++) {
            if (doorSide % 2 == 0) set(dd[0] + s, y + k, dd[1], Material.AIR); else set(dd[0], y + k, dd[1] + s, Material.AIR);
        }
        set(x + wx / 2, y + h, z + wz / 2, Material.GLOWSTONE);
    }

    static void ores(int cx, int y, int cz, int r, int height, Material base, Object... oreChances) {
        Random rnd = new Random(cx * 31L + cz);
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > r) continue;
            boolean wall = d > r - 4;
            int top = wall ? height : (rnd.nextInt(10) == 0 ? 2 : rnd.nextInt(6) == 0 ? 1 : 0);
            for (int k = 0; k <= top; k++) {
                Material m = base;
                double roll = rnd.nextDouble(), acc = 0;
                for (int i = 0; i < oreChances.length; i += 2) { acc += (Double) oreChances[i + 1]; if (roll < acc) { m = (Material) oreChances[i]; break; } }
                set(cx + dx, y + k, cz + dz, m);
            }
        }
    }

    // ---------------------------------------------------------------- building the hub (first start only, a zone at a time)

    public static void init() {
        w = Bukkit.getWorld("sb_hub");
        if (w == null) w = Bukkit.createWorld(new org.bukkit.WorldCreator("sb_hub").generator(new HubGen()).generateStructures(false));
        w.setGameRuleValue("doMobSpawning", "false");
        w.setGameRuleValue("keepInventory", "true");
        w.setGameRuleValue("doFireTick", "false");
        w.setGameRuleValue("announceAdvancements", "false");
        w.setGameRuleValue("mobGriefing", "false");
        w.setSpawnLocation(0, 71, 8);
        File flag = new File(Data.dir, "hub-built-v2");
        List<Runnable> jobs = new ArrayList<>();
        if (!flag.exists()) {
            SB.log("Building the SkyBlock hub (first start only, a minute or two)...");
            jobs.addAll(HubBuild.jobs());
            jobs.add(World2::placeSouls);
            jobs.add(() -> { try { flag.createNewFile(); } catch (Exception ignored) {} SB.log("SkyBlock hub built."); });
        }
        jobs.add(World2::populate);
        runChain(jobs, 0);
        Bukkit.getScheduler().runTaskTimer(SB.p, World2::regrowTick, 40, 20);
        Bukkit.getScheduler().runTaskTimer(SB.p, World2::soulSparkle, 60, 30);
    }

    static void runChain(List<Runnable> jobs, int i) {
        if (i >= jobs.size()) return;
        try { jobs.get(i).run(); } catch (Exception e) { SB.log("Hub build step failed: " + e); e.printStackTrace(); }
        Bukkit.getScheduler().runTaskLater(SB.p, () -> runChain(jobs, i + 1), 3);
    }

    static Zone z(String n) { return ZONES.get(n); }

    // ---------------------------------------------------------------- fairy souls

    static List<int[]> souls = new ArrayList<>();
    static final Set<UUID> SOUL_STANDS = new HashSet<>();

    static void placeSouls() {
        Random r = new Random(1234);
        List<int[]> l = new ArrayList<>();
        for (Zone z : ZONES.values()) {
            int n = z.name.equals("Village") ? 6 : z.under ? 1 : 3;
            for (int k = 0, tries = 0; k < n && tries < 200; tries++) {
                int x = z.x + r.nextInt(z.r * 2) - z.r, zz = z.z + r.nextInt(z.r * 2) - z.r;
                for (int y = z.under ? z.y + 4 : HubGen.height(x, zz) + 3; y > z.y - 5; y--) {
                    Block b = w.getBlockAt(x, y, zz);
                    if (b.getType().isSolid() && w.getBlockAt(x, y + 1, zz).getType() == Material.AIR && w.getBlockAt(x, y + 2, zz).getType() == Material.AIR) { l.add(new int[]{x, y + 1, zz}); k++; break; }
                }
            }
        }
        Data.write(new File(Data.dir, "souls.json"), l);
    }

    static void loadSouls() {
        int[][] a = Data.read(new File(Data.dir, "souls.json"), int[][].class);
        souls = new ArrayList<>();
        if (a != null) for (int[] s : a) souls.add(s);
    }

    static String key(int[] s) { return s[0] + "," + s[1] + "," + s[2]; }

    static void soulSparkle() {
        for (int[] s : souls) {
            Location l = new Location(w, s[0] + 0.5, s[1] + 0.8, s[2] + 0.5);
            if (!l.getChunk().isLoaded()) continue;
            for (Player p : w.getPlayers())
                if (p.getLocation().distanceSquared(l) < 400 && !Data.get(p).souls.contains(key(s)))
                    p.spawnParticle(Particle.SPELL_WITCH, l, 6, 0.2, 0.3, 0.2, 0);
        }
    }

    // ---------------------------------------------------------------- NPCs, holograms, spawners (every start)

    static final Set<UUID> OURS = new HashSet<>();

    static void populate() {
        loadSouls();
        for (Entity e : w.getEntities()) if (e.getScoreboardTags().contains("sbnpc") || e.getScoreboardTags().contains("sbholo") || e.getScoreboardTags().contains("sbsoul")) e.remove();
        OURS.clear();
        Npcs.spawnAll();
        for (int[] s : souls) {
            Location l = new Location(w, s[0] + 0.5, s[1] - 0.5, s[2] + 0.5);
            ArmorStand a = (ArmorStand) w.spawnEntity(l, EntityType.ARMOR_STAND);
            a.setVisible(false); a.setGravity(false); a.setSmall(true); a.setInvulnerable(true);
            a.setHelmet(new ItemStack(Material.STAINED_GLASS, 1, (short) 6));
            a.addScoreboardTag("sbsoul");
            OURS.add(a.getUniqueId());
        }
        // warp pad labels
        int i = 0;
        for (Zone zz : ZONES.values()) {
            if (zz.name.equals("Village")) continue;
            int[] pd = pad(i++);
            OURS.add(U.holo(new Location(w, pd[0] + 0.5, 72.6, pd[1] + 0.5), zz.color + zz.name.replace("Deep Caverns: ", "")).getUniqueId());
            if (zz.req != null) OURS.add(U.holo(new Location(w, pd[0] + 0.5, 72.25, pd[1] + 0.5), "&7" + Reqs.label(zz.req)).getUniqueId());
            Location back = Mobs.ground(zz.top(), 2);
            if (back != null && !zz.name.equals("Coal Mine")) {
                set(back.getBlockX(), back.getBlockY(), back.getBlockZ(), Material.GOLD_PLATE);
                OURS.add(U.holo(back.clone().add(0, 1.6, 0), "&b&lTo the Village").getUniqueId());
            }
        }
        OURS.add(U.holo(new Location(w, 0.5, 74.6, -65.5), "&b&lWARP HALL").getUniqueId());
        OURS.add(U.holo(new Location(w, 66.5, 78, 0.5), "&c&lTHE CATACOMBS").getUniqueId());
        OURS.add(U.holo(new Location(w, 0.5, 77.5, 0.5), "&b&lSKYBLOCK").getUniqueId());
        OURS.add(U.holo(new Location(w, 0.5, 77.1, 0.5), "&7Nether Star menu: slot 9").getUniqueId());
        Zone e = z("The End");
        OURS.add(U.holo(new Location(w, e.x + 0.5, e.y + 4, e.z + 0.5), "&5&lDRAGON ALTAR").getUniqueId());
        OURS.add(U.holo(new Location(w, e.x + 0.5, e.y + 3.6, e.z + 0.5), "&7Place 8 Summoning Eyes").getUniqueId());
        spawners();
    }

    static void sp(String zone, String mob, int dx, int dz, double r, int max, int every) {
        Zone z = z(zone);
        int x = z.x + dx, zz = z.z + dz;
        int y = z.under ? z.y : HubGen.height(x, zz);
        Mobs.SPAWNERS.add(new Mobs.Spawner(zone, mob, new Location(w, x + 0.5, y + 1, zz + 0.5), r, max, every));
    }
    static void spAt(String zone, String mob, int x, int y, int zz, double r, int max, int every) {
        Mobs.SPAWNERS.add(new Mobs.Spawner(zone, mob, new Location(w, x + 0.5, y + 1, zz + 0.5), r, max, every));
    }

    static void spawners() {
        Mobs.SPAWNERS.clear();
        sp("Farm", "chicken", -35, 40, 7, 4, 6); sp("Farm", "cow", -25, 40, 7, 4, 6); sp("Farm", "pig", -35, 48, 6, 3, 6); sp("Farm", "sheep", -25, 48, 6, 3, 6); sp("Farm", "rabbit", -30, 44, 6, 2, 8);
        sp("Graveyard", "zombie", -15, -10, 22, 8, 4); sp("Graveyard", "zombie_villager", 10, -20, 16, 4, 6);
        spAt("Graveyard", "crypt_ghoul", 225, 58, 238, 8, 5, 10);
        sp("Spider's Den", "splitter_spider", -25, 5, 14, 5, 5); sp("Spider's Den", "dasher_spider", 20, 20, 14, 4, 5); sp("Spider's Den", "weaver_spider", 0, -25, 14, 4, 5);
        sp("Spider's Den", "cave_spider", 5, 25, 10, 4, 6); sp("Spider's Den", "gravel_skeleton", 30, -20, 10, 4, 6);
        sp("Howling Woods", "howling_wolf", -20, 20, 18, 6, 5); sp("Howling Woods", "pack_spirit", 20, -20, 18, 4, 8); sp("Howling Woods", "old_wolf", 25, 25, 10, 2, 20);
        sp("Coal Mine", "sneaky_creeper", 0, 0, 14, 3, 10);
        sp("Deep Caverns: Lapis Quarry", "lapis_zombie", 0, 0, 16, 6, 5); sp("Deep Caverns: Redstone Pit", "redstone_pigman", 0, 0, 15, 6, 5);
        sp("Deep Caverns: Emerald Cave", "emerald_slime", 0, 0, 14, 6, 5); sp("Deep Caverns: Diamond Reserve", "diamond_zombie", 0, 0, 14, 4, 6);
        sp("Deep Caverns: Diamond Reserve", "diamond_skeleton", 0, 0, 14, 3, 6);
        sp("Blazing Fortress", "blaze", -20, 15, 10, 5, 6); sp("Blazing Fortress", "magma_cube", 30, -25, 22, 6, 5); sp("Blazing Fortress", "ghast", 10, -40, 10, 2, 15);
        sp("Blazing Fortress", "wither_skeleton", -30, 30, 10, 4, 8);
        sp("The End", "enderman", 20, 20, 18, 8, 4); sp("The End", "void_acolyte", -20, -20, 16, 5, 7); sp("The End", "endermite", 20, -20, 12, 4, 6); sp("The End", "obsidian_defender", -20, 20, 12, 4, 7);
        sp("Spider's Den", "brood_queen", 0, 0, 3, 1, 600);
        sp("Howling Woods", "alpha_wolf", 0, 0, 4, 1, 900);
        sp("Blazing Fortress", "magma_warden", -20, 15, 4, 1, 900);
        sp("Graveyard", "grave_lord", 10, 10, 3, 1, 900);
    }

    // ---------------------------------------------------------------- regrowing resources

    static final class Pending { final Location l; final Material m; final byte d; final long at; Pending(Location l, Material m, byte d, long at) { this.l = l; this.m = m; this.d = d; this.at = at; } }
    static final List<Pending> PENDING = new ArrayList<>();

    public static boolean canBreak(String zone, Material m) {
        String n = m.name();
        if (zone.equals("Farm")) return m == Material.CROPS || m == Material.CARROT || m == Material.POTATO || m == Material.PUMPKIN || m == Material.MELON_BLOCK
                || m == Material.SUGAR_CANE_BLOCK || m == Material.CACTUS || m == Material.RED_MUSHROOM || m == Material.BROWN_MUSHROOM;
        if (zone.equals("Forest") || zone.equals("Howling Woods")) return n.startsWith("LOG");
        if (zone.equals("Coal Mine") || zone.equals("Gold Mine") || zone.startsWith("Deep Caverns")) return n.endsWith("_ORE") || m == Material.STONE || m == Material.COBBLESTONE || m == Material.OBSIDIAN || m == Material.DIAMOND_BLOCK;
        if (zone.equals("Blazing Fortress")) return m == Material.NETHERRACK || m == Material.QUARTZ_ORE || m == Material.GLOWSTONE || m == Material.NETHER_WARTS;
        if (zone.equals("The End")) return m == Material.ENDER_STONE || m == Material.OBSIDIAN;
        if (zone.equals("Spider's Den")) return m == Material.GRAVEL;
        return false;
    }

    @SuppressWarnings("deprecation")
    static void regrow(Block b) {
        Material m = b.getType();
        byte d = b.getData();
        long now = System.currentTimeMillis(), wait;
        Material hold;
        switch (m) {
            case CROPS: case CARROT: case POTATO: case NETHER_WARTS: hold = m; wait = 15000; break;
            case LOG: case LOG_2: hold = Material.AIR; wait = 25000; break;
            case PUMPKIN: case MELON_BLOCK: case SUGAR_CANE_BLOCK: case CACTUS: case RED_MUSHROOM: case BROWN_MUSHROOM: hold = Material.AIR; wait = 15000; break;
            case OBSIDIAN: case DIAMOND_BLOCK: hold = Material.BEDROCK; wait = 60000; break;
            case STONE: case COBBLESTONE: case NETHERRACK: case ENDER_STONE: case GRAVEL: hold = Material.BEDROCK; wait = 5000; break;
            default: hold = Material.BEDROCK; wait = 20000;
        }
        PENDING.add(new Pending(b.getLocation(), m, m == Material.GLOWING_REDSTONE_ORE ? 0 : d, now + wait));
        if (m == Material.GLOWING_REDSTONE_ORE) PENDING.set(PENDING.size() - 1, new Pending(b.getLocation(), Material.REDSTONE_ORE, (byte) 0, now + wait));
        if (hold == m) b.setData((byte) 0, false);   // crops: replant as seedlings
        else b.setType(hold, false);
    }

    @SuppressWarnings("deprecation")
    static void regrowTick() {
        long now = System.currentTimeMillis();
        for (Iterator<Pending> it = PENDING.iterator(); it.hasNext(); ) {
            Pending p = it.next();
            if (p.at > now) continue;
            Block b = p.l.getBlock();
            b.setType(p.m, false);
            b.setData(p.d, false);
            it.remove();
        }
    }

    @SuppressWarnings("deprecation")
    public static void restoreAll() {
        for (Pending p : PENDING) { Block b = p.l.getBlock(); b.setType(p.m, false); b.setData(p.d, false); }
        PENDING.clear();
    }

    // ---------------------------------------------------------------- events in the hub world

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) { if (e.getBlock().getWorld() == w) Gather.hubBreak(e); }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) { if (e.getBlock().getWorld() == w && !(e.getPlayer().isOp() && e.getPlayer().getGameMode() == org.bukkit.GameMode.CREATIVE)) e.setCancelled(true); }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (p.getWorld() != w) return;
        Block b = e.getClickedBlock();
        if (e.getAction() == Action.PHYSICAL) {
            if (b != null && b.getType() == Material.SOIL) { e.setCancelled(true); return; }
            if (b != null && b.getType() == Material.GOLD_PLATE && !p.hasMetadata("sbPlate")) {
                p.setMetadata("sbPlate", new org.bukkit.metadata.FixedMetadataValue(SB.p, true));
                Bukkit.getScheduler().runTaskLater(SB.p, () -> p.removeMetadata("sbPlate", SB.p), 60);
                String zone = zoneAt(b.getLocation());
                if (!zone.equals("Village") || b.getZ() > -60) { spawn(p); return; }
                // which warp pad?
                int i = 0;
                for (Zone zz : ZONES.values()) {
                    if (zz.name.equals("Village")) continue;
                    int[] pd = pad(i++);
                    if (b.getX() == pd[0] && b.getZ() == pd[1]) { warp(p, zz.name); return; }
                }
            }
            return;
        }
        if (b != null && e.getHand() == EquipmentSlot.HAND && e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            if (b.getType() == Material.ENDER_PORTAL_FRAME) { e.setCancelled(true); Bosses.altar(p, b); return; }
            if (b.getType() == Material.WORKBENCH) { e.setCancelled(true); Crafting.open(p); return; }
            if (b.getType() == Material.ENCHANTMENT_TABLE) { e.setCancelled(true); Smithing.enchantTable(p); return; }
            if (b.getType() == Material.ANVIL) { e.setCancelled(true); Smithing.anvil(p); return; }
            if (Islands.isInteractive(b.getType()) && !(p.isOp() && p.getGameMode() == org.bukkit.GameMode.CREATIVE)) e.setCancelled(true);
        }
    }

    @EventHandler
    public void onSoul(PlayerInteractAtEntityEvent e) {
        if (!e.getRightClicked().getScoreboardTags().contains("sbsoul")) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        Location l = e.getRightClicked().getLocation();
        for (int[] s : souls) {
            if (Math.abs(s[0] + 0.5 - l.getX()) < 1 && Math.abs(s[2] + 0.5 - l.getZ()) < 1) {
                Profile pr = Data.get(p);
                if (!pr.souls.add(key(s))) { p.sendMessage(ChatColor.LIGHT_PURPLE + "You've already found this Fairy Soul!"); return; }
                p.sendMessage(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "SOUL! " + ChatColor.WHITE + "You found a " + ChatColor.LIGHT_PURPLE + "Fairy Soul" + ChatColor.WHITE + "! (" + pr.souls.size() + "/" + souls.size() + ")");
                p.playSound(l, Sound.BLOCK_NOTE_CHIME, 1, 1.8f);
                Quests.event(p, "SOULS", "*", 1);
                return;
            }
        }
    }

    @EventHandler
    public void onChunk(ChunkLoadEvent e) {
        if (e.getWorld() != w) return;
        for (Entity en : e.getChunk().getEntities())
            if ((en.getScoreboardTags().contains("sbnpc") || en.getScoreboardTags().contains("sbholo") || en.getScoreboardTags().contains("sbsoul")) && !OURS.contains(en.getUniqueId()) && !Npcs.isOurs(en)) en.remove();
    }

    @EventHandler public void onMove(PlayerMoveEvent e) { if (e.getTo().getWorld() == w && e.getTo().getY() < 0) { e.getPlayer().setFallDistance(0); Combat.die(e.getPlayer(), "fell into the void"); } }
    @EventHandler public void onDecay(LeavesDecayEvent e) { if (e.getBlock().getWorld() == w) e.setCancelled(true); }
    @EventHandler public void onFade(BlockFadeEvent e) { if (e.getBlock().getWorld() == w) e.setCancelled(true); }
    @EventHandler public void onForm(BlockFormEvent e) { if (e.getBlock().getWorld() == w) e.setCancelled(true); }
    @EventHandler public void onSpread(BlockSpreadEvent e) { if (e.getBlock().getWorld() == w) e.setCancelled(true); }
    @EventHandler public void onGrow(BlockGrowEvent e) { if (e.getBlock().getWorld() == w) e.setCancelled(true); }
    @EventHandler public void onFlow(BlockFromToEvent e) { if (e.getBlock().getWorld() == w) e.setCancelled(true); }
    @EventHandler public void onChange(EntityChangeBlockEvent e) { if (e.getBlock().getWorld() == w) e.setCancelled(true); }
    @EventHandler public void onPhysics(BlockPhysicsEvent e) {
        if (e.getBlock().getWorld() != w) return;
        Material m = e.getBlock().getType();
        if (m == Material.SUGAR_CANE_BLOCK || m == Material.CACTUS || m == Material.CROPS || m == Material.CARROT || m == Material.POTATO || m == Material.NETHER_WARTS || m == Material.SOIL || m.name().contains("MUSHROOM")) e.setCancelled(true);
    }
}
