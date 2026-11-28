package dev.reverie.client.world;

import dev.reverie.core.world.TerrainGrid;
import dev.reverie.core.world.TerrainGrid.Surface;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Reads the terrain around a point into a {@link TerrainGrid}, a limited number of columns per tick so the
 * game never stalls. It only looks at chunks that are already loaded (never loads or requests chunks).
 * Must be driven from the game thread.
 *
 * <p>ASSUMED 26.2 API (standard Mojang names, not individually verified): {@code LevelReader#hasChunkAt(BlockPos)},
 * {@code LevelReader#getHeight(Heightmap.Types, int, int)}, {@code BlockState#getFluidState().isEmpty()},
 * {@code BlockState#is(TagKey)}, {@code BlockTags.LEAVES}, {@code LevelReader#getMinY()}.
 */
public final class TerrainScanner {

    private final Minecraft mc;
    private final TerrainGrid grid;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private int next;

    public TerrainScanner(Minecraft mc, double centerX, double centerZ, int radius) {
        this.mc = mc;
        int step = Math.max(2, (int) Math.ceil(radius * 2.0 / 64.0));
        int cells = radius * 2 / step + 1;
        this.grid = new TerrainGrid((int) Math.floor(centerX) - radius, (int) Math.floor(centerZ) - radius, step, cells, cells);
    }

    public TerrainGrid grid() {
        return grid;
    }

    public double progress() {
        return next / (double) (grid.nx() * grid.nz());
    }

    /** Reads up to {@code maxColumns} more columns. @return true once the whole grid has been read */
    public boolean step(int maxColumns) {
        ClientLevel level = mc.level;
        int total = grid.nx() * grid.nz();
        if (level == null) {
            next = total;
            return true;
        }
        int budget = maxColumns;
        while (next < total && budget-- > 0) {
            int ix = next % grid.nx();
            int iz = next / grid.nx();
            next++;
            int x = grid.worldX(ix);
            int z = grid.worldZ(iz);
            if (!level.hasChunkAt(pos.set(x, level.getMinY() + 1, z))) {
                continue;
            }
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (top <= level.getMinY()) {
                continue;
            }
            BlockState state = level.getBlockState(pos.set(x, top - 1, z));
            Surface s = !state.getFluidState().isEmpty() ? Surface.WATER
                    : state.is(BlockTags.LEAVES) ? Surface.FOLIAGE : Surface.GROUND;
            grid.set(ix, iz, top, s);
        }
        return next >= total;
    }
}
