package io.github.rakjsu.binnacle.mixin.land;

import io.github.rakjsu.binnacle.land.Guard;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The game's spawn protection check now also applies to other players' land. */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @Inject(method = "mayInteract", at = @At("RETURN"), cancellable = true)
    private void binnacle$land(Player who, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && !Guard.mayInteract((ServerLevel) (Object) this, pos, who)) cir.setReturnValue(false);
    }
}
