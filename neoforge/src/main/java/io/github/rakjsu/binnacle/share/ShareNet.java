package io.github.rakjsu.binnacle.share;

import io.github.rakjsu.binnacle.core.Exchange;
import io.github.rakjsu.binnacle.core.Waypoint;
import io.github.rakjsu.binnacle.land.LandRules;
import io.github.rakjsu.binnacle.land.LandServer;
import io.netty.buffer.ByteBuf;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Sending a waypoint to someone. The server passes it on and forgets it: nothing is saved or logged. It works with or without land protection.
 * Nothing here may refer to client classes: on a real server they do not exist.
 */
public final class ShareNet {
    private static final int ASK_COST = 10, SEND_COST = 10, NAME = 4 * Waypoint.LONGEST, DIMENSION = 256;

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) { return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("binnacle", name)); }

    /** What travels of a waypoint: never where the sender is. */
    public record Place(String name, int color, int x, int y, int z, String dimension) {
        static final StreamCodec<FriendlyByteBuf, Place> CODEC = StreamCodec.of((b, p) -> {
            b.writeUtf(p.name, NAME).writeMedium(p.color).writeInt(p.x).writeInt(p.y).writeInt(p.z);
            b.writeUtf(p.dimension, DIMENSION);
        },
            b -> new Place(b.readUtf(NAME), b.readUnsignedMedium(), b.readInt(), b.readInt(), b.readInt(), b.readUtf(DIMENSION)));

        public static Place of(Waypoint w) { return new Place(w.name(), w.color(), w.x(), w.y(), w.z(), w.dimension()); }

        /** As an ordinary waypoint, with a harmless name. */
        public Waypoint waypoint() { return new Waypoint(Exchange.clean(name), color, x, y, z, dimension, true, false); }
    }

    /** Whether this server lets players send places. */
    public record Rule(boolean on) implements CustomPacketPayload {
        static final Type<Rule> TYPE = ShareNet.type("share_rule");
        static final StreamCodec<ByteBuf, Rule> CODEC = ByteBufCodecs.BOOL.map(Rule::new, Rule::on);
        @Override public Type<Rule> type() { return TYPE; }
    }

    /** This player wants, or no longer wants, to receive places. */
    public record Open(boolean on) implements CustomPacketPayload {
        static final Type<Open> TYPE = ShareNet.type("share_open");
        static final StreamCodec<ByteBuf, Open> CODEC = ByteBufCodecs.BOOL.map(Open::new, Open::on);
        @Override public Type<Open> type() { return TYPE; }
    }

    /** Which of these can receive a place right now? The player names whoever they already see: a hidden admin is never given away. */
    public record Ask(List<UUID> seen) implements CustomPacketPayload {
        public static final int MOST = 1000;
        static final Type<Ask> TYPE = ShareNet.type("share_ask");
        static final StreamCodec<ByteBuf, Ask> CODEC = UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(MOST)).map(Ask::new, Ask::seen);
        @Override public Type<Ask> type() { return TYPE; }
    }

    public record Person(UUID id, String name, boolean friend) {}

    public record People(List<Person> all) implements CustomPacketPayload {
        static final Type<People> TYPE = ShareNet.type("share_people");
        static final StreamCodec<FriendlyByteBuf, People> CODEC = StreamCodec.of((b, m) -> b.writeCollection(m.all, (o, p) -> { UUIDUtil.STREAM_CODEC.encode(o, p.id); o.writeUtf(p.name).writeBoolean(p.friend); }),
            b -> new People(b.readList(i -> new Person(UUIDUtil.STREAM_CODEC.decode(i), i.readUtf(), i.readBoolean()))));
        @Override public Type<People> type() { return TYPE; }
    }

    /** @param ask the sender's own number for this request, so that a late answer is not taken for another */
    public record Send(int ask, UUID to, Place place) implements CustomPacketPayload {
        static final Type<Send> TYPE = ShareNet.type("share_send");
        static final StreamCodec<FriendlyByteBuf, Send> CODEC = StreamCodec.of((b, m) -> { b.writeVarInt(m.ask); UUIDUtil.STREAM_CODEC.encode(b, m.to); Place.CODEC.encode(b, m.place); }, b -> new Send(b.readVarInt(), UUIDUtil.STREAM_CODEC.decode(b), Place.CODEC.decode(b)));
        @Override public Type<Send> type() { return TYPE; }
    }

    /** Delivered, or not. The reason stays with the server: it could tell too much about the other person. */
    public record Reply(int ask, boolean sent) implements CustomPacketPayload {
        static final Type<Reply> TYPE = ShareNet.type("share_reply");
        static final StreamCodec<ByteBuf, Reply> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Reply::ask, ByteBufCodecs.BOOL, Reply::sent, Reply::new);
        @Override public Type<Reply> type() { return TYPE; }
    }

    /** Someone sent this. Who it was comes from the server, so nobody can pretend to be another. */
    public record Offer(int number, UUID from, String sender, Place place) implements CustomPacketPayload {
        static final Type<Offer> TYPE = ShareNet.type("share_offer");
        static final StreamCodec<FriendlyByteBuf, Offer> CODEC = StreamCodec.of((b, m) -> { b.writeVarInt(m.number); UUIDUtil.STREAM_CODEC.encode(b, m.from); b.writeUtf(m.sender); Place.CODEC.encode(b, m.place); },
            b -> new Offer(b.readVarInt(), UUIDUtil.STREAM_CODEC.decode(b), b.readUtf(), Place.CODEC.decode(b)));
        @Override public Type<Offer> type() { return TYPE; }
    }

    /** That place no longer waits for an answer. */
    public record Done(int number) implements CustomPacketPayload {
        static final Type<Done> TYPE = ShareNet.type("share_done");
        static final StreamCodec<ByteBuf, Done> CODEC = ByteBufCodecs.VAR_INT.map(Done::new, Done::number);
        @Override public Type<Done> type() { return TYPE; }
    }

    /** The player's side, set by the client. */
    public interface Ears {
        default void rule(boolean on) {}
        default void people(List<Person> all) {}
        default void reply(int ask, boolean sent) {}
        default void offer(Offer o) {}
    }

    public static Ears ears = new Ears() {};

    private static final Exchange EXCHANGE = new Exchange();
    private static final Patience PATIENCE = new Patience();

    private ShareNet() {}

    public static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.playToClient(Rule.TYPE, Rule.CODEC, (m, c) -> ears.rule(m.on));
        r.playToClient(People.TYPE, People.CODEC, (m, c) -> ears.people(m.all));
        r.playToClient(Reply.TYPE, Reply.CODEC, (m, c) -> ears.reply(m.ask, m.sent));
        r.playToClient(Offer.TYPE, Offer.CODEC, (m, c) -> ears.offer(m));
        r.playToServer(Open.TYPE, Open.CODEC, (m, c) -> { if (allowed(c, 1)) EXCHANGE.open(c.player().getUUID(), m.on && hears((ServerPlayer) c.player())); });
        r.playToServer(Ask.TYPE, Ask.CODEC, (m, c) -> { if (allowed(c, ASK_COST) && hears((ServerPlayer) c.player())) people((ServerPlayer) c.player(), Set.copyOf(m.seen)); });
        r.playToServer(Send.TYPE, Send.CODEC, (m, c) -> {
            ServerPlayer p = (ServerPlayer) c.player();
            boolean sent = allowed(c, SEND_COST) && send(p, m);
            if (p.connection.hasChannel(Reply.TYPE)) PacketDistributor.sendToPlayer(p, new Reply(m.ask, sent));
        });
        r.playToServer(Done.TYPE, Done.CODEC, (m, c) -> EXCHANGE.done(c.player().getUUID(), m.number));       // even while sending is forbidden: the queue must not get stuck
    }

    private static boolean allowed(IPayloadContext c, int cost) { return c.player() instanceof ServerPlayer p && LandRules.SHARING.get() && PATIENCE.spend(p.getUUID(), cost, p.server.getTickCount()); }

    private static boolean hears(ServerPlayer p) { return p.connection.hasChannel(Offer.TYPE) && p.connection.hasChannel(People.TYPE); }

    /** On arrival, and when the server's choice changes. */
    public static void rule(ServerPlayer p) { if (p.connection.hasChannel(Rule.TYPE)) PacketDistributor.sendToPlayer(p, new Rule(LandRules.SHARING.get())); }

    public static void left(UUID who) {
        EXCHANGE.left(who);
        PATIENCE.forget(who);
    }

    /** The server closed: the next world starts from nothing. */
    public static void close() {
        EXCHANGE.clear();
        PATIENCE.clear();
    }

    private static void people(ServerPlayer p, Set<UUID> seen) {
        Set<UUID> friends = LandServer.friends(p.getUUID());
        PacketDistributor.sendToPlayer(p, new People(p.server.getPlayerList().getPlayers().stream().filter(o -> o != p && seen.contains(o.getUUID()) && EXCHANGE.takes(o.getUUID())).map(o -> new Person(o.getUUID(), o.getGameProfile().getName(), friends.contains(o.getUUID())))
            .sorted(Comparator.comparing((Person o) -> !o.friend).thenComparing(Person::name, String.CASE_INSENSITIVE_ORDER)).toList()));
    }

    private static boolean send(ServerPlayer from, Send m) {
        ServerPlayer to = from.server.getPlayerList().getPlayer(m.to);
        Place place = checked(from.server, m.place);
        int number = to == null || place == null ? 0 : EXCHANGE.offer(from.getUUID(), m.to);
        if (number > 0) PacketDistributor.sendToPlayer(to, new Offer(number, from.getUUID(), from.getGameProfile().getName(), place));
        return number > 0;
    }

    /** The place as it may be passed on, or null if it makes no sense in this world. */
    static Place checked(MinecraftServer server, Place p) {
        ResourceLocation id = ResourceLocation.tryParse(p.dimension);
        if (id == null || server.getLevel(ResourceKey.create(Registries.DIMENSION, id)) == null || !Level.isInSpawnableBounds(new BlockPos(p.x, p.y, p.z))) return null;
        Place out = Place.of(p.waypoint());
        return out.name.isEmpty() ? null : new Place(out.name, out.color, out.x, out.y, out.z, id.toString());
    }
}
