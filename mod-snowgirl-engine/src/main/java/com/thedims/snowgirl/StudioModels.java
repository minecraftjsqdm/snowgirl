package com.thedims.snowgirl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.MinecartModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import static com.thedims.snowgirl.Playback.mc;

final class StudioModels {
    static final ResourceLocation CART = ResourceLocation.parse("minecraft:minecart");
    static final ResourceLocation PACKAGE = ResourceLocation.parse("create:package");
    // Entity tracks have no package ItemStack to specify a style.
    private static final ResourceLocation BOX_STYLE = ResourceLocation.parse("create:cardboard_package_12x10");
    private static final ResourceLocation CART_TEXTURE = ResourceLocation.parse("minecraft:textures/entity/minecart.png");
    private static final int LIGHT = LightTexture.FULL_BRIGHT, OVERLAY = OverlayTexture.NO_OVERLAY;
    private static final int RPM = 16; // Independent stage has no kinetic network.
    private static final HashMap<String, Supplier<BakedModel>> PARTS = new HashMap<>();

    static void cart(PoseStack pose, MultiBufferSource buffers, boolean entity) {
        var model = new MinecartModel<>(mc().getEntityModels().bakeLayer(ModelLayers.MINECART));
        if (entity) pose.translate(0, .375f, 0);
        pose.scale(-1, -1, 1);
        model.renderToBuffer(pose, buffers.getBuffer(model.renderType(CART_TEXTURE)), LIGHT, OVERLAY);
    }

    static void packageBox(PoseStack pose, MultiBufferSource buffers) {
        var model = PARTS.computeIfAbsent("PACKAGES", StudioModels::resolve).get();
        pose.mulPose(Axis.YP.rotationDegrees(-90));
        pose.translate(-.5, 0, -.5);
        mc().getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(RenderType.solid()),
                Blocks.AIR.defaultBlockState(), model, 1, 1, 1, LIGHT, OVERLAY);
    }

    static boolean machine(ResourceLocation id, PoseStack pose, MultiBufferSource buffers, long tick) {
        if (!id.getNamespace().equals("create")) return false;
        String path = id.getPath();
        var block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        if (block == null) return false;
        var state = block.defaultBlockState();
        switch (path) {
            case "cogwheel", "large_cogwheel", "shaft", "crushing_wheel", "large_water_wheel" ->
                    state = state.setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
            case "water_wheel" -> state = state.setValue(BlockStateProperties.FACING, Direction.UP);
            case "encased_fan", "mechanical_drill", "mechanical_saw", "deployer" ->
                    state = state.setValue(BlockStateProperties.FACING, Direction.NORTH);
            case "mechanical_press" -> state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
            case "mechanical_mixer", "mechanical_arm" -> { }
            default -> { return false; }
        }
        float angle = (float)(tick * (RPM * .3) % 360);
        float stroke = (float)(.5 - .5 * Math.cos((tick % 40) * Math.PI / 20));
        pose.pushPose();
        try {
            switch (path) {
                case "cogwheel", "large_cogwheel", "shaft", "crushing_wheel", "water_wheel", "large_water_wheel" -> {
                    pose.mulPose(Axis.XP.rotationDegrees(-90));
                    pose.mulPose(Axis.YP.rotationDegrees(angle));
                    switch (path) {
                        case "water_wheel" -> part("WATER_WHEEL", state, pose, buffers, 0);
                        case "large_water_wheel" -> part("LARGE_WATER_WHEEL", state, pose, buffers, 0);
                        case "crushing_wheel" -> part("CRUSHING_WHEEL", state, pose, buffers, 0);
                        case "large_cogwheel" -> {
                            part("SHAFTLESS_LARGE_COGWHEEL",state,pose,buffers,0);
                            part("COGWHEEL_SHAFT",state,pose,buffers,0);
                        }
                        default -> part(path.equals("shaft") ? "SHAFT" : "COGWHEEL",state,pose,buffers,0);
                    }
                    return true;
                }
            }
            pose.translate(-.5, -.5, -.5);
            mc().getBlockRenderer().renderSingleBlock(state, pose, buffers, LIGHT, OVERLAY);
            pose.translate(.5, .5, .5);
            switch (path) {
                case "encased_fan" -> {
                    part("SHAFT_HALF", state, pose, buffers, angle);
                    part("ENCASED_FAN_INNER", state, pose, buffers, angle * 5);
                }
                case "mechanical_drill" -> {
                    pose.mulPose(Axis.YP.rotationDegrees(180));
                    part("DRILL_HEAD", state, pose, buffers, -angle);
                }
                case "mechanical_saw" -> {
                    part("SHAFT_HALF", state, pose, buffers, angle);
                    pose.mulPose(Axis.YP.rotationDegrees(180));
                    part("SAW_BLADE_HORIZONTAL_ACTIVE", state, pose, buffers, 0);
                }
                case "mechanical_mixer" -> {
                    spinY("SHAFTLESS_COGWHEEL", state, pose, buffers, angle);
                    pose.translate(0, -.5 - stroke * .5, 0);
                    part("MECHANICAL_MIXER_POLE", state, pose, buffers, 0);
                    spinY("MECHANICAL_MIXER_HEAD", state, pose, buffers, angle * 2);
                }
                case "mechanical_press" -> {
                    pose.mulPose(Axis.XP.rotationDegrees(90));
                    spinY("SHAFT", state, pose, buffers, angle);
                    pose.mulPose(Axis.XP.rotationDegrees(-90));
                    pose.translate(0, -stroke, 0);
                    part("MECHANICAL_PRESS_HEAD", state, pose, buffers, 0);
                }
                case "deployer" -> {
                    spinY("SHAFT", state, pose, buffers, angle);
                    pose.mulPose(Axis.YP.rotationDegrees(180));
                    pose.translate(0, 0, stroke * .75);
                    part("DEPLOYER_POLE", state, pose, buffers, 0);
                    part("DEPLOYER_HAND_POINTING", state, pose, buffers, 0);
                }
                case "mechanical_arm" -> {
                    spinY("ARM_COG", state, pose, buffers, angle);
                    arm(state, pose, buffers, stroke);
                }
            }
            return true;
        } finally { pose.popPose(); }
    }

    // Resolve only when Create is used. Retain the PartialModel, not its reloadable baked mesh.
    private static Supplier<BakedModel> resolve(String name) {
        try {
            Object field = Class.forName("com.simibubi.create.AllPartialModels").getField(name).get(null);
            Object partial = name.equals("PACKAGES") ? ((Map<?, ?>)field).get(BOX_STYLE) : field;
            if (partial == null) throw new IllegalStateException("Missing Create model: " + name);
            var get = partial.getClass().getMethod("get");
            return () -> {
                try { return (BakedModel)get.invoke(partial); }
                catch (ReflectiveOperationException e) { throw new IllegalStateException(name, e); }
            };
        } catch (ReflectiveOperationException | LinkageError e) { throw new IllegalStateException(name, e); }
    }

    private static void arm(BlockState state, PoseStack pose, MultiBufferSource buffers, float stroke) {
        pose.translate(0, .25, 0);
        pose.mulPose(Axis.YP.rotationDegrees(90 * stroke - 45));
        joint("ARM_BASE", state, pose, buffers);
        pose.translate(0, .125, 0);
        pose.mulPose(Axis.XP.rotationDegrees(105 - 35 * stroke));
        joint("ARM_LOWER_BODY", state, pose, buffers);
        pose.translate(0, 0, -.875);
        pose.mulPose(Axis.XP.rotationDegrees(-120 + 25 * stroke));
        joint("ARM_UPPER_BODY", state, pose, buffers);
        pose.translate(0, 0, -.9375);
        pose.mulPose(Axis.XP.rotationDegrees(-45 + 10 * stroke));
        joint("ARM_CLAW_BASE", state, pose, buffers);
        double gap = .0625 + stroke * .125;
        pose.translate(0, gap, -.375);
        joint("ARM_CLAW_GRIP_UPPER", state, pose, buffers);
        pose.translate(0, -2 * gap, 0);
        joint("ARM_CLAW_GRIP_LOWER", state, pose, buffers);
    }

    // Arm meshes already have a joint-local origin, unlike block-space partials.
    private static void joint(String name, BlockState state, PoseStack pose, MultiBufferSource buffers) {
        draw(PARTS.computeIfAbsent(name, StudioModels::resolve).get(), state, pose, buffers, false);
    }

    private static void spinY(String name, BlockState state, PoseStack pose, MultiBufferSource buffers, float angle) {
        part(name, state, pose, buffers, Axis.YP, angle);
    }

    private static void part(String name, BlockState state, PoseStack pose, MultiBufferSource buffers, float angle) {
        part(name, state, pose, buffers, Axis.ZP, angle);
    }

    private static void part(String name, BlockState state, PoseStack pose, MultiBufferSource buffers, Axis axis, float angle) {
        var model = PARTS.computeIfAbsent(name, StudioModels::resolve).get();
        pose.pushPose();
        try {
            if (angle != 0) pose.mulPose(axis.rotationDegrees(angle));
            draw(model, state, pose, buffers, true);
        } finally { pose.popPose(); }
    }

    private static void draw(BakedModel model, BlockState state, PoseStack pose, MultiBufferSource buffers, boolean centered) {
        pose.pushPose();
        try {
            if (centered) pose.translate(-.5, -.5, -.5);
            mc().getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(RenderType.cutout()),
                    state, model, 1, 1, 1, LIGHT, OVERLAY);
        } finally { pose.popPose(); }
    }
}
