package io.github.rakjsu.binnacle.mixin.land;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.rakjsu.binnacle.land.Guard;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.sensing.TemptingSensor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The same as {@link TemptGoalMixin}, for newer animals such as the camel and the frog. */
@Mixin(TemptingSensor.class)
abstract class TemptingSensorMixin {
    @ModifyExpressionValue(method = "doTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/PathfinderMob;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;players()Ljava/util/List;"))
    private List<ServerPlayer> binnacle$land(List<ServerPlayer> all, @Local(argsOnly = true) PathfinderMob mob) {
        for (ServerPlayer p : all) if (!Guard.mayLure(mob, p)) return all.stream().filter(x -> Guard.mayLure(mob, x)).toList();
        return all;
    }
}
