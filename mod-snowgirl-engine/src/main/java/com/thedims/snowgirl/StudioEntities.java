package com.thedims.snowgirl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.Difficulty;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.entity.*;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;
import java.util.*;
import java.util.function.BooleanSupplier;

@EventBusSubscriber(modid = "snowgirl_engine", value = Dist.CLIENT)
final class StudioEntities {
    private static final Map<ResourceLocation, Entity> actors = new HashMap<>();
    private static final Set<ResourceLocation> failed = new HashSet<>();
    private static PreviewLevel level;

    // LivingEntityRenderer's default name test dereferences the gameplay camera and player.
    @SubscribeEvent
    static void hidePreviewName(RenderNameTagEvent event) {
        if (event.getEntity().level() instanceof PreviewLevel) event.setCanRender(TriState.FALSE);
    }

    static Level level() {
        if (level == null) level = new PreviewLevel(registries());
        level.time(Playback.studioTime());
        return level;
    }

    static boolean draw(ResourceLocation id, PoseStack pose, MultiBufferSource buffers, long tick) {
        if (failed.contains(id)) return false;
        try {
            Entity actor = actors.get(id);
            if (actor == null) {
                var type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
                if (type == null) return false;
                if (level == null) level = new PreviewLevel(registries());
                level.time(tick);
                actor = type.create(level);
                if (actor == null) {
                    failed.add(id);
                    return false;
                }
                actor.moveTo(0, 0, 0, 0, 0);
                if (actor instanceof LivingEntity living) {
                    living.yHeadRot = living.yHeadRotO = living.yBodyRot = living.yBodyRotO = 0;
                }
                actors.put(id, actor);
            }
            level.time(tick);
            actor.tickCount = (int) tick;
            var renderer = Playback.mc().getEntityRenderDispatcher().getRenderer(actor);
            var local = new PoseStack();
            local.last().pose().set(pose.last().pose());
            local.last().normal().set(pose.last().normal());
            Vec3 offset = renderer.getRenderOffset(actor, 0);
            local.translate(offset.x, offset.y, offset.z);
            renderer.render(actor, actor.getYRot(), 0, local, buffers, LightTexture.FULL_BRIGHT);
            return true;
        } catch (RuntimeException | LinkageError ex) {
            failed.add(id);
            LogUtils.getLogger().warn("Snowgirl: cannot preview entity {}", id, ex);
            return false;
        }
    }

    static void clear() {
        actors.clear();
        failed.clear();
        level = null;
    }

    // Level needs real registries (not just lookups) for damage sources, biomes and variants.
    private static RegistryAccess registries() {
        var vanilla = VanillaRegistries.createLookup();
        List<Registry<?>> all = new ArrayList<>();
        BuiltInRegistries.REGISTRY.forEach(all::add);
        vanilla.listRegistries().filter(key -> !BuiltInRegistries.REGISTRY.containsKey(key.location()))
                .forEach(key -> all.add(copy(vanilla.lookupOrThrow(key))));
        return new RegistryAccess.ImmutableRegistryAccess(all);
    }

    private static <T> Registry<T> copy(HolderLookup.RegistryLookup<T> source) {
        ResourceKey<Registry<T>> key = ResourceKey.createRegistryKey(source.key().location());
        var registry = new MappedRegistry<T>(key, source.registryLifecycle());
        source.listElements().forEach(entry -> registry.register(entry.key(), entry.value(), RegistrationInfo.BUILT_IN));
        return registry.freeze();
    }

    private static final class PreviewLevel extends Level {
        private final ClientLevel.ClientLevelData data;
        private final Scoreboard scoreboard = new Scoreboard();
        private final TickRateManager rate = new TickRateManager();
        private final RecipeManager recipes = new RecipeManager(registryAccess());
        private final LevelEntityGetter<Entity> entities = new LevelEntityGetterAdapter<>(new EntityLookup<>(),
                new EntitySectionStorage<>(Entity.class, key -> Visibility.HIDDEN));
        private final Holder<Biome> plains = registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        private final ChunkSource chunks = new ChunkSource() {
            private final LevelLightEngine light = new LevelLightEngine(this, false, false);
            private final EmptyLevelChunk empty = new EmptyLevelChunk(PreviewLevel.this, new ChunkPos(0, 0), plains);
            @Override public Level getLevel() { return PreviewLevel.this; }
            @Override public LevelChunk getChunk(int x, int z, ChunkStatus status, boolean load) { return empty; }
            @Override public LevelLightEngine getLightEngine() { return light; }
            @Override public void tick(BooleanSupplier time, boolean chunks) {}
            @Override public int getLoadedChunksCount() { return 0; }
            @Override public String gatherStats() { return "studio"; }
        };
        private float fraction, perTick = 1;

        PreviewLevel(RegistryAccess access) {
            super(new ClientLevel.ClientLevelData(Difficulty.NORMAL, false, false), OVERWORLD, access,
                    access.registryOrThrow(Registries.DIMENSION_TYPE).getHolderOrThrow(BuiltinDimensionTypes.OVERWORLD),
                    () -> InactiveProfiler.INSTANCE, true, false, 0L, 0);
            data = (ClientLevel.ClientLevelData) getLevelData();
        }

        void time(long tick) { data.setGameTime(tick); data.setDayTime(tick); }
        @Override public float getDayTimeFraction() { return fraction; }
        @Override public void setDayTimeFraction(float value) { fraction = value; }
        @Override public float getDayTimePerTick() { return perTick; }
        @Override public void setDayTimePerTick(float value) { perTick = value; }
        @Override public FeatureFlagSet enabledFeatures() { return FeatureFlags.DEFAULT_FLAGS; }
        @Override public TickRateManager tickRateManager() { return rate; }
        @Override public Scoreboard getScoreboard() { return scoreboard; }
        @Override public RecipeManager getRecipeManager() { return recipes; }
        @Override public PotionBrewing potionBrewing() { return PotionBrewing.EMPTY; }
        @Override public ChunkSource getChunkSource() { return chunks; }
        @Override public boolean hasChunk(int x, int z) { return false; }
        @Override public String gatherChunkSourceStats() { return chunks.gatherStats(); }
        @Override public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) { return plains; }
        @Override public float getShade(Direction face, boolean shade) { return 1; }
        @Override public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            return resolver.getColor(plains.value(), pos.getX(), pos.getZ());
        }
        @Override public LevelTickAccess<Block> getBlockTicks() { return BlackholeTickAccess.emptyLevelList(); }
        @Override public LevelTickAccess<Fluid> getFluidTicks() { return BlackholeTickAccess.emptyLevelList(); }
        @Override public List<Player> players() { return List.of(); }
        @Override protected LevelEntityGetter<Entity> getEntities() { return entities; }
        @Override public Entity getEntity(int id) { return null; }
        @Override public MapItemSavedData getMapData(MapId id) { return null; }
        @Override public void setMapData(MapId id, MapItemSavedData map) {}
        @Override public MapId getFreeMapId() { return new MapId(0); }
        @Override public void sendBlockUpdated(BlockPos pos, BlockState before, BlockState after, int flags) {}
        @Override public void destroyBlockProgress(int id, BlockPos pos, int progress) {}
        @Override public void levelEvent(Player player, int event, BlockPos pos, int value) {}
        @Override public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {}
        @Override public void playSeededSound(Player player, Entity entity, Holder<SoundEvent> sound,
                SoundSource source, float volume, float pitch, long seed) {}
        @Override public void playSeededSound(Player player, double x, double y, double z, Holder<SoundEvent> sound,
                SoundSource source, float volume, float pitch, long seed) {}
    }
}
