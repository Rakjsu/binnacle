package io.github.rakjsu.binnacle.core;

/** A world column seen from above, in 8 bytes. Zero means "never read". */
public final class Column {
    /** Read, and with no block at all: the void of the End, for example. */
    public static final long EMPTY = 1L << 61;
    public static final int MAX_BLOCK = 0xffff, MAX_BIOME = 0xfff, MAX_WATER = 31;
    private static final int LOW = 2048;

    private Column() {}

    public static long pack(int block, int floor, int biome, int y, int water) {
        long h = Math.clamp(y, -LOW, LOW - 1) + LOW;
        return block & 0xffffL | (floor & 0xffffL) << 16 | (biome & 0xfffL) << 32 | h << 44 | (long) Math.min(water, MAX_WATER) << 56;
    }

    public static int block(long c) { return (int) c & 0xffff; }
    /** The block at the bottom, when there is water above. */
    public static int floor(long c) { return (int) (c >>> 16) & 0xffff; }
    public static int biome(long c) { return (int) (c >>> 32) & 0xfff; }
    public static int y(long c) { return ((int) (c >>> 44) & 0xfff) - LOW; }
    public static int water(long c) { return (int) (c >>> 56) & 31; }
    static boolean seen(long c) { return c != 0 && c != EMPTY; }
}
