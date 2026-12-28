package io.github.rakjsu.binnacle.client;

import java.util.stream.Stream;
import net.neoforged.fml.ModList;
import org.lwjgl.glfw.GLFW;

/** Other mods competing for the same keys or corner. Only changes Binnacle's defaults: a key or corner already chosen stays. */
final class Neighbours {
    private Neighbours() {}

    private static boolean any(String... ids) { return Stream.of(ids).anyMatch(ModList.get()::isLoaded); }

    /** Someone else already draws a minimap, and they all sit at the top right. */
    static boolean drawsMinimap() { return any("ftbchunks", "journeymap", "xaerominimap", "xaerominimapfair"); }

    /** The waypoint key: B; N if B is taken (notebook, backpack, another map); Insert if both are, as in large modpacks, where every letter is taken. */
    static int markKey() {
        if (!any("marginalia", "journeymap", "xaerominimap", "xaerominimapfair", "sophisticatedbackpacks", "mekanism", "occultism", "deeperdarker")) return GLFW.GLFW_KEY_B;
        return any("heartgrove", "mekanism", "occultism", "avaritia", "securitycraft") ? GLFW.GLFW_KEY_INSERT : GLFW.GLFW_KEY_N;
    }
}
