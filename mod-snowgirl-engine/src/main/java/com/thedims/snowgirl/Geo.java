package com.thedims.snowgirl;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;
import java.util.Map;
import java.util.WeakHashMap;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoBone;
import org.joml.Quaternionf;

@net.neoforged.fml.common.EventBusSubscriber(modid="snowgirl_engine",value=net.neoforged.api.distmarker.Dist.CLIENT)
class Geo {
 @net.neoforged.bus.api.SubscribeEvent static void hideAnchor(software.bernie.geckolib.event.GeoRenderEvent.Entity.Pre event){
  if(Playback.anchor!=null&&event.getEntity()==Playback.anchor)event.setCanceled(true);
 }
 private static final Map<Scene.Track,ModelBounds> samples=new WeakHashMap<>();
 static AABB bounds(ResourceLocation id,Scene.Track a,Scene s,long tick){
  var model=GeckoLibCache.getBakedModels().get(id);if(model==null)return null;
  var poses=s.poses(a.name,tick);var cached=samples.get(a);
  if(cached!=null&&cached.matches(model,poses))return cached.box();
  var bounds=new ModelBounds(model,poses);var p=new PoseStack();var xyz=new Vector3f();
  for(var b:model.topLevelBones())bone(b,poses,p,null,bounds,xyz);
  samples.put(a,bounds);return bounds.box();
 }
 static void draw(ResourceLocation id,Scene.Track a,Scene s,long t,PoseStack p,MultiBufferSource buf){
  var model=GeckoLibCache.getBakedModels().get(id);if(model==null)throw new IllegalArgumentException(id.toString());
  var v=buf.getBuffer(RenderType.entityCutoutNoCull(ResourceLocation.parse(a.texture)));
  var poses=s.poses(a.name,t);
  for(var b:model.topLevelBones())bone(b,poses,p,v,null,null);
 }
 // 只读缓存，在当前栈叠加各轨道的局部姿势。
 private static void bone(GeoBone b,Map<String,Scene.Pose> poses,PoseStack p,VertexConsumer v,ModelBounds bounds,Vector3f xyz){
  p.pushPose();try{
   float x=b.getPivotX()/16,y=b.getPivotY()/16,z=b.getPivotZ()/16;
   p.translate(x,y,z);var bind=b.getInitialSnapshot();
   if(bind!=null)p.mulPose(new Quaternionf().rotationZYX(bind.getRotZ(),bind.getRotY(),bind.getRotX()));
   var pose=poses.get(b.getName());if(pose!=null){if(pose.sx()==0||pose.sy()==0||pose.sz()==0)return;p.translate(pose.x,pose.y,pose.z);p.mulPose(pose.q);p.scale(pose.sx(),pose.sy(),pose.sz());}
   p.translate(-x,-y,-z);
   for(var c:b.getCubes()){
    p.pushPose();try{var h=c.pivot().scale(1./16);var r=c.rotation();p.translate(h.x,h.y,h.z);p.mulPose(new Quaternionf().rotationZYX((float)r.z,(float)r.y,(float)r.x));p.translate(-h.x,-h.y,-h.z);
     for(var q:c.quads())if(q!=null)for(var u:q.vertices()){
      var w=u.position();
      if(bounds!=null){bounds.add(p.last().pose().transformPosition(w.x,w.y,w.z,xyz));continue;}
      var n=q.normal();v.addVertex(p.last(),w.x,w.y,w.z).setColor(-1).setUv(u.texU(),u.texV()).setOverlay(655360).setLight(15728880).setNormal(p.last(),n.x,n.y,n.z);
     }
    }finally{p.popPose();}
   }
   for(var child:b.getChildBones())bone(child,poses,p,v,bounds,xyz);
  }finally{p.popPose();}
 }
}
