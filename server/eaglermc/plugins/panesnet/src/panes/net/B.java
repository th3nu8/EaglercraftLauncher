package panes.net;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;

import java.util.Random;

/** Block-building helpers shared by the hub and the Bedwars map builder. */
public final class B {
    private B() {}

    public static void set(World w, int x, int y, int z, Material m) { set(w, x, y, z, m, 0); }

    @SuppressWarnings("deprecation")
    public static void set(World w, int x, int y, int z, Material m, int data) {
        if (y < 0 || y > 255) return;
        Block b = w.getBlockAt(x, y, z);
        b.setType(m, false);
        if (data != 0) b.setData((byte) data, false);
    }

    public static void fill(World w, int x1, int y1, int z1, int x2, int y2, int z2, Material m, int d) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(w, x, y, z, m, d);
    }

    /** Hollow box walls (no floor/roof). */
    public static void walls(World w, int x1, int y1, int z1, int x2, int y2, int z2, Material m, int d) {
        for (int y = y1; y <= y2; y++) {
            for (int x = x1; x <= x2; x++) { set(w, x, y, z1, m, d); set(w, x, y, z2, m, d); }
            for (int z = z1; z <= z2; z++) { set(w, x1, y, z, m, d); set(w, x2, y, z, m, d); }
        }
    }

    /**
     * A floating island: a disk of radius r whose top surface is at y, with a rough tapered underside.
     * Edge noise comes from the seed so the same island is rebuilt the same way.
     */
    public static void island(World w, int cx, int y, int cz, int r, Material top, int topD, Material under, int underD, long seed) {
        Random rnd = new Random(seed);
        double[] edge = new double[64];
        for (int i = 0; i < edge.length; i++) edge[i] = 0.82 + rnd.nextDouble() * 0.18;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                double ang = Math.atan2(dz, dx), d = Math.sqrt(dx * dx + dz * dz);
                int ai = (int) (((ang + Math.PI) / (2 * Math.PI)) * edge.length) % edge.length;
                double er = r * (edge[ai] + edge[(ai + 1) % edge.length]) / 2;
                if (d > er) continue;
                set(w, cx + dx, y, cz + dz, top, topD);
                int depth = (int) Math.round((1 - d / er) * r * 0.7) + 1 + (int) (hash(seed, dx, dz) * 2);
                for (int k = 1; k <= depth; k++)
                    set(w, cx + dx, y - k, cz + dz, k <= 2 && top == Material.GRASS ? Material.DIRT : under, k <= 2 && top == Material.GRASS ? 0 : underD);
            }
    }

    public static double hash(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h ^= (h >>> 33); h *= 0xff51afd7ed558ccdL; h ^= (h >>> 33);
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    /** A simple round tree. wood: 0 oak, 1 spruce, 2 birch, 3 jungle (LOG data); 4 acacia, 5 dark oak (LOG_2 data 0/1). */
    public static void tree(World w, int x, int y, int z, int wood, int height) {
        Material log = wood >= 4 ? Material.LOG_2 : Material.LOG, leaves = wood >= 4 ? Material.LEAVES_2 : Material.LEAVES;
        int d = wood >= 4 ? wood - 4 : wood;
        int lr = Math.max(2, height / 2);
        for (int dx = -lr; dx <= lr; dx++)
            for (int dy = -lr; dy <= lr; dy++)
                for (int dz = -lr; dz <= lr; dz++)
                    if (dx * dx + dy * dy * 1.6 + dz * dz <= lr * lr + 0.5)
                        set(w, x + dx, y + height + dy - 1, z + dz, leaves, d | 4);
        for (int i = 0; i < height; i++) set(w, x, y + i, z, log, d);
    }

    /** Invisible, unmovable name-only armor stand. */
    public static ArmorStand holo(Location l, String text) {
        ArmorStand a = (ArmorStand) l.getWorld().spawnEntity(l, EntityType.ARMOR_STAND);
        a.setVisible(false); a.setGravity(false); a.setMarker(true); a.setSmall(true);
        a.setCustomName(text); a.setCustomNameVisible(true); a.setInvulnerable(true);
        a.setMetadata("panes", new org.bukkit.metadata.FixedMetadataValue(PanesNet.get(), true));
        return a;
    }
}
