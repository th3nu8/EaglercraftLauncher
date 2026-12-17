package panes.sb;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.material.MaterialData;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * World generator for the SkyBlock hub island. Terrain comes from {@link HubMap}; every structure (the Village, roads,
 * trees, the zones) comes from its overlay and is written straight into each chunk as it is generated, so nothing has
 * to be built block by block afterwards.
 */
public class HubGen extends ChunkGenerator {
    final HubMap.Vox over;
    public HubGen(HubMap.Vox over) { this.over = over; }

    static final MaterialData[] MD = new MaterialData[4096];
    static final Map<String, Biome> BIOMES = new HashMap<>();

    @SuppressWarnings("deprecation")
    static MaterialData md(int b) {
        MaterialData m = MD[b];
        if (m == null) {
            Material mat = Material.getMaterial(b >> 4);
            if (mat == null) mat = Material.STONE;
            MD[b] = m = new MaterialData(mat, (byte) (b & 15));
        }
        return m;
    }

    static Biome biome(String n) {
        Biome b = BIOMES.get(n);
        if (b == null) { try { b = Biome.valueOf(n); } catch (Exception e) { b = Biome.PLAINS; } BIOMES.put(n, b); }
        return b;
    }

    @Override
    public ChunkData generateChunkData(World world, Random random, int cx, int cz, BiomeGrid grid) {
        ChunkData c = createChunkData(world);
        for (int lx = 0; lx < 16; lx++)
            for (int lz = 0; lz < 16; lz++) {
                final int fx = lx, fz = lz;
                int x = cx * 16 + lx, z = cz * 16 + lz;
                HubMap.column(x, z, (y, b) -> { if (b != 0) c.setBlock(fx, y, fz, md(b)); }, over);
                grid.setBiome(lx, lz, biome(HubMap.biome(x, z)));
            }
        if (over != null) for (int sy = 0; sy < 16; sy++) {
            char[] s = over.section(cx, sy, cz);
            if (s == null) continue;
            for (int i = 0; i < 4096; i++) {
                if (s[i] == 0) continue;
                int b = s[i] - 1;
                int x = i & 15, z = i >> 4 & 15, y = sy * 16 + (i >> 8);
                if (b == 0) c.setBlock(x, y, z, Material.AIR); else c.setBlock(x, y, z, md(b));
            }
        }
        return c;
    }

    @Override public Location getFixedSpawnLocation(World world, Random random) {
        double[] a = HubMap.ANCHORS.get("spawn");
        return a == null ? new Location(world, 0.5, 80, 10.5) : new Location(world, a[0], a[1], a[2]);
    }
    @Override public boolean canSpawn(World world, int x, int z) { return true; }
}
