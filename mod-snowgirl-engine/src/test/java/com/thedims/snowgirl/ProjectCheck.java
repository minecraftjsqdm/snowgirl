package com.thedims.snowgirl;

import java.util.List;
import static java.nio.charset.StandardCharsets.UTF_8;

public class ProjectCheck {
 static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 static Scene legacy(){
  return Scene.JSON.fromJson("""
   {"length":20,"tracks":[{"name":"雪山远景","keys":[{"t":0}]}]}
   """,Scene.class).check();
 }
 static Scene roundTrip(Scene scene){
  byte[] bytes=Scene.JSON.toJson(scene).getBytes(UTF_8);
  return Scene.JSON.fromJson(new String(bytes,UTF_8),Scene.class).check();
 }
 static void compatibility(){
  Scene scene=legacy();
  require(scene.formatVersion==2&&scene.requiredCapabilities.isEmpty(),"旧工程元数据默认值");
  require(scene.length==20&&scene.tracks.getFirst().kind.equals("camera"),"旧工程镜头");
  scene.cues.add(new Scene.Cue(1,5,"subtitle","雪落无声，镜头拉远。"));
  Scene copy=roundTrip(scene);
  require(copy.tracks.getFirst().name.equals("雪山远景")&&copy.cues.equals(scene.cues),"中文 UTF-8 往返");
 }
 static void longTimeline(){
  long tick=(1L<<32)+7;
  Scene scene=legacy();
  Scene.Track track=scene.tracks.getFirst();
  Scene.Key key=new Scene.Key();key.t=tick;key.x=8;track.put(key);
  Scene copy=roundTrip(scene);
  require(copy.length==tick&&copy.tracks.getFirst().keys.getLast().t==tick,"长关键帧时间");
  track.curves.put(Scene.Axis.Y,List.of(new Scene.Point(tick,2,"linear"),new Scene.Point(tick+4,8,"linear")));
  copy=roundTrip(scene);
  require(copy.length==tick+4&&copy.tracks.getFirst().at(tick+2).y==5,"长曲线时间与插值");
  scene.cues.add(new Scene.Cue(tick+5,tick,"subtitle","远景"));
  copy=roundTrip(scene);
  require(copy.length==2*tick+5&&copy.cues.equals(scene.cues),"长事件起点与时长");
 }
 static void overflow(){
  Scene scene=legacy();
  scene.cues.add(new Scene.Cue(Long.MAX_VALUE-1,1,"subtitle","末尾"));
  require(scene.check().length==Long.MAX_VALUE,"事件终点恰好达到上限");
  scene.cues.set(0,new Scene.Cue(Long.MAX_VALUE-1,2,"subtitle","末尾"));
  try{scene.check();throw new AssertionError("接受了溢出事件");}catch(IllegalArgumentException expected){}
 }
 static void editable(long length,long expected){
  Scene scene=new Scene();scene.length=length;
  require(scene.editableLength()==expected,"editableLength: "+length+" -> "+scene.editableLength()+", expected "+expected);
 }
 public static void main(String[] args){
  compatibility();longTimeline();overflow();
  editable(0,0);editable(1,2);editable(2,3);editable(3,4);editable(4,6);
  long limit=Long.MAX_VALUE/4*3+2;
  editable(limit-1,Long.MAX_VALUE-1);editable(limit,Long.MAX_VALUE);
  editable(limit+1,Long.MAX_VALUE);editable(Long.MAX_VALUE,Long.MAX_VALUE);
  System.out.println("Project regression PASS");
 }
}
