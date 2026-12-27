package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.RecordedClip;
import com.thedims.snowgirl.Scene.Key;
import com.thedims.snowgirl.Scene.Track;
import java.util.HashSet;
import java.util.LinkedHashMap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import static com.thedims.snowgirl.creator.Studio.*;

final class ClipScreen extends StudioPanel {
 private int index;
 private EditBox from,to,shift,speed,tolerance;
 private Button previous,next;
 private String notice="";
 private int actorIndex;
 private RecordedClip.Part part=RecordedClip.Part.ALL;
 private Button actorButton,partButton,restore;
 private static final String BACKUP="snowgirlOriginalTake";
 private static String labelFor(RecordedClip.Part part){
  return switch(part){case ALL->"全部";case POSITION->"位置";case ROTATION->"朝向";case ACTIONS->"动作";};
 }
 private void refresh(){
  var raw=source();
  actorButton.active=raw.actors.size()>1;
  String name=raw.actors.isEmpty()?"无角色":RecordedClip.trackName(raw.actors.get(actorIndex));
  actorButton.setMessage(Component.literal(font.plainSubstrByWidth((actorIndex+1)+" "+name,actorButton.getWidth()-8)));
  partButton.setMessage(Component.literal(labelFor(part)));
  restore.active=!raw.actors.isEmpty()&&raw.actors.get(actorIndex).unknown.has(BACKUP);
 }

 ClipScreen(Studio p){
  super(p,"动作录制");
  index=Math.max(0,p.s.recordings.size()-1);
 }
 private RecordedClip source(){return p.s.recordings.get(index);}
 @Override protected void init(){
  font=p.fontForPanel();
  control(246,7,82,"全员排练",false,()->{TakeRecorder.start(p,null,true);notice=p.message;});
  control(334,7,88,"开始录制",true,()->{TakeRecorder.start(p);notice=p.message;});
  if(p.s.recordings.isEmpty())return;
  previous=control(304,43,56,"上一条",false,()->select(index-1));
  next=control(366,43,56,"下一条",false,()->select(index+1));
  previous.active=index>0;next.active=index+1<p.s.recordings.size();
  from=entryField(8,104,68,"裁入刻",from==null?"0":from.getValue());
  to=entryField(82,104,68,"裁出刻",to==null?Long.toString(source().duration):to.getValue());
  shift=entryField(156,104,76,"时间位移",shift==null?"0":shift.getValue());
  speed=entryField(238,104,96,"播放倍速",speed==null?"1":speed.getValue());
  tolerance=entryField(340,104,82,"简化容差",tolerance==null?"0":tolerance.getValue());
  actorButton=control(8,171,188,"角色",false,()->{actorIndex=(actorIndex+1)%source().actors.size();refresh();});
  partButton=control(202,171,64,"全部",false,()->{var parts=RecordedClip.Part.values();part=parts[(part.ordinal()+1)%parts.length];refresh();});
  control(272,171,72,"局部重录",false,()->punch(false));
  restore=control(350,171,72,"恢复原片",false,()->punch(true));
  control(8,238,80,"重置参数",false,()->select(index));
  control(302,238,120,"生成可编辑轨道",true,this::generate);
  refresh();
 }
 private void select(int i){
  index=i;previous.active=i>0;next.active=i+1<p.s.recordings.size();
  from.setValue("0");to.setValue(Long.toString(source().duration));shift.setValue("0");
  speed.setValue("1");tolerance.setValue("0");notice="";actorIndex=0;refresh();
 }
 private void punch(boolean restoring){
  try{
   var raw=source();
   if(raw.actors.isEmpty())throw new IllegalArgumentException("原片没有角色");
   var actor=raw.actors.get(actorIndex);
   String name=RecordedClip.trackName(actor);
   var track=p.s.tracks.stream().filter(t->t.name.equals(name)&&"player".equals(t.kind)).findFirst()
     .orElseThrow(()->new IllegalArgumentException("找不到原轨道，请先生成可编辑轨道"));
   if(name.isBlank()||p.s.recordings.stream().flatMap(c->c.actors.stream()).filter(a->name.equals(RecordedClip.trackName(a))).count()!=1
     ||p.s.tracks.stream().filter(t->name.equals(t.name)).count()!=1)
    throw new IllegalArgumentException("角色与轨道绑定不唯一，请重新生成轨道");
   if(track.locked)throw new IllegalArgumentException("请先解锁角色轨道");
   if(!track.parent.isEmpty()||!"virtual".equals(track.bindingKind))throw new IllegalArgumentException("请选择未挂接的虚拟角色");
   if((restoring||part!=RecordedClip.Part.ACTIONS)&&(!track.curves.isEmpty()||track.spline))throw new IllegalArgumentException("请先处理角色轨道的独立曲线或样条");
   long a=restoring?0:Long.parseLong(from.getValue().trim());
   long b=restoring?raw.duration:Long.parseLong(to.getValue().trim());
   if(a<0||a>=b||b>raw.duration)throw new IllegalArgumentException("重录范围应满足 0 ≤ 裁入 < 裁出 ≤ 时长");
   var job=new Punch(raw,actorIndex,track,a,b,part);
   if(restoring)p.confirm("恢复「"+name+"」首次重录前的整条轨道和动作？",()->job.restore(p));
   else {TakeRecorder.start(p,job,false);notice=p.message;}
  }catch(RuntimeException ex){p.error(ex);notice=p.message;}
 }
 record Punch(RecordedClip raw,int actorIndex,Track track,long from,long to,RecordedClip.Part part){
  private static final com.google.gson.Gson JSON=com.thedims.snowgirl.Scene.JSON;
  private String actor(){return raw.actors.get(actorIndex).id;}
  void confirm(Studio p,RecordedClip take){
   var candidate=raw.retake(actor(),from,take,part);
   p.confirm("替换「"+track.name+"」"+from+"–"+to+"t 的"+labelFor(part)+"？取消保留原片",()->{
    var extra=candidate.actors.get(actorIndex).unknown;
    if(!extra.has(BACKUP)){
     var original=new RecordedClip();original.duration=raw.duration;original.startTick=raw.startTick;
     original.actors.add(new RecordedClip.Actor(actor(),raw.actors.get(actorIndex).binding));
     for(var f:raw.transforms)if(actor().equals(f.actor))original.transforms.add(f);
     for(var e:raw.events)if(actor().equals(e.actor)&&RecordedClip.action(e.type))original.events.add(e);
     var backup=JSON.toJsonTree(original).getAsJsonObject();backup.add("keys",JSON.toJsonTree(track.keys));
     extra.add(BACKUP,backup);
    }
    var keys=track.keys;
    if(part!=RecordedClip.Part.ACTIONS){
     long first=raw.startTick+from,last=raw.startTick+to;
     keys=new java.util.ArrayList<>();
     var exact=new java.util.HashMap<Long,Key>();
     for(var k:track.keys){
      exact.put(k.t,k);
      if(k.t<first||k.t>last)keys.add(k);
     }
     if(first>0)guard(keys,exact,first-1,true);
     if(last<p.s.length)guard(keys,exact,last+1,false);
     for(var f:candidate.transforms)if(actor().equals(f.actor)&&f.tick>=from&&f.tick<=to){
      long t=raw.startTick+f.tick;var k=exact.containsKey(t)?exact.get(t).copy():sampleKey(t);
      if(part!=RecordedClip.Part.ROTATION){k.x=(float)f.x;k.y=(float)f.y;k.z=(float)f.z;}
      if(part!=RecordedClip.Part.POSITION){k.yaw=(float)f.heading;k.pitch=(float)f.pitch;}
      keys.add(k);
     }
     keys.sort(java.util.Comparator.comparingLong(k->k.t));
    }
    commit(p,candidate,keys,"已替换所选区间");
   });
  }
  private Key sampleKey(long t){
   var k=track.at(t).copy();k.t=t;
   if(!"cut".equals(k.curve))k.curve="linear";
   return k;
  }
  private void guard(java.util.List<Key> keys,java.util.Map<Long,Key> exact,long edge,boolean before){
   if(exact.containsKey(edge))return;
   keys.add(sampleKey(edge));
   // Splitting an eased segment changes its timing on the untouched side.
   Key left=null;
   for(var right:track.keys){
    if(right.t<edge){left=right;continue;}
    if(left==null||"linear".equals(left.curve)||"cut".equals(left.curve))return;
    long span=before?edge-left.t:right.t-edge;
    if(span>1_000_000)throw new IllegalArgumentException("重录边界缓动段过长，请先拆分");
    for(long i=1;i<span;i++)keys.add(sampleKey(before?edge-i:edge+i));
    return;
   }
  }
  void restore(Studio p){
   var candidate=raw.copy();
   var data=candidate.actors.get(actorIndex).unknown.remove(BACKUP).getAsJsonObject();
   var keys=JSON.fromJson(data.remove("keys"),Key[].class);
   var original=JSON.fromJson(data,RecordedClip.class);
   if(keys==null||keys.length==0)throw new IllegalArgumentException("原片备份不匹配");
   commit(p,candidate.restoreActor(actor(),original),new java.util.ArrayList<>(java.util.Arrays.asList(keys)),"已恢复原片");
  }
  private void commit(Studio p,RecordedClip candidate,java.util.List<Key> keys,String message){
   int index=p.s.recordings.indexOf(raw),row=p.s.tracks.indexOf(track);
   if(index<0||row<0||track.locked)throw new IllegalArgumentException("目标轨道已改变");
   var previous=track.keys;
   track.keys=keys;p.s.recordings.set(index,candidate);
   try{p.s.check();}catch(RuntimeException ex){track.keys=previous;p.s.recordings.set(index,raw);throw ex;}
   p.row=row;p.first=Math.max(0,row-p.lines+1);
   p.selected.clear();p.t=raw.startTick+from;p.center();p.message=message+"，可撤销";
  }
 }
 private RecordedClip edit(){
  var raw=source();
  long a=Long.parseLong(from.getValue().trim()),b=Long.parseLong(to.getValue().trim());
  long delta=Long.parseLong(shift.getValue().trim());
  double rate=Double.parseDouble(speed.getValue().trim()),eps=Double.parseDouble(tolerance.getValue().trim());
  if(a<0||a>=b||b>raw.duration)throw new IllegalArgumentException("裁剪范围应满足 0 ≤ 裁入 < 裁出 ≤ 原片时长");
  if(!(rate>=.25&&rate<=4))throw new IllegalArgumentException("播放倍速应为 0.25 至 4");
  if(!Double.isFinite(eps)||eps<0)throw new IllegalArgumentException("简化容差应为非负有限数");
  if(raw.transforms.isEmpty())throw new IllegalArgumentException("原片没有可转换的角色动作帧");
  var clip=raw.crop(a,b);
  if(delta < -clip.startTick)throw new IllegalArgumentException("位移后起点早于工程第 0 刻");
  // Simplify before retiming so redundant samples do not collide on integer ticks.
  clip=clip.simplifyTransforms(eps);
  if(delta<0)clip=clip.move(delta);
  try{clip=clip.scale(1.0/rate);}
  catch(IllegalArgumentException ex){throw new IllegalArgumentException("变速后帧重叠或时长为零，请降低倍速或增大容差");}
  return delta>0?clip.move(delta):clip;
 }
 private void generate(){
  try{
   var clip=edit();
   var names=new HashSet<String>();
   for(var track:p.s.tracks)names.add(track.name);
   var tracks=new LinkedHashMap<String,Track>();
   var bindings=new java.util.HashMap<String,String>();
   for(var actor:clip.actors)bindings.put(actor.id,actor.binding);
   int n=1;
   for(var f:clip.transforms){
    var track=tracks.get(f.actor);
    if(track==null){
     if(p.s.tracks.size()+tracks.size()>=256)throw new IllegalArgumentException("生成后将超过 256 条轨道上限");
     track=new Track();track.kind="player";track.id=bindings.get(f.actor);
     do{track.name="剪辑角色 "+n++;}while(!names.add(track.name));
     tracks.put(f.actor,track);
    }
    var k=new Key();k.t=Math.addExact(clip.startTick,f.tick);k.curve="linear";
    k.x=(float)f.x;k.y=(float)f.y;k.z=(float)f.z;
    k.yaw=(float)f.heading;k.pitch=(float)f.pitch;k.roll=(float)f.roll;k.scale=(float)f.scale;
    if(!Float.isFinite(k.x+k.y+k.z+k.pitch+k.roll+k.yaw+k.scale+k.fov)||k.scale<=0)
     throw new IllegalArgumentException("角色位置、角度或缩放超出关键帧范围");
    track.keys.add(k);
   }
   clip.id=java.util.UUID.randomUUID().toString();
   for(var actor:clip.actors){
    actor.unknown.remove("track");actor.unknown.remove(BACKUP);
    if(tracks.containsKey(actor.id))actor.unknown.addProperty("track",tracks.get(actor.id).name);
   }
   p.run(()->{
    p.s.recordings.add(clip);
    p.row=p.s.tracks.size();p.s.tracks.addAll(tracks.values());
    p.s.length=Math.max(p.s.length,Math.addExact(clip.startTick,clip.duration));
    p.first=Math.max(0,p.row-p.lines+1);p.selected.clear();p.t=clip.startTick;p.center();
    p.message="已生成 "+tracks.size()+" 条剪辑轨道 · "+clip.transforms.size()+" 帧，可撤销";
   });
   if(p.s.tracks.contains(tracks.values().iterator().next()))onClose();
   else notice=p.message;
  }catch(NumberFormatException ex){notice="刻数和位移请填整数，倍速和容差请填数字";}
  catch(ArithmeticException ex){notice="时间超出范围，请缩短片段或调整位移和倍速";}
  catch(RuntimeException ex){p.error(ex);notice=p.message;}
 }
 @Override public void render(GuiGraphics g,int x,int y,float f){
  p.tile(g,0,0,width,33,SOFT);
  p.label(g,"新录制从第 0 刻开始",8,12,INK);
  p.label(g,"F8 停止录制",158,12,BLUE);
  if(p.s.recordings.isEmpty()){
   p.label(g,"暂无原片",8,90,BLUE);
   p.label(g,"点击「开始录制」回到场景，记录角色动作。",8,111,INK);
   p.label(g,"按 F8 停止后，在这里裁剪、变速或局部重录。",8,130,MUTE);
  }else{
   var raw=source();
   String title="原片 "+(index+1)+" / "+p.s.recordings.size()+"  "+raw.id;
   p.label(g,font.plainSubstrByWidth(title,288),8,48,BLUE);
   String info="起点 "+raw.startTick+" 刻 · 时长 "+raw.duration+" 刻 · "+raw.transforms.size()+" 帧";
   p.label(g,font.plainSubstrByWidth(info,width-16),8,67,MUTE);
   p.label(g,"裁入（刻）",8,90,INK);p.label(g,"裁出（含）",82,90,INK);
   p.label(g,"位移（±刻）",156,90,INK);p.label(g,"倍速 0.25–4",238,90,INK);
   p.label(g,"简化容差 ≥ 0",340,90,INK);
   p.label(g,"裁入、裁出从原片第 0 刻算起，位移相对裁后起点。",8,130,MUTE);
   p.tile(g,0,148,width,51,SOFT);
   p.label(g,"局部重录",8,155,BLUE);
   p.label(g,"点击切换角色与部位，重录裁入至裁出区间。",72,155,MUTE);
  }
  if(!notice.isEmpty())g.drawWordWrap(font,Component.literal(notice),8,207,width-16,INK);
  super.render(g,x,y,f);
 }
}
