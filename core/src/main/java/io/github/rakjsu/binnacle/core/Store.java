package io.github.rakjsu.binnacle.core;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/** The regions of a dimension: a few in memory, the rest on disk. Only the map thread touches this. */
public final class Store {
    private final Path dir;
    private final Names blocks, biomes;
    private final int max;
    private final BiConsumer<String, Exception> problem;
    private final Map<Long, Region> open = new HashMap<>();
    private Set<Long> onDisk;
    private Region last;
    private long clock;

    /** @param problem receives what went wrong on disk; the map goes on anyway */
    public Store(Path dir, Names blocks, Names biomes, int max, BiConsumer<String, Exception> problem) {
        this.dir = dir;
        this.blocks = blocks;
        this.biomes = biomes;
        this.max = max;
        this.problem = problem;
    }

    private static long key(int rx, int rz) { return (long) rx << 32 | rz & 0xffffffffL; }

    /** The region, if already in memory. */
    public Region peek(int rx, int rz) {
        if (last != null && last.rx == rx && last.rz == rz) return last;
        return open.get(key(rx, rz));
    }

    public Region get(int rx, int rz) {
        Region r = peek(rx, rz);
        if (r == null) {
            for (int i = open.size(); i >= max; i--) letGo();
            r = load(rx, rz);
            open.put(key(rx, rz), r);
        }
        r.lastUse = ++clock;
        return last = r;
    }

    private Region load(int rx, int rz) {
        Path file = file(rx, rz);
        try {
            SafeFile.recover(file);
            return RegionFile.read(file, rx, rz, blocks, biomes);
        } catch (NoSuchFileException e) {
            return new Region(rx, rz);
        } catch (BrokenFileException e) {
            problem.accept("map damaged, set aside: " + file, e);
            aside(file);
            return new Region(rx, rz);
        } catch (IOException e) {
            problem.accept("could not read the map now: " + file, e);
            Region r = new Region(rx, rz);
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

    /** Tries again to read what did not open before, and merges what was seen since. @return whether it may be saved now */
    private boolean caughtUp(Region r) {
        if (!r.unread) return true;
        Path file = file(r.rx, r.rz);
        try {
            Region old = RegionFile.read(file, r.rx, r.rz, blocks, biomes);
            for (int i = 0; i < r.columns.length; i++) if (r.columns[i] == 0) r.columns[i] = old.columns[i];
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

    /** Just to look: comes from memory or disk, and takes nobody's place. Null if never visited. */
    Region look(int rx, int rz) {
        Region r = peek(rx, rz);
        if (r != null) return r;
        try {
            return RegionFile.read(file(rx, rz), rx, rz, blocks, biomes);
        } catch (IOException e) {
            return null;        // get handles damaged files, when the player goes there
        }
    }

    Mini lookSmall(int rx, int rz) {
        Region r = peek(rx, rz);
        if (r != null) return Mini.of(r);
        try {
            return RegionFile.readSmall(file(rx, rz), rx, rz, blocks, biomes);
        } catch (IOException e) {
            return null;
        }
    }

    /** Does this region exist, in memory or on disk? The folder is read once; after that, each save notes itself. */
    boolean knows(int rx, int rz) {
        if (onDisk == null) onDisk = list();
        return peek(rx, rz) != null || onDisk.contains(key(rx, rz));
    }

    private Set<Long> list() {
        Set<Long> all = new HashSet<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "r.*.bin")) {
            for (Path f : files) {
                String[] p = f.getFileName().toString().split("\\.");
                try {
                    if (p.length == 4) all.add(key(Integer.parseInt(p[1]), Integer.parseInt(p[2])));
                } catch (NumberFormatException e) {
                    // not one of our files
                }
            }
        } catch (IOException e) {
            // folder does not exist yet
        }
        return all;
    }

    /** Makes room for another region. One that could not be saved stays, waiting for the disk to return, up to twice the limit. */
    private void letGo() {
        Region oldest = null, safe = null;
        for (Region r : open.values()) if (oldest == null || r.lastUse < oldest.lastUse) oldest = r;
        save(oldest);
        if (!oldest.dirty) safe = oldest;
        else for (Region r : open.values()) if (!r.dirty && (safe == null || r.lastUse < safe.lastUse)) safe = r;
        if (safe == null) {
            if (open.size() < 2 * max) return;
            safe = oldest;
        }
        open.remove(key(safe.rx, safe.rz));
        if (last == safe) last = null;
    }

    private Path file(int rx, int rz) { return dir.resolve("r." + rx + "." + rz + ".bin"); }

    private void save(Region r) {
        if (!r.dirty || !caughtUp(r)) return;
        try {
            RegionFile.write(file(r.rx, r.rz), r, blocks, biomes);
            r.dirty = false;
            if (onDisk != null) onDisk.add(key(r.rx, r.rz));
        } catch (IOException e) {
            problem.accept("could not save the map to " + file(r.rx, r.rz), e);
        }
    }

    /** Saves just one region, the one waiting longest. Called now and then, it spreads the work instead of saving all at once. */
    public void saveOne() {
        Region next = null;
        for (Region r : open.values()) if (r.dirty && (next == null || r.savedAt < next.savedAt)) next = r;
        if (next == null) return;
        next.savedAt = ++clock;       // even if the disk refuses: the turn passes on
        save(next);
    }

    public void saveDirty() { for (Region r : open.values()) save(r); }

    public void close() {
        saveDirty();
        open.clear();
        last = null;
    }

    public int size() { return open.size(); }
}
