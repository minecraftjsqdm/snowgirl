package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.MotionPhysics;
import com.thedims.snowgirl.RecordedClip;
import com.thedims.snowgirl.Scene;
import com.thedims.snowgirl.Scene.Key;
import com.thedims.snowgirl.Scene.Track;
import com.thedims.snowgirl.creator.Academy.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import java.nio.file.Files;
import java.util.List;

final class StudioLessons {
 private static final String ICE="minecraft:blue_ice",STONE="minecraft:quartz_block";
 private static final String GEO="stealindims:geo/entity/top_evoker.geo.json",PNG="stealindims:textures/entity/top_evoker.png";

 private static Key key(long t,float x,float y,float z){
  Key k=new Key();k.t=t;k.x=x;k.y=y;k.z=z;return k;
 }
 private static Track add(Scene s,String name,String kind,String id,Key k){
  Track a=new Track();a.name=name;a.kind=kind;a.id=id;
  a.objectKind=switch(kind){case "block"->"display";case "camera","bone"->"";default->"entity";};
  a.put(k);s.tracks.add(a);return a;
 }
 private static Track block(Scene s,String name,String id,float x,float y){
  return add(s,name,"block",id,key(0,x,y,4));
 }
 private static Track camera(Scene s,float y,float z,float pitch){
  Key k=key(0,0,y,z);k.pitch=pitch;return add(s,"镜头","camera","",k);
 }
 private static void structure(Track a){a.objectKind="structure";a.structureId=a.name;}
 private static boolean hasModel(){
  var client=Minecraft.getInstance();
  if(client==null||client.getResourceManager()==null)return false;
  var resources=client.getResourceManager();
  return resources.getResource(ResourceLocation.parse(GEO)).isPresent()&&resources.getResource(ResourceLocation.parse(PNG)).isPresent();
 }
 private static Track model(Scene s,float x,float y){
  Track a=add(s,"示例模型","geo",GEO,key(0,x,y,4));a.texture=PNG;return a;
 }
 static Scene scene(int route,int level,boolean demo){
  Scene s=new Scene();s.length=90;
  switch(route){
   case 0->{
    camera(s,3.5f,-2.5f,19);
    if(level==0){
     Track ice=block(s,"蓝冰",ICE,1,2);
     block(s,"石英座",STONE,-1,1.5f);
     if(demo){
      ice.put(key(25,-1,2.5f,4));ice.put(key(45,-1,2.95f,4));
      Key turn=key(65,-1,2.95f,4);turn.yaw=40;ice.put(turn);
      Key grow=turn.copy();grow.t=85;grow.scale=1.35f;ice.put(grow);
     }
    }else if(level==1){
     Track base=block(s,"底座",STONE,0,1);
     if(demo){
      structure(base);base.put(key(45,-1,1.6f,4));base.put(key(90,0,1,4));
      Track top=add(s,"灯顶","block","minecraft:sea_lantern",key(0,0,1,0));top.parent=base.name;
     }
    }else{
     block(s,"展台",STONE,0,1);
     if(demo){
      Track a=hasModel()?model(s,0,2):block(s,"模型替身","minecraft:carved_pumpkin",0,2);
      Key k=key(45,0,2,4);k.scale=.7f;k.yaw=55;a.put(k);a.put(key(90,0,2,4));
     }
    }
   }
   case 1->{
    if(level==0){
     Track ice=block(s,"蓝冰",ICE,0,1.5f);
     if(demo){ice.put(key(45,0,3,4));ice.put(key(90,0,1.5f,4));}
     camera(s,3.5f,-2.5f,18);
    }else if(level==1){
     camera(s,1.8f,-5,16);
     if(demo)recording(s);
    }else{
     camera(s,3.6f,-4,17);
     Track head;
     if(hasModel()){
      Track actor=model(s,1,1);
      head=add(s,"头部","bone","head",key(0,0,0,0));head.target=actor.name;
     }else{
      Track body=block(s,"躯干",STONE,1,1.5f);structure(body);
      head=add(s,"头部","block","minecraft:carved_pumpkin",key(0,0,1,0));head.parent=body.name;
     }
     Track prop=block(s,"弹球","minecraft:slime_block",-1,1.6f);
     if(demo){
      Key nod=head.at(0).copy();nod.t=25;nod.pitch=30;head.put(nod);
      Key rest=head.at(0).copy();rest.t=60;head.put(rest);
      MotionPhysics.configure(s,prop,0,new MotionPhysics.Settings(60,.08,0,.55,.02,0,.45,0,0,MotionPhysics.Constraint.FREE,false,10));
     }
    }
   }
   case 2->{
    Track cam=camera(s,3.5f,-2.5f,19);
    Track subject=block(s,"晶体","minecraft:amethyst_block",0,2);
    if(level==0){
     if(demo){Key k=key(65,1.5f,3,0);k.yaw=20;k.pitch=20;cam.put(k);}
    }else{
     subject.put(key(45,1,2.6f,4));subject.put(key(90,-1,2,4));
     if(level==1){
      if(demo){s.enterTicks=12;s.enterCurve="linear";s.returnTick=75;}
     }else{
      cam.target=subject.name;s.returnTick=65;s.followView=s.avoidWalls=demo;
      if(demo)s.endView="first";
     }
    }
   }
   case 6->{
    Track cam=camera(s,3.5f,-2.5f,19);
    Track core=block(s,"晶灯","minecraft:sea_lantern",0,2);
    Key turn=key(45,0,2.6f,4);turn.yaw=45;core.put(turn);core.put(key(90,0,2,4));
    if(level==1){
     Track frame=block(s,"灯座",STONE,0,1);
     if(demo){core.group=frame.group="灯组";frame.locked=true;}
    }else if(level==2){
     Key k=key(80,1,3,-1);k.pitch=16;k.yaw=11;cam.put(k);
    }
   }
   default->throw new IllegalArgumentException("未知课程路线："+route);
  }
  return s.check();
 }
 private static void recording(Scene s){
  RecordedClip clip=new RecordedClip();clip.id="academy";clip.duration=80;
  Track actor=add(s,"录制角色 1","player","snowgirl:viewer/plain",key(0,0,0,0));
  var binding=new RecordedClip.Actor("actor",actor.id);binding.unknown.addProperty("track",actor.name);clip.actors.add(binding);
  for(int t=0;t<=80;t+=10){
   Key k=key(t,0,0,0);k.yaw=180+(float)Math.sin(t*Math.PI/40)*55;actor.put(k);
   clip.transforms.add(new RecordedClip.TransformFrame(t,binding.id,0,0,0,k.yaw,0,0,1));
  }
  s.recordings.add(clip);
 }

 static List<Step> steps(int route,int level){
  return switch(route){
   case 0->objects(level);
   case 1->animation(level);
   case 2->lenses(level);
   case 6->projects(level);
   default->throw new IllegalArgumentException("未知课程路线："+route);
  };
 }
 private static boolean onBase(Studio p){
  Key ice=p.track().at(p.t);
  return p.s.tracks.stream().filter(a->a.name.equals("石英座")).anyMatch(a->{
   Key base=a.at(p.t);
   return Math.abs(ice.x-base.x)<.65&&Math.abs(ice.z-base.z)<.65&&Math.abs(ice.y-base.y-1)<.12;
  });
 }
 private static boolean rotated(Key k){return Math.abs(k.pitch)+Math.abs(k.yaw)+Math.abs(k.roll)>.1f;}
 private static boolean exhibit(Track a){
  return a.kind.equals("glb")||a.kind.equals("geo")&&!a.texture.isEmpty()||a.id.equals("minecraft:carved_pumpkin");
 }
 private static List<Step> objects(int level){
  if(level==0)return List.of(
   new Step("在画面里单击蓝冰，观察选中框","@view",p->p.picks>0&&p.track().id.equals(ICE)),
   new Step("按 F，左键拖蓝冰到白色石英座的顶面中心，松开","@view",p->p.tool==Studio.SURFACE&&p.track().id.equals(ICE)&&onBase(p)),
   new Step("点右上「正视」，依次按 G、Z，向上拖蓝冰约半格","@view",p->p.tool==Studio.MOVE&&p.axis==2&&p.track().id.equals(ICE)&&p.track().at(p.t).y>2.65f),
   new Step("按 R，按住左键拖动蓝冰，用轨迹球旋转","@view",p->p.tool==Studio.ROTATE&&p.track().id.equals(ICE)&&rotated(p.track().at(p.t))),
   new Step("右键蓝冰选「整体缩放」，再用左键向右拖蓝冰放大","@view",p->p.tool==Studio.SCALE&&p.scaleMode==0&&p.track().id.equals(ICE)&&p.track().at(p.t).scale>1.03f));
  if(level==1)return List.of(
   new Step("在左侧对象列表选中底座","@tracks",p->p.track().name.equals("底座")),
   new Step("点「对象属性」下的「对象详情」→「转换为结构体」","对象详情",p->p.s.tracks.stream().anyMatch(a->a.name.equals("底座")&&a.objectKind.equals("structure"))),
   new Step("点添加素材，在方块中搜索并双击海晶灯","＋ 添加素材",p->p.track().id.equals("minecraft:sea_lantern")),
   new Step("选海晶灯，点「对象详情」→「绑定所选结构体」","对象详情",p->p.s.tracks.stream().anyMatch(a->a.id.equals("minecraft:sea_lantern")&&a.parent.equals("底座"))),
   new Step("切到「正视」，依次按 G、X，横拖白色底座带动海晶灯","@view",p->p.tool==Studio.MOVE&&p.axis==0&&p.track().name.equals("底座")&&Math.abs(p.track().at(p.t).x)>.05&&p.s.tracks.stream().anyMatch(a->a.parent.equals("底座"))));
  return List.of(
   new Step("「添加素材」→「模型」添加 GLB 或 Geo 配 PNG，也可添加方块「雕刻南瓜」","＋ 添加素材",p->exhibit(p.track())),
   new Step("在「对象属性」把「缩放」改为 0.7，按回车","缩放",p->exhibit(p.track())&&Math.abs(p.track().at(p.t).scale-.7f)<.01),
   new Step("将「偏」改为 55，按回车，检查模型朝向","偏",p->exhibit(p.track())&&Math.abs(p.track().at(p.t).yaw-55)<.1),
   new Step("按 Ctrl+S 保存练习工程","@save",StudioLessons::saved));
 }
 private static List<Step> animation(int level){
  if(level==0)return List.of(
   new Step("选蓝冰，保持「自动帧 · 开」，点时间尺约 45 刻处","@time",p->p.auto&&p.track().id.equals(ICE)&&p.t>=35&&p.t<=55),
   new Step("点右上「正视」，依次按 G、Z，向上拖蓝冰自动加帧","@view",p->p.auto&&p.track().id.equals(ICE)&&p.track().keys.stream().anyMatch(k->k.t>0&&k.t<75&&k.y>1.6)),
   new Step("点时间尺约 90 刻处，约在刻度范围的四分之三处","@time",p->p.t>=80&&p.t<=90),
   new Step("选蓝冰，在「对象属性」将 Z 改为 1.5，按回车写入下落帧","Z",p->p.s.tracks.stream().anyMatch(a->a.id.equals(ICE)&&a.keys.stream().anyMatch(k->k.t>=80&&k.t<=90&&Math.abs(k.y-1.5)<.02))),
   new Step("点开头，再点播放观察升降","播放",p->p.played));
  if(level==1)return List.of(
   new Step("点「对象详情」→「实录」，原地转身两秒，按 F8 停止","对象详情",p->!p.s.recordings.isEmpty()&&p.s.tracks.stream().anyMatch(a->a.kind.equals("player")&&a.keys.size()>1)),
   new Step("按 Ctrl+R 打开「动作录制」，点「生成可编辑轨道」","@record",p->p.s.recordings.size()>1&&p.s.tracks.stream().anyMatch(a->a.name.startsWith("剪辑角色 "))),
   new Step("点开头，选剪辑角色，X 填1.3回车错开首帧","X",p->p.s.tracks.stream().anyMatch(a->a.name.startsWith("剪辑角色 ")&&Math.abs(a.at(0).x-1.3f)<.3)),
   new Step("点开头和播放，对照角色轨道与原片","播放",p->p.played));
  return List.of(
   new Step("选左侧头部子轨，点时间尺约25刻","@tracks",p->p.track().name.equals("头部")&&p.t>=10&&p.t<=50),
   new Step("头部的俯角填30并回车，写入点头姿势","俯",p->p.s.tracks.stream().anyMatch(a->a.name.equals("头部")&&a.keys.stream().anyMatch(k->k.t>0&&Math.abs(k.pitch)>.1))),
   new Step("选弹球轨道，点开头回到第0刻","@tracks",p->p.track().name.equals("弹球")&&p.t==0),
   new Step("点顶栏「物理模拟」→「此刻接管」","@physics",p->p.s.tracks.stream().anyMatch(a->a.name.equals("弹球")&&a.physics!=null&&a.physicsStart>=0)),
   new Step("点播放观察头部姿势和弹球回接","播放",p->p.played));
 }
 private static List<Step> lenses(int level){
  if(level==0)return List.of(
   new Step("选「镜头」轨，点时间尺约 60 刻处","@time",p->p.track().kind.equals("camera")&&p.t>=50&&p.t<=70),
   new Step("点右上「透视」切到自由环绕视图","@view",p->p.free&&p.stageView==StageView.PERSPECTIVE),
   new Step("右键环绕或按 A、D 横移，选「镜头」轨，按 K 捕获机位","@view",p->p.captures>0&&p.s.tracks.stream().anyMatch(a->a.kind.equals("camera")&&a.keys.stream().anyMatch(k->k.t>0))),
   new Step("点开头，在镜头预览中播放运镜","播放",p->!p.free&&p.played));
  if(level==1)return List.of(
   new Step("在顶栏「窗口布局」里点「镜头衔接」","镜头衔接",p->p.transition),
   new Step("点第一行「入」左侧的 +，增加入场过渡时长","@enter",p->p.s.enterTicks>0),
   new Step("点「入」切换到「线性」曲线","入 ",p->p.s.enterTicks>0&&p.s.enterCurve.equals("linear")),
   new Step("点第二行「出」左侧的 +，增加退场回接时长","@exit",p->p.exitTicks()>0),
   new Step("点「镜头预览」，再点时间轴「开头」和「播放」检查进出场","镜头预览",p->!p.free&&p.played));
  return List.of(
   new Step("在顶栏「窗口布局」里点「镜头衔接」，查看回接设置","镜头衔接",p->p.transition),
   new Step("在镜头衔接中点追踪，跟随退场视角","追踪：",p->p.s.followView),
   new Step("在镜头衔接中点避障，开启回接避障","避障：",p->p.s.avoidWalls),
   new Step("在镜头衔接中点结束，切到第一人称","结束：",p->p.s.endView.equals("first")),
   new Step("点「镜头预览」，再从开头播放至退场段","镜头预览",p->!p.free&&p.played&&p.s.returnTick>=0&&p.t>=p.s.returnTick));
 }
 private static boolean saved(Studio p){
  return p.journal.name.equals(p.project.getValue().strip())&&!p.journal.dirty();
 }
 private static boolean packaged(Studio p){
  if(!p.exported||!saved(p))return false;
  var dir=p.root().resolve("resourcepacks/Snowgirl_"+p.journal.name);
  var scene=dir.resolve("assets/snowgirl/cine/"+p.exportId()+".json");
  try{return Files.isRegularFile(dir.resolve("pack.mcmeta"))&&Files.mismatch(p.file(),scene)==-1;}
  catch(java.io.IOException ex){return false;}
 }
 private static List<Step> projects(int level){
  if(level==0)return List.of(
   new Step("点播放，预览晶灯动画","播放",p->p.played),
   new Step("按 Ctrl+S 保存练习工程","@save",StudioLessons::saved),
   new Step("点「导出工程」，选左侧「资源包」，点「开始导出」","@export",StudioLessons::packaged));
  if(level==1)return List.of(
   new Step("在左上搜索框输入灯，筛出两条素材轨","搜索",p->p.search.getValue().strip().equals("灯")),
   new Step("清空搜索，在时间轴点「晶灯」第 0 刻的菱形","@keys",p->p.search.getValue().isBlank()&&p.track().name.equals("晶灯")&&p.selected.contains(p.track().keys.getFirst())),
   new Step("按住 Ctrl 再点「灯座」第 0 刻的菱形，多选两轨","@keys",p->p.s.tracks.stream().filter(a->a.name.contains("灯")&&p.selected.contains(a.keys.getFirst())).count()==2),
   new Step("点分组，便于 Alt 点菱形整组选帧","分组",p->p.s.tracks.stream().anyMatch(a->a.name.equals("晶灯")&&!a.group.isEmpty()&&p.s.tracks.stream().anyMatch(b->b.name.equals("灯座")&&a.group.equals(b.group)))),
   new Step("选灯座轨，点锁轨保护素材","锁轨",p->p.s.tracks.stream().anyMatch(a->a.name.equals("灯座")&&a.locked)));
  return List.of(
   new Step("点顶栏「窗口布局」，工程名改为未用的英文名如 ice，按回车","工程名",p->!p.project.isFocused()&&p.project.getValue().strip().matches("[a-z][a-z0-9_]{0,47}")),
   new Step("按 Ctrl+S 保存，若重名就换个小写英文名再保存","@save",p->saved(p)&&p.journal.name.matches("[a-z][a-z0-9_]{0,47}")),
   new Step("点「导出工程」，选左侧「资源包」，点「开始导出」","@export",StudioLessons::packaged),
   new Step("点顶栏「摄像机」切到镜头预览，练习包只校验不启用","@camera",p->!p.free),
   new Step("从开头播放到片尾，验证运镜与时长","播放",p->p.played&&!p.free&&p.t>=p.s.length&&packaged(p)));
 }
}
