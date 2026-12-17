package panes.sb;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.generator.ChunkGenerator;

import java.util.Random;

/** Empty world; the hub, islands and dungeons are built on top of it. */
public class EmptyGen extends ChunkGenerator {
    @Override public ChunkData generateChunkData(World world, Random random, int x, int z, BiomeGrid biome) { return createChunkData(world); }
    @Override public Location getFixedSpawnLocation(World world, Random random) { return new Location(world, 0.5, 72, 0.5); }
    @Override public boolean canSpawn(World world, int x, int z) { return true; }
}
