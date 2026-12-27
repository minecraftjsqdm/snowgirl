package com.thedims.snowgirl.creator;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.*;
import net.minecraft.core.registries.Registries;

@EventBusSubscriber(modid="snowgirl_creator", bus=EventBusSubscriber.Bus.MOD)
public final class StageBlock extends Block {
    static final DeferredHolder<Block,StageBlock> FLOOR=DeferredHolder.create(Registries.BLOCK,
        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("snowgirl_creator","stage"));

    private StageBlock(){super(Properties.of().noOcclusion().strength(-1,3600000).noLootTable());}

    @SubscribeEvent public static void register(RegisterEvent event){
        event.register(Registries.BLOCK,FLOOR.getId(),StageBlock::new);
        event.register(Registries.ITEM,FLOOR.getId(),()->new BlockItem(FLOOR.get(),new Item.Properties()){
            @Override protected boolean canPlace(BlockPlaceContext context,BlockState state){
                var level=context.getLevel();
                return level.dimension()==net.minecraft.world.level.Level.OVERWORLD &&
                    (level.isClientSide ? StudioWorld.managed() : StudioWorld.managed(level.getServer())) && super.canPlace(context,state);
            }
        });
    }
    @Override public boolean skipRendering(BlockState self,BlockState other,Direction side){return other.is(this)||super.skipRendering(self,other,side);}
    static volatile boolean hidden;
    @Override public RenderShape getRenderShape(BlockState state){return hidden?RenderShape.INVISIBLE:RenderShape.MODEL;}
    static void supply(ServerPlayer player){
        var bag=player.getInventory();
        for(int i=0;i<bag.getContainerSize();i++)if(bag.getItem(i).is(FLOOR.get().asItem()))return;
        if(bag.getFreeSlot()>=0)bag.add(new ItemStack(FLOOR.get()));
    }
}
