package com.thedims.snowgirl.creator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import com.thedims.snowgirl.Playback;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.GameRules;
import net.minecraft.client.CameraType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class StudioWorld {
    private static final String WORLD_ID = "snowgirl_creator_studio_v2";
    private static final String MARKER = ".snowgirl_creator_world";
    private static final String MARKER_VALUE = "snowgirl_creator:studio_world_v2";
    private static boolean registered;
    private static Entry pending;
    private static CameraType previousCameraType;

    private static final class Entry {
        final boolean fresh;
        CompletableFuture<Void> setup;

        Entry(boolean fresh) {
            this.fresh = fresh;
        }
    }

    private StudioWorld() {}

    public static void register() {
        if (registered) return;
        registered = true;
        NeoForge.EVENT_BUS.addListener(StageGrid::render);
        StageSession.register();
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) -> {
            StageBlock.hidden = false;
            if (previousCameraType != null) {
                Playback.stop();
                restoreClientState(Minecraft.getInstance());
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            if (pending != null) finishEntry(Minecraft.getInstance(), pending);
        });
    }

    private static void finishEntry(Minecraft minecraft, Entry entry) {
        if (minecraft.level == null) {
            if (minecraft.screen instanceof TitleScreen) fail(entry, "摄影棚创建或加载已中止");
            return;
        }
        if (minecraft.player == null) return;
        MinecraftServer server = minecraft.getSingleplayerServer();
        if (server == null || !managed()) {
            fail(entry, "无法确认摄影棚存档标记");
            return;
        }
        {
            if (entry.setup == null) {
                var id = minecraft.player.getUUID();
                entry.setup = server.submit(() -> {
                    var player = server.getPlayerList().getPlayer(id);
                    var level = server.overworld();
                    if (player == null || player.serverLevel() != level) {
                        throw new IllegalStateException("摄影棚玩家未就绪");
                    }
                    BlockPos spawn = new BlockPos(0, 64, 0);
                    if (level.getMinBuildHeight() != -64) throw new IllegalStateException("摄影棚维度高度异常");
                    StageBlock.supply(player);
                    if (!entry.fresh) return;
                    if (!level.getBlockState(spawn.below()).is(StageBlock.FLOOR.get()) || !level.isEmptyBlock(spawn.below(2)))
                        throw new IllegalStateException("摄影棚舞台高度异常");
                    level.setDefaultSpawnPos(spawn, 0);
                    player.teleportTo(0.5, spawn.getY(), 0.5);
                    player.fallDistance = 0;
                });
            }
            if (!entry.setup.isDone()) return;
            if (entry.setup.isCompletedExceptionally()) {
                fail(entry, "起始平台创建或玩家传送失败");
                return;
            }
        }
        if (minecraft.screen != null) return;
        try {
            if (previousCameraType == null) previousCameraType = minecraft.options.getCameraType();
            minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            Playback.studioPlayerHidden = true;
            minecraft.setScreen(new Home());
            pending = null;
        } catch (RuntimeException exception) {
            fail(entry, "工作室首页打开失败：" + exception.getMessage());
        }
    }

    public static boolean managed() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !minecraft.isLocalServer()) return false;
        MinecraftServer server = minecraft.getSingleplayerServer();
        return server != null && minecraft.level.dimension() == net.minecraft.world.level.Level.OVERWORLD && managed(server);
    }

    static boolean managed(MinecraftServer server) {
        return hasMarker(server.getWorldPath(LevelResource.ROOT));
    }

    public static void hideStage(boolean hide) {
        if (StageBlock.hidden == hide) return;
        StageBlock.hidden = hide;
        if (Minecraft.getInstance().level != null) Minecraft.getInstance().levelRenderer.allChanged();
    }

    public static void enter() {
        Minecraft minecraft = Minecraft.getInstance();
        if (pending != null || minecraft.level != null || !(minecraft.screen instanceof TitleScreen)) return;
        try {
            open(minecraft);
        } catch (Exception exception) {
            fail(pending, "无法打开摄影棚：" + exception.getMessage());
        }
    }

    private static void open(Minecraft minecraft) throws Exception {
        LevelStorageSource storage = minecraft.getLevelSource();
        Path worldDir = storage.getLevelPath(WORLD_ID);
        Path marker = worldDir.resolve(MARKER);
        boolean exists = Files.exists(worldDir, LinkOption.NOFOLLOW_LINKS);
        if (exists && (Files.isSymbolicLink(worldDir) || !hasMarker(worldDir))) {
            throw new IOException("专用世界标记无效，为保护存档已取消进入");
        }
        if (exists && !Files.isRegularFile(worldDir.resolve(LevelResource.LEVEL_DATA_FILE.getId()))) {
            if (isOnlyMarker(worldDir)) exists = false;
            else throw new IOException("专用世界创建未完成且目录非空，为保护数据已取消进入");
        }

        if (!exists) {
            String legacyId = "snowgirl_creator_studio";
            Path legacy = storage.getLevelPath(legacyId);
            if (!Files.isSymbolicLink(legacy) && Files.isRegularFile(legacy.resolve(MARKER), LinkOption.NOFOLLOW_LINKS)
                    && "snowgirl_creator:studio_world_v1".equals(Files.readString(legacy.resolve(MARKER)))
                    && Files.isRegularFile(legacy.resolve(LevelResource.LEVEL_DATA_FILE.getId()), LinkOption.NOFOLLOW_LINKS)) {
                try (var old = storage.validateAndCreateAccess(legacyId)) { old.makeWorldBackup(); }
            }
            LevelStorageSource.LevelStorageAccess access = storage.validateAndCreateAccess(WORLD_ID);
            try {
                if (!hasMarker(worldDir)) Files.writeString(marker, MARKER_VALUE, StandardOpenOption.CREATE_NEW);
            } finally {
                access.safeClose();
            }
        }

        Entry entry = new Entry(!exists);
        pending = entry;
        if (exists) {
            minecraft.createWorldOpenFlows().openWorld(WORLD_ID, () -> fail(entry, "摄影棚存档加载失败或已取消"));
        } else {
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_DO_PATROL_SPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_DO_TRADER_SPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_DO_WARDEN_SPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_DOINSOMNIA).set(false, null);
            LevelSettings settings = new LevelSettings(
                "雪羽摄影棚", GameType.CREATIVE, false, Difficulty.PEACEFUL, false, rules, WorldDataConfiguration.DEFAULT
            );
            WorldOptions options = new WorldOptions(WorldOptions.randomSeed(), false, false);
            minecraft.createWorldOpenFlows().createFreshLevel(
                WORLD_ID,
                settings,
                options,
                (RegistryAccess registries) -> registries.registryOrThrow(Registries.WORLD_PRESET)
                    .getHolderOrThrow(ResourceKey.create(Registries.WORLD_PRESET, ResourceLocation.fromNamespaceAndPath("snowgirl_creator", "studio_void")))
                    .value().createWorldDimensions(),
                new Screen(Component.literal("返回标题")) {
                    @Override
                    protected void init() {
                        fail(entry, "摄影棚创建失败或已取消");
                    }
                }
            );
        }
    }

    private static void restoreClientState(Minecraft minecraft) {
        Playback.studioPlayerHidden = false;
        if (previousCameraType != null) {
            minecraft.options.setCameraType(previousCameraType);
            previousCameraType = null;
        }
    }

    private static void fail(Entry entry, String message) {
        if (pending != entry) return;
        Minecraft minecraft = Minecraft.getInstance();
        pending = null;
        restoreClientState(minecraft);
        disconnect(minecraft, new TitleScreen());
        SystemToast.add(minecraft.getToasts(), SystemToast.SystemToastId.WORLD_ACCESS_FAILURE,
            Component.literal("雪羽摄影棚进入失败"), Component.literal(message));
    }

    public static void exit(Screen next) {
        Minecraft minecraft = Minecraft.getInstance();
        pending = null;
        restoreClientState(minecraft);
        Screen destination = next == null ? new TitleScreen() : next;
        if (managed()) disconnect(minecraft, destination);
        else minecraft.setScreen(destination);
    }

    private static void disconnect(Minecraft minecraft, Screen destination) {
        if (minecraft.level != null) {
            minecraft.level.disconnect();
            minecraft.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(Component.translatable("menu.savingLevel")));
        }
        minecraft.setScreen(destination);
    }

    public static boolean isManagedWorldId(LevelStorageSource storage, String id) {
        return hasMarker(storage.getLevelPath(id));
    }

    private static boolean isOnlyMarker(Path worldDir) throws IOException {
        Path marker = worldDir.resolve(MARKER);
        if (!hasMarker(worldDir)) return false;
        try (var entries = Files.list(worldDir)) {
            return entries.allMatch(marker::equals);
        }
    }

    private static boolean hasMarker(Path worldDir) {
        Path marker = worldDir.resolve(MARKER);
        try {
            return Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS) && MARKER_VALUE.equals(Files.readString(marker));
        } catch (IOException exception) {
            return false;
        }
    }
}
