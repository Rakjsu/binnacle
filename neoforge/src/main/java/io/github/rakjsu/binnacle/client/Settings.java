package io.github.rakjsu.binnacle.client;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.TranslatableEnum;

/** The player's choices, in config/binnacle-client.toml and on the mod config screen. */
public final class Settings {
    public enum Corner implements TranslatableEnum {
        TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT;

        @Override public Component getTranslatedName() { return Component.translatable("binnacle.corner." + name().toLowerCase(Locale.ROOT)); }
        boolean right() { return this == TOP_RIGHT || this == BOTTOM_RIGHT; }
        boolean bottom() { return this == BOTTOM_LEFT || this == BOTTOM_RIGHT; }
    }

    public enum Size implements TranslatableEnum {
        SMALL(48), NORMAL(64), LARGE(80);

        final int radius;
        Size(int radius) { this.radius = radius; }

        @Override public Component getTranslatedName() { return Component.translatable("binnacle.size." + name().toLowerCase(Locale.ROOT)); }
    }

    /** How many blocks the minimap reaches each way, at each zoom level. */
    static final int[] ZOOMS = {40, 72, 128, MiniTexture.REACH};

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue MINIMAP, ROTATE, COORDINATES, BIOME, HOSTILE, CALM, PLAYERS, IN_WORLD, DEATH, RECEIVE, CAVES;
    public static final ModConfigSpec.EnumValue<Corner> CORNER;
    public static final ModConfigSpec.EnumValue<Size> SIZE;
    public static final ModConfigSpec.IntValue ZOOM;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.translation("binnacle.configuration.minimap").push("minimap");
        MINIMAP = b.translation("binnacle.configuration.show").define("show", true);
        CORNER = b.translation("binnacle.configuration.corner").defineEnum("corner", Neighbours.drawsMinimap() ? Corner.TOP_LEFT : Corner.TOP_RIGHT);
        SIZE = b.translation("binnacle.configuration.size").defineEnum("size", Size.NORMAL);
        ROTATE = b.translation("binnacle.configuration.rotate").define("rotate", false);
        ZOOM = b.translation("binnacle.configuration.zoom").defineInRange("zoom", 1, 0, ZOOMS.length - 1);
        COORDINATES = b.translation("binnacle.configuration.coordinates").define("coordinates", true);
        BIOME = b.translation("binnacle.configuration.biome").define("biome", true);
        b.pop();
        b.translation("binnacle.configuration.caves").push("caves");
        CAVES = b.translation("binnacle.configuration.show_caves").define("show", true);
        b.pop();
        b.translation("binnacle.configuration.creatures").push("creatures");
        HOSTILE = b.translation("binnacle.configuration.hostile").define("hostile", true);
        CALM = b.translation("binnacle.configuration.calm").define("calm", true);
        PLAYERS = b.translation("binnacle.configuration.players").define("players", true);
        b.pop();
        b.translation("binnacle.configuration.waypoints").push("waypoints");
        IN_WORLD = b.translation("binnacle.configuration.in_world").define("in_world", true);
        DEATH = b.translation("binnacle.configuration.death").define("death", true);
        RECEIVE = b.translation("binnacle.configuration.receive").define("receive", true);
        b.pop();
        SPEC = b.build();
    }

    private Settings() {}

    static void nextZoom() {
        ZOOM.set((ZOOM.get() + 1) % ZOOMS.length);
        ZOOM.save();
    }
}
