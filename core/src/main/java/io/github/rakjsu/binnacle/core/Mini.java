package io.github.rakjsu.binnacle.core;

/** The region seen from far: one column per 4 x 4, with the most common block and the mean height. */
final class Mini {
    static final int SIZE = Region.SIZE / 4;

    final long[] columns = new long[SIZE * SIZE];

    static Mini of(Region r) {
        Mini m = new Mini();
        long[] near = new long[16];
        for (int z = 0, i = 0; z < SIZE; z++) for (int x = 0; x < SIZE; x++, i++) {
            int n = 0, empty = 0;
            for (int dz = 0; dz < 4; dz++) for (int dx = 0; dx < 4; dx++) {
                long c = r.columns[(z * 4 + dz) * Region.SIZE + x * 4 + dx];
                if (Column.seen(c)) near[n++] = c;
                else if (c != 0) empty++;
            }
            m.columns[i] = n == 0 ? empty > 0 ? Column.EMPTY : 0 : blend(near, n);
        }
        return m;
    }

    private static long blend(long[] near, int n) {
        long best = near[0];
        for (int i = 0, most = 0; i < n && most <= n / 2; i++) {
            int same = 0;
            for (int k = i; k < n; k++) if (Column.block(near[k]) == Column.block(near[i])) same++;
            if (same > most) {
                most = same;
                best = near[i];
            }
        }
        int y = 0, water = 0, wet = 0;
        for (int i = 0; i < n; i++) {
            y += Column.y(near[i]);
            if (Column.water(near[i]) == 0) continue;
            wet++;
            water += Column.water(near[i]);
        }
        return Column.pack(Column.block(best), Column.floor(best), Column.biome(best), Math.floorDiv(y, n), Column.water(best) == 0 ? 0 : Math.max(1, water / wet));
    }
}
