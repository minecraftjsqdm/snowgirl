package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.LogicGraph.*;
import com.thedims.snowgirl.creator.GraphLesson.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.function.IntConsumer;
import static com.thedims.snowgirl.creator.Studio.*;

final class GraphLab extends Screen {
 private final GraphLesson lesson;
 private final boolean demo;
 private final IntConsumer progress;
 private final Runnable exit,replay,practice;
 private int step,age,index;
 private Port pending;
 private boolean reference;
 private String warning="",result="";
 private Run run;
 private Pulse pulse;
 private Button primary,guide;
 private final List<Button> choices=new ArrayList<>();
 private final Map<Port,Point> points=new LinkedHashMap<>();
 private record Point(int x,int y) {}
 private int cardWidth,pitch,left,top;

 GraphLab(int route,int level,boolean demo,int step,IntConsumer progress,Runnable exit,Runnable replay,Runnable practice){
  super(Component.literal("雪羽学院 · 积木实训"));this.practice=practice;
  lesson=new GraphLesson(route,level);this.demo=demo;this.progress=progress;this.exit=exit;this.replay=replay;
  this.step=demo?0:Math.clamp(step,0,lesson.count());
  for(int i=0;i<Math.min(this.step,lesson.wires.size());i++)lesson.connected.add(lesson.wires.get(i).link());
 }
 static int count(int route,int level){return new GraphLesson(route,level).count();}
 private boolean done(){return step==lesson.count();}
 private Wire target(){return step<lesson.wires.size()?lesson.wires.get(step):null;}
 private Trial trial(){return lesson.trials.get(Math.min(step-lesson.wires.size(),lesson.trials.size()-1));}
 private boolean asking(){return run!=null&&index==run.path().size();}
 @Override public void onClose(){exit.run();}
 @Override public boolean keyPressed(int key,int scan,int mods){
  if(key==290){onClose();return true;}
  return super.keyPressed(key,scan,mods);
 }
 private Button button(int x,int y,int w,String text,Runnable action){
  return addRenderableWidget(Button.builder(Component.literal(text),b->action.run()).bounds(x,y,w,18).build(StudioFont::button));
 }
 @Override protected void init(){
  font=StudioFont.current(minecraft);
  pitch=Math.min(166,(width-8)/lesson.columns);
  cardWidth=pitch-Math.min(32,pitch/5);left=(width-(lesson.columns-1)*pitch-cardWidth)/2;
  top=53+Math.max(0,(height-253)/2);
  points.clear();
  for(Card c:lesson.cards){
   int x=left+c.column()*pitch;
   for(int i=0;i<c.inputs().size();i++)points.put(c.inputs().get(i),new Point(x+3,top+c.y()+20+12*i));
   for(int i=0;i<c.outputs().size();i++)points.put(c.outputs().get(i),new Point(x+cardWidth-4,top+c.y()+20+12*i));
  }
  guide=button(width-152,4,58,"参考图",()->{reference=!reference;pending=null;warning="";refresh();});
  button(width-90,4,42,"重看",replay);
  button(width-44,4,40,"返回",this::onClose);
  primary=button(width-83,height-23,78,"运行",()->{
   if(demo){if(done())practice.run();}
   else if(run==null&&target()==null)start(null);
  });
  choices.clear();
  for(int i=0;i<4;i++){
   int slot=i;
   choices.add(button(5+i*86,height-23,82,"",()->choose(run.options().get(slot))));
  }
  refresh();
 }
 private void refresh(){
  guide.setMessage(Component.literal(reference?"收起图":"参考图"));
  guide.active=!demo&&run==null;
  primary.setMessage(Component.literal(demo?(done()?"亲手做":"演示中"):done()?"再运行":run!=null?"运行中":"运行"));
  primary.active=!reference&&run==null&&(demo?done():target()==null);
  for(int i=0;i<choices.size();i++){
   Button b=choices.get(i);
   b.visible=asking()&&i<run.options().size();b.active=b.visible&&!demo;
   if(b.visible)b.setMessage(Component.literal(run.options().get(i).value().raw().toString()));
  }
 }
 private void advance(){
  age=0;pending=null;warning="";
  if(!done()){
   step++;
   if(!demo)progress.accept(step);
  }
  refresh();
 }
 private void connect(Port port){
  Link goal=target().link();warning="";
  if(port.equals(pending)){pending=null;return;}
  if(!port.equals(goal.from())&&!port.equals(goal.to())){
   if(lesson.presets.containsKey(port))warning="这里已预填数据，请选黄色框中的目标端口。";
   else if(pending!=null&&pending.input()==port.input())warning="方向相同。请把右侧输出接到左侧输入。";
   else if(port.type()!=goal.from().type())warning="类型不同：这里是"+type(port.type())+"，本步需要"+type(goal.from().type())+"。";
   else warning="端口类型正确，但本步目标是 "+goal.from()+" → "+goal.to()+"。";
   return;
  }
  if(pending==null){pending=port;return;}
  Link link=port.input()?new Link(pending,port):new Link(port,pending);
  if(!link.equals(goal))return;
  lesson.connected.add(link);advance();
 }
 @Override public boolean mouseClicked(double x,double y,int button){
  if(demo||reference||target()==null||y<top||y>=height-44)return super.mouseClicked(x,y,button);
  setFocused(null);
  if(button==0)for(var entry:points.entrySet()){
   Point q=entry.getValue();Port p=entry.getKey();
   double dx=p.input()?x-q.x:q.x-x;
   if(Math.abs(y-q.y)<=6&&dx>=-7&&dx<cardWidth/2-3){connect(p);return true;}
  }
  pending=null;warning=button==0?"点端口旁的方块或名称，依次选择虚线两端。":"";return true;
 }
 private void start(Effect selected){
  run=lesson.execute(trial(),selected);index=age=0;warning="";pulse=null;
  if(selected==null)result="";
  if(run.error()!=null){warning=run.error();run=null;}
  else pulse=run.path().getFirst();
  refresh();
 }
 private void choose(Effect effect){
  if(!effect.node().equals(trial().choose())){
   var goal=run.options().stream().filter(e->e.node().equals(trial().choose())).findFirst().orElseThrow();
   warning="选中了「"+effect.value().raw()+"」。本次请选择「"+goal.value().raw()+"」。";return;
  }
  start(effect);
 }
 @Override public void tick(){
  super.tick();age++;
  if(run!=null){
   if(asking()){
    if(demo&&age>=35)run.options().stream().filter(e->e.node().equals(trial().choose())).findFirst().ifPresent(this::choose);
    return;
   }
   if(age<(pulse.link()==null?19:11))return;
   age=0;
   if(pulse.link()==null&&run.options().stream().noneMatch(e->e.node().equals(pulse.node())))
    result=trial().after()==null&&pulse.node().equals(trial().choose())?result+" · "+pulse.label():pulse.label();
   if(++index<run.path().size())pulse=run.path().get(index);
   else if(!run.options().isEmpty())refresh();
   else {
    if(pulse.link()!=null)result=pulse.label();
    run=null;advance();
   }
  }else if(demo&&!done()&&warning.isEmpty()){
   if(target()!=null){
    if(age==16)connect(target().link().from());
    if(age>=36)connect(target().link().to());
   }else if(age>=29)start(null);
  }
 }
 private int accent(){return PAPER==0xffffffff?0xff975000:0xffffcf64;}
 private int error(){return PAPER==0xffffffff?0xffb22338:0xffff8990;}
 private int color(Port port){return port.type()==Type.FLOW?BLUE:PAPER==0xffffffff?0xff006c63:0xff65e0cb;}
 private void segment(GuiGraphics g,int x,int y,int x2,int y2,int color,boolean dash){
  if(!dash){g.fill(Math.min(x,x2),Math.min(y,y2),Math.max(x,x2)+2,Math.max(y,y2)+2,color);return;}
  int dx=Integer.signum(x2-x),dy=Integer.signum(y2-y);
  for(int i=0;i<=Math.abs(x-x2)+Math.abs(y-y2);i++)if((i+age/3)%7<4)
   g.fill(x+i*dx,y+i*dy,x+i*dx+2,y+i*dy+2,color);
 }
 private void wire(GuiGraphics g,Link link,int color,boolean dashed){
  Point a=points.get(link.from()),b=points.get(link.to());
  if(b.x-a.x<pitch){
   int mid=(a.x+b.x)/2+(link.from().type()==Type.FLOW?-3:3);
   segment(g,a.x,a.y,mid,a.y,color,dashed);segment(g,mid,a.y,mid,b.y,color,dashed);
   segment(g,mid,b.y,b.x,b.y,color,dashed);
  }else{
   int x=a.x+9,x2=b.x-9,y=link.from().type()==Type.FLOW?top-4:top+153;
   segment(g,a.x,a.y,x,a.y,color,dashed);segment(g,x,a.y,x,y,color,dashed);
   segment(g,x,y,x2,y,color,dashed);segment(g,x2,y,x2,b.y,color,dashed);segment(g,x2,b.y,b.x,b.y,color,dashed);
  }
 }
 private void card(GuiGraphics g,Card card,int mx,int my,Link focus){
  int x=left+card.column()*pitch,y=top+card.y(),h=16+12*Math.max(card.inputs().size(),card.outputs().size());
  String name=card.node().id();
  boolean hot=focus!=null&&(name.equals(focus.from().owner())||name.equals(focus.to().owner()))
    ||!reference&&pulse!=null&&name.equals(pulse.node());
  g.fill(x,y,x+cardWidth,y+h,PAPER);g.fill(x,y,x+cardWidth,y+14,hot?HOVER:SOFT);
  g.renderOutline(x,y,cardWidth,h,hot?accent():LINE);
  g.drawString(font,name,x+5,y+3,hot?accent():INK,false);
  for(Port port:card.node().ports()){
   Point q=points.get(port);boolean in=port.input(),preset=lesson.presets.containsKey(port);
   boolean selected=port.equals(pending),target=focus!=null&&(port.equals(focus.from())||port.equals(focus.to()));
   int c=target?accent():preset?MUTE:color(port);
   int l=in?x+1:x+cardWidth/2,r=in?x+cardWidth/2:x+cardWidth-1;
   if(target||mx>=l&&mx<r&&Math.abs(my-q.y)<=6)g.fill(l,q.y-6,r,q.y+6,HOVER);
   if(target)g.renderOutline(q.x-5,q.y-5,11,11,c);
   g.fill(q.x-2,q.y-2,q.x+3,q.y+3,selected?INK:c);
   String label=preset?lesson.presets.get(port):port.name();
   if(label.equals("condition")&&cardWidth<90)label="条件";
   g.drawString(font,label,in?x+11:x+cardWidth-11-font.width(label),q.y-4,c,false);
  }
 }
 private void line(GuiGraphics g,String text,int y,int color,int max){
  g.drawString(font,font.plainSubstrByWidth(text,max),8,y,color,false);
 }
 @Override public void render(GuiGraphics g,int mx,int my,float partial){
  g.fill(0,0,width,height,FIELD);
  g.fill(0,0,width,47,PAPER);g.fill(0,height-43,width,height,PAPER);
  String mode=reference?"参考图":demo?"演示":"实操";
  line(g,mode+"  /  "+lesson.title+"    "+Math.min(step+1,lesson.count())+" / "+lesson.count(),9,BLUE,width-164);
  Wire target=target();
  Link focus=reference?null:target!=null?target.link():pulse==null?null:pulse.link();
  String prompt=reference?"完整接线图 · 蓝色为执行，青色为数据。收起后继续练习。":
    target!=null?target.hint():done()&&run==null?(demo?"演示结束，点「亲手做」开始实操。":"已通关。可再次运行观察输出，或返回学院。"):
    trial().prompt();
  line(g,prompt,25,INK,width-16);line(g,lesson.boundary,37,MUTE,width-16);
  for(Wire w:lesson.wires)if((reference||lesson.connected.contains(w.link()))&&!w.link().equals(focus))wire(g,w.link(),color(w.link().from()),false);
  boolean fault=pulse!=null&&pulse.fault();
  if(focus!=null)wire(g,focus,fault?error():accent(),target!=null||fault);
  for(Card card:lesson.cards)card(g,card,mx,my,focus);
  String status=reference?"参考模式只读，已连接 "+lesson.connected.size()+" / "+lesson.wires.size()+" 条线":
    target!=null?type(focus.from().type())+"线  "+focus.from()+" → "+focus.to()+
      (pending==null?"   点虚线两端":"   已选 "+pending):
    asking()?result+"    等待选择":run!=null?pulse.label():result.isEmpty()?"接线完成，点运行检查实际输出。":"结果："+result;
  line(g,warning.isEmpty()?status:warning,height-37,warning.isEmpty()?INK:error(),width-16);
  if(!asking())line(g,target!=null?"右侧输出 · 左侧输入 · 再点一次取消选择":"练习图独立运行，不改工程或世界。",height-17,MUTE,width-100);
  super.render(g,mx,my,partial);
 }
 @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
 private static String type(Type type){return switch(type){
  case FLOW->"执行";case STRING->"文字";case NUMBER->"数字";case BOOLEAN->"布尔";case OBJECT->"对象 ID";
 };}
}
