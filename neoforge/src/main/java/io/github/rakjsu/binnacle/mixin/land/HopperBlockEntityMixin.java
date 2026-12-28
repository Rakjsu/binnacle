package io.github.rakjsu.binnacle.mixin.land;

import io.github.rakjsu.binnacle.land.Guard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A hopper minecart that rolled in from outside takes nothing from someone's chests. */
@Mixin(HopperBlockEntity.class)
abstract class HopperBlockEntityMixin {
    @Inject(method = "suckInItems", at = @At("HEAD"), cancellable = true)
    private static void binnacle$land(Level level, Hopper hopper, CallbackInfoReturnable<Boolean> cir) {
        if (hopper instanceof Entity cart && !Guard.mayTake(cart, BlockPos.containing(hopper.getLevelX(), hopper.getLevelY() + 1, hopper.getLevelZ()))) cir.setReturnValue(false);
    }
}
