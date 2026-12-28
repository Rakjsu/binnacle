package io.github.rakjsu.binnacle.core;

import java.util.Arrays;

/**
 * The cave floors of 512 x 512 blocks. Each chunk keeps them in bands of 3 blocks of height: two floors at the same spot are never closer
 * than that, so each band holds one. Bands that do not exist take no memory. Map thread only.
 */
final class CaveRegion {
    static final int HIGH = 3, BANDS = 4096 / HIGH + 1;

    /** The bands of one chunk, in the order they appeared. */
    static final class Chunk {
        int[] bands = new int[4];
        long[][] parts = new long[4][];
        int n;

        long[] find(int band) {
            for (int i = 0; i < n; i++) if (bands[i] == band) return parts[i];
            return null;
        }

        long[] part(int band) {
            long[] p = find(band);
            if (p != null) return p;
            if (n == bands.length) {
                bands = Arrays.copyOf(bands, n * 2);
                parts = Arrays.copyOf(parts, n * 2);
            }
            bands[n] = band;
            return parts[n++] = new long[256];
        }

        /** The floor closest to this height, or zero. */
        long nearest(int column, int height) {
            long best = 0;
            int far = Integer.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                long c = parts[i][column];
                if (c == 0) continue;
                int d = Math.abs(Column.y(c) - height);
                if (d >= far) continue;
                far = d;
                best = c;
            }
            return best;
        }
    }

    final int rx, rz;
    final Chunk[] chunks = new Chunk[1024];
    boolean dirty, unread;
    long lastUse, savedAt;

    CaveRegion(int rx, int rz) {
        this.rx = rx;
        this.rz = rz;
    }

    static int band(int y) { return Math.clamp((y + 2048) / HIGH, 0, BANDS - 1); }
    static int slot(int cx, int cz) { return (cz & 31) << 5 | cx & 31; }
    Chunk chunk(int slot) { return chunks[slot] == null ? chunks[slot] = new Chunk() : chunks[slot]; }

    /** One floor, seen again or for the first time. One that moved by a block or two, dug or filled in, leaves nothing behind. @return whether something changed */
    boolean put(int slot, int column, long floor) {
        int y = Column.y(floor), band = band(y);
        Chunk chunk = chunk(slot);
        long[] here = chunk.part(band);
        boolean changed = here[column] != floor;
        here[column] = floor;
        for (int d = -1; d < 2; d += 2) {
            long[] there = chunk.find(band + d);
            if (there == null || there[column] == 0 || Math.abs(Column.y(there[column]) - y) >= HIGH) continue;
            there[column] = 0;
            changed = true;
        }
        dirty |= changed;
        return changed;
    }

    /** This floor is gone. */
    boolean drop(int slot, int column, int y) {
        long[] p = chunks[slot] == null ? null : chunks[slot].find(band(y));
        if (p == null || p[column] == 0 || Column.y(p[column]) != y) return false;
        p[column] = 0;
        return dirty = true;
    }
}
