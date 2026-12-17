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

/** The SkyBlock hub: the Village and the zones around it, all floating islands joined by warp pads. */
public final class World2 implements Listener {
    public static World w;

    public static final class Zone {
        public final String name, req; public final int x, y, z, r; public final ChatColor color;
        Zone(String name, int x, int y, int z, int r, ChatColor c, String req) { this.name = name; this.x = x; this.y = y; this.z = z; this.r = r; this.color = c; this.req = req; }
        public Location top() { return new Location(w, x + 0.5, y + 1, z + 0.5); }
    }
    public static final Map<String, Zone> ZONES = new LinkedHashMap<>();
    static void zone(String n, int x, int y, int z, int r, ChatColor c, String req) { ZONES.put(n, new Zone(n, x, y, z, r, c, req)); }
    static {
        zone("Village", 0, 70, 0, 55, ChatColor.AQUA, null);
        zone("Farm", 170, 70, 0, 46, ChatColor.YELLOW, null);
        zone("Forest", -170, 70, 0, 46, ChatColor.DARK_GREEN, null);
        zone("Coal Mine", 0, 70, -170, 40, ChatColor.GRAY, null);
        zone("Gold Mine", 0, 58, -260, 32, ChatColor.GOLD, "MINING:2");
        zone("Deep Caverns: Lapis Quarry", -90, 48, -330, 26, ChatColor.BLUE, "MINING:5");
        zone("Deep Caverns: Redstone Pit", 0, 40, -360, 24, ChatColor.RED, "MINING:7");
        zone("Deep Caverns: Emerald Cave", 90, 32, -330, 22, ChatColor.GREEN, "MINING:9");
        zone("Deep Caverns: Diamond Reserve", 90, 24, -420, 20, ChatColor.AQUA, "MINING:11");
        zone("Deep Caverns: Obsidian Sanctuary", -90, 16, -420, 18, ChatColor.DARK_PURPLE, "MINING:13");
        zone("Graveyard", 150, 70, 160, 42, ChatColor.DARK_GRAY, null);
        zone("Spider's Den", -150, 70, 160, 45, ChatColor.DARK_RED, "COMBAT:1");
        zone("Howling Woods", -150, 70, -170, 42, ChatColor.WHITE, "COMBAT:5");
        zone("Blazing Fortress", 160, 70, -170, 48, ChatColor.RED, "COMBAT:10");
        zone("The End", 0, 70, 280, 50, ChatColor.LIGHT_PURPLE, "COMBAT:12");
    }

    public static String zoneAt(Location l) {
        if (l.getWorld() == Islands.world) return "Your Island";
        if (Dungeons.isDungeonWorld(l.getWorld())) return "The Catacombs";
        if (l.getWorld() != w) return "";
        for (Zone z : ZONES.values()) {
            double dx = l.getX() - z.x, dz = l.getZ() - z.z;
            if (dx * dx + dz * dz <= (z.r + 10) * (z.r + 10) && Math.abs(l.getY() - z.y) < 40) return z.name;
        }
        return "Wilderness";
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
        w = Bukkit.getWorlds().get(0);
        w.setGameRuleValue("doMobSpawning", "false");
        w.setGameRuleValue("keepInventory", "true");
        w.setGameRuleValue("doFireTick", "false");
        w.setGameRuleValue("announceAdvancements", "false");
        w.setGameRuleValue("mobGriefing", "false");
        w.setSpawnLocation(0, 71, 8);
        File flag = new File(Data.dir, "hub-built-v1");
        List<Runnable> jobs = new ArrayList<>();
        if (!flag.exists()) {
            SB.log("Building the SkyBlock hub (first start only)...");
            jobs.add(World2::village); jobs.add(World2::farm); jobs.add(World2::forest); jobs.add(World2::mines); jobs.add(World2::deep);
            jobs.add(World2::graveyard); jobs.add(World2::spiders); jobs.add(World2::woods); jobs.add(World2::fortress); jobs.add(World2::end);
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
        Bukkit.getScheduler().runTaskLater(SB.p, () -> runChain(jobs, i + 1), 2);
    }

    static Zone z(String n) { return ZONES.get(n); }

    static void village() {
        Zone v = z("Village");
        island(w, v.x, v.y, v.z, v.r, Material.GRASS, 0, Material.STONE, 0, 11);
        for (int dx = -18; dx <= 18; dx++) for (int dz = -18; dz <= 18; dz++) {
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d <= 18) set(dx, v.y, dz, Material.SMOOTH_BRICK, d > 16.5 ? 3 : (dx + dz) % 7 == 0 ? 1 : 0);
        }
        for (int a = 0; a < 360; a += 2) for (int rr = 19; rr <= 21; rr++) {
            int x = (int) Math.round(Math.cos(Math.toRadians(a)) * rr), zz = (int) Math.round(Math.sin(Math.toRadians(a)) * rr);
            set(x, v.y, zz, Material.GRASS_PATH);
        }
        // fountain
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d <= 4.4) { set(dx, v.y, dz, Material.QUARTZ_BLOCK); set(dx, v.y + 1, dz, d > 3.4 ? Material.QUARTZ_BLOCK : Material.STATIONARY_WATER, d > 3.4 ? 1 : 0); }
        }
        for (int k = 1; k <= 4; k++) set(0, v.y + k, 0, Material.QUARTZ_BLOCK, 2);
        set(0, v.y + 5, 0, Material.SEA_LANTERN);
        // buildings around the ring: shops and services (NPCs stand in their doorways)
        int[][] spots = {{-14, -34}, {4, -34}, {24, -26}, {30, -8}, {30, 10}, {22, 26}, {4, 32}, {-14, 32}, {-32, 18}, {-34, -2}, {-30, -20}};
        Material[] walls = {Material.WOOD, Material.SANDSTONE, Material.SMOOTH_BRICK, Material.WOOD, Material.BRICK, Material.WOOD, Material.QUARTZ_BLOCK, Material.WOOD, Material.SANDSTONE, Material.SMOOTH_BRICK, Material.WOOD};
        int[] wallD = {0, 2, 0, 2, 0, 5, 0, 1, 2, 0, 3};
        for (int i = 0; i < spots.length; i++) {
            int x = spots[i][0], zz = spots[i][1];
            int side = Math.abs(zz) > Math.abs(x) ? (zz < 0 ? 2 : 0) : (x < 0 ? 1 : 3);
            house(x, v.y, zz, 9, 9, 4, walls[i], wallD[i], Material.WOOD, i % 2 == 0 ? 5 : 1, side);
        }
        // pond for fishing
        for (int dx = -7; dx <= 7; dx++) for (int dz = -5; dz <= 5; dz++) if (dx * dx / 49.0 + dz * dz / 25.0 <= 1) {
            set(38 + dx, v.y, 30 + dz, Material.STATIONARY_WATER); set(38 + dx, v.y - 1, 30 + dz, Material.STATIONARY_WATER); set(38 + dx, v.y - 2, 30 + dz, Material.SAND);
        }
        // warp hall: a pad per zone around the north-west
        int i = 0;
        for (Zone zz : ZONES.values()) {
            if (zz.name.equals("Village")) continue;
            double a = Math.toRadians(200 + i * 11);
            int x = (int) Math.round(Math.cos(a) * 44), zc = (int) Math.round(Math.sin(a) * 44);
            fill(x - 1, v.y, zc - 1, x + 1, v.y, zc + 1, Material.WOOL, i % 16);
            set(x, v.y, zc, Material.EMERALD_BLOCK);
            set(x, v.y + 1, zc, Material.GOLD_PLATE);
            i++;
        }
        // trees and lamps
        Random r = new Random(3);
        for (int k = 0; k < 60; k++) {
            int x = r.nextInt(100) - 50, zz = r.nextInt(100) - 50;
            if (Math.sqrt(x * x + zz * zz) < 24 || w.getBlockAt(x, v.y, zz).getType() != Material.GRASS || w.getBlockAt(x, v.y + 1, zz).getType() != Material.AIR) continue;
            boolean nearBuilding = false;
            for (int[] s : spots) if (x >= s[0] - 3 && x <= s[0] + 11 && zz >= s[1] - 3 && zz <= s[1] + 11) nearBuilding = true;
            if (nearBuilding) continue;
            if (r.nextInt(3) == 0) tree(w, x, v.y + 1, zz, r.nextInt(3), 5); else set(x, v.y + 1, zz, Material.RED_ROSE, r.nextInt(9));
        }
        for (int k = 0; k < 16; k++) {
            double a = k * Math.PI / 8;
            int x = (int) Math.round(Math.cos(a) * 22.5), zz = (int) Math.round(Math.sin(a) * 22.5);
            for (int y = 1; y <= 3; y++) set(x, v.y + y, zz, Material.FENCE);
            set(x, v.y + 4, zz, Material.GLOWSTONE);
        }
        // dungeon gate: a dark arch on the east side
        for (int y = 1; y <= 6; y++) for (int s = -3; s <= 3; s++) if (Math.abs(s) == 3 || y == 6) set(46, v.y + y, s, Material.SMOOTH_BRICK, 2);
        fill(46, v.y + 1, -2, 46, v.y + 5, 2, Material.STAINED_GLASS, 15);
    }

    static void farm() {
        Zone f = z("Farm");
        island(w, f.x, f.y, f.z, f.r, Material.GRASS, 0, Material.DIRT, 0, 21);
        Material[] crops = {Material.CROPS, Material.CARROT, Material.POTATO};
        // three crop fields with water channels, each 15 x 15
        for (int c = 0; c < 3; c++) {
            int x0 = f.x - 36 + c * 17, z0 = f.z - 30;
            for (int dx = 0; dx < 15; dx++) for (int dz = 0; dz < 15; dz++) {
                if (dz % 5 == 2) { set(x0 + dx, f.y, z0 + dz, Material.STATIONARY_WATER); continue; }
                set(x0 + dx, f.y, z0 + dz, Material.SOIL, 7);
                set(x0 + dx, f.y + 1, z0 + dz, crops[c], 7);
            }
        }
        // pumpkin and melon patches
        for (int dx = 0; dx < 12; dx++) for (int dz = 0; dz < 10; dz++) {
            set(f.x + 16 + dx, f.y, f.z - 30 + dz, Material.DIRT);
            if ((dx + dz) % 2 == 0) set(f.x + 16 + dx, f.y + 1, f.z - 30 + dz, Material.PUMPKIN);
            set(f.x + 16 + dx, f.y, f.z - 16 + dz, Material.DIRT);
            if ((dx + dz) % 2 == 0) set(f.x + 16 + dx, f.y + 1, f.z - 16 + dz, Material.MELON_BLOCK);
        }
        // sugar cane along a stream, cactus on sand, mushrooms on mycelium
        for (int dx = -30; dx <= 10; dx++) {
            set(f.x + dx, f.y, f.z + 6, Material.STATIONARY_WATER);
            for (int s : new int[]{5, 7}) { set(f.x + dx, f.y, f.z + s, Material.SAND); for (int k = 1; k <= 3; k++) set(f.x + dx, f.y + k, f.z + s, Material.SUGAR_CANE_BLOCK); }
        }
        for (int dx = 0; dx < 12; dx++) for (int dz = 0; dz < 8; dz++) {
            set(f.x + 16 + dx, f.y, f.z + 4 + dz, Material.SAND);
            if (dx % 2 == 0 && dz % 2 == 0) for (int k = 1; k <= 3; k++) set(f.x + 16 + dx, f.y + k, f.z + 4 + dz, Material.CACTUS);
        }
        for (int dx = 0; dx < 10; dx++) for (int dz = 0; dz < 8; dz++) {
            set(f.x - 36 + dx, f.y, f.z + 14 + dz, Material.MYCEL);
            if ((dx * 3 + dz) % 3 == 0) set(f.x - 36 + dx, f.y + 1, f.z + 14 + dz, (dx + dz) % 2 == 0 ? Material.RED_MUSHROOM : Material.BROWN_MUSHROOM);
        }
        // animal pen
        for (int dx = 0; dx <= 22; dx++) for (int dz = 0; dz <= 16; dz++) if (dx == 0 || dz == 0 || dx == 22 || dz == 16) set(f.x - 18 + dx, f.y + 1, f.z + 18 + dz, Material.FENCE);
        set(f.x - 7, f.y + 1, f.z + 18, Material.FENCE_GATE);
        // lake for fishing
        for (int dx = -9; dx <= 9; dx++) for (int dz = -6; dz <= 6; dz++) if (dx * dx / 81.0 + dz * dz / 36.0 <= 1) {
            set(f.x + 28 + dx, f.y, f.z + 24 + dz, Material.STATIONARY_WATER); set(f.x + 28 + dx, f.y - 1, f.z + 24 + dz, Material.STATIONARY_WATER);
            set(f.x + 28 + dx, f.y - 2, f.z + 24 + dz, Material.STATIONARY_WATER); set(f.x + 28 + dx, f.y - 3, f.z + 24 + dz, Material.CLAY);
        }
        house(f.x - 6, f.y, f.z - 10, 11, 9, 5, Material.WOOD, 5, Material.WOOD, 1, 0);
    }

    static void forest() {
        Zone f = z("Forest");
        island(w, f.x, f.y, f.z, f.r, Material.GRASS, 0, Material.DIRT, 0, 31);
        Random r = new Random(9);
        for (int k = 0; k < 160; k++) {
            int dx = r.nextInt(84) - 42, dz = r.nextInt(84) - 42;
            if (dx * dx + dz * dz > 40 * 40 || dx * dx + dz * dz < 36) continue;
            int x = f.x + dx, zz = f.z + dz;
            if (w.getBlockAt(x, f.y, zz).getType() != Material.GRASS || w.getBlockAt(x, f.y + 1, zz).getType() != Material.AIR) continue;
            int sector = (int) ((Math.atan2(dz, dx) + Math.PI) / (Math.PI * 2) * 6) % 6;
            tree(w, x, f.y + 1, zz, sector, 5 + r.nextInt(3));
        }
        house(f.x - 4, f.y, f.z - 4, 9, 9, 4, Material.LOG, 1, Material.WOOD, 1, 1);
    }

    static void mines() {
        Zone c = z("Coal Mine");
        island(w, c.x, c.y - 1, c.z, c.r, Material.STONE, 0, Material.STONE, 0, 41);
        ores(c.x, c.y, c.z, c.r - 2, 7, Material.STONE, Material.COAL_ORE, 0.14, Material.COBBLESTONE, 0.18, Material.IRON_ORE, 0.02);
        fill(c.x - 6, c.y, c.z - 6, c.x + 6, c.y + 3, c.z + 6, Material.AIR, 0);
        fill(c.x - 6, c.y - 1, c.z - 6, c.x + 6, c.y - 1, c.z + 6, Material.WOOD, 0);
        Zone g = z("Gold Mine");
        island(w, g.x, g.y - 1, g.z, g.r, Material.STONE, 0, Material.STONE, 0, 42);
        ores(g.x, g.y, g.z, g.r - 2, 8, Material.STONE, Material.GOLD_ORE, 0.12, Material.IRON_ORE, 0.14, Material.COAL_ORE, 0.05);
        fill(g.x - 5, g.y, g.z - 5, g.x + 5, g.y + 3, g.z + 5, Material.AIR, 0);
        fill(g.x - 5, g.y - 1, g.z - 5, g.x + 5, g.y - 1, g.z + 5, Material.WOOD, 0);
    }

    static void deep() {
        Object[][] layers = {
                {"Deep Caverns: Lapis Quarry", Material.LAPIS_ORE, 0.16, Material.COAL_ORE, 0.04},
                {"Deep Caverns: Redstone Pit", Material.REDSTONE_ORE, 0.16, Material.GOLD_ORE, 0.03},
                {"Deep Caverns: Emerald Cave", Material.EMERALD_ORE, 0.10, Material.REDSTONE_ORE, 0.05},
                {"Deep Caverns: Diamond Reserve", Material.DIAMOND_ORE, 0.09, Material.DIAMOND_BLOCK, 0.01},
                {"Deep Caverns: Obsidian Sanctuary", Material.OBSIDIAN, 0.2, Material.DIAMOND_BLOCK, 0.02},
        };
        long seed = 50;
        for (Object[] l : layers) {
            Zone d = z((String) l[0]);
            island(w, d.x, d.y - 1, d.z, d.r, Material.STONE, 0, Material.STONE, 0, seed++);
            ores(d.x, d.y, d.z, d.r - 2, 9, Material.STONE, (Material) l[1], (Double) l[2], (Material) l[3], (Double) l[4]);
            fill(d.x - 4, d.y, d.z - 4, d.x + 4, d.y + 3, d.z + 4, Material.AIR, 0);
            fill(d.x - 4, d.y - 1, d.z - 4, d.x + 4, d.y - 1, d.z + 4, Material.WOOD, 1);
            set(d.x, d.y + 3, d.z, Material.GLOWSTONE);
        }
    }

    static void graveyard() {
        Zone g = z("Graveyard");
        island(w, g.x, g.y, g.z, g.r, Material.GRASS, 0, Material.DIRT, 0, 61);
        Random r = new Random(7);
        for (int dx = -g.r; dx <= g.r; dx++) for (int dz = -g.r; dz <= g.r; dz++)
            if (w.getBlockAt(g.x + dx, g.y, g.z + dz).getType() == Material.GRASS && r.nextInt(3) == 0) set(g.x + dx, g.y, g.z + dz, Material.DIRT, 1);
        for (int k = 0; k < 40; k++) {
            int x = g.x + r.nextInt(60) - 30, zz = g.z + r.nextInt(60) - 30;
            if (w.getBlockAt(x, g.y + 1, zz).getType() != Material.AIR || w.getBlockAt(x, g.y, zz).getType() == Material.AIR) continue;
            set(x, g.y + 1, zz, Material.COBBLE_WALL); set(x, g.y + 2, zz, Material.STEP, 3);
            set(x, g.y, zz + 1, Material.DIRT, 1); set(x, g.y, zz + 2, Material.DIRT, 1);
            if (r.nextInt(4) == 0) set(x + 1, g.y + 1, zz, Material.DEAD_BUSH);
        }
        // the crypt
        house(g.x + 14, g.y, g.z + 14, 13, 11, 5, Material.SMOOTH_BRICK, 2, Material.SMOOTH_BRICK, 0, 1);
        for (int k = 0; k < 6; k++) { int x = g.x + r.nextInt(70) - 35, zz = g.z + r.nextInt(70) - 35; if (w.getBlockAt(x, g.y + 1, zz).getType() == Material.AIR && w.getBlockAt(x, g.y, zz).getType() != Material.AIR) for (int h = 1; h <= 5; h++) set(x, g.y + h, zz, Material.LOG_2, 1); }
    }

    static void spiders() {
        Zone s = z("Spider's Den");
        island(w, s.x, s.y, s.z, s.r, Material.STONE, 0, Material.STONE, 0, 71);
        Random r = new Random(8);
        for (int dx = -s.r; dx <= s.r; dx++) for (int dz = -s.r; dz <= s.r; dz++) {
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > s.r * 0.85 || w.getBlockAt(s.x + dx, s.y, s.z + dz).getType() == Material.AIR) continue;
            int h = (int) Math.max(0, (1 - d / (s.r * 0.85)) * 22 + r.nextInt(2));
            for (int k = 1; k <= h; k++) set(s.x + dx, s.y + k, s.z + dz, r.nextInt(4) == 0 ? Material.MOSSY_COBBLESTONE : r.nextInt(5) == 0 ? Material.GRAVEL : Material.STONE);
            if (r.nextInt(14) == 0) set(s.x + dx, s.y + h + 1, s.z + dz, Material.WEB);
        }
    }

    static void woods() {
        Zone h = z("Howling Woods");
        island(w, h.x, h.y, h.z, h.r, Material.DIRT, 2, Material.DIRT, 0, 81);
        Random r = new Random(10);
        for (int k = 0; k < 110; k++) {
            int dx = r.nextInt(80) - 40, dz = r.nextInt(80) - 40;
            if (dx * dx + dz * dz > 37 * 37) continue;
            if (w.getBlockAt(h.x + dx, h.y + 1, h.z + dz).getType() != Material.AIR) continue;
            tree(w, h.x + dx, h.y + 1, h.z + dz, r.nextBoolean() ? 5 : 1, 6 + r.nextInt(4));
        }
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) for (int y = 1; y <= 12; y++) set(h.x + dx, h.y + y, h.z + dz, Material.AIR);
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) set(h.x + dx, h.y, h.z + dz, Material.GRASS);
    }

    static void fortress() {
        Zone f = z("Blazing Fortress");
        island(w, f.x, f.y, f.z, f.r, Material.NETHERRACK, 0, Material.NETHERRACK, 0, 91);
        Random r = new Random(12);
        for (int dx = -f.r; dx <= f.r; dx++) for (int dz = -f.r; dz <= f.r; dz++) {
            Block b = w.getBlockAt(f.x + dx, f.y, f.z + dz);
            if (b.getType() != Material.NETHERRACK) continue;
            int roll = r.nextInt(100);
            if (roll < 4) set(f.x + dx, f.y + 1, f.z + dz, Material.QUARTZ_ORE);
            else if (roll < 6) set(f.x + dx, f.y + 1, f.z + dz, Material.GLOWSTONE);
            else if (roll < 9) set(f.x + dx, f.y + 1, f.z + dz, Material.NETHERRACK);
        }
        // fortress walls and towers
        for (int dx = -14; dx <= 14; dx++) for (int dz = -14; dz <= 14; dz++) if (Math.abs(dx) == 14 || Math.abs(dz) == 14)
            for (int y = 1; y <= 6; y++) if (!(Math.abs(dx) <= 2 && y <= 4)) set(f.x + dx, f.y + y, f.z + dz, Material.NETHER_BRICK);
        for (int[] c : new int[][]{{-14, -14}, {14, -14}, {-14, 14}, {14, 14}}) fill(f.x + c[0] - 1, f.y + 1, f.z + c[1] - 1, f.x + c[0] + 1, f.y + 10, f.z + c[1] + 1, Material.NETHER_BRICK, 0);
        fill(f.x - 13, f.y + 1, f.z - 13, f.x + 13, f.y + 5, f.z + 13, Material.AIR, 0);
        fill(f.x - 13, f.y, f.z - 13, f.x + 13, f.y, f.z + 13, Material.NETHER_BRICK, 0);
        // lava pools and a nether wart farm on soul sand
        for (int k = 0; k < 6; k++) { int x = f.x + r.nextInt(70) - 35, zz = f.z + r.nextInt(70) - 35; if (Math.abs(x - f.x) < 16 && Math.abs(zz - f.z) < 16) continue; fill(x - 2, f.y, zz - 2, x + 2, f.y, zz + 2, Material.STATIONARY_LAVA, 0); }
        for (int dx = 0; dx < 10; dx++) for (int dz = 0; dz < 6; dz++) { set(f.x + 20 + dx, f.y, f.z - 3 + dz, Material.SOUL_SAND); set(f.x + 20 + dx, f.y + 1, f.z - 3 + dz, Material.NETHER_WARTS, 3); }
    }

    static void end() {
        Zone e = z("The End");
        island(w, e.x, e.y, e.z, e.r, Material.ENDER_STONE, 0, Material.ENDER_STONE, 0, 101);
        Random r = new Random(13);
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4;
            int x = e.x + (int) Math.round(Math.cos(a) * 32), zz = e.z + (int) Math.round(Math.sin(a) * 32);
            int h = 10 + r.nextInt(12);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = 1; y <= h; y++) set(x + dx, e.y + y, zz + dz, Material.OBSIDIAN);
            set(x, e.y + h + 1, zz, Material.SEA_LANTERN);
        }
        for (int k = 0; k < 120; k++) { int x = e.x + r.nextInt(90) - 45, zz = e.z + r.nextInt(90) - 45; if (w.getBlockAt(x, e.y, zz).getType() == Material.ENDER_STONE && w.getBlockAt(x, e.y + 1, zz).getType() == Material.AIR) set(x, e.y + 1, zz, r.nextInt(5) == 0 ? Material.OBSIDIAN : Material.ENDER_STONE); }
        // the dragon altar: eight frames around a portal-less pit
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4;
            set(e.x + (int) Math.round(Math.cos(a) * 4), e.y + 1, e.z + (int) Math.round(Math.sin(a) * 4), Material.ENDER_PORTAL_FRAME, 0);
        }
        fill(e.x - 6, e.y, e.z - 6, e.x + 6, e.y, e.z + 6, Material.OBSIDIAN, 0);
        for (int k = 0; k < 8; k++) { double a = k * Math.PI / 4; set(e.x + (int) Math.round(Math.cos(a) * 4), e.y + 1, e.z + (int) Math.round(Math.sin(a) * 4), Material.ENDER_PORTAL_FRAME, 0); }
    }

    // ---------------------------------------------------------------- fairy souls

    static List<int[]> souls = new ArrayList<>();
    static final Set<UUID> SOUL_STANDS = new HashSet<>();

    static void placeSouls() {
        Random r = new Random(1234);
        List<int[]> l = new ArrayList<>();
        for (Zone z : ZONES.values()) {
            int n = z.name.equals("Village") ? 6 : 2;
            for (int k = 0, tries = 0; k < n && tries < 200; tries++) {
                int x = z.x + r.nextInt(z.r * 2) - z.r, zz = z.z + r.nextInt(z.r * 2) - z.r;
                for (int y = z.y + 25; y > z.y - 5; y--) {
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
        Zone v = z("Village");
        for (Zone zz : ZONES.values()) {
            if (zz.name.equals("Village")) continue;
            double a = Math.toRadians(200 + i * 11);
            int x = (int) Math.round(Math.cos(a) * 44), zc = (int) Math.round(Math.sin(a) * 44);
            OURS.add(U.holo(new Location(w, x + 0.5, v.y + 2.6, zc + 0.5), zz.color + zz.name.replace("Deep Caverns: ", "")).getUniqueId());
            if (zz.req != null) OURS.add(U.holo(new Location(w, x + 0.5, v.y + 2.25, zc + 0.5), "&7" + Reqs.label(zz.req)).getUniqueId());
            // a return pad in each zone
            Location back = Mobs.ground(zz.top(), 2);
            if (back != null) {
                set(back.getBlockX(), back.getBlockY(), back.getBlockZ(), Material.GOLD_PLATE);
                OURS.add(U.holo(back.clone().add(0, 1.6, 0), "&b&lTo the Village").getUniqueId());
            }
            i++;
        }
        OURS.add(U.holo(new Location(w, 46.5, v.y + 8, 0.5), "&c&lTHE CATACOMBS").getUniqueId());
        OURS.add(U.holo(new Location(w, 0.5, v.y + 7.5, 0.5), "&b&lSKYBLOCK").getUniqueId());
        OURS.add(U.holo(new Location(w, 0.5, v.y + 7.1, 0.5), "&7Nether Star menu: slot 9").getUniqueId());
        Zone e = z("The End");
        OURS.add(U.holo(new Location(w, e.x + 0.5, e.y + 4, e.z + 0.5), "&5&lDRAGON ALTAR").getUniqueId());
        OURS.add(U.holo(new Location(w, e.x + 0.5, e.y + 3.6, e.z + 0.5), "&7Place 8 Summoning Eyes").getUniqueId());
        spawners();
    }

    static void sp(String zone, String mob, int dx, int dz, double r, int max, int every) {
        Zone z = z(zone);
        int y = z.y;
        Mobs.SPAWNERS.add(new Mobs.Spawner(zone, mob, new Location(w, z.x + dx + 0.5, y + 1, z.z + dz + 0.5), r, max, every));
    }

    static void spawners() {
        Mobs.SPAWNERS.clear();
        sp("Farm", "chicken", -10, 25, 7, 4, 6); sp("Farm", "cow", -4, 25, 7, 4, 6); sp("Farm", "pig", 0, 25, 7, 3, 6); sp("Farm", "sheep", -12, 28, 7, 3, 6); sp("Farm", "rabbit", 0, 30, 6, 2, 8);
        sp("Graveyard", "zombie", -10, -10, 18, 8, 4); sp("Graveyard", "zombie_villager", 10, -10, 16, 4, 6); sp("Graveyard", "crypt_ghoul", 20, 20, 6, 4, 10);
        sp("Spider's Den", "splitter_spider", -20, 0, 12, 5, 5); sp("Spider's Den", "dasher_spider", 20, 10, 12, 4, 5); sp("Spider's Den", "weaver_spider", 0, -22, 12, 4, 5);
        sp("Spider's Den", "cave_spider", 0, 22, 10, 4, 6); sp("Spider's Den", "gravel_skeleton", 25, -20, 10, 4, 6);
        sp("Howling Woods", "howling_wolf", -15, 15, 14, 6, 5); sp("Howling Woods", "pack_spirit", 15, -15, 14, 4, 8); sp("Howling Woods", "old_wolf", 20, 20, 8, 2, 20);
        sp("Coal Mine", "sneaky_creeper", 15, 15, 14, 3, 10);
        sp("Deep Caverns: Lapis Quarry", "lapis_zombie", 0, 0, 16, 6, 5); sp("Deep Caverns: Redstone Pit", "redstone_pigman", 0, 0, 15, 6, 5);
        sp("Deep Caverns: Emerald Cave", "emerald_slime", 0, 0, 14, 6, 5); sp("Deep Caverns: Diamond Reserve", "diamond_zombie", 0, 0, 12, 4, 6);
        sp("Deep Caverns: Diamond Reserve", "diamond_skeleton", 0, 0, 12, 3, 6);
        sp("Blazing Fortress", "blaze", 0, 0, 11, 5, 6); sp("Blazing Fortress", "magma_cube", 25, 20, 14, 6, 5); sp("Blazing Fortress", "ghast", -25, 25, 10, 2, 15);
        sp("Blazing Fortress", "wither_skeleton", -20, -25, 12, 4, 8);
        sp("The End", "enderman", 20, 20, 18, 8, 4); sp("The End", "void_acolyte", -20, -20, 16, 5, 7); sp("The End", "endermite", 20, -20, 12, 4, 6); sp("The End", "obsidian_defender", -20, 20, 12, 4, 7);
        // world bosses: one each, back a while after they die
        sp("Spider's Den", "brood_queen", 0, 0, 3, 1, 600);
        sp("Howling Woods", "alpha_wolf", 0, 0, 3, 1, 900);
        sp("Blazing Fortress", "magma_warden", 0, 0, 3, 1, 900);
        sp("Graveyard", "grave_lord", 20, 20, 3, 1, 900);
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
                if (!zone.equals("Village")) { spawn(p); return; }
                // which warp pad?
                int i = 0;
                for (Zone zz : ZONES.values()) {
                    if (zz.name.equals("Village")) continue;
                    double a = Math.toRadians(200 + i * 11);
                    int x = (int) Math.round(Math.cos(a) * 44), zc = (int) Math.round(Math.sin(a) * 44);
                    if (b.getX() == x && b.getZ() == zc) { warp(p, zz.name); return; }
                    i++;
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
