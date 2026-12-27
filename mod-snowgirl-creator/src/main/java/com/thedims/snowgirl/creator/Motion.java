package com.thedims.snowgirl.creator;
import com.google.gson.*;
import com.thedims.snowgirl.Scene;
import static com.thedims.snowgirl.Scene.*;
import java.nio.file.*;
import java.util.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
class Motion {
 static Path path(Path root,String file)throws Exception{
  if(!file.matches("[\\p{L}0-9_.-]+\\.(bvh|animation\\.json|glb)"))throw new IllegalArgumentException("请输入 snowgirl 下的动作文件名");
  Path p=root.resolve("snowgirl").resolve(file);if(Files.isSymbolicLink(p)||Files.size(p)>33554432)throw new IllegalArgumentException("请使用不超过32MB的普通文件");return p;
 }
 static JsonObject animations(Path p)throws Exception{return JsonParser.parseString(Files.readString(p)).getAsJsonObject().getAsJsonObject("animations");}
 static String next(Path root,String spec)throws Exception{
  String[] v=spec.trim().split("\\s+",3);Path p=path(root,v[0]);if(v[0].endsWith(".bvh"))return spec;
  var names=new ArrayList<>(animations(p).keySet());if(names.isEmpty())throw new IllegalArgumentException("文件中没有动作");
  return v[0]+" "+names.get(v.length==1?0:(names.indexOf(v[1])+1)%names.size())+(v.length>2?" "+v[2]:"");
 }
 final Map<String,String> mapping=new HashMap<>();final List<Track> added=new ArrayList<>();long start,end;int layer;String target,file;
 Track track(String bone,String channel){
  var a=new Track();a.layer=layer;a.kind="bone";a.target=target;a.source=file;a.channel=channel;a.id=mapping.getOrDefault(bone,bone);
  a.name=layer+"/"+a.id+"/"+channel+"/"+target;if(!a.id.equals("-"))added.add(a);return a;
 }
 long tick(double seconds){if(!(seconds>=0&&Double.isFinite(seconds))||seconds>Long.MAX_VALUE/20d)throw new IllegalArgumentException("时间越界");long t;try{t=Math.addExact(start,Math.round(seconds*20));}catch(ArithmeticException ex){throw new IllegalArgumentException("时间超出刻数范围",ex);}end=Math.max(end,t);return t;}
 static int load(Scene s,Track actor,String spec,Path root,long at)throws Exception{
  if(!actor.kind.equals("geo")&&!actor.kind.equals("glb"))throw new IllegalArgumentException("请先选中模型轨道");
  var m=new Motion();m.start=at;m.target=actor.name;m.layer=1+s.tracks.stream().mapToInt(a->a.layer).max().orElse(0);
  String[] v=spec.trim().split("\\s+");m.file=v[0];Path p=path(root,m.file);String clip="";
  for(int i=1;i<v.length;i++){String[] pair=v[i].split("=",2);if(pair.length==2)m.mapping.put(pair[0],pair[1]);else clip=v[i];}
  if(m.file.endsWith(".bvh"))m.bvh(Files.readString(p));else m.bedrock(animations(p),clip);
  if(m.added.isEmpty())throw new IllegalArgumentException("无可用骨骼轨道");Scene checked=new Scene();checked.length=Math.max(s.length,m.end);checked.speed=s.speed;checked.tracks.addAll(s.tracks);checked.tracks.addAll(m.added);checked.check();s.length=checked.length;s.tracks.addAll(m.added);return m.layer;
 }
 void bedrock(JsonObject clips,String clip){
  if(clip.isEmpty()&&clips.size()==1)clip=clips.keySet().iterator().next();if(!clips.has(clip))throw new IllegalArgumentException("点选曲切换："+String.join("、",clips.keySet()));
  var anim=clips.getAsJsonObject(clip);if(anim.has("animation_length"))tick(anim.get("animation_length").getAsDouble());
  for(var bone:anim.getAsJsonObject("bones").entrySet())for(var channel:bone.getValue().getAsJsonObject().entrySet()){
   String type=channel.getKey();if(!Set.of("position","rotation","scale").contains(type))continue;
   var a=track(bone.getKey(),type);var data=channel.getValue();var frames=new JsonObject();if(data.isJsonObject()&&!data.getAsJsonObject().has("vector"))frames=data.getAsJsonObject();else frames.add("0",data);
   for(var frame:frames.entrySet()){
    Key k=new Key();k.t=tick(Double.parseDouble(frame.getKey()));k.curve="linear";
    var v=frame.getValue();while(v.isJsonObject()){var o=v.getAsJsonObject();v=o.get(o.has("post")?"post":o.has("vector")?"vector":"pre");if(v==null)throw new IllegalArgumentException("缺少向量："+a.id);}
    float x,y,z;if(v.isJsonPrimitive()){x=y=z=v.getAsFloat();}else{var f=v.getAsJsonArray();x=f.get(0).getAsFloat();y=f.get(1).getAsFloat();z=f.get(2).getAsFloat();}
    switch(type){case "rotation"->{k.yaw=y;k.pitch=-x;k.roll=z;}case "position"->{k.x=-x/16;k.y=y/16;k.z=z/16;}case "scale"->{if(x!=y||x!=z)throw new IllegalArgumentException("仅支持等比缩放");k.scale=x;}}
    a.put(k);
   }
  }
 }
 record Joint(Track rot,Track pos,List<String> channels){}
 void bvh(String text){
  var tokens=new StringTokenizer(text.replace(":"," : ").replace("{"," { ").replace("}"," } "));List<Joint> joints=new ArrayList<>();String bone=null;
  while(tokens.hasMoreTokens()){
   String word=tokens.nextToken();if(word.equals("MOTION"))break;
   if(word.equals("ROOT")||word.equals("JOINT"))bone=tokens.nextToken();
   if(word.equals("CHANNELS")){
    int count=Integer.parseInt(tokens.nextToken());List<String> c=new ArrayList<>();if(count<1||count>6||bone==null||joints.size()>=256)throw new IllegalArgumentException("BVH 通道错误");
    for(int i=0;i<count;i++)c.add(tokens.nextToken());joints.add(new Joint(c.stream().anyMatch(x->x.endsWith("rotation"))?track(bone,"rotation"):null,c.stream().anyMatch(x->x.endsWith("position"))?track(bone,"position"):null,c));
   }
  }
  expect(tokens,"Frames",":");int n=Integer.parseInt(tokens.nextToken());expect(tokens,"Frame","Time",":");double dt=Double.parseDouble(tokens.nextToken());
  if(n<1||!(dt>0)||(long)n*joints.size()>1500000||joints.isEmpty())throw new IllegalArgumentException("BVH 帧数或帧间隔错误");tick((n-1)*dt);
  for(int i=0;i<n;i++)for(Joint j:joints){
   var q=new Quaternionf();Key p=new Key();p.t=tick(i*dt);p.curve="linear";
   for(String c:j.channels){float v=Float.parseFloat(tokens.nextToken()),r=(float)Math.toRadians(v);switch(c){
    case "Xrotation"->q.rotateX(r);case "Yrotation"->q.rotateY(r);case "Zrotation"->q.rotateZ(r);
    case "Xposition"->p.x=v/100;case "Yposition"->p.y=v/100;case "Zposition"->p.z=v/100;default->throw new IllegalArgumentException("未知通道："+c);
   }}
   if(j.pos!=null)j.pos.put(p);if(j.rot!=null){Key k=new Key();k.t=p.t;k.curve="linear";var e=q.getEulerAnglesYXZ(new Vector3f());k.pitch=(float)Math.toDegrees(e.x);k.yaw=-(float)Math.toDegrees(e.y);k.roll=(float)Math.toDegrees(e.z);j.rot.put(k);}
  }
  if(tokens.hasMoreTokens())throw new IllegalArgumentException("BVH 帧数据过多");
 }
 static void expect(StringTokenizer t,String... words){for(String s:words)if(!s.equals(t.nextToken()))throw new IllegalArgumentException("BVH 缺少 "+s);}
}
