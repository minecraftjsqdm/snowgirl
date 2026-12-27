package com.thedims.snowgirl.creator;

import com.google.gson.JsonParser;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.*;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

final class ProjectAssets {
 record Asset(String kind,String id,String texture,String title){}
 static void register(net.neoforged.bus.api.IEventBus bus){bus.addListener(ProjectAssets::packs);}
 static Path root(){return Minecraft.getInstance().gameDirectory.toPath().resolve("snowgirl/assets-pack");}
 static void packs(AddPackFindersEvent event){
  if(event.getPackType()!=PackType.CLIENT_RESOURCES)return;
  event.addRepositorySource(out->{
   Path dir=root();
   try{
    Files.createDirectories(dir.resolve("assets/snowgirl_local"));
    Files.writeString(dir.resolve("pack.mcmeta"),"{\"pack\":{\"pack_format\":34,\"description\":\"Snowgirl 本地工程\"}}");
   }catch(IOException ex){com.mojang.logging.LogUtils.getLogger().error("无法创建工程资源目录",ex);return;}
   var pack=Pack.readMetaAndCreate(new PackLocationInfo("snowgirl_local",Component.literal("本地工程"),PackSource.BUILT_IN,Optional.empty()),new PathPackResources.PathResourcesSupplier(dir),PackType.CLIENT_RESOURCES,new PackSelectionConfig(true,Pack.Position.BOTTOM,false));
   if(pack!=null)out.accept(pack);
  });
 }
 static void choose(Studio parent,boolean slim,Consumer<Asset> success,Consumer<String> failure){
  try{
   String project=parent.practice==null?parent.name():"academy/"+parent.practice.id();
   String file=TinyFileDialogs.tinyfd_openFileDialog("选择 PNG 皮肤、GLB 或 GEO.JSON 模型","",null,null,false);
   if(file==null){failure.accept("");return;}
   String png=null;
   if(file.toLowerCase(Locale.ROOT).endsWith(".geo.json")){
    png=TinyFileDialogs.tinyfd_openFileDialog("选择模型 PNG 贴图","",null,null,false);
    if(png==null){failure.accept("");return;}
   }
   Asset asset=importAsset(root(),project,Path.of(file),png==null?null:Path.of(png),slim);
   Minecraft mc=Minecraft.getInstance();
   mc.reloadResourcePacks().whenCompleteAsync((v,err)->{
    if(err!=null||mc.getResourceManager().getResource(net.minecraft.resources.ResourceLocation.parse(asset.id())).isEmpty())failure.accept("工程资源加载失败");
    else success.accept(asset);
   },mc);
  }catch(Exception e){failure.accept("导入失败："+e.getMessage());}
 }
 static byte[] read(Path path)throws IOException{
  if(!Files.isRegularFile(path)||Files.size(path)>64*1024*1024)throw new IOException("请选择 64 MB 以内的文件");
  return Files.readAllBytes(path);
 }
 static void png(byte[] data,boolean skin)throws IOException{
  ByteBuffer b=ByteBuffer.wrap(data);
  if(data.length<24||b.getLong()!=0x89504E470D0A1A0AL)throw new IOException("请选择 PNG 图片");
  int w=b.getInt(16),h=b.getInt(20);
  if(w<=0||h<=0||w>4096||h>4096||skin&&(w!=h||w%64!=0))throw new IOException("皮肤需为 64×64 或等比高清，最大 4096");
  if(javax.imageio.ImageIO.read(new ByteArrayInputStream(data))==null)throw new IOException("无效 PNG");
 }
 static String store(Path pack,String folder,byte[] data,String suffix)throws IOException{
  String key=folder+UUID.nameUUIDFromBytes(data)+suffix;
  Path target=pack.resolve("assets/snowgirl_local").resolve(key);
  Files.createDirectories(target.getParent());Files.write(target,data);
  return "snowgirl_local:"+key;
 }
 static Asset importAsset(Path pack,String project,Path file,Path texture,boolean slim)throws IOException{
  String folder=UUID.nameUUIDFromBytes(project.getBytes(StandardCharsets.UTF_8))+"/";
  String title=file.getFileName().toString(),name=title.toLowerCase(Locale.ROOT);
  byte[] data=read(file);
  if(name.endsWith(".png")){
   png(data,true);
   return new Asset("player",store(pack,"textures/"+folder+(slim?"slim/":"wide/"),data,".png"),"",title);
  }
  if(name.endsWith(".geo.json")){
   var geo=JsonParser.parseString(new String(data,StandardCharsets.UTF_8)).getAsJsonObject();
   if(!geo.has("minecraft:geometry")||geo.getAsJsonArray("minecraft:geometry").isEmpty()||texture==null)throw new IOException("请选择有效 GEO 模型和贴图");
   byte[] image=read(texture);png(image,false);
   return new Asset("geo",store(pack,"geo/"+folder,data,".geo.json"),store(pack,"textures/"+folder,image,".png"),title);
  }
  if(name.endsWith(".glb")){
   var b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
   if(data.length<20||b.getInt()!=0x46546c67||b.getInt()!=2||b.getInt()!=data.length||b.getInt(16)!=0x4e4f534a||b.getInt(12)<2||b.getInt(12)>data.length-20)throw new IOException("请选择 GLB 2.0");
   var doc=JsonParser.parseString(new String(data,20,b.getInt(12),StandardCharsets.UTF_8)).getAsJsonObject();
   for(String k:List.of("buffers","images"))if(doc.has(k))for(var e:doc.getAsJsonArray(k))if(e.getAsJsonObject().has("uri"))throw new IOException("请将贴图和数据内嵌到 GLB");
   return new Asset("glb",store(pack,"models/"+folder,data,".glb"),"",title);
  }
  throw new IOException("支持 PNG、GLB 和 GEO.JSON");
 }
}
