package io.github.rakjsu.binnacle.api;

import io.github.rakjsu.binnacle.land.LandApi;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** For other mods: anything that moves or builds on its own should ask here before changing the world. Server side only; on the client, the answer is always yes. */
public final class BinnacleLand {
    private BinnacleLand() {}

    /** May this player change this block? If no player is behind the action, pass null: on anyone's land the answer is no. */
    public static boolean mayChange(Level level, BlockPos pos, UUID who) { return LandApi.mayChange(level, pos, who); }

    /** May something in one place move on to the other? True when the target is nobody's land, when both have the same owner, or when the target's owner has the other owner as a friend. */
    public static boolean mayMove(Level level, BlockPos from, BlockPos to) { return LandApi.mayMove(level, from, to); }

    /** The owner of this position, or null. */
    public static UUID ownerOf(Level level, BlockPos pos) { return LandApi.ownerOf(level, pos); }
}
