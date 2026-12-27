package com.thedims.snowgirl;
import java.util.*;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import org.joml.Vector3f;

public class GlbCheck {
 static void near(float actual,float expected){if(!(Math.abs(actual-expected)<.0001f))throw new AssertionError(actual+" != "+expected);}
 static Vector3f point(Glb model,int index,float tick,boolean loop){
  var p=model.parts.getFirst();var xyz=new Vector3f();var normal=new Vector3f();
  var world=model.sample("wave",tick,loop,Map.of());
  Glb.vertex(p,index,Glb.palette(p,world),new Matrix4f(),xyz,normal,new Matrix3f());near(normal.z,-1);return xyz;
 }
 static void reject(byte[] b){try{Glb.parse(b);throw new AssertionError("损坏数据被接受");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args)throws Exception{
  Scene camera=Scene.JSON.fromJson("{\"tracks\":[{\"keys\":[{}]}]}",Scene.class).check();
  if(!camera.endView.equals("restore")||camera.enterTicks!=0||camera.returnTick!=-1)throw new AssertionError("旧工程默认值");
  camera.enterTicks=20;camera.returnTick=20;
  for(String mode:List.of("first","back","front","restore","free")){
   camera.endView=mode;if(!Scene.JSON.fromJson(Scene.JSON.toJson(camera),Scene.class).check().endView.equals(mode))throw new AssertionError(mode);
  }
  camera.returnTick=19;
  try{camera.check();throw new AssertionError("入镜出镜重叠");}catch(IllegalArgumentException expected){}
  System.out.println("Camera settings PASS");
  byte[] b;try(var in=GlbCheck.class.getResourceAsStream("/assets/snowgirl_engine/models/pennant.glb")){b=in.readAllBytes();}
  var model=Glb.parse(b);var part=model.parts.getFirst();near(part.weights()[4*4+1],2f/3);near(part.uv()[10],1);
  near(point(model,6,0,false).y,2);
  var mid=point(model,6,10,false);near(mid.x,-.7071068f);near(mid.y,1.7071068f);
  near(point(model,6,20,false).x,-.8f);
  near(point(model,4,20,false).x,.2f-.55f/3-1f/3);
  near(point(model,4,20,false).y,1.5f/3+.45f*2/3);
  near(point(model,6,50,false).x,0);near(point(model,6,50,true).x,mid.x);
  near(point(model,6,10,false).x,mid.x);near(point(model,6,10,false).x,mid.x);
  var layer=new Scene.Pose();layer.x=3;near(model.sample("wave",10,false,Map.of("base",layer))[1].m30(),3);
  near(point(model,6,10,false).x,mid.x);
  reject(Arrays.copyOf(b,b.length-1));var bad=b.clone();bad[0]=0;reject(bad);
  String raw=new String(b,java.nio.charset.StandardCharsets.ISO_8859_1);
  reject(raw.replace("\"byteStride\":36","\"byteStride\":99").getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
  System.out.println("GLB PASS: inverse bind, weights, STEP, slerp, seek, loop, layers, invalid x3; midpoint="+mid);
 }
}
