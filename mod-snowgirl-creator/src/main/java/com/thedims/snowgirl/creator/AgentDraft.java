package com.thedims.snowgirl.creator;

import com.google.gson.*;
import com.thedims.snowgirl.Scene;
import java.util.*;
import static com.thedims.snowgirl.Scene.*;
import static com.thedims.snowgirl.creator.AgentClient.G;

record AgentDraft(Scene scene,String diff){
 static final String RULES="""
  你是动画编辑助手，20刻/秒。仅输出 JSON 对象，禁止代码、命令、Markdown。
  格式 {"summary":"中文说明","ops":[{"op":"put","t":20,"y":2,"curve":"smooth"},{"op":"delete","t":30}]}。
  仅当前轨道，from 到 to 含端点，最多64项，每刻一次。put 只填要改的字段，其余按原轨道插值。
  字段 x,y,z (±4096)、yaw,pitch,roll (度±3600)、scale (0.01~32)、镜头 fov (1~175)、shake (0~4)、curve (linear,smooth,in,out,cut)。
  舞台 X 横向、Y 纵深、Z 高度，写入 JSON 时分别对应 x、z、y，现有关键帧也是 JSON 顺序。
  position 通道仅位置，rotation 仅角度，scale 仅缩放；均可改 curve。delete 仅删除已有关键帧。无法完成用空数组说明。
  """;
 static String context(Scene scene,int row,long from,long to){
  require(from>=0&&to>=from&&to<=scene.editableLength()&&to-from<=1200);
  Track a=scene.tracks.get(row);List<Key> keys=a.keys.stream().filter(k->k.t>=from&&k.t<=to).limit(129).toList();
  require(keys.size()<=128);
  return G.toJson(Map.of("kind",a.kind,"channel",a.channel,"from",from,"to",to,"keys",keys,"fromPose",a.at(from),"toPose",a.at(to)));
 }
 static void require(boolean ok){if(!ok)throw new IllegalArgumentException();}
 static String string(JsonElement e){require(e.isJsonPrimitive()&&e.getAsJsonPrimitive().isString());return e.getAsString();}
 static double number(JsonElement e,double min,double max){
  require(e.isJsonPrimitive()&&e.getAsJsonPrimitive().isNumber());double d=e.getAsDouble();require(d>=min&&d<=max);return d;
 }
 static long tick(JsonElement e,long min,long max){
  require(e.isJsonPrimitive()&&e.getAsJsonPrimitive().isNumber());long value;
  try{value=e.getAsBigDecimal().longValueExact();}catch(ArithmeticException|NumberFormatException ex){throw new IllegalArgumentException();}
  require(value>=min&&value<=max);return value;
 }
 static String restriction(Track a){
  if(a.locked)return "轨道已锁定，请先解锁";
  return a.curves.isEmpty()?"":"独立曲线覆盖了关键帧，请先处理曲线或切换轨道";
 }
 static AgentDraft parse(String snapshot,int row,long from,long to,String text){
  require(text.startsWith("{")&&text.endsWith("}"));JsonObject root=G.fromJson(text,JsonObject.class);
  require(root.keySet().equals(Set.of("summary","ops")));String summary=string(root.get("summary"));require(summary.length()<=800);
  var ops=root.getAsJsonArray("ops");require(ops.size()<=64);if(ops.isEmpty())return new AgentDraft(null,summary);
  Scene draft=G.fromJson(snapshot,Scene.class);Track a=draft.tracks.get(row);require(restriction(a).isEmpty());
  Track orig=G.fromJson(G.toJson(a),Track.class);
  Set<Long> seen=new HashSet<>();StringBuilder diff=new StringBuilder();
  for(var item:ops){
   var o=item.getAsJsonObject();String op=string(o.get("op"));long t=tick(o.get("t"),from,to);require(seen.add(t));
   Key existing=orig.keys.stream().filter(k->k.t==t).findFirst().orElse(null);
   boolean exists=existing!=null;Key old=exists?existing:orig.at(t);
   if(op.equals("delete")){
    require(o.size()==2&&exists);a.keys.removeIf(k->k.t==t);diff.append("删除 @").append(t).append(" ").append(G.toJson(old)).append('\n');continue;
   }
   require(op.equals("put")&&o.size()>2);var fields=G.toJsonTree(old).getAsJsonObject();fields.addProperty("t",t);
   StringJoiner edits=new StringJoiner("，");
   for(var entry:o.entrySet()){
    String name=entry.getKey();JsonElement v=entry.getValue();if(name.equals("op")||name.equals("t"))continue;
    String channel=switch(name){
     case "x","y","z"->{number(v,-4096,4096);yield "position";}
     case "yaw","pitch","roll"->{number(v,-3600,3600);yield "rotation";}
     case "scale"->{number(v,.01,32);yield "scale";}
     case "fov","shake"->{require("camera".equals(a.kind));if(name.equals("fov"))number(v,1,175);else number(v,0,4);yield "all";}
     case "curve"->{require(Studio.CURVES.contains(string(v)));yield a.channel;}
     default->throw new IllegalArgumentException();
    };
    require(a.channel.equals("all")||a.channel.equals(channel));
    var before=fields.get(name);if(!before.equals(v))edits.add(name+" "+before+" → "+v);fields.add(name,v);
   }
   if(exists&&edits.length()==0)continue;
   Key next=G.fromJson(fields,Key.class);a.put(next);diff.append(exists?"修改 @":"新增 @").append(t).append("  ").append(exists?edits.toString():G.toJson(next)).append('\n');
  }
  return new AgentDraft(diff.isEmpty()?null:draft.check(),summary+"\n"+diff);
 }
}
