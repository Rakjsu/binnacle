package io.github.rakjsu.binnacle.mixin.land;

import io.github.rakjsu.binnacle.land.Guard;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TurtleEggBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Jumping on other players' turtle eggs does not break them. */
@Mixin(TurtleEggBlock.class)
abstract class TurtleEggBlockMixin {
    @Inject(method = "canDestroyEgg", at = @At("HEAD"), cancellable = true)
    private void binnacle$land(Level level, Entity who, CallbackInfoReturnable<Boolean> cir) {
        if (!Guard.mayStep(level, who.blockPosition(), who)) cir.setReturnValue(false);
    }
}
