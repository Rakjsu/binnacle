package io.github.rakjsu.binnacle.mixin.land;

import io.github.rakjsu.binnacle.land.Guard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SpongeBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A sponge outside cannot drain the neighbor's moat: near the border, it does not work. */
@Mixin(SpongeBlock.class)
abstract class SpongeBlockMixin {
    @Inject(method = "removeWaterBreadthFirstSearch", at = @At("HEAD"), cancellable = true)
    private void binnacle$land(Level level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (!Guard.mayReach(level, pos, 7)) cir.setReturnValue(false);
    }
}
