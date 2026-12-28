package io.github.rakjsu.binnacle.core;

/** Whoever can fill the world map tiles: the surface, or the caves at a chosen height. Map thread only. */
public interface Painter {
    /** @return ABGR, row by row; null if nothing was visited there */
    int[] paint(int level, int tx, int tz);

    /** Only one region's square. Null if nothing is there. */
    int[] paintRegion(int level, int rx, int rz);
}
