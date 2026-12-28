package io.github.rakjsu.binnacle.mixin.land;

import io.github.rakjsu.binnacle.land.Guard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The bucket only checks the clicked block but pours into the next one: clicked from outside, lava would land inside. Here, where it lands counts. */
@Mixin(BucketItem.class)
abstract class BucketItemMixin {
    @Inject(method = "emptyContents(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/BlockHitResult;Lnet/minecraft/world/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true)
    private void binnacle$land(Player who, Level level, BlockPos pos, BlockHitResult hit, ItemStack bucket, CallbackInfoReturnable<Boolean> cir) {
        if (who != null && !Guard.mayPour(level, pos, who)) cir.setReturnValue(false);
    }
}
