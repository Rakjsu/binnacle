package io.github.rakjsu.binnacle.core;

import java.io.IOException;
import java.lang.ref.SoftReference;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/** The caves of a dimension: what was walked, floor by floor, and how it looks from a chosen height. Map thread only. */
public final class Caves {
    /** Some floors of one chunk, row by row; zero is a column not read. */
    public record Floors(int cx, int cz, long[] columns) {}

    /** How far, in pixels, the rock around a floor shows. */
    private static final int EDGE = 3, SIZE = Region.SIZE;
    private static final int NIGHT_R = 13, NIGHT_G = 18, NIGHT_B = 31;
    private static final int[] ROCK = {0, 0x706862, 0x424044, 0x222632};
    /** How much of its own color a floor keeps, by distance from the chosen height. */
    private static final int[] CLEAR = new int[64];

    static { for (int i = 0; i < CLEAR.length; i++) CLEAR[i] = (int) Math.round(256 * Math.clamp(1.12 - i / 34.0, .3, 1)); }

    private final Path dir;
    private final Names blocks, biomes;
    private final Colors colors;
    private final int max;
    private final BiConsumer<String, Exception> problem;
    private final Map<Long, CaveRegion> open = new HashMap<>();
    private Set<Long> onDisk;
    private long clock;

    public Caves(Path dir, Names blocks, Names biomes, Colors colors, int max, BiConsumer<String, Exception> problem) {
        this.dir = dir;
        this.blocks = blocks;
        this.biomes = biomes;
        this.colors = colors;
        this.max = max;
        this.problem = problem;
    }

    private static long key(int rx, int rz) { return (long) rx << 32 | rz & 0xffffffffL; }
    private Path file(int rx, int rz) { return dir.resolve("r." + rx + "." + rz + ".bin"); }
    private CaveRegion peek(int rx, int rz) { return open.get(key(rx, rz)); }

    private CaveRegion get(int rx, int rz) {
        CaveRegion r = peek(rx, rz);
        if (r == null) {
            for (int i = open.size(); i >= max; i--) letGo();
            glanced.remove(key(rx, rz));
            open.put(key(rx, rz), r = load(rx, rz));
        }
        r.lastUse = ++clock;
        return r;
    }

    private CaveRegion load(int rx, int rz) {
        Path file = file(rx, rz);
        try {
            SafeFile.recover(file);
            return RegionFile.readCaves(file, rx, rz, blocks, biomes);
        } catch (NoSuchFileException e) {
            return new CaveRegion(rx, rz);
        } catch (BrokenFileException e) {
            problem.accept("cave map damaged, set aside: " + file, e);
            aside(file);
            return new CaveRegion(rx, rz);
        } catch (IOException e) {
            problem.accept("could not read the cave map now: " + file, e);
            CaveRegion r = new CaveRegion(rx, rz);
            r.unread = true;
            return r;
        }
    }

    private static void aside(Path file) {
        try {
            Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            // if it cannot be moved, the next save writes over it
        }
    }

    /** Regions only looked at from afar. Moving the height would read them all again; they go away when memory is short. */
    private final Map<Long, SoftReference<CaveRegion>> glanced = new HashMap<>();

    /** Just to look: takes nobody's place in memory. Null if never visited. */
    private CaveRegion look(int rx, int rz) {
        CaveRegion r = peek(rx, rz);
        if (r != null || !knows(rx, rz)) return r;
        var kept = glanced.get(key(rx, rz));
        if (kept != null && (r = kept.get()) != null) return r;
        try {
            r = RegionFile.readCaves(file(rx, rz), rx, rz, blocks, biomes);
            glanced.put(key(rx, rz), new SoftReference<>(r));
            return r;
        } catch (IOException e) {
            return null;
        }
    }

    private boolean knows(int rx, int rz) {
        if (onDisk == null) {
            onDisk = new HashSet<>();
            try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "r.*.bin")) {
                for (Path f : files) {
                    String[] p = f.getFileName().toString().split("\\.");
                    try {
                        if (p.length == 4) onDisk.add(key(Integer.parseInt(p[1]), Integer.parseInt(p[2])));
                    } catch (NumberFormatException e) {
                        // not one of our files
                    }
                }
            } catch (IOException e) {
                // folder does not exist yet
            }
        }
        return peek(rx, rz) != null || onDisk.contains(key(rx, rz));
    }

    private void letGo() {
        CaveRegion oldest = null, safe = null;
        for (CaveRegion r : open.values()) if (oldest == null || r.lastUse < oldest.lastUse) oldest = r;
        save(oldest);
        if (!oldest.dirty) safe = oldest;
        else for (CaveRegion r : open.values()) if (!r.dirty && (safe == null || r.lastUse < safe.lastUse)) safe = r;
        if (safe == null) {
            if (open.size() < 2 * max) return;
            safe = oldest;
        }
        open.remove(key(safe.rx, safe.rz));
    }

    private void save(CaveRegion r) {
        if (!r.dirty) return;
        Path file = file(r.rx, r.rz);
        try {
            if (r.unread && !caughtUp(r, file)) return;
            RegionFile.writeCaves(file, r, blocks, biomes);
            r.dirty = false;
            if (onDisk != null) onDisk.add(key(r.rx, r.rz));
        } catch (IOException e) {
            problem.accept("could not save the cave map to " + file, e);
        }
    }

    /** Tries again to read what did not open before, and merges what was seen since. */
    private boolean caughtUp(CaveRegion r, Path file) {
        try {
            CaveRegion old = RegionFile.readCaves(file, r.rx, r.rz, blocks, biomes);
            for (int s = 0; s < old.chunks.length; s++) if (old.chunks[s] != null) for (int b = 0; b < old.chunks[s].n; b++) {
                long[] was = old.chunks[s].parts[b], now = r.chunk(s).part(old.chunks[s].bands[b]);
                for (int i = 0; i < 256; i++) if (now[i] == 0) now[i] = was[i];
            }
        } catch (NoSuchFileException e) {
            // gone: nothing to keep
        } catch (BrokenFileException e) {
            aside(file);
        } catch (IOException e) {
            return false;
        }
        r.unread = false;
        return true;
    }

    public void saveOne() {
        CaveRegion next = null;
        for (CaveRegion r : open.values()) if (r.dirty && (next == null || r.savedAt < next.savedAt)) next = r;
        if (next == null) return;
        next.savedAt = ++clock;
        save(next);
    }

    public void close() {
        for (CaveRegion r : open.values()) save(r);
        open.clear();
    }

    /** Takes what was just walked. @return the chunks to paint again, as packed (x, z) pairs */
    public List<int[]> accept(List<Floors> all) { return accept(List.of(), all); }

    /** @param gone floors that stopped existing, as {x, y, z}; what is still there comes again in {@code all} */
    public List<int[]> accept(List<int[]> gone, List<Floors> all) {
        Set<Long> touched = new HashSet<>();
        for (int[] g : gone) {
            int cx = g[0] >> 4, cz = g[2] >> 4;
            if (known(cx >> 5, cz >> 5) != null && get(cx >> 5, cz >> 5).drop(CaveRegion.slot(cx, cz), (g[2] & 15) << 4 | g[0] & 15, g[1])) touch(touched, cx, cz, g[0] & 15, g[2] & 15);
        }
        for (Floors f : all) {
            CaveRegion r = get(f.cx >> 5, f.cz >> 5);
            int slot = CaveRegion.slot(f.cx, f.cz);
            for (int i = 0; i < 256; i++) {
                if (f.columns[i] == 0 || !r.put(slot, i, f.columns[i])) continue;
                touch(touched, f.cx, f.cz, i & 15, i >> 4);
            }
        }
        List<int[]> out = new ArrayList<>(touched.size());
        for (long k : touched) out.add(new int[] {(int) (k >> 32), (int) k});
        return out;
    }

    /** Shading and the rock around the floor reach the neighbors. */
    private static void touch(Set<Long> touched, int cx, int cz, int x, int z) {
        for (int dz = z < EDGE ? -1 : 0; dz <= (z >= 16 - EDGE ? 1 : 0); dz++) for (int dx = x < EDGE ? -1 : 0; dx <= (x >= 16 - EDGE ? 1 : 0); dx++) touched.add(key(cx + dx, cz + dz));
    }

    /** The height of the floor seen here from this height, or null. */
    public Integer heightAt(int x, int z, int height) {
        CaveRegion r = look(x >> 9, z >> 9);
        CaveRegion.Chunk chunk = r == null ? null : r.chunks[CaveRegion.slot(x >> 4, z >> 4)];
        long c = chunk == null ? 0 : chunk.nearest((z & 15) << 4 | x & 15, height);
        return c == 0 ? null : Column.y(c);
    }

    /** How much floor there is at each height, in steps of 4 blocks from {@code low}, in this area. From very far, only what is in memory counts. */
    public int[] depths(int x0, int z0, int x1, int z1, int low, int steps) {
        int[] out = new int[Math.max(0, steps)];
        boolean few = ((x1 >> 9) - (x0 >> 9) + 1L) * ((z1 >> 9) - (z0 >> 9) + 1L) <= 9;
        for (int rz = z0 >> 9; rz <= z1 >> 9; rz++) for (int rx = x0 >> 9; rx <= x1 >> 9; rx++) {
            CaveRegion r = few ? look(rx, rz) : peek(rx, rz);
            if (r == null) continue;
            for (CaveRegion.Chunk k : r.chunks) if (k != null) for (int b = 0; b < k.n; b++) for (long c : k.parts[b]) {
                int i = c == 0 ? -1 : Column.y(c) - low >> 2;
                if (i >= 0 && i < steps) out[i]++;
            }
        }
        return out;
    }

    private final long[] window = new long[(16 + 2 * EDGE) * (16 + 2 * EDGE)];

    /** Gathers the floors of a chunk and of the rim around it. @return false if there is none */
    private boolean gather(int cx, int cz, int height, java.util.function.LongFunction<CaveRegion> regions) {
        int wide = 16 + 2 * EDGE;
        boolean any = false;
        Arrays.fill(window, 0);
        for (int dz = -1; dz < 2; dz++) for (int dx = -1; dx < 2; dx++) {
            int ox = cx + dx, oz = cz + dz, slot = CaveRegion.slot(ox, oz);
            CaveRegion r = regions.apply(key(ox >> 5, oz >> 5));
            CaveRegion.Chunk from = r == null ? null : r.chunks[slot];
            if (from == null) continue;
            for (int z = dz < 0 ? 16 - EDGE : 0; z < (dz > 0 ? EDGE : 16); z++) for (int x = dx < 0 ? 16 - EDGE : 0; x < (dx > 0 ? EDGE : 16); x++) {
                long c = from.nearest(z << 4 | x, height);
                if (c == 0) continue;
                window[(z + dz * 16 + EDGE) * wide + x + dx * 16 + EDGE] = c;
                any = true;
            }
        }
        return any;
    }

    private void chunk(int height, int[] out, int at, int stride) {
        int wide = 16 + 2 * EDGE;
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int w = (z + EDGE) * wide + x + EDGE, to = at + z * stride + x;
            long c = window[w];
            if (c != 0) {
                int y = Column.y(c), rgb = Shade.tint(c, colors), light = Column.water(c) > 0 ? 256 : Shade.slope(y, window[w - wide], window[w - 1]);
                out[to] = fade((rgb >> 16) * light >> 8, (rgb >> 8 & 255) * light >> 8, (rgb & 255) * light >> 8, CLEAR[Math.min(CLEAR.length - 1, Math.abs(y - height))]);
                continue;
            }
            int near = 100, by = 0;
            for (int dz = -EDGE; dz <= EDGE; dz++) for (int dx = -EDGE; dx <= EDGE; dx++) {
                int d = dx * dx + dz * dz;
                if (d >= near || window[w + dz * wide + dx] == 0) continue;
                near = d;
                by = Column.y(window[w + dz * wide + dx]);
            }
            int rock = near <= 1 ? 1 : near <= 5 ? 2 : near <= 13 ? 3 : 0;
            out[to] = rock == 0 ? 0 : fade(ROCK[rock] >> 16, ROCK[rock] >> 8 & 255, ROCK[rock] & 255, CLEAR[Math.min(CLEAR.length - 1, Math.abs(by - height))]);
        }
    }

    private static int fade(int r, int g, int b, int k) {
        r = Math.min(255, r) * k + NIGHT_R * (256 - k) >> 8;
        g = Math.min(255, g) * k + NIGHT_G * (256 - k) >> 8;
        b = Math.min(255, b) * k + NIGHT_B * (256 - k) >> 8;
        return 0xff000000 | b << 16 | g << 8 | r;
    }

    /** One chunk seen from this height; pixels are null where there is no cave. */
    public Atlas.Patch paint(int cx, int cz, int height) {
        int[] out = null;
        if (gather(cx, cz, height, k -> known((int) (k >> 32), (int) k))) chunk(height, out = new int[256], 0, 16);
        return new Atlas.Patch(cx << 4, cz << 4, 16, 16, out);
    }

    private CaveRegion known(int rx, int rz) { return knows(rx, rz) ? get(rx, rz) : null; }

    private final int[] near = new int[SIZE * SIZE];

    /** The world map tiles, with this height in the light. */
    public Painter at(int height) {
        return new Painter() {
            @Override public int[] paint(int level, int tx, int tz) {
                int across = 1 << level, side = Tiles.side(level);
                int[] out = null;
                for (int dz = 0; dz < across; dz++) for (int dx = 0; dx < across; dx++) {
                    int rx = (tx << level) + dx, rz = (tz << level) + dz;
                    if (!knows(rx, rz)) continue;
                    if (out == null) out = new int[SIZE * SIZE];
                    region(level, rx, rz, height, out, SIZE, dx * side, dz * side);
                }
                return out;
            }

            @Override public int[] paintRegion(int level, int rx, int rz) {
                int side = Tiles.side(level);
                int[] out = new int[side * side];
                return knows(rx, rz) && region(level, rx, rz, height, out, side, 0, 0) ? out : null;
            }
        };
    }

    private boolean region(int level, int rx, int rz, int height, int[] out, int stride, int x0, int z0) {
        CaveRegion r = look(rx, rz);
        if (r == null) return false;
        Arrays.fill(near, 0);
        for (int cz = 0; cz < 32; cz++) for (int cx = 0; cx < 32; cx++)
            if (gather((rx << 5) + cx, (rz << 5) + cz, height, k -> k == key(rx, rz) ? r : open.get(k))) chunk(height, near, (cz * SIZE + cx) * 16, SIZE);
        Tiles.shrink(near, SIZE, level, out, stride, x0, z0);
        return true;
    }

    public int size() { return open.size(); }
}
