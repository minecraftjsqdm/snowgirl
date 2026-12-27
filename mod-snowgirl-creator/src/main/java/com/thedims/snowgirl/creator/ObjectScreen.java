package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Scene.Key;
import com.thedims.snowgirl.Scene.Track;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.joml.Vector3f;
import java.util.List;
import static com.thedims.snowgirl.creator.Studio.*;

final class ObjectScreen extends Screen {
 private final Studio p;
 private final List<Track> structures;
 private int selected,left,top,w;

 ObjectScreen(Studio p){
  super(Component.literal("对象工具"));this.p=p;
  structures=p.s.tracks.stream().filter(a->a!=p.track()&&"structure".equals(a.objectKind)).toList();
 }

 @Override public void onClose(){minecraft.setScreen(p);}

 private Button action(int x,int y,int size,String label,Studio.Action task){
  return addRenderableWidget(Button.builder(Component.literal(label),b->{onClose();p.run(task);})
   .bounds(left+x,top+y,size,18).build(StudioFont::button));
 }
 private Component targetLabel(){
  return Component.literal(structures.isEmpty()?"暂无其他结构体":font.plainSubstrByWidth(
   "选择结构体 · "+(selected+1)+"/"+structures.size()+" · "+structures.get(selected).name,w-16));
 }
 @Override protected void init(){
  font=StudioFont.current(minecraft);
  w=Math.min(316,width-24);left=(width-w)/2;top=(height-192)/2;
  Track a=p.track();int half=(w-4)/2,third=(w-8)/3;
  boolean editable=!a.locked&&!"bone".equals(a.kind);
  action(0,43,half,"转换为结构体",this::convert).active=editable&&!"structure".equals(a.objectKind);
  action(half+4,43,half,a.visibilityPaused?"显示代理":"隐藏代理",()->{
   Track current=unlocked();current.visibilityPaused=!current.visibilityPaused;
   p.message=current.visibilityPaused?"已隐藏代理":"已显示代理";
  }).active=editable;
  addRenderableWidget(Button.builder(targetLabel(),b->{
   selected=(selected+1)%structures.size();b.setMessage(targetLabel());
  }).bounds(left,top+66,w,18).build(StudioFont::button)).active=structures.size()>1;
  action(0,89,half,"绑定所选结构体",()->bind(structures.get(selected))).active=editable&&!structures.isEmpty();
  action(half+4,89,half,"解绑",()->bind(null)).active=editable&&!a.parent.isEmpty();
  action(0,130,third,"烘焙",()->BakeExport.export(p));
  addRenderableWidget(Button.builder(Component.literal("MP4…"),b->minecraft.setScreen(new MovieOptionsScreen(this,p)))
   .bounds(left+third+4,top+130,third,18).build(StudioFont::button));
  action(2*third+8,130,w-2*third-8,"实录",()->TakeRecorder.start(p));
  action(0,160,third,"悬浮布景",()->FieldTools.enter(p)).active=p.practice==null&&StudioWorld.managed();
  addRenderableWidget(Button.builder(Component.literal("物理交接"),b->{minecraft.setScreen(p);p.showPanel(p.windows.physics);}).bounds(left+third+4,top+160,third,18).build(StudioFont::button)).active=editable;
  addRenderableWidget(Button.builder(Component.literal("返回编辑器"),b->onClose()).bounds(left+2*third+8,top+160,w-2*third-8,18).build(StudioFont::button));
 }
 @Override public void render(GuiGraphics g,int mx,int my,float delta){
  super.render(g,mx,my,delta);
  Track a=p.track();
  g.drawString(font,font.plainSubstrByWidth("对象工具 · "+p.title(a),w),left,top+5,INK,false);
  String parent=a.parent.isEmpty()?"未绑定":a.parent;
  g.drawString(font,font.plainSubstrByWidth("第 "+p.t+" 刻 · 父结构体："+parent,w),left,top+23,MUTE,false);
  g.drawString(font,"仅更新当前帧 · 方块只移动显示代理",left,top+114,MUTE,false);
 }
 @Override public void renderBackground(GuiGraphics g,int mx,int my,float delta){g.fill(0,0,width,height,PAPER);}

 private Track unlocked(){
  Track a=p.track();
  if(a.locked)throw new IllegalArgumentException("请先解锁轨道");
  if("bone".equals(a.kind))throw new IllegalArgumentException("请选择对象轨道");
  return a;
 }
 private void convert(){
  Track a=unlocked();
  // 网格方块的有效位置来自格心，转为连续坐标时保留原父级及其局部偏移。
  if("block".equals(a.objectKind)){
   Key k=a.at(p.t).copy();k.t=p.t;
   k.x=a.blockX+.5f;k.y=a.blockY+.5f;k.z=a.blockZ+.5f;
   k.yaw=k.pitch=k.roll=0;k.scale=k.scaleX=k.scaleY=k.scaleZ=1;a.put(k);
  }
  a.objectKind="structure";a.structureId=a.name;
  p.s.check();p.locate(p.t);p.message="已转换为结构体："+a.name;
 }
 private void bind(Track parent){
  Track a=unlocked();
  if(parent!=null&&parent.locked)throw new IllegalArgumentException("请先解锁目标结构体");
  p.s.check();
  Key world=p.s.worldKey(a,p.t);
  a.parent=parent==null?"":parent.structureId.isEmpty()?parent.name:parent.structureId;
  // 在递归求新父级姿态之前校验整条引用链，失败由 Studio.run 回滚。
  p.s.check();
  if(parent!=null)relative(world,p.s.worldKey(parent,p.t));
  a.localX=a.localY=a.localZ=a.localYaw=a.localPitch=a.localRoll=0;
  if(!"structure".equals(a.objectKind)&&("block".equals(a.kind)||"block".equals(a.objectKind)))a.objectKind="display";
  a.put(world);p.s.check();p.locate(p.t);
  p.message=parent==null?"已解绑，保留当前世界姿态":"已绑定到："+parent.name;
 }
 private static void relative(Key k,Key base){
  if(!(base.scale>0)||!Float.isFinite(base.scale))throw new IllegalArgumentException("父结构体缩放无效");
  var inverse=base.rotation().invert();
  var offset=inverse.transform(new Vector3f(k.x-base.x,k.y-base.y,k.z-base.z)).div(base.scale).div(base.scaleX,base.scaleY,base.scaleZ);
  var relative=new org.joml.Matrix3f().scaling(1/base.scaleX,1/base.scaleY,1/base.scaleZ).rotate(inverse.mul(k.rotation())).scale(k.scaleX,k.scaleY,k.scaleZ);
  var scale=relative.getScale(new Vector3f());
  relative.scale(1/scale.x,1/scale.y,1/scale.z);
  var check=new org.joml.Matrix3f(relative).transpose().mul(relative);
  if(!check.equals(new org.joml.Matrix3f(),.0001f))throw new IllegalArgumentException("绑定会产生剪切，请先调整父结构缩放或对象旋转");
  k.scaleX=scale.x;k.scaleY=scale.y;k.scaleZ=scale.z;
  var angles=relative.getNormalizedRotation(new org.joml.Quaternionf()).getEulerAnglesYXZ(new Vector3f());
  k.x=offset.x;k.y=offset.y;k.z=offset.z;k.scale/=base.scale;
  k.yaw=(float)-Math.toDegrees(angles.y);k.pitch=(float)Math.toDegrees(angles.x);k.roll=(float)Math.toDegrees(angles.z);
 }
}
