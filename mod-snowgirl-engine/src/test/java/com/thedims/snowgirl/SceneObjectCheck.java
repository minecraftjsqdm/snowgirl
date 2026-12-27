package com.thedims.snowgirl;

import com.google.gson.JsonSyntaxException;
import java.util.function.Consumer;

public class SceneObjectCheck {
 private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 private static Scene.Track add(Scene s,String name,String type){
  Scene.Track a=new Scene.Track();a.name=name;a.kind="object";a.objectKind=type;
  a.put(new Scene.Key());s.tracks.add(a);return a;
 }
 private static void reject(Scene s,Consumer<Scene> change){
  Scene copy=Scene.JSON.fromJson(Scene.JSON.toJson(s),Scene.class);change.accept(copy);
  try{copy.check();}catch(IllegalArgumentException expected){return;}
  throw new AssertionError("非法轨道通过校验："+Scene.JSON.toJson(copy));
 }
 private static void backdropSeek(){
  Scene s=Scene.JSON.fromJson("{tracks:[{name:'cam',kind:'camera',keys:[{}]}]}",Scene.class).check();
  String[] states={"minecraft:chest[facing=east,waterlogged=true]","minecraft:air","minecraft:cobblestone"};
  for(int t:new int[]{2,0,1}){
   var frame=new Scene.Backdrop();frame.tick=t;frame.id="castle"+t;frame.name="castle";
   var chunk=new Scene.Chunk();chunk.x=-16;var cell=new Scene.Block();cell.x=15;cell.state=states[t];
   if(t==0)cell.nbt="{Items:[],CustomName:'castle'}";
   chunk.blocks.add(cell);frame.chunks.add(chunk);s.backdrops.add(frame);
  }
  for(int pass=0;pass<2;pass++){
   s=Scene.JSON.fromJson(Scene.JSON.toJson(s.check()),Scene.class).check();
   for(int tick:new int[]{0,1,0,2,1,0}){
    var map=s.backdropAt(tick);var cell=map.get(new net.minecraft.core.BlockPos(-1,0,0));
    require(map.size()==1&&cell.state.equals(states[tick])&&cell.nbt.equals(tick==0?"{Items:[],CustomName:'castle'}":""),"布景回拖 "+tick);
   }
  }
  System.out.println("Backdrop seek + JSON round-trip PASS");
 }
 private static void runtimePhysics(){
  backdropSeek();
  Scene s=Scene.JSON.fromJson("""
   {tracks:[{name:'cam',kind:'camera',keys:[{}]},
    {name:'ball',kind:'entity',keys:[{curve:'linear'},{t:16,x:16,yaw:80}]}]}
   """,Scene.class).check();
  var a=s.tracks.get(1);
  String keys=Scene.JSON.toJson(a.keys);
  var cfg=new MotionPhysics.Settings(8,0,0,0,0,2,0,0,0,MotionPhysics.Constraint.FREE,true,2);
  MotionPhysics.configure(s,a,2,cfg);
  require(s.worldKey(a,1).x==1&&s.worldKey(a,2).x==2&&s.worldKey(a,3).x==5,"接管边界及速度继承");
  require(s.worldKey(a,9).x==16&&s.worldKey(a,10).x==10,"末段平滑交还");
  require(s.worldKey(a,3).x==5&&s.worldKey(a,3).yaw==a.at(3).yaw,"倒拖重采样和旋转保留");
  var restored=Scene.JSON.fromJson(Scene.JSON.toJson(s),Scene.class).check();
  require(restored.worldKey(restored.tracks.get(1),3).x==5,"接管配置往返");
  reject(s,c->c.tracks.get(1).bindingKind="real");
  MotionPhysics.configure(s,a,-1,cfg);
  String saved=Scene.JSON.toJson(s);
  require(s.worldKey(a,3).x==3,"仅逻辑触发");
  MotionPhysics.trigger(s,"ball",2,true);MotionPhysics.trigger(s,"ball",4,false);
  require(s.worldKey(a,6).x==6&&s.worldKey(a,5).x==8&&s.worldKey(a,3).x==5,"提前交还与乱序采样");
  require(saved.equals(Scene.JSON.toJson(s))&&keys.equals(Scene.JSON.toJson(a.keys)),"事件不持久化且不改帧");
  MotionPhysics.reset(s);require(s.worldKey(a,3).x==3,"播放结束清除触发");
  MotionPhysics.configure(s,a,2,cfg);MotionPhysics.trigger(s,"ball",2,false);
  require(s.worldKey(a,3).x==3,"同刻停止取消接管");
 }
 private static void projection(){
  var eye=new net.minecraft.world.phys.Vec3(0,20,0);
  var top=new org.joml.Matrix4f().rotationX((float)Math.PI/2);
  var lens=new org.joml.Matrix4f().ortho(-8,8,-4,4,.05f,128);
  EditorViewport.frame(eye,lens,top);
  var a=EditorViewport.ray(.5,.5);var b=EditorViewport.ray(.75,.75);
  require(a.direction().distanceTo(b.direction())<.0001&&b.direction().y<-.9999,"俯视平行射线");
  require(b.from().distanceTo(new net.minecraft.world.phys.Vec3(4,19.95,2))<.0001,"正交离轴拾取");
  var key=new Scene.Key();key.x=4;key.z=2;
  var target=new EditorViewport.Box(key,new net.minecraft.world.phys.AABB(-.5,-.5,-.5,.5,.5,.5));
  require(target.intersect(null,b.from(),b.from().add(b.direction().scale(40)))!=null,"正交射线命中离轴方块");
  var delta=EditorViewport.dragVector(net.minecraft.world.phys.Vec3.ZERO,.5,.5,.75,.75);
  require(delta.distanceTo(new net.minecraft.world.phys.Vec3(4,0,2))<.0001,"俯视拖动保持高度");
  EditorViewport.frame(eye,lens.setPerspective(1,2,.05f,128),top);
  var r=EditorViewport.ray(.75,.75);
  require(r.from().subtract(eye).normalize().dot(r.direction())>.9999&&r.direction().x>0&&r.direction().z>0,"透视离轴射线");
  EditorViewport.clear();require(EditorViewport.ray(.5,.5)==null,"退出后清理视口");
  System.out.println("Viewport projection PASS: parallel and perspective rays, picking, drag, cleanup");
 }
 private static void viewport(){
  var key=new Scene.Key();key.z=3;key.scale=2;
  var cube=new net.minecraft.world.phys.AABB(-.5,-.5,-.5,.5,.5,.5);
  var box=new EditorViewport.Box(key,cube);
  var zero=net.minecraft.world.phys.Vec3.ZERO;
  var hit=box.intersect(null,zero,zero.add(0,0,10));
  require(hit!=null&&Math.abs(hit.point().z-2)<.0001&&hit.normal().z<-.999,"拾取近表面");
  require(box.intersect(null,zero,zero.add(0,0,1))==null&&box.intersect(null,zero,zero.add(8,0,2))==null,"遮挡与射线未命中");
  require(Math.abs(box.place(hit.point(),hit.normal(),true).z-.998)<.0001,"贴墙吸附保留间隙");
  var actor=new EditorViewport.Box(new Scene.Key(),new net.minecraft.world.phys.AABB(-.4,0,-.25,.4,1.8,.25));
  require(Math.abs(actor.place(zero,zero.add(0,1,0),false).y-.002)<.0001,"贴地脚底对齐");
  require(Math.abs(actor.place(zero,zero.add(0,-1,0),false).y+1.802)<.0001,"贴天花板头顶对齐");
  key.yaw=45;var rotated=new EditorViewport.Box(key,cube);
  var corner=rotated.place(zero,zero.add(1,0,0),false);
  require(Math.abs(corner.x-Math.sqrt(2)-.002)<.0001,"旋转缩放包围盒支撑距离");
  var normal=zero.add(1,0,1).normalize();
  require(Math.abs(rotated.place(zero.add(.13,0,-.13),normal,true).dot(normal)-1.002)<.0001,"斜面吸附不改变法线深度");
  var scene=new Scene();var parent=add(scene,"root","structure");parent.put(key);
  var child=add(scene,"part","display");child.parent="root";child.localYaw=27;child.localX=2;
  var local=new Scene.Key();scene.setWorldPosition(child,0,local,1,2,3);child.put(local);
  var result=scene.worldKey(child,0);
  require(Math.abs(result.x-1)+Math.abs(result.y-2)+Math.abs(result.z-3)<.0001,"子模型坐标往返");
 }
 public static void main(String[] args){
  projection();viewport();
  runtimePhysics();
  Scene s=Scene.JSON.fromJson("""
   {"tracks":[{"name":"cam","kind":"camera","keys":[{"t":0}]}]}
   """,Scene.class).check();
  Scene.Track old=s.tracks.getFirst();
  require(old.objectKind.isEmpty()&&old.parent.isEmpty()&&old.structureId.isEmpty()&&old.bindingKind.equals("virtual")
   &&old.authority.equals("timeline")&&!old.inheritVelocity&&!old.visibilityPaused,"旧 JSON 默认值");
  Scene.Track root=add(s,"root","structure");root.structureId="rig";root.authority="static";
  Scene.Track part=add(s,"part","structure");part.parent="rig";
  Scene.Track block=add(s,"block","block");block.parent="part";block.bindingKind="mapped";
  block.blockX=-2;block.blockY=4;block.blockZ=9;block.localX=1;block.localPitch=90;
  block.inheritVelocity=true;block.visibilityPaused=true;
  Scene.Track actor=add(s,"actor","entity");actor.authority="physics";actor.bindingKind="real";
  add(s,"label","display").authority="recorded";
  Scene.Track child=Scene.JSON.fromJson(Scene.JSON.toJson(s.check()),Scene.class).check().tracks.get(3);
  require(child.blockX==-2&&child.blockY==4&&child.blockZ==9&&child.parent.equals("part")
   &&child.inheritVelocity&&child.visibilityPaused,"子对象往返");
  root.keys.getFirst().yaw=90;root.keys.getFirst().scale=2;root.keys.getFirst().x=5;
  part.localX=1;actor.parent="part";actor.keys.getFirst().x=2;
  var nested=s.worldKey(actor,0);
  require(Math.abs(nested.x-5)<1e-4&&Math.abs(nested.z-6)<1e-4&&nested.scale==2,"嵌套世界坐标");
  require(actor.keys.getFirst().x==2,"只读求值");
  Scene.Pose parent=new Scene.Pose();parent.x=5;parent.y=6;parent.z=7;parent.scale=2;
  parent.q.rotationY((float)-Math.PI/2);
  Scene.Pose world=child.detachedPose(parent,0.5f);
  require(Math.abs(world.x-5)<1e-5&&world.y==6&&Math.abs(world.z-9)<1e-5&&world.scale==1,"世界位置与缩放");
  var up=world.q.transform(new org.joml.Vector3f(0,1,0));
  require(up.distance(-1,0,0)<1e-5,"父子旋转顺序");
  parent.q.identity();require(world.q.transform(new org.joml.Vector3f(0,1,0)).distance(up)<1e-5,"姿态独立");
  var future=Scene.JSON.fromJson(Scene.JSON.toJson(s.check()),Scene.class);
  future.tracks.get(3).objectKind="future_type";
  var kept=future.check();
  require(kept.tracks.get(3).objectKind.equals("future_type")&&kept.tracks.size()==s.tracks.size(),"未知对象类型保留");
  require(Scene.JSON.fromJson(Scene.JSON.toJson(kept),Scene.class).tracks.get(3).objectKind.equals("future_type"),"未知对象往返");
  var extended=Scene.JSON.fromJson("{futureScene:1,tracks:[{keys:[{}]},{name:'test',kind:'future',objectKind:'future_type',extra:{n:[2,null],flag:null},keys:[{futureKey:3}]}]}",Scene.class).check();
  java.util.Collections.swap(extended.tracks,0,1);
  var testTrack=extended.tracks.getFirst();testTrack.name="renamed";testTrack.keys.set(0,testTrack.keys.getFirst().copy());
  var saved=com.google.gson.JsonParser.parseString(Scene.JSON.toJson(extended)).getAsJsonObject();
  var obj=saved.getAsJsonArray("tracks").get(0).getAsJsonObject();
  require(saved.get("futureScene").getAsInt()==1&&obj.get("name").getAsString().equals("renamed")&&obj.get("kind").getAsString().equals("future")
    &&obj.get("extra").equals(com.google.gson.JsonParser.parseString("{n:[2,null],flag:null}"))
    &&obj.getAsJsonArray("keys").get(0).getAsJsonObject().get("futureKey").getAsInt()==3,"重排和编辑后保留扩展参数");
  reject(s,c->c.tracks.get(3).bindingKind=null);
  reject(s,c->c.tracks.get(3).authority="bad");reject(s,c->c.tracks.get(3).localZ=Float.NaN);
  reject(s,c->c.tracks.get(3).localRoll=Float.POSITIVE_INFINITY);
  reject(s,c->c.tracks.get(3).parent="missing");reject(s,c->c.tracks.get(3).parent="actor");
  reject(s,c->c.tracks.get(1).parent="part");reject(s,c->c.tracks.get(2).parent="part");
  reject(s,c->c.tracks.get(2).structureId="rig");
  try{Scene.JSON.fromJson("{\"blockX\":1.5}",Scene.Track.class);throw new AssertionError("非整数格坐标");}
  catch(JsonSyntaxException expected){}
  System.out.println("SceneObjectCheck OK");
 }
}
