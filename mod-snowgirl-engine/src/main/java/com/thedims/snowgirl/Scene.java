package com.thedims.snowgirl;
import com.google.gson.*;
import java.util.*;
import org.joml.Quaternionf;

/** 时间以游戏刻计，坐标相对于开播位置。 */
class SceneFields {
 transient JsonObject extra;
 void copyExtra(SceneFields target){if(extra!=null)target.extra=extra.deepCopy();}
}
public class Scene extends SceneFields {
 public static final Gson JSON=new GsonBuilder().setPrettyPrinting().disableHtmlEscaping()
   .registerTypeAdapterFactory(new TypeAdapterFactory(){
    public <T> TypeAdapter<T> create(Gson gson,com.google.gson.reflect.TypeToken<T> type){
     if(!SceneFields.class.isAssignableFrom(type.getRawType()))return null;
     var delegate=gson.getDelegateAdapter(this,type);
     var tree=gson.getAdapter(JsonElement.class);
     Set<String> known=new HashSet<>();
     for(var field:type.getRawType().getFields())if(!java.lang.reflect.Modifier.isStatic(field.getModifiers()))known.add(field.getName());
     return new TypeAdapter<T>(){
      public T read(com.google.gson.stream.JsonReader in)throws java.io.IOException{
       var obj=tree.read(in).getAsJsonObject();
       // JsonTreeReader truncates fractional coordinates; retain JsonReader's integer checks.
       T value=delegate.fromJson(obj.toString());
       obj.keySet().removeAll(known);
       if(!obj.isEmpty())((SceneFields)value).extra=obj;
       return value;
      }
      public void write(com.google.gson.stream.JsonWriter out,T value)throws java.io.IOException{
       var extra=((SceneFields)value).extra;
       if(extra==null){delegate.write(out,value);return;}
       var obj=delegate.toJsonTree(value).getAsJsonObject();
       for(var entry:extra.entrySet())obj.add(entry.getKey(),entry.getValue());
       boolean previous=out.getSerializeNulls();
       try{out.setSerializeNulls(true);tree.write(out,obj);}finally{out.setSerializeNulls(previous);}
      }
     }.nullSafe();
    }
   }).create();
 public int formatVersion=2;
 public LogicGraph logic=new LogicGraph(List.of(),List.of());
 public List<RecordedClip> recordings=new ArrayList<>();
 public List<String> requiredCapabilities=new ArrayList<>();
 public String anchorEntity="";
 public long enterTicks,returnTick=-1;
 public String endView="restore",enterCurve="smooth",exitCurve="smooth";
 public boolean followView=true,avoidWalls=true;
 public long length=200;
 public static final int MAX_BACKDROP_BLOCKS=2_500_000,MAX_BACKDROP_CHUNKS=65_536;
 public List<Backdrop> backdrops=new ArrayList<>();
 public static class Backdrop extends SceneFields {
  public String id="",name="";
  public long tick;
  public int x,y,z;
  public List<Chunk> chunks=new ArrayList<>();
 }
 public static class Chunk extends SceneFields {
  public int x,y,z;
  public List<Block> blocks=new ArrayList<>();
 }
 public static class Block extends SceneFields {
  public int x,y,z,dataVersion;
  public String state="minecraft:air",nbt="";
 }
 public Map<net.minecraft.core.BlockPos,Block> backdropAt(long tick){
  return backdropAt(tick,(b,c)->true);
 }
 Map<net.minecraft.core.BlockPos,Block> backdropAt(long tick,java.util.function.BiPredicate<Backdrop,Chunk> visible){
  Map<net.minecraft.core.BlockPos,Block> result=new LinkedHashMap<>();
  backdrops.stream().filter(b->b.tick<=tick).sorted(Comparator.comparingLong(b->b.tick)).forEachOrdered(b->{
   for(var c:b.chunks)if(visible.test(b,c))for(var v:c.blocks)result.put(new net.minecraft.core.BlockPos(
    Math.toIntExact((long)b.x+c.x+v.x),Math.toIntExact((long)b.y+c.y+v.y),Math.toIntExact((long)b.z+c.z+v.z)),v);
  });
  return result;
 }
 private void checkBackdrops(){
  long chunks=0,blocks=0;
  if(backdrops==null)throw new IllegalArgumentException("布景列表错误");
  for(var b:backdrops){
   if(b==null||b.tick<0||b.chunks==null||(chunks+=b.chunks.size())>MAX_BACKDROP_CHUNKS)throw new IllegalArgumentException("布景时间或分片数错误");
   length=Math.max(length,b.tick);
   for(var c:b.chunks){
    if(c==null||((c.x|c.y|c.z)&15)!=0||c.blocks==null||c.blocks.size()>4096||(blocks+=c.blocks.size())>MAX_BACKDROP_BLOCKS)throw new IllegalArgumentException("布景分片坐标或容量错误");
    for(var v:c.blocks){
     if(v==null||((v.x|v.y|v.z)&~15)!=0||v.state==null||v.state.isBlank()||v.dataVersion<0)throw new IllegalArgumentException("布景方块错误");
     if(v.nbt==null)v.nbt="";
     long x=(long)b.x+c.x+v.x,y=(long)b.y+c.y+v.y,z=(long)b.z+c.z+v.z;
     if((int)x!=x||(int)y!=y||(int)z!=z)throw new IllegalArgumentException("布景坐标溢出");
    }
   }
  }
 }
 public float speed=1;
 public List<Track> tracks=new ArrayList<>();
 public List<Cue> cues=new ArrayList<>();
 public record Cue(long t,long duration,String type,String value){}
 public enum ScaleMode { X,Y,Z,XY,XZ,YZ,XYZ }
 public static class Key extends SceneFields {
  public float scaleX=1,scaleY=1,scaleZ=1;
  public String scaleMode="XYZ";
  public float sx(){return scale*scaleX;}
  public float sy(){return scale*scaleY;}
  public float sz(){return scale*scaleZ;}
  public void setScale(ScaleMode mode,float factor){
   scaleMode=mode.name();
   if(scaleMode.contains("X"))scaleX=factor;
   if(scaleMode.contains("Y"))scaleY=factor;
   if(scaleMode.contains("Z"))scaleZ=factor;
  }
  public long t;
  public float x,y,z,yaw,pitch,roll,scale=1,fov=55,shake;
  public String curve="smooth";
  public Quaternionf rotation(){float r=(float)Math.PI/180;return new Quaternionf().rotationYXZ(-yaw*r,pitch*r,roll*r);}
  public Key copy(){
   Key k=new Key();k.t=t;k.x=x;k.y=y;k.z=z;k.yaw=yaw;k.pitch=pitch;k.roll=roll;
   k.scaleX=scaleX;k.scaleY=scaleY;k.scaleZ=scaleZ;k.scaleMode=scaleMode;
   k.scale=scale;k.fov=fov;k.shake=shake;k.curve=curve;copyExtra(k);return k;
  }
 }
 public enum Axis {
  X,Y,Z,YAW,PITCH,ROLL,SCALE,FOV,SHAKE,WEIGHT,SCALE_X,SCALE_Y,SCALE_Z;
  public float read(Key k,float weight){return switch(this){
   case X->k.x;case Y->k.y;case Z->k.z;case YAW->k.yaw;case PITCH->k.pitch;case ROLL->k.roll;
   case SCALE_X->k.scaleX;case SCALE_Y->k.scaleY;case SCALE_Z->k.scaleZ;case SCALE->k.scale;case FOV->k.fov;case SHAKE->k.shake;case WEIGHT->weight;};}
  public float limit(float v,boolean bone){return switch(this){
   case SCALE,SCALE_X,SCALE_Y,SCALE_Z->Math.max(bone?0:0.00001f,v);case FOV->Math.clamp(v,1f,175f);
   case WEIGHT->Math.clamp(v,0f,1f);default->v;};}
 }
 public static final List<String> PRESETS=List.of("linear","smooth","in","out","inOut","sine","expo","back","elastic","bounce","cut","auto","bezier");
 public static class Point extends SceneFields {
  public long t;
  public float value,left=1f/3,right=1f/3,dyLeft,dyRight;
  public String mode="auto";
  public Point(){}
  public Point(long tick,float v,String m){t=tick;value=v;mode=m;}
  public Point copy(){Point p=new Point(t,value,mode);p.left=left;p.right=right;p.dyLeft=dyLeft;p.dyRight=dyRight;copyExtra(p);return p;}
 }
 static double bounce(double u){
  if(u<1/2.75)return 7.5625*u*u;
  if(u<2/2.75){u-=1.5/2.75;return 7.5625*u*u+.75;}
  if(u<2.5/2.75){u-=2.25/2.75;return 7.5625*u*u+.9375;}
  u-=2.625/2.75;return 7.5625*u*u+.984375;
 }
 public static double ease(String mode,double u){
  if(u<=0||u>=1)return u;
  double d=u-1;
  return switch(mode){
   case "smooth"->u*u*(3-2*u);case "in"->u*u;case "out"->u*(2-u);
   case "inOut"->u<.5?2*u*u:1-2*d*d;case "sine"->.5-.5*Math.cos(Math.PI*u);
   case "expo"->u<.5?Math.pow(2,20*u-11):1-Math.pow(2,9-20*u);
   case "back"->1+d*d*(2.70158*d+1.70158);
   case "elastic"->1-Math.pow(2,-10*u)*Math.cos(u*20*Math.PI/3);
   case "bounce"->bounce(u);case "cut"->0;default->u;
  };
 }
 static double cubic(double a,double b,double c,double d,double u){
  double v=1-u;return v*v*v*a+3*v*u*(v*b+u*c)+u*u*u*d;
 }
 public static float tangent(List<Point> points,int i){
  Point a=points.get(Math.max(0,i-1)),b=points.get(Math.min(points.size()-1,i+1));
  return a==b?0:(b.value-a.value)/(b.t-a.t);
 }
 public static float sample(List<Point> points,long t){
  int lo=0,hi=points.size();while(lo<hi){int mid=(lo+hi)>>>1;if(points.get(mid).t<=t)lo=mid+1;else hi=mid;}
  if(lo==0)return points.getFirst().value;
  Point a=points.get(lo-1);if(lo==points.size()||a.t==t)return a.value;
  Point b=points.get(lo);double span=b.t-a.t,u=(t-a.t)/span;
  if("auto".equals(a.mode))return (float)cubic(a.value,a.value+tangent(points,lo-1)*span/3,b.value-tangent(points,lo)*span/3,b.value,u);
  if("bezier".equals(a.mode)){
   // 水平手柄按区间长度保存；求逆得到给定时间的参数。
   double l=0,r=1;for(int i=0;i<24;i++){double m=(l+r)/2;if(cubic(0,a.right,1-b.left,1,m)<u)l=m;else r=m;}
   return (float)cubic(a.value,a.value+a.dyRight,b.value+b.dyLeft,b.value,(l+r)/2);
  }
  return (float)(a.value+(b.value-a.value)*ease(a.mode,u));
 }
 public static class Track extends SceneFields {
  public boolean locked;
  public String group="",sceneGroup="",linkId="";
  public Map<Axis,List<Point>> curves=new LinkedHashMap<>();
  public boolean spline;
  public String pathSpeed="linear";
  public String name="镜头",kind="camera",id="",target="",texture="";
  public String appearanceKind="",appearance="";
  // 空类型沿用旧轨道语义；方块格坐标与连续动画坐标分开保存。
  public String objectKind="",structureId="",parent="";
  public int blockX,blockY,blockZ;
  public String sourceDimension="",sourceEntity="";
  public int sourceX,sourceY,sourceZ;
  public float localX,localY,localZ,localYaw,localPitch,localRoll;
  public boolean inheritVelocity,visibilityPaused;
  public MotionPhysics.Settings physics;
  public long physicsStart=-1;
  transient final NavigableSet<Long> starts=new TreeSet<>(),stops=new TreeSet<>();
  public String bindingKind="virtual",authority="timeline";

  /** 解绑瞬间的世界姿态。传入已求值的父世界姿态及子局部缩放，不修改关键帧。 */
  public Pose detachedPose(Pose parentWorld,float localScale){
   Pose world=new Pose();
   var offset=parentWorld.q.transform(new org.joml.Vector3f(localX,localY,localZ).mul(parentWorld.sx(),parentWorld.sy(),parentWorld.sz()));
   world.scaleX=parentWorld.scaleX;world.scaleY=parentWorld.scaleY;world.scaleZ=parentWorld.scaleZ;
   world.x=parentWorld.x+offset.x;world.y=parentWorld.y+offset.y;world.z=parentWorld.z+offset.z;
   Key local=new Key();local.yaw=localYaw;local.pitch=localPitch;local.roll=localRoll;
   world.q.set(parentWorld.q).mul(local.rotation());world.scale=parentWorld.scale*localScale;
   return world;
  }
  public String animation="";
  public boolean loop=true;
  public int layer;
  public String channel="all",source="";
  public float weight=1;
  public boolean override;
  public List<Key> keys=new ArrayList<>();
  public void put(Key k){
   curves.forEach((axis,points)->{
    if(axis==Axis.WEIGHT)return;
    int i=0;while(i<points.size()&&points.get(i).t<k.t)i++;
    float v=axis.read(k,weight);
    if(i<points.size()&&points.get(i).t==k.t)points.get(i).value=v;
    else points.add(i,new Point(k.t,v,PRESETS.contains(k.curve)?k.curve:"smooth"));
   });
   if(keys.isEmpty()||keys.getLast().t<k.t){keys.add(k);return;}if(keys.getLast().t==k.t){keys.set(keys.size()-1,k);return;}keys.removeIf(v->v.t==k.t);keys.add(k);keys.sort(Comparator.comparingLong(v->v.t));}
  public List<Point> editable(Axis axis){
   List<Point> out=new ArrayList<>();
   if(curves.containsKey(axis)){for(Point pt:curves.get(axis))out.add(pt.copy());return out;}
   for(Key k:keys){float v=axis.read(k,weight);
    if(axis==Axis.YAW&&!out.isEmpty()){float prev=out.getLast().value;v=prev+(float)Math.IEEEremainder(v-prev,360);}
    out.add(new Point(k.t,v,PRESETS.contains(k.curve)?k.curve:"linear"));
   }
   return out;
  }
  public float value(Axis axis,long t,float fallback){
   var points=curves.get(axis);return points==null?fallback:axis.limit(sample(points,t),"bone".equals(kind));
  }
  private static float spatial(float p,float a,float b,float q,double u){
   return (float)cubic(a,a+(b-p)/6.0,b-(q-a)/6.0,b,u);
  }
  private void path(Key out,int i,double u){
   Key p=keys.get(Math.max(i-1,0)),a=keys.get(i),b=keys.get(i+1),q=keys.get(Math.min(keys.size()-1,i+2));
   out.x=spatial(p.x,a.x,b.x,q.x,u);out.y=spatial(p.y,a.y,b.y,q.y,u);out.z=spatial(p.z,a.z,b.z,q.z,u);
  }
  private double distanceTime(int i,double fraction){
   double[] arc=new double[33];Key prev=keys.get(i),tmp=new Key();
   for(int j=1;j<=32;j++){
    float x=prev.x,y=prev.y,z=prev.z;path(tmp,i,j/32.0);
    arc[j]=arc[j-1]+Math.hypot(Math.hypot(tmp.x-x,tmp.y-y),tmp.z-z);prev=tmp;
   }
   double goal=arc[32]*fraction;
   for(int j=1;j<=32;j++)if(arc[j]>=goal&&arc[j]>arc[j-1])return (j-1+(goal-arc[j-1])/(arc[j]-arc[j-1]))/32;
   return fraction;
  }
  public Key at(long t){
   Key p=base(t);if(curves.isEmpty())return p;
   Key k=p.copy();k.t=t;
   k.x=value(Axis.X,t,p.x);k.y=value(Axis.Y,t,p.y);k.z=value(Axis.Z,t,p.z);
   k.yaw=value(Axis.YAW,t,p.yaw);k.pitch=value(Axis.PITCH,t,p.pitch);k.roll=value(Axis.ROLL,t,p.roll);
   k.scaleX=value(Axis.SCALE_X,t,p.scaleX);k.scaleY=value(Axis.SCALE_Y,t,p.scaleY);k.scaleZ=value(Axis.SCALE_Z,t,p.scaleZ);
   k.scale=value(Axis.SCALE,t,p.scale);k.fov=value(Axis.FOV,t,p.fov);k.shake=value(Axis.SHAKE,t,p.shake);return k;
  }
  private Key base(long t){
   int lo=0,hi=keys.size();while(lo<hi){int mid=(lo+hi)>>>1;if(keys.get(mid).t<=t)lo=mid+1;else hi=mid;}
   Key a=keys.get(Math.max(0,lo-1)),b=keys.get(Math.min(lo,keys.size()-1));
   if(a==b||a.curve.equals("cut"))return a;
   double time=(double)(t-a.t)/(b.t-a.t),u=ease(a.curve,time);
   float uf=(float)u;Key p=new Key();p.x=a.x+(b.x-a.x)*uf;p.y=a.y+(b.y-a.y)*uf;p.z=a.z+(b.z-a.z)*uf;
   if(spline)path(p,lo-1,"constant".equals(pathSpeed)?distanceTime(lo-1,time):ease(pathSpeed,time));
   p.pitch=a.pitch+(b.pitch-a.pitch)*uf;p.roll=a.roll+(b.roll-a.roll)*uf;
   p.yaw=a.yaw+(float)Math.IEEEremainder(b.yaw-a.yaw,360)*uf;
   p.t=t;p.scaleMode=a.scaleMode;
   p.scaleX=a.scaleX+(b.scaleX-a.scaleX)*uf;p.scaleY=a.scaleY+(b.scaleY-a.scaleY)*uf;p.scaleZ=a.scaleZ+(b.scaleZ-a.scaleZ)*uf;
   p.scale=a.scale+(b.scale-a.scale)*uf;p.fov=a.fov+(b.fov-a.fov)*uf;p.shake=a.shake+(b.shake-a.shake)*uf;
   return p;
  }
 }
 public static class Pose {
  public float x,y,z,scale=1,scaleX=1,scaleY=1,scaleZ=1;
  public float sx(){return scale*scaleX;}
  public float sy(){return scale*scaleY;}
  public float sz(){return scale*scaleZ;}
  public Quaternionf q=new Quaternionf();
  public void mix(Track a,long time){
   float w=a.value(Axis.WEIGHT,time,a.weight);if(time<a.keys.getFirst().t||w==0)return;
   Key k=a.at(time);boolean all=a.channel.equals("all");
   if(all||a.channel.equals("position")){
    x+=w*(k.x-(a.override?x:0));y+=w*(k.y-(a.override?y:0));z+=w*(k.z-(a.override?z:0));
   }
   if(all||a.channel.equals("rotation")){
    if(a.override)q.slerp(k.rotation(),w);else q.mul(new Quaternionf().slerp(k.rotation(),w));
   }
   if(all||a.channel.equals("scale")){
    scale=a.override?scale+w*(k.scale-scale):scale*(1+w*(k.scale-1));
    scaleX=a.override?scaleX+w*(k.scaleX-scaleX):scaleX*(1+w*(k.scaleX-1));
    scaleY=a.override?scaleY+w*(k.scaleY-scaleY):scaleY*(1+w*(k.scaleY-1));
    scaleZ=a.override?scaleZ+w*(k.scaleZ-scaleZ):scaleZ*(1+w*(k.scaleZ-1));
   }
  }
 }
 public Map<String,Pose> poses(String target,long time){
  Map<String,Pose> out=new HashMap<>();
  tracks.stream().filter(a->a.kind.equals("bone")&&a.target.equals(target)).sorted(Comparator.comparingInt(a->a.layer)).forEach(a->out.computeIfAbsent(a.id,i->new Pose()).mix(a,time));return out;
 }
 public Key worldKey(Track track,long tick){
  Key key=track.at(tick).copy();key.t=tick;
  if(track.physics!=null)MotionPhysics.apply(track,tick,key);
  if(track.objectKind.equals("block")){
   key.x=track.blockX+.5f;key.y=track.blockY+.5f;key.z=track.blockZ+.5f;
   key.yaw=key.pitch=key.roll=0;key.scale=key.scaleX=key.scaleY=key.scaleZ=1;
  }
  if(track.parent.isEmpty())return key;
  var parent=tracks.stream().filter(a->a.objectKind.equals("structure")&&(a.name.equals(track.parent)||a.structureId.equals(track.parent))).findFirst().orElseThrow();
  return compose(worldKey(parent,tick),track,key);
 }
 public void setWorldPosition(Track track,long tick,Key key,float x,float y,float z){
  if(track.parent.isEmpty()){key.x=x;key.y=y;key.z=z;return;}
  var parent=tracks.stream().filter(a->a.objectKind.equals("structure")&&(a.name.equals(track.parent)||a.structureId.equals(track.parent))).findFirst().orElseThrow();
  var base=worldKey(parent,tick);
  var pos=new org.joml.Vector3f(x-base.x,y-base.y,z-base.z);
  base.rotation().conjugate().transform(pos).div(base.sx(),base.sy(),base.sz()).sub(track.localX,track.localY,track.localZ);
  Key local=new Key();local.yaw=track.localYaw;local.pitch=track.localPitch;local.roll=track.localRoll;
  local.rotation().conjugate().transform(pos);
  key.x=pos.x;key.y=pos.y;key.z=pos.z;
 }
 private static Key compose(Key base,Track track,Key child){
  Key local=new Key();local.yaw=track.localYaw;local.pitch=track.localPitch;local.roll=track.localRoll;
  var pos=local.rotation().transform(new org.joml.Vector3f(child.x,child.y,child.z)).add(track.localX,track.localY,track.localZ);
  var rot=base.rotation();rot.transform(pos.mul(base.sx(),base.sy(),base.sz()));
  child.scaleX*=base.scaleX;child.scaleY*=base.scaleY;child.scaleZ*=base.scaleZ;
  child.x=base.x+pos.x;child.y=base.y+pos.y;child.z=base.z+pos.z;child.scale*=base.scale;
  var angles=rot.mul(local.rotation()).mul(child.rotation()).getEulerAnglesYXZ(new org.joml.Vector3f());
  child.yaw=(float)-Math.toDegrees(angles.y);child.pitch=(float)Math.toDegrees(angles.x);child.roll=(float)Math.toDegrees(angles.z);
  return child;
 }
 public long editableLength(){long extra=length/3+(length%3==0?0:1);return length>Long.MAX_VALUE-extra?Long.MAX_VALUE:length+extra;}
 static boolean unknownVisual(Track track){return !OBJECT_KINDS.contains(track.objectKind)||!VISUAL_KINDS.contains(track.kind);}
 private static final Set<String> VISUAL_KINDS=Set.of("camera","bone","player","entity","item","block","geo","glb");
 private static final Set<String> OBJECT_KINDS=Set.of("","block","entity","display","structure");
 private static final Set<String> BINDINGS=Set.of("virtual","real","mapped");
 private static final Set<String> AUTHORITIES=Set.of("static","timeline","physics","recorded");
 private void checkObjects(){
  Map<String,Track> structures=new HashMap<>();
  for(Track a:tracks){
   if(a.objectKind==null)throw new IllegalArgumentException("objectKind 错误："+a.name);
   // 未知类型来自新版本或缺失扩展：保留原值，按无结构语义的占位对象编辑。
   if(!OBJECT_KINDS.contains(a.objectKind))continue;
   if(a.bindingKind==null||!BINDINGS.contains(a.bindingKind))throw new IllegalArgumentException("bindingKind 错误："+a.name);
   if(a.authority==null||!AUTHORITIES.contains(a.authority))throw new IllegalArgumentException("authority 错误："+a.name);
   if(a.parent==null||a.structureId==null||!a.parent.equals(a.parent.strip())||!a.structureId.equals(a.structureId.strip()))
    throw new IllegalArgumentException("结构体引用错误："+a.name);
   if(!Float.isFinite(a.localX)||!Float.isFinite(a.localY)||!Float.isFinite(a.localZ)||
      !Float.isFinite(a.localYaw)||!Float.isFinite(a.localPitch)||!Float.isFinite(a.localRoll))
    throw new IllegalArgumentException("局部姿态错误："+a.name);
   if(a.physics!=null){
    MotionPhysics.validate(a,a.physicsStart,a.physics);
    if(a.physicsStart>=0)length=Math.max(length,a.physicsStart+a.physics.ticks());
   }
   else if(a.physicsStart!=-1)throw new IllegalArgumentException("缺少物理设置："+a.name);
   if("structure".equals(a.objectKind)){
    if(a.name==null||a.name.isBlank()||structures.putIfAbsent(a.name,a)!=null||
       (!a.structureId.isEmpty()&&!a.structureId.equals(a.name)&&structures.putIfAbsent(a.structureId,a)!=null))
     throw new IllegalArgumentException("结构体标识无效或重复："+a.name);
   }
  }
  for(Track a:tracks){
   if(a.parent.isEmpty())continue;
   Set<Track> seen=new HashSet<>();
   for(Track p=a;!p.parent.isEmpty();){
    if(!seen.add(p))throw new IllegalArgumentException("结构体循环引用："+a.name);
    Track next=structures.get(p.parent);
    if(next==null)throw new IllegalArgumentException("父结构体不存在："+p.parent);
    p=next;
   }
  }
 }
 public Scene check(){
  var errors=logic.validate();
  if(!errors.isEmpty())throw new IllegalArgumentException("积木连线错误："+errors.getFirst());
  for(var clip:recordings)clip.validate();
  long required=Math.max(1,length);
  for(Track a:tracks){
   if(a==null||a.keys==null||a.curves==null)throw new IllegalArgumentException("轨道数据错误");
   for(Key k:a.keys){if(k==null||k.t<0)throw new IllegalArgumentException("关键帧时间错误："+a.name);required=Math.max(required,k.t);}
   for(var points:a.curves.values())if(points!=null)for(Point point:points){if(point==null||point.t<0)throw new IllegalArgumentException("曲线时间错误："+a.name);required=Math.max(required,point.t);}
  }
  for(Cue cue:cues){if(cue==null||cue.t()<0||cue.duration()<0)throw new IllegalArgumentException("事件时间错误");try{required=Math.max(required,Math.addExact(cue.t(),cue.duration()));}catch(ArithmeticException ex){throw new IllegalArgumentException("事件时长超出刻数范围",ex);}}
  length=required;
  for(Track a:tracks)if(!(a.weight>=0&&a.weight<=1)||a.layer<0||!Set.of("all","rotation","position","scale").contains(a.channel))throw new IllegalArgumentException("图层参数错误："+a.name);
  if(length<1||!(speed>0&&speed<=10)||tracks.size()>256||tracks.stream().noneMatch(a->a.kind.equals("camera")))throw new IllegalArgumentException("检查时长、速度和镜头");
  var curves=Set.of("linear","smooth","in","out");
  if(enterTicks<0||enterTicks>length||returnTick< -1||returnTick>length||(returnTick>=0&&returnTick<enterTicks)||!curves.contains(enterCurve)||!curves.contains(exitCurve)||!Set.of("restore","first","back","front","free").contains(endView))throw new IllegalArgumentException("检查镜头衔接时长、曲线和人称");
  Set<String> names=new HashSet<>();
  for(Track a:tracks){if(!names.add(a.name)||a.keys.isEmpty())throw new IllegalArgumentException("重名或空轨道："+a.name);
   if(!Set.of("linear","smooth","in","out","constant").contains(a.pathSpeed)||a.curves==null)throw new IllegalArgumentException("路径参数错误："+a.name);
   for(var entry:a.curves.entrySet()){
    Axis axis=entry.getKey();long last=-1;
    if(axis==null||entry.getValue()==null||entry.getValue().isEmpty())throw new IllegalArgumentException("空曲线："+a.name);
    for(Point pt:entry.getValue()){
     if(pt==null||pt.t<=last||pt.t>length||pt.mode==null||!PRESETS.contains(pt.mode)||!Float.isFinite(pt.value+pt.dyLeft+pt.dyRight)
        ||!(pt.left>=0&&pt.left<=1&&pt.right>=0&&pt.right<=1)||axis.limit(pt.value,"bone".equals(a.kind))!=pt.value)
      throw new IllegalArgumentException("曲线错误："+a.name+" / "+axis);
     last=pt.t;
    }
   }
   long prev=-1;for(Key k:a.keys){if(k.t<=prev||k.t>length||!Float.isFinite(k.x+k.y+k.z+k.pitch+k.roll+k.yaw+k.scale+k.fov+k.shake)||!Float.isFinite(k.sx()+k.sy()+k.sz())||k.scale<0||k.scaleX<0||k.scaleY<0||k.scaleZ<0||((k.sx()==0||k.sy()==0||k.sz()==0)&&!a.kind.equals("bone"))||k.fov<1||k.fov>175||k.curve==null)throw new IllegalArgumentException("关键帧错误："+a.name);prev=k.t;}}
  for(Track a:tracks)if(!a.target.isEmpty()&&!names.contains(a.target))throw new IllegalArgumentException("目标不存在："+a.target);
  checkBackdrops();
  checkObjects();
  return this;
 }
}
