package io.github.rakjsu.binnacle.land;

import io.github.rakjsu.binnacle.core.land.Land;
import io.github.rakjsu.binnacle.share.ShareNet;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** The server side. Nothing here may refer to client classes: on a real server they do not exist. */
@Mod("binnacle")
public final class LandMod {
    private static final int HOUR = 72_000;

    public LandMod(IEventBus mod, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, LandRules.SPEC);
        mod.addListener(LandNet::register);
        mod.addListener(ShareNet::register);
        mod.addListener((RegisterTicketControllersEvent e) -> e.register(Loader.TICKETS));
        mod.addListener((ModConfigEvent.Reloading e) -> {
            LandServer s = LandServer.get();
            var server = ServerLifecycleHooks.getCurrentServer();
            if (e.getConfig().getSpec() == LandRules.SPEC && server != null) server.execute(() -> server.getPlayerList().getPlayers().forEach(p -> {
                LandNet.caves(p);
                ShareNet.rule(p);
            }));
            if (e.getConfig().getSpec() == LandRules.SPEC && s != null) s.server.execute(() -> {
                s.limits();
                Loader.start(s);
            });
        });
        IEventBus game = NeoForge.EVENT_BUS;
        game.addListener((ServerStartedEvent e) -> LandServer.open(e.getServer()));
        game.addListener((ServerStoppedEvent e) -> {
            LandServer.close();
            LandNet.close();
            ShareNet.close();
        });
        game.addListener(LandCommands::register);
        game.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> LandNet.gone(e.getEntity().getUUID()));
        game.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) came(p); });
        game.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) left(p); });
        game.addListener((ServerTickEvent.Post e) -> {
            LandServer s = LandServer.get();
            if (s != null && LandRules.KEEP.get() == LandRules.Keep.DAYS && e.getServer().getTickCount() % HOUR == 0) Loader.start(s);
        });
        Guard.listen(game);
    }

    private static void came(ServerPlayer p) {
        LandServer s = LandServer.get();
        if (p instanceof FakePlayer) return;
        LandNet.hello(p);
        LandNet.caves(p);
        ShareNet.rule(p);
        if (s == null) return;
        Land.Owner o = s.land.meet(p.getUUID(), p.getGameProfile().getName(), System.currentTimeMillis());
        s.changed();
        Loader.refresh(s, o);
        if (LandServer.lost != null && p.hasPermissions(2)) p.sendSystemMessage(Component.translatableWithFallback("binnacle.land.lost", "Binnacle could not read this world's land, so NOTHING is protected. The old data is in %s", LandServer.lost.getFileName().toString()).withStyle(ChatFormatting.RED));
    }

    private static void left(ServerPlayer p) {
        LandServer s = LandServer.get();
        ShareNet.left(p.getUUID());
        if (s == null || p instanceof FakePlayer) return;
        LandNet.left(p.getUUID());
        s.bypass.remove(p.getUUID());
        Land.Owner o = s.land.meet(p.getUUID(), p.getGameProfile().getName(), System.currentTimeMillis());
        s.changed();
        if (LandRules.KEEP.get() == LandRules.Keep.ONLINE) Loader.refresh(s, o, false);
    }
}
