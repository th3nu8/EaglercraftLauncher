package panes.sb;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The SkyBlock hub island, described without any Bukkit classes so the same code runs in the world generator and in
 * an offline preview. The terrain is a pure function of x and z (heights, water, surface blocks, plants and the
 * underground spaces); everything built on top of it (paths, houses, trees, the zones' landmarks) is drawn once by
 * {@link HubDesign} into a {@link Vox} overlay that the generator merges into each chunk as it is made.
 *
 * Blocks are 1.12 numeric ids with data: packed as id << 4 | data.
 */
final class HubMap {
    private HubMap() {}

    static final int SEA = 62;
    // zone centres
    static final int MX = 20, MZ = -265;                     // the mountain over the Gold Mine and Deep Caverns
    static final int QX = 0, QZ = -175, QR = 44;              // the quarry (Coal Mine)
    static final int GY = 58;                                 // quarry floor / gold cave floor
    static final int[] DEEP = {50, 43, 36, 29, 22};           // cavern floors, top to bottom
    static final int SHAFT_X = 40, SHAFT_Z = -260;
    static final int VX = 0, VZ = 0, PLAZA_Y = 73;            // the Village and its plaza level
    static final int FX = 240, FZ = 20;                       // farm
    static final int FOX = -240, FOZ = 20;                    // forest
    static final int WX = -230, WZ = -230;                    // howling woods
    static final int GX = 210, GZ = 220;                      // graveyard
    static final int SX = -210, SZ = 220;                     // spider's den
    static final int BX = 255, BZ = -245;                     // the volcano (Blazing Fortress)
    static final int BFX = 212, BFZ = -205;                   // the fortress yard on its flank
    static final int LAVA_Y = 101;
    // the crypt under the graveyard chapel hill
    static final int CRX1 = 214, CRX2 = 236, CRZ1 = 230, CRZ2 = 246, CRY = 60;

    // ---------------------------------------------------------------- noise

    static double hash(int x, int z, int s) {
        long h = s * 0x9E3779B97F4A7C15L ^ x * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        h ^= h >>> 33; h *= 0xff51afd7ed558ccdL; h ^= h >>> 33; h *= 0xc4ceb9fe1a85ec53L; h ^= h >>> 33;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }
    static double hash3(int x, int y, int z, int s) { return hash(x * 31 + y * 1013, z * 17 - y * 7919, s); }
    static double smooth(double t) { return t * t * (3 - 2 * t); }
    static double noise(double x, double z, int s) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = smooth(x - x0), fz = smooth(z - z0);
        double a = hash(x0, z0, s), b = hash(x0 + 1, z0, s), c = hash(x0, z0 + 1, s), d = hash(x0 + 1, z0 + 1, s);
        double ab = a + (b - a) * fx;
        return ab + ((c + (d - c) * fx) - ab) * fz;
    }
    static double fbm(double x, double z, int s) {
        return noise(x, z, s) * 0.5 + noise(x * 2.03, z * 2.03, s + 1) * 0.27 + noise(x * 4.1, z * 4.1, s + 2) * 0.15 + noise(x * 8.3, z * 8.3, s + 3) * 0.08;
    }
    /** Ridged noise: sharp crests, 0..1. */
    static double ridged(double x, double z, int s) {
        double r = 0, a = 0.55, f = 1;
        for (int i = 0; i < 4; i++) { double n = 1 - Math.abs(noise(x * f, z * f, s + i) * 2 - 1); r += n * n * a; f *= 2.05; a *= 0.5; }
        return r / 0.98;
    }
    static double clamp(double v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
    static double lerp(double a, double b, double t) { return a + (b - a) * t; }
    static double dist(double x, double z, double cx, double cz) { double dx = x - cx, dz = z - cz; return Math.sqrt(dx * dx + dz * dz); }
    static double bump(double x, double z, double cx, double cz, double r) { return smooth(clamp(1 - dist(x, z, cx, cz) / r)); }
    /** 1 inside r0, 0 outside r1, smooth between. */
    static double inside(double d, double r0, double r1) { return smooth(clamp((r1 - d) / (r1 - r0))); }
    /** Bands of ledges and steep faces. */
    static double terrace(double h, double step, double amount) {
        double b = Math.floor(h / step) * step, f = (h - b) / step;
        double t = smooth(smooth(f));
        return lerp(h, b + t * step, amount);
    }

    // ---------------------------------------------------------------- the river

    static final double[][] RIVER = {{-72, -150}, {-84, -118}, {-100, -70}, {-108, -20}, {-100, 30}, {-104, 85}, {-124, 140},
            {-146, 190}, {-152, 250}, {-146, 310}, {-150, 372}, {-158, 440}};
    static final int LAKE_X = -72, LAKE_Z = -158, LAKE_R = 22;

    /** Distance to the river's course (with a little meander), and the position along it in t. */
    static double riverDist(double x, double z) {
        double wx = x + (noise(x / 38.0, z / 38.0, 41) - 0.5) * 16, wz = z + (noise(x / 38.0, z / 38.0, 42) - 0.5) * 16;
        double best = 1e9;
        for (int i = 0; i + 1 < RIVER.length; i++) {
            double ax = RIVER[i][0], az = RIVER[i][1], bx = RIVER[i + 1][0], bz = RIVER[i + 1][1];
            double vx = bx - ax, vz = bz - az, t = clamp(((wx - ax) * vx + (wz - az) * vz) / (vx * vx + vz * vz));
            double d = dist(wx, wz, ax + vx * t, az + vz * t);
            if (d < best) best = d;
        }
        return best;
    }

    /** Lakes: x, z, radius, water level. */
    static final int[][] LAKES = {{LAKE_X, LAKE_Z, LAKE_R, SEA}, {300, 80, 20, 68}};

    // ---------------------------------------------------------------- coast

    static double coast(double x, double z) {
        double ang = Math.atan2(z, x);
        double c = Math.cos(ang), s = Math.sin(ang);
        return 398 + (noise(c * 2.2 + 10, s * 2.2 + 10, 7) - 0.5) * 80 + (noise(c * 7 + 30, s * 7 + 30, 8) - 0.5) * 30 + (noise(c * 19 + 50, s * 19 + 50, 9) - 0.5) * 9;
    }

    // ---------------------------------------------------------------- height

    /** Ground height before rounding. */
    static double rawHeight(double x, double z) {
        double d0 = dist(x, z, 0, 0), coast = coast(x, z);
        double wx = x + (noise(x / 90.0, z / 90.0, 21) - 0.5) * 70, wz = z + (noise(x / 90.0, z / 90.0, 22) - 0.5) * 70;
        double h = 67 + (fbm(wx / 160.0, wz / 160.0, 3) - 0.5) * 24 + (fbm(x / 42.0, z / 42.0, 4) - 0.5) * 6;
        // zone landforms
        double forest = bump(x, z, FOX, FOZ, 120);
        h += forest * (fbm(x / 55.0, z / 55.0, 11) - 0.38) * 20;
        double woods = bump(x, z, WX, WZ, 115);
        h += woods * ((ridged(x / 60.0, z / 60.0, 12) - 0.35) * 26);
        // the mountain massif: three peaks, ridged and terraced into cliffs
        double m1 = bump(x, z, 20, -285, 160), m2 = bump(x, z, -75, -312, 100), m3 = bump(x, z, 118, -305, 92), m4 = bump(x, z, -72, -205, 48);
        double mm = clamp(m1 + m2 * 0.8 + m3 * 0.8 + m4);
        double mh = Math.pow(m1, 1.25) * 92 + Math.pow(m2, 1.2) * 55 + Math.pow(m3, 1.2) * 44 + m4 * 30;
        mh += (ridged(x / 48.0, z / 48.0, 13) - 0.45) * 30 * mm;
        h += mh;
        if (mm > 0.05) h = terrace(h, 7, clamp(mm * 1.6) * 0.75);
        // the spider's den: a rocky, cliffy hill
        double sp = bump(x, z, SX + (noise(x / 30.0, z / 30.0, 19) - 0.5) * 30, SZ, 80);
        h += sp * 34 + (ridged(x / 22.0, z / 22.0, 14) - 0.45) * 16 * sp;
        if (sp > 0.25) h = terrace(h, 4 + noise(x / 25.0, z / 25.0, 20) * 5, clamp((sp - 0.25) * 3) * 0.55);
        // the graveyard hill
        h += bump(x, z, GX + 8, GZ + 8, 75) * 9;
        // the volcano
        double vd = dist(x, z, BX, BZ), v = clamp(1 - vd / 88);
        h += Math.pow(v, 1.7) * 52 + (ridged(x / 16.0, z / 16.0, 15) - 0.5) * 6 * v;
        if (vd < 15) h = Math.min(h, 96 + Math.pow(vd / 15, 2) * 10);
        // flattened places
        double vs = dist(x, z, VX, VZ);
        double vill = PLAZA_Y + (fbm(x / 34.0, z / 34.0, 16) - 0.5) * 5 - clamp((vs - 30) / 70) * 2;
        h = lerp(h, vill, inside(vs, 62, 108));
        h = lerp(h, PLAZA_Y, inside(vs, 24, 34));
        double fs = dist(x, z, FX, FZ);
        h = lerp(h, 70 + (fbm(x / 40.0, z / 40.0, 17) - 0.5) * 4, inside(fs, 60, 100));
        h = lerp(h, 73, inside(dist(x, z, BFX, BFZ), 30, 42));
        // the quarry: benches stepping down to the floor, cut into the mountain's foot
        double qd = dist(x, z, QX, QZ) + (noise(x / 9.0, z / 9.0, 18) - 0.5) * 6;
        if (qd < QR + 70) {
            double L = Math.max(0, qd - 15) * 0.75 + 0.016 * Math.pow(Math.max(0, qd - 38), 2);
            h = Math.min(h, GY + 3 * Math.floor(L / 3));
        }
        // ramp from the village side down into the quarry
        if (Math.abs(x + 9) <= 3 && z > QZ + 12 && z < QZ + 52) {
            double rz = clamp((z - (QZ + 12)) / 40.0), ry = GY + rz * 16;
            double edge = clamp((z - (QZ + 44)) / 8.0);
            h = lerp(ry, Math.max(ry, h), edge);
        }
        // river valley and lakes
        double rd = riverDist(x, z);
        if (rd < 26 && z > -150) {
            double w = 5.5 + noise(x / 30.0, z / 30.0, 43) * 3;
            double bed = 57 + noise(x / 7.0, z / 7.0, 44) * 2;
            double bank = Math.min(h, SEA + 1 + Math.max(0, rd - w) * 0.9);
            h = rd < w ? Math.min(h, bed + (rd / w) * (SEA - 1 - bed)) : lerp(bank, h, smooth(clamp((rd - w) / 20)));
        }
        for (int[] l : LAKES) {
            double ld = dist(x, z, l[0], l[1]) + (noise(x / 8.0, z / 8.0, 45 + l[0]) - 0.5) * 6;
            int lvl = l[3];
            if (ld < l[2]) h = Math.min(h, lvl - 1 - (1 - Math.pow(ld / l[2], 2)) * 5);
            else if (ld < l[2] + 9) h = Math.max(lerp(lvl + 1, h, (ld - l[2]) / 9), Math.min(h, lvl + 1));
        }
        // coast: beaches, then the sea floor
        double beach = clamp((coast - d0) / 50);
        h = 58 + (h - 58) * smooth(beach);
        if (d0 > coast) h = Math.max(36, 58 - (d0 - coast) / 2.5);
        return h;
    }

    // ---------------------------------------------------------------- cached heights and water

    static final int CX0 = -470, CZ0 = -470, CW = 941;
    static short[] HC;
    static byte[] WC;   // water level - 30 (0 = none)

    static synchronized void cache() {
        if (HC != null) return;
        short[] hc = new short[CW * CW];
        byte[] wc = new byte[CW * CW];
        for (int i = 0; i < CW; i++) for (int j = 0; j < CW; j++) {
            int x = CX0 + i, z = CZ0 + j;
            hc[i * CW + j] = (short) Math.round(rawHeight(x, z));
            int wl = rawWater(x, z);
            wc[i * CW + j] = (byte) (wl == 0 ? 0 : wl - 30);
        }
        WC = wc; HC = hc;
    }

    static boolean cached(int x, int z) { return HC != null && x >= CX0 && z >= CZ0 && x < CX0 + CW && z < CZ0 + CW; }

    /** Ground height (the top solid block) at x, z. */
    static int height(int x, int z) { return cached(x, z) ? HC[(x - CX0) * CW + (z - CZ0)] : (int) Math.round(rawHeight(x, z)); }

    static int rawWater(int x, int z) {
        for (int[] l : LAKES) if (dist(x, z, l[0], l[1]) + (noise(x / 8.0, z / 8.0, 45 + l[0]) - 0.5) * 6 < l[2] + 0.5) return l[3];
        double rd = riverDist(x, z);
        if (rd < 16 && z > -150) return SEA;
        return dist(x, z, 0, 0) > coast(x, z) - 60 ? SEA : 0;
    }

    /** Water surface level at x, z (0 = none). Only meaningful where the ground is below it. */
    static int water(int x, int z) {
        if (cached(x, z)) { int w = WC[(x - CX0) * CW + (z - CZ0)]; return w == 0 ? 0 : w + 30; }
        return rawWater(x, z);
    }

    static int slope(int x, int z) {
        int h = height(x, z);
        return Math.max(Math.max(Math.abs(height(x + 1, z) - h), Math.abs(height(x - 1, z) - h)), Math.max(Math.abs(height(x, z + 1) - h), Math.abs(height(x, z - 1) - h)));
    }

    // ---------------------------------------------------------------- regions

    static final int PLAINS = 0, VILLAGE = 1, FARM = 2, FOREST = 3, WOODS = 4, MOUNTAIN = 5, GRAVEYARD = 6, SPIDER = 7, VOLCANO = 8, BEACH = 9, OCEAN = 10;

    static int region(int x, int z) {
        double j = (noise(x / 14.0, z / 14.0, 60) - 0.5) * 22;
        double d0 = dist(x, z, 0, 0), c = coast(x, z);
        if (d0 > c) return OCEAN;
        if (dist(x, z, VX, VZ) + j < 92) return VILLAGE;
        if (dist(x, z, FX, FZ) + j < 92) return FARM;
        if (dist(x, z, BX, BZ) + j < 92 || dist(x, z, BFX, BFZ) + j < 40) return VOLCANO;
        if (dist(x, z, SX, SZ) + j < 84) return SPIDER;
        if (dist(x, z, GX, GZ) + j < 78) return GRAVEYARD;
        if (dist(x, z, WX, WZ) + j < 108) return WOODS;
        if (dist(x, z, FOX, FOZ) + j < 115) return FOREST;
        if (dist(x, z, 20, -285) + j < 150 || dist(x, z, -75, -312) + j < 95 || dist(x, z, 118, -305) + j < 90 || dist(x, z, QX, QZ) + j < QR + 6 || dist(x, z, -72, -205) + j < 44) return MOUNTAIN;
        if (d0 > c - 30) return BEACH;
        return PLAINS;
    }

    // ---------------------------------------------------------------- underground spaces

    /** True where the mines and dens are hollow. */
    static boolean hollow(int x, int y, int z) {
        if (y < 18 || y > 100) return false;
        // tunnel from the quarry floor north into the mountain
        if (y > GY && y <= GY + 4) {
            double t = clamp((QZ - 16 - z) / 60.0);
            double cx = QX + (MX - QX) * t;
            if (z <= QZ - 12 && z >= MZ + 15 && Math.abs(x - cx) <= 2) return true;
        }
        double hd = dist(x, z, MX, MZ);
        if (hd < 60) {
            // the gold cave: a wide dome with a rough ceiling
            double rr = 34 + (noise(x / 6.0, z / 6.0, 70) - 0.5) * 6;
            if (y > GY && hd < rr && (hd * hd) / (rr * rr) + Math.pow((y - GY) / (11.0 + noise(x / 5.0, z / 5.0, 71) * 4), 2) < 1) return true;
            for (int f : DEEP) if (y > f && y <= f + 5 + (int) (noise(x / 4.0, z / 4.0, f + 5) * 2) && hd < 25 + noise(x / 5.0, z / 5.0, f) * 5) return true;
            if (Math.abs(x - SHAFT_X) <= 1 && Math.abs(z - SHAFT_Z) <= 1 && y > DEEP[DEEP.length - 1] && y <= GY + 1) return true;
        }
        // the crypt
        if (x >= CRX1 && x <= CRX2 && z >= CRZ1 && z <= CRZ2 && y > CRY - 2 && y <= CRY + 4) return true;
        // the spider queen's lair and two tunnels out of the hill
        double sd = dist(x, z, SX, SZ);
        if (sd < 70) {
            double ly = 74;
            if (sd < 16 && Math.pow(sd / 16, 2) + Math.pow((y - ly) / 7.0, 2) < 1) return true;
            if (tube(x, y, z, SX, ly - 3, SZ, SX + 60, 71, SZ - 8, 2.6) || tube(x, y, z, SX, ly - 3, SZ, SX - 10, 71, SZ - 58, 2.6)) return true;
        }
        return false;
    }

    static boolean tube(int x, int y, int z, double ax, double ay, double az, double bx, double by, double bz, double r) {
        double vx = bx - ax, vy = by - ay, vz = bz - az;
        double t = clamp(((x - ax) * vx + (y - ay) * vy + (z - az) * vz) / (vx * vx + vy * vy + vz * vz));
        double px = ax + vx * t - x, py = ay + vy * t - y + 1.2, pz = az + vz * t - z;
        double rr = r + (noise(x / 4.0 + y, z / 4.0, 72) - 0.5) * 1.4;
        return px * px + py * py * 1.4 + pz * pz < rr * rr;
    }

    // ---------------------------------------------------------------- blocks

    static int p(int id, int d) { return id << 4 | d; }
    static final int AIR = 0, STONE = p(1, 0), GRANITE = p(1, 1), DIORITE = p(1, 3), ANDESITE = p(1, 5), GRASS = p(2, 0), DIRT = p(3, 0), COARSE = p(3, 1), PODZOL = p(3, 2),
            COBBLE = p(4, 0), BEDROCK = p(7, 0), WATER = p(9, 0), LAVA = p(11, 0), SAND = p(12, 0), GRAVEL = p(13, 0), CLAY = p(82, 0), MOSSY = p(48, 0), SNOW = p(80, 0),
            NETHERRACK = p(87, 0), MAGMA = p(213, 0), BLACK_CLAY = p(159, 15), GRAY_CLAY = p(159, 7), BROWN_CLAY = p(159, 12), COAL_BLOCK = p(173, 0), OBSIDIAN = p(49, 0),
            SOUL_SAND = p(88, 0), PATH = p(208, 0);

    /** Ore for a stone block underground, by place and layer (0 = plain stone). */
    static int ore(int x, int y, int z) {
        double roll = hash3(x, y, z, 99);
        double hd = dist(x, z, MX, MZ);
        if (dist(x, z, QX, QZ) < QR + 6 && y >= GY - 2 && y < 100)
            return roll < 0.13 ? p(16, 0) : roll < 0.15 ? p(15, 0) : roll < 0.26 ? COBBLE : roll < 0.36 ? ANDESITE : 0;
        if (hd < 42 && y >= GY - 2 && y <= GY + 15) return roll < 0.09 ? p(14, 0) : roll < 0.19 ? p(15, 0) : roll < 0.23 ? p(16, 0) : roll < 0.3 ? ANDESITE : 0;
        int[][] layers = {{p(21, 0), p(16, 0)}, {p(73, 0), p(14, 0)}, {p(129, 0), p(73, 0)}, {p(56, 0), p(57, 0)}, {p(49, 0), p(57, 0)}};
        for (int i = 0; i < DEEP.length; i++) {
            int f = DEEP[i];
            if (y >= f - 1 && y <= f + 7 && hd < 34) {
                double a = i == 4 ? 0.22 : i == 3 ? 0.08 : 0.15, b = i >= 3 ? 0.012 : 0.04;
                return roll < a ? layers[i][0] : roll < a + b ? layers[i][1] : roll < a + b + 0.08 ? ANDESITE : 0;
            }
        }
        if (hd < 150 && y > 40) return roll < 0.012 ? p(16, 0) : roll < 0.016 ? p(15, 0) : 0;
        return 0;
    }

    static boolean nearCaves(int x, int z) {
        return dist(x, z, MX, MZ) < 48 || x >= -8 && x <= 28 && z >= MZ && z <= QZ - 8 || x >= CRX1 - 2 && x <= CRX2 + 2 && z >= CRZ1 - 2 && z <= CRZ2 + 2
                || dist(x, z, SX, SZ) < 72;
    }

    /** Stone mix for rock faces: clustered, not speckled. */
    static int rock(int x, int y, int z, boolean flat) {
        double n = noise(x / 5.0 + y * 0.3, z / 5.0, 80), m = noise(x / 3.0, z / 3.0 + y * 0.4, 81);
        if (n < 0.3) return ANDESITE;
        if (n > 0.72) return m > 0.5 ? COBBLE : (flat ? GRAVEL : STONE);
        if (m > 0.82) return p(1, 6);
        return STONE;
    }

    /** Top block, the block under it, and a plant on top (0 = none). */
    static int[] surface(int x, int z) {
        int h = height(x, z), wl = water(x, z), reg = region(x, z), s = slope(x, z);
        double n = noise(x / 6.0, z / 6.0, 82), n2 = noise(x / 11.0, z / 11.0, 83), r = hash(x, z, 84);
        int top = GRASS, under = DIRT, plant = 0;
        boolean wet = h < wl;
        if (wet) {
            int depth = wl - h;
            top = depth > 3 ? (n < 0.35 ? GRAVEL : n > 0.7 ? CLAY : SAND) : (n < 0.25 ? GRAVEL : SAND);
            under = top == CLAY ? CLAY : SAND;
            if (reg == VOLCANO) { top = n < 0.5 ? GRAVEL : BLACK_CLAY; under = STONE; }
            // reeds and lilies
            if (depth == 1 && r < 0.05 && reg != VOLCANO) plant = -1;
            return new int[]{top, under, plant};
        }
        boolean shore = wl > 0 && h <= wl + 1;
        switch (reg) {
            case MOUNTAIN: {
                double snow = 124 + (n2 - 0.5) * 14;
                if (h > snow) { top = s >= 4 ? rock(x, h, z, false) : SNOW; under = STONE; if (top == SNOW || s < 4) plant = -2; }
                else if (h > 100 + (n - 0.5) * 12 || s >= 3) { top = rock(x, h, z, s < 3); under = STONE; }
                else if (s == 2) { top = n < 0.4 ? COARSE : n > 0.75 ? GRAVEL : GRASS; }
                else top = n2 > 0.72 ? COARSE : GRASS;
                if (dist(x, z, QX, QZ) < QR + 2 && h < 100) { top = rock(x, h, z, true); under = STONE; }
                break;
            }
            case FOREST:
                top = s >= 4 ? rock(x, h, z, false) : s == 3 ? (n < 0.5 ? MOSSY : COARSE) : n > 0.64 ? PODZOL : n < 0.16 ? COARSE : GRASS;
                break;
            case WOODS:
                top = s >= 4 ? (n < 0.5 ? MOSSY : rock(x, h, z, false)) : n > 0.5 ? PODZOL : n < 0.18 ? COARSE : GRASS;
                break;
            case GRAVEYARD:
                top = s >= 3 ? rock(x, h, z, true) : n > 0.66 ? COARSE : n < 0.2 ? PODZOL : GRASS;
                break;
            case SPIDER:
                if (s >= 2 || h > 92) { top = n2 < 0.3 ? MOSSY : rock(x, h, z, s < 3); under = STONE; }
                else top = n > 0.6 ? COARSE : n < 0.2 ? PODZOL : GRASS;
                break;
            case VOLCANO: {
                double vd = dist(x, z, BX, BZ) + (n2 - 0.5) * 18;
                if (vd < 40) { top = n < 0.25 ? MAGMA : n < 0.55 ? BLACK_CLAY : n < 0.8 ? NETHERRACK : COAL_BLOCK; under = NETHERRACK; }
                else if (vd < 62) { top = n < 0.3 ? GRAY_CLAY : n < 0.55 ? NETHERRACK : n < 0.8 ? GRAVEL : BLACK_CLAY; under = STONE; }
                else if (vd < 80) { top = n < 0.4 ? COARSE : n < 0.62 ? GRAVEL : n < 0.75 ? GRAY_CLAY : GRASS; under = DIRT; }
                else top = s >= 3 ? rock(x, h, z, true) : n < 0.3 ? COARSE : GRASS;
                if (dist(x, z, BFX, BFZ) < 30) { top = n < 0.5 ? NETHERRACK : n < 0.7 ? SOUL_SAND : GRAVEL; under = NETHERRACK; }
                break;
            }
            default:
                top = s >= 4 ? rock(x, h, z, false) : s == 3 ? (n < 0.45 ? COARSE : rock(x, h, z, true)) : (reg != VILLAGE && n2 > 0.84 && hash(x, z, 93) < 0.7) ? COARSE : GRASS;
        }
        if (shore && reg != VOLCANO && reg != MOUNTAIN) {
            boolean sea = wl == SEA && dist(x, z, 0, 0) > coast(x, z) - 70;
            if (sea) top = n < 0.2 ? GRAVEL : SAND;
            else top = n < 0.3 ? GRAVEL : n < 0.55 ? COARSE : n < 0.7 ? CLAY : GRASS;
            under = sea ? SAND : DIRT;
            if (sea && h <= SEA + 1) return new int[]{top, under, 0};
        } else if (reg == BEACH || reg == PLAINS && dist(x, z, 0, 0) > coast(x, z) - 14 && h <= SEA + 3) {
            top = h <= SEA + 2 ? (n < 0.15 ? GRAVEL : SAND) : n < 0.5 ? SAND : GRASS;
            under = top == SAND ? SAND : DIRT;
        }
        if (under == DIRT && (top == STONE || top == ANDESITE || top == COBBLE || top == GRAVEL || top == MOSSY)) under = STONE;
        // plants
        if (top == GRASS || top == PODZOL || top == COARSE) {
            double meadow = noise(x / 18.0, z / 18.0, 85), flower = noise(x / 9.0, z / 9.0, 86);
            double grass;
            switch (reg) {
                case FOREST: grass = 0.22; break;
                case WOODS: grass = 0.3; break;
                case GRAVEYARD: grass = 0.1; break;
                case VOLCANO: grass = 0.06; break;
                case MOUNTAIN: grass = 0.1; break;
                case VILLAGE: grass = 0.1 + meadow * 0.12; break;
                default: grass = 0.08 + meadow * meadow * 0.4;
            }
            if (top == COARSE) grass *= 0.4;
            if (r < grass) {
                double k = hash(x, z, 87);
                if (reg == WOODS) plant = k < 0.55 ? p(31, 2) : k < 0.65 ? -3 : p(31, 1);
                else if (reg == FOREST) plant = k < 0.25 ? p(31, 2) : k < 0.3 ? (top == PODZOL ? p(39, 0) : p(31, 1)) : k < 0.37 ? -4 : p(31, 1);
                else if (reg == GRAVEYARD || reg == VOLCANO) plant = k < 0.4 ? p(32, 0) : p(31, 1);
                else plant = k < 0.12 && meadow > 0.5 ? -4 : p(31, 1);
            } else if (flower > 0.74 && r < 0.3 && (reg == PLAINS || reg == VILLAGE || reg == FARM || reg == FOREST) && top == GRASS) {
                int sp = (int) (noise(x / 25.0, z / 25.0, 88) * 11);
                plant = sp == 0 ? p(37, 0) : sp == 1 ? p(38, 0) : sp == 2 ? p(38, 3) : sp == 3 ? p(38, 8) : sp == 4 ? p(38, 2) : sp == 5 ? p(38, 1)
                        : sp == 6 ? p(38, 4 + (int) (hash(x, z, 89) * 4)) : sp == 7 ? -5 : sp == 8 ? -6 : sp == 9 ? -7 : p(37, 0);
            }
        }
        return new int[]{top, under, plant};
    }

    // ---------------------------------------------------------------- one column of terrain

    interface Col { void set(int y, int block); }

    /** Writes the terrain column at x, z (bedrock to plants). The overlay is applied by the caller afterwards. */
    static void column(int x, int z, Col c, Vox over) {
        int h = height(x, z), wl = water(x, z);
        int[] s = surface(x, z);
        boolean caves = nearCaves(x, z);
        c.set(0, BEDROCK);
        int dirt = s[1] == DIRT ? 3 + (int) (hash(x, z, 90) * 2) : 3;
        for (int y = 1; y <= h; y++) {
            if (caves && hollow(x, y, z)) continue;
            int b;
            if (y == h) b = s[0];
            else if (y > h - dirt) b = s[1];
            else {
                int o = ore(x, y, z);
                if (o == 0 && caves && touchesHollow(x, y, z)) o = ore(x, y, z);
                b = o == 0 ? (y < 10 && hash3(x, y, z, 91) < 0.3 ? ANDESITE : STONE) : o;
            }
            c.set(y, b);
        }
        for (int y = h + 1; y <= wl; y++) c.set(y, WATER);
        if (dist(x, z, BX, BZ) < 16) for (int y = h + 1; y <= LAVA_Y; y++) c.set(y, LAVA);
        int pl = s[2];
        if (pl != 0 && (over == null || !over.has(x, h, z) && !over.has(x, h + 1, z) && !over.has(x, h + 2, z))) {
            if (pl > 0) c.set(h + 1, pl);
            else if (pl == -1) { if (wl - h == 1) c.set(wl + 1, p(111, 0)); }
            else if (pl == -2) c.set(h + 1, p(78, (int) (hash(x, z, 92) * 3)));
            else { int v = pl == -3 ? 3 : pl == -4 ? 2 : pl == -5 ? 4 : pl == -6 ? 1 : 5; c.set(h + 1, p(175, v)); c.set(h + 2, p(175, 8)); }
        }
    }

    static boolean touchesHollow(int x, int y, int z) {
        return hollow(x + 1, y, z) || hollow(x - 1, y, z) || hollow(x, y, z + 1) || hollow(x, y, z - 1) || hollow(x, y + 1, z) || hollow(x, y - 1, z);
    }

    /** Terrain block at a point (ignoring plants), for builders that need to look at what's there. */
    static int terrainAt(int x, int y, int z) {
        int h = height(x, z);
        if (y > h) {
            if (y <= water(x, z)) return WATER;
            if (dist(x, z, BX, BZ) < 16 && y <= LAVA_Y) return LAVA;
            return AIR;
        }
        if (nearCaves(x, z) && hollow(x, y, z)) return AIR;
        if (y == h) return surface(x, z)[0];
        return y > h - 3 ? surface(x, z)[1] : STONE;
    }

    /** Biome for a column, as a name the generator turns into its Biome enum. */
    static String biome(int x, int z) {
        int h = height(x, z);
        switch (region(x, z)) {
            case FOREST: return "FOREST";
            case WOODS: return "REDWOOD_TAIGA";
            case MOUNTAIN: return h > 118 ? "ICE_MOUNTAINS" : "EXTREME_HILLS";
            case GRAVEYARD: return "SWAMPLAND";
            case SPIDER: return "ROOFED_FOREST";
            case VOLCANO: return dist(x, z, BX, BZ) < 70 ? "MESA" : "SAVANNA";
            case BEACH: return h <= SEA + 3 ? "BEACHES" : "PLAINS";
            case OCEAN: return h < SEA - 8 ? "DEEP_OCEAN" : "OCEAN";
            default: return h < SEA && water(x, z) == SEA && riverDist(x, z) < 16 ? "RIVER" : "PLAINS";
        }
    }

    // ---------------------------------------------------------------- the overlay

    /** Sparse block overlay in 16x16x16 sections. Unset blocks fall through to the terrain. */
    static final class Vox {
        final HashMap<Long, char[]> sec = new HashMap<>();
        static long key(int cx, int sy, int cz) { return ((long) cx & 0xFFFFFL) << 28 | ((long) cz & 0xFFFFFL) << 8 | (sy & 0xFF); }
        void set(int x, int y, int z, int b) {
            if (y < 0 || y > 255) return;
            long k = key(x >> 4, y >> 4, z >> 4);
            char[] s = sec.get(k);
            if (s == null) sec.put(k, s = new char[4096]);
            s[(y & 15) << 8 | (z & 15) << 4 | (x & 15)] = (char) (b + 1);
        }
        /** Overlay block, or -1 if unset. */
        int get(int x, int y, int z) {
            if (y < 0 || y > 255) return -1;
            char[] s = sec.get(key(x >> 4, y >> 4, z >> 4));
            if (s == null) return -1;
            return s[(y & 15) << 8 | (z & 15) << 4 | (x & 15)] - 1;
        }
        boolean has(int x, int y, int z) { return get(x, y, z) >= 0; }
        int block(int x, int y, int z) { int v = get(x, y, z); return v >= 0 ? v : terrainAt(x, y, z); }
        boolean chunkHas(int cx, int cz) { for (int sy = 0; sy < 16; sy++) if (sec.containsKey(key(cx, sy, cz))) return true; return false; }
        char[] section(int cx, int sy, int cz) { return sec.get(key(cx, sy, cz)); }
    }

    // ---------------------------------------------------------------- building the whole thing

    static Vox built;
    /** Named spots (NPCs, pads, holograms, spawners): x, y, z, yaw. */
    static final Map<String, double[]> ANCHORS = new LinkedHashMap<>();

    static synchronized Vox build() {
        if (built != null) return built;
        cache();
        Vox v = new Vox();
        ANCHORS.clear();
        new HubDesign(v).all();
        built = v;
        return v;
    }
}
