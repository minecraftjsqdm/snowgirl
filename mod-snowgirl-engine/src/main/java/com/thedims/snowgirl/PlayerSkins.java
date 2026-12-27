package com.thedims.snowgirl;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class PlayerSkins {
    private PlayerSkins() {}

    private static final Cache<String, CompletableFuture<GameProfile>> NAMES = CacheBuilder.newBuilder()
            .maximumSize(256).expireAfterWrite(30, TimeUnit.MINUTES).build();
    private static final Cache<UUID, CompletableFuture<GameProfile>> PROFILES = CacheBuilder.newBuilder()
            .maximumSize(256).expireAfterWrite(5, TimeUnit.MINUTES).build();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public static CompletableFuture<GameProfile> lookup(String name) {
        String key = name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
        if (!key.matches("[a-z0-9_]{1,16}"))
            return CompletableFuture.failedFuture(new IllegalArgumentException("无效的玩家名"));
        var result = NAMES.asMap().computeIfAbsent(key, n -> {
            var request = HttpRequest.newBuilder(URI.create("https://api.mojang.com/users/profiles/minecraft/" + n))
                    .timeout(Duration.ofSeconds(10)).GET().build();
            return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
                if (response.statusCode() != 200)
                    throw new IllegalStateException("玩家查询失败：HTTP " + response.statusCode());
                var json = JsonParser.parseString(response.body()).getAsJsonObject();
                String uuid = json.get("id").getAsString().replaceFirst(
                        "^(.{8})(.{4})(.{4})(.{4})(.{12})$", "$1-$2-$3-$4-$5");
                return new GameProfile(UUID.fromString(uuid), json.get("name").getAsString());
            });
        });
        return result.whenComplete((profile, error) -> {
            if (error != null) NAMES.asMap().remove(key, result);
        });
    }

    private static UUID target(Minecraft mc, String base) {
        if (base.equals("snowgirl:viewer") || base.equals("snowgirl:trigger"))
            return mc.player != null ? mc.player.getUUID() : mc.getUser().getProfileId();
        String prefix = "snowgirl:profile/";
        if (base.startsWith(prefix)) {
            String value = base.substring(prefix.length());
            try {
                UUID uuid = UUID.fromString(value);
                if (uuid.toString().equals(value)) return uuid;
            } catch (IllegalArgumentException ignored) { }
        }
        return null;
    }

    public static PlayerSkin skin(String id) {
        Minecraft mc = Minecraft.getInstance();
        String base = id == null ? "" : id;
        boolean plain = base.endsWith("/plain");
        if (plain || base.endsWith("/ysm")) base = base.substring(0, base.lastIndexOf('/'));
        if (!plain && (base.startsWith("minecraft:textures/") || base.startsWith("snowgirl_local:textures/")) && base.endsWith(".png")) {
            var texture = ResourceLocation.tryParse(base);
            boolean slim = base.contains("/slim/") || (!base.contains("/wide/") && base.endsWith("/alex.png"));
            if (texture != null) return new PlayerSkin(texture, null, null, null,
                    slim ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE, false);
        }
        UUID uuid = target(mc, base);
        if (uuid == null) return DefaultPlayerSkin.get(mc.getUser().getProfileId());
        PlayerSkin fallback = DefaultPlayerSkin.get(uuid);
        if (plain) return fallback;
        var connection = mc.getConnection();
        var info = connection == null ? null : connection.getPlayerInfo(uuid);
        if (info != null) return info.getSkin();
        var profile = PROFILES.asMap().computeIfAbsent(uuid, key -> CompletableFuture.supplyAsync(() -> {
            var result = mc.getMinecraftSessionService().fetchProfile(key, true);
            return result == null ? null : result.profile();
        }, Util.backgroundExecutor()).exceptionally(error -> null)).getNow(null);
        if (profile == null) return fallback;
        var loaded = mc.getSkinManager().getOrLoad(profile);
        if (!loaded.isDone() || loaded.isCompletedExceptionally()) return fallback;
        PlayerSkin resolved = loaded.getNow(null);
        return resolved != null ? resolved : fallback;
    }

    private static PlayerModel<AbstractClientPlayer> wideModel, slimModel;
    private static boolean dispatching;

    public static void render(String id, PoseStack stack, MultiBufferSource buf, float time) {
        render(id,stack,buf,(long)time,null,null);
    }
    public static void render(String id, PoseStack stack, MultiBufferSource buf, long time, Scene s, Scene.Track a) {
        Minecraft mc = Minecraft.getInstance();
        stack.pushPose();
        try {
            if (!dispatching && mc.level != null && id != null && id.endsWith("/ysm")
                    && net.neoforged.fml.ModList.get().isLoaded("ysm")) {
                UUID uuid = target(mc, id.substring(0, id.length() - 4));
                if (uuid != null && mc.level.getPlayerByUUID(uuid) instanceof AbstractClientPlayer player) {
                    dispatching = true;
                    try {
                        mc.getEntityRenderDispatcher().render(player, 0, 0, 0, player.getYRot(),
                                time % 1f, stack, buf, LightTexture.FULL_BRIGHT);
                        return;
                    } finally {
                        dispatching = false;
                    }
                }
            }

            PlayerSkin skin = skin(id);
            boolean slim = skin.model() == PlayerSkin.Model.SLIM;
            if (slim && slimModel == null)
                slimModel = new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), true);
            if (!slim && wideModel == null)
                wideModel = new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
            var model = slim ? slimModel : wideModel;
            model.young = false;
            model.rightArm.zRot = 0.05f * (1 + (float) Math.cos(time * 0.09));
            model.leftArm.zRot = -model.rightArm.zRot;
            model.rightSleeve.copyFrom(model.rightArm);
            model.leftSleeve.copyFrom(model.leftArm);
            RecordedActions.apply(model,s,a,time);
            // Model feet are at y=24 pixels, and the front faces -Z.
            stack.scale(0.9375f, -0.9375f, -0.9375f);
            stack.translate(0, -1.5, 0);
            model.renderToBuffer(stack, buf.getBuffer(RenderType.entityTranslucent(skin.texture())),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        } finally {
            stack.popPose();
        }
    }
}
