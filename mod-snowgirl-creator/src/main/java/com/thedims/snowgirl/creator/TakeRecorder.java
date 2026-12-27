package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Playback;
import com.thedims.snowgirl.RecordedClip;
import com.thedims.snowgirl.Scene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import java.util.UUID;

final class TakeRecorder {
 private static boolean registered;
 private static TakeRecorder active;
 private final Studio p;
 private final LocalPlayer player;
 private final net.minecraft.world.level.Level level;
 private final RecordedClip clip=new RecordedClip();
 private final Vec3 origin;
 private final String actor=UUID.randomUUID().toString();
 private boolean crouching,sprinting,using,swinging,grounded,offhand,leftHanded,walking,airborne;
 private int swingTime;
 private final Scene cast=new Scene();
 private final ClipScreen.Punch punch;
 private final boolean rehearsal;
 private final long limit;
 private RuntimeException renderFailure;

 static void register(){
  if(registered)return;
  registered=true;
  NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e)->{
   var take=active;if(take==null)return;
   var m=Minecraft.getInstance();
   try{
    if(!take.valid(m)||Playback.active()||Playback.studioActive()){take.finish(false,"录制已中断");return;}
    if(take.renderFailure!=null)throw take.renderFailure;
    if(!m.isPaused()) {
     if(take.clip.duration==take.limit)take.finish(true,"排练结束");
     else take.sample(take.clip.duration+1);
    }
   }catch(RuntimeException ex){take.fail(ex);}
  });
  NeoForge.EVENT_BUS.addListener((InputEvent.Key e)->{
   if(active!=null&&e.getAction()==GLFW.GLFW_PRESS&&e.getKey()==GLFW.GLFW_KEY_F8)
    active.finish(true,"录制不足一刻，未保存");
  });
  NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e)->{
   var take=active;
   if(take==null||take.renderFailure!=null||!take.valid(Minecraft.getInstance()))return;
   try{Playback.drawTakePlayers(e,take.cast,take.origin,take.clip.startTick+take.clip.duration);}
   catch(RuntimeException ex){take.renderFailure=ex;} // Leave the render pass before reopening Studio.
  });
  NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e)->active=null);
 }

 private TakeRecorder(Studio p,LocalPlayer player,ClipScreen.Punch punch,boolean rehearsal){
  this.p=p;this.player=player;this.level=player.level();this.punch=punch;this.rehearsal=rehearsal;
  limit=punch!=null?punch.to()-punch.from():rehearsal?p.s.length:Long.MAX_VALUE;
  if(punch!=null)clip.startTick=Math.addExact(punch.raw().startTick,punch.from());
  cast.recordings=p.s.recordings;cast.length=p.s.length;
  for(var track:p.s.tracks)if(punch==null||track!=punch.track())cast.tracks.add(track);
  var previous=p.s.recordings;
  if(previous.isEmpty())origin=player.position();
  else{
   var first=previous.getFirst().origin;
   origin=new Vec3(first.x,first.y,first.z);
  }
  clip.id=UUID.randomUUID().toString();
  clip.origin=new RecordedClip.Origin(origin.x,origin.y,origin.z,0);
  clip.actors.add(new RecordedClip.Actor(actor,"snowgirl:profile/"+player.getUUID()));
 }

 static void start(Studio p){start(p,null,false);}
 static void start(Studio p,ClipScreen.Punch punch,boolean rehearsal){
  var m=Minecraft.getInstance();
  if(active!=null){p.message="正在录制，按 F8 停止";return;}
  if(m.level==null||m.player==null||!m.player.isAlive()){p.message="请先进入世界";return;}
  if(punch==null&&!rehearsal&&p.s.tracks.size()>=256){p.message="轨道数量已达上限";return;}
  register();
  var take=new TakeRecorder(p,m.player,punch,rehearsal);
  active=take;
  try{
   p.playing=false;
   Playback.studioStop();Playback.stop();
   m.setScreen(null);m.setCameraEntity(take.player);
   take.sample(0);
  }catch(RuntimeException ex){take.fail(ex);}
 }

 private boolean valid(Minecraft m){
  return m.player==player&&m.level==level&&player.level()==level&&player.isAlive()&&!player.isRemoved();
 }
 private void event(String type,String value){
  var e=new RecordedClip.DiscreteEvent();e.actor=actor;e.tick=clip.duration;e.type=type;e.value=value;
  clip.events.add(e);
 }
 private void sample(long tick){
  clip.duration=tick;
  if(tick%20==0)player.displayClientMessage(Component.literal((rehearsal?"排练 · ":punch!=null?"重录 · ":"录制 · ")+
    (clip.startTick+tick)+"t · F8 "+(rehearsal?"结束":punch!=null?"提前结束将取消":"停止并保存")),true);
  if(rehearsal)return;
  var world=new RecordedClip.TransformFrame(tick,actor,player.getX(),player.getY(),player.getZ(),
    player.getYRot(),player.getXRot(),0,1);
  clip.transforms.add(clip.origin.toLocal(world));
  if(punch!=null&&(punch.part()==RecordedClip.Part.POSITION||punch.part()==RecordedClip.Part.ROTATION))return;
  if(crouching!=player.isCrouching())event("crouch",Boolean.toString(crouching=player.isCrouching()));
  if(sprinting!=player.isSprinting())event("sprint",Boolean.toString(sprinting=player.isSprinting()));
  if(using!=player.isUsingItem())event("use",Boolean.toString(using=player.isUsingItem()));
  boolean off=using&&player.getUsedItemHand()==net.minecraft.world.InteractionHand.OFF_HAND;
  boolean left=player.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT;
  boolean moving=tick>0&&player.position().subtract(player.xo,player.yo,player.zo).horizontalDistanceSqr()>1e-5;
  if(offhand!=off)event("offhand",Boolean.toString(offhand=off));
  if(leftHanded!=left)event("leftHanded",Boolean.toString(leftHanded=left));
  if(walking!=moving)event("walking",Boolean.toString(walking=moving));
  if(airborne==player.onGround())event("airborne",Boolean.toString(airborne=!player.onGround()));
  if(player.swinging&&(!swinging||player.swingTime<swingTime)){
   event("swing",player.swingingArm.name());
   if(tick==0&&player.swingTime>0)clip.events.getLast().unknown.addProperty("swingAge",Math.min(5,player.swingTime));
  }
  swinging=player.swinging;swingTime=player.swingTime;
  if(grounded&&!player.onGround()&&player.getDeltaMovement().y>0)event("jump","");
  grounded=player.onGround();
 }

 private void append(){
  clip.validate();
  var track=new Scene.Track();track.kind="player";track.id=clip.actors.getFirst().binding;
  int n=p.s.recordings.size()+1;
  do{track.name="录制角色 "+n++;}while(p.s.tracks.stream().anyMatch(a->a.name.equals(track.name)));
  clip.actors.getFirst().unknown.addProperty("track",track.name);
  for(var f:clip.transforms){
   var k=new Scene.Key();k.t=clip.startTick+f.tick;k.curve="linear";
   k.x=(float)f.x;k.y=(float)f.y;k.z=(float)f.z;
   k.yaw=(float)f.heading;k.pitch=(float)f.pitch;
   track.keys.add(k);
  }
  p.s.recordings.add(clip);p.s.tracks.add(track);
  p.s.length=Math.max(p.s.length,clip.startTick+clip.duration);
  p.row=p.s.tracks.size()-1;p.first=Math.max(0,p.row-p.lines+1);p.selected.clear();p.t=clip.startTick;p.center();
  p.message="已录制 "+track.name+" · "+clip.duration+"t，可撤销";
 }
 private void fail(RuntimeException ex){
  com.mojang.logging.LogUtils.getLogger().error("角色录制中断",ex);
  finish(false,"录制中断，未写入工程："+ex.getMessage());
 }
 private void finish(boolean save,String message){
  if(active!=this)return;
  active=null;
  var m=Minecraft.getInstance();
  if(!valid(m)||Playback.active()||Playback.studioActive())return;
  try{
   m.setCameraEntity(player);
   if(save&&renderFailure==null&&rehearsal)p.message="排练结束，未写入工程";
   else if(save&&renderFailure==null&&punch!=null){
    if(clip.duration==limit){punch.confirm(p,clip);return;}
    p.message="提前结束重录，已保留原片";
   }
   else if(save&&renderFailure==null&&clip.duration>0)p.run(this::append);
   else p.message=renderFailure==null?message:"角色渲染失败，未写入工程";
   m.setScreen(p);
  }catch(RuntimeException ex){
   com.mojang.logging.LogUtils.getLogger().error("无法恢复录制界面",ex);
   Playback.stop();m.setCameraEntity(player);p.error(ex);
   player.displayClientMessage(Component.literal(p.message),false);
  }
 }
}
