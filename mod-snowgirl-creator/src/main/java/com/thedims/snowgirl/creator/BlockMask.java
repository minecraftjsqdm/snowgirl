package com.thedims.snowgirl.creator;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(modid = "snowgirl_creator", value = Dist.CLIENT)
public final class BlockMask {
    private BlockMask() {}

    // Published sets are read-only: chunk workers may still be reading an older snapshot.
    private record Mask(ClientLevel level, LongOpenHashSet positions) {}
    private static volatile Mask active;

    /** Client thread. Returns true if the position is now masked. */
    public static boolean toggle(BlockPos pos) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !StudioWorld.managed()) return false;
        Mask old = active;
        LongOpenHashSet positions = old != null && old.level == level
                ? old.positions.clone() : new LongOpenHashSet();
        long key = pos.asLong();
        boolean hidden = positions.add(key);
        if (!hidden) positions.remove(key);
        active = positions.isEmpty() ? null : new Mask(level, positions);
        refresh(pos);
        return hidden;
    }

    /** Client thread. Restore the current world using its latest block states. */
    public static void clear() {
        Mask old = active;
        active = null;
        if (old != null && old.level == Minecraft.getInstance().level) {
            for (long key : old.positions) refresh(BlockPos.of(key));
        }
    }

    private static void refresh(BlockPos pos) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        Minecraft.getInstance().levelRenderer.setBlocksDirty(x, y, z, x, y, z);
    }

    public static boolean hidden(Level level, int x, int y, int z) {
        Mask mask = active;
        return mask != null && mask.level == level && mask.positions.contains(BlockPos.asLong(x, y, z));
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        Mask mask = active;
        if (mask != null && event.getLevel() == mask.level) active = null;
    }
}
