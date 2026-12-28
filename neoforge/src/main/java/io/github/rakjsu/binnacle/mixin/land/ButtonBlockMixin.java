package io.github.rakjsu.binnacle.mixin.land;

import io.github.rakjsu.binnacle.land.Guard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A stranger's arrow does not press the buttons it could not press by hand. */
@Mixin(ButtonBlock.class)
abstract class ButtonBlockMixin {
    @Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
    private void binnacle$land(BlockState state, Level level, BlockPos pos, Entity who, CallbackInfo ci) { if (!Guard.mayPress(level, pos, who)) ci.cancel(); }
}
