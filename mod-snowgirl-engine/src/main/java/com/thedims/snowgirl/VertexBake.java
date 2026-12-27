package com.thedims.snowgirl;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.RenderShape;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import static com.thedims.snowgirl.VertexCapture.*;

/** Local 20 Hz stage-space samples. No source renderer or animation evaluator runs during replay. */
public final class VertexBake {
 public static final String FILE="vertices.bin";
 private static final int MAGIC=0x53475601, MAX_BYTES=32<<20, MAX_FRAMES=4096;
 private record Batch(Material material,int offset,int size){}
 private record Track(long start,List<List<Batch>> frames){}
 private final Map<String,Track> tracks=new HashMap<>();
 private final ByteBuffer data;
 private VertexBake(byte[] bytes){data=ByteBuffer.wrap(bytes).asReadOnlyBuffer();}

 public static byte[] capture(Scene scene,BakedPerformance bake)throws IOException{
  var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);out.writeInt(MAGIC);
  Set<Material> used=new LinkedHashSet<>();int remaining=MAX_FRAMES;
  for(var a:scene.tracks){
   if("camera".equals(a.kind)||"bone".equals(a.kind))continue;
   var c=new BakedPerformance.Capture();bake.captures.add(c);
   c.track=a.name;c.source=a.kind+":"+a.id;c.firstTick=a.keys.getFirst().t;c.renderer=a.kind;
   try{
    if(Scene.unknownVisual(a))throw new IllegalArgumentException("未知模型或对象类型："+a.kind+"/"+a.objectKind);
    if(a.visibilityPaused||!"virtual".equals(a.bindingKind))throw new IllegalArgumentException("暂停或实时绑定对象");
    if("physics".equals(a.authority))throw new IllegalArgumentException("请先将实时物理录制为关键帧");
    long span=scene.length-c.firstTick;
    if(span<0||span>=remaining)throw new IllegalArgumentException("超过本地采样帧预算，请分段烘焙");
    var part=new ByteArrayOutputStream();var writer=new DataOutputStream(part);
    writer.writeUTF(a.name);writer.writeLong(c.firstTick);writer.writeInt((int)span+1);
    Set<Material> materials=new LinkedHashSet<>();long vertices=0;
    for(int i=0;i<=span;i++){
     remaining--;
     var sink=new VertexCapture(Math.min(65536,(MAX_BYTES-bytes.size()-part.size())/STRIDE));
     draw(scene,a,c.firstTick+i,sink,c);sink.write(writer,materials);vertices+=sink.count;
     if(bytes.size()+part.size()>MAX_BYTES)throw new IllegalArgumentException("顶点缓存超过 32 MiB");
    }
    part.writeTo(out);used.addAll(materials);c.frames=span+1;c.vertices=vertices;
    for(var mat:materials)c.materialIds.add(mat.id());
   }catch(RuntimeException|LinkageError|AssertionError ex){
    c.failure=ex.getClass().getSimpleName()+": "+Objects.toString(ex.getMessage(),"渲染器不可转换");
   }
  }
  for(var mat:used){
   var m=new BakedPerformance.MaterialTexture();m.materialId=mat.id();m.textureId=mat.texture().toString();m.uvSet="uv0";
   m.metadata.addProperty("layer",mat.layer().name());bake.materials.add(m);
  }
  return used.isEmpty()?new byte[0]:bytes.toByteArray();
 }
 private static void draw(Scene scene,Scene.Track a,long tick,VertexCapture sink,BakedPerformance.Capture c){
  var k=scene.worldKey(a,tick);var pose=new PoseStack();pose.translate(k.x,k.y,k.z);pose.mulPose(k.rotation());pose.scale(k.sx(),k.sy(),k.sz());
  var id=ResourceLocation.parse(a.id);
  if((a.kind.equals("item")||a.kind.equals("entity"))&&id.equals(StudioModels.CART)){
   c.renderer="proxy/cart";StudioModels.cart(pose,sink,a.kind.equals("entity"));return;
  }
  if(a.kind.equals("entity")&&id.equals(StudioModels.PACKAGE)){
   c.renderer="proxy/package";StudioModels.packageBox(pose,sink);return;
  }
  if((a.kind.equals("block")||a.kind.equals("item"))&&StudioModels.machine(id,pose,sink,tick)){
   c.renderer="proxy/create (CPU, not Flywheel instances)";return;
  }
  switch(a.kind){
   case "block"->{
    var state=BuiltInRegistries.BLOCK.getOptional(id).orElseThrow().defaultBlockState();
    if(state.hasBlockEntity()){
     c.renderer="block-entity";pose.translate(-.5,-.5,-.5);
     if(state.getRenderShape()==RenderShape.MODEL)Playback.mc().getBlockRenderer().renderSingleBlock(state,pose,sink,15728880,655360);
     int shell=sink.count;
     if(!StudioBlockEntities.draw(state,pose,sink,tick)||sink.count==shell)throw new IllegalArgumentException("方块实体未输出顶点，拒绝仅采集外壳");
    }else if(!StudioAssets.block(id,pose,sink,tick))throw new IllegalArgumentException("方块模型不可转换");
   }
   case "item"->StudioAssets.item(id,pose,sink);
   case "entity"->{if(!StudioEntities.draw(id,pose,sink,tick))throw new IllegalArgumentException("实体渲染器不可用");}
   case "player"->Playback.drawPlayers(a,scene,pose,sink,tick,null,1);
   case "geo"->Geo.draw(id,a,scene,tick,pose,sink);
   case "glb"->GlbRenderer.draw(id,a,scene,tick,pose,sink);
   default->throw new IllegalArgumentException("未采集动态角色或未知类型: "+a.kind);
  }
 }

 public static VertexBake load(Path dir)throws IOException{
  try{
   var manifest=BakedPerformance.fromJson(Files.readString(dir.resolve("performance.json")));
   var result=new VertexBake(new byte[0]);
   var resource=manifest.resources.stream().filter(r->FILE.equals(r.target)).findFirst();
   if(resource.isEmpty())return result;
   byte[] bytes;
   try(var in=Files.newInputStream(dir.resolve(FILE))){bytes=in.readNBytes(MAX_BYTES+1);}
   if(bytes.length>MAX_BYTES||!resource.get().matches(bytes))throw new IOException("顶点缓存大小或 SHA-256 不符");
   result=new VertexBake(bytes);result.index(bytes);return result;
  }catch(RuntimeException ex){throw new IOException("顶点烘焙清单或数据无效",ex);}
 }
 private void index(byte[] bytes)throws IOException{
  var in=new DataInputStream(new ByteArrayInputStream(bytes));int remaining=MAX_FRAMES;
  if(in.readInt()!=MAGIC)throw new IOException("未知顶点格式");
  while(in.available()>0){
   String name=in.readUTF();long start=in.readLong();int n=in.readInt();
   if(start<0||n<=0||n>remaining||tracks.containsKey(name))throw new IOException("轨道范围无效");
   remaining-=n;List<List<Batch>> frames=new ArrayList<>();
   for(int i=0;i<n;i++){
    List<Batch> frame=new ArrayList<>();
    for(String key=in.readUTF();!key.isEmpty();key=in.readUTF()){
     int slash=key.indexOf('/');var mat=new Material(Layer.valueOf(key.substring(0,slash)),ResourceLocation.parse(key.substring(slash+1)));
     int size=in.readInt();if(size<=0||size%4!=0||size>in.available()/STRIDE)throw new IOException("顶点数无效");
     frame.add(new Batch(mat,bytes.length-in.available(),size));in.skipNBytes(size*STRIDE);
    }
    if(frame.isEmpty())throw new IOException("空顶点帧");frames.add(frame);
   }
   tracks.put(name,new Track(start,frames));
  }
 }
 public boolean replay(String name,long tick,PoseStack pose,MultiBufferSource buffers,double dx,double dy,double dz){
  var track=tracks.get(name);if(track==null||tick<track.start||tick-track.start>=track.frames.size())return false;
  var frame=track.frames.get((int)(tick-track.start));var b=data.duplicate();pose.pushPose();
  try{
   pose.translate(dx,dy,dz);
   for(var batch:frame){
    var mat=batch.material;var out=buffers.getBuffer(mat.layer().type(mat.texture()));b.position(batch.offset);
    for(int i=0;i<batch.size;i++)out.addVertex(pose.last(),b.getFloat(),b.getFloat(),b.getFloat()).setColor(b.getInt())
      .setUv(b.getFloat(),b.getFloat()).setOverlay(b.getInt()).setLight(b.getInt()).setNormal(pose.last(),b.getFloat(),b.getFloat(),b.getFloat());
   }
   return true;
  }finally{pose.popPose();}
 }
}
