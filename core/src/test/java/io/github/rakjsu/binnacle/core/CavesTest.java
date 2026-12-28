package io.github.rakjsu.binnacle.core;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CavesTest {
    private final Names blocks = new Names(Column.MAX_BLOCK), biomes = new Names(Column.MAX_BIOME);
    private final Colors colors = new Colors();
    private final List<String> problems = new ArrayList<>();
    private final int stone = blocks.id("stone"), gold = blocks.id("gold");
    @TempDir Path dir;

    CavesTest() {
        colors.block(stone, 0x808080, Colors.PLAIN);
        colors.block(gold, 0xffd700, Colors.PLAIN);
    }

    private Caves caves(int max) { return new Caves(dir, blocks, biomes, colors, max, (s, e) -> problems.add(s)); }

    private Caves.Floors floor(int cx, int cz, int x, int z, int y, int block) {
        long[] c = new long[256];
        c[z << 4 | x] = Column.pack(block, 0, 0, y, 0);
        return new Caves.Floors(cx, cz, c);
    }

    @Test void oneSpotKeepsSeveralFloors() {
        Caves c = caves(9);
        c.accept(List.of(floor(0, 0, 5, 5, -40, stone), floor(0, 0, 5, 5, 20, gold)));
        assertEquals(-40, c.heightAt(5, 5, -30));
        assertEquals(20, c.heightAt(5, 5, 10));
        assertNull(c.heightAt(6, 5, 10));
    }

    @Test void aFloorThatMovedLeavesNoGhost() {
        Caves c = caves(9);
        c.accept(List.of(floor(0, 0, 5, 5, 16, stone)));
        c.accept(List.of(floor(0, 0, 5, 5, 15, stone)));
        assertEquals(15, c.heightAt(5, 5, 100));
        assertEquals(1, java.util.Arrays.stream(c.depths(0, 0, 15, 15, -64, 40)).sum());
    }

    @Test void floorsThreeApartBothStay() {
        Caves c = caves(9);
        for (int y = -60; y < 60; y += 3) c.accept(List.of(floor(0, 0, 5, 5, y, stone)));
        for (int y = -60; y < 60; y += 3) assertEquals(y, c.heightAt(5, 5, y));
    }

    @Test void whatIsGoneIsForgotten() {
        Caves c = caves(9);
        c.accept(List.of(floor(0, 0, 5, 5, 4, stone), floor(0, 0, 5, 5, 40, stone)));
        assertEquals(0, c.accept(List.of(new int[] {5, 5, 5}), List.of()).size(), "no floor at that height");
        assertEquals(1, c.accept(List.of(new int[] {5, 4, 5}), List.of()).size());
        assertEquals(40, c.heightAt(5, 5, 4));
        assertEquals(0, c.accept(List.of(new int[] {9000, 4, 9000}), List.of()).size(), "never visited");
    }

    @Test void nothingNewPaintsNothing() {
        Caves c = caves(9);
        assertEquals(1, c.accept(List.of(floor(0, 0, 8, 8, 0, stone))).size());
        assertEquals(0, c.accept(List.of(floor(0, 0, 8, 8, 0, stone))).size());
        assertEquals(4, c.accept(List.of(floor(0, 0, 0, 0, 0, stone))).size(), "the rock around it reaches three neighbors");
    }

    @Test void comesBackFromDisk() {
        Caves c = caves(1);
        c.accept(List.of(floor(-3, 40, 2, 9, -50, gold), floor(-3, 40, 2, 9, 7, stone)));
        c.accept(List.of(floor(500, 500, 1, 1, 3, stone)));      // pushes the first one out of memory
        assertEquals(1, c.size());
        assertEquals(-50, c.heightAt(-46, 649, -60));
        c.close();
        Caves again = caves(9);
        assertEquals(7, again.heightAt(-46, 649, 7));
        assertEquals(-50, again.heightAt(-46, 649, -60));
        assertTrue(problems.isEmpty(), problems.toString());
    }

    @Test void aDamagedFileIsSetAside() throws IOException {
        Caves c = caves(9);
        c.accept(List.of(floor(0, 0, 1, 1, 0, stone)));
        c.close();
        Path file = dir.resolve("r.0.0.bin");
        byte[] all = Files.readAllBytes(file);
        for (int cut : new int[] {3, 20, all.length - 5}) {
            Files.write(file, java.util.Arrays.copyOf(all, cut));
            problems.clear();
            Caves b = caves(9);
            b.accept(List.of(floor(0, 0, 9, 9, 0, stone)));
            assertEquals(1, problems.size(), "cut at " + cut);
            b.close();
        }
        all[all.length - 4] ^= 1;
        Files.write(file, all);
        problems.clear();
        caves(9).accept(List.of(floor(0, 0, 9, 9, 0, stone)));
        assertEquals(1, problems.size());
        assertTrue(Files.exists(dir.resolve("r.0.0.bin.broken")));
    }

    @Test void theChosenHeightIsTheBrightOne() {
        Caves c = caves(9);
        c.accept(List.of(floor(0, 0, 8, 8, 0, gold)));
        int near = c.paint(0, 0, 0).pixels()[8 << 4 | 8] & 255, far = c.paint(0, 0, 60).pixels()[8 << 4 | 8] & 255;
        assertTrue(near > 2 * far, near + " and " + far);
        assertNotEquals(0, c.paint(0, 0, 0).pixels()[8 << 4 | 9], "rock beside the floor");
        assertEquals(0, c.paint(0, 0, 0).pixels()[8 << 4 | 14], "nothing far from it");
        assertNull(c.paint(3, 3, 0).pixels());
    }

    @Test void tilesAgreeWithChunksAcrossBorders() {
        Caves c = caves(9);
        List<Caves.Floors> all = new ArrayList<>();
        for (int cx = 30; cx < 34; cx++) for (int i = 0; i < 16; i++) all.add(floor(cx, 2, i, 15, i % 3, stone));
        c.accept(all);
        int[] left = c.at(0).paint(0, 0, 0), right = c.at(0).paint(0, 1, 0);
        for (int cx = 30; cx < 34; cx++) {
            int[] one = c.paint(cx, 2, 0).pixels(), tile = cx < 32 ? left : right;
            for (int i = 0; i < 256; i++) assertEquals(one[i], tile[(32 + (i >> 4)) * 512 + (cx & 31) * 16 + (i & 15)], "chunk " + cx + ", " + i);
        }
        assertNotNull(c.at(0).paint(4, 0, 0));
        assertNull(c.at(0).paint(0, 5, 5));
    }
}
