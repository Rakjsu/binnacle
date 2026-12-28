package io.github.rakjsu.binnacle.client;

import io.github.rakjsu.binnacle.core.Column;
import io.github.rakjsu.binnacle.core.Dirty;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/** Reads the columns of a chunk. Game thread only: on another, the chunk could change mid-read. */
final class Scanner {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private final BlockLook look;
    private final int bottom, roof;
    private final boolean ceiling;
    private final int[] biomes = new int[16];
    private final int[] biomeSection = new int[16];
    private LevelChunkSection[] sections;

    Scanner(ClientLevel level, BlockLook look) {
        this.look = look;
        bottom = level.getMinBuildHeight();
        ceiling = level.dimensionType().hasCeiling();
        roof = ceiling ? bottom + level.dimensionType().logicalHeight() - 1 : level.getMaxBuildHeight() - 1;
    }

    private BlockState at(int x, int y, int z) {
        LevelChunkSection s = sections[y - bottom >> 4];
        return s.hasOnlyAir() ? AIR : s.getBlockState(x, y & 15, z);
    }

    /** Reads chunk rows until done or time is up. @param mask only these columns; null means all. @return the next row; 16 if done */
    int read(LevelChunk chunk, long[] mask, long[] out, int row, long until) {
        sections = chunk.getSections();
        java.util.Arrays.fill(biomeSection, -1);
        do {
            for (int x = 0; x < 16; x++) if (mask == null || Dirty.has(mask, x, row)) out[row << 4 | x] = column(chunk, x, row);
        } while (++row < 16 && System.nanoTime() < until);
        sections = null;
        return row;
    }

    /** Where to start down. Some modded Nethers are taller than they declare: the ceiling bedrock counts, not what someone built on it. */
    private int start(int x, int z, int top) {
        if (!ceiling) return Math.min(roof, top);
        int y = top;
        while (y > roof && !at(x, y, z).is(Blocks.BEDROCK)) y--;
        return y;
    }

    /** The height of what is seen from above here, below any ceiling. */
    int seen(LevelChunk chunk, int x, int z) {
        sections = chunk.getSections();
        java.util.Arrays.fill(biomeSection, -1);
        long c = column(chunk, x & 15, z & 15);
        sections = null;
        return c == Column.EMPTY ? bottom : Column.y(c);
    }

    private long column(LevelChunk chunk, int x, int z) {
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), y = start(x, z, top), first = y;
        // under a ceiling, what matters is the first open floor; where the ceiling was pierced, what is below shows
        if (ceiling && top >= roof) {
            while (y >= bottom && look.kind(at(x, y, z)) != BlockLook.THROUGH) y--;
            if (y < bottom) y = first;      // solid all the way down
        }
        BlockState state = AIR;
        byte kind = BlockLook.THROUGH;
        for (; y >= bottom; y--) {
            state = at(x, y, z);
            kind = look.kind(state);
            if (kind != BlockLook.THROUGH) break;
        }
        if (y < bottom) return Column.EMPTY;
        int water = 0, floor = 0;
        if (kind == BlockLook.WATER) {
            int f = y;
            BlockState under = state;
            while (f > bottom && water < Column.MAX_WATER && look.kind(under) == BlockLook.WATER) {
                water++;
                under = at(x, --f, z);
            }
            floor = look.kind(under) == BlockLook.SHOWN ? look.id(under) : look.id(state);
        }
        return Column.pack(look.id(state), floor, biome(x >> 2, y, z >> 2), y, water);
    }

    /** Biomes change every 4 blocks; within the square, in the same section, the last answer holds. */
    private int biome(int qx, int y, int qz) {
        int q = qz << 2 | qx, height = y - bottom >> 2;
        if (biomeSection[q] != height) {
            biomeSection[q] = height;
            biomes[q] = look.biome(sections[height >> 2].getNoiseBiome(qx, height & 3, qz));
        }
        return biomes[q];
    }

    /** Does the change show from above? A block hidden below the surface triggers no reread. */
    boolean shows(LevelChunk chunk, BlockPos pos, BlockState before, BlockState after) {
        if (look.same(before, after)) return false;
        int x = pos.getX() & 15, z = pos.getZ() & 15, top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        if (pos.getY() >= top) return true;
        // under plants or water it still shows, but only down to the first full block
        sections = chunk.getSections();
        int y = start(x, z, top);
        // under a ceiling, all starts at the first gap; this saves a reread at every step of lava flowing deep in the Nether
        if (ceiling && top >= roof) {
            while (y >= bottom && look.kind(at(x, y, z)) != BlockLook.THROUGH) y--;
            if (y < bottom) {       // now solid: the gap that was there may have been this one
                sections = null;
                return true;
            }
        }
        while (y > pos.getY() && look.kind(at(x, y, z)) != BlockLook.SHOWN) y--;
        sections = null;
        return pos.getY() >= y;
    }
}
