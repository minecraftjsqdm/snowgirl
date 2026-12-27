package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Scene;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/** Server thread only. Positions are absolute in the managed studio. */
public final class StageSession {
    public record Cell(BlockState state,CompoundTag tag) {}
    private final BlockPos origin;
    private final Map<BlockPos,Cell> baseline=new HashMap<>();
    private static volatile StageSession current;
    private final ServerLevel level;
    private final String project;
    private final String backupId=UUID.randomUUID().toString();
    private final long at,start;
    private final boolean live;
    private final NavigableMap<Long,Map<BlockPos,Cell>> timeline;
    private final Map<BlockPos,Cell> original=new HashMap<>(),shown=new HashMap<>();
    private final Set<BlockPos> dirty=new HashSet<>();
    private int muted;
    private StageSession(ServerLevel level,String project,long at,boolean live,BlockPos origin,Map<BlockPos,Scene.Block> frame)throws IOException{
        this.level=level;this.project=project;this.at=at;this.live=live;start=level.getGameTime();
        this.origin=origin;timeline=new TreeMap<>();
        var lookup=level.registryAccess().registryOrThrow(Registries.BLOCK).asLookup();
        var states=new HashMap<String,BlockState>();
        for(var entry:frame.entrySet()){
            var block=entry.getValue();var pos=origin.offset(entry.getKey());
            try{
                var state=states.get(block.state);
                if(state==null){
                    state=BlockStateParser.parseForBlock(lookup,block.state,false).blockState();
                    states.put(block.state,state);
                }
                if(state.isAir()||state.is(StageBlock.FLOOR.get()))continue;
                if(!level.isInWorldBounds(pos))throw new IOException("布景超出舞台范围："+pos);
                if(state.is(Blocks.COMMAND_BLOCK)||state.is(Blocks.CHAIN_COMMAND_BLOCK)||state.is(Blocks.REPEATING_COMMAND_BLOCK))
                    throw new IOException("布景含未授权指令方块："+pos);
                var tag=block.nbt==null||block.nbt.isBlank()?null:TagParser.parseTag(block.nbt);
                if(tag!=null){tag.putInt("x",pos.getX());tag.putInt("y",pos.getY());tag.putInt("z",pos.getZ());}
                shown.put(pos,new Cell(state,tag));
            }catch(com.mojang.brigadier.exceptions.CommandSyntaxException ex){throw new IOException("无效布景方块："+pos,ex);}
        }
    }
    static void register(){
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event)->{
            var s=current;if(s!=null&&event.getServer()==s.level.getServer())s.collect();
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event)->{
            var s=current;if(s==null||event.getServer()!=s.level.getServer())return;
            try{finish(s.level);}catch(Exception ex){com.mojang.logging.LogUtils.getLogger().error("摄影棚退出保存失败",ex);}
            finally{current=null;}
        });
    }
    static void begin(ServerLevel level,String id,long at,boolean live,BlockPos origin,Map<BlockPos,Scene.Block> frame)throws IOException{
        var server=level.getServer();
        if(!server.isSameThread()||server.overworld()!=level||!StudioWorld.managed(server)||server.getPlayerCount()!=1)
            throw new IOException("请在单人摄影棚中布景");
        if(current!=null)throw new IOException("已有布景会话");
        var next=new StageSession(level,id,at,live,origin,frame);
        for(var pos:next.shown.keySet()){
            var before=next.read(pos);
            if(!before.state.isAir()&&!before.state.is(StageBlock.FLOOR.get()))throw new IOException("存在未托管方块："+pos);
            next.original.put(pos,before);
        }
        try{
            next.apply(next.shown);
            next.shown.replaceAll((pos,value)->next.read(pos));
            next.baseline.putAll(next.shown);
        }catch(RuntimeException ex){next.apply(next.original);throw ex;}
        current=next;
    }
    static NavigableMap<Long,Map<BlockPos,Scene.Block>> finish(ServerLevel level)throws IOException{
        var s=current;if(s==null)throw new IOException("布景会话已结束");
        if(level!=s.level||!level.getServer().isSameThread())throw new IOException("摄影棚会话不匹配");
        s.collect();
        var changes=s.changes();
        if(!changes.isEmpty())s.backup();
        s.muted++;
        try{s.apply(s.original);current=null;}
        catch(RuntimeException ex){s.apply(s.shown);throw ex;}
        finally{s.muted--;}
        return changes;
    }
    public static void withoutRecording(Runnable action){
        var s=current;
        if(s==null){action.run();return;}
        if(!s.level.getServer().isSameThread())throw new IllegalStateException("请在服务端操作");
        s.muted++;try{action.run();}finally{s.muted--;}
    }
    public static void touch(Level world,BlockPos pos){
        var s=current;
        if(s==null||world!=s.level||!s.level.getServer().isSameThread()||s.muted!=0)return;
        var p=pos.immutable();
        if(!s.dirty.add(p))return;
        if(!s.original.containsKey(p))s.original.put(p,s.read(p));
    }
    private Cell read(BlockPos p){
        var state=level.getBlockState(p);var entity=state.hasBlockEntity()?level.getBlockEntity(p):null;
        return new Cell(state,entity==null?null:entity.saveWithFullMetadata(level.registryAccess()));
    }
    private void collect(){
        if(dirty.isEmpty())return;
        long tick=at+(live?Math.max(0,level.getGameTime()-start):0);
        var pending=new HashSet<>(dirty);dirty.clear();
        for(var p:pending){
            var value=read(p);
            if(value.equals(shown.getOrDefault(p,original.get(p))))continue;
            shown.put(p,value);
            timeline.computeIfAbsent(tick,k->new HashMap<>()).put(p,portable(value));
        }
    }
    private void apply(Map<BlockPos,Cell> cells){
        cells.forEach((p,value)->{
            if(level.getBlockState(p).hasBlockEntity())level.removeBlockEntity(p);
            if(!level.setBlock(p,value.state,2|16|32)&&!level.getBlockState(p).equals(value.state))
                throw new IllegalStateException("舞台写入失败："+p);
        });
        cells.forEach((p,value)->{
            if(value.tag==null)return;
            var entity=level.getBlockEntity(p);
            if(entity==null)throw new IllegalStateException("布景缺少方块实体："+p);
            entity.loadWithComponents(value.tag.copy(),level.registryAccess());entity.setChanged();
            level.sendBlockUpdated(p,value.state,value.state,2);
        });
    }
    private static Cell portable(Cell cell){
        return cell.state.is(StageBlock.FLOOR.get())||cell.state.isAir()?new Cell(Blocks.AIR.defaultBlockState(),null):cell;
    }
    private NavigableMap<Long,Map<BlockPos,Scene.Block>> changes(){
        var result=new TreeMap<Long,Map<BlockPos,Scene.Block>>();
        var previous=new HashMap<BlockPos,Cell>();
        int version=net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        for(var frame:timeline.entrySet()){
            var delta=new HashMap<BlockPos,Scene.Block>();
            for(var entry:frame.getValue().entrySet()){
                var pos=entry.getKey();var cell=entry.getValue();var before=previous.put(pos,cell);
                if(before==null)before=portable(baseline.getOrDefault(pos,original.get(pos)));
                if(before.equals(cell))continue;
                var block=new Scene.Block();block.state=BlockStateParser.serialize(cell.state);block.dataVersion=version;
                block.nbt="";
                if(cell.tag!=null){
                    var tag=cell.tag.copy();tag.remove("x");tag.remove("y");tag.remove("z");block.nbt=tag.toString();
                }
                delta.put(pos.subtract(origin),block);
            }
            if(!delta.isEmpty())result.put(frame.getKey(),delta);
        }
        return result;
    }
    private void backup()throws IOException{
            var root=new CompoundTag();root.putString("project",project);root.putInt("version",2);var frames=new ListTag();
            root.putLong("origin",origin.asLong());root.putLong("entered",at);root.putBoolean("live",live);
            timeline.forEach((tick,changes)->{
                var frame=new CompoundTag();frame.putLong("tick",tick);var blocks=new ListTag();
                changes.forEach((p,value)->{
                    var block=new CompoundTag();block.putLong("pos",p.asLong());block.put("state",NbtUtils.writeBlockState(value.state));
                    if(value.tag!=null)block.put("tag",value.tag);blocks.add(block);
                });
                frame.put("blocks",blocks);frames.add(frame);
            });
            root.put("frames",frames);
            var path=level.getServer().getWorldPath(LevelResource.ROOT).resolve("snowgirl-stage").resolve(backupId+".nbt");
            Files.createDirectories(path.getParent());
            var temp=Files.createTempFile(path.getParent(),"stage-",".tmp");
            try{NbtIo.writeCompressed(root,temp);Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            finally{Files.deleteIfExists(temp);}
    }
}
