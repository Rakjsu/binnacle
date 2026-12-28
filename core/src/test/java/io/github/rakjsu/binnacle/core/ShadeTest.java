package io.github.rakjsu.binnacle.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ShadeTest {
    static Colors colors() {
        Colors c = new Colors();
        c.block(1, 0x808080, Colors.PLAIN);
        c.block(2, 0xffffff, Colors.GRASS);
        c.block(3, 0xffffff, Colors.WATER);
        c.block(4, 0xff0000, Colors.PLAIN);
        c.biome(1, 0x40c020, 0x208010, 0x2040f0);
        return c;
    }

    static int red(int abgr) { return abgr & 255; }
    static int blue(int abgr) { return abgr >> 16 & 255; }

    private static Region region(int rx, java.util.function.IntBinaryOperator height) {
        Region r = new Region(rx, 0);
        long[] c = new long[256];
        for (int cz = 0; cz < 32; cz++) for (int cx = 0; cx < 32; cx++) {
            for (int i = 0; i < 256; i++) c[i] = Column.pack(1, 0, 1, height.applyAsInt(rx * 512 + cx * 16 + i % 16, cz * 16 + i / 16), 0);
            r.apply(rx * 32 + cx, cz, c);
        }
        return r;
    }

    private static int[] paint(Region r, Region north, Region west, int x, int z, int w, int h) {
        int[] out = new int[w * h];
        Shade.paint(r, north, west, x, z, w, h, colors(), out);
        return out;
    }

    @Test void flatGroundHasOneColour() {
        for (int p : paint(region(0, (x, z) -> 64), null, null, 0, 0, 64, 64)) assertEquals(paint(region(0, (x, z) -> 64), null, null, 5, 5, 1, 1)[0], p);
    }

    @Test void aStepUpIsLighterAndAStepDownIsDarker() {
        int[] p = paint(region(0, (x, z) -> x < 10 ? 64 : x < 20 ? 65 : 64), null, null, 0, 5, 30, 1);
        assertTrue(red(p[10]) > red(p[9]));
        assertTrue(red(p[20]) < red(p[21]));
    }

    @Test void theSeamBetweenRegionsLooksLikeTheMiddleOfOne() {
        java.util.function.IntBinaryOperator h = (x, z) -> 64 + x / 3;
        Region west = region(0, h), east = region(1, h);
        assertArrayEquals(paint(region(0, (x, z) -> h.applyAsInt(x + 512, z)), null, west, 0, 0, 16, 16), paint(east, null, west, 0, 0, 16, 16));
        Region moved = region(0, (x, z) -> h.applyAsInt(x + 412, z));
        assertArrayEquals(paint(moved, null, null, 100, 0, 16, 16), paint(east, null, west, 0, 0, 16, 16));
    }

    @Test void neverReadIsClearAndEverythingElseIsSolid() {
        Region r = new Region(0, 0);
        long[] c = new long[256];
        c[0] = Column.pack(1, 0, 1, 64, 0);
        c[1] = Column.EMPTY;
        r.apply(0, 0, c);
        int[] p = paint(r, null, null, 0, 0, 3, 1);
        assertEquals(255, p[0] >>> 24);
        assertEquals(0, p[1]);
        assertEquals(0, p[2]);
    }

    @Test void deepWaterHidesTheFloorAndTintFollowsTheBiome() {
        Region r = new Region(0, 0);
        long[] c = new long[256];
        c[0] = Column.pack(3, 4, 1, 62, 1);
        c[1] = Column.pack(3, 4, 1, 62, 25);
        c[2] = Column.pack(2, 0, 1, 62, 0);
        r.apply(0, 0, c);
        int[] p = paint(r, null, null, 0, 0, 3, 1);
        assertTrue(red(p[0]) > red(p[1]) + 40);
        assertTrue(blue(p[1]) > blue(p[0]));
        assertTrue((p[2] >> 8 & 255) > red(p[2]));
    }

    @Test void aBlockWithoutColourYetDoesNotCrash() {
        Region r = new Region(0, 0);
        long[] c = new long[256];
        java.util.Arrays.fill(c, Column.pack(60000, 0, 4000, 64, 0));
        r.apply(0, 0, c);
        Colors colors = colors();
        int[] out = new int[1];
        Shade.paint(r, null, null, 0, 0, 1, 1, colors, out);
        assertEquals(255, out[0] >>> 24);
        assertEquals(java.util.Set.of(60000, -4000), colors.missing);
        colors.block(60000, 0xffffff, Colors.GRASS);
        colors.missing.clear();
        Shade.paint(r, null, null, 0, 0, 1, 1, colors, out);
        assertEquals(java.util.Set.of(-4000), colors.missing);
    }
}
