package panes.sb;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static panes.sb.HubMap.*;

/**
 * Building blocks for the hub: trees, rocks, paths, bridges, lamps and houses. Everything writes into the overlay,
 * follows the terrain, and mixes its materials in clusters (never one flat block over a big surface).
 */
class HubKit {
    final Vox v;
    HubKit(Vox v) { this.v = v; }

    // ---------------------------------------------------------------- ids used often
    static final int LOG = 17, LOG2 = 162, LEAVES = 18, LEAVES2 = 161, PLANKS = 5, WSLAB = 126, FENCE = 85, SFENCE = 188, DFENCE = 191,
            OAK_ST = 53, SPRUCE_ST = 134, BIRCH_ST = 135, DARK_ST = 164, COBBLE_ST = 67, BRICK_ST = 108, SB_ST = 109, NETHER_ST = 114, QUARTZ_ST = 156, SAND_ST = 128,
            SB = 98, SLAB = 44, WALL = 139, PANE = 102, TRAP = 96, TORCH = 50, GLOW = 89, LADDER = 65;
    static final int OAK = 0, SPRUCE = 1, BIRCH = 2, JUNGLE = 3, ACACIA = 4, DARK = 5;

    // ---------------------------------------------------------------- basics

    void set(int x, int y, int z, int b) { v.set(x, y, z, b); }
    void set(int x, int y, int z, int id, int d) { v.set(x, y, z, p(id, d)); }
    int get(int x, int y, int z) { return v.block(x, y, z); }
    boolean free(int x, int y, int z) { int b = get(x, y, z); int id = b >> 4; return b == 0 || id == 31 || id == 37 || id == 38 || id == 175 || id == 78 || id == 32 || id == 39 || id == 40; }
    boolean solid(int x, int y, int z) { int b = get(x, y, z); int id = b >> 4; return b != 0 && id != 8 && id != 9 && id != 10 && id != 11 && !free(x, y, z); }
    static int H(int x, int z) { return height(x, z); }
    void fill(int x1, int y1, int z1, int x2, int y2, int z2, int b) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(x, y, z, b);
    }
    /** Set only where nothing solid is. */
    void soft(int x, int y, int z, int b) { if (free(x, y, z)) set(x, y, z, b); }
    void clear(int x, int z, int y0, int y1) { for (int y = y0; y <= y1; y++) set(x, y, z, AIR); }

    /** Top solid y at a column, looking at the overlay too. */
    int topFrom(int x, int z, int from) { for (int y = from; y > 0; y--) if (solid(x, y, z)) return y; return 0; }
    int top(int x, int z) {
        int h = H(x, z);
        for (int y = h + 12; y > h - 12; y--) if (solid(x, y, z)) return y;
        return h;
    }

    // ---------------------------------------------------------------- palettes (light to dark, mixed in clusters)

    static final int[] STONE_WALL = {p(1, 6), STONE, ANDESITE, COBBLE, p(98, 0), MOSSY};
    static final int[] FOUNDATION = {p(98, 0), ANDESITE, COBBLE, STONE, p(98, 2), MOSSY, p(98, 1)};
    static final int[] PAVING = {p(1, 6), ANDESITE, STONE, COBBLE, p(98, 0), GRAVEL};
    static final int[] PLASTER = {p(35, 0), p(35, 0), p(159, 0), p(1, 4)};

    /** Pick from a palette with clusters: neighbouring blocks get neighbouring entries. */
    static int pick(int[] pal, int x, int y, int z, double scale, int seed) {
        double n = noise(x / scale + y * 0.37, z / scale - y * 0.21, seed) * 0.75 + hash3(x, y, z, seed) * 0.25;
        int i = (int) (n * pal.length);
        return pal[Math.max(0, Math.min(pal.length - 1, i))];
    }
    /** Like pick, but darker / mossier towards the ground (drip gradient). */
    static int pickV(int[] pal, int x, int y, int z, int ground, int seed) {
        double n = noise(x / 3.0 + y * 0.3, z / 3.0, seed) * 0.6 + hash3(x, y, z, seed) * 0.25 + Math.max(0, 3 - (y - ground)) * 0.12;
        int i = (int) (n * pal.length);
        return pal[Math.max(0, Math.min(pal.length - 1, i))];
    }

    // ---------------------------------------------------------------- trees

    static int log(int wood, int axis) { return wood >= 4 ? p(LOG2, (wood - 4) | axis) : p(LOG, wood | axis); }
    static int leaves(int wood) { return wood >= 4 ? p(LEAVES2, (wood - 4) | 4) : p(LEAVES, wood | 4); }

    boolean canGrow(int x, int z) {
        int h = H(x, z), g = get(x, h, z) >> 4;
        if (h < water(x, z) || v.has(x, h, z) || v.has(x, h + 1, z)) return false;
        return g == 2 || g == 3 || g == 110;
    }

    void logLine(double x0, double y0, double z0, double x1, double y1, double z1, int wood) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, len = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        int axis = Math.abs(dy) >= Math.max(Math.abs(dx), Math.abs(dz)) ? 0 : Math.abs(dx) > Math.abs(dz) ? 4 : 8;
        for (int i = 0; i <= Math.ceil(len); i++) {
            double t = len == 0 ? 0 : i / len;
            int x = (int) Math.floor(x0 + dx * t), y = (int) Math.floor(y0 + dy * t), z = (int) Math.floor(z0 + dz * t);
            if (free(x, y, z) || (get(x, y, z) >> 4) == LEAVES || (get(x, y, z) >> 4) == LEAVES2) set(x, y, z, log(wood, axis));
        }
    }

    /** Leaf cluster: an ellipsoid with a ragged edge, fuller on top. */
    void blob(double cx, double cy, double cz, double rx, double ry, double rz, int leaf, int seed) {
        for (int x = (int) Math.floor(cx - rx - 1); x <= cx + rx + 1; x++)
            for (int y = (int) Math.floor(cy - ry - 1); y <= cy + ry + 1; y++)
                for (int z = (int) Math.floor(cz - rz - 1); z <= cz + rz + 1; z++) {
                    double ex = (x + 0.5 - cx) / rx, ey = (y + 0.5 - cy) / ry, ez = (z + 0.5 - cz) / rz;
                    double d = ex * ex + ey * ey + ez * ez;
                    double edge = 1 - (hash3(x, y, z, seed) - 0.5) * 0.55 - (ey < -0.3 ? 0.25 : 0);
                    if (d < edge && free(x, y, z)) set(x, y, z, leaf);
                }
    }

    void oak(int x, int z, double s, int seed) { broadleaf(x, z, s, seed, OAK); }

    /** Oak-like tree: leaning trunk, 2-5 branches with leaf clusters, roots. wood: OAK, BIRCH, JUNGLE, DARK... */
    void broadleaf(int x, int z, double s, int seed, int wood) {
        if (!canGrow(x, z)) return;
        Random r = new Random(seed * 7919L + x * 31 + z);
        int y0 = H(x, z) + 1;
        int th = (int) Math.round(3 + s * 4 + r.nextInt(3));
        double lx = (r.nextDouble() - 0.5) * 0.35, lz = (r.nextDouble() - 0.5) * 0.35;
        double tx = x + 0.5 + lx * th, tz = z + 0.5 + lz * th;
        logLine(x + 0.5, y0, z + 0.5, tx, y0 + th, tz, wood);
        int lf = leaves(wood);
        int nb = 2 + (int) (s * 1.6) + r.nextInt(2);
        double a0 = r.nextDouble() * Math.PI * 2;
        for (int i = 0; i < nb; i++) {
            double a = a0 + i * Math.PI * 2 / nb + (r.nextDouble() - 0.5) * 0.8;
            double sy = y0 + th * (0.5 + r.nextDouble() * 0.4);
            double k = (sy - y0) / th;
            double bx = x + 0.5 + lx * th * k, bz = z + 0.5 + lz * th * k;
            double L = 1.8 + s * 2.4 + r.nextDouble() * 1.5;
            double ex = bx + Math.cos(a) * L, ez = bz + Math.sin(a) * L, ey = sy + L * (0.45 + r.nextDouble() * 0.4);
            logLine(bx, sy, bz, ex, ey, ez, wood);
            double rb = 1.6 + s * 0.9 + r.nextDouble() * 0.6;
            blob(ex, ey + 0.6, ez, rb * 1.15, rb * 0.8, rb * 1.15, lf, seed + i);
        }
        double rt = 2.0 + s * 1.1;
        blob(tx, y0 + th + 0.8, tz, rt * 1.2, rt * 0.85, rt * 1.2, lf, seed + 99);
        // roots
        int nr = r.nextInt(3);
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int i = 0; i < nr; i++) {
            int[] d = dirs[r.nextInt(4)];
            int rx = x + d[0], rz = z + d[1];
            if (Math.abs(H(rx, rz) - (y0 - 1)) <= 1 && free(rx, y0, rz)) set(rx, y0, rz, log(wood, d[0] != 0 ? 4 : 8));
        }
    }

    void birch(int x, int z, double s, int seed) {
        if (!canGrow(x, z)) return;
        Random r = new Random(seed * 131L + x * 17 + z);
        int y0 = H(x, z) + 1;
        int th = 6 + (int) (s * 3) + r.nextInt(3);
        for (int k = 0; k < th; k++) set(x, y0 + k, z, log(BIRCH, 0));
        int lf = leaves(BIRCH);
        blob(x + 0.5, y0 + th - 1.5, z + 0.5, 2.3 + s * 0.4, 2.2, 2.3 + s * 0.4, lf, seed);
        blob(x + 0.5, y0 + th + 0.6, z + 0.5, 1.5, 1.4, 1.5, lf, seed + 1);
        if (r.nextBoolean()) { int d = r.nextBoolean() ? 1 : -1; set(x + d, y0 + th - 3, z, log(BIRCH, 4)); blob(x + d * 2 + 0.5, y0 + th - 2.5, z + 0.5, 1.4, 1.1, 1.4, lf, seed + 2); }
    }

    /** Conifer: tiers of leaves around a tall trunk. */
    void spruce(int x, int z, double s, int seed) {
        if (!canGrow(x, z)) return;
        Random r = new Random(seed * 977L + x * 13 + z * 7);
        int y0 = H(x, z) + 1;
        int th = (int) Math.round(8 + s * 9 + r.nextInt(4));
        boolean big = s > 1.3;
        for (int k = 0; k < th; k++) {
            set(x, y0 + k, z, log(SPRUCE, 0));
            if (big) { set(x + 1, y0 + k, z, log(SPRUCE, 0)); set(x, y0 + k, z + 1, log(SPRUCE, 0)); set(x + 1, y0 + k, z + 1, log(SPRUCE, 0)); }
        }
        int lf = leaves(SPRUCE);
        double cx = x + (big ? 1 : 0.5), cz = z + (big ? 1 : 0.5);
        int start = y0 + 2 + (int) (th * 0.15);
        double rmax = 2.2 + s * 1.6;
        for (int y = start; y <= y0 + th + 1; y++) {
            double t = (double) (y - start) / (y0 + th + 1 - start);
            int tier = (y - start) % 3;
            double rr = (1 - t) * rmax * (tier == 0 ? 1 : tier == 1 ? 0.78 : 0.55) + 0.7;
            for (int dx = -(int) rr - 1; dx <= rr + 1; dx++) for (int dz = -(int) rr - 1; dz <= rr + 1; dz++) {
                double d = Math.hypot(dx + 0.5 - (cx - Math.floor(cx)), dz + 0.5 - (cz - Math.floor(cz)));
                if (d < rr - (hash3(x + dx, y, z + dz, seed) - 0.3) * 0.9) soft((int) Math.floor(cx) + dx, y, (int) Math.floor(cz) + dz, lf);
            }
        }
        soft((int) Math.floor(cx), y0 + th + 2, (int) Math.floor(cz), lf);
    }

    void darkOak(int x, int z, double s, int seed) {
        if (!canGrow(x, z) || !canGrow(x + 1, z + 1)) return;
        Random r = new Random(seed * 37L + x + z * 3);
        int y0 = Math.min(H(x, z), H(x + 1, z + 1)) + 1;
        int th = 4 + (int) (s * 2) + r.nextInt(2);
        for (int k = -1; k < th; k++) for (int dx = 0; dx <= 1; dx++) for (int dz = 0; dz <= 1; dz++) set(x + dx, y0 + k, z + dz, log(DARK, 0));
        int lf = leaves(DARK);
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2 + r.nextDouble();
            double ex = x + 1 + Math.cos(a) * (2.5 + s), ez = z + 1 + Math.sin(a) * (2.5 + s);
            logLine(x + 1, y0 + th - 2, z + 1, ex, y0 + th, ez, DARK);
            blob(ex, y0 + th + 1, ez, 2.6, 1.6, 2.6, lf, seed + i);
        }
        blob(x + 1, y0 + th + 1.2, z + 1, 3.6 + s, 2.0, 3.6 + s, lf, seed + 9);
    }

    /** Savanna tree: a trunk that bends off to one side and a flat, wide canopy. */
    void acacia(int x, int z, double s, int seed) {
        if (!canGrow(x, z)) return;
        Random r = new Random(seed * 211L + x * 3 + z * 5);
        int y0 = H(x, z) + 1, th = 4 + r.nextInt(3) + (int) s;
        double a = r.nextDouble() * Math.PI * 2;
        int bend = 2 + r.nextInt(3);
        logLine(x + 0.5, y0, z + 0.5, x + 0.5, y0 + th - bend, z + 0.5, ACACIA);
        double tx = x + 0.5 + Math.cos(a) * bend, tz = z + 0.5 + Math.sin(a) * bend;
        logLine(x + 0.5, y0 + th - bend, z + 0.5, tx, y0 + th, tz, ACACIA);
        int lf = leaves(ACACIA);
        blob(tx, y0 + th + 1, tz, 3.4 + s * 0.6, 0.9, 3.4 + s * 0.6, lf, seed);
        if (r.nextBoolean()) {
            double b = a + Math.PI * (0.6 + r.nextDouble() * 0.8);
            double bx = x + 0.5 + Math.cos(b) * 2.5, bz = z + 0.5 + Math.sin(b) * 2.5;
            logLine(x + 0.5, y0 + th - bend - 1, z + 0.5, bx, y0 + th - 1, bz, ACACIA);
            blob(bx, y0 + th, bz, 2.4, 0.8, 2.4, lf, seed + 1);
        }
    }

    /** Jungle tree: tall broadleaf with vines hanging off its canopy. */
    void jungle(int x, int z, double s, int seed) {
        if (!canGrow(x, z)) return;
        broadleaf(x, z, s + 0.9, seed, JUNGLE);
        Random r = new Random(seed * 17L + x);
        int h = H(x, z);
        for (int i = 0; i < 10; i++) {
            int vx = x + r.nextInt(9) - 4, vz = z + r.nextInt(9) - 4;
            for (int y = h + 16; y > h + 3; y--) {
                int b = get(vx, y, vz) >> 4;
                if (b == LEAVES && free(vx, y - 1, vz)) {
                    for (int k = 1; k <= 2 + r.nextInt(4) && free(vx, y - k, vz); k++) set(vx, y - k, vz, leaves(JUNGLE));
                    break;
                }
            }
        }
    }

    void dead(int x, int z, int wood, int seed) {
        if (!canGrow(x, z)) return;
        Random r = new Random(seed * 53L + x * 7 + z);
        int y0 = H(x, z) + 1, th = 4 + r.nextInt(4);
        logLine(x + 0.5, y0, z + 0.5, x + 0.5 + (r.nextDouble() - 0.5) * 2, y0 + th, z + 0.5 + (r.nextDouble() - 0.5) * 2, wood);
        for (int i = 0; i < 2 + r.nextInt(2); i++) {
            double a = r.nextDouble() * Math.PI * 2, sy = y0 + th * (0.4 + r.nextDouble() * 0.5), L = 1.5 + r.nextDouble() * 2.5;
            logLine(x + 0.5, sy, z + 0.5, x + 0.5 + Math.cos(a) * L, sy + L * 0.6, z + 0.5 + Math.sin(a) * L, wood);
        }
    }

    void bush(int x, int z, int wood, double s, int seed) {
        int h = H(x, z);
        if (!canGrow(x, z)) return;
        blob(x + 0.5, h + 1.2, z + 0.5, 1.2 + s, 1.0 + s * 0.4, 1.2 + s, leaves(wood), seed);
        if (s > 0.6) set(x, h + 1, z, log(wood, 0));
    }

    // ---------------------------------------------------------------- rocks

    void boulder(int x, int z, double r, int[] pal, boolean moss, int seed) {
        int h = H(x, z);
        double cy = h - r * 0.25;
        for (int dx = (int) -r - 1; dx <= r + 1; dx++) for (int dz = (int) -r - 1; dz <= r + 1; dz++) for (int dy = (int) -r - 1; dy <= r + 1; dy++) {
            double d = Math.sqrt(dx * dx + dy * dy * 1.6 + dz * dz) + (noise((x + dx) / 2.5, (z + dz) / 2.5 + dy, seed) - 0.5) * 1.8;
            if (d > r) continue;
            int y = (int) Math.round(cy + dy);
            if (y < H(x + dx, z + dz) - 1) continue;
            int b = pick(pal, x + dx, y, z + dz, 2.2, seed);
            if (moss && d > r - 1.2 && dy > r * 0.3 && hash3(x + dx, y, z + dz, seed) < 0.6) b = MOSSY;
            set(x + dx, y, z + dz, b);
        }
    }

    // ---------------------------------------------------------------- paths

    static final int TRAIL = 0, STREET = 1, GRAVEL_ROAD = 2, NETHER_ROAD = 3, PLAZA_STONE = 4;

    /** Smooth curve through points (Catmull-Rom), sampled about every 0.4 blocks. */
    static List<double[]> curve(double[][] pts) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i + 1 < pts.length; i++) {
            double[] p0 = pts[Math.max(0, i - 1)], p1 = pts[i], p2 = pts[i + 1], p3 = pts[Math.min(pts.length - 1, i + 2)];
            double len = Math.hypot(p2[0] - p1[0], p2[1] - p1[1]);
            int n = Math.max(2, (int) (len / 0.4));
            for (int k = 0; k < n; k++) {
                double t = (double) k / n, t2 = t * t, t3 = t2 * t;
                double x = 0.5 * (2 * p1[0] + (-p0[0] + p2[0]) * t + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2 + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3);
                double z = 0.5 * (2 * p1[1] + (-p0[1] + p2[1]) * t + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2 + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3);
                out.add(new double[]{x, z});
            }
        }
        out.add(pts[pts.length - 1].clone());
        return out;
    }

    /** Insert wobble points along a straight-ish route so it winds a little. */
    static double[][] wander(double[][] pts, double amp, int seed) {
        List<double[]> l = new ArrayList<>();
        for (int i = 0; i + 1 < pts.length; i++) {
            double ax = pts[i][0], az = pts[i][1], bx = pts[i + 1][0], bz = pts[i + 1][1];
            double len = Math.hypot(bx - ax, bz - az);
            int n = Math.max(1, (int) (len / 24));
            double px = -(bz - az) / len, pz = (bx - ax) / len;
            for (int k = 0; k < n; k++) {
                double t = (double) k / n;
                double w = k == 0 ? 0 : (noise(i * 10 + k * 0.7, seed, seed) - 0.5) * 2 * amp;
                l.add(new double[]{ax + (bx - ax) * t + px * w, az + (bz - az) * t + pz * w});
            }
        }
        l.add(pts[pts.length - 1]);
        return l.toArray(new double[0][]);
    }

    /** Lays a path: follows the ground but evened out along its length, crosses water on a bridge. */
    void path(double[][] pts, double width, int style, int seed) {
        List<double[]> c = curve(pts);
        int n = c.size();
        double[] hs = new double[n];
        boolean[] wet = new boolean[n];
        for (int i = 0; i < n; i++) {
            int x = (int) Math.floor(c.get(i)[0]), z = (int) Math.floor(c.get(i)[1]);
            hs[i] = top(x, z);
            int wl = water(x, z);
            wet[i] = wl > 0 && H(x, z) < wl;
            if (wet[i]) hs[i] = wl + 2;
        }
        // smooth, then limit the grade so it stays walkable
        double[] sm = new double[n];
        int win = 10;
        for (int i = 0; i < n; i++) { double s = 0; int k = 0; for (int j = Math.max(0, i - win); j <= Math.min(n - 1, i + win); j++) { s += hs[j]; k++; } sm[i] = s / k; }
        for (int i = 0; i < n; i++) if (wet[i]) sm[i] = Math.max(sm[i], hs[i]);
        // bridges arch over water and stay level with their approaches
        for (int i = 1; i < n; i++) sm[i] = Math.max(sm[i], sm[i - 1] - 0.4);
        for (int i = n - 2; i >= 0; i--) sm[i] = Math.max(sm[i], sm[i + 1] - 0.4);
        for (int i = 1; i < n; i++) sm[i] = Math.min(sm[i], sm[i - 1] + 0.4);
        for (int i = n - 2; i >= 0; i--) sm[i] = Math.min(sm[i], sm[i + 1] + 0.4);
        for (int i = 0; i < n; i++) if (wet[i]) sm[i] = Math.max(sm[i], hs[i]);
        java.util.HashSet<Long> done = new java.util.HashSet<>();
        for (int i = 0; i < n; i++) {
            double cx = c.get(i)[0], cz = c.get(i)[1];
            double tx = c.get(Math.min(n - 1, i + 1))[0] - c.get(Math.max(0, i - 1))[0], tz = c.get(Math.min(n - 1, i + 1))[1] - c.get(Math.max(0, i - 1))[1];
            double tl = Math.hypot(tx, tz); if (tl == 0) continue;
            double px = -tz / tl, pz = tx / tl;
            double w = width * (0.85 + noise(i * 0.05, seed, seed + 3) * 0.3);
            for (double s = -w / 2 - 0.6; s <= w / 2 + 0.6; s += 0.45) {
                int x = (int) Math.floor(cx + px * s), z = (int) Math.floor(cz + pz * s);
                long key = (long) x << 32 | (z & 0xFFFFFFFFL);
                if (!done.add(key)) continue;
                double edge = Math.abs(s) / (w / 2);
                int y = (int) Math.round(sm[i]);
                int wl = water(x, z);
                if (wl > 0 && H(x, z) < wl || y > H(x, z) + 2 && wet[i]) { bridgeCell(x, y, z, edge, style, seed); continue; }
                if (edge > 1 && hash(x, z, seed + 5) < 0.55) continue;   // ragged edges
                int gy = top(x, z);
                // even out the ground: fill or cut to the path level
                int b = surfaceFor(style, x, z, edge, seed);
                if (b == -1) continue;
                if (gy < y) for (int yy = gy + 1; yy < y; yy++) set(x, yy, z, style == NETHER_ROAD ? NETHERRACK : DIRT);
                set(x, y, z, b);
                for (int yy = y + 1; yy <= Math.max(gy, y) + 3; yy++) if (!isLog(get(x, yy, z))) set(x, yy, z, AIR);
                // steps where the ground drops sharply beside the path
                if (gy > y + 1) for (int yy = y + 1; yy <= gy; yy++) set(x, yy, z, AIR);
            }
        }
        bridgeRails(c, sm, wet, width, seed);
    }

    static boolean isLog(int b) { int id = b >> 4; return id == LOG || id == LOG2; }

    int surfaceFor(int style, int x, int z, double edge, int seed) {
        double n = noise(x / 2.5, z / 2.5, seed + 7), r = hash(x, z, seed + 8);
        switch (style) {
            case STREET:
                if (edge > 0.85) return r < 0.4 ? PATH : r < 0.7 ? COARSE : r < 0.85 ? GRAVEL : GRASS;
                return pick(PAVING, x, 0, z, 2.3, seed);
            case PLAZA_STONE:
                return pick(PAVING, x, 0, z, 2.0, seed);
            case GRAVEL_ROAD:
                if (edge > 0.8) return r < 0.4 ? GRAVEL : r < 0.7 ? COARSE : ANDESITE;
                return n < 0.6 ? GRAVEL : n < 0.8 ? COBBLE : ANDESITE;
            case NETHER_ROAD:
                if (edge > 0.8) return r < 0.5 ? NETHERRACK : GRAVEL;
                return n < 0.45 ? p(112, 0) : n < 0.7 ? NETHERRACK : n < 0.85 ? SOUL_SAND : GRAVEL;
            default:
                if (edge > 0.8) return r < 0.5 ? PATH : r < 0.75 ? COARSE : -1;
                return n < 0.62 ? PATH : n < 0.8 ? COARSE : r < 0.5 ? GRAVEL : PATH;
        }
    }

    void bridgeCell(int x, int y, int z, double edge, int style, int seed) {
        boolean stone = style == STREET;
        int deck = stone ? pick(new int[]{p(98, 0), STONE, p(98, 2), COBBLE}, x, y, z, 2, seed) : p(5, hash(x, z, 4) < 0.7 ? SPRUCE : OAK);
        set(x, y, z, deck);
        for (int k = 1; k <= 3; k++) set(x, y + k, z, AIR);
        if (stone) { set(x, y - 1, z, p(98, 0)); }
        else set(x, y - 1, z, p(WSLAB, SPRUCE | 8));
    }

    void bridgeRails(List<double[]> c, double[] sm, boolean[] wet, double width, int seed) {
        int n = c.size();
        for (int i = 0; i < n; i++) {
            if (!wet[i]) continue;
            double tx = c.get(Math.min(n - 1, i + 1))[0] - c.get(Math.max(0, i - 1))[0], tz = c.get(Math.min(n - 1, i + 1))[1] - c.get(Math.max(0, i - 1))[1];
            double tl = Math.hypot(tx, tz); if (tl == 0) continue;
            double px = -tz / tl, pz = tx / tl;
            int y = (int) Math.round(sm[i]);
            for (int sd = -1; sd <= 1; sd += 2) {
                int x = (int) Math.floor(c.get(i)[0] + px * sd * (width / 2 + 0.9)), z = (int) Math.floor(c.get(i)[1] + pz * sd * (width / 2 + 0.9));
                if (!free(x, y + 1, z)) continue;
                set(x, y, z, p(5, SPRUCE));
                set(x, y + 1, z, p(SFENCE, 0));
                if (i % 9 == 0) { set(x, y + 1, z, log(SPRUCE, 0)); set(x, y + 2, z, p(SFENCE, 0)); set(x, y + 3, z, p(GLOW, 0)); for (int k = 1; k < 14 && !solid(x, y - k, z); k++) set(x, y - k, z, log(SPRUCE, 0)); }
            }
        }
    }

    // ---------------------------------------------------------------- lights

    /** A lantern on a post: fence, then glowstone boxed in by open trapdoors. */
    void lamp(int x, int z, int postWood) {
        int y = top(x, z) + 1;
        int post = postWood == SPRUCE ? p(SFENCE, 0) : postWood == DARK ? p(DFENCE, 0) : p(FENCE, 0);
        set(x, y, z, p(WALL, 0));
        set(x, y + 1, z, post); set(x, y + 2, z, post);
        lantern(x, y + 3, z);
    }
    void lantern(int x, int y, int z) {
        set(x, y, z, p(GLOW, 0));
        set(x + 1, y, z, p(TRAP, 3 | 4)); set(x - 1, y, z, p(TRAP, 2 | 4)); set(x, y, z + 1, p(TRAP, 1 | 4)); set(x, y, z - 1, p(TRAP, 0 | 4));
        set(x, y + 1, z, p(SLAB, 3));
    }

    // ---------------------------------------------------------------- houses

    static final class Style {
        int[] base = FOUNDATION, low = STONE_WALL, plaster = PLASTER;
        int frame = log(SPRUCE, 0), frameWood = SPRUCE, floorPlank = p(5, SPRUCE), door = 193, trimStairs = SPRUCE_ST, trimPlank = p(5, SPRUCE);
        int roofSt = DARK_ST, roofSt2 = SPRUCE_ST, roofSlab = p(WSLAB, DARK), roofFull = p(5, DARK), chimney = p(45, 0);
        boolean timberUpper = true, stoneGround = true, jetty = true;
        int window = p(PANE, 0);
        Style copy() { Style s = new Style(); s.base = base; s.low = low; s.plaster = plaster; s.frame = frame; s.frameWood = frameWood; s.floorPlank = floorPlank; s.door = door; s.trimStairs = trimStairs; s.trimPlank = trimPlank; s.roofSt = roofSt; s.roofSt2 = roofSt2; s.roofSlab = roofSlab; s.roofFull = roofFull; s.chimney = chimney; s.timberUpper = timberUpper; s.stoneGround = stoneGround; s.jetty = jetty; s.window = window; return s; }
    }

    static Style timber() { return new Style(); }
    /** Swap a style's roof: 0 dark oak, 1 spruce, 2 stone brick, 3 brick, 4 cobble, 5 birch-and-oak. */
    static Style roofed(Style st, int kind) {
        Style s = st.copy();
        switch (kind) {
            case 0: s.roofSt = DARK_ST; s.roofSt2 = SPRUCE_ST; s.roofSlab = p(WSLAB, DARK); s.roofFull = p(5, DARK); break;
            case 1: s.roofSt = SPRUCE_ST; s.roofSt2 = DARK_ST; s.roofSlab = p(WSLAB, SPRUCE); s.roofFull = p(5, SPRUCE); break;
            case 2: s.roofSt = SB_ST; s.roofSt2 = COBBLE_ST; s.roofSlab = p(SLAB, 5); s.roofFull = p(98, 0); break;
            case 3: s.roofSt = BRICK_ST; s.roofSt2 = BRICK_ST; s.roofSlab = p(SLAB, 4); s.roofFull = p(45, 0); break;
            case 4: s.roofSt = COBBLE_ST; s.roofSt2 = SB_ST; s.roofSlab = p(SLAB, 3); s.roofFull = COBBLE; break;
            default: s.roofSt = OAK_ST; s.roofSt2 = SPRUCE_ST; s.roofSlab = p(WSLAB, OAK); s.roofFull = p(5, OAK);
        }
        return s;
    }
    static Style oakHouse() { Style s = new Style(); s.frame = log(OAK, 0); s.frameWood = OAK; s.floorPlank = p(5, OAK); s.door = 64; s.trimStairs = OAK_ST; s.trimPlank = p(5, OAK); s.roofSt = SPRUCE_ST; s.roofSt2 = DARK_ST; s.roofSlab = p(WSLAB, SPRUCE); s.roofFull = p(5, SPRUCE); return s; }
    static Style stoneHall() { Style s = new Style(); s.timberUpper = false; s.jetty = false; s.low = new int[]{p(98, 0), p(98, 0), p(1, 6), p(98, 0), p(98, 2)}; s.plaster = s.low; s.frame = p(98, 3); s.roofSt = SB_ST; s.roofSt2 = COBBLE_ST; s.roofSlab = p(SLAB, 5); s.roofFull = p(98, 0); s.door = 197; s.trimStairs = DARK_ST; s.trimPlank = p(5, DARK); s.floorPlank = p(5, DARK); return s; }
    static Style brickHouse() { Style s = new Style(); s.timberUpper = false; s.jetty = false; s.low = new int[]{p(45, 0)}; s.plaster = new int[]{p(45, 0)}; s.frame = p(98, 0); s.roofSt = DARK_ST; s.roofSt2 = SPRUCE_ST; return s; }
    static Style cabin() { Style s = new Style(); s.timberUpper = false; s.stoneGround = false; s.jetty = false; s.low = new int[]{log(SPRUCE, 4)}; s.plaster = new int[]{p(5, SPRUCE)}; s.frame = log(SPRUCE, 0); s.roofSt = SPRUCE_ST; s.roofSt2 = DARK_ST; s.roofSlab = p(WSLAB, SPRUCE); return s; }

    /** Result of a house: door position and facing, floor level, for NPCs and paths. */
    static final class House { int doorX, doorZ, floorY, side; int outX, outZ; int x0, z0, x1, z1, wallTop, ridgeY; }

    /**
     * A timber-frame house. Footprint x0..x0+wx-1, z0..z0+wz-1 (ground floor). side: 0 north, 1 east, 2 south, 3 west
     * (the door's wall). The ridge runs along the longer side. Upper storeys jetty out over the door side and its back.
     */
    House house(int x0, int z0, int wx, int wz, int floors, int side, Style st, int seed) {
        Random r = new Random(seed * 7349L + x0 * 13 + z0);
        int x1 = x0 + wx - 1, z1 = z0 + wz - 1;
        // floor level: high enough that the downhill side shows its foundation
        int mx = Integer.MIN_VALUE, sum = 0, cnt = 0;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) { int h = top(x, z); mx = Math.max(mx, h); sum += h; cnt++; }
        int fy = Math.max((int) Math.round((double) sum / cnt) + 1, mx);
        boolean alongX = wx >= wz;
        House out = new House();
        out.floorY = fy; out.side = side; out.x0 = x0; out.z0 = z0; out.x1 = x1; out.z1 = z1;
        // foundation down to the ground, floor, clear inside
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
            boolean in = x >= x0 && x <= x1 && z >= z0 && z <= z1;
            int g = top(x, z);
            if (in) {
                for (int y = Math.min(g, fy - 1) - 2; y < fy; y++) set(x, y, z, pickV(st.base, x, y, z, g, seed));
                set(x, fy, z, (x == x0 || x == x1 || z == z0 || z == z1) ? pickV(st.base, x, fy, z, g, seed) : st.floorPlank);
                for (int y = fy + 1; y <= fy + floors * 5 + 1; y++) set(x, y, z, AIR);
            } else if (g < fy - 1 && hash(x, z, seed) < 0.5) {
                // a little plinth of rubble around the base
                set(x, g + 1, z, pickV(st.base, x, g + 1, z, g, seed + 1));
            }
            if (!in && g >= fy) for (int y = fy + 1; y <= g + 2; y++) set(x, y, z, AIR);
        }
        // walls, storey by storey
        int wt = fy;
        for (int f = 0; f < floors; f++) {
            int y0 = fy + f * 5;            // floor of this storey
            int jx = 0, jz = 0;
            if (f > 0 && st.jetty) { if (alongX) jz = 1; else jx = 1; }
            int ax0 = x0 - jx, ax1 = x1 + jx, az0 = z0 - jz, az1 = z1 + jz;
            boolean timberHere = st.timberUpper && (f > 0 || !st.stoneGround);
            for (int x = ax0; x <= ax1; x++) for (int z = az0; z <= az1; z++) {
                boolean edge = x == ax0 || x == ax1 || z == az0 || z == az1;
                if (f > 0) set(x, y0, z, edge ? log(st.frameWood, (z == az0 || z == az1) ? 4 : 8) : st.floorPlank);
                if (!edge) continue;
                boolean corner = (x == ax0 || x == ax1) && (z == az0 || z == az1);
                int along = (x == ax0 || x == ax1) ? z - az0 : x - ax0;
                int len = (x == ax0 || x == ax1) ? az1 - az0 : ax1 - ax0;
                boolean post = corner || (timberHere && along % 4 == 0) || (timberHere && along == len);
                for (int k = 1; k <= 4; k++) {
                    int y = y0 + k;
                    int b;
                    if (post) b = st.frame;
                    else if (timberHere) b = k == 4 ? log(st.frameWood, (z == az0 || z == az1) ? 4 : 8) : pick(st.plaster, x, y, z, 3, seed);
                    else if (f == 0 && st.stoneGround) b = pickV(st.low, x, y, z, fy, seed + 2);
                    else b = pick(st.plaster, x, y, z, 3, seed + 3);
                    set(x, y, z, b);
                }
                // windows between posts
                boolean winCol = !post && along > 0 && along < len && (along % 4 == 2 || len <= 4 && along == len / 2);
                if (winCol) {
                    int wy0 = y0 + 2, wy1 = y0 + 3;
                    for (int y = wy0; y <= wy1; y++) set(x, y, z, st.window);
                    // sill and shutters on the outside
                    int ox = x == ax0 ? -1 : x == ax1 ? 1 : 0, oz = z == az0 ? -1 : z == az1 ? 1 : 0;
                    int sillData = ox == 1 ? 1 : ox == -1 ? 0 : oz == 1 ? 3 : 2;
                    set(x + ox, wy0 - 1, z + oz, p(st.trimStairs, sillData | 4));
                    int td = ox == 1 ? 3 : ox == -1 ? 2 : oz == 1 ? 1 : 0;
                    if (r.nextInt(3) > 0) for (int y = wy0; y <= wy1; y++) {
                        if (ox == 0) { soft(x - 1, y, z + oz, p(TRAP, td | 4)); soft(x + 1, y, z + oz, p(TRAP, td | 4)); }
                        else { soft(x + ox, y, z - 1, p(TRAP, td | 4)); soft(x + ox, y, z + 1, p(TRAP, td | 4)); }
                    }
                }
            }
            // brackets under the jetty
            if (f > 0 && st.jetty) {
                if (alongX) for (int x = x0; x <= x1; x += 2) { set(x, y0 - 1, z0 - 1, p(st.trimStairs, 2 | 4)); set(x, y0 - 1, z1 + 1, p(st.trimStairs, 3 | 4)); }
                else for (int z = z0; z <= z1; z += 2) { set(x0 - 1, y0 - 1, z, p(st.trimStairs, 0 | 4)); set(x1 + 1, y0 - 1, z, p(st.trimStairs, 1 | 4)); }
            }
            wt = y0 + 4;
            out.x0 = ax0; out.x1 = ax1; out.z0 = az0; out.z1 = az1;
            // light in the middle of each ceiling
            set((x0 + x1) / 2, y0 + 4, (z0 + z1) / 2, p(GLOW, 0));
        }
        out.wallTop = wt;
        // door
        int dx, dz, dd;
        switch (side) {
            case 0: dx = (x0 + x1) / 2; dz = z0; dd = 3; out.outX = dx; out.outZ = z0 - 2; break;
            case 1: dx = x1; dz = (z0 + z1) / 2; dd = 0; out.outX = x1 + 2; out.outZ = dz; break;
            case 2: dx = (x0 + x1) / 2; dz = z1; dd = 1; out.outX = dx; out.outZ = z1 + 2; break;
            default: dx = x0; dz = (z0 + z1) / 2; dd = 2; out.outX = x0 - 2; out.outZ = dz; break;
        }
        out.doorX = dx; out.doorZ = dz;
        set(dx, fy + 1, dz, p(st.door, dd)); set(dx, fy + 2, dz, p(st.door, 8));
        set(dx, fy, dz, st.trimPlank);
        int ox = side == 1 ? 1 : side == 3 ? -1 : 0, oz = side == 2 ? 1 : side == 0 ? -1 : 0;
        // a step and a little canopy
        int g = top(dx + ox, dz + oz);
        if (g < fy) { set(dx + ox, fy, dz + oz, p(st.trimStairs, side == 0 ? 2 : side == 1 ? 1 : side == 2 ? 3 : 0)); for (int y = g + 1; y < fy; y++) set(dx + ox, y, dz + oz, pickV(st.base, dx + ox, y, dz + oz, g, seed)); }
        for (int s = -1; s <= 1; s++) {
            int cx = dx + ox + (oz != 0 ? s : 0), cz = dz + oz + (ox != 0 ? s : 0);
            set(cx, fy + 3, cz, p(st.trimStairs, side == 0 ? 2 : side == 1 ? 1 : side == 2 ? 3 : 0));
        }
        int tside = side == 0 ? 4 : side == 1 ? 1 : side == 2 ? 3 : 2;
        if (oz != 0) { soft(dx - 2, fy + 2, dz + oz, p(TORCH, tside)); soft(dx + 2, fy + 2, dz + oz, p(TORCH, tside)); }
        else { soft(dx + ox, fy + 2, dz - 2, p(TORCH, tside)); soft(dx + ox, fy + 2, dz + 2, p(TORCH, tside)); }
        // roof
        out.ridgeY = roof(out.x0, out.z0, out.x1, out.z1, wt, alongX, st, seed);
        // chimney at one gable end
        if (r.nextInt(3) > 0) {
            int cx, cz;
            if (alongX) { cx = r.nextBoolean() ? x0 + 1 : x1 - 1; cz = (z0 + z1) / 2 + (r.nextBoolean() ? 1 : 0); }
            else { cz = r.nextBoolean() ? z0 + 1 : z1 - 1; cx = (x0 + x1) / 2 + (r.nextBoolean() ? 1 : 0); }
            for (int y = fy + 1; y <= out.ridgeY + 2; y++) set(cx, y, cz, y > wt ? pick(new int[]{st.chimney, st.chimney, COBBLE}, cx, y, cz, 2, seed) : st.chimney);
            set(cx, out.ridgeY + 3, cz, p(WALL, 0));
        }
        // a little furniture
        furnish(x0, z0, x1, z1, fy, r);
        return out;
    }

    void furnish(int x0, int z0, int x1, int z1, int fy, Random r) {
        if (x1 - x0 < 3 || z1 - z0 < 3) return;
        set(x0 + 1, fy + 1, z0 + 1, p(58, 0));
        set(x1 - 1, fy + 1, z0 + 1, p(47, 0)); set(x1 - 1, fy + 2, z0 + 1, p(47, 0));
        set(x0 + 1, fy + 1, z1 - 1, p(54, 2));
        set((x0 + x1) / 2, fy + 1, (z0 + z1) / 2, p(171, r.nextInt(16)));
    }

    /** Gable roof with overhanging eaves over the box x0..x1, z0..z1 whose walls end at wt. Returns the ridge's y. */
    int roof(int x0, int z0, int x1, int z1, int wt, boolean alongX, Style st, int seed) {
        int span = alongX ? z1 - z0 : x1 - x0;
        int ridge = wt;
        for (int k = 0; ; k++) {
            int a = (alongX ? z0 : x0) - 1 + k, b = (alongX ? z1 : x1) + 1 - k, y = wt + k;
            if (a > b) break;
            ridge = y;
            for (int t = (alongX ? x0 : z0) - 1; t <= (alongX ? x1 : z1) + 1; t++) {
                boolean gableEdge = t == (alongX ? x0 : z0) - 1 || t == (alongX ? x1 : z1) + 1;
                int x = alongX ? t : a, z = alongX ? a : t;
                int x2 = alongX ? t : b, z2 = alongX ? b : t;
                int sid = noise((alongX ? x : z) / 2.6, k / 1.7, seed + 11) * 0.8 + hash(x, z * 7 + y, seed) * 0.2 > 0.76 ? st.roofSt2 : st.roofSt;
                int sid2 = noise((alongX ? x2 : z2) / 2.6, k / 1.7 + 40, seed + 11) * 0.8 + hash(x2, z2 * 7 + y, seed) * 0.2 > 0.76 ? st.roofSt2 : st.roofSt;
                if (a == b) { set(x, y, z, st.roofSlab); if (k > 0 && !gableEdge) set(x, y - 1, z, st.roofFull); continue; }
                set(x, y, z, p(sid, alongX ? 2 : 0));
                set(x2, y, z2, p(sid2, alongX ? 3 : 1));
                // thicken under the slope, and fill the gable ends
                if (k > 0 && !gableEdge) {
                    int ty = y - 1;
                    set(x, ty, z, st.roofFull); set(x2, ty, z2, st.roofFull);
                }
                if (k > 0) {
                    boolean gableWall = t == (alongX ? x0 : z0) || t == (alongX ? x1 : z1);
                    for (int m = a + 1; m < b; m++) {
                        int gx = alongX ? t : m, gz = alongX ? m : t;
                        if (gableWall) set(gx, y, gz, (m - a) % 3 == 0 && k > 1 ? (alongX ? log(st.frameWood, 0) : log(st.frameWood, 0)) : pick(st.timberUpper ? st.plaster : new int[]{st.trimPlank}, gx, y, gz, 3, seed));
                        else if (!gableEdge) set(gx, y, gz, AIR);
                    }
                }
            }
            if (a == b) break;
        }
        // a small window in each gable
        int mid = alongX ? (z0 + z1) / 2 : (x0 + x1) / 2;
        if (span >= 6) for (int e : new int[]{alongX ? x0 : z0, alongX ? x1 : z1}) {
            int gx = alongX ? e : mid, gz = alongX ? mid : e;
            set(gx, wt + 2, gz, st.window);
            if (span % 2 == 1) set(alongX ? e : mid + 1, wt + 2, alongX ? mid + 1 : e, st.window);
        }
        return ridge;
    }

    /** A garden around a house: fence or hedge, flower beds under the front windows, a path from the door. */
    void yard(House h, int seed) {
        Random r = new Random(seed);
        int m = 2 + r.nextInt(2);
        int x0 = h.x0 - m, x1 = h.x1 + m, z0 = h.z0 - m, z1 = h.z1 + m;
        boolean hedge = r.nextInt(3) == 0;
        int fence = r.nextBoolean() ? p(FENCE, 0) : p(SFENCE, 0);
        int ox = h.side == 1 ? 1 : h.side == 3 ? -1 : 0, oz = h.side == 2 ? 1 : h.side == 0 ? -1 : 0;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
            int y = top(x, z);
            if (!edge) {
                // flowers along the front wall
                boolean front = (h.side == 0 && z == h.z0 - 1) || (h.side == 2 && z == h.z1 + 1) || (h.side == 1 && x == h.x1 + 1) || (h.side == 3 && x == h.x0 - 1);
                if (front && free(x, y + 1, z) && Math.abs(x - h.doorX) + Math.abs(z - h.doorZ) > 2 && (get(x, y, z) >> 4) == 2) set(x, y + 1, z, p(38, new int[]{0, 3, 8, 4, 5, 6, 7}[(int) (hash(x / 3, z / 3, seed) * 7)]));
                continue;
            }
            boolean gate = ox != 0 ? (z == h.doorZ && (ox > 0 ? x == x1 : x == x0)) : (x == h.doorX && (oz > 0 ? z == z1 : z == z0));
            if (!free(x, y + 1, z) || v.has(x, y, z) && isPathish(get(x, y, z))) continue;
            if (gate) continue;
            if (hedge) { set(x, y + 1, z, leaves(r.nextBoolean() ? OAK : DARK)); }
            else set(x, y + 1, z, (x == x0 || x == x1) && (z == z0 || z == z1) ? log(OAK, 0) : fence);
        }
        // path from the door out through the gate
        for (int k = 1; k <= m + 3; k++) {
            int x = h.doorX + ox * k, z = h.doorZ + oz * k;
            int y = top(x, z);
            if (v.has(x, y, z) && isPathish(get(x, y, z))) break;
            if ((get(x, y, z) >> 4) == 2 || (get(x, y, z) >> 4) == 3) set(x, y, z, hash(x, z, seed) < 0.7 ? PATH : GRAVEL);
            if (!free(x, y + 1, z) && (get(x, y + 1, z) >> 4) != 53 && (get(x, y + 1, z) >> 4) != 134) set(x, y + 1, z, AIR);
        }
    }
    static boolean isPathish(int b) { int id = b >> 4; return id == 208 || id == 4 || id == 98 || id == 13 || b == ANDESITE || b == p(1, 6) || b == STONE; }

    // ---------------------------------------------------------------- small things

    void fenceLine(double[][] pts, int fence, int seed) {
        List<double[]> c = curve(pts);
        java.util.HashSet<Long> done = new java.util.HashSet<>();
        for (double[] q : c) {
            int x = (int) Math.floor(q[0]), z = (int) Math.floor(q[1]);
            if (!done.add((long) x << 32 | (z & 0xFFFFFFFFL))) continue;
            int y = top(x, z);
            if (free(x, y + 1, z)) set(x, y + 1, z, fence);
        }
    }

    /** Stack of crates and barrels (logs, hay, planks) for set dressing. */
    void crates(int x, int z, Random r) {
        int y = top(x, z) + 1;
        int[] opts = {log(SPRUCE, 0), log(OAK, 0), p(170, 0), p(5, SPRUCE), p(5, OAK)};
        set(x, y, z, opts[r.nextInt(opts.length)]);
        if (r.nextBoolean()) set(x, y + 1, z, opts[r.nextInt(opts.length)]);
    }
}
