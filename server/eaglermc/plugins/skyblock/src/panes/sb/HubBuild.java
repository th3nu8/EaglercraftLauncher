package panes.sb;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.TreeType;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Builds the structures on the SkyBlock hub's terrain (first start only): the Village, roads, farm, mines, and the rest. */
final class HubBuild {
    private HubBuild() {}

    static World w() { return World2.w; }
    static int H(int x, int z) { return HubGen.height(x, z); }
    static void b(int x, int y, int z, Material m) { World2.set(w(), x, y, z, m, 0); }
    static void b(int x, int y, int z, Material m, int d) { World2.set(w(), x, y, z, m, d); }
    static Material at(int x, int y, int z) { return w().getBlockAt(x, y, z).getType(); }
    static void fill(int x1, int y1, int z1, int x2, int y2, int z2, Material m, int d) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) b(x, y, z, m, d);
    }
    static boolean tree(int x, int z, TreeType t) {
        int y = H(x, z);
        Material g = at(x, y, z);
        if (g != Material.GRASS && g != Material.DIRT) return false;
        return w().generateTree(new Location(w(), x, y + 1, z), t);
    }

    static List<Runnable> jobs() {
        List<Runnable> j = new ArrayList<>();
        j.add(HubBuild::roads);
        j.add(HubBuild::village);
        j.add(HubBuild::villageGreen);
        j.add(HubBuild::farm);
        j.add(HubBuild::forest);
        j.add(HubBuild::mines);
        j.add(HubBuild::caves);
        j.add(HubBuild::graveyard);
        j.add(HubBuild::spiders);
        j.add(HubBuild::woods);
        j.add(HubBuild::fortress);
        j.add(HubBuild::end);
        return j;
    }

    // ---------------------------------------------------------------- roads

    static void road(int ax, int az, int bx, int bz) {
        double len = Math.hypot(bx - ax, bz - az);
        double dx = (bx - ax) / len, dz = (bz - az) / len, px = -dz, pz = dx;
        for (double t = 0; t <= len; t += 0.5) {
            for (double s = -1.5; s <= 1.5; s += 0.5) {
                int x = (int) Math.round(ax + dx * t + px * s), z = (int) Math.round(az + dz * t + pz * s);
                int y = H(x, z), wl = HubGen.water(x, z);
                if (y < wl) { b(x, wl, z, Material.WOOD, 1); b(x, wl + 1, z, Material.AIR); continue; }
                String reg = HubGen.region(x, z);
                Material top = reg.equals("mountain") || reg.equals("spider") ? Material.GRAVEL : reg.equals("fortress") ? Material.NETHER_BRICK : Material.GRASS_PATH;
                Material cur = at(x, y, z);
                if (cur == Material.SMOOTH_BRICK || cur == Material.QUARTZ_BLOCK) continue;
                b(x, y, z, top);
                b(x, y + 1, z, Material.AIR); b(x, y + 2, z, Material.AIR);
            }
            if (((int) t) % 22 == 11 && t - Math.floor(t) < 0.01 && t > 6 && t < len - 6) {
                int side = ((int) t / 22) % 2 == 0 ? 3 : -3;
                int x = (int) Math.round(ax + dx * t + px * side), z = (int) Math.round(az + dz * t + pz * side);
                int y = H(x, z);
                if (y >= HubGen.water(x, z)) { for (int k = 1; k <= 3; k++) b(x, y + k, z, Material.FENCE); b(x, y + 4, z, Material.GLOWSTONE); }
            }
        }
    }

    static void roads() {
        road(0, 24, 0, 84); road(0, -24, 0, -62); road(24, 0, 64, 0); road(-24, 0, -84, 0);
        road(60, 6, 198, 18);                // farm
        road(-60, 6, -228, 18);              // forest
        road(0, -84, 0, -66); road(-3, -70, -3, -138);   // mines (to the quarry rim)
        road(20, 20, 178, 190);              // graveyard
        road(-20, 20, -165, 212);            // spider's den
        road(-20, -20, -218, -218);          // howling woods
        road(20, -20, 196, -205);            // blazing fortress
    }

    // ---------------------------------------------------------------- buildings

    /** A house with log corners, windows, a gable roof (ridge along x, so keep wx >= wz) and a doorway. door: 0 north, 1 east, 2 south, 3 west. */
    static void building(int x0, int z0, int wx, int wz, int h, Material wall, int wallD, Material stairs, Material slab, int slabD, int door, String inside) {
        int y0 = H(x0 + wx / 2, z0 + wz / 2);
        for (int x = x0; x < x0 + wx; x++) for (int z = z0; z < z0 + wz; z++) {
            for (int y = y0 - 5; y < y0; y++) if (!at(x, y, z).isSolid()) b(x, y, z, Material.COBBLESTONE);
            boolean edge = x == x0 || z == z0 || x == x0 + wx - 1 || z == z0 + wz - 1;
            b(x, y0, z, edge ? Material.COBBLESTONE : Material.WOOD, edge ? 0 : 1);
            for (int k = 1; k <= h; k++) {
                if (!edge) { b(x, y0 + k, z, Material.AIR); continue; }
                boolean corner = (x == x0 || x == x0 + wx - 1) && (z == z0 || z == z0 + wz - 1);
                boolean win = !corner && (k == 2 || k == 3) && ((x - x0) % 3 == 2 || (z - z0) % 3 == 2) && k < h;
                b(x, y0 + k, z, corner ? Material.LOG : win ? Material.THIN_GLASS : wall, corner ? 1 : win ? 0 : wallD);
            }
            b(x, y0 + h + 1, z, Material.WOOD, 5);
        }
        // roof
        for (int k = 0; ; k++) {
            int z1 = z0 - 1 + k, z2 = z0 + wz - k, y = y0 + h + 1 + k;
            if (z1 > z2) break;
            for (int x = x0 - 1; x <= x0 + wx; x++) {
                if (z1 == z2) { b(x, y, z1, slab, slabD); continue; }
                b(x, y, z1, stairs, 2); b(x, y, z2, stairs, 3);
                for (int z = z1 + 1; z < z2; z++) b(x, y, z, x == x0 - 1 || x == x0 + wx ? Material.AIR : (x == x0 || x == x0 + wx - 1 ? wall : Material.AIR), x == x0 || x == x0 + wx - 1 ? wallD : 0);
            }
        }
        // doorway (3 wide, 3 high) with a lamp over it
        int mx = x0 + wx / 2, mz = z0 + wz / 2;
        for (int k = 1; k <= 3; k++) for (int s = -1; s <= 1; s++) {
            if (door == 0) b(mx + s, y0 + k, z0, Material.AIR);
            if (door == 2) b(mx + s, y0 + k, z0 + wz - 1, Material.AIR);
            if (door == 1) b(x0 + wx - 1, y0 + k, mz + s, Material.AIR);
            if (door == 3) b(x0, y0 + k, mz + s, Material.AIR);
        }
        b(mx, y0 + h, mz, Material.GLOWSTONE);
        // furniture
        Random r = new Random(x0 * 31L + z0);
        switch (inside) {
            case "bank": fill(x0 + 1, y0 + 1, z0 + 1, x0 + wx - 2, y0 + 1, z0 + 1, Material.GOLD_BLOCK, 0); b(x0 + 1, y0 + 2, z0 + 1, Material.CHEST); b(x0 + wx - 2, y0 + 2, z0 + 1, Material.CHEST); break;
            case "smith": b(x0 + 1, y0 + 1, z0 + 1, Material.ANVIL); b(x0 + 2, y0 + 1, z0 + 1, Material.FURNACE); b(x0 + 3, y0 + 1, z0 + 1, Material.FURNACE); b(x0 + wx - 2, y0 + 1, z0 + 1, Material.STATIONARY_LAVA); b(x0 + wx - 3, y0 + 1, z0 + 1, Material.CAULDRON); break;
            case "library": for (int x = x0 + 1; x < x0 + wx - 1; x++) { b(x, y0 + 1, z0 + 1, Material.BOOKSHELF); b(x, y0 + 2, z0 + 1, Material.BOOKSHELF); } b(mx, y0 + 1, z0 + 3, Material.ENCHANTMENT_TABLE); break;
            case "alchemy": b(x0 + 1, y0 + 1, z0 + 1, Material.BREWING_STAND); b(x0 + 2, y0 + 1, z0 + 1, Material.CAULDRON); b(x0 + 3, y0 + 1, z0 + 1, Material.BOOKSHELF); break;
            case "shop": b(x0 + 1, y0 + 1, z0 + 1, Material.CHEST); b(x0 + 2, y0 + 1, z0 + 1, Material.WORKBENCH); b(x0 + wx - 2, y0 + 1, z0 + 1, Material.CHEST); break;
            case "barn": for (int i = 0; i < 6; i++) b(x0 + 1 + r.nextInt(wx - 2), y0 + 1, z0 + 1 + r.nextInt(2), Material.HAY_BLOCK); break;
            default: b(x0 + 1, y0 + 1, z0 + 1, Material.WORKBENCH); b(x0 + 2, y0 + 1, z0 + 1, Material.CHEST);
        }
    }

    static void stall(int x0, int z0, int wool) {
        int y0 = H(x0, z0);
        for (int x = x0; x < x0 + 6; x++) for (int z = z0; z < z0 + 4; z++) {
            b(x, y0, z, Material.WOOD, 1);
            b(x, y0 + 4, z, Material.WOOL, (x + z) % 2 == 0 ? wool : 0);
        }
        for (int[] c : new int[][]{{x0, z0}, {x0 + 5, z0}, {x0, z0 + 3}, {x0 + 5, z0 + 3}}) for (int k = 1; k <= 3; k++) b(c[0], y0 + k, c[1], Material.FENCE);
        for (int x = x0 + 1; x < x0 + 5; x++) { b(x, y0 + 1, z0, Material.WOOD_STEP, 8); b(x, y0 + 2, z0, Material.CHEST); }
    }

    // ---------------------------------------------------------------- the village

    static void village() {
        int y = 70;
        for (int dx = -24; dx <= 24; dx++) for (int dz = -24; dz <= 24; dz++) {
            double d = Math.hypot(dx, dz);
            if (d > 24.4) continue;
            int ring = (int) d;
            Material m = ring >= 23 ? Material.QUARTZ_BLOCK : ring % 6 == 5 ? Material.SMOOTH_BRICK : Material.SMOOTH_BRICK;
            int data = ring >= 23 ? 0 : ring % 6 == 5 ? 3 : (dx * 7 + dz * 3) % 5 == 0 ? 2 : 0;
            b(dx, y, dz, m, data);
            b(dx, y + 1, dz, Material.AIR);
        }
        // fountain with a statue column
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) {
            double d = Math.hypot(dx, dz);
            if (d > 6.4) continue;
            b(dx, y, dz, Material.QUARTZ_BLOCK);
            b(dx, y + 1, dz, d > 5.4 ? Material.QUARTZ_BLOCK : Material.STATIONARY_WATER, d > 5.4 ? 1 : 0);
        }
        for (int k = 1; k <= 6; k++) b(0, y + k, 0, Material.QUARTZ_BLOCK, 2);
        b(0, y + 7, 0, Material.SEA_LANTERN);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { b(d[0], y + 6, d[1], Material.STATIONARY_WATER); b(d[0] * 2, y + 3, d[1] * 2, Material.QUARTZ_BLOCK, 1); }
        // shops and services around the plaza
        building(-26, -50, 13, 11, 5, Material.QUARTZ_BLOCK, 0, Material.QUARTZ_STAIRS, Material.STEP, 7, 2, "bank");
        stall(-10, -48, 14); stall(4, -48, 11); stall(-10, -42, 5); stall(4, -42, 4);
        building(14, -50, 13, 11, 6, Material.WOOD, 0, Material.DARK_OAK_STAIRS, Material.WOOD_STEP, 5, 2, "shop");
        building(34, -34, 11, 9, 4, Material.COBBLESTONE, 0, Material.COBBLESTONE_STAIRS, Material.STEP, 3, 3, "smith");
        building(36, -20, 13, 11, 6, Material.SMOOTH_BRICK, 0, Material.SMOOTH_STAIRS, Material.STEP, 5, 3, "library");
        building(34, 14, 11, 9, 4, Material.WOOD, 2, Material.BIRCH_WOOD_STAIRS, Material.WOOD_STEP, 2, 3, "alchemy");
        building(6, 34, 11, 9, 4, Material.BRICK, 0, Material.BRICK_STAIRS, Material.STEP, 4, 0, "shop");
        building(-16, 34, 11, 9, 4, Material.WOOD, 1, Material.SPRUCE_WOOD_STAIRS, Material.WOOD_STEP, 1, 0, "smith");
        building(-30, 34, 11, 9, 4, Material.WOOD, 0, Material.WOOD_STAIRS, Material.WOOD_STEP, 0, 0, "shop");
        building(-48, 8, 11, 9, 4, Material.SANDSTONE, 2, Material.SANDSTONE_STAIRS, Material.STEP, 1, 1, "shop");
        building(-48, -10, 11, 9, 4, Material.WOOD, 3, Material.JUNGLE_WOOD_STAIRS, Material.WOOD_STEP, 3, 1, "barn");
        building(-44, -30, 9, 9, 4, Material.STAINED_CLAY, 6, Material.QUARTZ_STAIRS, Material.STEP, 7, 1, "shop");
        // warp hall: a pavilion with a pad per zone
        int i = 0;
        fill(-30, y, -70, 30, y, -62, Material.SMOOTH_BRICK, 0);
        fill(-30, y + 1, -70, 30, y + 6, -62, Material.AIR, 0);
        for (int x = -30; x <= 30; x += 6) for (int z : new int[]{-70, -62}) { for (int k = 1; k <= 5; k++) b(x, y + k, z, Material.QUARTZ_BLOCK, 2); }
        fill(-30, y + 6, -70, 30, y + 6, -62, Material.STEP, 7);
        for (World2.Zone zz : World2.ZONES.values()) {
            if (zz.name.equals("Village")) continue;
            int[] p = World2.pad(i);
            fill(p[0] - 1, y, p[1] - 1, p[0] + 1, y, p[1] + 1, Material.WOOL, i % 16);
            b(p[0], y, p[1], Material.EMERALD_BLOCK);
            b(p[0], y + 1, p[1], Material.GOLD_PLATE);
            i++;
        }
        // the Catacombs gate on the east road
        for (int k = 1; k <= 7; k++) for (int s = -3; s <= 3; s++) if (Math.abs(s) == 3 || k == 7) b(64, y + k, s, Material.SMOOTH_BRICK, 2);
        fill(64, y + 1, -2, 64, y + 6, 2, Material.STAINED_GLASS, 15);
        fill(62, y, -4, 66, y, 4, Material.SMOOTH_BRICK, 1);
        // fishing dock at the pond
        for (int z = 52; z <= 58; z++) for (int x = -34; x <= -30; x++) b(x, 69, z, Material.WOOD, 1);
    }

    static void villageGreen() {
        Random r = new Random(4);
        int y = 70;
        // lamps and flower beds around the plaza
        for (int k = 0; k < 16; k++) {
            double a = k * Math.PI / 8 + 0.2;
            int x = (int) Math.round(Math.cos(a) * 26), z = (int) Math.round(Math.sin(a) * 26);
            if (Math.abs(x) <= 2 || Math.abs(z) <= 2) continue;
            for (int h = 1; h <= 3; h++) b(x, y + h, z, Material.COBBLE_WALL);
            b(x, y + 4, z, Material.GLOWSTONE);
        }
        for (int k = 0; k < 220; k++) {
            int x = r.nextInt(160) - 80, z = r.nextInt(160) - 80;
            double d = Math.hypot(x, z);
            if (d < 27 || d > 80 || Math.abs(x) <= 3 || Math.abs(z) <= 3) continue;
            if (at(x, H(x, z), z) != Material.GRASS || at(x, H(x, z) + 1, z) != Material.AIR) continue;
            if (blocked(x, z)) continue;
            if (r.nextInt(5) == 0) { TreeType[] t = {TreeType.TREE, TreeType.BIRCH, TreeType.BIG_TREE}; tree(x, z, t[r.nextInt(3)]); }
            else b(x, H(x, z) + 1, z, r.nextBoolean() ? Material.RED_ROSE : Material.YELLOW_FLOWER, r.nextBoolean() ? 0 : r.nextInt(9));
        }
    }

    /** Places in the village where trees and flowers shouldn't go (buildings, warp hall, roads). */
    static boolean blocked(int x, int z) {
        int[][] boxes = {{-28, -52, 16, -38}, {14, -52, 28, -38}, {32, -36, 50, -8}, {32, 12, 46, 24}, {-32, 32, 18, 44}, {-50, -32, -32, 18}, {-32, -72, 32, -60}, {60, -6, 68, 6}, {-44, 48, -20, 72}};
        for (int[] bx : boxes) if (x >= bx[0] - 2 && x <= bx[2] + 2 && z >= bx[1] - 2 && z <= bx[3] + 2) return true;
        return Math.abs(x) <= 3 && Math.abs(z) < 90 || Math.abs(z) <= 3 && Math.abs(x) < 90;
    }

    // ---------------------------------------------------------------- farm

    static void farm() {
        int y = 69;
        Material[] crops = {Material.CROPS, Material.CARROT, Material.POTATO};
        for (int c = 0; c < 3; c++) {
            int x0 = 198 + c * 19, z0 = -46;
            for (int dx = 0; dx < 17; dx++) for (int dz = 0; dz < 17; dz++) {
                b(x0 + dx, y + 1, z0 + dz, Material.AIR);
                if (dz % 5 == 2) { b(x0 + dx, y, z0 + dz, Material.STATIONARY_WATER); continue; }
                b(x0 + dx, y, z0 + dz, Material.SOIL, 7);
                b(x0 + dx, y + 1, z0 + dz, crops[c], 7);
            }
            for (int dx = -1; dx <= 17; dx++) { b(x0 + dx, y + 1, z0 - 1, Material.FENCE); b(x0 + dx, y + 1, z0 + 17, dx == 8 ? Material.AIR : Material.FENCE); }
        }
        for (int dx = 0; dx < 14; dx++) for (int dz = 0; dz < 10; dz++) {
            b(258 + dx, y, -24 + dz, Material.DIRT); b(258 + dx, y + 1, -24 + dz, (dx + dz) % 2 == 0 ? Material.PUMPKIN : Material.AIR);
            b(276 + dx, y, -24 + dz, Material.DIRT); b(276 + dx, y + 1, -24 + dz, (dx + dz) % 2 == 0 ? Material.MELON_BLOCK : Material.AIR);
        }
        for (int x = 196; x <= 292; x++) {
            b(x, y, 6, Material.STATIONARY_WATER);
            for (int s : new int[]{5, 7}) { b(x, y, s, Material.SAND); for (int k = 1; k <= 3; k++) b(x, y + k, s, x % 9 == 0 ? Material.AIR : Material.SUGAR_CANE_BLOCK); }
        }
        for (int x = 200; x <= 292; x += 6) { b(x, y, 6, Material.WOOD, 1); b(x, y + 1, 6, Material.AIR); }
        for (int dx = 0; dx < 12; dx++) for (int dz = 0; dz < 8; dz++) {
            b(262 + dx, y, 14 + dz, Material.SAND);
            for (int k = 1; k <= 3; k++) b(262 + dx, y + k, 14 + dz, dx % 2 == 0 && dz % 2 == 0 ? Material.CACTUS : Material.AIR);
        }
        for (int dx = 0; dx < 10; dx++) for (int dz = 0; dz < 8; dz++) {
            b(282 + dx, y, 14 + dz, Material.MYCEL);
            b(282 + dx, y + 1, 14 + dz, (dx * 3 + dz) % 3 == 0 ? ((dx + dz) % 2 == 0 ? Material.RED_MUSHROOM : Material.BROWN_MUSHROOM) : Material.AIR);
        }
        // barn, pen, windmill, lake dock
        building(250, 30, 17, 13, 6, Material.STAINED_CLAY, 14, Material.DARK_OAK_STAIRS, Material.WOOD_STEP, 5, 3, "barn");
        for (int dx = 0; dx <= 24; dx++) for (int dz = 0; dz <= 22; dz++) {
            if (dx == 0 || dz == 0 || dx == 24 || dz == 22) b(198 + dx, H(198 + dx, 50 + dz) + 1, 50 + dz, dx == 12 && dz == 0 ? Material.FENCE_GATE : Material.FENCE);
        }
        int wy = H(226, 80);
        for (int k = 1; k <= 12; k++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (Math.abs(dx) == 2 || Math.abs(dz) == 2) b(226 + dx, wy + k, 80 + dz, Material.COBBLESTONE);
        for (int s = -6; s <= 6; s++) { b(226 + s, wy + 10, 77, Material.WOOL, 0); b(226, wy + 10 + s, 77, Material.WOOL, 0); }
        for (int x = 276; x <= 284; x++) for (int z = 84; z <= 86; z++) b(x, 68, z, Material.WOOD, 1);
    }

    // ---------------------------------------------------------------- forest, woods

    static void forest() {
        building(-244, 16, 9, 9, 4, Material.LOG, 1, Material.SPRUCE_WOOD_STAIRS, Material.WOOD_STEP, 1, 1, "shop");
        Random r = new Random(9);
        TreeType[] types = {TreeType.TREE, TreeType.BIRCH, TreeType.REDWOOD, TreeType.SMALL_JUNGLE, TreeType.ACACIA, TreeType.DARK_OAK, TreeType.BIG_TREE, TreeType.TALL_BIRCH};
        int placed = 0;
        for (int k = 0; k < 1400 && placed < 320; k++) {
            int dx = r.nextInt(180) - 90, dz = r.nextInt(180) - 90;
            double d = Math.hypot(dx, dz);
            if (d > 88 || d < 12) continue;
            int sector = (int) ((Math.atan2(dz, dx) + Math.PI) / (Math.PI * 2) * 8) % 8;
            if (Math.abs(dz) <= 4 && dx > 0) continue;   // keep the road clear
            if (tree(-240 + dx, 20 + dz, types[sector])) placed++;
        }
        for (int k = 0; k < 12; k++) { int x = -250 + r.nextInt(20), z = 4 + r.nextInt(8); b(x, H(x, z) + 1, z, Material.LOG, r.nextInt(4) | 4); }
    }

    static void woods() {
        Random r = new Random(10);
        int placed = 0;
        for (int k = 0; k < 1200 && placed < 240; k++) {
            int dx = r.nextInt(170) - 85, dz = r.nextInt(170) - 85;
            double d = Math.hypot(dx, dz);
            if (d > 84 || d < 13) continue;
            TreeType t = r.nextInt(3) == 0 ? TreeType.TALL_REDWOOD : r.nextBoolean() ? TreeType.DARK_OAK : TreeType.REDWOOD;
            if (tree(-230 + dx, -230 + dz, t)) placed++;
        }
        // ranger tower
        int y = H(-230, -230);
        for (int k = 0; k <= 14; k++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
            if (Math.abs(dx) == 2 || Math.abs(dz) == 2) b(-230 + dx, y + k, -230 + dz, (Math.abs(dx) == 2 && Math.abs(dz) == 2) ? Material.LOG : k % 5 == 3 ? Material.AIR : Material.WOOD, (Math.abs(dx) == 2 && Math.abs(dz) == 2) ? 1 : 1);
        fill(-233, y + 15, -233, -227, y + 15, -227, Material.WOOD, 1);
        for (int k = 1; k <= 15; k++) { b(-230, y + k, -229, Material.LADDER, 3); b(-230, y + k, -230, Material.AIR); }
        b(-228, y + 1, -230, Material.AIR); b(-228, y + 2, -230, Material.AIR);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) if (Math.abs(dx) == 3 || Math.abs(dz) == 3) b(-230 + dx, y + 16, -230 + dz, Material.FENCE);
        b(-230, y + 16, -230, Material.TORCH);
    }

    // ---------------------------------------------------------------- mines

    static void mines() {
        int qx = HubGen.QX, qz = HubGen.QZ, gy = HubGen.GY;
        // a ramp from the quarry floor up to the rim, towards the village
        int rimZ = qz + HubGen.QR + 3, rimY = H(qx, rimZ);
        int prev = gy;
        for (int z = qz; z <= rimZ; z++) {
            int y = gy + (int) Math.round((rimY - gy) * (double) (z - qz) / (rimZ - qz));
            for (int x = qx - 5; x <= qx - 1; x++) {
                for (int k = gy - 2; k <= y; k++) b(x, k, z, Material.SMOOTH_BRICK, k == y ? 0 : 2);
                for (int k = y + 1; k <= y + 4; k++) b(x, k, z, Material.AIR);
                if (y > prev) b(x, y, z, Material.SMOOTH_STAIRS, 3);
            }
            prev = y;
        }
        // the miner's hut on the rim
        building(qx + 1, qz + HubGen.QR + 6, 11, 9, 4, Material.WOOD, 1, Material.SPRUCE_WOOD_STAIRS, Material.WOOD_STEP, 1, 3, "smith");
        // supports and lights along the tunnel into the mountain
        for (int z = qz - 12; z >= HubGen.MZ + 15; z -= 6) {
            double t = Math.max(0, Math.min(1, (qz - 30 - z) / 60.0));
            int cx = (int) Math.round(qx + (HubGen.MX - qx) * t);
            for (int k = 1; k <= 3; k++) { b(cx - 2, gy + k, z, Material.FENCE); b(cx + 2, gy + k, z, Material.FENCE); }
            fill(cx - 2, gy + 4, z, cx + 2, gy + 4, z, Material.WOOD, 1);
            b(cx, gy + 5, z, Material.GLOWSTONE);
        }
        // a sign of what's inside
        for (int k = 1; k <= 5; k++) for (int s = -3; s <= 3; s++) if (Math.abs(s) == 3 || k == 5) { int z = qz - 9; double t = Math.max(0, Math.min(1, (qz - 30 - z) / 60.0)); b((int) Math.round(qx + (HubGen.MX - qx) * t) + s, gy + k, z + 1, Material.LOG, 1); }
    }

    static void light(int cx, int cz, int r, int floor, int maxUp) {
        for (int dx = -r; dx <= r; dx += 7) for (int dz = -r; dz <= r; dz += 7) {
            if (dx * dx + dz * dz > r * r) continue;
            int x = cx + dx, z = cz + dz;
            if (at(x, floor + 1, z) != Material.AIR) continue;
            for (int y = floor + 2; y <= floor + maxUp; y++) if (at(x, y, z).isSolid()) { b(x, y, z, Material.GLOWSTONE); break; }
        }
    }

    static void caves() {
        light(HubGen.MX, HubGen.MZ, 30, HubGen.GY, 13);
        for (int f : HubGen.DEEP) light(HubGen.MX, HubGen.MZ, 22, f, 7);
        // ladder shaft between the gold cave and the caverns
        int sx = HubGen.SHAFT_X, sz = HubGen.SHAFT_Z;
        for (int y = HubGen.DEEP[HubGen.DEEP.length - 1] + 1; y <= HubGen.GY + 3; y++) {
            if (!at(sx, y, sz - 2).isSolid()) b(sx, y, sz - 2, Material.SMOOTH_BRICK, 0);
            b(sx, y, sz - 1, Material.LADDER, 3);
        }
        for (int f : HubGen.DEEP) b(sx, f + 6, sz - 2, Material.GLOWSTONE);
    }

    // ---------------------------------------------------------------- graveyard, spider's den

    static void graveyard() {
        Random r = new Random(7);
        int cx = 210, cz = 220;
        for (int k = 0; k < 70; k++) {
            int x = cx + r.nextInt(90) - 45, z = cz + r.nextInt(90) - 45;
            if (Math.hypot(x - cx, z - cz) > 48 || x >= 212 && x <= 238 && z >= 228 && z <= 248) continue;
            int y = H(x, z);
            if (at(x, y + 1, z) != Material.AIR) continue;
            b(x, y + 1, z, Material.COBBLE_WALL); b(x, y + 2, z, Material.STEP, 3);
            b(x, y, z + 1, Material.DIRT, 1); b(x, y, z + 2, Material.DIRT, 1);
            if (r.nextInt(5) == 0) b(x + 1, y + 1, z, r.nextBoolean() ? Material.DEAD_BUSH : Material.JACK_O_LANTERN);
        }
        for (int a = 0; a < 360; a += 2) {
            int x = cx + (int) Math.round(Math.cos(Math.toRadians(a)) * 55), z = cz + (int) Math.round(Math.sin(Math.toRadians(a)) * 55);
            if (a > 215 && a < 235) continue;   // gate towards the village road
            b(x, H(x, z) + 1, z, Material.IRON_FENCE);
        }
        for (int k = 0; k < 10; k++) {
            int x = cx + r.nextInt(80) - 40, z = cz + r.nextInt(80) - 40, y = H(x, z);
            for (int h = 1; h <= 6; h++) b(x, y + h, z, Material.LOG_2, 1);
            b(x + 1, y + 5, z, Material.LOG_2, 5); b(x - 1, y + 4, z, Material.LOG_2, 5);
        }
        // the mausoleum over the crypt, with a ladder down
        building(218, 232, 15, 13, 5, Material.SMOOTH_BRICK, 2, Material.SMOOTH_STAIRS, Material.STEP, 5, 0, "none");
        int top = H(225, 238);
        for (int y = 59; y <= top; y++) { b(225, y, 238, Material.LADDER, 3); b(225, y, 237, Material.SMOOTH_BRICK, 0); }
        b(225, top + 1, 238, Material.AIR);
        for (int x = 216; x <= 234; x += 6) for (int z = 232; z <= 244; z += 6) b(x, 65, z, Material.GLOWSTONE);
        for (int k = 0; k < 14; k++) b(215 + r.nextInt(21), 59 + 1 + r.nextInt(4), 231 + r.nextInt(15), Material.WEB);
        building(186, 196, 9, 9, 4, Material.WOOD, 5, Material.DARK_OAK_STAIRS, Material.WOOD_STEP, 5, 2, "shop");
    }

    static void spiders() {
        Random r = new Random(8);
        int cx = -210, cz = 220;
        for (int k = 0; k < 260; k++) {
            int x = cx + r.nextInt(140) - 70, z = cz + r.nextInt(140) - 70;
            if (Math.hypot(x - cx, z - cz) > 66) continue;
            int y = H(x, z);
            if (at(x, y + 1, z) != Material.AIR || !at(x, y, z).isSolid()) continue;
            if (r.nextInt(6) == 0) { for (int dx = -1; dx <= 1; dx++) for (int dy = 0; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) if (r.nextBoolean()) b(x + dx, y + 1 + dy, z + dz, Material.MOSSY_COBBLESTONE); }
            else b(x, y + 1, z, Material.WEB);
        }
        int y = H(cx, cz);
        for (int a = 0; a < 360; a += 15) { int x = cx + (int) Math.round(Math.cos(Math.toRadians(a)) * 6), z = cz + (int) Math.round(Math.sin(Math.toRadians(a)) * 6); b(x, H(x, z) + 1, z, Material.WEB); b(x, H(x, z) + 2, z, Material.WEB); }
        fill(cx - 3, y, cz - 3, cx + 3, y, cz + 3, Material.COBBLESTONE, 0);
        fill(cx - 3, y + 1, cz - 3, cx + 3, y + 4, cz + 3, Material.AIR, 0);
    }

    // ---------------------------------------------------------------- blazing fortress

    static void fortress() {
        int cx = 215, cz = -215, y = 70;
        for (int dx = -13; dx <= 13; dx++) for (int dz = -13; dz <= 13; dz++) {
            boolean wall = Math.abs(dx) == 13 || Math.abs(dz) == 13;
            b(cx + dx, y, cz + dz, Material.NETHER_BRICK);
            for (int k = 1; k <= 7; k++) b(cx + dx, y + k, cz + dz, wall && !(Math.abs(dx) <= 2 && k <= 4 && dx != 0 || Math.abs(dz) <= 2 && dx == -13 && k <= 4) ? Material.NETHER_BRICK : Material.AIR);
            if (wall && (dx + dz) % 2 == 0) b(cx + dx, y + 8, cz + dz, Material.NETHER_FENCE);
        }
        for (int[] c : new int[][]{{-13, -13}, {13, -13}, {-13, 13}, {13, 13}}) {
            fill(cx + c[0] - 2, y + 1, cz + c[1] - 2, cx + c[0] + 2, y + 12, cz + c[1] + 2, Material.NETHER_BRICK, 0);
            b(cx + c[0], y + 13, cz + c[1], Material.GLOWSTONE);
        }
        for (int dx = -8; dx <= 0; dx++) for (int dz = -10; dz <= -5; dz++) { b(cx + dx, y, cz + dz, Material.SOUL_SAND); b(cx + dx, y + 1, cz + dz, Material.NETHER_WARTS, 3); }
        for (int dx = 4; dx <= 9; dx++) for (int dz = 4; dz <= 9; dz++) b(cx + dx, y, cz + dz, Material.STATIONARY_LAVA);
        // quartz and glowstone on the volcano's slopes
        Random r = new Random(12);
        for (int k = 0; k < 400; k++) {
            int x = 255 + r.nextInt(100) - 50, z = -245 + r.nextInt(100) - 50;
            double d = Math.hypot(x - 255, z + 245);
            if (d > 48 || d < 15) continue;
            int hy = H(x, z);
            if (at(x, hy + 1, z) != Material.AIR) continue;
            b(x, hy + 1, z, r.nextInt(4) == 0 ? Material.GLOWSTONE : r.nextInt(3) == 0 ? Material.NETHERRACK : Material.QUARTZ_ORE);
        }
    }

    // ---------------------------------------------------------------- the end (a floating island off the coast)

    static void end() {
        World2.Zone e = World2.ZONES.get("The End");
        World2.island(w(), e.x, e.y, e.z, e.r, Material.ENDER_STONE, 0, Material.ENDER_STONE, 0, 101);
        Random r = new Random(13);
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4;
            int x = e.x + (int) Math.round(Math.cos(a) * 32), z = e.z + (int) Math.round(Math.sin(a) * 32);
            int h = 10 + r.nextInt(12);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = 1; y <= h; y++) b(x + dx, e.y + y, z + dz, Material.OBSIDIAN);
            b(x, e.y + h + 1, z, Material.SEA_LANTERN);
        }
        fill(e.x - 6, e.y, e.z - 6, e.x + 6, e.y, e.z + 6, Material.OBSIDIAN, 0);
        for (int k = 0; k < 8; k++) { double a = k * Math.PI / 4; b(e.x + (int) Math.round(Math.cos(a) * 4), e.y + 1, e.z + (int) Math.round(Math.sin(a) * 4), Material.ENDER_PORTAL_FRAME, 0); }
        for (int k = 0; k < 120; k++) { int x = e.x + r.nextInt(90) - 45, z = e.z + r.nextInt(90) - 45; Block bl = w().getBlockAt(x, e.y, z); if (bl.getType() == Material.ENDER_STONE && at(x, e.y + 1, z) == Material.AIR) b(x, e.y + 1, z, r.nextInt(5) == 0 ? Material.OBSIDIAN : Material.ENDER_STONE); }
    }
}
