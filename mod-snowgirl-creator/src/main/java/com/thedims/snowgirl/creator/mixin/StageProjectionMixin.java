package com.thedims.snowgirl.creator.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thedims.snowgirl.creator.StageView;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class StageProjectionMixin {
    private static final String PROJECTION="Lnet/minecraft/client/renderer/GameRenderer;getProjectionMatrix(D)Lorg/joml/Matrix4f;";

    @ModifyExpressionValue(method="renderLevel",at=@At(value="INVOKE",target=PROJECTION,ordinal=0))
    private Matrix4f snowgirl$editorProjection(Matrix4f original){return StageView.projection(original,false);}

    @ModifyExpressionValue(method="renderLevel",at=@At(value="INVOKE",target=PROJECTION,ordinal=1))
    private Matrix4f snowgirl$editorCull(Matrix4f original){return StageView.projection(original,true);}
}
