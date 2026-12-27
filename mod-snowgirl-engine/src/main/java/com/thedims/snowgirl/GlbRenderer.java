package com.thedims.snowgirl;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;
import java.io.*;
import java.nio.ByteBuffer;

final class GlbRenderer {
 private static final Map<ResourceLocation,Glb> models=new HashMap<>();
 private record Sample(String animation,long time,boolean loop,ModelBounds bounds){}
 private static final Map<Scene.Track,Sample> samples=new WeakHashMap<>();
 private static final Map<byte[],ResourceLocation> textures=new HashMap<>();
 private static final ResourceLocation WHITE=ResourceLocation.parse("minecraft:textures/block/white_concrete.png");
 static void clear(){
  samples.clear();models.clear();textures.values().stream().filter(id->!id.equals(WHITE)).forEach(Playback.mc().getTextureManager()::release);textures.clear();
 }
 private static Glb load(ResourceLocation id){
  Glb.check(models.size()<8);
  try(var in=Playback.mc().getResourceManager().open(id)){return Glb.parse(in.readNBytes(Glb.LIMIT+1));}
  catch(IOException ex){throw new IllegalArgumentException("无法打开模型："+id,ex);}
 }
 private static ResourceLocation upload(byte[] data){
  try{
   var b=ByteBuffer.wrap(data);Glb.check(b.getLong()==0x89504e470d0a1a0aL&&b.getInt()==13&&b.getInt()==0x49484452);
   int w=b.getInt(),h=b.getInt();Glb.check(w>0&&h>0&&w<=2048&&h<=2048&&textures.size()<8);
   var texture=new DynamicTexture(NativeImage.read(new ByteArrayInputStream(data)));
   try{return Playback.mc().getTextureManager().register("snowgirl_glb",texture);}catch(RuntimeException ex){texture.close();throw ex;}
  }catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("内嵌贴图无法加载，使用白色材质",ex);return WHITE;}
 }
 static AABB bounds(ResourceLocation id,Scene.Track a,Scene s,long tick){
  if(a.keys.isEmpty())return null;
  try{return render(id,a,s,tick,null,null).box();}
  catch(IllegalArgumentException ex){return null;}
 }
 static void draw(ResourceLocation id,Scene.Track actor,Scene scene,long time,PoseStack stack,MultiBufferSource buf){
  render(id,actor,scene,time,stack,buf);
 }
 private static ModelBounds render(ResourceLocation id,Scene.Track actor,Scene scene,long time,PoseStack stack,MultiBufferSource buf){
  var model=models.computeIfAbsent(id,GlbRenderer::load);
  var poses=scene.poses(actor.name,time);
  long elapsed=actor.animation.isEmpty()?0:time-actor.keys.getFirst().t;
  var cached=samples.get(actor);
  boolean hit=cached!=null&&cached.time==elapsed&&cached.loop==actor.loop&&cached.animation.equals(actor.animation)&&cached.bounds.matches(model,poses);
  if(hit&&buf==null)return cached.bounds;
  var bounds=hit?cached.bounds:new ModelBounds(model,poses);
  var world=model.sample(actor.animation,(float)elapsed,actor.loop,poses);
  var xyz=new Vector3f();var normal=new Vector3f();var blend=new Matrix4f();var nm=new Matrix3f();
  for(var part:model.parts){
   var palette=Glb.palette(part,world);
   // 首次绘制前的查询只处理实际引用的顶点，不加载材质。
   if(buf==null){
    var used=new BitSet();for(int i:part.indices())used.set(i);
    for(int i=used.nextSetBit(0);i>=0;i=used.nextSetBit(i+1)){
     Glb.vertex(part,i,palette,blend,xyz,normal,nm);bounds.add(xyz);
    }
    continue;
   }
   var texture=!actor.texture.isEmpty()?ResourceLocation.parse(actor.texture):part.image()<0?WHITE:textures.computeIfAbsent(model.images.get(part.image()),GlbRenderer::upload);
   var v=buf.getBuffer(RenderType.entityCutoutNoCull(texture));
   // 实体管线按四边形提交，第四个顶点复用第三个。
   for(int t=0;t<part.indices().length;t+=3)for(int k=0;k<4;k++){
    int i=part.indices()[t+Math.min(k,2)];if(k<3){Glb.vertex(part,i,palette,blend,xyz,normal,nm);if(!hit)bounds.add(xyz);}
    v.addVertex(stack.last(),xyz.x,xyz.y,xyz.z).setColor(-1).setUv(part.uv()[2*i],part.uv()[2*i+1]).setOverlay(655360).setLight(15728880).setNormal(stack.last(),normal.x,normal.y,normal.z);
   }
  }
  if(!hit)samples.put(actor,new Sample(actor.animation,elapsed,actor.loop,bounds));
  return bounds;
 }
}

// 每条轨道只保留最近一次采样；同一时间点编辑骨骼也要失效。
final class ModelBounds {
 private final Object model;
 private final Map<String,Scene.Pose> poses;
 private final Vector3f min=new Vector3f(Float.POSITIVE_INFINITY),max=new Vector3f(Float.NEGATIVE_INFINITY);
 ModelBounds(Object model,Map<String,Scene.Pose> poses){this.model=model;this.poses=poses;}
 boolean matches(Object model,Map<String,Scene.Pose> poses){
  if(this.model!=model||this.poses.size()!=poses.size())return false;
  for(var entry:poses.entrySet()){
   var p=entry.getValue();var old=this.poses.get(entry.getKey());
   if(old==null||old.x!=p.x||old.y!=p.y||old.z!=p.z||old.sx()!=p.sx()||old.sy()!=p.sy()||old.sz()!=p.sz()||!old.q.equals(p.q))return false;
  }
  return true;
 }
 void add(Vector3f xyz){min.min(xyz);max.max(xyz);}
 AABB box(){return min.isFinite()&&max.isFinite()?new AABB(min.x,min.y,min.z,max.x,max.y,max.z):null;}
}
