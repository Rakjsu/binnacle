package io.github.rakjsu.binnacle.core;

import java.util.ArrayList;
import java.util.List;

/** Takes what was read from the world and returns only the patches of the picture that changed. */
public final class Atlas {
    /** A painted rectangle, in world coordinates; ABGR, row by row. */
    public record Patch(int x, int z, int w, int h, int[] pixels) {}

    public final Store store;
    public final Tiles tiles;
    private final Colors colors;

    public Atlas(Store store, Colors colors) {
        this.store = store;
        this.colors = colors;
        tiles = new Tiles(store, colors);
    }

    public List<Patch> accept(int cx, int cz, long[] chunk) {
        int what = store.get(cx >> 5, cz >> 5).apply(cx, cz, chunk);
        if (what == 0) return List.of();
        List<Patch> out = new ArrayList<>(3);
        int x = cx << 4, z = cz << 4;
        out.add(paint(x, z, 16, 16));
        if ((what & Region.EAST) != 0 && drawn(cx + 1, cz)) out.add(paint(x + 16, z, 1, 16));
        if ((what & Region.SOUTH) != 0 && drawn(cx, cz + 1)) out.add(paint(x, z + 16, 16, 1));
        return out;
    }

    private boolean drawn(int cx, int cz) {
        Region r = store.peek(cx >> 5, cz >> 5);
        if (r == null) return false;
        int x = (cx & 31) << 4, z = (cz & 31) << 4;
        return r.at(x, z) != 0 || r.at(x + 15, z) != 0 || r.at(x, z + 15) != 0;
    }

    /** The height of what is seen at this spot, or null if never seen. */
    public Integer heightAt(int x, int z) {
        Region r = store.look(x >> 9, z >> 9);
        long c = r == null ? 0 : r.at(x & 511, z & 511);
        return Column.seen(c) ? Column.y(c) : null;
    }

    /** The middle of what was seen in this region, leaving out the void, or null. */
    public int[] middle(int rx, int rz) {
        Region r = store.look(rx, rz);
        if (r == null) return null;
        long x = 0, z = 0;
        int n = 0;
        for (int i = 0; i < r.columns.length; i++) if (Column.seen(r.columns[i])) {
            x += i & 511;
            z += i >> 9;
            n++;
        }
        return n == 0 ? null : new int[] {(rx << 9) + (int) (x / n), (rz << 9) + (int) (z / n)};
    }

    /** Paints a piece, which must fit inside a single region. */
    public Patch paint(int x, int z, int w, int h) {
        int rx = x >> 9, rz = z >> 9;
        Region r = store.get(rx, rz);
        int[] out = new int[w * h];
        Shade.paint(r, store.peek(rx, rz - 1), store.peek(rx - 1, rz), x & 511, z & 511, w, h, colors, out);
        return new Patch(x, z, w, h, out);
    }
}
