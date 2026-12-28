package io.github.rakjsu.binnacle.mixin.land;

import io.github.rakjsu.binnacle.land.Guard;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.SculkSpreader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sculk from a catalyst outside stops at the border. */
@Mixin(SculkSpreader.ChargeCursor.class)
abstract class SculkCursorMixin {
    @Shadow private BlockPos pos;
    @Shadow int charge;

    @Inject(method = "update", at = @At("HEAD"), cancellable = true)
    private void binnacle$land(LevelAccessor level, BlockPos catalyst, RandomSource random, SculkSpreader spreader, boolean first, CallbackInfo ci) {
        // it also grows one block to each side of where it is
        if (Guard.mayFlow(level, catalyst, pos) && Guard.mayFlow(level, catalyst, pos.east()) && Guard.mayFlow(level, catalyst, pos.west()) && Guard.mayFlow(level, catalyst, pos.north()) && Guard.mayFlow(level, catalyst, pos.south())) return;
        charge = 0;
        ci.cancel();
    }
}
