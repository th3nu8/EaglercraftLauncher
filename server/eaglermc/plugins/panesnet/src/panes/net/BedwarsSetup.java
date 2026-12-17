package panes.net;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Bedwars server: builds the lobby and the maps, and writes BedWars1058's settings and arena files, so the
 * server works with no in-game setup. Everything is written once; delete plugins/PanesNet/bedwars-built-v1 and
 * the map folders to rebuild.
 *
 * BedWars1058 (GPL-3.0, by Andrei Dascălu) runs the games: generators, shops, upgrades, beds and stats.
 */
public final class BedwarsSetup {
    private BedwarsSetup() {}

    static final String[] TEAM8 = {"Red", "Blue", "Green", "Yellow", "Aqua", "White", "Pink", "Gray"};
    static final DyeColor[] DYE8 = {DyeColor.RED, DyeColor.BLUE, DyeColor.LIME, DyeColor.YELLOW, DyeColor.LIGHT_BLUE, DyeColor.WHITE, DyeColor.PINK, DyeColor.GRAY};
    static final int[] WOOL8 = {14, 11, 5, 4, 3, 0, 6, 7};

    /** Maps: world name, display name, group, teams, players per team, palette. */
    static final Object[][] MAPS = {
            {"skyreach_solo", "Skyreach", "Solo", 8, 1, "stone"},
            {"frostfall_solo", "Frostfall", "Solo", 8, 1, "ice"},
            {"skyreach_duos", "Skyreach", "Doubles", 8, 2, "stone"},
            {"emberkeep_squads", "Emberkeep", "Squads", 4, 4, "nether"},
    };

    static String group(String s) {
        s = s.toLowerCase();
        if (s.startsWith("solo") || s.equals("1")) return "Solo";
        if (s.startsWith("doub") || s.startsWith("duo") || s.equals("2")) return "Doubles";
        if (s.startsWith("squad") || s.startsWith("quad") || s.equals("4")) return "Squads";
        return null;
    }

    static void join(Player p, String group) {
        if (group == null) return;
        if (Bukkit.getPluginManager().getPlugin("BedWars1058") == null) { p.sendMessage(ChatColor.RED + "Bedwars isn't running on this server right now."); return; }
        p.performCommand("bw join " + group);
    }

    /** Runs in onLoad, before BedWars1058 starts: main settings (lobby, groups, the hub as the lobby server). */
    static void writeConfig(PanesNet pl) {
        try {
            File dir = new File(pl.getDataFolder().getParentFile(), "BedWars1058");
            dir.mkdirs();
            File f = new File(dir, "config.yml");
            YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
            y.set("serverType", "MULTIARENA");
            y.set("lobbyServer", PanesNet.HUB);
            y.set("lobbyLoc", "0.5,101.0,0.5,180.0,0.0,world");
            y.set("arenaGroups", Arrays.asList("Solo", "Doubles", "Squads"));
            if (!y.isSet("storeLink")) y.set("storeLink", "");
            y.set("formatChat", true);
            y.save(f);
        } catch (Exception e) { pl.getLogger().warning("Couldn't write the BedWars1058 settings: " + e); }
    }

    /** Runs in onEnable, before BedWars1058's onEnable (loadbefore), so the arenas exist when it loads them. */
    static void enable(PanesNet pl) {
        World lobby = Bukkit.getWorlds().get(0);
        lobby.setGameRuleValue("doDaylightCycle", "false"); lobby.setGameRuleValue("doMobSpawning", "false");
        lobby.setTime(6000);
        File flag = new File(pl.getDataFolder(), "bedwars-built-v1");
        if (!flag.exists()) {
            pl.getLogger().info("Building the Bedwars lobby and maps (first start only)...");
            buildLobby(lobby);
            File arenas = new File(new File(pl.getDataFolder().getParentFile(), "BedWars1058"), "Arenas");
            arenas.mkdirs();
            for (Object[] m : MAPS) {
                String name = (String) m[0];
                if (new File(Bukkit.getWorldContainer(), name + "/region").exists()) continue;
                World w = Bukkit.createWorld(new WorldCreator(name).generator(new VoidGen()).generateStructures(false));
                YamlConfiguration y = new YamlConfiguration();
                buildMap(w, y, (String) m[1], (String) m[2], (Integer) m[3], (Integer) m[4], (String) m[5]);
                w.save();
                Bukkit.unloadWorld(w, true);
                try { y.save(new File(arenas, name + ".yml")); } catch (Exception e) { pl.getLogger().warning("Couldn't save arena " + name + ": " + e); }
            }
            try { flag.createNewFile(); } catch (Exception ignored) {}
        }
        Bukkit.getPluginManager().registerEvents(new org.bukkit.event.Listener() {
            @org.bukkit.event.EventHandler
            public void onVoid(org.bukkit.event.player.PlayerMoveEvent e) {
                if (e.getTo().getWorld() == lobby && e.getTo().getY() < 60) e.getPlayer().teleport(lobby.getSpawnLocation().add(0.5, 0, 0.5));
            }
        }, pl);
    }

    private static void buildLobby(World w) {
        w.setSpawnLocation(0, 101, 0);
        B.island(w, 0, 100, 0, 24, Material.GRASS, 0, Material.STONE, 0, 99);
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++)
            if (x * x + z * z <= 90) B.set(w, x, 100, z, Material.WOOL, WOOL8[Math.floorMod(x + z, 8)]);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            int x = (int) Math.round(Math.cos(a) * 15), z = (int) Math.round(Math.sin(a) * 15);
            for (int y = 101; y <= 103; y++) B.set(w, x, y, z, Material.COBBLE_WALL);
            B.set(w, x, 104, z, Material.WOOL, WOOL8[i]);
            B.set(w, x, 105, z, Material.SEA_LANTERN);
        }
        java.util.Random r = new java.util.Random(5);
        for (int i = 0; i < 14; i++) {
            int x = r.nextInt(40) - 20, z = r.nextInt(40) - 20;
            if (x * x + z * z < 300 || x * x + z * z > 420) continue;
            if (w.getBlockAt(x, 100, z).getType() == Material.GRASS) B.tree(w, x, 101, z, r.nextInt(3), 4 + r.nextInt(2));
        }
    }

    private static String loc(double x, double y, double z, float yaw) { return x + "," + y + "," + z + "," + yaw + ",0.0"; }

    /** Faces from a point towards the middle of the map. */
    private static float yawTo(double x, double z, double tx, double tz) {
        return (float) Math.toDegrees(Math.atan2(-(tx - x), tz - z));
    }

    private static void buildMap(World w, YamlConfiguration y, String display, String group, int teams, int perTeam, String palette) {
        Material base, accent, under; int baseD = 0, accD = 0, underD = 0;
        switch (palette) {
            case "ice": base = Material.SNOW_BLOCK; accent = Material.PACKED_ICE; under = Material.STONE; break;
            case "nether": base = Material.NETHER_BRICK; accent = Material.NETHERRACK; under = Material.NETHERRACK; break;
            default: base = Material.SMOOTH_BRICK; accent = Material.WOOD; accD = 1; under = Material.STONE; break;
        }
        int Y = 64;
        double R = teams == 8 ? 62 : 52;
        y.set("group", group);
        y.set("display-name", display);
        y.set("minPlayers", 2);
        y.set("maxInTeam", perTeam);
        y.set("allowSpectate", true);
        y.set("island-radius", 18);
        y.set("worldBorder", (int) R + 60);
        y.set("max-build-y", 120);

        for (int t = 0; t < teams; t++) {
            int ti = teams == 8 ? t : t * 2;   // squads use red, green, aqua, pink
            String name = TEAM8[ti];
            double a = 2 * Math.PI * t / teams;
            double cx = Math.round(Math.cos(a) * R), cz = Math.round(Math.sin(a) * R);
            double ox = -Math.cos(a), oz = -Math.sin(a);           // towards the middle
            double px = -oz, pz = ox;                              // sideways
            int ix = (int) cx, iz = (int) cz;
            // island: 15 x 15 with team-coloured wool edge
            B.island(w, ix, Y, iz, 10, base, baseD, under, underD, 1000 + t);
            for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
                boolean edge = Math.abs(dx) == 7 || Math.abs(dz) == 7;
                B.set(w, ix + dx, Y, iz + dz, edge ? Material.WOOL : base, edge ? WOOL8[ti] : baseD);
                if (!edge) for (int k = 1; k <= 3; k++) B.set(w, ix + dx, Y - k, iz + dz, under, underD);
            }
            // spawn in the middle; bed 5 blocks towards the centre; generator behind
            double sx = cx + 0.5, sz = cz + 0.5;
            int bx = (int) Math.round(cx + ox * 5), bz = (int) Math.round(cz + oz * 5);
            placeBed(w, bx, Y + 1, bz, ox, oz, DYE8[ti]);
            // defence ring of accent blocks around the bed
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                if (Math.abs(dx) == 2 || Math.abs(dz) == 2) B.set(w, bx + dx, Y, bz + dz, accent, accD);
            int gx = (int) Math.round(cx - ox * 5), gz = (int) Math.round(cz - oz * 5);
            B.fill(w, gx - 1, Y, gz - 1, gx + 1, Y, gz + 1, Material.IRON_BLOCK, 0);
            B.set(w, gx, Y, gz, Material.GOLD_BLOCK);
            // shop on one side, upgrades on the other
            double shx = cx + px * 4 + 0.5, shz = cz + pz * 4 + 0.5, upx = cx - px * 4 + 0.5, upz = cz - pz * 4 + 0.5;
            B.set(w, (int) Math.floor(shx), Y, (int) Math.floor(shz), Material.EMERALD_BLOCK);
            B.set(w, (int) Math.floor(upx), Y, (int) Math.floor(upz), Material.DIAMOND_BLOCK);
            String p = "Team." + name + ".";
            y.set(p + "Color", name.toUpperCase());
            y.set(p + "Spawn", loc(sx, Y + 1, sz, yawTo(sx, sz, 0, 0)));
            y.set(p + "Bed", loc(bx, Y + 1, bz, 0));
            y.set(p + "Shop", loc(shx, Y + 1, shz, yawTo(shx, shz, sx, sz)));
            y.set(p + "Upgrade", loc(upx, Y + 1, upz, yawTo(upx, upz, sx, sz)));
            y.set(p + "Iron", loc(gx + 0.5, Y + 1, gz + 0.5, 0));
            y.set(p + "Gold", loc(gx + 0.5, Y + 1, gz + 0.5, 0));
            y.set(p + "kill-drops-loc", loc(sx, Y + 1, sz, 0));
        }
        // diamond islands between the teams, emerald island in the middle
        List<String> dia = new ArrayList<>(), em = new ArrayList<>();
        int nd = teams == 8 ? 4 : 4;
        for (int i = 0; i < nd; i++) {
            double a = 2 * Math.PI * (i + 0.5) / nd;
            int x = (int) Math.round(Math.cos(a) * R * 0.62), z = (int) Math.round(Math.sin(a) * R * 0.62);
            B.island(w, x, Y, z, 5, accent, accD, under, underD, 2000 + i);
            B.set(w, x, Y, z, Material.DIAMOND_BLOCK);
            dia.add(loc(x + 0.5, Y + 1, z + 0.5, 0));
        }
        B.island(w, 0, Y + 2, 0, 11, base, baseD, under, underD, 3000);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) B.set(w, dx, Y + 2, dz, accent, accD);
        for (int[] d : new int[][]{{-2, -2}, {2, 2}}) {
            B.set(w, d[0], Y + 2, d[1], Material.EMERALD_BLOCK);
            em.add(loc(d[0] + 0.5, Y + 3, d[1] + 0.5, 0));
        }
        for (int[] d : new int[][]{{-6, 0}, {6, 0}, {0, -6}, {0, 6}}) {
            for (int k = 1; k <= 4; k++) B.set(w, d[0], Y + 2 + k, d[1], palette.equals("nether") ? Material.NETHER_FENCE : Material.FENCE);
            B.set(w, d[0], Y + 7, d[1], palette.equals("nether") ? Material.GLOWSTONE : Material.SEA_LANTERN);
        }
        y.set("generator.Diamond", dia);
        y.set("generator.Emerald", em);
        // waiting lobby high above the middle; BedWars1058 removes it when the game starts
        int wy = 110;
        B.fill(w, -9, wy, -9, 9, wy, 9, Material.STAINED_GLASS, 0);
        B.walls(w, -9, wy + 1, -9, 9, wy + 3, 9, Material.STAINED_GLASS, 3);
        y.set("waiting.Loc", loc(0.5, wy + 1, 0.5, 0));
        y.set("waiting.Pos1", loc(-9, wy, -9, 0));
        y.set("waiting.Pos2", loc(9, wy + 4, 9, 0));
        y.set("spectator-loc", loc(0.5, Y + 30, 0.5, 0));
    }

    @SuppressWarnings("deprecation")
    private static void placeBed(World w, int x, int y, int z, double ox, double oz, DyeColor color) {
        // the bed lies along the direction towards the middle (foot at x,z, head one further in)
        BlockFace f = Math.abs(ox) > Math.abs(oz) ? (ox > 0 ? BlockFace.EAST : BlockFace.WEST) : (oz > 0 ? BlockFace.SOUTH : BlockFace.NORTH);
        int dir = f == BlockFace.SOUTH ? 0 : f == BlockFace.WEST ? 1 : f == BlockFace.NORTH ? 2 : 3;
        Block foot = w.getBlockAt(x, y, z), head = foot.getRelative(f);
        foot.setType(Material.BED_BLOCK, false); foot.setData((byte) dir, false);
        head.setType(Material.BED_BLOCK, false); head.setData((byte) (dir | 8), false);
        for (Block b : new Block[]{foot, head}) {
            org.bukkit.block.BlockState st = b.getState();
            if (st instanceof org.bukkit.block.Bed) { ((org.bukkit.block.Bed) st).setColor(color); st.update(true, false); }
        }
    }
}
