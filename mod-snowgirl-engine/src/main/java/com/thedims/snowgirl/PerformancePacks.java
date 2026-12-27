package com.thedims.snowgirl;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static net.minecraft.commands.Commands.*;

public final class PerformancePacks {
    private PerformancePacks() {}

    private record Offer(UUID token, UUID sender, String url, String hash, long created) {}
    // Server thread only; consent belongs to this connection, not a future login.
    private static final Map<ServerPlayer, Offer> offers = new WeakHashMap<>();

    static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(literal("pack").requires(s -> s.hasPermission(2))
            .then(literal("offer").then(argument("players", EntityArgument.players())
                .then(argument("sha1", StringArgumentType.word())
                    .then(argument("url", StringArgumentType.greedyString()).executes(c ->
                        offer(c.getSource(), EntityArgument.getPlayers(c, "players"),
                            StringArgumentType.getString(c, "sha1"), StringArgumentType.getString(c, "url"))))))));
    }

    private static int offer(CommandSourceStack source, Collection<ServerPlayer> players, String hash, String url) {
        if (!source.hasPermission(2)) return 0;
        if (!hash.matches("[0-9a-fA-F]{40}") || !validUrl(url)) {
            source.sendFailure(Component.literal("雪羽：请提供 40 位 SHA-1 和有效的 HTTPS 资源包直链。"));
            return 0;
        }
        var sender = source.getPlayer();
        int sent = 0;
        long now = System.nanoTime();
        for (var player : players) {
            var old = offers.get(player);
            if (old != null && now - old.created < TimeUnit.SECONDS.toNanos(60)) continue;
            var offer = new Offer(UUID.randomUUID(), sender == null ? null : sender.getUUID(),
                url, hash.toLowerCase(Locale.ROOT), now);
            offers.put(player, offer);
            PacketDistributor.sendToPlayer(player, new Engine.Signal("pack_offer",
                offer.token + "\n" + offer.hash + "\n" + url, 0));
            sent++;
        }
        int count = sent;
        source.sendSuccess(() -> Component.literal("雪羽：已邀请 " + count + " 人，跳过已有待确认邀请的玩家。"), false);
        return count;
    }

    private static boolean validUrl(String url) {
        if (url.length() > 2048 || !url.matches("[!-~]+")) return false;
        try {
            URI uri = URI.create(url);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                && uri.getRawUserInfo() == null && uri.getRawFragment() == null
                && uri.getPort() != 0 && uri.getPort() <= 65535;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    static void reply(ServerPlayer player, Engine.Signal signal) {
        if (!signal.op().equals("pack_accept") && !signal.op().equals("pack_decline")) return;
        var offer = offers.get(player);
        if (offer == null || !offer.token.toString().equals(signal.id())) return;
        offers.remove(player);
        if (!signal.op().equals("pack_accept")) return;
        var list = player.serverLevel().getServer().getPlayerList();
        var sender = offer.sender == null ? null : list.getPlayer(offer.sender);
        if (System.nanoTime() - offer.created >= TimeUnit.SECONDS.toNanos(60)
                || (offer.sender != null && (sender == null || !sender.createCommandSourceStack().hasPermission(2)))) {
            player.sendSystemMessage(Component.literal("雪羽：演出包邀请已失效。"));
            return;
        }
        // Never take a URL, digest or target from the reply. Vanilla owns download and reload.
        player.connection.send(new ClientboundResourcePackPushPacket(offer.token, offer.url, offer.hash,
            false, Optional.of(Component.literal("雪羽演出资源包（可选）"))));
    }

    @EventBusSubscriber(modid = "snowgirl_engine", value = Dist.CLIENT)
    public static final class Client {
        private static final UUID WORLD_ID = UUID.fromString("d4760871-2bf3-4986-87de-73601c69e854");

        @SubscribeEvent
        public static void commands(RegisterClientCommandsEvent event) {
            event.getDispatcher().register(literal("cinepack")
                .then(literal("modpack").executes(c -> {
                    var mc = net.minecraft.client.Minecraft.getInstance();
                    mc.tell(() -> mc.setScreen(new net.minecraft.client.gui.screens.packs.PackSelectionScreen(
                        mc.getResourcePackRepository(), repository -> {
                            mc.options.updateResourcePacks(repository);
                            mc.setScreen(null);
                        }, mc.getResourcePackDirectory(), Component.literal("雪羽 · 选择整合包演出资源包"))));
                    return 1;
                }))
                .then(literal("world").executes(c -> world(false)))
                .then(literal("unload").executes(c -> world(true))));
        }

        private static int world(boolean unload) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            var server = mc.getSingleplayerServer();
            if (server == null || mc.player == null) {
                if (mc.player != null) mc.player.displayClientMessage(Component.literal("雪羽：仅限本地存档。"), false);
                return 0;
            }
            var packs = mc.getDownloadedPackSource();
            if (unload) {
                packs.popPack(WORLD_ID);
                return 1;
            }
            var file = server.getWorldPath(LevelResource.ROOT).resolve("snowgirl.zip");
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                mc.player.displayClientMessage(Component.literal("雪羽：请将演出资源包放在当前存档根目录，命名为 snowgirl.zip。"), false);
                return 0;
            }
            mc.tell(() -> {
                if (mc.getSingleplayerServer() != server) return;
                mc.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(yes -> {
                    mc.setScreen(null);
                    if (!yes || mc.getSingleplayerServer() != server || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return;
                    packs.configureForLocalWorld();
                    packs.pushLocalPack(WORLD_ID, file);
                }, Component.literal("启用当前存档的 snowgirl.zip？"),
                    Component.literal("资源包可替换游戏素材，仅本次进入存档有效。不会授予演出控制权限。")));
            });
            return 1;
        }

        static void invite(Engine.Signal signal) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            var connection = mc.getConnection();
            String[] parts = signal.id().split("\n", 3);
            if (connection == null || parts.length != 3 || !parts[0].matches("[0-9a-f-]{36}")
                    || !parts[1].matches("[0-9a-f]{40}") || !validUrl(parts[2])) return;
            var previous = mc.screen;
            var prompt = new net.minecraft.client.gui.screens.ConfirmScreen(yes -> {
                if (mc.getConnection() != connection) return;
                mc.setScreen(previous);
                PacketDistributor.sendToServer(new Engine.Signal(yes ? "pack_accept" : "pack_decline", parts[0], 0));
            }, Component.literal("允许服务器分发雪羽演出资源包？"),
                Component.literal("下载来源：" + URI.create(parts[2]).getAuthority() + "\nSHA-1：" + parts[1]
                    + "\n可替换游戏素材，不授予演出控制权限。邀请 60 秒有效。"));
            mc.setScreen(prompt);
            prompt.setDelay(10);
        }
    }
}
