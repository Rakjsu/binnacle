package io.github.rakjsu.binnacle.land;

import io.github.rakjsu.binnacle.core.land.Land;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** The inner side of the api package. Other mods use only {@code BinnacleLand}. */
public final class LandApi {
    private LandApi() {}

    public static boolean mayChange(Level level, BlockPos pos, UUID who) { return Guard.mayChange(level, pos, who); }
    public static boolean mayMove(Level level, BlockPos from, BlockPos to) { return Land.flows(LandServer.at(level, from), LandServer.at(level, to)); }

    public static UUID ownerOf(Level level, BlockPos pos) {
        Land.Plot p = LandServer.at(level, pos);
        return p == null ? null : p.owner().id();
    }
}
