package panes.sb;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.material.MaterialData;

import java.util.Random;

/**
 * Terrain for the SkyBlock hub: one landmass in the sea. Each zone shapes the land around it (a flat village and
 * farm, forest hills, a mountain with an open quarry, a gold cave and five cavern layers under it, a volcano for the
 * Blazing Fortress, a rocky hill for the Spider's Den...). Everything is a pure function of x and z, so builders
 * and NPC placement can ask for the ground height without loading chunks.
 */
public class HubGen extends ChunkGenerator {
    public static final int SEA = 62;
    // zone centres (keep in step with World2.ZONES)
    static final int MX = 20, MZ = -265;                // mountain / mines
    static final int QX = 0, QZ = -175, QR = 42;        // quarry (Coal Mine)
    static final int GY = 58;                           // gold cave floor
    public static final int[] DEEP = {50, 43, 36, 29, 22};   // cavern floors, top to bottom
    static final int SHAFT_X = 40, SHAFT_Z = -260;

    // ---------------------------------------------------------------- noise

    static double hash(int x, int z, int s) {
        long h = s * 0x9E3779B97F4A7C15L ^ x * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        h ^= h >>> 33; h *= 0xff51afd7ed558ccdL; h ^= h >>> 33; h *= 0xc4ceb9fe1a85ec53L; h ^= h >>> 33;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }
    static double smooth(double t) { return t * t * (3 - 2 * t); }
    static double noise(double x, double z, int s) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = smooth(x - x0), fz = smooth(z - z0);
        double a = hash(x0, z0, s), b = hash(x0 + 1, z0, s), c = hash(x0, z0 + 1, s), d = hash(x0 + 1, z0 + 1, s);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fz;
    }
    static double fbm(double x, double z, int s) { return noise(x, z, s) * 0.55 + noise(x * 2.1, z * 2.1, s + 1) * 0.3 + noise(x * 4.3, z * 4.3, s + 2) * 0.15; }
    static double clamp(double v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
    static double dist(double x, double z, double cx, double cz) { double dx = x - cx, dz = z - cz; return Math.sqrt(dx * dx + dz * dz); }
    /** 1 at the centre, 0 at radius r, smooth in between. */
    static double bump(double x, double z, double cx, double cz, double r) { return smooth(clamp(1 - dist(x, z, cx, cz) / r)); }
    /** 1 inside r - edge, 0 outside r. */
    static double plateau(double x, double z, double cx, double cz, double r, double edge) { return smooth(clamp((r - dist(x, z, cx, cz)) / edge)); }

    // ---------------------------------------------------------------- height

    /** Ground height (the top solid block) at x, z. */
    public static int height(int x, int z) {
        double coast = coast(x, z);
        double d0 = dist(x, z, 0, 0);
        double h;
        if (d0 > coast) h = Math.max(40, 57 - (d0 - coast) / 3);
        else {
            h = 68 + (fbm(x / 110.0, z / 110.0, 3) - 0.5) * 12;
            double beach = clamp((coast - d0) / 22);
            h = 61 + (h - 61) * smooth(beach);
        }
        // forest and howling woods: rolling hills
        h += bump(x, z, -240, 20, 95) * (fbm(x / 45.0, z / 45.0, 11) - 0.35) * 16;
        h += bump(x, z, -230, -230, 90) * (fbm(x / 40.0, z / 40.0, 12) - 0.3) * 20;
        // mountain over the mines
        double m = bump(x, z, MX, MZ, 135);
        h += m * 76 + (fbm(x / 30.0, z / 30.0, 13) - 0.5) * 14 * m;
        // spider's den: a rocky hill
        double sp = bump(x, z, -210, 220, 70);
        h += sp * 34 + (fbm(x / 14.0, z / 14.0, 14) - 0.5) * 10 * sp;
        // volcano for the blazing fortress, with a crater
        double vd = dist(x, z, 255, -245), v = bump(x, z, 255, -245, 70);
        h += v * 36;
        if (vd < 13) h = 96;
        // flat places: village, farm, graveyard, the fortress yard
        h = lerp(h, 70, plateau(x, z, 0, 0, 82, 22));
        h = lerp(h, 69, plateau(x, z, 240, 20, 82, 20));
        h = lerp(h, 69 + (noise(x / 6.0, z / 6.0, 15) - 0.5) * 2, plateau(x, z, 210, 220, 66, 18));
        h = lerp(h, 70, plateau(x, z, 215, -215, 30, 10));
        // the open quarry: terraces stepping down to the Coal Mine floor
        double qd = dist(x, z, QX, QZ);
        if (qd < QR) {
            double t = Math.pow(qd / QR, 1.4);
            double terr = GY + Math.floor(t * 18);
            h = Math.min(h, terr);
        }
        // lakes
        if (dist(x, z, 300, 85) < 24) h = Math.min(h, 60 + dist(x, z, 300, 85) / 24 * 8);
        if (dist(x, z, -32, 60) < 10) h = Math.min(h, 66 + dist(x, z, -32, 60) / 10 * 3);
        return (int) Math.round(h);
    }

    static double coast(int x, int z) {
        double ang = Math.atan2(z, x);
        return 395 + (noise(Math.cos(ang) * 3 + 10, Math.sin(ang) * 3 + 10, 7) - 0.5) * 70;
    }

    /** Water surface for lakes and the sea (0 = none: inland dips stay dry). */
    public static int water(int x, int z) {
        if (dist(x, z, 300, 85) < 24) return 67;
        if (dist(x, z, -32, 60) < 10) return 69;
        return dist(x, z, 0, 0) > coast(x, z) - 30 ? SEA : 0;
    }

    static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    // ---------------------------------------------------------------- underground spaces

    /** True where the mines are hollow: the tunnel, the gold cave, the cavern layers and the ladder shaft. */
    public static boolean hollow(int x, int y, int z) {
        // tunnel from the quarry floor into the mountain
        if (y > GY && y <= GY + 4) {
            double t = clamp((QZ - 30 - z) / 60.0);
            double cx = QX + (MX - QX) * t;
            if (z <= QZ - 8 && z >= MZ + 15 && Math.abs(x - cx) <= 2) return true;
        }
        double dx = x - MX, dz = z - MZ;
        double hd = Math.sqrt(dx * dx + dz * dz);
        // gold cave: a wide dome
        if (y > GY && hd < 34 && (hd * hd) / (34.0 * 34) + Math.pow((y - GY) / 11.0, 2) < 1) return true;
        // cavern layers
        for (int f : DEEP) if (y > f && y <= f + 5 && hd < 25 + noise(x / 5.0, z / 5.0, f) * 4) return true;
        // shaft between them
        if (Math.abs(x - SHAFT_X) <= 1 && Math.abs(z - SHAFT_Z) <= 1 && y > DEEP[DEEP.length - 1] && y <= GY + 1) return true;
        // the crypt under the graveyard
        if (x >= 214 && x <= 236 && z >= 230 && z <= 246 && y > 58 && y <= 64) return true;
        return false;
    }

    /** Which ore a stone block becomes, by where it is. */
    static Material ore(int x, int y, int z, Random r) {
        double roll = hash(x * 7 + y, z * 13 - y, 99);
        double hd = dist(x, z, MX, MZ);
        if (dist(x, z, QX, QZ) < QR + 6 && y >= GY - 2) return roll < 0.14 ? Material.COAL_ORE : roll < 0.16 ? Material.IRON_ORE : roll < 0.3 ? Material.COBBLESTONE : null;
        if (hd < 40 && y >= GY - 2 && y <= GY + 13) return roll < 0.09 ? Material.GOLD_ORE : roll < 0.2 ? Material.IRON_ORE : roll < 0.24 ? Material.COAL_ORE : null;
        Material[][] layers = {{Material.LAPIS_ORE, Material.COAL_ORE}, {Material.REDSTONE_ORE, Material.GOLD_ORE}, {Material.EMERALD_ORE, Material.REDSTONE_ORE},
                {Material.DIAMOND_ORE, Material.DIAMOND_BLOCK}, {Material.OBSIDIAN, Material.DIAMOND_BLOCK}};
        for (int i = 0; i < DEEP.length; i++) {
            int f = DEEP[i];
            if (y >= f - 1 && y <= f + 6 && hd < 32) {
                double a = i == 4 ? 0.22 : i == 3 ? 0.08 : 0.15, b = i >= 3 ? 0.012 : 0.04;
                return roll < a ? layers[i][0] : roll < a + b ? layers[i][1] : null;
            }
        }
        if (hd < 140 && y > 40) return roll < 0.012 ? Material.COAL_ORE : roll < 0.016 ? Material.IRON_ORE : null;
        return null;
    }

    // ---------------------------------------------------------------- surface materials and biomes

    static String region(int x, int z) {
        if (dist(x, z, 0, 0) < 90) return "village";
        if (dist(x, z, 240, 20) < 90) return "farm";
        if (dist(x, z, -240, 20) < 95) return "forest";
        if (dist(x, z, MX, MZ) < 140 || dist(x, z, QX, QZ) < QR + 8) return "mountain";
        if (dist(x, z, 210, 220) < 80) return "graveyard";
        if (dist(x, z, -210, 220) < 85) return "spider";
        if (dist(x, z, -230, -230) < 95) return "woods";
        if (dist(x, z, 250, -240) < 100) return "fortress";
        return "plains";
    }

    static final MaterialData STONE = md(Material.STONE, 0), DIRT = md(Material.DIRT, 0), GRASS = md(Material.GRASS, 0), SAND = md(Material.SAND, 0),
            WATER = md(Material.STATIONARY_WATER, 0), BEDROCK = md(Material.BEDROCK, 0), GRAVEL = md(Material.GRAVEL, 0), LAVA = md(Material.STATIONARY_LAVA, 0);
    @SuppressWarnings("deprecation")
    static MaterialData md(Material m, int d) { return new MaterialData(m, (byte) d); }

    @Override
    public ChunkData generateChunkData(World world, Random random, int cx, int cz, BiomeGrid biome) {
        ChunkData c = createChunkData(world);
        Random r = new Random(cx * 341873128712L + cz * 132897987541L);
        for (int lx = 0; lx < 16; lx++)
            for (int lz = 0; lz < 16; lz++) {
                int x = cx * 16 + lx, z = cz * 16 + lz;
                int h = height(x, z), wl = water(x, z);
                String reg = region(x, z);
                biome.setBiome(lx, lz, biomeOf(reg, h));
                c.setBlock(lx, 0, lz, BEDROCK);
                MaterialData top, under;
                double n = hash(x, z, 5);
                switch (reg) {
                    case "mountain":
                        top = h > 128 ? md(Material.SNOW_BLOCK, 0) : h > 100 ? (n < 0.5 ? STONE : GRAVEL) : h > 85 ? (n < 0.6 ? STONE : GRASS) : GRASS;
                        if (dist(x, z, QX, QZ) < QR) top = STONE;
                        under = top == GRASS ? DIRT : STONE; break;
                    case "graveyard": top = n < 0.4 ? md(Material.DIRT, 1) : n < 0.55 ? md(Material.DIRT, 2) : GRASS; under = DIRT; break;
                    case "spider": top = h > 74 ? (n < 0.55 ? STONE : n < 0.8 ? md(Material.MOSSY_COBBLESTONE, 0) : GRAVEL) : GRASS; under = h > 74 ? STONE : DIRT; break;
                    case "woods": top = n < 0.55 ? md(Material.DIRT, 2) : GRASS; under = DIRT; break;
                    case "fortress": top = dist(x, z, 255, -245) < 45 ? (n < 0.7 ? md(Material.NETHERRACK, 0) : n < 0.85 ? md(Material.MAGMA, 0) : md(Material.SOUL_SAND, 0)) : (n < 0.5 ? md(Material.NETHERRACK, 0) : md(Material.DIRT, 1)); under = md(Material.NETHERRACK, 0); break;
                    default: top = GRASS; under = DIRT;
                }
                if (h < wl + 2 && h <= SEA + 2 && !reg.equals("village")) { top = SAND; under = SAND; }
                if (h < wl) { top = h < wl - 3 ? (n < 0.5 ? SAND : md(Material.CLAY, 0)) : SAND; under = SAND; }
                for (int y = 1; y <= h; y++) {
                    if (hollow(x, y, z)) continue;
                    MaterialData m;
                    if (y == h) m = top;
                    else if (y > h - 4) m = under;
                    else {
                        Material o = ore(x, y, z, r);
                        m = o == null ? STONE : md(o, 0);
                    }
                    c.setBlock(lx, y, lz, m);
                }
                // walls of the underground spaces show ores too
                boolean nearCaves = dist(x, z, MX, MZ) < 46 || x >= -6 && x <= 26 && z >= MZ && z <= QZ - 20 || x >= 212 && x <= 238 && z >= 228 && z <= 248;
                if (nearCaves) for (int y = Math.max(1, GY - 40); y <= Math.min(h - 4, GY + 16); y++) {
                    if (hollow(x, y, z)) continue;
                    if (hollow(x + 1, y, z) || hollow(x - 1, y, z) || hollow(x, y, z + 1) || hollow(x, y, z - 1) || hollow(x, y + 1, z) || hollow(x, y - 1, z)) {
                        Material o = ore(x, y, z, r);
                        c.setBlock(lx, y, lz, o == null ? STONE : md(o, 0));
                    }
                }
                for (int y = h + 1; y <= wl; y++) c.setBlock(lx, y, lz, WATER);
                // the volcano's lava lake
                if (dist(x, z, 255, -245) < 13) for (int y = h + 1; y <= 98; y++) c.setBlock(lx, y, lz, LAVA);
                // tall grass and flowers on open grass
                if (top == GRASS && h > wl && !reg.equals("village") && h + 1 < 255) {
                    if (n > 0.88) c.setBlock(lx, h + 1, lz, md(Material.LONG_GRASS, 1));
                    else if (n > 0.874 && reg.equals("plains")) c.setBlock(lx, h + 1, lz, md(Material.RED_ROSE, (int) (hash(z, x, 3) * 9)));
                }
            }
        return c;
    }

    static Biome biomeOf(String reg, int h) {
        switch (reg) {
            case "forest": return Biome.FOREST;
            case "woods": return Biome.TAIGA;
            case "mountain": return h > 110 ? Biome.ICE_MOUNTAINS : Biome.EXTREME_HILLS;
            case "graveyard": return Biome.SWAMPLAND;
            case "spider": return Biome.ROOFED_FOREST;
            case "fortress": return Biome.MESA;
            case "plains": return Biome.PLAINS;
            default: return Biome.PLAINS;
        }
    }

    @Override public Location getFixedSpawnLocation(World world, Random random) { return new Location(world, 0.5, 71, 8.5); }
    @Override public boolean canSpawn(World world, int x, int z) { return true; }
}
