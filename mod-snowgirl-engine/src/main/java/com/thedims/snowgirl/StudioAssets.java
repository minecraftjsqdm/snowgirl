package com.thedims.snowgirl;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import static com.thedims.snowgirl.Playback.mc;

final class StudioAssets {
    private static final int LIGHT=LightTexture.FULL_BRIGHT, OVERLAY=OverlayTexture.NO_OVERLAY;

    private enum Quality {
        LOW("流畅", 6, 0), MEDIUM("均衡", 15, 8), HIGH("精细", 30, 32);
        final String label;
        final int particles, warmup;
        Quality(String label, int particles, int warmup) {
            this.label = label;
            this.particles = particles;
            this.warmup = warmup;
        }
    }
    private static Quality quality = Quality.HIGH;
    private record Selection(PlaybackDependencies report, PlaybackDependencies.Choice choice) {}
    private static final java.util.Map<Scene, Selection> selections = new java.util.WeakHashMap<>();

    static String qualityName() { return quality.label; }
    static void cycleQuality() { quality = Quality.values()[(quality.ordinal() + 1) % Quality.values().length]; }
    static int particleCount() { return quality.particles; }

    static void select(Scene scene, PlaybackDependencies report, PlaybackDependencies.Choice choice) {
        if (choice == PlaybackDependencies.Choice.CONTINUE) report = PlaybackDependencies.scan(scene);
        selections.put(scene, new Selection(report, choice));
    }

    static boolean allowSound(Scene scene, Scene.Cue cue) {
        var selection = selections.get(scene);
        return selection == null || !selection.report.sounds.contains(cue);
    }

    static PlaybackDependencies.Choice missingChoice(Scene scene, Scene.Track track) {
        var selection = selections.get(scene);
        if ((selection == null || !selection.report.visuals.contains(track)) && !Scene.unknownVisual(track)) return null;
        return selection == null ? PlaybackDependencies.Choice.CONTINUE : selection.choice;
    }

    static boolean handleMissing(Scene scene, Scene.Track track, PoseStack pose, MultiBufferSource buffers) {
        var choice = missingChoice(scene, track);
        if (choice == null) return false;
        if (choice != PlaybackDependencies.Choice.IGNORE) {
            var marker = choice == PlaybackDependencies.Choice.REPLACE ? Blocks.STONE : Blocks.RED_STAINED_GLASS;
            pose.pushPose();
            try {
                pose.translate(-.5, -.5, -.5);
                mc().getBlockRenderer().renderSingleBlock(marker.defaultBlockState(), pose, buffers, LIGHT, OVERLAY);
            } finally { pose.popPose(); }
        }
        return true;
    }

    // Only warm shared Minecraft models. Their lifetime belongs to the resource manager.
    static void preload(Scene scene) {
        if (scene == null) return;
        var warmed = new java.util.HashSet<String>();
        for (var track : scene.tracks) {
            if (warmed.size() >= quality.warmup) break;
            if (track.visibilityPaused || !"virtual".equals(track.bindingKind) || track.id == null) continue;
            boolean block = "block".equals(track.kind);
            if (!block && !"item".equals(track.kind)) continue;
            var id = ResourceLocation.tryParse(track.id);
            if (id == null || !warmed.add(track.kind + ":" + id)) continue;
            try {
                if (block) BuiltInRegistries.BLOCK.getOptional(id).ifPresent(b -> mc().getBlockRenderer().getBlockModel(b.defaultBlockState()));
                else BuiltInRegistries.ITEM.getOptional(id).ifPresent(i -> mc().getItemRenderer().getModel(i.getDefaultInstance(), null, null, 0));
            } catch (RuntimeException ex) {
                com.mojang.logging.LogUtils.getLogger().debug("雪羽模型预热失败 {}", id, ex);
            }
        }
    }

    static void release(Scene scene) {
        if (scene != null) selections.remove(scene);
    }

    static void item(ResourceLocation id, PoseStack pose, MultiBufferSource buffers) {
        var stack=BuiltInRegistries.ITEM.getOptional(id).orElseThrow().getDefaultInstance();
        var renderer=mc().getItemRenderer();
        var model=renderer.getModel(stack,null,null,0);
        var context=ItemDisplayContext.FIXED;
        // 同一物品的展示框模型可能只是图标，优先保留手持模型的立体几何。
        var hand=ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        var held=model.applyTransform(hand,new PoseStack(),false);
        var fixed=model.applyTransform(context,new PoseStack(),false);
        if (held.isGui3d() && (!fixed.isGui3d() || held!=fixed || stack.is(net.minecraft.world.item.Items.SPYGLASS) || stack.is(net.minecraft.world.item.Items.TRIDENT))) context=hand;
        renderer.renderStatic(stack,context,LIGHT,OVERLAY,pose,buffers,null,0);
    }

    static boolean substitute(ResourceLocation id,PoseStack pose,MultiBufferSource buffers) {
        var item=BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if(item==null)return false;
        var stack=item.getDefaultInstance();
        var renderer=mc().getItemRenderer();
        var model=renderer.getModel(stack,null,null,0);
        if(id.toString().equals("mekanism:robit")) {
            try {
                var field=Class.forName("mekanism.common.entity.EntityRobit").getField("SKIN_TEXTURE_PROPERTY");
                @SuppressWarnings("unchecked") var key=(net.neoforged.neoforge.client.model.data.ModelProperty<ResourceLocation>)field.get(null);
                var data=net.neoforged.neoforge.client.model.data.ModelData.builder().with(key,id).build();
                var raw=renderer.getItemModelShaper().getItemModel(stack);
                var atlas=ResourceLocation.fromNamespaceAndPath("mekanism","textures/atlas/robit.png");
                pose.translate(-.5,0,-.5);
                mc().getBlockRenderer().getModelRenderer().renderModel(pose.last(),buffers.getBuffer(RenderType.entityCutoutNoCull(atlas)),null,raw,1,1,1,LIGHT,OVERLAY,data,null);
                return true;
            } catch(ReflectiveOperationException e){ return false; }
        }
        if(!model.isGui3d() && !model.isCustomRenderer())return false;
        renderer.renderStatic(stack,ItemDisplayContext.NONE,LIGHT,OVERLAY,pose,buffers,null,0);
        return true;
    }

    static boolean block(ResourceLocation id, PoseStack pose, MultiBufferSource buffers, long tick) {
        var state=BuiltInRegistries.BLOCK.getOptional(id).orElseThrow().defaultBlockState();
        pose.translate(-.5,-.5,-.5);
        if (state.getRenderShape()==RenderShape.INVISIBLE && !state.getFluidState().isEmpty()) return fluid(state,pose,buffers);
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            pose.translate(0,-.5,0);
            boolean lower=single(state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,DoubleBlockHalf.LOWER),pose,buffers,tick);
            pose.translate(0,1,0);
            return single(state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,DoubleBlockHalf.UPPER),pose,buffers,tick) && lower;
        }
        if (state.getBlock() instanceof CrossCollisionBlock) {
            state=state.setValue(BlockStateProperties.EAST,true).setValue(BlockStateProperties.WEST,true);
        }
        return single(state,pose,buffers,tick);
    }

    private static boolean single(BlockState state,PoseStack pose,MultiBufferSource buffers,long tick) {
        boolean shell=state.getRenderShape()==RenderShape.MODEL;
        if(shell) mc().getBlockRenderer().renderSingleBlock(state,pose,buffers,LIGHT,OVERLAY);
        if(state.hasBlockEntity() && (!shell || quality != Quality.LOW) && StudioBlockEntities.draw(state,pose,buffers,tick)) return true;
        if(state.getRenderShape()==RenderShape.ENTITYBLOCK_ANIMATED){
            pose.translate(.5,.5,.5);
            return substitute(BuiltInRegistries.BLOCK.getKey(state.getBlock()),pose,buffers);
        }
        return shell;
    }

    // 独立舞台没有区块，也没有流速；用流体注册的静止材质与染色绘制单格源块。
    private static boolean fluid(BlockState state, PoseStack pose, MultiBufferSource buffers) {
        var ext=IClientFluidTypeExtensions.of(state.getFluidState().getType());
        var texture=ext.getStillTexture();
        if(texture==null)return false;
        var sprite=mc().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(texture);
        int tint=ext.getTintColor();
        var v=buffers.getBuffer(RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS));
        pose.scale(1,8f/9,1);
        pose.translate(.5,.5,.5);
        for(Direction face:Direction.values()){
            pose.pushPose();
            pose.mulPose(face.getRotation());
            for(int i=0;i<4;i++){
                boolean right=i>=2,back=i==1||i==2;
                v.addVertex(pose.last(),right?.5f:-.5f,.5f,back?.5f:-.5f).setColor(tint)
                    .setUv(right?sprite.getU1():sprite.getU0(),back?sprite.getV1():sprite.getV0())
                    .setOverlay(OVERLAY).setLight(LIGHT).setNormal(pose.last(),0,1,0);
            }
            pose.popPose();
        }
        return true;
    }
}
