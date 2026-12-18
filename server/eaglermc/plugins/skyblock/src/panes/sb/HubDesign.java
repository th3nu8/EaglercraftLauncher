package panes.sb;

import java.util.Random;

import static panes.sb.HubMap.*;

/** Everything built on the hub island: the Village, roads, nature, and each zone's landmarks. */
final class HubDesign extends HubKit {
    HubDesign(Vox v) { super(v); }

    void all() {
        village();
        roads();
        farm();
        forestCamp();
        mines();
        graveyard();
        spiders();
        woods();
        fortress();
        end();
        waterfall();
        lighthouse();
        nature();
        // keep every spot where someone stands clear of leaves and bushes
        for (java.util.Map.Entry<String, double[]> e : ANCHORS.entrySet()) {
            String k = e.getKey();
            if (!(k.startsWith("npc:") || k.startsWith("warp:") || k.startsWith("back:"))) continue;
            int x = (int) Math.floor(e.getValue()[0]), y = (int) Math.floor(e.getValue()[1]), z = (int) Math.floor(e.getValue()[2]);
            for (int dy = 0; dy <= 2; dy++) { int id = get(x, y + dy, z) >> 4; if (id == LEAVES || id == LEAVES2 || id == 31 || id == 175 || id == 37 || id == 38) set(x, y + dy, z, AIR); }
        }
    }

    static void anchor(String name, double x, double y, double z, double yaw) { ANCHORS.put(name, new double[]{x, y, z, yaw}); }
    void npc(String id, int x, int z, double faceX, double faceZ) {
        int y = top(x, z) + 1;
        anchor("npc:" + id, x + 0.5, y, z + 0.5, Math.toDegrees(Math.atan2(-(faceX - x), faceZ - z)));
    }
    /** NPC standing in front of a house door, facing out. */
    void npcAt(String id, House h, int side) {
        int x = h.outX, z = h.outZ;
        int ox = h.side == 1 ? 1 : h.side == 3 ? -1 : 0, oz = h.side == 2 ? 1 : h.side == 0 ? -1 : 0;
        if (side != 0) { x += oz != 0 ? side * 2 : 0; z += ox != 0 ? side * 2 : 0; }
        // stand on the ground in front of the door (not on the eaves above it)
        int y = h.floorY + 1;
        while (y > h.floorY - 8 && !solid(x, y - 1, z)) y--;
        while (y < h.floorY + 4 && (solid(x, y, z) || solid(x, y + 1, z))) y++;
        anchor("npc:" + id, x + 0.5, y, z + 0.5, Math.toDegrees(Math.atan2(-(ox * 10.0), oz * 10.0)));
    }

    // ================================================================= the Village

    void village() {
        plaza();
        clockTower(-24, -24);
        // the four streets
        path(new double[][]{{0, -15}, {1, -40}, {0, -64}, {-2, -96}, {-8, -116}, {-9, -125}}, 5, STREET, 101);
        path(new double[][]{{15, 0}, {40, 2}, {62, 0}, {80, 1}}, 5, STREET, 102);
        path(new double[][]{{0, 15}, {2, 40}, {-1, 66}, {1, 90}}, 5, STREET, 103);
        path(new double[][]{{-15, 0}, {-40, -2}, {-66, 1}, {-86, 3}}, 5, STREET, 104);
        // north street: bank, auction house, the bazaar, the warp hall
        House bank = house(-40, -56, 17, 13, 2, 1, stoneHall(), 11);
        npcAt("banker", bank, 0);
        Style ah = stoneHall(); ah.roofSt = DARK_ST; ah.roofSt2 = SPRUCE_ST; ah.roofSlab = p(WSLAB, DARK); ah.roofFull = p(5, DARK);
        House auction = house(24, -56, 17, 13, 2, 3, ah, 12);
        npcAt("auction", auction, 0);
        bazaar();
        warpHall(-84);
        // east street: the forge, the library, the alchemist, the catacombs gate
        Style forge = stoneHall(); forge.roofSt = COBBLE_ST; forge.roofSt2 = SB_ST; forge.roofSlab = p(SLAB, 3); forge.roofFull = COBBLE; forge.low = STONE_WALL;
        House smith = house(22, -22, 13, 9, 1, 2, forge, 13);
        forgeYard(smith);
        npcAt("blacksmith", smith, 0);
        Style lib = stoneHall(); lib.roofSt = DARK_ST; lib.roofSt2 = SPRUCE_ST; lib.roofSlab = p(WSLAB, DARK); lib.roofFull = p(5, DARK); lib.timberUpper = true; lib.plaster = new int[]{p(5, DARK), p(5, SPRUCE)};
        House library = house(22, 10, 15, 11, 2, 0, lib, 14);
        npcAt("enchanter", library, -1);
        npcAt("librarian", library, 1);
        Style alc = oakHouse(); alc.plaster = new int[]{p(159, 10), p(159, 2), p(35, 10)}; alc.roofSt = DARK_ST;
        House alch = house(46, -20, 9, 9, 2, 2, alc, 15);
        npcAt("alchemist", alch, 0);
        catacombsGate(84, 1);
        // south street: weapon and armour smiths, the adventurer, the tavern
        House weap = house(9, 22, 11, 9, 1, 3, roofed(timber(), 1), 16);
        npcAt("weaponsmith", weap, 0);
        House armor = house(-20, 22, 11, 9, 1, 1, brickHouse(), 17);
        npcAt("armorsmith", armor, 0);
        House adv = house(-22, 40, 13, 9, 2, 1, roofed(oakHouse(), 0), 18);
        npcAt("adventurer", adv, 0);
        House tavern = house(9, 40, 15, 11, 2, 3, roofed(timber(), 3), 19);
        // west street: builder, pet shop, confectioner, then the river and the fisherman
        Style bld = oakHouse(); bld.roofSt = SPRUCE_ST; bld.plaster = new int[]{p(5, BIRCH), p(5, OAK)};
        House builder = house(-40, 8, 13, 9, 1, 0, bld, 20);
        Random r = new Random(5);
        for (int i = 0; i < 6; i++) crates(-42 + r.nextInt(3), 10 + i, r);
        npcAt("builder", builder, 0);
        House pets = house(-42, -22, 13, 9, 1, 2, roofed(timber(), 2), 21);
        npcAt("petshop", pets, 0);
        petPen(-42, -36);
        Style bak = timber(); bak.plaster = new int[]{p(159, 0), p(159, 1), p(35, 0)}; bak.roofSt = BRICK_ST; bak.roofSt2 = DARK_ST; bak.roofSlab = p(SLAB, 4); bak.roofFull = p(45, 0);
        House bakery = house(-64, 8, 11, 9, 2, 0, bak, 22);
        npcAt("cookie", bakery, 0);
        fisherman();
        // homes around the edges
        int[][] homes = {{-64, -26, 9, 8, 2, 2}, {44, 22, 10, 8, 1, 0}, {40, 38, 9, 9, 2, 3}, {-46, 40, 9, 8, 2, 1}, {-48, 56, 10, 8, 1, 0}, {22, 64, 9, 8, 2, 3},
                {-26, 62, 9, 8, 1, 1}, {62, -34, 9, 8, 2, 2}, {-62, -48, 8, 9, 1, 1}, {60, 22, 8, 9, 2, 3}, {26, 80, 9, 8, 1, 3}, {-24, 80, 8, 9, 2, 1}};
        Style[] styles = {timber(), oakHouse(), brickHouse(), timber(), cabin(), oakHouse(), timber()};
        int[] roofs = {1, 2, 0, 3, 1, 4, 0, 5, 2, 1, 3, 0};
        for (int i = 0; i < homes.length; i++) {
            int[] h = homes[i];
            House hs = house(h[0], h[1], h[2], h[3], h[4], h[5], roofed(styles[i % styles.length], roofs[i % roofs.length]), 40 + i);
            yard(hs, 60 + i);
        }
        yard(tavern, 59); yard(adv, 58);
        // the guide, the hunter, the fairy, the dungeon gatekeeper and the hub's lamps
        npc("guide", 4, 9, 0, 40);
        npc("slayer", -12, 11, 0, 40);
        fairyGarden(14, -14);
        npc("dungeon", 78, 6, 40, 6);
        for (int[] l : new int[][]{{4, -24}, {-4, -36}, {4, -48}, {-4, -60}, {24, 4}, {40, -4}, {56, 4}, {70, -4}, {4, 26}, {-4, 38}, {4, 52}, {-4, 70},
                {-24, -4}, {-38, 4}, {-54, -4}, {-72, 5}, {13, 13}, {-13, 13}, {13, -13}, {-13, -13}}) lamp(l[0], l[1], SPRUCE);
        anchor("spawn", 0.5, PLAZA_Y + 1, 15.5, 180);
    }

    void plaza() {
        int y = PLAZA_Y;
        for (int x = -20; x <= 20; x++) for (int z = -20; z <= 20; z++) {
            double d = Math.hypot(x, z) + (noise(x / 3.0, z / 3.0, 300) - 0.5) * 1.5;
            if (d > 19) continue;
            int b;
            int ring = (int) Math.hypot(x, z);
            if (ring == 15 || ring == 8) b = p(98, 0);
            else if (ring == 16 || ring == 7) b = p(1, 6);
            else if (Math.abs(x) == Math.abs(z) && ring < 15) b = p(1, 6);
            else b = pick(PAVING, x, 0, z, 2.2, 301);
            int g = top(x, z);
            for (int yy = Math.min(g, y) - 1; yy < y; yy++) set(x, yy, z, DIRT);
            set(x, y, z, b);
            for (int yy = y + 1; yy <= Math.max(g, y) + 3; yy++) set(x, yy, z, AIR);
        }
        // fountain: a wide basin, a raised bowl and a lantern column
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            double d = Math.hypot(x, z);
            if (d > 6.3) continue;
            set(x, y, z, p(98, 0));
            if (d > 5.3) { set(x, y + 1, z, p(98, 0)); set(x, y + 2, z, p(SLAB, 5)); }
            else { set(x, y, z, p(98, 0)); set(x, y + 1, z, WATER); }
        }
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            double d = Math.hypot(x, z);
            if (d > 2.3) continue;
            for (int k = 1; k <= 3; k++) set(x, y + k, z, d < 1 ? p(98, 3) : p(98, 0));
            if (d > 1.3) { set(x, y + 4, z, p(SLAB, 5)); }
            else set(x, y + 4, z, WATER);
        }
        set(0, y + 4, 0, p(98, 3)); set(0, y + 5, 0, p(98, 3)); set(0, y + 6, 0, p(169, 0)); set(0, y + 7, 0, p(SLAB, 5));
        // little falls from the bowl
        for (int[] d : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}}) { int fx = d[0] + Integer.signum(d[0]), fz = d[1] + Integer.signum(d[1]); for (int k = 2; k <= 4; k++) set(fx, y + k, fz, p(8, 8)); set(d[0], y + 4, d[1], WATER); }
        // benches and planters around the ring
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4 + Math.PI / 8;
            int bx = (int) Math.round(Math.cos(a) * 12), bz = (int) Math.round(Math.sin(a) * 12);
            if (k % 2 == 0) { set(bx, y + 1, bz, p(LEAVES, 0 | 4)); set(bx, y, bz, GRASS); set(bx + 1, y + 1, bz, p(LEAVES, 0 | 4)); set(bx, y + 1, bz + 1, p(LEAVES, 0 | 4)); }
            else { set(bx, y + 1, bz, p(SPRUCE_ST, Math.abs(bx) > Math.abs(bz) ? (bx > 0 ? 0 : 1) : (bz > 0 ? 2 : 3))); }
        }
    }

    void clockTower(int cx, int cz) {
        int g = PLAZA_Y;
        int h = 30;
        for (int x = cx - 3; x <= cx + 3; x++) for (int z = cz - 3; z <= cz + 3; z++) {
            boolean edge = Math.abs(x - cx) == 3 || Math.abs(z - cz) == 3;
            boolean corner = Math.abs(x - cx) == 3 && Math.abs(z - cz) == 3;
            for (int y = top(x, z) - 2; y <= g; y++) set(x, y, z, pickV(FOUNDATION, x, y, z, g, 400));
            for (int y = g + 1; y <= g + h; y++) {
                if (!edge) { set(x, y, z, AIR); continue; }
                int b = corner ? (y % 6 == 0 ? p(98, 3) : p(1, 6)) : pickV(new int[]{p(98, 0), p(98, 0), STONE, p(98, 2), ANDESITE, MOSSY}, x, y, z, g, 401);
                set(x, y, z, b);
            }
            // slit windows and a belfry
            if (edge && !corner) {
                boolean mid = Math.abs(x - cx) == 0 || Math.abs(z - cz) == 0;
                if (mid) for (int y : new int[]{g + 8, g + 9, g + 15, g + 16}) set(x, y, z, p(PANE, 0));
                if (Math.abs(x - cx) <= 1 && Math.abs(z - cz) <= 1 || mid) for (int y = g + 24; y <= g + 27; y++) set(x, y, z, Math.abs(x - cx) + Math.abs(z - cz) == 3 && y > g + 24 ? AIR : (mid && y > g + 24 ? AIR : get(x, y, z)));
            }
        }
        // ledges
        for (int y : new int[]{g + 12, g + 22}) for (int x = cx - 4; x <= cx + 4; x++) for (int z = cz - 4; z <= cz + 4; z++)
            if (Math.abs(x - cx) == 4 || Math.abs(z - cz) == 4) set(x, y, z, p(SB_ST, Math.abs(x - cx) == 4 ? (x > cx ? 1 : 0) : (z > cz ? 3 : 2) | 4));
        // clock faces
        for (int f = 0; f < 4; f++) {
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                int x = f < 2 ? cx + (f == 0 ? 4 : -4) : cx + a, z = f < 2 ? cz + a : cz + (f == 2 ? 4 : -4);
                int y = g + 19 + b;
                set(x, y, z, a == 0 && b == 0 ? p(173, 0) : p(155, 0));
            }
            int x = f < 2 ? cx + (f == 0 ? 4 : -4) : cx, z = f < 2 ? cz : cz + (f == 2 ? 4 : -4);
            set(x, g + 21, z, p(155, 0)); set(x, g + 17, z, p(155, 0));
        }
        // bell and spire
        set(cx, g + 27, cz, p(41, 0)); set(cx, g + 28, cz, p(FENCE, 0));
        int top = g + h;
        for (int k = 0; k <= 4; k++) {
            int r = 4 - k;
            for (int x = cx - r; x <= cx + r; x++) for (int z = cz - r; z <= cz + r; z++) {
                if (Math.abs(x - cx) != r && Math.abs(z - cz) != r) { set(x, top + 1 + k, z, r > 0 ? p(5, DARK) : AIR); continue; }
                int d = Math.abs(x - cx) == r && Math.abs(z - cz) == r ? -1 : Math.abs(x - cx) == r ? (x > cx ? 1 : 0) : (z > cz ? 3 : 2);
                set(x, top + 1 + k, z, d < 0 ? p(WSLAB, DARK) : p(DARK_ST, d));
            }
        }
        for (int k = 5; k <= 9; k++) set(cx, top + 1 + k, cz, k == 9 ? p(41, 0) : p(DFENCE, 0));
        set(cx, top + 5, cz, p(5, DARK));
    }

    void bazaar() {
        int[] wool = {14, 4, 11, 5, 1, 10, 3, 13};
        int i = 0;
        for (int z = -24; z >= -44; z -= 7) for (int sd = -1; sd <= 1; sd += 2) {
            int x0 = sd < 0 ? -11 : 5;
            stall(x0, z - 4, sd > 0 ? 3 : 1, wool[i++ % wool.length], i);
        }
        npc("bazaar", 4, -30, 0, -30);
    }

    /** Market stall 6 x 5 with a striped awning, open towards the street. */
    void stall(int x0, int z0, int side, int wool, int seed) {
        Random r = new Random(seed);
        int y = top(x0 + 3, z0 + 2) + 1;
        for (int x = x0; x < x0 + 6; x++) for (int z = z0; z < z0 + 5; z++) {
            for (int yy = top(x, z) + 1; yy < y; yy++) set(x, yy, z, p(5, SPRUCE));
            for (int yy = y; yy <= y + 4; yy++) set(x, yy, z, AIR);
            boolean front = side == 1 ? x == x0 + 5 : x == x0;
            int stripe = ((side == 1 ? x0 + 5 - x : x - x0) % 2 == 0) ? wool : 0;
            set(x, y + 4, z, p(35, stripe));
            if (front) set(x, y + 3, z, p(35, wool));
            if (front && (z == z0 || z == z0 + 4)) for (int k = 0; k < 3; k++) set(x, y + k, z, p(SFENCE, 0));
            boolean counter = side == 1 ? x == x0 + 4 : x == x0 + 1;
            if (counter && z > z0 && z < z0 + 4) { set(x, y, z, p(WSLAB, SPRUCE | 8)); if (r.nextInt(3) == 0) set(x, y + 1, z, r.nextBoolean() ? p(86, 0) : p(103, 0)); }
            boolean back = side == 1 ? x == x0 : x == x0 + 5;
            if (back) { set(x, y, z, r.nextBoolean() ? p(54, side == 1 ? 5 : 4) : p(170, 0)); if (r.nextInt(3) == 0) set(x, y + 1, z, p(170, 0)); }
            if (back && (z == z0 || z == z0 + 4)) for (int k = 0; k < 4; k++) set(x, y + k, z, p(SFENCE, 0));
        }
    }

    /** One pad per zone outside the Village (World2.ZONES order). */
    static final int PADS = 14;

    void warpHall(int zc) {
        int y = PLAZA_Y + 1;
        int x0 = -24, x1 = 24, z0 = zc - 10, z1 = zc + 10;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int g = top(x, z);
            for (int yy = Math.min(g, y) - 2; yy < y; yy++) set(x, yy, z, pickV(FOUNDATION, x, yy, z, g, 500));
            boolean rim = x == x0 || x == x1 || z == z0 || z == z1;
            set(x, y, z, rim ? p(98, 0) : (Math.abs(x) <= 2 ? pick(PAVING, x, 0, z, 2, 501) : ((x + z) % 2 == 0 ? p(1, 6) : p(98, 0))));
            for (int yy = y + 1; yy <= Math.max(g, y) + 8; yy++) set(x, yy, z, AIR);
        }
        // steps down on the south side
        for (int x = -3; x <= 3; x++) { int g = top(x, z1 + 1); if (g < y) set(x, y, z1 + 1, p(SB_ST, 3)); }
        // columns and a slab roof with a skylight strip
        for (int x = x0; x <= x1; x += 6) for (int z : new int[]{z0, z1}) {
            for (int k = 1; k <= 6; k++) set(x, y + k, z, k == 1 || k == 6 ? p(98, 3) : p(155, 2));
        }
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
            boolean edge = x == x0 - 1 || x == x1 + 1 || z == z0 - 1 || z == z1 + 1;
            set(x, y + 7, z, edge ? p(SB_ST, x == x0 - 1 ? 0 : x == x1 + 1 ? 1 : z == z0 - 1 ? 2 : 3) : Math.abs(x) <= 2 ? p(20, 0) : p(SLAB, 5 | 8));
            if (!edge && (x - x0) % 6 == 3 && (z - z0) % 6 == 3) set(x, y + 7, z, p(GLOW, 0));
        }
        // pads in two rows either side of the aisle
        int i = 0;
        int[] xs = {-20, -15, -10, -5, 5, 10, 15, 20};
        for (int row = 0; row < 2; row++) for (int xi : xs) {
            if (i >= PADS) break;
            int pz = row == 0 ? zc - 4 : zc + 4;
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) set(xi + a, y, pz + b, p(35, (i * 5 + 3) % 16));
            set(xi, y, pz, p(133, 0));
            set(xi, y + 1, pz, p(147, 0));
            anchor("pad" + i, xi, y + 1, pz, 0);
            i++;
        }
        anchor("warphall", 0.5, y + 4, zc + 0.5, 0);
    }

    void forgeYard(House h) {
        int y = h.floorY, z = h.z1 + 2;
        int x = h.x1 - 3;
        set(x, y + 1, z, p(145, 0));
        set(x + 2, y + 1, z - 1, p(61, 3)); set(x + 2, y + 2, z - 1, p(61, 3));
        for (int a = 0; a < 2; a++) { set(h.x0 + 2 + a, y, z, LAVA); set(h.x0 + 2 + a, y + 1, z, AIR); }
        set(h.x0 + 1, y, z, p(98, 0)); set(h.x0 + 4, y, z, p(98, 0));
        set(h.x0 + 2, y, z + 1, p(98, 0)); set(h.x0 + 3, y, z + 1, p(98, 0));
        set(h.x0 + 5, y + 1, z, p(118, 3));
    }

    void catacombsGate(int x, int z) {
        int g = top(x, z);
        for (int dz = -5; dz <= 5; dz++) for (int dx = -1; dx <= 1; dx++) {
            int yy = top(x + dx, z + dz);
            for (int y = yy - 1; y <= g; y++) set(x + dx, y, z + dz, pickV(FOUNDATION, x + dx, y, z + dz, g, 600));
            boolean pillar = Math.abs(dz) >= 3;
            for (int k = 1; k <= 9; k++) {
                int b = AIR;
                if (pillar) b = pickV(new int[]{p(98, 0), p(98, 1), p(98, 2), MOSSY}, x + dx, g + k, z + dz, g, 601);
                if (!pillar && k >= 7) b = k == 7 && Math.abs(dz) == 2 ? p(SB_ST, (dz > 0 ? 2 : 3) | 4) : p(98, 0);
                if (!pillar && k < 7 && dx == 0) b = p(101, 0);
                set(x + dx, g + k, z + dz, b);
            }
        }
        for (int dz : new int[]{-4, 4}) { set(x - 2, g + 1, z + dz, p(98, 3)); set(x - 2, g + 2, z + dz, NETHERRACK); set(x - 2, g + 3, z + dz, p(51, 0)); }
        set(x - 2, g + 8, z, p(144, 1));
        anchor("holo:catacombs", x - 1.5, g + 9.5, z + 0.5, 0);
    }

    void petPen(int x0, int z0) {
        int y;
        for (int x = x0; x <= x0 + 12; x++) for (int z = z0; z <= z0 + 9; z++) {
            boolean edge = x == x0 || x == x0 + 12 || z == z0 || z == z0 + 9;
            y = top(x, z);
            if (edge) set(x, y + 1, z, (x == x0 + 6 && z == z0 + 9) ? p(107, 0) : p(FENCE, 0));
        }
        set(x0 + 3, top(x0 + 3, z0 + 3) + 1, z0 + 3, p(170, 0));
        set(x0 + 9, top(x0 + 9, z0 + 5) + 1, z0 + 5, p(118, 3));
    }

    void fairyGarden(int x, int z) {
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            double d = Math.hypot(dx, dz);
            if (d > 4.2) continue;
            int y = top(x + dx, z + dz);
            set(x + dx, y, z + dz, d < 1.5 ? p(1, 6) : GRASS);
            if (d >= 1.5 && hash(dx, dz, 7) < 0.7) set(x + dx, y + 1, z + dz, p(38, new int[]{1, 2, 3, 8, 7}[(int) (hash(dx, dz, 8) * 5)]));
        }
        npc("fairy", x, z, x + 10, z + 10);
    }

    void fisherman() {
        // a hut on the bank and a jetty out into the river
        int hx = -90, hz = 14;
        Style s = cabin();
        House hut = house(hx - 4, hz - 3, 7, 6, 1, 3, s, 30);
        npcAt("fisherman", hut, 0);
        int y = SEA + 1;
        for (int x = hx - 18; x <= hx - 5; x++) for (int z = hz + 4; z <= hz + 6; z++) {
            if (top(x, z) > y) continue;
            set(x, y, z, p(5, SPRUCE));
            if ((x % 4 == 0) && (z == hz + 4 || z == hz + 6)) { for (int k = 1; k < 8 && !solid(x, y - k, z); k++) set(x, y - k, z, log(SPRUCE, 0)); set(x, y + 1, z, p(SFENCE, 0)); }
        }
        anchor("fishing", hx - 16, y + 1, hz + 5, 90);
    }

    // ================================================================= roads between zones

    void roads() {
        path(wander(new double[][]{{80, 1}, {130, 8}, {200, 16}}, 6, 701), 3.5, TRAIL, 701);                 // farm
        path(wander(new double[][]{{-86, 3}, {-150, 6}, {-212, 16}}, 6, 702), 3.5, TRAIL, 702);               // forest
        path(wander(new double[][]{{-50, -2}, {-92, -64}, {-150, -140}, {-200, -200}}, 7, 703), 3, TRAIL, 703); // howling woods
        path(wander(new double[][]{{-1, 66}, {-50, 100}, {-120, 150}, {-168, 196}}, 7, 704), 3, TRAIL, 704);   // spider's den
        path(wander(new double[][]{{2, 50}, {60, 90}, {130, 150}, {180, 196}}, 7, 705), 3, TRAIL, 705);       // graveyard
        path(wander(new double[][]{{62, 0}, {110, -70}, {160, -140}, {190, -180}}, 7, 706), 3, TRAIL, 706);   // blazing fortress
        path(new double[][]{{-9, -125}, {-9, -140}, {-9, -162}, {-4, -172}}, 4, GRAVEL_ROAD, 707);            // down into the quarry
    }

    // ================================================================= zones

    final java.util.List<int[]> reserved = new java.util.ArrayList<>();
    void reserve(int x, int z, int r) { reserved.add(new int[]{x, z, r}); }

    /** Where a warp lands and the pad back to the Village. */
    void arrival(String zone, int x, int z, int faceX, int faceZ) {
        // a small level landing: a ring of worn stone around the spot
        int ly = 0, n = 0;
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) { ly += top(x + dx, z + dz); n++; }
        ly = Math.round((float) ly / n);
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) {
            double d = Math.hypot(dx, dz);
            if (d > 6.2) continue;
            int xx = x + dx, zz = z + dz, g = top(xx, zz);
            int yy = d < 4.5 ? ly : (int) Math.round(ly + (g - ly) * (d - 4.5) / 1.7);
            int fillB = zone.equals("Blazing Fortress") ? NETHERRACK : DIRT;
            for (int k = Math.min(g, yy) - 1; k < yy; k++) set(xx, k, zz, fillB);
            if (d < 4.5) set(xx, yy, zz, d > 3.4 ? pick(PAVING, xx, 0, zz, 2, 190) : (hash(xx, zz, 191) < 0.5 ? PATH : COARSE));
            else if (yy != g) set(xx, yy, zz, get(xx, g, zz));
            for (int k = yy + 1; k <= Math.max(g, yy) + 3; k++) if (!isLog(get(xx, k, zz))) set(xx, k, zz, AIR);
        }
        int y = top(x, z);
        anchor("warp:" + zone, x + 0.5, y + 1, z + 0.5, Math.toDegrees(Math.atan2(-(faceX - x), faceZ - z)));
        int bx = x + 3, bz = z;
        int by = top(bx, bz);
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) { set(bx + a, by, bz + b, (a == 0 && b == 0) ? p(98, 3) : p(98, 0)); for (int k = 1; k <= 3; k++) set(bx + a, by + k, bz + b, AIR); }
        set(bx, by + 1, bz, p(147, 0));
        anchor("back:" + zone, bx + 0.5, by + 1, bz + 0.5, 0);
    }
    void arrivalUnder(String zone, int x, int y, int z) {
        anchor("warp:" + zone, x + 0.5, y + 1, z + 0.5, 0);
        set(x + 2, y, z, p(98, 3)); set(x + 2, y + 1, z, p(147, 0));
        anchor("back:" + zone, x + 2.5, y + 1, z + 0.5, 0);
    }
    void sp(String name, int x, int z) { anchor("sp:" + name, x + 0.5, top(x, z) + 1, z + 0.5, 0); }
    void spAt(String name, int x, int y, int z) { anchor("sp:" + name, x + 0.5, y, z + 0.5, 0); }

    /** Levels a rectangle to one height (cut and fill), returns the level. */
    int level(int x0, int z0, int x1, int z1, int y, int topBlock, int fillBlock) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int g = top(x, z);
            for (int yy = Math.min(g, y) - 1; yy < y; yy++) set(x, yy, z, fillBlock);
            if (topBlock >= 0) set(x, y, z, topBlock);
            for (int yy = y + 1; yy <= Math.max(g, y) + 2; yy++) set(x, yy, z, AIR);
        }
        return y;
    }
    int avg(int x0, int z0, int x1, int z1) { int s = 0, n = 0; for (int x = x0; x <= x1; x += 2) for (int z = z0; z <= z1; z += 2) { s += top(x, z); n++; } return Math.round((float) s / n); }

    // ---------------------------------------------------------------- farm

    void farm() {
        reserve(FX, FZ, 70);
        int[] crops = {59, 141, 142};
        for (int c = 0; c < 3; c++) {
            int x0 = 196 + c * 22, z0 = -44, x1 = x0 + 18, z1 = z0 + 15;
            int y = avg(x0, z0, x1, z1);
            for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
                int g = top(x, z);
                for (int yy = Math.min(g, y) - 2; yy < y; yy++) set(x, yy, z, DIRT);
                for (int yy = y + 1; yy <= Math.max(g, y) + 2; yy++) set(x, yy, z, AIR);
                boolean edge = x == x0 - 1 || x == x1 + 1 || z == z0 - 1 || z == z1 + 1;
                if (edge) { set(x, y, z, (x == x0 - 1 || x == x1 + 1) ? log(OAK, 8) : log(OAK, 4)); continue; }
                if ((z - z0) % 5 == 2) { set(x, y, z, WATER); continue; }
                set(x, y, z, p(60, 7));
                set(x, y + 1, z, p(crops[c], 7));
            }
            for (int x = x0 - 2; x <= x1 + 2; x += 4) lampless(x, z0 - 3);
        }
        // pumpkins, melons, cactus, mushrooms
        int py = avg(196, -22, 214, -12);
        for (int x = 196; x <= 214; x++) for (int z = -22; z <= -12; z++) { level(x, z, x, z, py, (x % 3 == 0) ? p(60, 7) : COARSE, DIRT); if (x % 3 != 0 && hash(x, z, 31) < 0.45) set(x, py + 1, z, p(86, (int) (hash(x, z, 32) * 4))); }
        int my = avg(220, -22, 238, -12);
        for (int x = 220; x <= 238; x++) for (int z = -22; z <= -12; z++) { level(x, z, x, z, my, (x % 3 == 0) ? p(60, 7) : DIRT, DIRT); if (x % 3 != 0 && hash(x, z, 33) < 0.45) set(x, my + 1, z, p(103, 0)); }
        int cy = avg(244, -22, 258, -12);
        for (int x = 244; x <= 258; x++) for (int z = -22; z <= -12; z++) { level(x, z, x, z, cy, x % 2 == 0 && z % 2 == 0 ? SAND : (hash(x, z, 34) < 0.3 ? p(12, 1) : SAND), SAND); if (x % 3 == 1 && z % 3 == 1) for (int k = 1; k <= 1 + (int) (hash(x, z, 35) * 3); k++) set(x, cy + k, z, p(81, 0)); else if (hash(x, z, 36) < 0.06) set(x, cy + 1, z, p(32, 0)); }
        // the canal with reeds, fed from the pond
        int cz = 4;
        for (int x = 194; x <= 284; x++) {
            int y = Math.min(top(x, cz), top(x, cz + 2)) - 1;
            y = Math.min(y, 68);
            for (int z = cz - 1; z <= cz + 3; z++) {
                boolean bank = z == cz - 1 || z == cz + 3;
                int g = top(x, z);
                if (bank) { set(x, y, z, SAND); for (int yy = y + 1; yy <= g + 1; yy++) set(x, yy, z, AIR); if (x % 7 != 0) for (int k = 1; k <= 3; k++) set(x, y + k, z, p(83, 0)); }
                else { set(x, y - 1, z, SAND); set(x, y, z, WATER); for (int yy = y + 1; yy <= g + 1; yy++) set(x, yy, z, AIR); }
            }
        }
        // barn, silo, farmhouse, windmill
        barn(242, 26, 21, 15);
        silo(268, 30);
        House fh = house(206, 22, 13, 9, 2, 0, oakHouse(), 70);
        npcAt("farmer", fh, 0);
        windmill(284, 46);
        // pens with the farm animals
        int[] pen = {196, 52, 236, 76};
        for (int x = pen[0]; x <= pen[2]; x++) for (int z = pen[1]; z <= pen[3]; z++) {
            boolean edge = x == pen[0] || x == pen[2] || z == pen[1] || z == pen[3];
            boolean split = x == 216 && z > pen[1] && z < pen[3];
            if (edge || split) { int y = top(x, z); set(x, y + 1, z, (z == pen[1] && (x == 206 || x == 226)) ? p(107, 0) : p(FENCE, 0)); }
        }
        set(206, top(206, 64) + 1, 64, p(118, 3)); set(226, top(226, 64) + 1, 64, p(118, 3));
        for (int[] hb : new int[][]{{200, 70}, {201, 70}, {232, 56}, {233, 57}}) set(hb[0], top(hb[0], hb[1]) + 1, hb[1], p(170, 0));
        sp("farm:chicken", 203, 58); sp("farm:cow", 210, 70); sp("farm:pig", 222, 58); sp("farm:sheep", 230, 70); sp("farm:rabbit", 226, 64);
        // orchard and haystacks
        Random r = new Random(77);
        for (int x = 232; x <= 280; x += 7) for (int z = 86; z <= 110; z += 7) if (dist(x, z, 300, 80) > 28) oak(x + r.nextInt(3), z + r.nextInt(3), 0.4, 800 + x + z);
        for (int i = 0; i < 6; i++) { int x = 260 + r.nextInt(30), z = -8 + r.nextInt(14); int y = top(x, z); set(x, y + 1, z, p(170, 0)); set(x + 1, y + 1, z, p(170, 0)); set(x, y + 2, z, p(170, 0)); }
        scarecrow(230, -50); scarecrow(208, -50);
        // mushroom patch in the shade at the farm's south-east corner
        int mx = 266, mz = 62, myy = avg(mx - 6, mz - 6, mx + 6, mz + 6);
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
            double d = Math.hypot(dx, dz) + (noise((mx + dx) / 3.0, (mz + dz) / 3.0, 79) - 0.5) * 2;
            if (d > 7) continue;
            int x = mx + dx, z = mz + dz;
            level(x, z, x, z, myy, hash(x, z, 80) < 0.55 ? p(110, 0) : PODZOL, DIRT);
            if (d < 6.2 && (dx + dz) % 2 == 0) set(x, myy + 1, z, hash(x, z, 81) < 0.5 ? p(40, 0) : p(39, 0));
        }
        for (int[] t : new int[][]{{mx - 8, mz - 6}, {mx + 7, mz + 5}, {mx + 6, mz - 8}}) darkOak(t[0], t[1], 0.6, 790 + t[0]);
        reserve(mx, mz, 9);
        arrival("Farm", 196, 14, 240, 20);
    }

    void lampless(int x, int z) { int y = top(x, z); set(x, y + 1, z, p(FENCE, 0)); set(x, y + 2, z, p(91, 0)); }

    void scarecrow(int x, int z) {
        int y = top(x, z);
        set(x, y + 1, z, p(FENCE, 0)); set(x, y + 2, z, p(FENCE, 0)); set(x, y + 3, z, p(170, 0)); set(x, y + 4, z, p(86, 2));
        set(x - 1, y + 3, z, p(FENCE, 0)); set(x + 1, y + 3, z, p(FENCE, 0));
    }

    void barn(int x0, int z0, int wx, int wz) {
        int x1 = x0 + wx - 1, z1 = z0 + wz - 1;
        int fy = avg(x0, z0, x1, z1) + 1;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int g = top(x, z);
            for (int y = Math.min(g, fy) - 2; y <= fy; y++) set(x, y, z, y == fy ? p(5, SPRUCE) : pickV(FOUNDATION, x, y, z, g, 81));
            boolean edge = x == x0 || x == x1 || z == z0 || z == z1, corner = (x == x0 || x == x1) && (z == z0 || z == z1);
            for (int y = fy + 1; y <= fy + 6; y++) {
                if (!edge) { set(x, y, z, AIR); continue; }
                set(x, y, z, corner || y == fy + 6 ? p(5, BIRCH) : (y == fy + 1 ? pickV(FOUNDATION, x, y, z, fy, 82) : p(159, 14)));
            }
            for (int y = fy + 7; y <= fy + 16; y++) set(x, y, z, AIR);
        }
        // big doors on the west end, a hayloft door above
        int mz = (z0 + z1) / 2;
        for (int z = mz - 2; z <= mz + 2; z++) for (int y = fy + 1; y <= fy + 4; y++) set(x0, y, z, Math.abs(z - mz) == 2 ? p(5, BIRCH) : AIR);
        for (int z = mz - 1; z <= mz + 1; z++) set(x0, fy + 8, z, AIR);
        set(x0 - 1, fy + 10, mz, p(FENCE, 0));
        // gambrel roof: steep lower part, shallow upper part
        int[] ins = {0, 1, 1, 2, 2, 3, 4, 5, 6, 7};
        int wt = fy + 6;
        for (int k = 0; k < ins.length; k++) {
            int a = z0 - 1 + ins[k], b = z1 + 1 - ins[k], y = wt + k;
            if (a > b) break;
            boolean steepBelow = k + 1 < ins.length && ins[k + 1] == ins[k];
            for (int x = x0 - 1; x <= x1 + 1; x++) {
                if (a == b) { set(x, y, a, p(WSLAB, DARK)); continue; }
                set(x, y, a, steepBelow ? p(5, DARK) : p(DARK_ST, 2));
                set(x, y, b, steepBelow ? p(5, DARK) : p(DARK_ST, 3));
                if (x == x0 || x == x1) for (int m = a + 1; m < b; m++) set(x, y, m, p(159, 14));
                else if (x > x0 && x < x1) for (int m = a + 1; m < b; m++) set(x, y, m, AIR);
            }
            if (a + 1 >= b) break;
        }
        for (int z = mz - 1; z <= mz + 1; z++) set(x0, fy + 8, z, AIR);
        set(x0 + 2, fy + 1, z0 + 2, p(170, 0)); set(x0 + 3, fy + 1, z0 + 2, p(170, 0)); set(x0 + 2, fy + 2, z0 + 2, p(170, 0));
        set((x0 + x1) / 2, fy + 6, mz, p(GLOW, 0));
    }

    void silo(int cx, int cz) {
        int g = top(cx, cz);
        for (int x = cx - 3; x <= cx + 3; x++) for (int z = cz - 3; z <= cz + 3; z++) {
            double d = Math.hypot(x - cx, z - cz);
            if (d > 3.3) continue;
            for (int y = top(x, z) - 1; y <= g + 15; y++) set(x, y, z, d > 2.3 ? (y % 4 == 0 ? p(98, 0) : p(45, 0)) : AIR);
            int dome = (int) Math.round(Math.sqrt(Math.max(0, 11 - d * d)));
            for (int y = g + 16; y <= g + 15 + dome; y++) set(x, y, z, p(42, 0));
        }
    }

    void windmill(int cx, int cz) {
        int g = top(cx, cz);
        for (int x = cx - 4; x <= cx + 4; x++) for (int z = cz - 4; z <= cz + 4; z++) {
            double d = Math.hypot(x - cx, z - cz);
            for (int y = top(x, z) - 1; y <= g + 18; y++) {
                double r = 4.3 - (y - g) * 0.07;
                if (d > r) continue;
                boolean shell = d > r - 1.1;
                set(x, y, z, !shell ? AIR : y < g + 8 ? pickV(STONE_WALL, x, y, z, g, 91) : (y % 5 == 0 ? log(SPRUCE, 0) : p(5, BIRCH)));
            }
            for (int y = g + 19; y <= g + 23; y++) { double r = 3.6 - (y - g - 19) * 0.8; if (d <= r) set(x, y, z, p(5, DARK)); }
        }
        set(cx, g + 1, cz + 4, p(64, 1)); set(cx, g + 2, cz + 4, p(64, 8));
        // sails on the south face
        int hy = g + 16, hz = cz + 5;
        set(cx, hy, hz, log(SPRUCE, 8));
        for (int a = 0; a < 4; a++) {
            double ang = a * Math.PI / 2 + 0.3;
            for (int k = 1; k <= 11; k++) {
                int sx = cx + (int) Math.round(Math.cos(ang) * k), sy = hy + (int) Math.round(Math.sin(ang) * k);
                set(sx, sy, hz, p(SFENCE, 0));
                if (k > 3) { int ox = (int) Math.round(Math.cos(ang + Math.PI / 2) * 1.4), oy = (int) Math.round(Math.sin(ang + Math.PI / 2) * 1.4); set(sx + ox, sy + oy, hz, p(35, 0)); set(sx + ox / 2, sy + oy / 2, hz, p(35, 0)); }
            }
        }
    }

    // ---------------------------------------------------------------- forest lumber camp

    void forestCamp() {
        int cx = -236, cz = 14;
        reserve(cx, cz, 22);
        Style s = cabin();
        House hut = house(cx - 6, cz - 12, 11, 8, 1, 2, s, 90);
        npcAt("lumberjack", hut, 0);
        Random r = new Random(91);
        // log piles
        for (int p0 = 0; p0 < 3; p0++) {
            int x0 = cx + 4 + p0 * 5, z0 = cz + 4;
            int y = top(x0, z0) + 1;
            for (int layer = 0; layer < 3; layer++) for (int i = 0; i < 3 - layer; i++) for (int z = z0; z < z0 + 4; z++) set(x0 + i + layer, y + layer, z, log(p0 == 1 ? BIRCH : OAK, 8));
        }
        // stumps and a sawpit shelter
        for (int i = 0; i < 8; i++) { int x = cx - 14 + r.nextInt(28), z = cz - 2 + r.nextInt(18); if (roomFor(x, z, 0)) set(x, top(x, z) + 1, z, log(r.nextBoolean() ? OAK : BIRCH, 0)); }
        int sx = cx - 12, sz = cz + 6, sy = top(sx, sz);
        for (int[] c : new int[][]{{0, 0}, {6, 0}, {0, 5}, {6, 5}}) for (int k = 1; k <= 4; k++) set(sx + c[0], sy + k, sz + c[1], log(SPRUCE, 0));
        for (int x = sx - 1; x <= sx + 7; x++) for (int z = sz - 1; z <= sz + 6; z++) set(x, sy + 5, z, p(WSLAB, SPRUCE));
        for (int x = sx + 1; x <= sx + 5; x++) set(x, sy + 1, sz + 2, log(OAK, 4));
        set(sx + 3, sy + 2, sz + 2, p(SLAB, 0));
        // campfire ring
        int fx = cx + 2, fz = cz - 2, fy = top(fx, fz);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}}) set(fx + d[0], fy + 1, fz + d[1], p(SLAB, 3));
        set(fx, fy, fz, NETHERRACK); set(fx, fy + 1, fz, p(51, 0));
        arrival("Forest", cx + 12, cz + 2, cx, cz);
    }

    // ---------------------------------------------------------------- mines

    void mines() {
        int qx = QX, qz = QZ;
        // retaining walls along the ramp
        for (int z = qz + 10; z <= qz + 50; z++) for (int x : new int[]{-13, -5}) {
            int y = top(x, z);
            int ry = top(-9, z);
            if (y > ry + 1) continue;
            set(x, ry + 1, z, p(WALL, 0));
            if (z % 8 == 0) { set(x, ry + 2, z, p(WALL, 0)); set(x, ry + 3, z, p(FENCE, 0)); lantern(x, ry + 4, z); }
        }
        // the miner's hut on the rim, east of the ramp
        House hut = house(4, -128, 11, 8, 1, 3, cabin(), 110);
        npcAt("miner", hut, 0);
        // ladders up the benches, lights, crates
        Random r = new Random(111);
        for (int a = 0; a < 360; a += 40) {
            double rad = Math.toRadians(a + 15);
            for (double d = 16; d < QR; d += 0.5) {
                int x = qx + (int) Math.round(Math.cos(rad) * d), z = qz + (int) Math.round(Math.sin(rad) * d);
                int y = top(x, z);
                int xn = qx + (int) Math.round(Math.cos(rad) * (d - 1)), zn = qz + (int) Math.round(Math.sin(rad) * (d - 1));
                if (y - top(xn, zn) >= 2 && free(xn, top(xn, zn) + 1, zn)) {
                    int ld = Math.abs(Math.cos(rad)) > Math.abs(Math.sin(rad)) ? (Math.cos(rad) > 0 ? 4 : 5) : (Math.sin(rad) > 0 ? 2 : 3);
                    for (int yy = top(xn, zn) + 1; yy <= y; yy++) set(xn, yy, zn, p(LADDER, ld));
                }
            }
        }
        for (int a = 0; a < 360; a += 30) {
            double rad = Math.toRadians(a);
            int x = qx + (int) Math.round(Math.cos(rad) * 18), z = qz + (int) Math.round(Math.sin(rad) * 18);
            if (Math.abs(x + 9) <= 4 && z > qz) continue;
            int y = top(x, z);
            set(x, y + 1, z, p(FENCE, 0)); set(x, y + 2, z, p(FENCE, 0)); lantern(x, y + 3, z);
        }
        // rails across the floor into the tunnel
        for (int z = qz + 8; z >= qz - 14; z--) { int y = top(-1, z); if (free(-1, y + 1, z) || (get(-1, y + 1, z) >> 4) == 0) set(-1, y + 1, z, p(66, 0)); }
        for (int i = 0; i < 6; i++) crates(-14 + r.nextInt(5), qz - 4 + r.nextInt(8), r);
        // a wooden crane on the rim
        int kx = 30, kz = qz + 30, ky = top(kx, kz);
        for (int k = 1; k <= 12; k++) set(kx, ky + k, kz, log(SPRUCE, 0));
        for (int k = 1; k <= 10; k++) set(kx - k, ky + 12 - k / 3, kz - k, p(SFENCE, 0));
        for (int k = 1; k <= 8; k++) set(kx - 10, ky + 8 - k, kz - 10, p(SFENCE, 0));
        // tunnel mouth into the mountain
        int tz = qz - 12;
        int ty = GY;
        for (int s = -3; s <= 3; s++) for (int k = 0; k <= 5; k++) {
            boolean post = Math.abs(s) == 3, beam = k == 5;
            if (post || beam) set(qx + s, ty + k, tz, post ? log(SPRUCE, 0) : log(SPRUCE, 4));
        }
        anchor("holo:goldmine", qx + 0.5, ty + 7, tz + 0.5, 0);
        // supports and lights along the tunnel
        for (int z = tz - 6; z >= MZ + 18; z -= 6) {
            double t = clamp((qz - 16 - z) / 60.0);
            int cx = (int) Math.round(qx + (MX - qx) * t);
            for (int k = 1; k <= 3; k++) { set(cx - 2, GY + k, z, p(SFENCE, 0)); set(cx + 2, GY + k, z, p(SFENCE, 0)); }
            fill(cx - 2, GY + 4, z, cx + 2, GY + 4, z, log(SPRUCE, 4));
            set(cx, GY + 4, z, p(GLOW, 0));
        }
        arrival("Coal Mine", -9, qz + 8, 0, qz - 20);
        // gold cave: timber props, rails and light
        for (int a = 0; a < 360; a += 45) {
            double rad = Math.toRadians(a);
            int x = MX + (int) Math.round(Math.cos(rad) * 20), z = MZ + (int) Math.round(Math.sin(rad) * 20);
            int top = GY + 1;
            while (top < GY + 16 && !solid(x, top, z)) top++;
            for (int y = GY + 1; y < top; y++) set(x, y, z, log(SPRUCE, 0));
            set(x, top - 1, z, p(GLOW, 0));
        }
        light(MX, MZ, 30, GY, 14);
        for (int f : DEEP) light(MX, MZ, 22, f, 8);
        int sx = SHAFT_X, sz = SHAFT_Z;
        for (int y = DEEP[DEEP.length - 1] + 1; y <= GY + 3; y++) {
            if (!solid(sx, y, sz - 2)) set(sx, y, sz - 2, p(98, 0));
            set(sx, y, sz - 1, p(LADDER, 3));
        }
        for (int f : DEEP) set(sx, f + 6, sz - 2, p(GLOW, 0));
        anchor("npc:goldforger", MX - 6 + 0.5, GY + 1, MZ + 10 + 0.5, 180);
        anchor("npc:deepwalker", MX - 10 + 0.5, DEEP[0] + 1, MZ + 0.5, 90);
        arrivalUnder("Gold Mine", MX - 8, GY, MZ + 25);
        String[] deep = {"Lapis Quarry", "Redstone Pit", "Emerald Cave", "Diamond Reserve", "Obsidian Sanctuary"};
        for (int i = 0; i < 5; i++) { arrivalUnder("Deep Caverns: " + deep[i], sx - 3, DEEP[i], sz); spAt("deep" + i, MX, DEEP[i] + 1, MZ); }
        sp("coal:creeper", 4, qz - 4);
    }

    void light(int cx, int cz, int r, int floor, int maxUp) {
        for (int dx = -r; dx <= r; dx += 7) for (int dz = -r; dz <= r; dz += 7) {
            if (dx * dx + dz * dz > r * r) continue;
            int x = cx + dx, z = cz + dz;
            if (solid(x, floor + 1, z)) continue;
            for (int y = floor + 2; y <= floor + maxUp; y++) if (solid(x, y, z)) { set(x, y, z, p(GLOW, 0)); break; }
        }
    }

    // ---------------------------------------------------------------- graveyard

    void graveyard() {
        int cx = GX, cz = GZ;
        Random r = new Random(120);
        // chapel on the rise
        Style ch = stoneHall(); ch.low = new int[]{p(98, 0), p(98, 1), p(98, 2), MOSSY, COBBLE}; ch.roofSt = DARK_ST; ch.roofSt2 = COBBLE_ST; ch.roofSlab = p(WSLAB, DARK); ch.roofFull = p(5, DARK);
        House chapel = house(184, 212, 19, 11, 1, 3, ch, 121);
        steeple(chapel.x0 + 2, (chapel.z0 + chapel.z1) / 2, chapel.floorY);
        // the mausoleum over the crypt, a ladder down
        int mx0 = 219, mz0 = 233, mx1 = 231, mz1 = 243;
        int my = avg(mx0, mz0, mx1, mz1) + 1;
        for (int x = mx0; x <= mx1; x++) for (int z = mz0; z <= mz1; z++) {
            int g = top(x, z);
            for (int y = Math.min(g, my) - 1; y <= my; y++) set(x, y, z, pickV(FOUNDATION, x, y, z, g, 122));
            boolean edge = x == mx0 || x == mx1 || z == mz0 || z == mz1;
            boolean col = edge && (x - mx0) % 3 == 0 && (z - mz0) % 3 == 0 || (x == mx0 || x == mx1) && (z == mz0 || z == mz1);
            for (int y = my + 1; y <= my + 6; y++) set(x, y, z, edge && (col || y == my + 6 || y <= my + 1) ? (col && y < my + 6 ? p(98, 3) : pickV(new int[]{p(98, 0), p(98, 1), p(98, 2), MOSSY}, x, y, z, my, 123)) : (edge ? p(101, 0) : AIR));
            set(x, my + 7, z, p(SLAB, 5));
        }
        for (int x = mx0 + 1; x < mx1; x++) for (int z = mz0 + 1; z < mz1; z++) if (Math.abs(x - 225) + Math.abs(z - 238) > 2) set(x, my + 7, z, p(98, 0));
        set(225, my + 8, 238, p(98, 3)); set(225, my + 9, 238, p(91, 0));
        for (int z = 236; z <= 240; z++) set(mx0, my + 1, z, AIR); for (int z = 236; z <= 240; z++) set(mx0, my + 2, z, AIR);
        for (int y = CRY - 1; y <= my; y++) { set(225, y, 238, p(LADDER, 3)); set(225, y, 237, p(98, 0)); }
        set(225, my + 1, 238, AIR);
        for (int x = CRX1 + 2; x <= CRX2 - 2; x += 5) for (int z = CRZ1 + 2; z <= CRZ2 - 2; z += 5) set(x, CRY + 4, z, p(GLOW, 0));
        for (int k = 0; k < 20; k++) set(CRX1 + r.nextInt(CRX2 - CRX1), CRY - 1 + 1 + r.nextInt(5), CRZ1 + r.nextInt(CRZ2 - CRZ1), p(30, 0));
        for (int x = CRX1 + 3; x <= CRX2 - 3; x += 4) for (int z : new int[]{CRZ1 + 2, CRZ2 - 2}) { set(x, CRY - 1 + 1, z, p(98, 0)); set(x, CRY + 1, z, p(SLAB, 5)); }
        spAt("grave:ghoul", 225, CRY - 1, 241);
        // graves in rows, the fence around, lanterns
        for (int z = cz - 40; z <= cz + 40; z += 5) for (int x = cx - 44; x <= cx + 44; x += 4) {
            int gx = x + r.nextInt(2), gz = z + r.nextInt(2);
            if (dist(gx, gz, cx, cz) > 50 || gx >= 182 && gx <= 205 && gz >= 208 && gz <= 228 || gx >= mx0 - 3 && gx <= mx1 + 3 && gz >= mz0 - 3 && gz <= mz1 + 3) continue;
            if (r.nextInt(5) == 0 || !roomFor(gx, gz, 0)) continue;
            grave(gx, gz, r);
        }
        for (int a = 0; a < 360; a += 1) {
            if (a > 205 && a < 225) continue;
            double rad = Math.toRadians(a);
            int x = cx + (int) Math.round(Math.cos(rad) * 56), z = cz + (int) Math.round(Math.sin(rad) * 56);
            int y = top(x, z);
            boolean post = a % 8 == 0;
            set(x, y + 1, z, post ? p(98, 0) : p(101, 0));
            if (post) { set(x, y + 2, z, p(WALL, 1)); if (a % 24 == 0) set(x, y + 3, z, p(91, 0)); }
            else set(x, y + 2, z, p(101, 0));
        }
        House gk = house(176, 188, 9, 8, 1, 0, cabin(), 124);
        npcAt("gravekeeper", gk, 0);
        sp("grave:zombie", 205, 196); sp("grave:zombie2", 240, 210); sp("grave:villager", 196, 245); sp("grave:lord", 210, 232);
        arrival("Graveyard", 172, 180, GX, GZ);
    }

    void grave(int x, int z, Random r) {
        int y = top(x, z);
        switch (r.nextInt(4)) {
            case 0: set(x, y + 1, z, p(WALL, r.nextBoolean() ? 1 : 0)); set(x, y + 2, z, p(SLAB, 3)); break;
            case 1: set(x, y + 1, z, p(98, r.nextInt(3))); set(x, y + 2, z, p(SB_ST, 3)); break;
            case 2: set(x, y + 1, z, p(DFENCE, 0)); set(x, y + 2, z, p(DFENCE, 0)); set(x, y + 3, z, p(DFENCE, 0)); break;
            default: set(x, y + 1, z, p(1, 6)); set(x, y + 2, z, p(SLAB, 0));
        }
        set(x, y, z + 1, COARSE); set(x, y, z + 2, PODZOL);
        if (r.nextInt(6) == 0) set(x + 1, y + 1, z + 1, r.nextBoolean() ? p(32, 0) : p(38, 0));
    }

    void steeple(int cx, int cz, int fy) {
        for (int x = cx - 2; x <= cx + 2; x++) for (int z = cz - 2; z <= cz + 2; z++) {
            boolean edge = Math.abs(x - cx) == 2 || Math.abs(z - cz) == 2;
            for (int y = fy + 1; y <= fy + 18; y++) set(x, y, z, edge ? ((x == cx || z == cz) && y >= fy + 14 && y <= fy + 16 ? AIR : pickV(new int[]{p(98, 0), p(98, 2), MOSSY}, x, y, z, fy, 125)) : AIR);
        }
        for (int k = 0; k <= 8; k++) {
            int r = Math.max(0, 3 - k / 2);
            for (int x = cx - r; x <= cx + r; x++) for (int z = cz - r; z <= cz + r; z++) if (Math.abs(x - cx) == r || Math.abs(z - cz) == r) set(x, fy + 19 + k, z, r == 0 ? p(DFENCE, 0) : p(DARK_ST, Math.abs(x - cx) == r ? (x > cx ? 1 : 0) : (z > cz ? 3 : 2)));
        }
        set(cx, fy + 15, cz, p(41, 0));
    }

    // ---------------------------------------------------------------- spider's den

    void spiders() {
        Random r = new Random(130);
        for (int k = 0; k < 260; k++) {
            int x = SX + r.nextInt(150) - 75, z = SZ + r.nextInt(150) - 75;
            if (dist(x, z, SX, SZ) > 72) continue;
            int y = top(x, z);
            if (!free(x, y + 1, z)) continue;
            int roll = r.nextInt(10);
            if (roll < 5) { set(x, y + 1, z, p(30, 0)); if (r.nextBoolean()) set(x, y + 2, z, p(30, 0)); }
            else if (roll < 7) boulder(x, z, 1 + r.nextDouble() * 1.5, new int[]{MOSSY, COBBLE, STONE, ANDESITE}, true, 131 + k);
            else if (roll < 8 && r.nextInt(3) == 0) { set(x, y + 1, z, p(35, 0)); set(x, y + 2, z, p(30, 0)); }
            else if (r.nextInt(4) == 0) { set(x, y + 1, z, p(216, 4)); set(x + 1, y + 1, z, p(216, 0)); }
        }
        // webs in the lair, glow from below
        for (int k = 0; k < 60; k++) {
            int x = SX + r.nextInt(30) - 15, z = SZ + r.nextInt(30) - 15, y = 70 + r.nextInt(10);
            if (hollow(x, y, z) && !v.has(x, y, z)) set(x, y, z, p(30, 0));
        }
        set(SX, 67, SZ, p(GLOW, 0)); set(SX + 6, 69, SZ - 4, p(GLOW, 0)); set(SX - 5, 69, SZ + 6, p(GLOW, 0));
        spAt("spider:queen", SX, 68, SZ);
        // the arachnologist's camp at the road's end
        int tx = -166, tz = 206;
        tent(tx, tz, 0);
        npc("arachnologist", tx + 4, tz + 4, tx + 20, tz + 4);
        sp("spider:a", SX - 25, SZ + 5); sp("spider:b", SX + 20, SZ + 20); sp("spider:c", SX, SZ - 25); sp("spider:d", SX + 5, SZ + 25); sp("spider:e", SX + 30, SZ - 20);
        arrival("Spider's Den", -152, 198, SX, SZ);
    }

    void tent(int x, int z, int wool) {
        int y = avg(x - 2, z - 3, x + 2, z + 3) + 1;
        level(x - 3, z - 4, x + 3, z + 4, y - 1, COARSE, DIRT);
        for (int dz = -3; dz <= 3; dz++) for (int k = 0; k <= 2; k++) {
            set(x - 2 + k, y + k, z + dz, p(35, wool)); set(x + 2 - k, y + k, z + dz, p(35, wool));
        }
        for (int dz : new int[]{-4, 4}) for (int k = 0; k <= 3; k++) set(x, y + k, z + dz, p(SFENCE, 0));
        set(x + 3, y, z + 2, p(54, 4));
    }

    // ---------------------------------------------------------------- howling woods

    void woods() {
        int cx = WX, cz = WZ;
        reserve(cx, cz, 16);
        reserve(cx + 30, cz + 20, 10);
        // ranger tower
        int y = top(cx, cz);
        for (int k = -2; k <= 22; k++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
            if (corner) { if (k >= -2) set(cx + dx, y + k, cz + dz, log(SPRUCE, 0)); }
            else if ((Math.abs(dx) == 2 || Math.abs(dz) == 2) && k > 0 && k % 6 == 0) set(cx + dx, y + k, cz + dz, log(SPRUCE, Math.abs(dx) == 2 ? 8 : 4));
            else if ((Math.abs(dx) == 2 || Math.abs(dz) == 2) && k > 0 && (dx + dz + k) % 6 == 0) set(cx + dx, y + k, cz + dz, p(SFENCE, 0));
        }
        for (int k = 1; k <= 22; k++) set(cx, y + k, cz, p(LADDER, 3)); 
        for (int k = 1; k <= 22; k++) set(cx, y + k, cz - 1, log(SPRUCE, 0));
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            set(cx + dx, y + 23, cz + dz, (dx == 0 && dz == 0) ? p(96, 0) : p(5, SPRUCE));
            if (Math.abs(dx) == 3 || Math.abs(dz) == 3) set(cx + dx, y + 24, cz + dz, p(SFENCE, 0));
        }
        set(cx, y + 23, cz, AIR);
        for (int[] c : new int[][]{{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) for (int k = 24; k <= 26; k++) set(cx + c[0], y + k, cz + c[1], log(SPRUCE, 0));
        for (int k = 0; k <= 3; k++) { int r = 4 - k; for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) if (Math.abs(dx) == r || Math.abs(dz) == r) set(cx + dx, y + 27 + k, cz + dz, r == 0 ? p(WSLAB, SPRUCE) : p(SPRUCE_ST, Math.abs(dx) == r ? (dx > 0 ? 1 : 0) : (dz > 0 ? 3 : 2))); }
        lantern(cx, y + 25, cz);
        npc("ranger", cx + 4, cz + 1, cx + 20, cz + 1);
        // the wolves' den: a rocky outcrop with a dark mouth
        int wx = cx + 30, wz = cz + 20;
        for (int i = 0; i < 5; i++) boulder(wx + (i - 2) * 3, wz + (i % 2) * 3, 3.2, new int[]{STONE, ANDESITE, COBBLE, MOSSY}, true, 140 + i);
        for (int k = 0; k < 6; k++) for (int s = -1; s <= 1; s++) for (int yy = 1; yy <= 3; yy++) set(wx + s, top(wx + s, wz - 6) + 0 + yy - 3 + 3, wz - 6 + k, AIR);
        for (int[] b : new int[][]{{1, 0}, {-2, 2}, {2, 3}}) set(wx + b[0], top(wx + b[0], wz + b[1]) + 1, wz + b[1], p(216, 0));
        int fx = cx + 8, fz = cz - 8, fy = top(fx, fz);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) set(fx + d[0], fy + 1, fz + d[1], COBBLE);
        set(fx, fy, fz, NETHERRACK); set(fx, fy + 1, fz, p(51, 0));
        sp("woods:wolf", cx - 20, cz + 20); sp("woods:spirit", cx + 20, cz - 20); sp("woods:old", wx, wz - 8); sp("woods:alpha", cx, cz + 8);
        arrival("Howling Woods", -217, -219, WX, WZ);
    }

    // ---------------------------------------------------------------- blazing fortress

    void fortress() {
        int cx = BFX, cz = BFZ, y = 73;
        int R = 15;
        for (int dx = -R; dx <= R; dx++) for (int dz = -R; dz <= R; dz++) {
            int x = cx + dx, z = cz + dz;
            int g = top(x, z);
            boolean wall = Math.abs(dx) == R || Math.abs(dz) == R;
            for (int yy = Math.min(g, y) - 2; yy < y; yy++) set(x, yy, z, p(112, 0));
            set(x, y, z, wall ? p(112, 0) : pick(new int[]{p(112, 0), NETHERRACK, p(112, 0), SOUL_SAND}, x, y, z, 2.5, 150));
            for (int yy = y + 1; yy <= Math.max(g, y) + 3; yy++) set(x, yy, z, AIR);
            if (wall) {
                boolean gate = dx == -R && Math.abs(dz) <= 2 || dz == R && Math.abs(dx) <= 2;
                for (int k = 1; k <= 8; k++) set(x, y + k, z, gate && k <= 5 ? AIR : (k == 8 && (dx + dz) % 2 != 0 ? AIR : p(112, 0)));
                if (!gate) for (int k = 3; k <= 4; k++) if ((dx + dz) % 6 == 0) set(x, y + k, z, p(113, 0));
            }
        }
        for (int[] c : new int[][]{{-R, -R}, {R, -R}, {-R, R}, {R, R}}) {
            for (int a = -3; a <= 3; a++) for (int b = -3; b <= 3; b++) {
                int x = cx + c[0] + a, z = cz + c[1] + b;
                int g = top(x, z);
                for (int k = Math.min(g, y) - 2; k <= y + 13; k++) set(x, k, z, (Math.abs(a) == 3 || Math.abs(b) == 3 || k <= y) ? p(112, 0) : AIR);
                if ((Math.abs(a) == 3 || Math.abs(b) == 3) && (a + b) % 2 == 0) set(x, y + 14, z, p(112, 0));
            }
            set(cx + c[0], y + 13, cz + c[1], p(GLOW, 0));
        }
        // keep in the middle with a fire on top
        for (int a = -5; a <= 5; a++) for (int b = -5; b <= 5; b++) {
            boolean e = Math.abs(a) == 5 || Math.abs(b) == 5;
            for (int k = 1; k <= 12; k++) set(cx + a, y + k, cz + b, e ? ((k % 4 == 2 && (a == 0 || b == 0)) ? p(113, 0) : p(112, 0)) : AIR);
            set(cx + a, y + 13, cz + b, p(112, 0));
        }
        for (int k = 1; k <= 3; k++) set(cx - 5, y + k, cz, AIR);
        set(cx, y + 14, cz, NETHERRACK); set(cx, y + 15, cz, p(51, 0));
        set(cx + 3, y + 12, cz + 3, p(GLOW, 0)); set(cx - 3, y + 12, cz - 3, p(GLOW, 0));
        // nether wart beds
        for (int a = -12; a <= -8; a++) for (int b = 6; b <= 12; b++) { set(cx + a, y, cz + b, SOUL_SAND); set(cx + a, y + 1, cz + b, p(115, 3)); }
        // lava flows down the volcano
        for (int f = 0; f < 3; f++) {
            double ang = Math.toRadians(-20 + f * 110);
            for (double d = 15; d < 72; d += 0.5) {
                double wob = (noise(d / 9.0, f, 151) - 0.5) * 10;
                int x = BX + (int) Math.round(Math.cos(ang) * d - Math.sin(ang) * wob), z = BZ + (int) Math.round(Math.sin(ang) * d + Math.cos(ang) * wob);
                for (int w = -1; w <= 1; w++) {
                    int xx = x + (int) Math.round(-Math.sin(ang) * w), zz = z + (int) Math.round(Math.cos(ang) * w);
                    int g = top(xx, zz);
                    if (dist(xx, zz, BFX, BFZ) < R + 6) continue;
                    set(xx, g, zz, Math.abs(w) == 1 && hash(xx, zz, 152) < 0.6 ? p(49, 0) : LAVA);
                    set(xx, g - 1, zz, p(213, 0));
                }
            }
        }
        // glowstone and quartz on the slopes
        Random r = new Random(153);
        for (int k = 0; k < 160; k++) {
            int x = BX + r.nextInt(120) - 60, z = BZ + r.nextInt(120) - 60;
            double d = dist(x, z, BX, BZ);
            if (d > 58 || d < 17 || dist(x, z, BFX, BFZ) < R + 6) continue;
            int g = top(x, z);
            if (!free(x, g + 1, z)) continue;
            set(x, g + 1, z, r.nextInt(3) == 0 ? p(GLOW, 0) : r.nextBoolean() ? p(153, 0) : NETHERRACK);
            if (r.nextInt(3) == 0) set(x, g + 2, z, r.nextBoolean() ? p(153, 0) : NETHERRACK);
        }
        npc("firewarden", cx - R - 3, cz + 4, cx - 40, cz + 4);
        sp("fort:blaze", cx + 6, cz - 8); sp("fort:magma", BX - 5, BZ + 22); sp("fort:ghast", BX - 10, BZ - 25); sp("fort:wither", cx - 8, cz + 8); sp("fort:warden", cx + 8, cz + 8);
        arrival("Blazing Fortress", cx - R - 8, cz - 4, cx, cz);
    }

    // ---------------------------------------------------------------- the end

    // ---------------------------------------------------------------- the waterfall into the mountain lake

    void waterfall() {
        // find the cliff edge north of the lake, carve a notch and let water fall into the lake
        int x = LAKE_X;
        int z = LAKE_Z - LAKE_R - 2;
        int best = z, by = 0;
        for (int zz = z; zz > z - 40; zz--) { int h = H(x, zz); if (h > by) { by = h; best = zz; } if (h > SEA + 30) break; }
        int topY = H(x, best);
        // a small pool on top, fed from a spring
        for (int dx = -2; dx <= 2; dx++) for (int dz = -3; dz <= 0; dz++) {
            int h = H(x + dx, best + dz - 1);
            for (int y = topY - 1; y <= h + 2; y++) set(x + dx, y, best + dz - 1, y == topY - 2 ? STONE : y <= topY - 1 ? (Math.abs(dx) == 2 || dz == -3 ? STONE : WATER) : AIR);
        }
        // a cascade down the cliff face to the lake: water on every step, falling water over every drop
        int prev = topY - 1;
        for (int zz = best; zz <= LAKE_Z; zz++) {
            int g = Integer.MIN_VALUE;
            for (int dx = -2; dx <= 2; dx++) g = Math.max(g, H(x + dx, zz));
            if (g < SEA) break;
            for (int dx = -2; dx <= 2; dx++) {
                int gg = H(x + dx, zz);
                boolean edge = Math.abs(dx) == 2;
                if (edge) { set(x + dx, Math.max(gg, g), zz, MOSSY); for (int y = gg; y < g; y++) set(x + dx, y, zz, STONE); continue; }
                for (int y = gg; y < g; y++) set(x + dx, y, zz, STONE);
                set(x + dx, g - 1, zz, MOSSY);
                set(x + dx, g, zz, zz == best ? WATER : p(8, 8));
                for (int y = g + 1; y <= prev; y++) set(x + dx, y, zz, p(8, 8));
            }
            prev = g;
        }
        // mist of mossy rocks at the base
        for (int i = 0; i < 6; i++) boulder(x - 6 + i * 2 + (i % 2) * 3, LAKE_Z - LAKE_R + 2 + (i % 3), 1.3, new int[]{MOSSY, STONE, ANDESITE}, true, 170 + i);
    }

    // ---------------------------------------------------------------- lighthouse and jetty on the south coast

    void lighthouse() {
        int x = 46, z = 300;
        while (H(x, z + 1) > SEA && z < 460) z++;
        int lx = x, lz = z - 7;
        int g = H(lx, lz);
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            double d = Math.hypot(dx, dz);
            if (d > 4.3) continue;
            for (int y = H(lx + dx, lz + dz) - 2; y <= g; y++) set(lx + dx, y, lz + dz, pickV(FOUNDATION, lx + dx, y, lz + dz, g, 180));
        }
        int h = 26;
        for (int y = g + 1; y <= g + h; y++) {
            double r = 3.4 - (y - g) * 0.04;
            for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
                double d = Math.hypot(dx, dz);
                if (d > r) continue;
                boolean shell = d > r - 1.05;
                int band = ((y - g) / 4) % 2;
                set(lx + dx, y, lz + dz, !shell ? (dx == 0 && dz == 0 ? p(LADDER, 3) : AIR) : band == 0 ? p(251, 0) : p(251, 14));
            }
        }
        for (int y = g + 1; y <= g + h; y++) set(lx, y, lz - 1, p(98, 0));
        set(lx, g + 1, lz + 3, p(64, 1)); set(lx, g + 2, lz + 3, p(64, 8));
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            double d = Math.hypot(dx, dz);
            if (d > 4.3) continue;
            set(lx + dx, g + h + 1, lz + dz, p(SLAB, 5 | 8));
            if (d > 3.3) set(lx + dx, g + h + 2, lz + dz, p(101, 0));
        }
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) { set(lx + dx, g + h + 2, lz + dz, dx == 0 && dz == 0 ? p(GLOW, 0) : p(20, 0)); set(lx + dx, g + h + 3, lz + dz, p(20, 0)); }
        set(lx, g + h + 3, lz, p(GLOW, 0));
        for (int k = 0; k <= 2; k++) { int r = 2 - k; for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) set(lx + dx, g + h + 4 + k, lz + dz, r == 0 ? p(SLAB, 5) : p(SB_ST, Math.abs(dx) == r ? (dx > 0 ? 1 : 0) : (dz > 0 ? 3 : 2))); }
        // jetty with posts and a little boat shed
        int jx = x + 9;
        for (int zz = z - 4; zz <= z + 24; zz++) for (int dx = -1; dx <= 1; dx++) {
            set(jx + dx, SEA + 1, zz, p(5, SPRUCE));
            if (Math.abs(dx) == 1 && zz % 4 == 0) { for (int y = SEA; y > H(jx + dx, zz); y--) set(jx + dx, y, zz, log(SPRUCE, 0)); set(jx + dx, SEA + 2, zz, p(SFENCE, 0)); }
        }
        lantern(jx, SEA + 3, z + 24);
        set(jx, SEA + 2, z + 24, p(SFENCE, 0));
        reserve(lx, lz, 10);
    }

    static final int END_Y = 150;

    void end() {
        int cx = 0, cy = END_Y, cz = 620, R = 50;
        for (int dx = -R - 8; dx <= R + 8; dx++) for (int dz = -R - 8; dz <= R + 8; dz++) {
            double d = Math.hypot(dx, dz);
            double er = R * (0.84 + noise(Math.atan2(dz, dx) * 1.6 + 5, 3, 160) * 0.2 + (noise(dx / 9.0, dz / 9.0, 166) - 0.5) * 0.12);
            if (d > er) continue;
            int x = cx + dx, z = cz + dz;
            double e = d / er;
            int top = cy + (int) Math.round((noise(x / 22.0, z / 22.0, 161) - 0.5) * 5 - e * e * 3);
            int depth = (int) Math.round(Math.pow(1 - e, 0.55) * 40 * (0.8 + noise(x / 6.0, z / 6.0, 167) * 0.4)) + 2;
            for (int k = 0; k <= depth; k++) {
                int y = top - k;
                double n = noise(x / 4.0, (z + y * 2) / 4.0, 163);
                set(x, y, z, k == 0 ? (n < 0.12 ? p(206, 0) : p(121, 0)) : n < 0.1 ? p(49, 0) : n > 0.9 ? p(206, 0) : p(121, 0));
            }
        }
        // obsidian pillars with lights
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4;
            int x = cx + (int) Math.round(Math.cos(a) * 32), z = cz + (int) Math.round(Math.sin(a) * 32);
            int h = 14 + (k * 7) % 12;
            int g = topFrom(x, z, cy + 12);
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (dx * dx + dz * dz <= 5) for (int y = g - 2; y <= g + h; y++) set(x + dx, y, z + dz, p(49, 0));
            set(x, g + h + 1, z, p(169, 0)); set(x, g + h + 2, z, p(198, 1));
            for (int[] d : new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) set(x + d[0], g + h - 1, z + d[1], p(101, 0));
        }
        // the altar
        int ay = topFrom(cx, cz, cy + 12);
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) { double d = Math.hypot(dx, dz); if (d > 7.3) continue; set(cx + dx, ay, cz + dz, d > 6.3 ? p(206, 0) : d > 5.3 ? p(201, 0) : p(49, 0)); for (int k = 1; k <= 4; k++) set(cx + dx, ay + k, cz + dz, AIR); }
        for (int k = 0; k < 8; k++) { double a = k * Math.PI / 4; set(cx + (int) Math.round(Math.cos(a) * 4), ay + 1, cz + (int) Math.round(Math.sin(a) * 4), p(120, 0)); }
        for (int k = 0; k < 4; k++) { double a = k * Math.PI / 2 + Math.PI / 4; int x = cx + (int) Math.round(Math.cos(a) * 6.5), z = cz + (int) Math.round(Math.sin(a) * 6.5); for (int y = 1; y <= 3; y++) set(x, ay + y, z, p(202, 0)); set(x, ay + 4, z, p(198, 1)); }
        anchor("holo:altar", cx + 0.5, ay + 4, cz + 0.5, 0);
        // purpur ruin and chorus trees
        int rx = cx + 24, rz = cz - 16, ry = topFrom(rx, rz, cy + 12);
        for (int a = -4; a <= 4; a++) for (int b = -4; b <= 4; b++) {
            boolean e = Math.abs(a) == 4 || Math.abs(b) == 4;
            set(rx + a, ry, rz + b, p(201, 0));
            int h = e ? 3 + (int) (hash(a, b, 164) * 9) : 0;
            for (int k = 1; k <= h; k++) set(rx + a, ry + k, rz + b, (Math.abs(a) == 4 && Math.abs(b) == 4) ? p(202, 0) : (k % 4 == 0 ? p(206, 0) : p(201, 0)));
        }
        Random r = new Random(165);
        for (int i = 0; i < 22; i++) {
            int x = cx + r.nextInt(84) - 42, z = cz + r.nextInt(84) - 42;
            if (Math.hypot(x - cx, z - cz) < 10 || Math.hypot(x - cx, z - cz) > 42 || Math.hypot(x - rx, z - rz) < 7 || Math.hypot(x - (cx - 12), z - (cz - 26)) < 7 || Math.hypot(x - cx, z - (cz - 12)) < 4) continue;
            int g = topFrom(x, z, cy + 12);
            if (g < cy - 20) continue;
            int h = 3 + r.nextInt(5);
            for (int k = 1; k <= h; k++) set(x, g + k, z, p(199, 0));
            for (int b2 = 0; b2 < 2; b2++) { int ox = r.nextBoolean() ? 1 : -1, oz = r.nextBoolean() ? 1 : 0; int by = g + 2 + r.nextInt(h - 1); set(x + ox, by, z + oz, p(199, 0)); set(x + ox, by + 1, z + oz, p(199, 0)); set(x + ox, by + 2, z + oz, p(200, 0)); }
            set(x, g + h + 1, z, p(200, 0));
        }
        endAnchor("npc:voidseeker", cx, cz - 12, 0);
        endAnchor("sp:end:enderman", cx + 20, cz + 20, 0); endAnchor("sp:end:acolyte", cx - 20, cz - 20, 0); endAnchor("sp:end:mite", cx + 20, cz - 22, 0); endAnchor("sp:end:defender", cx - 20, cz + 20, 0);
        int wx = cx - 12, wz = cz - 26;
        endAnchor("warp:The End", wx, wz, 0);
        int by = topFrom(wx + 3, wz, cy + 12);
        set(wx + 3, by, wz, p(206, 0)); set(wx + 3, by + 1, wz, p(147, 0));
        anchor("back:The End", wx + 3.5, by + 1, wz + 0.5, 0);
    }
    void endAnchor(String name, int x, int z, double yaw) { anchor(name, x + 0.5, topFrom(x, z, END_Y + 12) + 1, z + 0.5, yaw); }

    // ================================================================= trees, bushes and rocks everywhere

    boolean roomFor(int x, int z, int r) {
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int h = H(x + dx, z + dz);
            for (int y = h; y <= h + 3; y++) if (v.has(x + dx, y, z + dz)) return false;
        }
        return true;
    }

    boolean inReserve(int x, int z) {
        for (int[] q : reserved) if (dist(x, z, q[0], q[1]) < q[2]) return true;
        for (java.util.Map.Entry<String, double[]> e : ANCHORS.entrySet()) {
            String k = e.getKey();
            if ((k.startsWith("npc:") || k.startsWith("warp:") || k.startsWith("back:") || k.startsWith("pad")) && dist(x, z, e.getValue()[0], e.getValue()[2]) < 6) return true;
        }
        return false;
    }

    void nature() {
        int seed = 900;
        for (int gx = -440; gx <= 440; gx += 3) for (int gz = -440; gz <= 440; gz += 3) {
            int x = gx + (int) (hash(gx, gz, 901) * 3), z = gz + (int) (hash(gx, gz, 902) * 3);
            if (dist(x, z, 0, 0) > coast(x, z) - 8) continue;
            int reg = region(x, z);
            double grove = noise(x / 40.0, z / 40.0, 903), roll = hash(x, z, 904), kind = hash(x, z, 905);
            int h = H(x, z);
            if (h < water(x, z) + 1) continue;
            double density;
            switch (reg) {
                case FOREST: density = 0.16 + grove * 0.12; break;
                case WOODS: density = grove < 0.35 ? 0.03 : 0.07 + grove * 0.08; break;
                case VILLAGE: density = dist(x, z, 0, 0) < 30 ? 0 : 0.012 + grove * grove * 0.03; break;
                case FARM: density = 0.006; break;
                case MOUNTAIN: density = h < 100 && slope(x, z) <= 2 ? 0.05 * grove : 0; break;
                case GRAVEYARD: density = 0.03; break;
                case SPIDER: density = 0.05; break;
                case VOLCANO: density = dist(x, z, BX, BZ) > 70 ? 0.02 : 0; break;
                case BEACH: density = 0.004; break;
                default: density = grove > 0.62 ? (grove - 0.62) * 0.5 : 0.004;
            }
            if (riverDist(x, z) < 22 && reg != MOUNTAIN && reg != VILLAGE) density = Math.max(density, 0.05);
            if (roll > density) {
                // rocks and bushes on their own
                if (roll > 0.995 && (reg == PLAINS || reg == MOUNTAIN || reg == WOODS || reg == SPIDER) && roomFor(x, z, 2)) boulder(x, z, 1.4 + kind * 1.8, STONE_WALL, reg != MOUNTAIN, seed++);
                else if (roll > 0.985 && (reg == PLAINS || reg == FOREST || reg == VILLAGE) && roomFor(x, z, 1) && slope(x, z) <= 1) bush(x, z, kind < 0.6 ? OAK : DARK, kind, seed++);
                continue;
            }
            if (!roomFor(x, z, reg == VILLAGE ? 4 : 2) || inReserve(x, z)) continue;
            switch (reg) {
                case FOREST: {
                    // each kind of tree has its own part of the forest: acacia west, jungle south, spruce north
                    double s2 = hash(x, z, 906);
                    double wob = (noise(x / 20.0, z / 20.0, 907) - 0.5) * 30;
                    if (x < FOX - 40 + wob) { if (kind < 0.7) acacia(x, z, s2, seed++); else if (kind < 0.85) oak(x, z, 0.5, seed++); else bush(x, z, ACACIA, 0.6, seed++); }
                    else if (z > FOZ + 40 + wob) { if (kind < 0.75) jungle(x, z, s2, seed++); else bush(x, z, JUNGLE, 0.8, seed++); }
                    else if (z < FOZ - 40 + wob) { if (kind < 0.7) spruce(x, z, 0.5 + s2 * 0.6, seed++); else birch(x, z, s2, seed++); }
                    else if (kind < 0.42) oak(x, z, 0.6 + s2 * 1.2, seed++);
                    else if (kind < 0.72) birch(x, z, s2, seed++);
                    else if (kind < 0.86) darkOak(x, z, s2, seed++);
                    else bush(x, z, OAK, 0.6, seed++);
                    break;
                }
                case WOODS:
                    if (kind < 0.85) spruce(x, z, 0.5 + hash(x, z, 906) * (grove > 0.55 ? 1.2 : 0.7), seed++);
                    else boulder(x, z, 1.2 + kind, STONE_WALL, true, seed++);
                    break;
                case MOUNTAIN: spruce(x, z, 0.3 + kind * 0.6, seed++); break;
                case GRAVEYARD: if (kind < 0.5) dead(x, z, DARK, seed++); else darkOak(x, z, 0.3, seed++); break;
                case SPIDER: if (kind < 0.6) dead(x, z, OAK, seed++); else darkOak(x, z, 0.5, seed++); break;
                case VOLCANO: dead(x, z, ACACIA, seed++); break;
                case VILLAGE: if (kind < 0.6) oak(x, z, 0.5 + kind, seed++); else birch(x, z, 0.4, seed++); break;
                default:
                    if (riverDist(x, z) < 22 && kind < 0.35) bush(x, z, OAK, 0.8, seed++);
                    else if (kind < 0.7) oak(x, z, 0.4 + hash(x, z, 906) * 1.3, seed++);
                    else birch(x, z, hash(x, z, 906), seed++);
            }
        }
    }
}
