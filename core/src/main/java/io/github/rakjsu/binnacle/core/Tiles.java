package io.github.rakjsu.binnacle.core;

/** The world map tiles: 512 x 512 pixels, one pixel per 2^level blocks. Map thread only. */
public final class Tiles implements Painter {
    public static final int SIZE = Region.SIZE, LEVELS = 5;
    /** From level 2 on, the small version of the regions is enough. */
    private static final int SMALL = 2;

    private final Store store;
    private final Colors colors;
    private final int[] near = new int[SIZE * SIZE], far = new int[Mini.SIZE * Mini.SIZE];

    public Tiles(Store store, Colors colors) {
        this.store = store;
        this.colors = colors;
    }

    /** How many pixels per side a region takes at this level. */
    public static int side(int level) { return SIZE >> level; }

    /** Only one region's square, to avoid redoing the whole tile when the player walks. Null if nothing is there. */
    @Override public int[] paintRegion(int level, int rx, int rz) {
        int side = side(level);
        int[] out = new int[side * side];
        return region(level, rx, rz, out, side, 0, 0) ? out : null;
    }

    private boolean region(int level, int rx, int rz, int[] out, int stride, int x0, int z0) {
        if (!store.knows(rx, rz)) return false;
        if (level < SMALL) {
            Region r = store.look(rx, rz);
            if (r == null) return false;
            Shade.paint(r, store.peek(rx, rz - 1), store.peek(rx - 1, rz), 0, 0, SIZE, SIZE, colors, near);
            shrink(near, SIZE, level, out, stride, x0, z0);
        } else {
            Mini m = store.lookSmall(rx, rz);
            if (m == null) return false;
            Shade.paint(m, colors, far);
            shrink(far, Mini.SIZE, level - SMALL, out, stride, x0, z0);
        }
        return true;
    }

    /** @return ABGR, row by row; null if nothing was visited there */
    @Override public int[] paint(int level, int tx, int tz) {
        int across = 1 << level, side = side(level);
        int[] out = null;
        for (int dz = 0; dz < across; dz++) for (int dx = 0; dx < across; dx++) {
            int rx = (tx << level) + dx, rz = (tz << level) + dz;
            if (!store.knows(rx, rz)) continue;
            if (out == null) out = new int[SIZE * SIZE];
            region(level, rx, rz, out, SIZE, dx * side, dz * side);
        }
        return out;
    }

    /** Joins each square of 2^n pixels into one, averaging those that were seen. */
    static void shrink(int[] from, int size, int n, int[] to, int stride, int x0, int z0) {
        int half = size >> n, k = 1 << n;
        for (int z = 0; z < half; z++) for (int x = 0; x < half; x++) {
            int at = (z << n) * size + (x << n), p = from[at];
            if (n > 0) {
                int r = 0, g = 0, b = 0, seen = 0;
                for (int dz = 0; dz < k; dz++) for (int dx = 0; dx < k; dx++) {
                    int c = from[at + dz * size + dx];
                    if (c == 0) continue;
                    seen++;
                    r += c & 255;
                    g += c >> 8 & 255;
                    b += c >> 16 & 255;
                }
                p = seen == 0 ? 0 : 0xff000000 | b / seen << 16 | g / seen << 8 | r / seen;
            }
            to[(z0 + z) * stride + x0 + x] = p;
        }
    }
}
