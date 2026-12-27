package com.thedims.snowgirl.creator.mixin;

import com.thedims.snowgirl.creator.BlockMask;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RenderChunkRegion.class)
abstract class MaskRegionMixin {
    @Shadow @Final protected Level level;

    @Inject(method = "getBlockState", at = @At("HEAD"), cancellable = true)
    private void snowgirl$block(BlockPos pos, CallbackInfoReturnable<BlockState> cir) {
        if (BlockMask.hidden(level, pos.getX(), pos.getY(), pos.getZ()))
            cir.setReturnValue(Blocks.AIR.defaultBlockState());
    }

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
    private void snowgirl$fluid(BlockPos pos, CallbackInfoReturnable<FluidState> cir) {
        if (BlockMask.hidden(level, pos.getX(), pos.getY(), pos.getZ()))
            cir.setReturnValue(Fluids.EMPTY.defaultFluidState());
    }
}
