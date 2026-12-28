package io.github.rakjsu.binnacle.core;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TilesTest {
    @TempDir Path dir;
    final Names blocks = new Names(100), biomes = new Names(100);
    final List<String> problems = new ArrayList<>();
    final Colors colors = ShadeTest.colors();

    TilesTest() {
        for (int i = 1; i < 5; i++) blocks.id("m:" + i);
        biomes.id("m:plains");
    }

    Store store(int max) { return new Store(dir, blocks, biomes, max, (what, why) -> problems.add(what)); }

    private static void fill(Region r, int block, int y) {
        for (int cz = 0; cz < 32; cz++) for (int cx = 0; cx < 32; cx++) r.apply((r.rx << 5) + cx, (r.rz << 5) + cz, RegionTest.flat(block, y));
    }

    @Test void theSmallOneKeepsTheCommonBlockAndTheMeanHeight() {
        Region r = new Region(0, 0);
        long[] c = new long[256];
        for (int i = 0; i < 256; i++) c[i] = Column.pack(i % 4 == 0 ? 4 : 1, 0, 1, i % 4 == 0 ? 74 : 70, 0);
        c[5 * 16 + 5] = 0;
        r.apply(0, 0, c);
        long m = Mini.of(r).columns[0];
        assertEquals(1, Column.block(m));
        assertEquals(71, Column.y(m));
        assertEquals(1, Column.block(Mini.of(r).columns[Mini.SIZE + 1]));
        assertEquals(0L, Mini.of(r).columns[4]);
    }

    @Test void aLakeStaysALakeAndTheVoidStaysVoid() {
        Region r = new Region(0, 0);
        long[] c = new long[256];
        for (int i = 0; i < 256; i++) c[i] = i % 16 < 8 ? Column.pack(3, 4, 1, 62, 9 + i % 3) : Column.EMPTY;
        r.apply(0, 0, c);
        long m = Mini.of(r).columns[0];
        assertEquals(3, Column.block(m));
        assertEquals(10, Column.water(m), 1);
        assertEquals(4, Column.floor(m));
        assertEquals(Column.EMPTY, Mini.of(r).columns[2]);
    }

    @Test void theSmallOneIsReadWithoutTheRestOfTheFile() throws Exception {
        Path f = dir.resolve("r.3.-4.bin");
        Region r = RegionTest.hills(blocks, biomes);
        RegionFile.write(f, r, blocks, biomes);
        assertArrayEquals(Mini.of(r).columns, RegionFile.readSmall(f, 3, -4, blocks, biomes).columns);
        byte[] all = Files.readAllBytes(f);
        all[all.length - 100] ^= 4;      // damages the columns, not the small version
        Files.write(f, all);
        assertArrayEquals(Mini.of(r).columns, RegionFile.readSmall(f, 3, -4, blocks, biomes).columns);
        assertThrows(IOException.class, () -> RegionFile.read(f, 3, -4, blocks, biomes));
        all[all.length - 100] ^= 4;
        all[60] ^= 4;                   // and now only the small one
        Files.write(f, all);
        assertArrayEquals(Mini.of(r).columns, RegionFile.readSmall(f, 3, -4, blocks, biomes).columns);
    }

    @Test void everyLevelShowsTheRegionInItsPlace() {
        Store s = store(9);
        fill(s.get(-1, 0), 4, 70);
        Tiles tiles = new Tiles(s, colors);
        int full = tiles.paint(0, -1, 0)[0];
        assertEquals(255, full >>> 24);
        for (int level = 0; level < Tiles.LEVELS; level++) {
            int[] p = tiles.paint(level, -1, 0);
            int step = 512 >> level;
            for (int z = 0; z < 512; z += 7) for (int x = 0; x < 512; x += 7) {
                boolean inside = x >= 512 - step && z < step;
                assertEquals(inside ? full : 0, p[z * 512 + x], "level " + level + " at " + x + "," + z);
            }
            assertNull(tiles.paint(level, 5, 5));
        }
    }

    @Test void oneRegionPaintedAloneIsEqualToItsPlaceInTheTile() {
        Store s = store(9);
        fill(s.get(3, 1), 4, 70);
        fill(s.get(2, 1), 1, 60);
        Tiles tiles = new Tiles(s, colors);
        for (int level = 1; level < Tiles.LEVELS; level++) {
            int side = Tiles.side(level), x = (3 & (1 << level) - 1) * side, z = (1 & (1 << level) - 1) * side;
            int[] all = tiles.paint(level, 3 >> level, 1 >> level), one = tiles.paintRegion(level, 3, 1);
            for (int i = 0; i < side; i++) assertArrayEquals(java.util.Arrays.copyOfRange(all, (z + i) * 512 + x, (z + i) * 512 + x + side), java.util.Arrays.copyOfRange(one, i * side, (i + 1) * side), "level " + level);
            assertNull(tiles.paintRegion(level, 9, 9));
        }
    }

    @Test void lookingFarAwayKeepsTheRegionsAroundThePlayer() {
        Store s = store(2);
        for (int i = 0; i < 6; i++) fill(s.get(i, 0), 1, 60 + i);
        s.close();
        s = store(2);
        s.get(0, 0);
        s.get(1, 0);
        Tiles tiles = new Tiles(s, colors);
        for (int level = 0; level < Tiles.LEVELS; level++) assertNotNull(tiles.paint(level, 0, 0));
        assertNotNull(s.peek(0, 0));
        assertNotNull(s.peek(1, 0));
        assertEquals(2, s.size());
    }

    @Test void whatIsOnlyInMemoryAppearsToo() {
        Store s = store(9);
        Tiles tiles = new Tiles(s, colors);
        assertNull(tiles.paint(0, 0, 0));
        fill(s.get(0, 0), 1, 60);
        assertNotNull(tiles.paint(0, 0, 0));
        assertNotNull(tiles.paint(3, 0, 0));
    }

    @Test void whatWasExploredWithTheMapOpenStaysAfterLeavingMemory() {
        Store s = store(2);
        Tiles tiles = new Tiles(s, colors);
        assertNull(tiles.paint(3, 0, 0));       // the map was already looked at, and the folder already read
        for (int i = 0; i < 6; i++) fill(s.get(i, 0), 1, 60);
        assertNull(s.peek(0, 0));
        for (int level = 0; level < Tiles.LEVELS; level++) assertNotNull(tiles.paint(level, 0, 0), "level " + level);
    }

    @Test void averagesOnlyWhatWasSeen() {
        int[] from = {0xff0000ff, 0, 0xff000001, 0}, to = new int[512 * 512];
        Tiles.shrink(from, 2, 1, to, 512, 3, 4);
        assertEquals(0xff000080, to[4 * 512 + 3]);
    }
}
