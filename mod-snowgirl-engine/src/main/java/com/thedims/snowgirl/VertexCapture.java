package com.thedims.snowgirl;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/** Only completed CPU quads are portable across renderer calls. */
final class VertexCapture implements MultiBufferSource {
 static final int STRIDE=44;
 private static final Pattern TEXTURE=Pattern.compile("Optional\\[([a-z0-9_.-]+:[a-z0-9_./-]+)]");
 enum Layer {
  solid,cutout,mipped,translucent,entitySolid,entityCutout,noCull,alpha,alphaCull,itemAlpha,smooth;
  RenderType type(ResourceLocation id){
   return switch(this){
    case solid->RenderType.solid(); case cutout->RenderType.cutout();
    case mipped->RenderType.cutoutMipped(); case translucent->RenderType.translucent();
    case entitySolid->RenderType.entitySolid(id); case entityCutout->RenderType.entityCutout(id);
    case noCull->RenderType.entityCutoutNoCull(id); case alpha->RenderType.entityTranslucent(id);
    case alphaCull->RenderType.entityTranslucentCull(id); case itemAlpha->RenderType.itemEntityTranslucentCull(id);
    case smooth->RenderType.entitySmoothCutout(id);
   };
  }
 }
 record Material(Layer layer,ResourceLocation texture){
  String id(){return layer+"/"+texture;}
  static Material identify(RenderType type){
   var atlas=InventoryMenu.BLOCK_ATLAS;
   for(var layer:Layer.values())if(layer.type(atlas)==type)return new Material(layer,atlas);
   // 1.21.1 has no public texture getter. Accept a hint only if the factory returns the same instance.
   var matcher=TEXTURE.matcher(type.toString());
   if(matcher.find()){
    var id=ResourceLocation.parse(matcher.group(1));
    if(id.getPath().startsWith("dynamic/"))throw new IllegalArgumentException("动态贴图无法跨会话恢复: "+id);
    for(var layer:Layer.values())if(layer.type(id)==type)return new Material(layer,id);
   }
   throw new IllegalArgumentException("不支持的渲染层: "+type.toString().split(":",2)[0]);
  }
 }
 private final Map<RenderType,Sink> batches=new LinkedHashMap<>();
 private final int budget;
 int count;
 VertexCapture(int budget){this.budget=budget;}
 public VertexConsumer getBuffer(RenderType type){return batches.computeIfAbsent(type,k->new Sink());}
 void write(DataOutputStream out,Set<Material> materials)throws IOException{
  if(count==0)throw new IllegalArgumentException("无 CPU 顶点（Flywheel 实例化或 GPU 直绘不可转换）");
  for(var entry:batches.entrySet()){
   var sink=entry.getValue();sink.finish();
   if(sink.vertices.isEmpty())continue;
   if(sink.vertices.size()%4!=0)throw new IllegalArgumentException("四边形不完整");
   var mat=Material.identify(entry.getKey());materials.add(mat);
   out.writeUTF(mat.id());out.writeInt(sink.vertices.size());
   for(var v:sink.vertices){
    out.writeFloat(v.x);out.writeFloat(v.y);out.writeFloat(v.z);out.writeInt(v.color);
    out.writeFloat(v.u);out.writeFloat(v.v);out.writeInt(v.overlay);out.writeInt(v.light);
    out.writeFloat(v.nx);out.writeFloat(v.ny);out.writeFloat(v.nz);
   }
  }
  out.writeUTF("");
 }
 private static final class Vertex {
  float x,y,z,u=Float.NaN,v,nx=Float.NaN,ny,nz;
  int color=-1,overlay=655360,light=15728880;
 }
 private final class Sink implements VertexConsumer {
  final List<Vertex> vertices=new ArrayList<>();
  Vertex p;
  void finish(){
   if(p!=null&&!Float.isFinite(p.x+p.y+p.z+p.u+p.v+p.nx+p.ny+p.nz))throw new IllegalArgumentException("缺少 UV、法线或坐标无效");
  }
  public VertexConsumer addVertex(float x,float y,float z){
   finish();if(++count>budget)throw new IllegalArgumentException("顶点预算超限，请分段烘焙");
   p=new Vertex();p.x=x;p.y=y;p.z=z;vertices.add(p);return this;
  }
  @Override public VertexConsumer misc(VertexFormatElement element,int... rawData){
   throw new IllegalArgumentException("不支持扩展顶点属性: "+element);
  }
  public VertexConsumer setColor(int r,int g,int b,int a){p.color=a<<24|r<<16|g<<8|b;return this;}
  public VertexConsumer setUv(float u,float v){p.u=u;p.v=v;return this;}
  public VertexConsumer setUv1(int u,int v){p.overlay=u|v<<16;return this;}
  public VertexConsumer setUv2(int u,int v){p.light=u|v<<16;return this;}
  public VertexConsumer setNormal(float x,float y,float z){p.nx=x;p.ny=y;p.nz=z;return this;}
 }
}
