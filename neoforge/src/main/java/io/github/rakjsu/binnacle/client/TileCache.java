package io.github.rakjsu.binnacle.client;

import io.github.rakjsu.binnacle.core.Atlas;
import io.github.rakjsu.binnacle.core.Painter;
import io.github.rakjsu.binnacle.core.Tiles;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.world.level.ChunkPos;

/** The world map tiles on the GPU. Never more than {@link #MAX}: drops the one unseen the longest. */
final class TileCache implements AutoCloseable {
    /** 48 tiles of 1 MB. With the minimap, 49 MB: under the 64 the mod allows itself. */
    static final int MAX = 48;
    private static final int AT_ONCE = 3;
    private static final long REPAINT = 2_000_000_000L;

    private static final class Tile {
        final int level, tx, tz;
        MapTexture texture;       // null until it arrives, and forever where nothing was visited
        boolean asked, stale;
        /** Regions changed since the last paint. */
        final LongOpenHashSet changed = new LongOpenHashSet();
        long lastSeen, paintedAt;

        Tile(int level, int tx, int tz) {
            this.level = level;
            this.tx = tx;
            this.tz = tz;
        }
    }

    /** A painted square: the whole tile, or the piece for one region. */
    private record Part(int x, int y, int side, int[] dots) {}
    private record Painted(Tile tile, List<Part> parts, int revision) {}

    private final MapSession session;
    private final Long2ObjectOpenHashMap<Tile> tiles = new Long2ObjectOpenHashMap<>();
    private final ConcurrentLinkedQueue<Painted> ready = new ConcurrentLinkedQueue<>();
    private final Supplier<Function<Atlas, Painter>> painter;
    /** Caves are repainted sooner: they grow under the player's feet, and are cheap. */
    private final long repaint;
    private int asking, textures, revision;
    private long frame;
    private volatile boolean closed;

    /** @param painter who paints now: the surface, or the caves at the height chosen at that moment */
    TileCache(MapSession session, boolean caves, Supplier<Function<Atlas, Painter>> painter) {
        this.session = session;
        this.painter = painter;
        repaint = caves ? REPAINT / 8 : REPAINT;
        revision = session.revision();
    }

    private static long key(int level, int tx, int tz) { return (long) level << 58 | (tx & 0x1fffffffL) << 29 | tz & 0x1fffffffL; }

    /** Once per frame, before drawing: sends to the GPU what is ready. */
    void frame() {
        frame++;
        if (revision != session.revision()) {
            revision = session.revision();
            for (Tile t : tiles.values()) t.stale = true;
        }
        Painted p = ready.poll();       // one per frame: each is 1 MB
        if (p == null) return;
        asking--;
        Tile t = p.tile;
        t.asked = false;
        t.stale |= p.revision != revision;
        t.paintedAt = System.nanoTime();
        if (p.parts.isEmpty() || tiles.get(key(t.level, t.tx, t.tz)) != t) return;
        if (t.texture == null) {
            if (textures >= MAX && !letGo()) {
                t.stale = true;       // every slot is in view: try again when one frees up
                return;
            }
            t.texture = new MapTexture(true, 0, false);
            textures++;
        }
        for (Part part : p.parts) t.texture.upload(part.x, part.y, part.side, part.side, part.dots);
    }

    /** This tile's texture, or zero. Asks for painting if missing. @param want false: only use it if already here */
    int texture(int level, int tx, int tz, boolean smooth, boolean want) {
        long key = key(level, tx, tz);
        Tile t = tiles.get(key);
        if (t == null) {
            if (!want) return 0;
            tiles.put(key, t = new Tile(level, tx, tz));
            t.stale = true;
        }
        if (want) {
            t.lastSeen = frame;
            if ((t.stale || !t.changed.isEmpty()) && !t.asked && asking < AT_ONCE && (t.paintedAt == 0 || System.nanoTime() - t.paintedAt > repaint)) ask(t);
        }
        if (t.texture == null) return 0;
        t.texture.smooth(smooth);
        return t.texture.getId();
    }

    private void ask(Tile t) {
        long[] some = t.stale || t.texture == null ? null : t.changed.toLongArray();
        t.asked = true;
        t.stale = false;
        t.changed.clear();
        asking++;
        int now = revision, side = Tiles.side(t.level);
        Function<Atlas, Painter> who = painter.get();
        session.ask(a -> {
            if (closed) return List.<Part>of();       // nobody is looking any more: leave the map thread to who is
            Painter by = who.apply(a);
            List<Part> parts = new ArrayList<>();
            if (some == null) {
                int[] all = by.paint(t.level, t.tx, t.tz);
                if (all != null) parts.add(new Part(0, 0, Tiles.SIZE, all));
            } else for (long r : some) {
                int rx = ChunkPos.getX(r), rz = ChunkPos.getZ(r);
                int[] one = by.paintRegion(t.level, rx, rz);
                if (one != null) parts.add(new Part((rx - (t.tx << t.level)) * side, (rz - (t.tz << t.level)) * side, side, one));
            }
            return parts;
        }).whenComplete((parts, why) -> ready.add(new Painted(t, parts == null ? List.of() : parts, now)));
    }

    /** The player moved or someone built: the near level takes the patch; far ones are repainted shortly. */
    void accept(Atlas.Patch p) {
        for (int level = 0; level < Tiles.LEVELS; level++) {
            Tile t = tiles.get(key(level, p.x() >> 9 + level, p.z() >> 9 + level));
            if (t == null) continue;
            if (level == 0 && t.texture != null) t.texture.upload(p.x() & 511, p.z() & 511, p.w(), p.h(), p.pixels());
            // a paint asked before this patch is still coming, and would overwrite it
            if (level > 0 || t.texture == null || t.asked) t.changed.add(ChunkPos.asLong(p.x() >> 9, p.z() >> 9));
        }
    }

    /** Another height was chosen: all of it is painted again, and what is there stays until then. */
    void again() { for (Tile t : tiles.values()) { t.stale = true; t.paintedAt = 0; } }

    /** Something new in this region. */
    void touch(int rx, int rz) {
        for (int level = 0; level < Tiles.LEVELS; level++) {
            Tile t = tiles.get(key(level, rx >> level, rz >> level));
            if (t != null) t.changed.add(ChunkPos.asLong(rx, rz));
        }
    }

    private boolean letGo() {
        Tile old = null;
        for (Tile t : tiles.values()) if (t.texture != null && t.lastSeen < frame - 1 && (old == null || t.lastSeen < old.lastSeen)) old = t;
        if (old == null) return false;
        old.texture.close();
        old.texture = null;
        textures--;
        tiles.remove(key(old.level, old.tx, old.tz));
        return true;
    }

    int textures() { return textures; }
    boolean idle() { return asking == 0 && ready.isEmpty(); }

    @Override public void close() {
        if (closed) return;
        closed = true;
        for (Tile t : tiles.values()) if (t.texture != null) t.texture.close();
        tiles.clear();
        textures = 0;
    }
}
