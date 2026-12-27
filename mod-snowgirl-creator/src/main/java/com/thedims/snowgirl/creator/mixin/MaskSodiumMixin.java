package com.thedims.snowgirl.creator.mixin;

import com.thedims.snowgirl.creator.BlockMask;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.LevelSlice", remap = false)
abstract class MaskSodiumMixin {
    @Shadow @Final private ClientLevel level;

    @Inject(method = "getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("HEAD"), cancellable = true)
    private void snowgirl$block(int x, int y, int z, CallbackInfoReturnable<BlockState> cir) {
        if (BlockMask.hidden(level, x, y, z)) cir.setReturnValue(Blocks.AIR.defaultBlockState());
    }
}
