package io.github.rakjsu.binnacle.core;

import java.util.LinkedHashMap;
import java.util.Map;

/** Columns that changed and wait to be read again. A farm touches one column a thousand times; here that becomes once. */
public final class Dirty {
    /** A chunk to read again, and which of its columns. */
    public record Job(int cx, int cz, long[] mask) {}

    private static final class Mark {
        final long[] mask = new long[4];
        final long since;
        Mark(long since) { this.since = since; }
    }

    private final Map<Long, Mark> chunks = new LinkedHashMap<>();

    public void mark(int x, int z, long now) {
        int i = (z & 15) << 4 | x & 15;
        chunks.computeIfAbsent((long) (x >> 4) << 32 | (z >> 4) & 0xffffffffL, k -> new Mark(now)).mask[i >> 6] |= 1L << i;
    }

    /** The chunk marked longest ago, if it has waited {@code wait}; otherwise null. */
    public Job take(long now, long wait) {
        if (chunks.isEmpty()) return null;
        var first = chunks.entrySet().iterator();
        var e = first.next();
        if (now - e.getValue().since < wait) return null;
        first.remove();
        long key = e.getKey();
        return new Job((int) (key >> 32), (int) key, e.getValue().mask);
    }

    public void forget(int cx, int cz) { chunks.remove((long) cx << 32 | cz & 0xffffffffL); }
    public void clear() { chunks.clear(); }
    public boolean isEmpty() { return chunks.isEmpty(); }

    public static boolean has(long[] mask, int x, int z) {
        int i = z << 4 | x;
        return (mask[i >> 6] & 1L << i) != 0;
    }
}
