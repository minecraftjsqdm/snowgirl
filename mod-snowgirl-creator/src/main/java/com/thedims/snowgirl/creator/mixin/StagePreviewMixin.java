package com.thedims.snowgirl.creator.mixin;

import com.thedims.snowgirl.Playback;
import com.thedims.snowgirl.creator.FieldTools;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=Playback.class,remap=false)
abstract class StagePreviewMixin {
    // Keep world rendering for the frozen reference frame, but release player controls and HUD.
    @Inject(method={"input","click","hand","key","gui","hideEditor","drawBackdrop"},at=@At("HEAD"),cancellable=true)
    private static void snowgirl$fieldControls(CallbackInfo callback){
        if(FieldTools.active())callback.cancel();
    }
}
