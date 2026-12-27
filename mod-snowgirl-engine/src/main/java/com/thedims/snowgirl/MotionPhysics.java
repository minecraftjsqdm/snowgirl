package com.thedims.snowgirl;

import com.thedims.snowgirl.Scene.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** 运行期与烘焙共用质点模拟。场景坐标，时间单位为刻；只在交接时施加一次速度增量。 */
public final class MotionPhysics {
 private MotionPhysics(){}
 public enum Constraint { FREE, LOCK_X, LOCK_Z, VERTICAL }
 public record Settings(int ticks,double gravity,double floor,double bounce,double damping,
                        double impulseX,double impulseY,double impulseZ,double halfWidth,
                        Constraint constraint,boolean inherit,int blend){
  public Settings {
   if(ticks<1||ticks>2400||blend<0||blend>ticks)throw new IllegalArgumentException("时长 1~2400 刻，回接刻数须在时长内");
   if(!(bounce>=0&&bounce<=1&&damping>=0&&damping<=1))throw new IllegalArgumentException("反弹与阻尼范围为 0~1");
   if(!(gravity>=0&&halfWidth>=0)||constraint==null||!Double.isFinite(gravity+halfWidth)
      ||!Double.isFinite(floor)||!Double.isFinite(impulseX)||!Double.isFinite(impulseY)||!Double.isFinite(impulseZ))
    throw new IllegalArgumentException("检查物理参数，重力与边界须非负");
  }
 }

 private static final class Body {
  double x,y,z,vx,vy,vz;
  Body(Key start,Key previous,Settings s){
   x=start.x;y=start.y;z=start.z;
   if(s.constraint!=Constraint.VERTICAL&&s.constraint!=Constraint.LOCK_X)vx=x-previous.x+s.impulseX;
   if(s.constraint!=Constraint.VERTICAL&&s.constraint!=Constraint.LOCK_Z)vz=z-previous.z+s.impulseZ;
   vy=y-previous.y+s.impulseY;
  }
  void step(Key origin,Settings s){
   double keep=1-s.damping;
   vx*=keep;vz*=keep;vy=(vy-s.gravity)*keep;
   x+=vx;y+=vy;z+=vz;
   if(y<=s.floor&&vy<0){
    vy=-vy*s.bounce;
    if(vy<=s.gravity*keep)vy=0;
   }
   y=Math.max(y,s.floor);
   if(s.halfWidth>0){
    double dx=x-origin.x,dz=z-origin.z;
    if(Math.abs(dx)>=s.halfWidth&&dx*vx>0){x=origin.x+Math.copySign(s.halfWidth,dx);vx*=-s.bounce;}
    if(Math.abs(dz)>=s.halfWidth&&dz*vz>0){z=origin.z+Math.copySign(s.halfWidth,dz);vz*=-s.bounce;}
   }
  }
 }

 static void validate(Track a,long start,Settings s){
  if(!"virtual".equals(a.bindingKind)||"bone".equals(a.kind)||"block".equals(a.objectKind)||!a.parent.isEmpty()||a.keys.isEmpty())
   throw new IllegalArgumentException("物理接管仅支持独立虚拟轨道："+a.name);
  if(start< -1||start>Long.MAX_VALUE-s.ticks)throw new IllegalArgumentException("交接刻超出范围");
 }
 public static void configure(Scene scene,Track a,long start,Settings s){
  if(a.locked||!scene.tracks.contains(a))throw new IllegalArgumentException("请选择已解锁轨道");
  if(s!=null)validate(a,start,s);
  a.starts.clear();a.stops.clear();a.physics=s;a.physicsStart=s==null?-1:start;
  if(s!=null){a.inheritVelocity=s.inherit;if(start>=0)scene.length=Math.max(scene.length,start+s.ticks);}
 }
 static void reset(Scene scene){
  for(Track a:scene.tracks){a.starts.clear();a.stops.clear();}
 }
 static void trigger(Scene scene,String name,long tick,boolean takeover){
  Track found=null;
  for(Track a:scene.tracks)if(name.equals(a.name)){
   if(found!=null)throw new IllegalArgumentException("物理轨道重名："+name);
   found=a;
  }
  if(found==null||found.physics==null||name.isBlank()||tick<0)throw new IllegalArgumentException("无有效物理配置："+name);
  validate(found,tick,found.physics);
  (takeover?found.stops:found.starts).remove(tick);
  (takeover?found.starts:found.stops).add(tick);
 }
 // 从最近的接管刻重新积分，最多 2400 步；只修改本次采样的副本。
 static void apply(Track a,long tick,Key k){
  Settings s=a.physics;
  Long event=a.starts.floor(tick);
  long start=event==null?-1:event;
  if(a.physicsStart<=tick)start=Math.max(start,a.physicsStart);
  if(start<0||tick-start>=s.ticks)return;
  int elapsed=(int)(tick-start);
  double mix=s.blend==0?0:Scene.ease("smooth",Math.max(0,1-(s.ticks-elapsed)/(double)s.blend));
  Long stop=a.stops.ceiling(start);
  if(stop!=null&&stop<=tick){
   if(stop==start||tick-stop>=s.blend)return;
   mix=Math.max(mix,Scene.ease("smooth",(tick-stop)/(double)s.blend));
  }
  Key origin=a.at(start);
  Body body=new Body(origin,s.inherit&&start>0?a.at(start-1):origin,s);
  for(int i=0;i<elapsed;i++)body.step(origin,s);
  blend(k,body,mix);
 }
 private static void blend(Key k,Body body,double mix){
  k.x=(float)(body.x*(1-mix)+k.x*mix);
  k.y=(float)(body.y*(1-mix)+k.y*mix);
  k.z=(float)(body.z*(1-mix)+k.z*mix);
  if(!Float.isFinite(k.x+k.y+k.z))throw new IllegalArgumentException("物理结果超出坐标范围");
 }

 /** 采样原轨道后一次写回；blend 为末尾交还原动画的刻数，0 保留物理落点。 */
 public static long bake(Scene scene,Track track,long start,Settings s){
  if(!scene.tracks.contains(track)||track.locked||track.keys.isEmpty()||"bone".equals(track.kind))
   throw new IllegalArgumentException("请选择已解锁的非骨骼轨道");
  if(!track.parent.isEmpty())throw new IllegalArgumentException("请先解绑父结构体");
  if("block".equals(track.objectKind))throw new IllegalArgumentException("请先将网格方块转换为结构体");
  if(start<0||start>Long.MAX_VALUE-s.ticks)throw new IllegalArgumentException("交接刻超出范围");
  long end=start+s.ticks;
  Key origin=track.at(start);
  Key previous=s.inherit&&start>0?track.at(start-1):origin;
  Body body=new Body(origin,previous,s);
  List<Key> frames=new ArrayList<>(s.ticks+1);
  for(int i=0;i<=s.ticks;i++){
   if(i>0)body.step(origin,s);
   Key k=track.at(start+i).copy();k.t=start+i;
   if(i<s.ticks)k.curve="linear";
   double mix=s.blend==0?0:Scene.ease("smooth",Math.max(0,1-(s.ticks-i)/(double)s.blend));
   blend(k,body,mix);
   frames.add(k);
  }
  List<Key> keys=new ArrayList<>();
  for(Key k:track.keys)if(k.t<start)keys.add(k);
  keys.addAll(frames);
  for(Key k:track.keys)if(k.t>end)keys.add(k);
  // 独立曲线优先于普通帧。只同步已有的位置通道，保留其余通道和手柄。
  var curves=new LinkedHashMap<>(track.curves);
  for(Axis axis:List.of(Axis.X,Axis.Y,Axis.Z)){
   List<Point> old=curves.get(axis);
   if(old==null)continue;
   List<Point> points=new ArrayList<>();
   for(Point p:old)if(p.t<start)points.add(p);
   for(Key k:frames)points.add(new Point(k.t,axis.read(k,track.weight),"linear"));
   for(Point p:old)if(p.t>end)points.add(p);
   curves.put(axis,points);
  }
  configure(scene,track,-1,null);
  track.keys=keys;track.curves=curves;
  track.inheritVelocity=s.inherit;track.authority="timeline";
  scene.length=Math.max(scene.length,end);
  return end;
 }
}
