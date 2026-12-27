package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Scene;
import com.thedims.snowgirl.MotionPhysics;
import com.thedims.snowgirl.Scene.Axis;
import com.thedims.snowgirl.Scene.Track;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class TimelineCheck {
 static void require(boolean ok){if(!ok)throw new AssertionError();}
 static Track add(Scene scene,String name,String kind){
  var a=new Track();a.name=name;a.kind=kind;a.keys.add(new Scene.Key());scene.tracks.add(a);return a;
 }
 static Scene snapshot(Scene scene){return Scene.JSON.fromJson(Scene.JSON.toJson(scene),Scene.class);}
 static void rejected(Scene scene,Track a){
  var before=Scene.JSON.toJson(scene);
  try{ObjectCopies.duplicate(scene,List.of(a),true);throw new AssertionError();}
  catch(IllegalArgumentException expected){require(before.equals(Scene.JSON.toJson(scene)));}
 }
 static void objectCopies(){
  Scene s=new Scene();var camera=add(s,"cam","camera");
  var base=add(s,"root","block");base.objectKind="structure";base.structureId="root-id";
  var actor=Scene.JSON.fromJson("{\"name\":\"actor\",\"kind\":\"entity\",\"future\":[1],\"keys\":[{\"x\":3,\"futureKey\":true}]}",Track.class);
  s.tracks.add(actor);actor.parent=base.structureId;camera.target=actor.name;
  var part=add(s,"part","block");part.parent=base.name;
  base.group=actor.group=base.sceneGroup=actor.sceneGroup="group";
  var bone=add(s,"arm","bone");bone.target=actor.name;bone.id="arm";
  for(var axis:Axis.values())actor.curves.put(axis,new ArrayList<>(List.of(new Scene.Point(0,1,"linear"))));
  bone.locked=true;rejected(s,base);bone.locked=false;
  var copies=ObjectCopies.duplicate(s,List.of(base,actor),true);
  var b=copies.get(base);var a=copies.get(actor);var arm=copies.get(bone);
  require(copies.size()==4&&!copies.containsKey(camera)&&!b.structureId.equals(base.structureId));
  require(a.parent.equals(b.structureId)&&copies.get(part).parent.equals(b.name)&&arm.target.equals(a.name));
  require(a.group.equals(b.group)&&a.sceneGroup.equals(b.sceneGroup)&&!a.group.equals(a.sceneGroup));
  require(!a.group.equals(actor.group)&&!a.sceneGroup.equals(actor.sceneGroup));
  require(!a.linkId.isEmpty()&&a.linkId.equals(actor.linkId)&&!b.linkId.equals(a.linkId)&&b.linkId.equals(base.linkId));
  var json=Scene.JSON.toJsonTree(a).getAsJsonObject();
  require(json.has("future")&&json.getAsJsonArray("keys").get(0).getAsJsonObject().has("futureKey"));
  for(var axis:Axis.values())require(a.curves.get(axis).getFirst()!=actor.curves.get(axis).getFirst());
  var key=actor.keys.getFirst();var pose=bone.keys.getFirst();var before=snapshot(s);
  a.keys.getFirst().x=9;a.localRoll=33;a.pathSpeed="in";a.spline=true;a.locked=true;
  for(var axis:Axis.values())a.curves.get(axis).getFirst().value=.5f;
  a.texture="test";a.id="actor-id";a.appearance="skin";a.animation="walk";a.physicsStart=0;
  a.physics=new MotionPhysics.Settings(10,.1,0,.1,.2,1,2,3,.5,MotionPhysics.Constraint.FREE,false,0);
  ObjectCopies.synchronize(before,s);
  require(actor.keys.getFirst()==key&&key.x==3&&actor.localRoll==0&&!actor.spline&&!actor.locked&&actor.pathSpeed.equals("linear"));
  require(actor.physics.equals(a.physics)&&actor.physicsStart==0&&actor.id.equals(a.id)&&actor.texture.equals("test")&&actor.appearance.equals("skin"));
  require(actor.animation.equals("walk")&&base.animation.isEmpty()&&bone.keys.getFirst()==pose);
  for(var axis:Axis.values())require(actor.curves.get(axis).getFirst().value==(switch(axis){case FOV,SHAKE,WEIGHT->.5f;case X,Y,Z,YAW,PITCH,ROLL,SCALE,SCALE_X,SCALE_Y,SCALE_Z->1f;}));
  a.locked=false;before=snapshot(s);actor.animation="run";bone.keys.getFirst().yaw=45;
  var head=add(s,"head","bone");head.target=actor.name;head.id="head";
  ObjectCopies.synchronize(before,s);
  require(a.animation.equals("run")&&arm.keys.getFirst().yaw==45&&arm.keys.getFirst()!=pose&&a.keys.getFirst().x==9);
  var other=s.tracks.stream().filter(t->t.id.equals("head")&&t.target.equals(a.name)).findFirst().orElseThrow();
  before=snapshot(s);s.tracks.remove(other);ObjectCopies.synchronize(before,s);
  require(!s.tracks.contains(head)&&s.tracks.contains(arm)&&s.tracks.contains(bone));
  before=snapshot(s);var armKey=arm.keys.getFirst();armKey.roll=20;
  ObjectCopies.synchronize(before,s);
  require(bone.keys.getFirst().roll==20&&arm.keys.getFirst()==armKey);
  var independent=ObjectCopies.duplicate(s,List.of(a),false).get(a);
  require(independent.linkId.isEmpty()&&independent.parent.equals(a.parent)&&!a.linkId.isEmpty());
  before=snapshot(s);a.linkId="";actor.animation="idle";ObjectCopies.synchronize(before,s);
  require(a.animation.equals("run")&&independent.animation.equals("run"));
  before=snapshot(s);s.tracks.remove(b);base.texture="new";int size=s.tracks.size();ObjectCopies.synchronize(before,s);
  require(s.tracks.size()==size&&!s.tracks.contains(b));
  while(s.tracks.size()<255)add(s,"filler"+s.tracks.size(),"block");
  rejected(s,independent);
  System.out.println("Object copies PASS: structure, groups, links, curves, physics, pose, unlink, limits");
 }
 static void transformations(){
  Scene s=new Scene();var a=add(s,"A","item");var b=add(s,"B","item");
  a.keys.getFirst().x=-1;b.keys.getFirst().x=1;
  var transform=new ObjectTransform(s,List.of(a,b),0,true);
  var turn=new org.joml.Quaternionf().rotateY((float)Math.PI/2);
  var shift=new org.joml.Vector3f(2,3,4);
  for(int i=0;i<20;i++)transform.apply(shift,turn,2);
  require(Math.abs(a.at(0).z-6)<.001&&Math.abs(b.at(0).z-2)<.001&&a.at(0).scale==2&&b.at(0).scale==2);
  require(Math.abs(a.at(0).x-2)<.001&&b.at(0).y==3&&a.keys.size()==1);
  var end=a.at(0).copy();end.t=80;end.y+=3;a.put(end);a.curves.put(Axis.Y,a.editable(Axis.Y));
  var copy=ObjectCopies.duplicate(s,List.of(a),true).get(a);var snapshot=snapshot(s);
  var drag=new ObjectTransform(s,List.of(copy),40,true);
  for(int i=0;i<20;i++)drag.offsetCopies(shift);
  ObjectCopies.synchronize(snapshot,s);
  require(copy.keys.size()==2&&copy.at(80).y==9&&copy.at(0).y==6&&a.at(0).y==3&&a.at(80).y==6);
  require(Math.abs(copy.at(0).x-4)<.001&&Math.abs(a.at(0).x-2)<.001);
  System.out.println("Group transform PASS: pivot, rotation, scaling, drag stability, independent path");
 }
 static void stageViews(){
  var scene=new Scene();var shot=add(scene,"cam","camera").keys.getFirst();
  shot.yaw=76;shot.pitch=34;shot.roll=52;shot.shake=1;shot.x=2;shot.y=4;shot.z=6;shot.scaleY=3;shot.scaleZ=5;
  var before=Scene.JSON.toJson(scene);var eye=shot.copy();
  var ui=StageView.properties(eye);require(ui[0]==2&&ui[1]==6&&ui[2]==4&&ui[9]==5&&ui[10]==3);
  ui[1]=-3;ui[2]=11;ui[9]=7;ui[10]=9;StageView.properties(eye,ui);
  require(eye.x==2&&eye.z==-3&&eye.y==11&&eye.scaleZ==7&&eye.scaleY==9);
  for(var face:List.of(StageView.TOP,StageView.FRONT,StageView.SIDE)){
   face.align(eye);require(eye.roll==0&&eye.shake==0);
   var x=StageView.screenAxis(eye,0);var y=StageView.screenAxis(eye,1);var z=StageView.screenAxis(eye,2);
   if(face==StageView.TOP)require(x.x>.999&&y.y>.999&&z.z>.999);
   if(face==StageView.FRONT)require(x.x>.999&&y.z>.999&&z.y<-.999);
   if(face==StageView.SIDE)require(x.z>.999&&y.x<-.999&&z.y<-.999);
   var view=new org.joml.Matrix4f().rotationX((float)Math.toRadians(eye.pitch)).rotateY((float)Math.toRadians(eye.yaw-180));
   for(float h:new float[]{.125f,8,32})for(float aspect:new float[]{.65f,1,1.9f}){
    var cull=new org.joml.FrustumIntersection(StageView.orthographic(h,aspect,128,true).mul(view));
    require(cull.intersectAab(-8,-8,-8,8,8,8)==org.joml.FrustumIntersection.INSIDE);
    var ortho=StageView.orthographic(h,aspect,128,false);
    var a=ortho.transformProject(new org.joml.Vector3f(1,1,-2));var b=ortho.transformProject(new org.joml.Vector3f(1,1,-60));
    require(a.x==b.x&&a.y==b.y&&Math.abs(a.x*aspect-a.y)<.0001f);
   }
  }
  StageView.PERSPECTIVE.align(eye);require(before.equals(Scene.JSON.toJson(scene)));
  require(StageView.backdropBounds(scene,0)==null);
  var house=new Scene.Backdrop();var chunk=new Scene.Chunk();var fence=new Scene.Block();var air=new Scene.Block();
  house.z=7;chunk.x=-32;fence.x=12;fence.state="minecraft:oak_fence";air.x=700;
  chunk.blocks.addAll(List.of(fence,air));house.chunks.add(chunk);scene.backdrops.add(house);
  var box=StageView.backdropBounds(scene,0);
  require(box.minX==-20&&box.maxX==-19&&box.minZ==7&&box.maxZ==8);
  System.out.println("Stage views PASS: axis orientation, fixed scale, cull margins, property mapping, track isolation");
 }
 static void uiMotion(){
  for(int step:new int[]{7,16,33,60}){
   var hover=new UiMotion();
   for(int ms=0;ms<90;ms+=step)hover.towards(true,ms,180);
   require(hover.value(90)==.75f);
   require(hover.towards(false,90,180)==.75f);
   float partial=hover.value(120);
   require(partial>0&&partial<.75f&&hover.towards(true,120,180)==partial);
   require(hover.value(300)==1);
  }
  require(UiMotion.press(0)==1&&UiMotion.press(45)<1&&UiMotion.press(150)==1);
  var pane=new StudioWindows.Pane("timeline","时间轴",710,154);
  pane.x=20;pane.y=300;pane.scale=.8f;pane.settle();pane.open=true;
  require(!pane.animate(0,true)&&pane.animate(90,true));
  require(pane.visibleTop>0&&pane.visibleBottom==154);
  require(!pane.contains(30,pane.displayY()+1)&&pane.contains(30,pane.displayY()+100));
  pane.animate(180,true);require(pane.displayY()==300&&pane.visibleTop==0);
  pane.fold=true;pane.animate(200,true);pane.animate(355,true);
  require(pane.visibleBottom==28&&pane.contains(30,310)&&!pane.contains(30,330));
  pane.fold=false;pane.animate(360,true);pane.animate(515,true);
  require(pane.visibleBottom==154);
  pane.open=false;require(pane.animate(520,true)&&!pane.contains(30,310));
  require(!pane.animate(665,true)&&pane.y==300&&pane.x==20);
  pane.open=true;pane.animate(700,false);pane.animate(790,false);
  require(pane.visibleTop==0&&pane.visibleBottom<154&&pane.visibleBottom>28);
  pane.settle();require(pane.visibleBottom==154&&pane.displayY()==300);
  System.out.println("UI motion PASS: frame rates, reversal, press, hit bounds, fold and drag");
 }
 public static void main(String[] args){
  uiMotion();stageViews();objectCopies();transformations();
  Scene scene=new Scene();
  var track=new Scene.Track();scene.tracks.add(track);
  var a=new Scene.Key();var b=new Scene.Key();
  long delta=4_294_967_297L;
  b.t=delta;track.put(a);track.put(b);scene.length=delta+100;
  var original=Map.of(a,0L,b,delta);
  for(int i=1;i<=80;i++){
   require(Timeline.moveKeys(scene,original,0,i,1));
   require(a.t==i&&b.t==delta+i&&scene.length==delta+100);
  }
  require(Timeline.moveKeys(scene,original,0,0,.5f)&&b.t==2_147_483_649L);
  require(Timeline.moveKeys(scene,original,0,0,2)&&b.t==delta*2&&scene.length==b.t);
  require(!Timeline.moveKeys(scene,original,0,Long.MAX_VALUE,1));
  require(!Timeline.moveKeys(scene,Map.of(a,0L),0,b.t,1));
  track.locked=true;require(!Timeline.moveKeys(scene,original,0,1,1));
  require(a.t==0&&b.t==delta*2&&scene.length==b.t);
  System.out.println("Timeline PASS: long drag, retime, duration, collision, overflow, lock");
  require(Academy.ALL.size()==24&&Academy.ALL.stream().map(Academy.Lesson::id).distinct().count()==24);
  for(var lesson:Academy.ALL){
   require(!lesson.title().isBlank()&&lesson.count()>0&&lesson.hints().stream().noneMatch(String::isBlank));
   if(lesson.graph())continue;
   require(lesson.steps().size()==lesson.count());
   var initial=lesson.scene(false);
   var demo=lesson.scene(true);
   if(lesson.route()==3)for(var goal:EventLessons.goals(lesson.index())){
    require(initial.cues.stream().noneMatch(goal::matches));
    require(demo.cues.stream().anyMatch(goal::matches));
   }
  }
  System.out.println("Academy catalog PASS: 24 lessons, practice and demo scenes");
  int trials=0;
  for(int id:new int[]{32,40,41,42,50,51,52}){
   var lesson=new GraphLesson(id/10,id%10);
   for(var wire:lesson.wires)lesson.connected.add(wire.link());
   require(lesson.graph().validate().isEmpty());
   for(var trial:lesson.trials){
    var run=lesson.execute(trial,null);
    if(run.error()!=null)throw new AssertionError(lesson.title+" / "+run.error());
    require(!run.path().isEmpty());
    if(trial.choose()!=null){
     var choice=run.options().stream().filter(e->e.node().equals(trial.choose())).findFirst().orElseThrow();
     var next=lesson.execute(trial,choice);
     if(next.error()!=null)throw new AssertionError(lesson.title+" / "+next.error());
     require(!next.path().isEmpty()&&next.options().isEmpty());
    }
    trials++;
   }
  }
  System.out.println("Academy PASS: 7 graphs, "+trials+" trials including continuations");
 }
}
