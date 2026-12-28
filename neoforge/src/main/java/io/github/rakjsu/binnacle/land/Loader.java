package io.github.rakjsu.binnacle.land;

import io.github.rakjsu.binnacle.core.land.Land;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.world.chunk.TicketController;

/** Chunks that keep running while the owner is away. The land data rules; the request to the game is remade each time the world opens. */
final class Loader {
    static final TicketController TICKETS = new TicketController(ResourceLocation.fromNamespaceAndPath("binnacle", "land"), (level, old) -> {
        // what the game saved last time does not count: the owner may have released the chunk, or not even be here
        for (UUID owner : java.util.List.copyOf(old.getEntityTickets().keySet())) old.removeAllTickets(owner);
    });
    private static final long DAY = 86_400_000L;

    private Loader() {}

    static void start(LandServer s) { for (Land.Owner o : s.land.owners()) refresh(s, o); }

    private static boolean wants(LandServer s, Land.Owner o) {
        return switch (LandRules.KEEP.get()) {
            case ALWAYS -> true;
            case ONLINE -> s.server.getPlayerList().getPlayer(o.id()) != null;
            case DAYS -> s.server.getPlayerList().getPlayer(o.id()) != null || System.currentTimeMillis() - o.lastSeen() < LandRules.KEEP_DAYS.get() * DAY;
        };
    }

    /** Someone joined or left, or an hour passed. */
    static void refresh(LandServer s, Land.Owner o) { refresh(s, o, wants(s, o)); }

    static void refresh(LandServer s, Land.Owner o, boolean on) {
        if (o.loads() == 0) return;
        for (Land.Realm r : s.land.realms()) for (var e : r.plots().entrySet())
            if (e.getValue().owner() == o && e.getValue().loaded()) ask(s, r.name(), o, Land.x(e.getKey()), Land.z(e.getKey()), on);
    }

    /** A chunk changed state. */
    static void changed(LandServer s, Land.Realm r, Land.Owner o, int cx, int cz, boolean loaded) { ask(s, r.name(), o, cx, cz, loaded && wants(s, o)); }

    private static void ask(LandServer s, String realm, Land.Owner o, int cx, int cz, boolean on) {
        ResourceLocation name = ResourceLocation.tryParse(realm);
        ServerLevel level = name == null ? null : s.server.getLevel(ResourceKey.create(Registries.DIMENSION, name));
        if (level != null) TICKETS.forceChunk(level, o.id(), cx, cz, on, true);
    }
}
