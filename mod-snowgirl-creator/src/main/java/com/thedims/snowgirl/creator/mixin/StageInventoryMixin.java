package com.thedims.snowgirl.creator.mixin;

import com.thedims.snowgirl.creator.FieldTools;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
abstract class StageInventoryMixin {
    @Inject(method="mouseClicked",at=@At("HEAD"),cancellable=true)
    private void snowgirl$returnFromInventory(double x,double y,int button,CallbackInfoReturnable<Boolean> cir){
        if(FieldTools.clickReturn((AbstractContainerScreen<?>)(Object)this,x,y,button))cir.setReturnValue(true);
    }
}
