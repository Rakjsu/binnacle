package io.github.rakjsu.binnacle.client;

import io.github.rakjsu.binnacle.core.Atlas;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongArrays;
import java.util.Arrays;
import net.minecraft.world.level.ChunkPos;

/**
* The terrain around the player: 32 x 32 chunks in one texture. Each chunk has a fixed place in it (the remainder by 32), so walking
* only replaces the row that came in; what was already there does not move.
 */
final class MiniTexture implements AutoCloseable {
    /** How far the minimap may show without reaching the row still being replaced. */
    static final int REACH = 224;
    private static final int SIDE = 32, FAR = SIDE * SIDE / 2;

    /** What was never seen is night blue, not transparent: saves drawing a background below. */
    private static final int NIGHT = 0xff1f120d;

    private final MapTexture texture = new MapTexture(true, NIGHT, true);
    private final long[] wanted = new long[SIDE * SIDE];
    /** Places showing only night: no need to paint them night again. */
    private final boolean[] blank = new boolean[SIDE * SIDE];
    private int cx = Integer.MIN_VALUE, cz, revision = -1;

    MiniTexture() { Arrays.fill(wanted, ChunkPos.INVALID_CHUNK_POS); }

    int id(boolean smooth) {
        texture.smooth(smooth);
        return texture.getId();
    }

    private static int slot(int cx, int cz) { return (cz & 31) * SIDE + (cx & 31); }

    /** The player is in this chunk. @return the chunks left to paint, nearest to farthest, or null */
    long[] moveTo(int x, int z, int newRevision) {
        if (x == cx && z == cz && newRevision == revision) return null;
        boolean repaint = newRevision != revision;
        cx = x;
        cz = z;
        revision = newRevision;
        LongArrayList ask = new LongArrayList();
        for (int dz = -SIDE / 2; dz < SIDE / 2; dz++) for (int dx = -SIDE / 2; dx < SIDE / 2; dx++) {
            long key = ChunkPos.asLong(x + dx, z + dz);
            int i = slot(x + dx, z + dz);
            if (wanted[i] == key && !repaint) continue;
            wanted[i] = key;
            ask.add(key);
        }
        if (ask.isEmpty()) return null;
        long[] all = ask.toLongArray();
        if (all.length > FAR) {
            if (!repaint) clear();      // teleport: better empty than the previous place
            LongArrays.quickSort(all, (a, b) -> Integer.compare(distance(a), distance(b)));
        }
        return all;
    }

    private int distance(long key) {
        int dx = ChunkPos.getX(key) - cx, dz = ChunkPos.getZ(key) - cz;
        return dx * dx + dz * dz;
    }

    void clear() {
        texture.clear();
        Arrays.fill(blank, true);
    }

    /** @param p with no pixels, there is nothing to see at that place */
    void accept(Atlas.Patch p) {
        int x = p.x() >> 4, z = p.z() >> 4, slot = slot(x, z);
        if (wanted[slot] != ChunkPos.asLong(x, z)) return;
        int[] dots = p.pixels();
        if (dots == null) {
            if (blank[slot]) return;
            blank[slot] = true;
            texture.upload(p.x() & 511, p.z() & 511, p.w(), p.h(), night(p.w() * p.h()));
            return;
        }
        blank[slot] = false;
        for (int i = 0; i < dots.length; i++) if (dots[i] == 0) dots[i] = NIGHT;
        texture.upload(p.x() & 511, p.z() & 511, p.w(), p.h(), p.pixels());
    }

    private static int[] night(int n) {
        int[] all = new int[n];
        Arrays.fill(all, NIGHT);
        return all;
    }

    @Override public void close() { texture.close(); }
}
