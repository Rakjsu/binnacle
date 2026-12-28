package io.github.rakjsu.binnacle.land;

import io.github.rakjsu.binnacle.core.land.Land;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Messages between the map and the server. They are optional: if the other side lacks the mod, play goes on without them. */
public final class LandNet {
    public enum Paint { CLAIM, RELEASE, LOAD, UNLOAD }
    /** Why not everything asked for was done. */
    public enum Note { NONE, FULL_CLAIMS, FULL_LOADS, TAKEN, FAR, NOT_YOURS, UNKNOWN_NAME, ASLEEP }

    private static final int MOST = 256, PIECE = 2000;

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) { return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("binnacle", name)); }

    /** The server protects land. */
    public record Hello(boolean on) implements CustomPacketPayload {
        static final Type<Hello> TYPE = LandNet.type("land_hello");
        static final StreamCodec<ByteBuf, Hello> CODEC = ByteBufCodecs.BOOL.map(Hello::new, Hello::on);
        @Override public Type<Hello> type() { return TYPE; }
    }

    /** The player opened or closed Land mode. */
    public record Watch(boolean on) implements CustomPacketPayload {
        static final Type<Watch> TYPE = LandNet.type("land_watch");
        static final StreamCodec<ByteBuf, Watch> CODEC = ByteBufCodecs.BOOL.map(Watch::new, Watch::on);
        @Override public Type<Watch> type() { return TYPE; }
    }

    public record Stroke(int what, long[] chunks) implements CustomPacketPayload {
        static final Type<Stroke> TYPE = LandNet.type("land_stroke");
        static final StreamCodec<FriendlyByteBuf, Stroke> CODEC = StreamCodec.of((b, m) -> { b.writeVarInt(m.what); b.writeLongArray(m.chunks); }, b -> new Stroke(b.readVarInt(), b.readLongArray(null, MOST)));
        @Override public Type<Stroke> type() { return TYPE; }
    }

    public record Friend(String name, boolean add) implements CustomPacketPayload {
        static final Type<Friend> TYPE = LandNet.type("land_friend");
        static final StreamCodec<ByteBuf, Friend> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(40), Friend::name, ByteBufCodecs.BOOL, Friend::add, Friend::new);
        @Override public Type<Friend> type() { return TYPE; }
    }

    public record Doors(boolean open) implements CustomPacketPayload {
        static final Type<Doors> TYPE = LandNet.type("land_doors");
        static final StreamCodec<ByteBuf, Doors> CODEC = ByteBufCodecs.BOOL.map(Doors::new, Doors::open);
        @Override public Type<Doors> type() { return TYPE; }
    }

    /** The player's own data, and the note from the last request. */
    public record Mine(int claims, int mostClaims, int loads, int mostLoads, int reach, boolean open, List<String> friends, Note note) implements CustomPacketPayload {
        static final Mine NOTHING = new Mine(0, 0, 0, 0, 0, false, List.of(), Note.NONE);
        static final Type<Mine> TYPE = LandNet.type("land_mine");
        static final StreamCodec<FriendlyByteBuf, Mine> CODEC = StreamCodec.of((b, m) -> {
            b.writeVarInt(m.claims).writeVarInt(m.mostClaims).writeVarInt(m.loads).writeVarInt(m.mostLoads).writeVarInt(m.reach);
            b.writeBoolean(m.open);
            b.writeCollection(m.friends, FriendlyByteBuf::writeUtf);
            b.writeEnum(m.note);
        }, b -> new Mine(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readList(FriendlyByteBuf::readUtf), b.readEnum(Note.class)));
        @Override public Type<Mine> type() { return TYPE; }
    }

    public record Known(int number, UUID id, String name) {}

    public record People(List<Known> all) implements CustomPacketPayload {
        static final Type<People> TYPE = LandNet.type("land_people");
        static final StreamCodec<FriendlyByteBuf, People> CODEC = StreamCodec.of((b, m) -> b.writeCollection(m.all, (o, k) -> { o.writeVarInt(k.number); UUIDUtil.STREAM_CODEC.encode(o, k.id); o.writeUtf(k.name); }),
            b -> new People(b.readList(i -> new Known(i.readVarInt(), UUIDUtil.STREAM_CODEC.decode(i), i.readUtf()))));
        @Override public Type<People> type() { return TYPE; }
    }

    /** All the land in the dimension, in pieces. @param who the owner's number, with the last bit for "kept loaded" */
    public record Plots(boolean first, boolean last, long[] keys, int[] who) implements CustomPacketPayload {
        static final Type<Plots> TYPE = LandNet.type("land_plots");
        static final StreamCodec<FriendlyByteBuf, Plots> CODEC = StreamCodec.of((b, m) -> { b.writeBoolean(m.first).writeBoolean(m.last); b.writeLongArray(m.keys); b.writeVarIntArray(m.who); },
            b -> new Plots(b.readBoolean(), b.readBoolean(), b.readLongArray(), b.readVarIntArray()));
        @Override public Type<Plots> type() { return TYPE; }
    }

    /** Whether this server allows cave maps. */
    public record CaveRule(boolean on) implements CustomPacketPayload {
        static final Type<CaveRule> TYPE = LandNet.type("cave_rule");
        static final StreamCodec<ByteBuf, CaveRule> CODEC = ByteBufCodecs.BOOL.map(CaveRule::new, CaveRule::on);
        @Override public Type<CaveRule> type() { return TYPE; }
    }

    static void caves(ServerPlayer p) { if (p.connection.hasChannel(CaveRule.TYPE)) PacketDistributor.sendToPlayer(p, new CaveRule(LandRules.CAVES.get())); }

    /** One chunk changed. About 12 bytes. @param who the owner, or -1 if it became free */
    public record Change(int cx, int cz, int who, boolean loaded) implements CustomPacketPayload {
        static final Type<Change> TYPE = LandNet.type("land_change");
        static final StreamCodec<FriendlyByteBuf, Change> CODEC = StreamCodec.of((b, m) -> { b.writeVarInt(zig(m.cx)).writeVarInt(zig(m.cz)).writeVarInt(m.who + 1); b.writeBoolean(m.loaded); },
            b -> new Change(zag(b.readVarInt()), zag(b.readVarInt()), b.readVarInt() - 1, b.readBoolean()));
        private static int zig(int v) { return v << 1 ^ v >> 31; }
        private static int zag(int v) { return v >>> 1 ^ -(v & 1); }
        @Override public Type<Change> type() { return TYPE; }
    }

    /** Who has Land mode open, and in which dimension. Only they get updates. */
    private static final Map<UUID, ResourceKey<Level>> WATCHING = new HashMap<>();
    /** Each owner's number in this session: shorter than the name. */
    private static final Map<Land.Owner, Integer> NUMBERS = new LinkedHashMap<>();

    /** How many requests each player has left: refills one per tick, up to {@link #BURST}. No human gets close; a malicious program does. */
    private static final Map<UUID, long[]> PATIENCE = new HashMap<>();
    private static final int BURST = 40, WATCH_COST = 20;

    private LandNet() {}

    private static boolean patient(LandServer s, ServerPlayer p, int cost) {
        long now = s.server.getTickCount();
        long[] left = PATIENCE.computeIfAbsent(p.getUUID(), k -> new long[] {BURST, now});
        left[0] = Math.min(BURST, left[0] + now - left[1]);
        left[1] = now;
        if (left[0] < cost) return false;
        left[0] -= cost;
        return true;
    }

    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.playToClient(Hello.TYPE, Hello.CODEC, (m, c) -> LandView.on = m.on);
        r.playToClient(CaveRule.TYPE, CaveRule.CODEC, (m, c) -> LandView.caves = m.on);
        r.playToClient(Mine.TYPE, Mine.CODEC, (m, c) -> LandView.mine(m));
        r.playToClient(People.TYPE, People.CODEC, (m, c) -> LandView.people(m.all));
        r.playToClient(Plots.TYPE, Plots.CODEC, (m, c) -> LandView.plots(m));
        r.playToClient(Change.TYPE, Change.CODEC, (m, c) -> LandView.change(m));
        r.playToServer(Watch.TYPE, Watch.CODEC, (m, c) -> with(c, (s, p) -> watch(s, p, m.on)));
        r.playToServer(Stroke.TYPE, Stroke.CODEC, (m, c) -> with(c, (s, p) -> stroke(s, p, m)));
        r.playToServer(Friend.TYPE, Friend.CODEC, (m, c) -> with(c, (s, p) -> friend(s, p, m)));
        r.playToServer(Doors.TYPE, Doors.CODEC, (m, c) -> with(c, (s, p) -> {
            s.land.owner(p.getUUID()).open(m.open);
            s.changed();
            tellMine(s, p, Note.NONE);
        }));
    }

    private interface Job { void run(LandServer s, ServerPlayer p); }

    private static void with(IPayloadContext c, Job job) {
        LandServer s = LandServer.get();
        if (s != null && c.player() instanceof ServerPlayer p && s.land.owner(p.getUUID()) != null && patient(s, p, 1)) job.run(s, p);
    }

    static void hello(ServerPlayer p) { if (p.connection.hasChannel(Hello.TYPE)) PacketDistributor.sendToPlayer(p, new Hello(LandServer.get() != null)); }

    static void gone(UUID who) { WATCHING.remove(who); }

    static void left(UUID who) {
        gone(who);
        PATIENCE.remove(who);
    }

    static void close() {
        WATCHING.clear();
        NUMBERS.clear();
        PATIENCE.clear();
    }

    private static int number(Land.Owner o) { return NUMBERS.computeIfAbsent(o, k -> NUMBERS.size()); }

    private static void watch(LandServer s, ServerPlayer p, boolean on) {
        WATCHING.remove(p.getUUID());
        // a client without all the channels would break everyone else's updates
        if (!on || !hears(p) || !patient(s, p, WATCH_COST)) return;
        WATCHING.put(p.getUUID(), p.serverLevel().dimension());
        tellMine(s, p, Note.NONE);
        Land.Realm r = s.realm(p.serverLevel());
        PacketDistributor.sendToPlayer(p, new People(s.land.owners().stream().filter(o -> o.claims() > 0).map(o -> new Known(number(o), o.id(), o.name())).toList()));
        var all = new ArrayList<>(r.plots().entrySet());
        for (int from = 0; from == 0 || from < all.size(); from += PIECE) {
            var piece = all.subList(from, Math.min(all.size(), from + PIECE));
            PacketDistributor.sendToPlayer(p, new Plots(from == 0, from + PIECE >= all.size(), piece.stream().mapToLong(Map.Entry::getKey).toArray(),
                piece.stream().mapToInt(x -> number(x.getValue().owner()) << 1 | (x.getValue().loaded() ? 1 : 0)).toArray()));
        }
    }

    private static boolean hears(ServerPlayer p) { return p.connection.hasChannel(Change.TYPE) && p.connection.hasChannel(Plots.TYPE) && p.connection.hasChannel(People.TYPE) && p.connection.hasChannel(Mine.TYPE); }

    static void tellMine(LandServer s, ServerPlayer p, Note note) {
        if (!p.connection.hasChannel(Mine.TYPE)) return;
        Land.Owner o = s.land.owner(p.getUUID());
        List<String> friends = o.friends().stream().map(id -> s.land.owner(id)).filter(java.util.Objects::nonNull).map(Land.Owner::name).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        PacketDistributor.sendToPlayer(p, new Mine(o.claims(), s.land.mostClaims(o), o.loads(), s.land.mostLoads(o), LandRules.REACH.get(), o.open(), friends, note));
    }

    private static void stroke(LandServer s, ServerPlayer p, Stroke m) {
        Paint what = Paint.values()[Math.floorMod(m.what, Paint.values().length)];
        Land.Realm r = s.realm(p.serverLevel());
        Land.Owner o = s.land.owner(p.getUUID());
        boolean newcomer = o.claims() == 0;
        int far = LandRules.REACH.get(), px = p.chunkPosition().x, pz = p.chunkPosition().z;
        Note note = Note.NONE;
        List<Long> done = new ArrayList<>();
        for (long key : m.chunks) {
            int cx = Land.x(key), cz = Land.z(key);
            // releasing works from anywhere; claiming only near where you are
            if ((what == Paint.CLAIM || what == Paint.LOAD) && Math.max(Math.abs((long) cx - px), Math.abs((long) cz - pz)) > far) { note = Note.FAR; continue; }
            // keeping an unloaded chunk loaded would make the server read it, or even generate it, right away
            if (what == Paint.LOAD && !p.serverLevel().hasChunk(cx, cz)) { note = Note.ASLEEP; continue; }
            Land.Answer a = switch (what) {
                case CLAIM -> r.claim(o.id(), cx, cz);
                case RELEASE -> release(s, r, o, cx, cz);
                case LOAD -> r.load(o.id(), cx, cz, true);
                case UNLOAD -> r.load(o.id(), cx, cz, false);
            };
            switch (a) {
                case DONE -> done.add(key);
                case FULL -> note = what == Paint.LOAD ? Note.FULL_LOADS : Note.FULL_CLAIMS;
                case TAKEN -> note = Note.TAKEN;
                case NOT_YOURS -> note = Note.NOT_YOURS;
                case SAME -> { }
            }
        }
        if (what == Paint.LOAD || what == Paint.UNLOAD) for (long key : done) Loader.changed(s, r, o, Land.x(key), Land.z(key), what == Paint.LOAD);
        if (!done.isEmpty()) {
            s.changed();
            if (newcomer) everyone(s, r, new People(List.of(new Known(number(o), o.id(), o.name()))));
            for (long key : done) tell(s, r, Land.x(key), Land.z(key));
        }
        tellMine(s, p, note);
    }

    private static Land.Answer release(LandServer s, Land.Realm r, Land.Owner o, int cx, int cz) {
        Land.Plot p = r.at(cx, cz);
        boolean loaded = p != null && p.loaded() && p.owner() == o;
        Land.Answer a = r.release(o.id(), cx, cz);
        if (a == Land.Answer.DONE && loaded) Loader.changed(s, r, o, cx, cz, false);
        return a;
    }

    /** Tells whoever is watching that this chunk changed. */
    static void tell(LandServer s, Land.Realm r, int cx, int cz) {
        Land.Plot p = r.at(cx, cz);
        everyone(s, r, new Change(cx, cz, p == null ? -1 : number(p.owner()), p != null && p.loaded()));
    }

    private static void everyone(LandServer s, Land.Realm r, CustomPacketPayload m) {
        for (var w : WATCHING.entrySet()) {
            ServerPlayer p = w.getValue().location().toString().equals(r.name()) ? s.server.getPlayerList().getPlayer(w.getKey()) : null;
            if (p != null && p.serverLevel().dimension() == w.getValue() && hears(p)) PacketDistributor.sendToPlayer(p, m);
        }
    }

    /** Only names of players who have joined this world count: looking elsewhere would freeze the server waiting on the internet. */
    private static void friend(LandServer s, ServerPlayer p, Friend m) {
        Land.Owner o = s.land.owner(p.getUUID()), other = m.add ? s.find(m.name.strip()) : o.friends().stream().map(s.land::owner).filter(x -> x != null && x.name().equals(m.name)).findFirst().orElse(null);
        if (other != null && other != o) {
            o.befriend(other.id(), m.add);
            s.changed();
        }
        tellMine(s, p, other == null ? Note.UNKNOWN_NAME : Note.NONE);
    }

    /** What the map sends to the server. */
    public static void send(CustomPacketPayload m) { PacketDistributor.sendToServer(m); }
}
