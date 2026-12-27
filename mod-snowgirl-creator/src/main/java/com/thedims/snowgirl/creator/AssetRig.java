package com.thedims.snowgirl.creator;

import com.google.gson.*;
import static com.thedims.snowgirl.Scene.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class AssetRig {
 record Bone(String name,String parent,Matrix4f bind){}
 final Map<String,Bone> bones=new LinkedHashMap<>();
 final List<String> clips=new ArrayList<>();
 static String str(JsonObject o,String key,String fallback){return o.has(key)?o.get(key).getAsString():fallback;}
 static float[] values(JsonObject o,String key,int n,float... fallback){
  if(!o.has(key))return fallback;
  var a=o.getAsJsonArray(key);float[] v=new float[n];for(int i=0;i<n;i++)v[i]=a.get(i).getAsFloat();return v;
 }
 static Vector3f vec(JsonObject o,String key,float def){float[] v=values(o,key,3,def,def,def);return new Vector3f(v[0],v[1],v[2]);}
 AssetRig(ResourceManager rm,Track actor)throws Exception{
  boolean glb=actor.kind.equals("glb");
  try(var in=rm.open(ResourceLocation.parse(actor.id))){
   int len=0;
   if(glb){var h=ByteBuffer.wrap(in.readNBytes(20)).order(ByteOrder.LITTLE_ENDIAN);
    if(h.getInt()!=0x46546c67||h.getInt()!=2)throw new IllegalArgumentException("请选择 GLB 2.0");len=h.getInt(12);
    if(len<=0||len>16<<20||h.getInt(16)!=0x4e4f534a)throw new IllegalArgumentException("模型头错误");}
   byte[] data=in.readNBytes(glb?len:(16<<20)+1);if(data.length>16<<20)throw new IllegalArgumentException("骨架文件过大");
   var root=JsonParser.parseString(new String(data,StandardCharsets.UTF_8)).getAsJsonObject();
   if(glb)readGlb(root);else readGeo(root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones"));
  }
  var pending=new LinkedHashMap<>(bones);bones.clear();
  while(!pending.isEmpty()){
   int size=pending.size();var it=pending.values().iterator();
   while(it.hasNext()){Bone b=it.next();if(!b.parent.isEmpty()&&!bones.containsKey(b.parent))continue;bones.put(b.name,b);it.remove();}
   if(size==pending.size())throw new IllegalArgumentException("骨架父级缺失或循环");
  }
 }
 void put(Bone b){if(b.name.isBlank()||bones.putIfAbsent(b.name,b)!=null)throw new IllegalArgumentException("骨名为空或重复："+b.name);}
 void readGeo(JsonArray array){
  Map<String,Vector3f> pivots=new HashMap<>();
  for(var e:array){var o=e.getAsJsonObject();var v=vec(o,"pivot",0).div(16);v.x=-v.x;pivots.put(str(o,"name",""),v);}
  for(var e:array){var o=e.getAsJsonObject();String name=str(o,"name",""),parent=str(o,"parent","");
   var r=vec(o,"rotation",0).mul((float)Math.PI/180);
   put(new Bone(name,parent,new Matrix4f().translation(pivots.get(name)).translate(new Vector3f(pivots.getOrDefault(parent,new Vector3f())).negate()).rotateZYX(r.z,-r.y,-r.x)));
  }
 }
 void readGlb(JsonObject root){
  var nodes=root.getAsJsonArray("nodes");String[] names=new String[nodes.size()],parents=new String[nodes.size()];Arrays.fill(parents,"");
  for(int i=0;i<names.length;i++){var o=nodes.get(i).getAsJsonObject();names[i]=str(o,"name","#"+i);if(o.has("children"))for(var c:o.getAsJsonArray("children"))parents[c.getAsInt()]=names[i];}
  for(int i=0;i<names.length;i++){var o=nodes.get(i).getAsJsonObject();var q=values(o,"rotation",4,0,0,0,1);
   Matrix4f m=o.has("matrix")?new Matrix4f().set(values(o,"matrix",16)):new Matrix4f().translationRotateScale(vec(o,"translation",0),new Quaternionf(q[0],q[1],q[2],q[3]),vec(o,"scale",1));
   put(new Bone(names[i],parents[i],m));}
  if(root.has("animations"))for(var a:root.getAsJsonArray("animations"))clips.add(str(a.getAsJsonObject(),"name","#"+clips.size()));
 }
 static Key key(Pose pose){var k=new Key();if(pose!=null){k.x=pose.x;k.y=pose.y;k.z=pose.z;k.scale=pose.scale;angles(k,pose.q);}return k;}
 static void angles(Key k,Quaternionf q){Vector3f v=q.normalize().getEulerAnglesYXZ(new Vector3f()).mul(180f/(float)Math.PI);k.pitch=v.x;k.yaw=-v.y;k.roll=v.z;}
 String mirror(String name){
  String low=name.toLowerCase(Locale.ROOT);
  for(String[] pair:new String[][]{{"left","right"},{"right","left"},{".l",".r"},{".r",".l"},{"_l","_r"},{"_r","_l"},{"l_","r_"},{"r_","l_"},{"左","右"},{"右","左"}}){
   String target=low.replace(pair[0],pair[1]);if(!target.equals(low))for(String b:bones.keySet())if(b.equalsIgnoreCase(target))return b;
  }return name;
 }
 static void write(Studio p,Track actor,String bone,Key k){
  if(bone.isEmpty())throw new IllegalArgumentException("请选择骨骼");
  String name="摆姿/"+actor.name+"/"+bone;
  Track out=null;int layer=0;
  for(var a:p.s.tracks)if(a.kind.equals("bone")&&a.target.equals(actor.name)){
   if(a.id.equals(bone)&&a.name.equals(name))out=a;
   if(!a.source.isEmpty()||!a.name.startsWith("摆姿/"))layer=Math.max(layer,a.layer);
  }
  if(out==null){out=new Track();out.name=name;out.kind="bone";out.target=actor.name;out.id=bone;p.s.tracks.add(out);}
  out.layer=layer+1;out.override=true;out.weight=1;
  k.t=p.t;out.put(k);
 }
 // 在模型空间求解，弯曲方向沿用当前肘/膝所在的半平面。
 void solve(Studio p,Track actor,String end,Vector3f target,boolean flip){
  Bone tip=bones.get(end),mid=bones.get(tip.parent),base=mid==null?null:bones.get(mid.parent);
  if(base==null)throw new IllegalArgumentException("请选择有两级父骨的末端");
  if(!actor.animation.isEmpty())throw new IllegalArgumentException("请先切到静态绑定姿势再解算");
  var poses=p.s.poses(actor.name,p.t);Map<String,Matrix4f> world=new HashMap<>();world.put("",new Matrix4f());
  for(var b:bones.values()){var m=new Matrix4f(world.get(b.parent)).mul(b.bind);var pose=poses.get(b.name);if(pose!=null)m.translate(pose.x,pose.y,pose.z).rotate(pose.q).scale(pose.scale);world.put(b.name,m);}
  var a=world.get(base.name);var b=world.get(mid.name);var origin=a.getTranslation(new Vector3f());
  var u=b.getTranslation(new Vector3f()).sub(origin);var v=world.get(end).getTranslation(new Vector3f()).sub(origin).sub(u);target.sub(origin);
  float l=u.length(),r=v.length(),d=target.length();if(Math.min(l,Math.min(r,d))<1e-5f)throw new IllegalArgumentException("骨长或目标距离为零");
  var axis=target.normalize();d=Math.clamp(d,Math.max(1e-5f,Math.abs(l-r)),l+r);
  var pole=new Vector3f(u).fma(-axis.dot(u),axis);if(pole.lengthSquared()<1e-9f)pole.set(0,0,1).cross(axis);if(pole.lengthSquared()<1e-9f)pole.set(1,0,0).cross(axis);
  float x=(l*l-r*r+d*d)/(2*d);var elbow=new Vector3f(axis).mul(x).fma((flip?-1:1)*(float)Math.sqrt(Math.max(0,l*l-x*x)),pole.normalize());
  Quaternionf turn=new Quaternionf().rotationTo(u,elbow),bend=new Quaternionf().rotationTo(turn.transform(v),axis.mul(d).sub(elbow));
  adjust(p,actor,base,a,turn,poses);adjust(p,actor,mid,b,new Quaternionf(turn).invert().mul(bend).mul(turn),poses);
 }
 void adjust(Studio p,Track actor,Bone bone,Matrix4f world,Quaternionf delta,Map<String,Pose> poses){
  var q=world.getUnnormalizedRotation(new Quaternionf());var k=key(poses.get(bone.name));angles(k,k.rotation().mul(new Quaternionf(q).invert().mul(delta).mul(q)));write(p,actor,bone.name,k);
 }
}
