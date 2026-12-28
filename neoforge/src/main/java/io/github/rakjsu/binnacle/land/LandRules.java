package io.github.rakjsu.binnacle.land;

import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;

/** The server's choices, in serverconfig/binnacle-server.toml. */
public final class LandRules {
    /** AUTO: on, unless FTB Chunks is here; two protections on the same chunk would fight. */
    public enum Use { AUTO, ON, OFF }

    /** How long a chunk stays loaded: only while the owner is online, always, or until they are away for some days. */
    public enum Keep { ONLINE, ALWAYS, DAYS }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<Use> USE;
    public static final ModConfigSpec.IntValue CLAIMS, LOADS, REACH, KEEP_DAYS;
    public static final ModConfigSpec.EnumValue<Keep> KEEP;
    public static final ModConfigSpec.BooleanValue BLOCKS, OPENING, CREATURES, EXPLOSIONS, FLOWS, MOBS, CAVES, SHARING;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("What the map may show to players on this server.").push("map");
        CAVES = b.comment("Cave maps. They only show floors a player could walk to from where they stand.").define("allow_caves", true);
        SHARING = b.comment("Players may send a waypoint to someone who is online. The server passes it on and keeps nothing.").define("allow_sharing", true);
        b.pop();
        b.push("land");
        USE = b.comment("Land protection. AUTO turns it off when FTB Chunks is installed, so two protections do not fight over the same chunk.").defineEnum("enabled", Use.AUTO);
        CLAIMS = b.comment("How many chunks each player may protect. Lowering it takes nothing away from anyone.").defineInRange("claims_per_player", 64, 0, 100_000);
        LOADS = b.comment("How many of those may stay loaded.").defineInRange("loaded_per_player", 9, 0, 10_000);
        REACH = b.comment("How far from the player, in chunks, land may be protected.").defineInRange("reach", 24, 1, 1000);
        b.pop();
        b.comment("What strangers cannot do on someone else's land.").push("rules");
        BLOCKS = b.comment("Break and place blocks, use buckets and fire.").define("blocks", true);
        OPENING = b.comment("Open containers and machines, use doors, buttons and levers.").define("opening", true);
        CREATURES = b.comment("Hurt or use animals, villagers, item frames and armor stands. Hostile creatures and players are never protected.").translation("binnacle.configuration.protect_creatures").define("creatures", true);
        EXPLOSIONS = b.comment("Explosions break nothing, unless the owner or a friend lit them.").define("explosions", true);
        FLOWS = b.comment("Pistons, liquids, dispensers and fire cannot come in from outside.").define("flows", true);
        MOBS = b.comment("Hostile creatures break and take no blocks.").define("mobs", true);
        b.pop();
        b.comment("Chunks that stay loaded.").push("loading");
        KEEP = b.comment("ONLINE: while the owner is in the game. ALWAYS: always. DAYS: until the owner has been away for some days.").defineEnum("keep", Keep.ONLINE);
        KEEP_DAYS = b.comment("For DAYS.").defineInRange("days", 7, 1, 3650);
        b.pop();
        SPEC = b.build();
    }

    private LandRules() {}

    static boolean active() { return USE.get() == Use.ON || USE.get() == Use.AUTO && !ModList.get().isLoaded("ftbchunks"); }
}
