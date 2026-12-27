package com.thedims.snowgirl.creator;

import com.google.gson.*;
import com.google.gson.stream.JsonWriter;
import com.thedims.snowgirl.BakedPerformance;
import com.thedims.snowgirl.VertexBake;
import com.thedims.snowgirl.Scene;
import com.thedims.snowgirl.Scene.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.*;

final class BakeExport {
 private static final long MAX_SAMPLES=1_000_000; // Playback loads the entire scene.
 private static final Gson JSON=new Gson();
 private static final Gson HEADER=new GsonBuilder().addSerializationExclusionStrategy(new ExclusionStrategy(){
  public boolean shouldSkipClass(Class<?> c){return false;}
  public boolean shouldSkipField(FieldAttributes f){
   return f.getDeclaringClass()==Scene.class&&Collection.class.isAssignableFrom(f.getDeclaredClass())
       ||f.getDeclaringClass()==Track.class&&(f.getName().equals("keys")||f.getName().equals("curves"));
  }
 }).create();

 static void export(Studio p) throws Exception {
  // check() extends length. Validate on a separate header with read-only source lists.
  Scene s=HEADER.fromJson(HEADER.toJsonTree(p.s),Scene.class);
  s.tracks=p.s.tracks;s.cues=p.s.cues;s.recordings=p.s.recordings;s.requiredCapabilities=p.s.requiredCapabilities;
  s.backdrops=p.s.backdrops;
  s.check();
  if(s.logic.nodes().stream().anyMatch(n->n.op()==com.thedims.snowgirl.LogicGraph.Op.PHYSICS_START||n.op()==com.thedims.snowgirl.LogicGraph.Op.PHYSICS_STOP))
   throw new IllegalArgumentException("请先将物理积木的触发区间确定为时间轴动作");
  long remaining=MAX_SAMPLES;
  for(Track a:s.tracks){
   long span=s.length-a.keys.getFirst().t;
   if(span>=remaining/(weighted(a)?2:1))throw new IllegalArgumentException("烘焙超过 100 万个关键帧或权重点，请分段导出");
   remaining-=(span+1)*(weighted(a)?2:1);
  }
  String id=p.exportId();
  Path root=Files.createDirectories(p.root().resolve("snowgirl/bakes"));
  Path dir=Files.createTempDirectory(root,id+"-");
  Path scene=dir.resolve("scene.json"),manifest=dir.resolve("performance.json"),report=dir.resolve("dependencies.json");
  Path cache=dir.resolve(VertexBake.FILE);
  long captured;
  try {
   MessageDigest digest=MessageDigest.getInstance("SHA-256");
   try(var out=new JsonWriter(new BufferedWriter(new OutputStreamWriter(
       new DigestOutputStream(Files.newOutputStream(scene),digest),StandardCharsets.UTF_8)))){
    writeScene(s,out);
   }
   BakedPerformance bake=performance(s,id,HexFormat.of().formatHex(digest.digest()),cache);
   captured=bake.captures.stream().filter(c->c.frames>0).count();
   Files.writeString(manifest,bake.toJson());
   var details=JSON.toJsonTree(bake.dependencyReport()).getAsJsonObject();
   details.add("captures",JSON.toJsonTree(bake.captures));
   details.add("materials",JSON.toJsonTree(bake.materials));
   details.addProperty("redistributionAllowed",false);
   details.addProperty("authorization","本地预览；未提供模型、纹理、音频再分发许可，禁止打包转发");
   details.addProperty("boundary","仅采集 CPU 四边形；GeckoLib/BER 仅限缓冲输出，Flywheel GPU 实例不采集；图集布局须一致");
   try(var writer=Files.newBufferedWriter(report)){Scene.JSON.toJson(details,writer);}
  } catch(Exception ex){
   for(Path file:List.of(report,manifest,cache,scene,dir))try{Files.deleteIfExists(file);}catch(IOException e){ex.addSuppressed(e);}
   throw ex;
  }
  if(captured>0)com.thedims.snowgirl.Playback.previewBake(dir);
  p.message="动作已烘焙，顶点 "+captured+" 轨（仅本地，仍有依赖）：snowgirl/bakes/"+dir.getFileName();
 }

 private static BakedPerformance performance(Scene s,String id,String hash,Path cache)throws IOException{
  var b=new BakedPerformance();b.id=id;b.bakeLevel=BakedPerformance.BakeLevel.motion;
  b.sampling.tickEnd=s.length;b.sampling.framesPerSecond=20;
  var scene=new BakedPerformance.TargetResource();
  scene.id="motion";scene.target="scene.json";scene.contentHash=hash;scene.detached=false;
  b.resources.add(scene);
  Set<String> seen=new LinkedHashSet<>();
  class Requirements {
   void add(String kind,String value){
    if(value==null||value.isBlank()||!seen.add(kind+"="+value))return;
    var d=new BakedPerformance.Dependency();d.kind=kind;d.id=value;d.resolved=false;
    b.dependencies.add(d);
   }
  }
  var live=new Requirements();
  live.add("runtime","snowgirl");live.add("runtime","minecraft");
  live.add("anchor",s.anchorEntity);
  byte[] vertices=VertexBake.capture(s,b);
  Set<String> captured=new HashSet<>();
  if(vertices.length>0){
   Files.write(cache,vertices);
   var mesh=new BakedPerformance.TargetResource();mesh.id="vertices";mesh.target=VertexBake.FILE;
   mesh.contentHash=BakedPerformance.sha256(vertices);mesh.localOnly=true;
   for(var c:b.captures)if(c.frames>0){
    captured.add(c.track);mesh.captureSourceIds.add(c.track);
    live.add("source-assets",c.source);
   }
   for(var m:b.materials)live.add("texture",m.textureId);
   b.resources.add(mesh);b.bakeLevel=BakedPerformance.BakeLevel.visual;
  }
  for(String capability:s.requiredCapabilities)live.add("capability",capability);
  for(Track a:s.tracks){
   if("camera".equals(a.kind)||"bone".equals(a.kind))continue;
   if("physics".equals(a.authority))live.add("physics-not-simulated",a.name);
   if(captured.contains(a.name))continue;
   live.add(a.kind,a.id);
   live.add("texture",a.texture);
   live.add("appearance/"+a.appearanceKind,a.appearance);
   if(!a.animation.isBlank())live.add("animation",a.name+"/"+a.animation);
   switch(a.kind){
    case "glb","geo" -> live.add("model-renderer",a.kind);
    case "entity","item","block" -> live.add("registry-renderer/special-not-captured",a.kind+"/"+a.id);
    case "player" -> live.add("player-renderer",a.appearanceKind.isBlank()?"default":a.appearanceKind);
    default -> live.add("renderer",a.kind);
   }
  }
  for(Cue cue:s.cues)switch(cue.type()){
   case "sound","audio" -> live.add(cue.type(),cue.value());
   case "particle" -> live.add("particle","minecraft:end_rod");
  }
  for(var clip:s.recordings){
   b.captureSourceIds.add(clip.id);scene.captureSourceIds.add(clip.id);
   for(var actor:clip.actors)live.add("recorded-binding",actor.binding);
   for(var audio:clip.audio)live.add("recorded-audio",audio.value);
   for(var effect:clip.particles)live.add("recorded-particle",effect.particle);
   for(var event:clip.events)live.add("recorded-event",event.type);
  }
  return b;
 }

 private static boolean weighted(Track a){return "bone".equals(a.kind)&&a.curves.containsKey(Axis.WEIGHT);}
 private static void header(Object value,JsonWriter out)throws IOException{
  for(var e:HEADER.toJsonTree(value).getAsJsonObject().entrySet())JSON.toJson(e.getValue(),out.name(e.getKey()));
 }
 private static void writeScene(Scene s,JsonWriter out)throws IOException{
  out.beginObject();header(s,out);
  JSON.toJson(s.requiredCapabilities,List.class,out.name("requiredCapabilities"));
  JSON.toJson(s.recordings,List.class,out.name("recordings"));
  JSON.toJson(s.cues,List.class,out.name("cues"));
  Scene.JSON.toJson(s.backdrops,List.class,out.name("backdrops"));
  out.name("tracks").beginArray();
  for(Track a:s.tracks){
   Track b=HEADER.fromJson(HEADER.toJsonTree(a),Track.class);
   b.parent="";b.localX=b.localY=b.localZ=b.localYaw=b.localPitch=b.localRoll=0;
   b.inheritVelocity=false;b.spline=false;b.pathSpeed="linear";b.source="";
   b.authority="timeline";b.bindingKind="virtual";
   b.physics=null;b.physicsStart=-1;
   // Otherwise worldKey would snap the baked position back to the block grid.
   if("block".equals(b.objectKind))b.objectKind="display";
   out.beginObject();header(b,out);
   long first=a.keys.getFirst().t;
   out.name("keys").beginArray();
   for(long t=first;;t++){
    Key k=s.worldKey(a,t);k.t=t;k.curve="linear";
    if(!Float.isFinite(k.x+k.y+k.z+k.pitch+k.roll+k.yaw+k.scale+k.fov+k.shake)||k.scale<0||
       (k.scale==0&&!"bone".equals(a.kind))||k.fov<1||k.fov>175)
     throw new IllegalArgumentException("烘焙姿态超出回放范围："+a.name+" @ "+t);
    JSON.toJson(k,Key.class,out);
    if(t==s.length)break;
   }
   out.endArray().name("curves").beginObject();
   if(weighted(a)){
    out.name(Axis.WEIGHT.name()).beginArray();
    for(long t=first;;t++){
     JSON.toJson(new Point(t,a.value(Axis.WEIGHT,t,a.weight),"linear"),Point.class,out);
     if(t==s.length)break;
    }
    out.endArray();
   }
   out.endObject().endObject();
  }
  out.endArray().endObject();
 }
}
