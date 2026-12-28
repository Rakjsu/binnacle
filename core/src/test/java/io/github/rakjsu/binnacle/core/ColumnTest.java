package io.github.rakjsu.binnacle.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ColumnTest {
    @Test void comesBackTheSameAtTheEdges() {
        for (int y : new int[] {-2048, -64, 0, 319, 2047}) for (int water : new int[] {0, 1, 31}) {
            long c = Column.pack(65535, 65534, 4095, y, water);
            assertEquals(65535, Column.block(c));
            assertEquals(65534, Column.floor(c));
            assertEquals(4095, Column.biome(c));
            assertEquals(y, Column.y(c));
            assertEquals(water, Column.water(c));
        }
    }

    @Test void deepWaterStopsAtTheLimitAndHeightDoesNotWrap() {
        assertEquals(31, Column.water(Column.pack(1, 1, 1, 0, 400)));
        assertEquals(2047, Column.y(Column.pack(1, 1, 1, 9000, 0)));
        assertEquals(-2048, Column.y(Column.pack(1, 1, 1, -9000, 0)));
    }

    @Test void readAndEmptyIsNotTheSameAsNeverRead() {
        assertNotEquals(0L, Column.EMPTY);
        assertEquals(0, Column.block(Column.EMPTY));
        assertNotEquals(0L, Column.pack(1, 0, 0, -2048, 0));
    }

    @Test void twoThreadsGetTheSameNumbers() throws Exception {
        Names names = new Names(5000);
        List<String> all = IntStream.range(0, 3000).mapToObj(i -> "mod:block_" + i).toList();
        try (var pool = Executors.newFixedThreadPool(4)) {
            Callable<List<Integer>> job = () -> all.stream().map(names::id).toList();
            var results = new HashSet<List<Integer>>();
            for (var f : pool.invokeAll(List.of(job, job, job, job))) results.add(f.get());
            assertEquals(1, results.size());
        }
        for (String s : all) assertEquals(s, names.name(names.id(s)));
        assertEquals(3001, names.size());
    }

    @Test void aFullTableSaysUnknown() {
        Names names = new Names(2);
        assertEquals(1, names.id("a"));
        assertEquals(2, names.id("b"));
        assertEquals(0, names.id("c"));
        assertEquals(1, names.id("a"));
        assertEquals("", names.name(0));
    }
}
