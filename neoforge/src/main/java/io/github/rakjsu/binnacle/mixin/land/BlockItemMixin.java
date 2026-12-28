package io.github.rakjsu.binnacle.mixin.land;

import io.github.rakjsu.binnacle.land.Guard;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lily pads and other blocks placed without clicking on one, which skip the game's own check. */
@Mixin(BlockItem.class)
abstract class BlockItemMixin {
    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void binnacle$land(BlockPlaceContext place, CallbackInfoReturnable<InteractionResult> cir) {
        if (place.getPlayer() != null && !Guard.mayPour(place.getLevel(), place.getClickedPos(), place.getPlayer())) cir.setReturnValue(InteractionResult.FAIL);
    }
}
