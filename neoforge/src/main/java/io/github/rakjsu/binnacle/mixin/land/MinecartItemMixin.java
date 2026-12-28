package io.github.rakjsu.binnacle.mixin.land;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.rakjsu.binnacle.land.Guard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.MinecartItem;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A minecart remembers who put it down, since it goes on alone from there. */
@Mixin(MinecartItem.class)
abstract class MinecartItemMixin {
    @WrapOperation(method = "useOn", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean binnacle$land(ServerLevel level, Entity cart, Operation<Boolean> add, @Local(argsOnly = true) UseOnContext use) {
        if (use.getPlayer() != null) Guard.sign(cart, use.getPlayer());
        return add.call(level, cart);
    }
}
