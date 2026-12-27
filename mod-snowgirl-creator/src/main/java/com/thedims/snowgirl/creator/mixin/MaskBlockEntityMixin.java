package com.thedims.snowgirl.creator.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thedims.snowgirl.creator.BlockMask;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntityRenderDispatcher.class)
abstract class MaskBlockEntityMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void snowgirl$render(BlockEntity entity, float tick, PoseStack pose,
                                 MultiBufferSource buffers, CallbackInfo ci) {
        BlockPos pos = entity.getBlockPos();
        if (BlockMask.hidden(entity.getLevel(), pos.getX(), pos.getY(), pos.getZ())) ci.cancel();
    }
}
