package com.thedims.snowgirl.creator.mixin;

import com.thedims.snowgirl.creator.StageSession;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class StageChunkMixin {
    @Inject(method="setBlockState",at=@At("HEAD"))
    private void snowgirl$before(BlockPos pos,BlockState state,boolean moving,CallbackInfoReturnable<BlockState> callback){
        StageSession.touch(((LevelChunk)(Object)this).getLevel(),pos);
    }
}
