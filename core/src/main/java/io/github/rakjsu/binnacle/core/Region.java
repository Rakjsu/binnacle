package io.github.rakjsu.binnacle.core;

/** 512 x 512 columns. Only the map thread touches this. */
public final class Region {
    public static final int SIZE = 512;
    /** What {@link #apply} answered: something changed; height changed on the south edge; on the east edge. Neighbor shading depends on these edges. */
    public static final int CHANGED = 1, SOUTH = 2, EAST = 4;

    public final int rx, rz;
    final long[] columns = new long[SIZE * SIZE];
    boolean dirty;
    /** There is a file for this region that could not be read. Until it can, nobody writes over it. */
    boolean unread;
    long lastUse, savedAt;

    public Region(int rx, int rz) {
        this.rx = rx;
        this.rz = rz;
    }

    public long at(int x, int z) { return columns[z * SIZE + x]; }

    /** Takes the 256 columns of a chunk, row by row. Zero is a column not read again, and stays as it was. */
    public int apply(int cx, int cz, long[] chunk) {
        int start = ((cz & 31) * SIZE + (cx & 31)) * 16, out = 0;
        for (int i = 0; i < 256; i++) {
            long now = chunk[i];
            int at = start + (i >> 4) * SIZE + (i & 15);
            long before = columns[at];
            if (now == 0 || now == before) continue;
            columns[at] = now;
            out |= CHANGED;
            if (before != 0 && before != Column.EMPTY && now != Column.EMPTY && Column.y(before) == Column.y(now)) continue;
            if (i >= 240) out |= SOUTH;
            if ((i & 15) == 15) out |= EAST;
        }
        if (out != 0) dirty = true;
        return out;
    }
}
