package com.thedims.snowgirl.creator.mixin;

import com.thedims.snowgirl.creator.StudioWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelSummary;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldSelectionList.WorldListEntry.class)
abstract class StudioWorldListMixin {
    @Shadow @Final private LevelSummary summary;
    @Shadow @Final private SelectWorldScreen screen;

    @Inject(method = "joinWorld", at = @At("HEAD"), cancellable = true)
    private void snowgirl$blockDirectOpen(CallbackInfo callback) {
        Minecraft minecraft = Minecraft.getInstance();
        if (StudioWorld.isManagedWorldId(minecraft.getLevelSource(), summary.getLevelId())) {
            minecraft.setScreen(new AlertScreen(
                () -> minecraft.setScreen(screen),
                Component.literal("由雪羽工作室管理的世界"),
                Component.literal("请从雪羽工作室进入此专用世界。")
            ));
            callback.cancel();
        }
    }
}
