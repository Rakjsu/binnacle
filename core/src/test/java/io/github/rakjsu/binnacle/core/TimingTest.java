package io.github.rakjsu.binnacle.core;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What saving, reading and painting a whole region cost. Runs on its own: ./gradlew :core:timingTest. */
@Tag("timing")
class TimingTest {
    @TempDir Path dir;

    private static double best(Runnable job) {
        double best = 1e9;
        for (int i = 0; i < 60; i++) {
            long t = System.nanoTime();
            job.run();
            best = Math.min(best, (System.nanoTime() - t) / 1e6);
        }
        return best;
    }

    @Test void aWholeRegion() throws Exception {
        Names blocks = new Names(100), biomes = new Names(100);
        Region r = RegionTest.hills(blocks, biomes);
        Path f = dir.resolve("r.bin");
        double write = best(() -> { try { RegionFile.write(f, r, blocks, biomes); } catch (Exception e) { throw new AssertionError(e); } });
        double read = best(() -> { try { RegionFile.read(f, 3, -4, blocks, biomes); } catch (Exception e) { throw new AssertionError(e); } });
        double small = best(() -> Mini.of(r));
        int[] out = new int[512 * 512];
        double paint = best(() -> Shade.paint(r, null, null, 0, 0, 512, 512, ShadeTest.colors(), out));
        System.out.printf("write %.1f ms (the small one takes %.1f), read %.1f ms, paint %.1f ms, %d bytes%n", write, small, read, paint, Files.size(f));
        assertTrue(write < 40 && read < 30 && paint < 20);
    }
}
