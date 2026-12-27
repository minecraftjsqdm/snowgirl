package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Scene;
import com.thedims.snowgirl.Scene.*;
import net.minecraft.client.gui.GuiGraphics;
import java.util.*;
import static com.thedims.snowgirl.creator.Studio.*;

final class CurveScreen extends StudioPanel {
 private static final int ORANGE=0xffec9146;
 private static final Axis[] STAGE_AXES={Axis.X,Axis.Z,Axis.Y,Axis.YAW,Axis.PITCH,Axis.ROLL,Axis.SCALE,Axis.FOV,Axis.SHAKE,Axis.WEIGHT,Axis.SCALE_X,Axis.SCALE_Z,Axis.SCALE_Y};
 private static final String[] CHANNELS=Arrays.stream(Axis.values()).map(a->switch(a){
  case Y->"Z";case Z->"Y";case YAW->"偏航";case PITCH->"俯仰";case ROLL->"滚转";case SCALE->"缩放";case SCALE_X->"缩放X";case SCALE_Y->"缩放Z";case SCALE_Z->"缩放Y";case SHAKE->"抖动";case WEIGHT->"权重";
  default->a.name().replace("SCALE_","缩放").replace("SCALE","缩放");
 }).toArray(String[]::new);
 private static final String[] MODES={"线性","平滑","缓入","缓出","缓入出","正弦","指数","回弹","弹性","弹跳","阶跃","自动","贝塞尔"};
 private static final List<String> SPEED=List.of("linear","smooth","in","out","constant");
 private static final String[] SPEED_NAMES={"线性","平滑","加速","减速","段匀速"};
 private enum Drag { NONE,KEY,LEFT,RIGHT,TIME }
 private record Hit(int x,int y,int w,Runnable action){}
 private final List<Hit> hits=new ArrayList<>();
 private Track source;
 private long revision;
 private Axis axis=Axis.X;
 private List<Point> points;
 private int selected,w,h,gx,gy,gw,gh,mx,my;
 private static final int x=9,y=3;
 private float low,high;
 private Drag drag=Drag.NONE;
 private double dx,dy;
 private boolean changed;

 CurveScreen(Studio p){super(p,"曲线编辑");}
 private Track track(){return p.track();}
 private void locate(long tick){if(minecraft.level==null||minecraft.player==null)p.t=Math.clamp(tick,0L,p.s.editableLength());else p.locate(Math.clamp(tick,0L,p.s.length));}
 @Override protected void init(){
  font=p.fontForPanel();
  w=width-2*x;h=height-y-5;gx=x+46;gy=y+95;gw=w-62;gh=h-133;
  reload();
 }
 private void layout(int mode){
  var a=p.windows.curves;
  a.scale=mode==2?Float.MAX_VALUE:Math.min(p.w/1140f,p.h/710f);
  p.windows.fit(a);
  a.x=(p.w-a.wide())/2;
  a.y=mode==0?p.h-a.high()-12:(p.h-a.high())/2;
  p.windows.fit(a);p.windows.save();
 }
 private void sync(){
  if(source!=track()||revision!=p.journal.revision)reload();
 }
 private void reload(){
  source=track();revision=p.journal.revision;
  drag=Drag.NONE;changed=false;points=source.editable(axis);selected=0;
  for(int i=1;i<points.size()&&points.get(i).t<=p.t;i++)selected=i;
  fit();
 }
 private void fit(){
  low=high=points.getFirst().value;
  for(int i=0;i<points.size();i++){
   Point a=points.get(i);low=Math.min(low,a.value);high=Math.max(high,a.value);
   if(i>0&&points.get(i-1).mode.equals("bezier")){low=Math.min(low,a.value+a.dyLeft);high=Math.max(high,a.value+a.dyLeft);}
   if(a.mode.equals("bezier")){low=Math.min(low,a.value+a.dyRight);high=Math.max(high,a.value+a.dyRight);}
  }
  float pad=Math.max(axis==Axis.WEIGHT?.15f:1,(high-low)*.45f);low-=pad;high+=pad;
 }
 private void edit(Runnable change,long tick){
  if(!track().locked)p.run(()->{change.run();locate(Math.clamp(tick,0L,p.s.editableLength()));});
  reload();
 }
 private void save(long tick){edit(()->{track().curves.put(axis,points);p.s.length=Math.max(p.s.length,points.stream().mapToLong(a->a.t).max().orElse(0));},tick);}
 private void preset(int mode){
  if(track().locked||points.size()<2)return;
  int i=Math.min(selected,points.size()-2);Point a=points.get(i),b=points.get(i+1);
  String next=Scene.PRESETS.get(mode);
  if(next.equals("bezier")&&!a.mode.equals(next)){
   a.right=b.left=1f/3;float span=(b.t-a.t)/3f;
   a.dyRight=Scene.tangent(points,i)*span;b.dyLeft=-Scene.tangent(points,i+1)*span;
  }
  a.mode=next;save(a.t);
 }
 private void target(){
  List<String> names=new ArrayList<>();names.add("");
  for(Track a:p.s.tracks)if(a!=track()&&!a.kind.equals("bone"))names.add(a.name);
  edit(()->track().target=names.get((names.indexOf(track().target)+1)%names.size()),p.t);
 }
 private void add(long t,float v){
  if(track().locked)return;
  points.removeIf(a->a.t==t);points.add(new Point(t,limit(v),"auto"));points.sort(Comparator.comparingLong(a->a.t));save(t);
 }
 private void remove(){if(!track().locked&&points.size()>1){points.remove(selected);save(p.t);}}
 private float limit(float v){return axis.limit(v,track().kind.equals("bone"));}
 private int tx(double t){return gx+(int)Math.round(t*gw/p.s.editableLength());}
 private int vy(float v){return gy+Math.round(Math.clamp((high-v)/(high-low),-2f,3f)*gh);}
 private long tick(double px){return Math.clamp(Math.round((px-gx)*p.s.editableLength()/gw),0L,p.s.editableLength());}
 private float value(double py){return high-(float)((py-gy)/gh)*(high-low);}
 private float plotted(double time){
  long tick=Math.round(time);
  if(changed||track().curves.containsKey(axis)||axis==Axis.YAW)return limit(Scene.sample(points,tick));
  return axis.read(track().at(tick),track().weight);
 }
 private void text(GuiGraphics g,String s,int xx,int yy,int color,int max){
  p.label(g,font.plainSubstrByWidth(s,Math.max(0,max)),xx,yy,color);
 }
 private void button(GuiGraphics g,int xx,int yy,int size,String name,boolean on,Runnable action){
  boolean hover=mx>=xx&&mx<xx+size&&my>=yy&&my<yy+16;
  p.tile(g,xx,yy,size-3,17,on?SOFT:hover?HOVER:FIELD);
  text(g,name,xx+Math.max(2,(size-3-font.width(name))/2),yy+4,on||hover?BLUE:INK,size-5);
  hits.add(new Hit(xx,yy,size,action));
 }
 private void toolbar(GuiGraphics g){
  hits.clear();String[] layouts={"停靠底部","居中","最大化"};
  text(g,(track().locked?"已锁定 · ":"轨道  /  ")+p.title(track())+"    ·    "+CHANNELS[axis.ordinal()],x+5,y+7,INK,w-190);
  for(int i=0;i<3;i++){int j=i;button(g,x+w-174+57*i,y+3,57,layouts[i],false,()->layout(j));}
  for(int i=0;i<STAGE_AXES.length;i++){var channel=STAGE_AXES[i];button(g,x+3+i*(w-6)/STAGE_AXES.length,y+25,(w-6)/STAGE_AXES.length,CHANNELS[channel.ordinal()],axis==channel,()->{axis=channel;reload();});}
  int segment=Math.max(0,Math.min(selected,points.size()-2));
  for(int i=0;i<MODES.length;i++){
   int j=i;String label=MODES[i];int size=(w-6)/MODES.length;
   if(font.width(label)>size-3)label=i==4?"入出":i==12?"Bz":label;
   button(g,x+3+i*(w-6)/MODES.length,y+47,size,label,points.get(segment).mode.equals(Scene.PRESETS.get(i)),()->preset(j));
  }
  int yy=y+69,xx=x+3;
  button(g,xx,yy,32,"加点",false,()->add(p.t,plotted(p.t)));
  button(g,xx+32,yy,32,"删点",false,this::remove);
  button(g,xx+64,yy,44,"还原轴",track().curves.containsKey(axis),()->edit(()->track().curves.remove(axis),p.t));
  button(g,xx+108,yy,38,"样条",track().spline,()->edit(()->track().spline=!track().spline,p.t));
  int speed=SPEED.indexOf(track().pathSpeed);
  button(g,xx+146,yy,58,"速:"+SPEED_NAMES[speed],false,()->edit(()->{track().spline=true;track().pathSpeed=SPEED.get((speed+1)%SPEED.size());},p.t));
  if(track().kind.equals("camera"))button(g,xx+204,yy,w-210,"追踪:"+(track().target.isEmpty()?"关闭":track().target),!track().target.isEmpty(),this::target);
 }
 private void line(GuiGraphics g,int ax,int ay,int bx,int by,int color){
  int n=Math.max(1,Math.max(Math.abs(ax-bx),Math.abs(ay-by)));
  for(int i=0;i<=n;i++){int xx=ax+(bx-ax)*i/n,yy=ay+(by-ay)*i/n;g.fill(xx,yy,xx+1,yy+1,color);}
 }
 private boolean handle(boolean right){return right?selected+1<points.size()&&points.get(selected).mode.equals("bezier"):selected>0&&points.get(selected-1).mode.equals("bezier");}
 private int hx(boolean right){Point a=points.get(selected);return tx(a.t+(points.get(selected+(right?1:-1)).t-a.t)*(right?a.right:a.left));}
 private int hy(boolean right){Point a=points.get(selected);return vy(a.value+(right?a.dyRight:a.dyLeft));}
 private String number(float v){return String.format(Locale.ROOT,"%.2f",v);}
 @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
  sync();mx=mouseX;my=mouseY;toolbar(g);
  p.tile(g,gx,gy,gw,gh,FIELD);
  for(int i=0;i<=4;i++){
   int xx=gx+i*gw/4,yy=gy+i*gh/4;
   g.fill(xx,gy,xx+1,gy+gh,LINE);g.fill(gx,yy,gx+gw,yy+1,LINE);
   text(g,number(value(yy)),x+3,yy-4,MUTE,39);String label=""+Math.round(i*(double)p.s.editableLength()/4d);
   text(g,label,xx-font.width(label)/2,gy+gh+4,MUTE,36);
  }
  StudioFont.clip(g,gx-5,gy-4,gx+gw+5,gy+gh+4);
  int prev=vy(plotted(0));for(int i=1;i<=gw;i++){
   int next=vy(plotted(i*(double)p.s.editableLength()/gw));g.fill(gx+i,Math.min(prev,next),gx+i+1,Math.max(prev,next)+2,BLUE);prev=next;
  }
  g.fill(tx(p.t),gy,tx(p.t)+1,gy+gh,ORANGE);
  Point a=points.get(selected);
  for(int i=0;i<2;i++){boolean right=i==1;if(!handle(right))continue;
   int xx=hx(right),yy=hy(right);line(g,tx(a.t),vy(a.value),xx,yy,ORANGE);g.fill(xx-2,yy-2,xx+3,yy+3,ORANGE);
  }
  for(Point pt:points){int xx=tx(pt.t),yy=vy(pt.value);g.fill(xx-3,yy-3,xx+4,yy+4,pt==a?ORANGE:BLUE);g.fill(xx-1,yy-1,xx+2,yy+2,PAPER);}
  g.disableScissor();
  text(g,"T "+a.t+"  /  "+number(a.value)+"    左键定位 · 右键加点 · 滚轮缩放",x+6,y+h-13,MUTE,w-24);
 }
 @Override public boolean mouseClicked(double px,double py,int button){
  sync();
  if(button==0)for(Hit hit:hits)if(px>=hit.x&&px<hit.x+hit.w-3&&py>=hit.y&&py<hit.y+17){hit.action.run();return true;}
  if(px<gx-5||px>gx+gw+5||py<gy-4||py>gy+gh+5)return false;
  if(button==1){add(tick(px),value(py));return true;}
  if(button!=0)return false;
  if(!track().locked)for(int j=0;j<2;j++){
   boolean right=j==1;
   if(handle(right)&&Math.hypot(px-hx(right),py-hy(right))<=5){drag=right?Drag.RIGHT:Drag.LEFT;return true;}
  }
  for(int i=0;i<points.size();i++){
   Point a=points.get(i);if(Math.hypot(px-tx(a.t),py-vy(a.value))>5)continue;
   selected=i;locate(a.t);dx=px-tx(a.t);dy=py-vy(a.value);
   if(!track().locked)drag=Drag.KEY;return true;
  }
  drag=Drag.TIME;locate(tick(px));return true;
 }
 @Override public boolean mouseDragged(double px,double py,int button,double deltaX,double deltaY){
  if(button!=0)return false;
  Point a=points.get(selected);
  switch(drag){
   case TIME->locate(tick(px));
   case KEY->{
    long min=selected==0?0:points.get(selected-1).t+1,max=selected+1==points.size()?p.s.editableLength():points.get(selected+1).t-1;
    a.t=Math.clamp(tick(px-dx),min,max);a.value=limit(value(py-dy));changed=true;
   }
   case LEFT,RIGHT->{
    boolean right=drag==Drag.RIGHT;Point other=points.get(selected+(right?1:-1));
    float f=Math.clamp((float)((px-gx)*p.s.editableLength()/gw-a.t)/(other.t-a.t),0f,1f);
    if(right){a.right=f;a.dyRight=value(py)-a.value;}else{a.left=f;a.dyLeft=value(py)-a.value;}
    changed=true;
   }
   default->{return false;}
  }
  return true;
 }
 @Override public boolean mouseReleased(double px,double py,int button){
  if(button!=0||drag==Drag.NONE)return false;
  drag=Drag.NONE;if(changed)save(points.get(selected).t);return true;
 }
 @Override public boolean mouseScrolled(double px,double py,double horizontal,double vertical){
  if(px<gx||px>gx+gw||py<gy||py>gy+gh||drag!=Drag.NONE)return false;
  float center=value(py),factor=vertical>0?.8f:1.25f;
  float l=center+(low-center)*factor,r=center+(high-center)*factor;
  if(r-l>.0001f&&Float.isFinite(r-l)){low=l;high=r;}return true;
 }
}
