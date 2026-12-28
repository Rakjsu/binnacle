package io.github.rakjsu.binnacle.mixin;

import io.github.rakjsu.binnacle.client.MapSession;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The game does not tell the client that a block changed. Every path goes through here. */
@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void binnacle$changed(BlockPos pos, BlockState state, boolean moving, CallbackInfoReturnable<BlockState> cir) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        BlockState before = cir.getReturnValue();
        if (before != null && chunk.getLevel().isClientSide) MapSession.blockChanged(chunk, pos, before, state);
    }
}
