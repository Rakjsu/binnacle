package io.github.rakjsu.binnacle;

import com.mojang.logging.LogUtils;
import io.github.rakjsu.binnacle.client.Keys;
import io.github.rakjsu.binnacle.client.MapSession;
import io.github.rakjsu.binnacle.client.Minimap;
import io.github.rakjsu.binnacle.client.Settings;
import io.github.rakjsu.binnacle.client.Sharing;
import io.github.rakjsu.binnacle.client.WorldMarks;
import io.github.rakjsu.binnacle.share.ShareNet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.slf4j.Logger;

@Mod(value = Binnacle.ID, dist = Dist.CLIENT)
public final class Binnacle {
    public static final String ID = "binnacle";
    public static final Logger LOG = LogUtils.getLogger();

    public Binnacle(IEventBus mod, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, Settings.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        mod.addListener(Keys::register);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Keys::first);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Keys::last);
        mod.addListener((RegisterGuiLayersEvent e) -> e.registerBelowAll(ResourceLocation.fromNamespaceAndPath(ID, "waypoints"), WorldMarks::render));
        NeoForge.EVENT_BUS.addListener(WorldMarks::camera);
        mod.addListener((RegisterGuiLayersEvent e) -> e.registerBelow(VanillaGuiLayers.DEBUG_OVERLAY, ResourceLocation.fromNamespaceAndPath(ID, "minimap"), Minimap::render));
        mod.addListener((RegisterGuiLayersEvent e) -> e.registerBelow(VanillaGuiLayers.DEBUG_OVERLAY, ResourceLocation.fromNamespaceAndPath(ID, "notice"), (g, delta) -> Sharing.render(g)));
        ShareNet.ears = new Sharing();
        // a proxy may change the server without passing through the menu
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> Sharing.forget());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> Sharing.forget());
        mod.addListener((RegisterClientReloadListenersEvent e) -> e.registerReloadListener((ResourceManagerReloadListener) m -> MapSession.texturesChanged()));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load e) -> {
            if (e.getLevel() instanceof ClientLevel level && e.getChunk() instanceof LevelChunk chunk) MapSession.chunkCame(level, chunk);
        });
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload e) -> {
            if (e.getLevel() instanceof ClientLevel level) MapSession.chunkLeft(level, e.getChunk().getPos());
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            Keys.tick();
            MapSession.tick();
        });
        NeoForge.EVENT_BUS.addListener((GameShuttingDownEvent e) -> MapSession.shutdown());
    }
}
