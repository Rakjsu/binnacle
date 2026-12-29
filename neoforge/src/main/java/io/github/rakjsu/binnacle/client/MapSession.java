package io.github.rakjsu.binnacle.client;

import io.github.rakjsu.binnacle.Binnacle;
import io.github.rakjsu.binnacle.core.Atlas;
import io.github.rakjsu.binnacle.core.Caves;
import io.github.rakjsu.binnacle.core.Colors;
import io.github.rakjsu.binnacle.core.Column;
import io.github.rakjsu.binnacle.core.Dirty;
import io.github.rakjsu.binnacle.core.Names;
import io.github.rakjsu.binnacle.core.Store;
import io.github.rakjsu.binnacle.land.LandView;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;

/**
* The map of the player's dimension. The game thread reads chunks on a time budget; all the rest (apply, paint, save) belongs to the
* map thread, the only one that touches the regions.
 */
public final class MapSession {
    /** How much of each tick reading may take. */
    private static final long BUDGET = 500_000, CAVE_SHARE = 150_000, UPLOAD = 1_000_000;
    private static final int SETTLE = 10, SAVE_EVERY = 100, OPEN_REGIONS = 9;

    private static final Names BLOCKS = new Names(Column.MAX_BLOCK), BIOMES = new Names(Column.MAX_BIOME);
    private static final Colors COLORS = new Colors();
    private static final ExecutorService THREAD = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "binnacle");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });
    /** Jobs handed to the map thread and not done yet. */
    private static final AtomicInteger BUSY = new AtomicInteger();
    private static MapSession current;
    /** The game is closing. After the notice it still runs some ticks with the world open; the map is done. */
    private static boolean closing;

    private record Read(int cx, int cz, long[] mask, long[] columns) {}

    private final ClientLevel level;
    private final Path dir;
    private final BlockLook look;
    private final Scanner scanner;
    private final Atlas atlas;
    private final LongLinkedOpenHashSet waiting = new LongLinkedOpenHashSet();
    private final Dirty dirty = new Dirty();
    /** Chunks already read, waiting for a new block colour: without it they would show grey for a moment. */
    private final ArrayDeque<Read> held = new ArrayDeque<>();
    private final ConcurrentLinkedQueue<Atlas.Patch> fresh = new ConcurrentLinkedQueue<>();
    /** The chunk left half read last tick, and the row where it stopped. */
    private Read half;
    private int row;
    private long clock;
    private long nanos, worst, worstAt, worstColour, worstPick, worstRead, over, chunks, again, painted, shown;
    private MiniTexture mini;
    private TileCache tiles;
    private boolean deepTiles;
    // --- caves
    private final Caves caves;
    private final Delver delver;
    /** Floors already walked, waiting for the colour of a new block. */
    private List<Caves.Floors> walked;
    /** @param aim which view it was painted for: another height makes it useless */
    private record Deep(Atlas.Patch patch, int aim) {}
    private final ConcurrentLinkedQueue<Deep> deep = new ConcurrentLinkedQueue<>();
    private volatile int aim;
    /** Floors that a changed block did away with. */
    private List<int[]> gone = new ArrayList<>();
    /** Regions where a cave grew, for the world map. */
    private final ConcurrentLinkedQueue<Long> grown = new ConcurrentLinkedQueue<>();
    private boolean under, disturbed;
    private int underFor, height, walkX, walkY, walkZ;
    private long walkedAt = -1000, rounds;
    /** Goes up when colours change: all that is on screen is painted again. */
    private int revision;

    private MapSession(ClientLevel level) {
        this.level = level;
        dir = folder(level);
        look = new BlockLook(BLOCKS, BIOMES, COLORS);
        scanner = new Scanner(level, look);
        Marks.open(dir.getParent());
        atlas = new Atlas(new Store(dir, BLOCKS, BIOMES, OPEN_REGIONS, Binnacle.LOG::warn), COLORS);
        caves = new Caves(dir.resolve("caves"), BLOCKS, BIOMES, COLORS, OPEN_REGIONS, Binnacle.LOG::warn);
        delver = new Delver(level, look);
    }

    /** The world, not just the address: one address may hold several, and a folder name may return with another world. */
    private static Path folder(ClientLevel level) {
        Minecraft mc = Minecraft.getInstance();
        ServerData server = mc.getCurrentServer();
        String world = mc.getSingleplayerServer() != null ? "local_" + mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).normalize().getFileName()
            : "server_" + (server == null ? "unknown" : server.ip);
        return FMLPaths.GAMEDIR.get().resolve(Binnacle.ID).resolve(safe(world) + "_" + Long.toHexString(level.getBiomeManager().biomeZoomSeed))
            .resolve(safe(level.dimension().location().toString()));
    }

    private static String safe(String name) { return name.replaceAll("[^\\p{L}\\p{N}._-]", "_"); }

    /** The session for this world; replaced if the player changed world or dimension. */
    public static MapSession of(ClientLevel level) {
        if (current == null || current.level != level) {
            closeCurrent();
            current = new MapSession(level);
        }
        return current;
    }

    public static MapSession current() { return current; }

    /** A chunk of the player's world arrived; those from other mods' parallel worlds do not matter. */
    public static void chunkCame(ClientLevel level, LevelChunk chunk) {
        if (!closing && level == Minecraft.getInstance().level) of(level).chunkCame(chunk);
    }

    private void chunkCame(LevelChunk chunk) {
        dirty.forget(chunk.getPos().x, chunk.getPos().z);
        if (half != null && half.cx == chunk.getPos().x && half.cz == chunk.getPos().z) half = null;
        waiting.add(chunk.getPos().toLong());
    }

    public static void chunkLeft(ClientLevel level, ChunkPos pos) {
        if (current == null || current.level != level) return;
        current.waiting.remove(pos.toLong());
        current.dirty.forget(pos.x, pos.z);
    }

    public static void blockChanged(LevelChunk chunk, BlockPos pos, BlockState before, BlockState after) {
        MapSession s = current;
        if (s == null || s.level != chunk.getLevel()) return;
        if (s.inCave() && s.delver.concerns(pos)) for (int y : s.delver.lost(pos, before, after)) {
            s.disturbed = true;
            s.gone.add(new int[] {pos.getX(), y, pos.getZ()});
        }
        if (s.waiting.contains(chunk.getPos().toLong())) return;
        if (s.scanner.shows(chunk, pos, before, after)) s.dirty.mark(pos.getX(), pos.getZ(), s.clock);
    }

    public static void texturesChanged() {
        COLORS.forget();
        BlockLook.warmUp(BLOCKS, BIOMES, COLORS);
        for (Class<?> c : new Class<?>[] {Scanner.class, Read.class, Dirty.class, Column.class, Atlas.class, Atlas.Patch.class, Store.class, Delver.class, Caves.class, Caves.Floors.class}) load(c);
        Minimap.forgetTexts();
        if (current == null) return;
        current.look.forget();
        current.revision++;
    }

    /** Loading a class costs more than reading a chunk; let it happen on the loading screen. */
    private static void load(Class<?> c) {
        try {
            Class.forName(c.getName(), true, c.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
    }

    public static void tick() {
        if (closing) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            closeCurrent();
            Marks.close();
            Creatures.close();
            LandView.forget();
            Sharing.forget();
        } else {
            of(level).work();
            LocalPlayer p = Minecraft.getInstance().player;
            if (p != null) {
                Marks.tick(p);
                Sharing.tick();
                Creatures.tick(level, p);
            }
        }
    }

    private void work() {
        clock++;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) feel(p);
        // the caves have their own share of the same time
        long start = System.nanoTime(), end = start + BUDGET, until = inCave() ? end - CAVE_SHARE : end;
        look.colourUntil(until);
        long coloured = System.nanoTime() - start;
        long picked = 0;
        while (System.nanoTime() < until && (half != null || (half = next()) != null)) {
            if (picked == 0) picked = System.nanoTime() - start;
            LevelChunk chunk = level.getChunkSource().getChunkNow(half.cx, half.cz);
            if (chunk == null) { half = null; continue; }
            row = scanner.read(chunk, half.mask, half.columns, row, until);
            if (row < 16) break;
            held.add(half);
            if (half.mask == null) chunks++; else again++;
            half = null;
        }
        long read = System.nanoTime() - start;
        if (look.colourUntil(until)) while (!held.isEmpty()) {
            Read r = held.poll();
            run(() -> fresh.addAll(atlas.accept(r.cx, r.cz, r.columns)));
        }
        if (inCave() && !p.noPhysics) walk(p, end);
        else {
            delver.stop();
            walked = null;
            gone.clear();
        }
        long took = System.nanoTime() - start;
        nanos += took;
        if (took > worst) { worst = took; worstAt = clock; worstColour = coloured; worstPick = picked; worstRead = read; }
        if (took > 2 * BUDGET) over++;
        if (!COLORS.missing.isEmpty()) look.colourMissing(level.registryAccess().registryOrThrow(Registries.BIOME), System.nanoTime() + BUDGET);
        if (COLORS.missing.isEmpty() && look.arrived()) revision++;
        show();
        if (clock % SAVE_EVERY == 0) run(() -> {
            atlas.store.saveOne();
            caves.saveOne();
        });
    }

    /** Is the player underground? A house and a treetop are not enough, and going in and out of the entrance does not make the map blink. */
    private void feel(LocalPlayer p) {
        int x = p.getBlockX(), y = p.getBlockY(), z = p.getBlockZ();
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return;
        boolean in, out;
        if (level.dimensionType().hasSkyLight()) {
            int light = level.getBrightness(LightLayer.SKY, p.blockPosition().above()), above = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) - y;
            in = light <= 3 && above >= 8;
            out = light >= 8 || above < 6;
        } else {
            int above = scanner.seen(chunk, x, z) - y;
            in = above >= 6;
            out = above < 2;
        }
        underFor = (under ? out : in) ? underFor + 1 : 0;
        if (underFor < 15) return;
        under = !under;
        underFor = 0;
        walkedAt = -1000;
    }

    /** Is the map showing the caves around the player? */
    public boolean inCave() { return under && Settings.CAVES.get() && LandView.caves; }

    private void walk(LocalPlayer p, long until) {
        if (walked == null) {
            if (!delver.running()) {
                int x = p.getBlockX(), y = p.getBlockY(), z = p.getBlockZ();
                boolean moved = Math.abs(x - walkX) + Math.abs(z - walkZ) >= 4 || Math.abs(y - walkY) >= 2;
                if (!moved && !(disturbed && clock - walkedAt > 10) && clock - walkedAt < 100) return;
                walkX = x;
                walkY = y;
                walkZ = z;
                walkedAt = clock;
                disturbed = false;
                delver.start(x, y, z);
            }
            if (!delver.running() || !delver.step(until)) return;
            walked = delver.take();
            rounds++;
        }
        if (!look.colourUntil(until)) return;
        List<Caves.Floors> all = walked;
        walked = null;
        List<int[]> lost = gone;
        gone = new ArrayList<>();
        int from = height, view = aim;
        run(() -> {
            for (int[] c : caves.accept(lost, all)) {
                deep.add(new Deep(caves.paint(c[0], c[1], from), view));
                grown.add(ChunkPos.asLong(c[0] >> 5, c[1] >> 5));
            }
        });
    }

    private boolean showed;

    /** Sends ready patches to the GPU, also with a deadline, and asks for what came into minimap range. */
    private void show() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        long start = System.nanoTime();
        boolean cave = inCave();
        if (cave && Math.abs(p.getBlockY() - 1 - height) >= 3) {
            height = p.getBlockY() - 1;
            aim++;
        }
        if (cave != showed) {
            showed = cave;
            aim++;
            if (cave) mini().clear();
        }
        long[] ask = mini().moveTo(p.getBlockX() >> 4, p.getBlockZ() >> 4, Objects.hash(revision, cave, cave ? height : 0));
        int from = height, view = aim;
        if (ask != null && cave) run(() -> { for (long key : ask) if (view == aim) deep.add(new Deep(caves.paint(ChunkPos.getX(key), ChunkPos.getZ(key), from), view)); });
        else if (ask != null) run(() -> { for (long key : ask) fresh.add(atlas.paint(ChunkPos.getX(key) << 4, ChunkPos.getZ(key) << 4, 16, 16)); });
        for (Atlas.Patch patch; System.nanoTime() - start < UPLOAD && (patch = fresh.poll()) != null; painted++) {
            if (tiles != null && !deepTiles) tiles.accept(patch);
            if (!cave) mini.accept(patch);
        }
        if (!cave) deep.clear();
        for (Deep d; System.nanoTime() - start < UPLOAD && (d = deep.poll()) != null; painted++) if (d.aim == aim) mini.accept(d.patch);
        for (Long r; (r = grown.poll()) != null; ) if (tiles != null && deepTiles) tiles.touch(ChunkPos.getX(r), ChunkPos.getZ(r));
        shown += System.nanoTime() - start;
    }

    /** The world map opened, or closed (null): it wants the patches too. */
    void open(TileCache tiles, boolean caves) {
        this.tiles = tiles;
        deepTiles = caves;
    }

    int revision() { return revision; }

    MiniTexture mini() { return mini == null ? mini = new MiniTexture() : mini; }

    /** What to read now: first what changed, then what arrived. */
    private Read next() {
        row = 0;
        Dirty.Job job = dirty.take(clock, SETTLE);
        if (job != null) return new Read(job.cx(), job.cz(), job.mask(), new long[256]);
        if (waiting.isEmpty()) return null;
        long key = waiting.removeFirstLong();
        return new Read(ChunkPos.getX(key), ChunkPos.getZ(key), null, new long[256]);
    }

    static void run(Runnable job) {
        if (THREAD.isShutdown()) return;
        BUSY.incrementAndGet();
        THREAD.execute(() -> {
            try {
                job.run();
            } catch (RuntimeException e) {
                Binnacle.LOG.error("the map thread hit an error, and carries on", e);
            } finally {
                BUSY.decrementAndGet();
            }
        });
    }

    /** Asks the map something, on its thread. */
    public <T> CompletableFuture<T> ask(Function<Atlas, T> question) { return CompletableFuture.supplyAsync(() -> question.apply(atlas), THREAD); }

    /** Another dimension of this world, only to look at. Its tiles read the disk and never write. */
    Atlas elsewhere(String dimension) { return new Atlas(new Store(folder(dimension), BLOCKS, BIOMES, 1, Binnacle.LOG::warn), COLORS); }

    private Path folder(String dimension) { return dir.resolveSibling(safe(dimension)); }

    /** Is there a map of this dimension? */
    boolean visited(String dimension) { return visited.computeIfAbsent(dimension, d -> Files.isDirectory(folder(d))); }

    /** Only going there changes the answer, and that starts another session. */
    private final Map<String, Boolean> visited = new HashMap<>();

    /** The middle of the most explored piece of that dimension, or null if there is none. */
    CompletableFuture<int[]> known(String dimension, Atlas there) {
        Path from = folder(dimension);
        return CompletableFuture.supplyAsync(() -> {
            int[] best = null;
            long most = 0;
            try (DirectoryStream<Path> files = Files.newDirectoryStream(from, "r.*.bin")) {
                for (Path f : files) {
                    String[] p = f.getFileName().toString().split("\\.");
                    long size = Files.size(f);
                    if (p.length != 4 || size <= most || !p[1].matches("-?\\d{1,6}") || !p[2].matches("-?\\d{1,6}")) continue;
                    most = size;
                    best = new int[] {Integer.parseInt(p[1]), Integer.parseInt(p[2])};
                }
            } catch (IOException e) {
                return null;        // never been there
            }
            return best == null ? null : there.middle(best[0], best[1]);
        }, THREAD);
    }

    Caves caves() { return caves; }

    /** Asks the caves something, on the map thread. */
    public <T> CompletableFuture<T> askCaves(Function<Caves, T> question) { return CompletableFuture.supplyAsync(() -> question.apply(caves), THREAD); }

    /** For tests: how many times the cave around was followed to the end, and whether all of it is on screen. */
    public long rounds() { return rounds; }
    public boolean caveIdle() { return !delver.running() && walked == null && deep.isEmpty() && BUSY.get() == 0 && look.settled(); }

    /** Has all that arrived been read? */
    public boolean idle() { return BUSY.get() == 0 && fresh.isEmpty() && COLORS.missing.isEmpty() && waiting.isEmpty() && dirty.isEmpty() && half == null && held.isEmpty() && look.settled(); }

    /** Has every arrived chunk been read? Unlike {@link #idle}, does not wait for the world to stop changing. */
    public boolean caughtUp() { return waiting.isEmpty() && half == null && held.isEmpty() && COLORS.missing.isEmpty() && look.settled(); }

    /** How many times a chunk was reread because a block changed. */
    public long rereads() { return again; }

    public String stats() {
        return String.format(java.util.Locale.ROOT, "%d chunks read, %d rereads, %d patches, %.1f us per chunk, %.3f ms per tick on average, %.2f ms worst (tick %d: colour by %.2f, pick by %.2f, read by %.2f), %d ticks over 1 ms, %.3f ms per tick sending to GPU, %d waiting, %s", chunks, again, painted,
            nanos / 1e3 / Math.max(1, chunks + again), nanos / 1e6 / Math.max(1, clock), worst / 1e6, worstAt, worstColour / 1e6, worstPick / 1e6, worstRead / 1e6, over, shown / 1e6 / Math.max(1, clock), waiting.size(), dir.getFileName());
    }

    private static void closeCurrent() {
        MapSession old = current;
        if (old == null) return;
        current = null;
        if (Boolean.getBoolean("binnacle.stats")) Binnacle.LOG.info("map closed: {}", old.stats());
        for (Read r : old.held) run(() -> old.atlas.accept(r.cx, r.cz, r.columns));      // colour is not saved to disk: no need to wait for it
        run(old.atlas.store::close);
        run(old.caves::close);
        if (old.mini != null) old.mini.close();
    }

    /** The game is closing: wait for the last save. */
    public static void shutdown() {
        closing = true;
        closeCurrent();
        THREAD.shutdown();
        try {
            if (!THREAD.awaitTermination(10, TimeUnit.SECONDS)) Binnacle.LOG.warn("the map did not finish saving in time");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
