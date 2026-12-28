package io.github.rakjsu.binnacle.mixin.land;

import io.github.rakjsu.binnacle.land.Guard;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Animals on someone's land do not follow a stranger's food. */
@Mixin(TemptGoal.class)
abstract class TemptGoalMixin {
    @Shadow @Final protected PathfinderMob mob;

    @Inject(method = "shouldFollow", at = @At("HEAD"), cancellable = true)
    private void binnacle$land(LivingEntity who, CallbackInfoReturnable<Boolean> cir) { if (!Guard.mayLure(mob, who)) cir.setReturnValue(false); }
}
