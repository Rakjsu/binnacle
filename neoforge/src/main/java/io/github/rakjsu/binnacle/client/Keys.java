package io.github.rakjsu.binnacle.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.rakjsu.binnacle.Binnacle;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

public final class Keys {
    public static final KeyMapping MAP = key("map", GLFW.GLFW_KEY_M), MARK = key("mark", Neighbours.markKey()), ZOOM = key("zoom", GLFW.GLFW_KEY_Z), HIDE = key("hide", GLFW.GLFW_KEY_UNKNOWN), CAVES = key("caves", GLFW.GLFW_KEY_UNKNOWN),
        // the key that makes a waypoint, with Shift, lists them all
        LIST = new KeyMapping("key." + Binnacle.ID + ".list", KeyConflictContext.IN_GAME, KeyModifier.SHIFT, InputConstants.Type.KEYSYM, Neighbours.markKey(), "key.categories." + Binnacle.ID);

    private Keys() {}

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key." + Binnacle.ID + "." + name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, code, "key.categories." + Binnacle.ID);
    }

    public static void register(RegisterKeyMappingsEvent e) {
        e.register(MAP);
        e.register(MARK);
        e.register(LIST);
        e.register(ZOOM);
        e.register(HIDE);
        e.register(CAVES);
    }

    private static boolean opening;

    private static void openMap() { if (MapSession.current() != null) Minecraft.getInstance().setScreen(new MapScreen(MapSession.current())); }

    /** Another mod may use the map key too (FTB Chunks does). Ours answers first, and the key never reaches the others. */
    public static void first(InputEvent.Key e) {
        opening = e.getAction() == GLFW.GLFW_PRESS && Minecraft.getInstance().screen == null && MapSession.current() != null && MAP.isActiveAndMatches(InputConstants.getKey(e.getKey(), e.getScanCode()));
        if (!opening) return;
        for (KeyMapping k : Minecraft.getInstance().options.keyMappings) if (k.getKey().equals(MAP.getKey())) while (k.consumeClick());
        openMap();
    }

    /** A mod that ignores open screens when hearing the key put its own on top: ours comes back. */
    public static void last(InputEvent.Key e) {
        if (opening && !(Minecraft.getInstance().screen instanceof MapScreen)) openMap();
        opening = false;
    }

    public static void tick() {
        while (MAP.consumeClick()) if (Minecraft.getInstance().screen == null) openMap();
        while (MARK.consumeClick()) {
            LocalPlayer p = Minecraft.getInstance().player;
            if (p != null && MapSession.current() != null && !Screen.hasControlDown()) Minecraft.getInstance().setScreen(new WaypointScreen(null, null, Marks.fresh(p.getBlockX(), p.getBlockY(), p.getBlockZ())));
        }
        while (LIST.consumeClick()) if (MapSession.current() != null && Minecraft.getInstance().screen == null) Minecraft.getInstance().setScreen(new MarksScreen());
        while (ZOOM.consumeClick()) Settings.nextZoom();
        while (CAVES.consumeClick()) {
            Settings.CAVES.set(!Settings.CAVES.get());
            Settings.CAVES.save();
        }
        while (HIDE.consumeClick()) {
            Settings.MINIMAP.set(!Settings.MINIMAP.get());
            Settings.MINIMAP.save();
        }
    }
}
