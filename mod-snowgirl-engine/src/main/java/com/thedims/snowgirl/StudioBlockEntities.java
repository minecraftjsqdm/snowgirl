package com.thedims.snowgirl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.thedims.snowgirl.Playback.mc;

final class StudioBlockEntities {
    private static final int LIGHT = LightTexture.FULL_BRIGHT, OVERLAY = OverlayTexture.NO_OVERLAY;
    private static final Map<BlockState, Optional<BlockEntity>> PREVIEWS = new HashMap<>();

    private static Object windModel;
    private static java.lang.reflect.Method windRender;
    static void clear() {
        windModel=null;
        PREVIEWS.clear();
    }

    // True means the BER pass ran, not that it replaces a MODEL shell.
    static boolean draw(BlockState state, PoseStack pose, MultiBufferSource buffers, long tick) {
        if (!(state.getBlock() instanceof EntityBlock block)) return false;
        try {
            if (Optional.empty().equals(PREVIEWS.get(state))) return false;
            // 标题界面没有发电机所需的服务端配置，直接复用客户端机型。
            if (net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("mekanismgenerators:wind_generator")) {
                if(windModel==null){
                    var type=Class.forName("mekanism.generators.client.model.ModelWindGenerator");
                    windRender=type.getMethod("render",PoseStack.class,MultiBufferSource.class,float.class,int.class,int.class,boolean.class);
                    windModel=type.getConstructor(net.minecraft.client.model.geom.EntityModelSet.class).newInstance(mc().getEntityModels());
                }
                var local=new PoseStack();
                local.mulPose(pose.last().pose());
                local.translate(.5,1.5,.5);
                local.mulPose(Axis.XP.rotationDegrees(180));
                windRender.invoke(windModel,local,buffers,tick%120*3f,LIGHT,OVERLAY,false);
                return true;
            }
            var be = PREVIEWS.computeIfAbsent(state, s -> Optional.ofNullable(
                    block.newBlockEntity(BlockPos.ZERO, s))).orElse(null);
            if (be == null) return false;
            var dispatcher = mc().getBlockEntityRenderDispatcher();
            var renderer = dispatcher.getRenderer(be);
            if (renderer == null) return false;

            // A failing third-party renderer may leave any number of poses pushed.
            var local = new PoseStack();
            local.mulPose(pose.last().pose());
            String name = renderer.getClass().getName();
            if (name.equals("blusunrize.immersiveengineering.client.render.tile.WindmillRenderer") ||
                    name.equals("blusunrize.immersiveengineering.client.render.tile.WatermillRenderer")) {
                return mill(renderer, state, local, buffers, tick, name.endsWith("WindmillRenderer"));
            }
            animate(be, tick);
            if (be instanceof BedBlockEntity) {
                // The level-less renderer places the head at zero and the foot at -Z.
                face(local, state.getValue(BedBlock.FACING));
                if (state.getValue(BedBlock.PART) == BedPart.FOOT) local.translate(0, 0, 1);
            } else if (be instanceof ChestBlockEntity || be instanceof EnderChestBlockEntity) {
                face(local, state.getValue(BlockStateProperties.HORIZONTAL_FACING));
            } else if (name.startsWith("mekanism.generators.")) {
                // The public bridge skips null levels and uses the world's profiler.
                var render = renderer.getClass().getDeclaredMethod("render", BlockEntity.class,
                        float.class, PoseStack.class, MultiBufferSource.class, int.class, int.class, ProfilerFiller.class);
                render.setAccessible(true);
                render.invoke(renderer, be, 0f, local, buffers, LIGHT, OVERLAY, InactiveProfiler.INSTANCE);
                return true;
            } else if (!(be instanceof EnchantingTableBlockEntity
                    || be instanceof SkullBlockEntity)) {
                var level = StudioEntities.level();
                if (level != null && be.getLevel() != level) be.setLevel(level);
                if (level == null && be instanceof BannerBlockEntity && state.getBlock() instanceof BannerBlock) {
                    local.rotateAround(Axis.YP.rotationDegrees(-22.5f * state.getValue(BannerBlock.ROTATION)), .5f, 0, .5f);
                }
            }
            if (be instanceof BannerBlockEntity && !be.hasLevel()) {
                renderer.render(be, tick % 100, local, buffers, LIGHT, OVERLAY);
                return true;
            }
            // Vanilla returns true only when the renderer is missing.
            return !dispatcher.renderItem(be, local, buffers, LIGHT, OVERLAY);
        } catch (Exception | LinkageError | AssertionError failure) {
            com.mojang.logging.LogUtils.getLogger().warn("独立舞台方块实体渲染失败 {}", state, failure);
            PREVIEWS.put(state, Optional.empty());
            return false;
        }
    }

    private static void face(PoseStack pose, Direction direction) {
        pose.rotateAround(Axis.YP.rotationDegrees(-direction.toYRot()), .5f, .5f, .5f);
    }

    private static void animate(BlockEntity be, long tick) {
        if (be instanceof BellBlockEntity bell) {
            bell.ticks = Math.floorMod(tick, 80);
            bell.shaking = bell.ticks < 50;
            bell.clickDirection = bell.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        } else if (be instanceof EnchantingTableBlockEntity book) {
            book.time = (int) tick;
            book.open = book.oOpen = 1;
            book.rot = book.oRot = (float) Math.sin(tick * .035) * .6f;
            book.flip = book.oFlip = tick % 40 / 40f;
        } else {
            switch (be.getClass().getName()) {
                case "mekanism.generators.common.tile.TileEntityWindGenerator" -> field(be, "angle", tick % 120 * 3f);
                case "net.mehvahdjukaar.supplementaries.common.block.tiles.GlobeBlockTile" -> {
                    field(be, "prevYaw", tick % 180 * 2f);
                    field(be, "yaw", tick % 180 * 2f);
                }
                case "twilightforest.block.entity.FireflyBlockEntity" -> {
                    field(be, "currentYaw", (int) (15 * Math.sin(tick * .06)));
                    field(be, "glowIntensity", .55f + .45f * (float) Math.sin(tick * .12));
                }
            }
        }
    }

    private static void field(BlockEntity be, String name, Object value) {
        try {
            var field = be.getClass().getDeclaredField(name);
            if (field.trySetAccessible()) field.set(be, value);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Optional animation fields may change; keep the registered model visible.
        }
    }

    // IE checks loaded chunks and queues world VBOs. Submit the same dynamic quads locally.
    @SuppressWarnings("unchecked")
    private static boolean mill(Object renderer, BlockState state, PoseStack pose, MultiBufferSource buffers,
                                long tick, boolean wind) throws ReflectiveOperationException {
        var dynamic = renderer.getClass().getField("MODEL").get(null);
        var model = (BakedModel) dynamic.getClass().getMethod("get").invoke(dynamic);
        ModelData data = ModelData.EMPTY;
        if (wind) {
            String ie = "blusunrize.immersiveengineering.";
            var property = (ModelProperty<Object>) Class.forName(ie + "client.models.obj.callback.DynamicSubmodelCallbacks")
                    .getMethod("getProperty").invoke(null);
            var visible = Class.forName(ie + "api.IEProperties$VisibilityList")
                    .getMethod("show", Collection.class).invoke(null, List.of("base"));
            data = ModelData.builder().with(property, visible).build();
        }
        var property = (net.minecraft.world.level.block.state.properties.DirectionProperty)
                state.getBlock().getStateDefinition().getProperty("facing");
        if (property == null) return false;
        var facing = state.getValue(property);
        var north = state.setValue(property, Direction.NORTH);
        var quads = model.getQuads(wind ? null : north, null, RandomSource.create(42), data,
                wind ? RenderType.cutout() : null);
        if (quads.isEmpty()) return false;
        if (wind) face(pose, facing);
        else if (facing.getAxis() == Direction.Axis.X) face(pose, Direction.EAST);
        pose.rotateAround(Axis.ZP.rotationDegrees(tick % 240 * 1.5f), .5f, .5f, .5f);
        var out = buffers.getBuffer(RenderType.cutout());
        for (var quad : quads) out.putBulkData(pose.last(), quad, 1, 1, 1, 1, LIGHT, OVERLAY);
        return true;
    }
}
