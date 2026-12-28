package io.github.rakjsu.binnacle.mixin.land;

import io.github.rakjsu.binnacle.land.Guard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pressure plates and tripwires: neither feet nor thrown items of a stranger set them off. */
@Mixin({BasePressurePlateBlock.class, TripWireBlock.class})
abstract class PressedBlocksMixin {
    @Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
    private void binnacle$land(BlockState state, Level level, BlockPos pos, Entity who, CallbackInfo ci) { if (!Guard.mayPress(level, pos, who)) ci.cancel(); }
}
