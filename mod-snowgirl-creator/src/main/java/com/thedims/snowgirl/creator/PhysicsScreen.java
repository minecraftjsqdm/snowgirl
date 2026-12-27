package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.MotionPhysics;
import com.thedims.snowgirl.MotionPhysics.Constraint;
import com.thedims.snowgirl.Scene.Track;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import static com.thedims.snowgirl.creator.Studio.*;

final class PhysicsScreen extends StudioPanel {
 private static final String[] LABELS={"时长(刻)","回接(刻)","重力","地面 Z","反弹","阻尼","冲量 X","冲量 Y","冲量 Z","边界半宽"};
 private final String[] values={"60","10","0.08","0","0.55","0.02","0","0","0.45","0"};
 private final Track target;
 private boolean inherit;
 private Constraint constraint=Constraint.FREE;
 private Button velocityButton,constraintButton;
 private String error="";

 PhysicsScreen(Studio p){
  super(p,"物理模拟");
  target=p.track();inherit=target.inheritVelocity;
  var s=target.physics;
  if(s!=null){
   inherit=s.inherit();constraint=s.constraint();
   values[0]=Integer.toString(s.ticks());values[1]=Integer.toString(s.blend());
   double[] params={s.gravity(),s.floor(),s.bounce(),s.damping(),s.impulseX(),s.impulseZ(),s.impulseY(),s.halfWidth()};
   for(int i=0;i<params.length;i++)values[i+2]=Double.toString(params[i]);
  }
 }
 private String velocityLabel(){return "继承速度："+(inherit?"开":"关");}
 private String constraintLabel(){
  return "约束："+switch(constraint){
   case FREE->"自由";case LOCK_X->"锁定 X";case LOCK_Z->"锁定 Y";case VERTICAL->"仅竖直";
  };
 }
 @Override protected void init(){
  font=p.fontForPanel();
  for(int i=0;i<values.length;i++){
   final int index=i;
   var box=entryField(64+i%2*184,44+i/2*24,118,LABELS[i],values[i]);
   box.setResponder(text->{values[index]=text;error="";});
  }
  velocityButton=control(8,166,174,velocityLabel(),false,()->{
   inherit=!inherit;velocityButton.setMessage(Component.literal(velocityLabel()));
  });
  constraintButton=control(192,166,174,constraintLabel(),false,()->{
   Constraint[] all=Constraint.values();constraint=all[(constraint.ordinal()+1)%all.length];
   constraintButton.setMessage(Component.literal(constraintLabel()));
  });
  control(8,233,85,"移除接管",false,this::removeTakeover).active=target.physics!=null;
  control(99,233,85,"仅逻辑触发",false,()->save(false,-1));
  control(190,233,85,"烘焙写帧",false,()->save(true,p.t));
  control(281,233,85,"此刻接管",true,()->save(false,p.t));
 }
 private boolean currentTarget(){
  if(p.track()==target)return true;
  error="轨道已切换，请重新打开物理模拟";return false;
 }
 private void removeTakeover(){
  if(!currentTarget())return;
  long tick=p.t;
  onClose();p.run(()->{MotionPhysics.configure(p.s,target,-1,null);p.locate(tick);p.message="已移除运行期接管";});
 }
 private double number(int i){return Double.parseDouble(values[i]);}
 private void save(boolean bake,long at){
  if(!currentTarget())return;
  long tick=p.t;
  MotionPhysics.Settings settings;
  try{
   settings=new MotionPhysics.Settings(Integer.parseInt(values[0].strip()),number(2),number(3),number(4),number(5),
    number(6),number(8),number(7),number(9),constraint,inherit,Integer.parseInt(values[1].strip()));
  }catch(NumberFormatException e){error="请输入有效数字，时长与回接使用整数";return;}
  catch(IllegalArgumentException e){error=e.getMessage();return;}
  onClose();
  p.run(()->{
   if(!bake){
    MotionPhysics.configure(p.s,target,at,settings);p.locate(tick);
    p.message=at<0?"已设置逻辑触发物理":"物理接管 ["+at+", "+(at+settings.ticks())+") 刻";
    return;
   }
   long end=MotionPhysics.bake(p.s,target,at,settings);
   p.selected.clear();p.locate(tick);
   p.message="物理已烘焙：第 "+at+"~"+end+" 刻 · 已交回时间轴";
  });
 }
 @Override public void render(GuiGraphics g,int mx,int my,float delta){
  var a=p.track();
  p.tile(g,0,0,width,37,SOFT);
  String time="第 "+p.t+" 刻";
  p.label(g,font.plainSubstrByWidth("轨道  "+a.name,width-24-font.width(time)),8,6,INK);
  p.label(g,time,width-8-font.width(time),6,BLUE);
  String state=a.physics==null?"未配置":a.physicsStart<0?"仅逻辑触发":"接管 ["+a.physicsStart+", "+(a.physicsStart+a.physics.ticks())+") 刻";
  p.label(g,state,8,21,MUTE);
  for(int i=0;i<LABELS.length;i++)p.label(g,LABELS[i],8+i%2*184,49+i/2*24,INK);
  p.label(g,"边界为 0 时无墙，回接为 0 时到期直接交还。",8,193,MUTE);
  if(error.isEmpty())p.label(g,"烘焙会覆盖区间内的关键帧，并移除接管。",8,210,INK);
  else g.drawWordWrap(font,Component.literal(error),8,208,width-16,BLUE);
  super.render(g,mx,my,delta);
 }
}
