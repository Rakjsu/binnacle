package io.github.rakjsu.binnacle.client;

import io.github.rakjsu.binnacle.core.Caves;
import io.github.rakjsu.binnacle.core.Column;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Follows the cave floor from the player's feet, as if on foot: up one block, down a few, two blocks of room. What cannot be reached that way
 * does not show, so the map never gives away a closed cave. Game thread only; it stops when time is up and goes on next tick.
 */
final class Delver {
    static final int REACH = 40;
    private static final int SIDE = 2 * REACH + 2, DROP = 6, CHUNKS = SIDE / 16 + 2;
    /** More sky light than this is outdoors: the surface map takes over. */
    private static final int OUTDOORS = 7;

    private final ClientLevel level;
    private final BlockLook look;
    /** By block state. The map asks what can be seen; whoever walks asks what gets in the way, and an invisible barrier does. */
    private static final byte OPEN = 1, WATER = 2, LOW = 3, SOLID = 4, TALL = 5;
    private final byte[] ways = new byte[Block.BLOCK_STATE_REGISTRY.size()];
    private final int bottom, top;
    private final boolean sky, ceiling;
    private final int[] queue = new int[SIDE * SIDE], seen = new int[SIDE * SIDE];
    private final short[] feet = new short[SIDE * SIDE];
    private final LevelChunk[] near = new LevelChunk[CHUNKS * CHUNKS];
    private final long[][] found = new long[CHUNKS * CHUNKS][];
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
    private int x0, z0, px, pz, cx0, cz0, head, tail, round;
    private boolean running;

    Delver(ClientLevel level, BlockLook look) {
        this.level = level;
        this.look = look;
        bottom = level.getMinBuildHeight();
        top = level.getMaxBuildHeight() - 1;
        sky = level.dimensionType().hasSkyLight();
        ceiling = level.dimensionType().hasCeiling();
    }

    boolean running() { return running; }

    /** Starts again from here. */
    void start(int x, int y, int z) {
        running = false;
        px = x;
        pz = z;
        x0 = x - REACH - 1;
        z0 = z - REACH - 1;
        cx0 = x0 >> 4;
        cz0 = z0 >> 4;
        for (int i = 0; i < near.length; i++) {
            near[i] = level.getChunkSource().getChunkNow(cx0 + i % CHUNKS, cz0 + i / CHUNKS);
            found[i] = null;
        }
        // swimming counts from the surface of the water; jumping or falling, from the ground below
        // on a carpet, a slab or soul sand, the feet are inside the block itself
        for (int i = 0; i < 16 && way(x, y, z) == WATER; i++) y++;
        if (way(x, y, z) >= LOW && open(x, y + 1, z)) y++;
        for (int i = 0; i < 12 && open(x, y - 1, z); i++) y--;
        if (!open(x, y, z) || open(x, y - 1, z)) return;
        round++;
        head = tail = 0;
        running = true;
        reach(x, y, z);
    }

    private BlockState state(int x, int y, int z) {
        if (y < bottom || y > top) return null;
        LevelChunk c = near[((z >> 4) - cz0) * CHUNKS + (x >> 4) - cx0];
        if (c == null) return null;
        LevelChunkSection s = c.getSections()[y - bottom >> 4];
        return s.getBlockState(x & 15, y & 15, z & 15);
    }

    /** What is not loaded is a wall. */
    private byte way(int x, int y, int z) {
        BlockState s = state(x, y, z);
        return s == null ? TALL : kindOf(s);
    }

    private static byte find(BlockState s) {
        if (s.isAir()) return OPEN;
        double high;
        try {
            var shape = s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            high = shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
        } catch (RuntimeException e) {
            return SOLID;       // a block from another mod that only answers inside the world
        }
        if (high > 1) return TALL;       // fences and walls: nobody steps over them
        if (high > .2) return high < 1 ? LOW : SOLID;       // slab, soul sand; a carpet is no obstacle at all
        if (s.getFluidState().is(FluidTags.WATER)) return WATER;
        return s.getBlock() instanceof LiquidBlock || s.getBlock() instanceof PowderSnowBlock ? SOLID : OPEN;
    }

    private boolean open(int x, int y, int z) { return way(x, y, z) == OPEN; }

    /** Standing here is possible: note the floor, and go on from it later. */
    private void reach(int x, int y, int z) {
        int i = (z - z0) * SIDE + x - x0;
        seen[i] = round;
        LevelChunk chunk = near[((z >> 4) - cz0) * CHUNKS + (x >> 4) - cx0];
        if (sky ? level.getBrightness(LightLayer.SKY, at.set(x, y, z)) > OUTDOORS : !ceiling && y > chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15)) return;
        feet[i] = (short) y;
        queue[tail++] = i;
        BlockState floor = state(x, y - 1, z);
        int deep = 0, under = 0, f = y - 1;
        if (way(x, y - 1, z) == WATER) {
            while (deep < Column.MAX_WATER && way(x, f, z) == WATER) {
                deep++;
                f--;
            }
            BlockState bed = state(x, f, z);
            under = look.id(bed == null || look.kind(bed) != BlockLook.SHOWN ? floor : bed);
        }
        int part = ((z >> 4) - cz0) * CHUNKS + (x >> 4) - cx0;
        if (found[part] == null) found[part] = new long[256];
        found[part][(z & 15) << 4 | x & 15] = Column.pack(look.id(floor), under, look.biome(chunk.getNoiseBiome(x >> 2, y >> 2, z >> 2)), y - 1, deep);
    }

    /** @return whether it finished */
    boolean step(long until) {
        for (int n = 0; head < tail; n++) {
            if ((n & 15) == 15 && System.nanoTime() >= until) return false;
            int i = queue[head++], x = x0 + i % SIDE, z = z0 + i / SIDE, y = feet[i];
            go(x + 1, y, z, x, z);
            go(x - 1, y, z, x, z);
            go(x, y, z + 1, x, z);
            go(x, y, z - 1, x, z);
        }
        running = false;
        return true;
    }

    private void go(int x, int y, int z, int fromX, int fromZ) {
        int dx = x - px, dz = z - pz;
        if (dx * dx + dz * dz > REACH * REACH || seen[(z - z0) * SIDE + x - x0] == round) return;
        if (open(x, y, z)) {
            // from a slab, one ducks into a passage that starts a bit lower
            if (!open(x, y + 1, z) && (way(fromX, y - 1, fromZ) != LOW || !open(x, --y, z))) return;
            int down = y;
            while (open(x, down - 1, z)) if (--down < y - DROP) return;        // a pit: whoever goes down will see it
            reach(x, down, z);
        } else if (way(x, y, z) != TALL && open(x, y + 1, z) && open(x, y + 2, z) && open(fromX, y + 2, fromZ)) reach(x, y + 1, z);
    }

    /** Left the cave midway: what was half done no longer matters, and the chunks may go. */
    void stop() {
        if (!running) return;
        running = false;
        java.util.Arrays.fill(near, null);
        java.util.Arrays.fill(found, null);
    }

    /**
     * A block changed. Which floors can no longer be there? @return heights to forget, at most two
     */
    int[] lost(BlockPos pos, BlockState before, BlockState after) {
        boolean was = kindOf(before) == OPEN, is = kindOf(after) == OPEN;
        return was == is ? NONE : is ? new int[] {pos.getY()} : new int[] {pos.getY() - 1, pos.getY() - 2};
    }

    private static final int[] NONE = {};

    private byte kindOf(BlockState s) {
        int n = Block.BLOCK_STATE_REGISTRY.getId(s);
        if (n < 0 || n >= ways.length) return SOLID;
        return ways[n] != 0 ? ways[n] : (ways[n] = find(s));
    }

    /** What this round found. */
    List<Caves.Floors> take() {
        List<Caves.Floors> out = new ArrayList<>();
        for (int i = 0; i < found.length; i++) if (found[i] != null) {
            out.add(new Caves.Floors(cx0 + i % CHUNKS, cz0 + i / CHUNKS, found[i]));
            found[i] = null;
        }
        java.util.Arrays.fill(near, null);
        return out;
    }

    /** Could a change here matter to the last round? */
    boolean concerns(BlockPos pos) { return Math.abs(pos.getX() - px) <= REACH && Math.abs(pos.getZ() - pz) <= REACH; }
}
