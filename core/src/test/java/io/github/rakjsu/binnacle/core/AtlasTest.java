package io.github.rakjsu.binnacle.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AtlasTest {
    @TempDir Path dir;
    final Names blocks = new Names(100), biomes = new Names(100);
    final List<String> problems = new ArrayList<>();

    Store store(int max) { return new Store(dir, blocks, biomes, max, (what, why) -> problems.add(what)); }

    @Test void theOldestLeavesAndComesBackEqual() {
        blocks.id("m:a"); biomes.id("m:b");
        Store s = store(3);
        for (int i = 0; i < 8; i++) s.get(i, 0).apply(i * 32, 0, RegionTest.flat(1, 60 + i));
        assertTrue(s.size() <= 3);
        assertNull(s.peek(0, 0));
        for (int i = 0; i < 8; i++) assertEquals(60 + i, Column.y(s.get(i, 0).at(3, 3)));
        assertEquals(List.of(), problems);
    }

    @Test void onlyWhatChangedIsWritten() throws Exception {
        blocks.id("m:a"); biomes.id("m:b");
        Store s = store(9);
        s.get(0, 0).apply(0, 0, RegionTest.flat(1, 60));
        s.get(1, 0);
        s.saveDirty();
        try (var f = Files.list(dir)) { assertEquals(1, f.count()); }
        Path file = dir.resolve("r.0.0.bin");
        Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(1000));
        s.saveDirty();
        assertEquals(1000, Files.getLastModifiedTime(file).toMillis());
    }

    @Test void aBrokenFileIsPutAsideAndTheRegionStartsAgain() throws Exception {
        Files.write(dir.resolve("r.0.0.bin"), new byte[] {1, 2, 3});
        Store s = store(9);
        assertEquals(0L, s.get(0, 0).at(0, 0));
        assertEquals(1, problems.size());
        assertTrue(Files.exists(dir.resolve("r.0.0.bin.broken")));
        blocks.id("m:a"); biomes.id("m:b");
        s.get(0, 0).apply(0, 0, RegionTest.flat(1, 60));
        s.close();
        assertEquals(60, Column.y(store(9).get(0, 0).at(0, 0)));
    }

    /** Another program holding the file does not make it damaged: it must not be set aside or overwritten. */
    @Test void aFileThatCannotBeOpenedNowIsNeverOverwritten() throws Exception {
        blocks.id("m:a"); biomes.id("m:b");
        Store s = store(9);
        s.get(0, 0).apply(0, 0, RegionTest.flat(1, 60));
        s.close();
        Path file = dir.resolve("r.0.0.bin"), away = dir.resolve("guardado");
        Files.move(file, away);
        Files.createDirectory(file);         // opening a folder as a file fails, like a locked file
        s = store(9);
        s.get(0, 0).apply(5, 5, RegionTest.flat(1, 70));
        s.saveDirty();
        assertFalse(Files.exists(dir.resolve("r.0.0.bin.broken")));
        assertTrue(s.get(0, 0).dirty);
        Files.delete(file);
        Files.move(away, file);              // the other program let go
        s.close();
        Region r = store(9).get(0, 0);
        assertEquals(60, Column.y(r.at(3, 3)));
        assertEquals(70, Column.y(r.at(85, 85)));
    }

    @Test void aMapFromANewerVersionIsLeftAlone() throws Exception {
        blocks.id("m:a"); biomes.id("m:b");
        Store s = store(9);
        s.get(0, 0).apply(0, 0, RegionTest.flat(1, 60));
        s.close();
        Path file = dir.resolve("r.0.0.bin");
        byte[] all = Files.readAllBytes(file);
        all[7] = 2;
        Files.write(file, all);
        s = store(9);
        s.get(0, 0).apply(5, 5, RegionTest.flat(1, 70));
        s.close();
        assertArrayEquals(all, Files.readAllBytes(file));
    }

    @Test void whatIsWaitingForTheDiskIsNotThrownAway() throws Exception {
        blocks.id("m:a"); biomes.id("m:b");
        Path home = dir.resolve("casa");
        Files.writeString(home, "x");         // the folder cannot be created: a disk that refuses
        Store s = new Store(home, blocks, biomes, 3, (what, why) -> problems.add(what));
        for (int i = 0; i < 5; i++) s.get(i, 0).apply(i * 32, 0, RegionTest.flat(1, 60 + i));
        assertEquals(5, s.size());
        for (int i = 5; i < 20; i++) s.get(i, 0).apply(i * 32, 0, RegionTest.flat(1, 60));
        assertEquals(6, s.size());
        Files.delete(home);
        s.saveDirty();
        try (var f = Files.list(home)) { assertEquals(6, f.count()); }
        for (int i = 20; i < 24; i++) s.get(i, 0);
        assertTrue(s.size() <= 6);
    }

    @Test void theNewFileCountsIfTheOldOneIsGone() throws Exception {
        blocks.id("m:a"); biomes.id("m:b");
        Store s = store(9);
        s.get(0, 0).apply(0, 0, RegionTest.flat(1, 60));
        s.close();
        Files.move(dir.resolve("r.0.0.bin"), dir.resolve("r.0.0.bin.new"));
        assertEquals(60, Column.y(store(9).get(0, 0).at(0, 0)));
    }

    @Test void savingOneAtATimeReachesEveryone() throws Exception {
        blocks.id("m:a"); biomes.id("m:b");
        Store s = store(9);
        for (int i = 0; i < 4; i++) s.get(i, 0).apply(i * 32, 0, RegionTest.flat(1, 60));
        for (int i = 1; i <= 4; i++) {
            s.get(0, 0).apply(0, 0, RegionTest.flat(1, 60 + i));      // the first one keeps changing, and must not take the others' turn
            s.saveOne();
            try (var f = Files.list(dir)) { assertEquals(i, f.count()); }
        }
        s.saveOne();
        for (int i = 0; i < 4; i++) assertFalse(s.get(i, 0).dirty);
        s.saveOne();
    }

    @Test void aDiskThatRefusesDoesNotStopTheMap() throws Exception {
        Path file = dir.resolve("blocked");
        Files.writeString(file, "x");
        Store s = new Store(file.resolve("inside"), blocks, biomes, 9, (what, why) -> problems.add(what));
        s.get(0, 0).apply(0, 0, RegionTest.flat(1, 60));
        s.saveDirty();
        assertEquals(1, problems.size());
        assertTrue(s.get(0, 0).dirty);
    }

    @Test void theSameChunkPaintsNothing() {
        Atlas a = new Atlas(store(9), ShadeTest.colors());
        assertEquals(1, a.accept(0, 0, RegionTest.flat(1, 60)).size());
        assertEquals(List.of(), a.accept(0, 0, RegionTest.flat(1, 60)));
    }

    @Test void aHigherEdgeRepaintsTheStripOfTheNeighbour() {
        Atlas a = new Atlas(store(9), ShadeTest.colors());
        for (int x = 30; x < 34; x++) for (int z = -1; z < 2; z++) a.accept(x, z, RegionTest.flat(1, 60));
        var patches = a.accept(31, 0, RegionTest.flat(1, 63));     // the east neighbor is in another region
        assertEquals(3, patches.size());
        var all = patches.stream().map(p -> p.x() + "," + p.z() + " " + p.w() + "x" + p.h()).toList();
        assertTrue(all.containsAll(List.of("496,0 16x16", "512,0 1x16", "496,16 16x1")), all.toString());
        // the patch equals painting it all again
        for (Atlas.Patch p : patches) assertArrayEquals(a.paint(p.x(), p.z(), p.w(), p.h()).pixels(), p.pixels());
        int fresh = a.paint(512, 5, 1, 1).pixels()[0], flat = a.paint(520, 5, 1, 1).pixels()[0];
        assertTrue(ShadeTest.red(fresh) < ShadeTest.red(flat));
    }

    @Test void aThousandChangesInOneColumnAreOneReading() {
        Dirty d = new Dirty();
        for (int i = 0; i < 1000; i++) d.mark(-1, 17, i / 100);
        d.mark(-16, 31, 9);
        assertNull(d.take(5, 10));
        Dirty.Job job = d.take(10, 10);
        assertEquals(-1, job.cx());
        assertEquals(1, job.cz());
        assertEquals(2, java.util.Arrays.stream(job.mask()).map(Long::bitCount).sum());
        assertTrue(Dirty.has(job.mask(), 15, 1));
        assertTrue(Dirty.has(job.mask(), 0, 15));
        assertTrue(d.isEmpty());
    }

    @Test void theOldestChangeGoesFirst() {
        Dirty d = new Dirty();
        d.mark(0, 0, 0); d.mark(16, 0, 1); d.mark(32, 0, 2); d.mark(0, 1, 2);
        assertEquals(0, d.take(100, 10).cx());
        assertEquals(1, d.take(100, 10).cx());
        assertNull(d.take(11, 10));
        assertEquals(2, d.take(12, 10).cx());
        assertNull(d.take(1000, 10));
    }
}
