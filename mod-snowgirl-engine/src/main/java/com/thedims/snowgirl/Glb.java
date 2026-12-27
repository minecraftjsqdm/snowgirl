package com.thedims.snowgirl;

import com.google.gson.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.joml.Quaternionf;

/** 模型只保存绑定数据；每次采样独立计算世界矩阵。 */
final class Glb {
 static final int LIMIT=16<<20;
 record Node(String name,Vector3f t,Quaternionf r,Vector3f s,Matrix4f matrix){}
 record Skin(int[] joints,Matrix4f[] inverse){}
 record Part(int node,Skin skin,float[] pos,float[] normal,float[] uv,float[] joints,float[] weights,int[] indices,int image){}
 record Clip(List<Channel> channels,float length){}
 record Channel(int node,String path,float[] times,float[] values,boolean step){
  void apply(Node n,float sec){
   int i=Arrays.binarySearch(times,sec);
   if(i<0)i=Math.max(0,-i-2);
   int j=Math.min(i+1,times.length-1);
   float u=step||i==j?0:Math.clamp((sec-times[i])/(times[j]-times[i]),0,1);
   if(path.equals("rotation"))n.r.set(quat(values,i*4)).slerp(quat(values,j*4),u);
   else (path.equals("translation")?n.t:n.s).set(vec(values,i*3)).lerp(vec(values,j*3),u);
  }
 }
 final List<Part> parts=new ArrayList<>();
 final Map<String,Clip> clips=new LinkedHashMap<>();
 final Map<Integer,byte[]> images=new HashMap<>();
 private Node[] nodes;
 private int[] parent,order;
 private JsonObject root;
 private ByteBuffer bin;
 private int budget=4000000,indicesLeft=600000;
 static void check(boolean ok){if(!ok)throw new IllegalArgumentException("GLB 数据越界、损坏或格式不支持");}
 static Glb parse(byte[] bytes){
  try{return new Glb(bytes);}catch(RuntimeException ex){throw new IllegalArgumentException("无法读取 GLB 2.0：请检查缓冲区、骨架和动画",ex);}
 }
 private static ByteBuffer chunk(ByteBuffer b,int type){
  int size=b.getInt();check(b.getInt()==type&&size>=0&&size%4==0&&size<=b.remaining());
  var out=b.slice(b.position(),size).order(ByteOrder.LITTLE_ENDIAN);b.position(b.position()+size);return out;
 }
 private static int num(JsonObject o,String key,int def){return o.has(key)?o.get(key).getAsBigDecimal().intValueExact():def;}
 private static String str(JsonObject o,String key,String def){return o.has(key)?o.get(key).getAsString():def;}
 private static JsonArray list(JsonObject o,String key){return o.has(key)?o.getAsJsonArray(key):new JsonArray();}
 private JsonObject get(String key,int i){return root.getAsJsonArray(key).get(i).getAsJsonObject();}
 private static float[] floats(JsonObject o,String key,float... def){
  if(!o.has(key))return def;var a=o.getAsJsonArray(key);check(a.size()==def.length);
  for(int i=0;i<def.length;i++){def[i]=a.get(i).getAsFloat();check(Float.isFinite(def[i]));}return def;
 }
 private static Vector3f vec(float[] a,int i){return new Vector3f(a[i],a[i+1],a[i+2]);}
 private static Quaternionf quat(float[] a,int i){var q=new Quaternionf(a[i],a[i+1],a[i+2],a[i+3]);check(q.lengthSquared()>1e-10f&&Float.isFinite(q.lengthSquared()));return q.normalize();}
 private ByteBuffer view(int id){
  var v=get("bufferViews",id);int off=num(v,"byteOffset",0),size=num(v,"byteLength",0);
  check(num(v,"buffer",-1)==0&&off>=0&&size>0&&off<=bin.limit()-size);
  return bin.slice(off,size).order(ByteOrder.LITTLE_ENDIAN);
 }
 private float[] read(int id,int width,String role){
  var a=get("accessors",id);int v=num(a,"bufferView",-1),type=num(a,"componentType",0),count=num(a,"count",0);
  boolean norm=a.has("normalized")&&a.get("normalized").getAsBoolean();
  check(!a.has("sparse")&&str(a,"type","").equals(width==1?"SCALAR":width==16?"MAT4":"VEC"+width));
  boolean small=type==5121||type==5123;
  check(switch(role){case "indices"->!norm&&(small||type==5125);case "JOINTS_0"->!norm&&small;
   case "WEIGHTS_0","TEXCOORD_0"->norm?small:type==5126;default->!norm&&type==5126;});
  int size=type==5121?1:type==5123?2:4,off=num(a,"byteOffset",0),stride=num(get("bufferViews",v),"byteStride",size*width);
  var b=view(v);check(count>0&&count<=budget/width&&off>=0&&stride>=width*size&&stride<=252&&stride%size==0&&off+(count-1L)*stride+width*size<=b.limit());
  budget-=count*width;float[] out=new float[count*width];
  for(int i=0;i<count;i++)for(int j=0;j<width;j++){
   int p=off+i*stride+j*size;
   float f=switch(type){case 5121->b.get(p)&255;case 5123->b.getShort(p)&65535;case 5125->Integer.toUnsignedLong(b.getInt(p));default->b.getFloat(p);};
   check(Float.isFinite(f));out[i*width+j]=norm?f/(size==1?255:65535):f;
  }return out;
 }
 private float[] attr(JsonObject a,String key,int width,int count){
  float[] data=read(num(a,key,-1),width,key);check(data.length==width*count);return data;
 }
 private Skin skin(int id){
  var s=get("skins",id);var js=s.getAsJsonArray("joints");int n=js.size();check(n>0&&n<=512);
  int[] joints=new int[n];Matrix4f[] inv=new Matrix4f[n];float[] data=s.has("inverseBindMatrices")?read(num(s,"inverseBindMatrices",-1),16,"matrix"):null;
  if(data!=null)check(data.length>=16*n);
  for(int i=0;i<n;i++){joints[i]=js.get(i).getAsInt();check(joints[i]>=0&&joints[i]<nodes.length);inv[i]=new Matrix4f();if(data!=null)inv[i].set(data,i*16);}
  return new Skin(joints,inv);
 }
 private int image(JsonObject p){
  if(!p.has("material"))return -1;
  var m=get("materials",num(p,"material",-1)).getAsJsonObject("pbrMetallicRoughness");if(m==null||!m.has("baseColorTexture"))return -1;
  int id=num(get("textures",num(m.getAsJsonObject("baseColorTexture"),"index",-1)),"source",-1);
  var img=get("images",id);if(!img.has("bufferView"))return -1;
  images.computeIfAbsent(id,k->{var b=view(num(img,"bufferView",-1));check(images.size()<16&&b.remaining()<=4<<20);byte[] bytes=new byte[b.remaining()];b.get(bytes);return bytes;});return id;
 }
 private void mesh(int node,JsonObject o){
  Skin skin=o.has("skin")?skin(num(o,"skin",-1)):null;
  for(var e:get("meshes",num(o,"mesh",-1)).getAsJsonArray("primitives")){
   var p=e.getAsJsonObject();check(parts.size()<256&&num(p,"mode",4)==4);var a=p.getAsJsonObject("attributes");
   float[] pos=read(num(a,"POSITION",-1),3,"POSITION");int n=pos.length/3;
   float[] normal=a.has("NORMAL")?attr(a,"NORMAL",3,n):null,uv=a.has("TEXCOORD_0")?attr(a,"TEXCOORD_0",2,n):new float[n*2];
   float[] joints=null,weights=null;
   if(skin!=null){joints=attr(a,"JOINTS_0",4,n);weights=attr(a,"WEIGHTS_0",4,n);
    for(int i=0;i<weights.length;i+=4){float sum=0;for(int k=i;k<i+4;k++){check(joints[k]<skin.joints.length&&weights[k]>=0);sum+=weights[k];}
     check(sum>0&&Float.isFinite(sum));for(int k=i;k<i+4;k++)weights[k]/=sum;}
   }
   float[] raw=p.has("indices")?read(num(p,"indices",-1),1,"indices"):null;int len=raw==null?n:raw.length;
   check(len%3==0&&(indicesLeft-=len)>=0);int[] idx=new int[len];
   for(int i=0;i<len;i++){idx[i]=raw==null?i:(int)raw[i];check(idx[i]<n);}
   parts.add(new Part(node,skin,pos,normal,uv,joints,weights,idx,image(p)));
  }
 }
 private void animation(JsonObject a){
  float length=0;var channels=new ArrayList<Channel>();
  for(var e:a.getAsJsonArray("channels")){
   var c=e.getAsJsonObject();var target=c.getAsJsonObject("target");String path=str(target,"path","");if(path.equals("weights"))continue;
   int node=num(target,"node",-1);check(node>=0&&node<nodes.length&&nodes[node].matrix==null&&Set.of("translation","rotation","scale").contains(path));
   var sm=a.getAsJsonArray("samplers").get(num(c,"sampler",-1)).getAsJsonObject();String mode=str(sm,"interpolation","LINEAR");check(mode.equals("STEP")||mode.equals("LINEAR"));
   int w=path.equals("rotation")?4:3;float[] times=read(num(sm,"input",-1),1,"time"),values=read(num(sm,"output",-1),w,"value");
   check(values.length==times.length*w&&times[0]>=0);for(int i=1;i<times.length;i++)check(times[i]>times[i-1]);
   length=Math.max(length,times[times.length-1]);channels.add(new Channel(node,path,times,values,mode.equals("STEP")));
  }clips.putIfAbsent(str(a,"name","#"+clips.size()),new Clip(channels,length));
 }
 private Glb(byte[] bytes){
  var b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);check(bytes.length<=LIMIT&&b.getInt()==0x46546c67&&b.getInt()==2&&b.getInt()==bytes.length);
  var json=chunk(b,0x4e4f534a);check(json.remaining()<=2<<20);root=JsonParser.parseString(StandardCharsets.UTF_8.decode(json).toString()).getAsJsonObject();
  check(str(root.getAsJsonObject("asset"),"version","").equals("2.0")&&list(root,"buffers").size()==1);
  bin=chunk(b,0x004e4942);int size=num(get("buffers",0),"byteLength",-1);check(size>0&&bin.remaining()-size>=0&&bin.remaining()-size<=3);bin.limit(size);
  int n=list(root,"nodes").size();check(n>0&&n<=2048);nodes=new Node[n];parent=new int[n];Arrays.fill(parent,-1);order=new int[n];
  for(int i=0;i<n;i++){
   var o=get("nodes",i);nodes[i]=new Node(str(o,"name","#"+i),vec(floats(o,"translation",0,0,0),0),quat(floats(o,"rotation",0,0,0,1),0),vec(floats(o,"scale",1,1,1),0),o.has("matrix")?new Matrix4f().set(floats(o,"matrix",new float[16])):null);
   for(var child:list(o,"children")){int j=child.getAsInt();check(parent[j]==-1);parent[j]=i;}
  }
  boolean[] visible=new boolean[n];boolean all=!root.has("scenes");if(!all)for(var r:list(get("scenes",num(root,"scene",0)),"nodes"))visible[r.getAsInt()]=true;
  int end=0;for(int i=0;i<n;i++)if(parent[i]<0)order[end++]=i;
  for(int k=0;k<end;k++){int i=order[k];var o=get("nodes",i);if((all||visible[i])&&o.has("mesh"))mesh(i,o);
   for(var child:list(o,"children")){int j=child.getAsInt();order[end++]=j;visible[j]=visible[i];}}
  check(end==n&&!parts.isEmpty());for(var a:list(root,"animations"))animation(a.getAsJsonObject());root=null;bin=null;
 }
 Matrix4f[] sample(String name,float tick,boolean loop,Map<String,Scene.Pose> layers){
  var pose=new Node[nodes.length];var world=new Matrix4f[nodes.length];
  for(int i=0;i<nodes.length;i++){var n=nodes[i];pose[i]=new Node(n.name,new Vector3f(n.t),new Quaternionf(n.r),new Vector3f(n.s),n.matrix);}
  if(!name.isEmpty()){
   Clip clip=clips.get(name);if(clip==null)throw new IllegalArgumentException("找不到 GLB 动画："+name);
   float sec=Math.max(0,tick)/20;if(loop&&clip.length>0)sec%=clip.length;
   for(var c:clip.channels)c.apply(pose[c.node],sec);
  }
  for(int i:order){var n=pose[i];var m=n.matrix==null?new Matrix4f().translationRotateScale(n.t,n.r,n.s):new Matrix4f(n.matrix);
   var extra=layers.get(n.name);if(extra!=null)m.translate(extra.x,extra.y,extra.z).rotate(extra.q).scale(extra.sx(),extra.sy(),extra.sz());
   world[i]=parent[i]<0?m:world[parent[i]].mul(m,m);check(world[i].isFinite());
  }return world;
 }
 static Matrix4f[] palette(Part p,Matrix4f[] world){
  Skin s=p.skin;if(s==null)return new Matrix4f[]{world[p.node]};
  var out=new Matrix4f[s.joints.length];
  // 直接输出演员空间坐标，蒙皮网格节点的世界变换已与其逆矩阵抵消。
  for(int j=0;j<out.length;j++)out[j]=world[s.joints[j]].mul(s.inverse[j],new Matrix4f());
  return out;
 }
 static void vertex(Part p,int i,Matrix4f[] palette,Matrix4f blend,Vector3f xyz,Vector3f normal,Matrix3f nm){
  if(p.skin==null)blend.set(palette[0]);else{
   blend.zero();for(int k=i*4;k<i*4+4;k++)if(p.weights[k]>0)blend.fma4x3(palette[(int)p.joints[k]],p.weights[k]);
  }
  int a=i*3;blend.transformPosition(xyz.set(p.pos[a],p.pos[a+1],p.pos[a+2]));check(xyz.isFinite());
  if(p.normal!=null&&Math.abs(blend.determinant3x3())>1e-10f){blend.normal(nm).transform(normal.set(p.normal[a],p.normal[a+1],p.normal[a+2])).normalize();if(normal.isFinite())return;}
  normal.set(0,1,0);
 }
}
