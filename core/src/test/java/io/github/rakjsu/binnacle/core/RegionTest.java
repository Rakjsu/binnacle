package io.github.rakjsu.binnacle.core;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RegionTest {
    @TempDir Path dir;

    static long[] flat(int block, int y) {
        long[] c = new long[256];
        java.util.Arrays.fill(c, Column.pack(block, 0, 1, y, 0));
        return c;
    }

    @Test void theSameChunkAgainChangesNothing() {
        Region r = new Region(-1, 2);
        assertEquals(Region.CHANGED | Region.SOUTH | Region.EAST, r.apply(-1, 64, flat(3, 70)));
        assertTrue(r.dirty);
        r.dirty = false;
        assertEquals(0, r.apply(-1, 64, flat(3, 70)));
        assertFalse(r.dirty);
        assertEquals(Column.pack(3, 0, 1, 70, 0), r.at(511, 0));
        assertEquals(0L, r.at(495, 0));
    }

    @Test void onlyTheEdgeWhoseHeightChangedIsReported() {
        Region r = new Region(0, 0);
        r.apply(1, 1, flat(3, 70));
        assertEquals(Region.CHANGED, r.apply(1, 1, flat(4, 70)));       // another block, same height
        long[] one = new long[256];
        one[15 * 16 + 4] = Column.pack(4, 0, 1, 71, 0);
        assertEquals(Region.CHANGED | Region.SOUTH, r.apply(1, 1, one));
        one = new long[256];
        one[4 * 16 + 15] = Column.pack(4, 0, 1, 71, 0);
        assertEquals(Region.CHANGED | Region.EAST, r.apply(1, 1, one));
        one = new long[256];
        one[0] = Column.pack(4, 0, 1, 71, 0);
        assertEquals(Region.CHANGED, r.apply(1, 1, one));
    }

    @Test void aColumnNotReadThisTimeStaysAsItWas() {
        Region r = new Region(0, 0);
        r.apply(0, 0, flat(3, 70));
        assertEquals(0, r.apply(0, 0, new long[256]));
        assertEquals(70, Column.y(r.at(5, 5)));
    }

    /** Rolling terrain, with a lake and patches of blocks and biomes. */
    static Region hills(Names blocks, Names biomes) {
        Region r = new Region(3, -4);
        int[] id = {blocks.id("m:grass"), blocks.id("m:stone"), blocks.id("m:sand"), blocks.id("m:water")};
        int[] b = {biomes.id("m:plains"), biomes.id("m:hills")};
        long[] c = new long[256];
        for (int cz = 0; cz < 32; cz++) for (int cx = 0; cx < 32; cx++) {
            for (int i = 0; i < 256; i++) {
                int x = cx * 16 + i % 16, z = cz * 16 + i / 16;
                int y = (int) (66 + 14 * Math.sin(x / 37.0) * Math.cos(z / 29.0) + 3 * Math.sin((x + z) / 9.0));
                c[i] = y < 62 ? Column.pack(id[3], id[2], b[0], 62, 62 - y) : Column.pack(y > 74 ? id[1] : y < 64 ? id[2] : id[0], 0, b[x / 128 % 2], y, 0);
            }
            r.apply(3 * 32 + cx, -4 * 32 + cz, c);
        }
        return r;
    }

    @Test void comesBackFromDiskWithOtherNumbersForTheNames() throws Exception {
        Names blocks = new Names(100), biomes = new Names(100);
        Region r = hills(blocks, biomes);
        r.apply(3 * 32, -4 * 32, emptyChunk());
        Path f = dir.resolve("a/b/r.bin");
        RegionFile.write(f, r, blocks, biomes);
        Names otherBlocks = new Names(100), otherBiomes = new Names(100);
        for (int i = 0; i < 20; i++) { otherBlocks.id("x:" + i); otherBiomes.id("y:" + i); }
        Region q = RegionFile.read(f, 3, -4, otherBlocks, otherBiomes);
        assertFalse(q.dirty);
        for (int z = 0; z < 512; z++) for (int x = 0; x < 512; x++) {
            long a = r.at(x, z), b = q.at(x, z);
            if (a == Column.EMPTY) { assertEquals(a, b); continue; }
            assertEquals(blocks.name(Column.block(a)), otherBlocks.name(Column.block(b)));
            assertEquals(blocks.name(Column.floor(a)), otherBlocks.name(Column.floor(b)));
            assertEquals(biomes.name(Column.biome(a)), otherBiomes.name(Column.biome(b)));
            assertEquals(Column.y(a), Column.y(b));
            assertEquals(Column.water(a), Column.water(b));
        }
        try (var left = Files.list(f.getParent())) { assertEquals(1, left.count()); }
    }

    private static long[] emptyChunk() {
        long[] c = new long[256];
        java.util.Arrays.fill(c, Column.EMPTY);
        return c;
    }

    @Test void takesLessThanOneBytePerColumn() throws Exception {
        Names blocks = new Names(100), biomes = new Names(100);
        Path f = dir.resolve("r.bin");
        RegionFile.write(f, hills(blocks, biomes), blocks, biomes);
        assertTrue(Files.size(f) < 512 * 512, "took " + Files.size(f));
    }

    @Test void aBrokenFileNeverGivesAWrongMap() throws Exception {
        Names blocks = new Names(100), biomes = new Names(100);
        Path f = dir.resolve("r.bin");
        Region r = hills(blocks, biomes);
        RegionFile.write(f, r, blocks, biomes);
        byte[] good = Files.readAllBytes(f);
        Random random = new Random(7);
        int caught = 0;
        for (int i = 0; i < 300; i++) {
            byte[] bad = good.clone();
            if (i % 3 == 0) bad = java.util.Arrays.copyOf(bad, random.nextInt(bad.length));
            else bad[i % 3 == 1 ? random.nextInt(Math.min(40, bad.length)) : random.nextInt(bad.length)] ^= (byte) (1 << random.nextInt(8));
            Files.write(f, bad);
            try {
                // the damage may have hit only the small version: then the columns must come back perfect
                assertArrayEquals(r.columns, RegionFile.read(f, 3, -4, blocks, biomes).columns, "case " + i);
                assertTrue(i % 3 != 0, "cut file was accepted in case " + i);
            } catch (IOException e) {
                caught++;
            }
        }
        assertTrue(caught > 200, "only " + caught);
        Files.write(f, good);
        assertThrows(IOException.class, () -> RegionFile.read(f, 9, 9, blocks, biomes), "file of another place");
    }

    @Test void aSectionFromALaterVersionIsSkipped() throws Exception {
        Names blocks = new Names(100), biomes = new Names(100);
        Path f = dir.resolve("r.bin");
        Region r = hills(blocks, biomes);
        RegionFile.write(f, r, blocks, biomes);
        byte[] good = Files.readAllBytes(f), more = java.util.Arrays.copyOf(good, good.length + 12 + 5);
        var b = java.nio.ByteBuffer.wrap(more, good.length, 17);
        var crc = new java.util.zip.CRC32();
        crc.update(new byte[] {1, 2, 3, 4, 5});
        b.putInt(0x4e4f5641).putInt(5).putInt((int) crc.getValue()).put(new byte[] {1, 2, 3, 4, 5});
        Files.write(f, more);
        assertEquals(r.at(9, 9), RegionFile.read(f, 3, -4, blocks, biomes).at(9, 9));
    }
}
