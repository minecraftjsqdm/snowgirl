package com.thedims.snowgirl.creator.mixin;

import com.thedims.snowgirl.creator.StageSession;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
abstract class StageDirtyMixin {
    @Inject(method="setChanged()V",at=@At("HEAD"))
    private void snowgirl$dirty(CallbackInfo callback){
        var entity=(BlockEntity)(Object)this;
        StageSession.touch(entity.getLevel(),entity.getBlockPos());
    }
}
