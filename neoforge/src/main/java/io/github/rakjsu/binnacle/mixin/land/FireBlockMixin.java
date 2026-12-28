package io.github.rakjsu.binnacle.mixin.land;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.rakjsu.binnacle.land.Guard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fire lit outside neither burns nor spreads into someone's land. */
@Mixin(FireBlock.class)
abstract class FireBlockMixin {
    @Inject(method = "checkBurnOut", at = @At("HEAD"), cancellable = true)
    private void binnacle$burn(Level level, BlockPos pos, int chance, RandomSource random, int age, Direction toFire, CallbackInfo ci) {
        if (!Guard.mayFlow(level, pos.relative(toFire), pos)) ci.cancel();
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/FireBlock;getIgniteOdds(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)I"))
    private int binnacle$spread(FireBlock self, LevelReader reader, BlockPos to, Operation<Integer> odds, BlockState state, ServerLevel level, BlockPos from, RandomSource random) {
        return Guard.mayFlow(level, from, to) ? odds.call(self, reader, to) : 0;
    }
}
