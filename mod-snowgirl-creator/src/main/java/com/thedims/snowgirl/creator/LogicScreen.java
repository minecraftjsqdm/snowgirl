package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.LogicGraph;
import com.thedims.snowgirl.Playback;
import com.thedims.snowgirl.Scene;
import com.thedims.snowgirl.LogicGraph.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;
import static org.lwjgl.opengl.GL30.*;
import static com.thedims.snowgirl.creator.Studio.*;

final class LogicScreen extends Screen {
 private static final int TOP=46,W=112;
 private int left,canvas,controls,scroll,tracks,category,originalRow,target;
 private double scale=1;
 private EditBox search;
 private Op dragged;
 private boolean preview,running;
 private final Set<String> active=new HashSet<>();
 private static final String[] GROUPS={"全部","事件","数据","控制","对话","物理"};
 private static final int[] COLORS={0xff596979,0xffa26310,0xff126da5,0xff7647ad,0xff147864,0xffa34152};
 private static final Op[][] OPS={{},{Op.TICK,Op.EVENT},{Op.CONSTANT,Op.CONTEXT,Op.GE,Op.NOT},{Op.BRANCH,Op.WAIT},{Op.ANSWER,Op.CONDITIONAL_ANSWER,Op.SCRIPT_ANSWER,Op.END_ANSWER,Op.FORMAL,Op.BUBBLE,Op.SUBTITLE},{Op.PHYSICS_START,Op.PHYSICS_STOP}};
 private List<Op> palette(){
  var list=new ArrayList<Op>();String term=search.getValue().strip().toLowerCase(Locale.ROOT);
  for(int i=1;i<OPS.length;i++)if(category==0||category==i)for(Op op:OPS[i])
   if((name(op)+op.name()).toLowerCase(Locale.ROOT).contains(term))list.add(op);
  return list;
 }
 private int tint(Op op){for(int i=1;i<OPS.length;i++)for(Op item:OPS[i])if(item==op)return COLORS[i];return COLORS[0];}
 private static final String X="_creator_x", Y="_creator_y";
 private final Studio p;
 private EditBox text,script;
 private String selected,notice="";
 private Port pending;
 private int panX,panY,startX,startY,dx,dy;
 private boolean moving,panning;
 private record Pos(int x,int y) {}

 LogicScreen(Studio p){super(Component.literal("逻辑积木"));this.p=p;originalRow=target=p.row;if(p.playing)p.toggle();}
 @Override public boolean isPauseScreen(){return false;}
 @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
 private void play(){
  var errors=graph().validate();if(!errors.isEmpty()){notice=errors.getFirst().code();return;}
  if(!preview){Playback.preview(Scene.JSON.fromJson(Scene.JSON.toJson(p.s),Scene.class));Playback.seek(p.t>=p.s.length?0:p.t);preview=true;}
  Playback.resume();running=true;
 }
 private void stop(){
  if(preview){preview=running=false;active.clear();p.preview();}
  target=originalRow;
 }
 private com.mojang.blaze3d.pipeline.TextureTarget stage;
 @Override public void removed(){stop();if(stage!=null){stage.destroyBuffers();stage=null;}}
 private void stage(GuiGraphics g){
  var main=minecraft.getMainRenderTarget();double ratio=minecraft.getWindow().getGuiScale();
  int w=(int)(left*ratio),h=(int)((controls-TOP)*ratio),bottom=main.height-(int)(controls*ratio);
  if(w<=0||h<=0)return;
  g.flush();
  if(stage==null)stage=new com.mojang.blaze3d.pipeline.TextureTarget(w,h,false,net.minecraft.client.Minecraft.ON_OSX);
  else if(stage.width!=w||stage.height!=h)stage.resize(w,h,net.minecraft.client.Minecraft.ON_OSX);
  try{
   glBindFramebuffer(GL_READ_FRAMEBUFFER,main.frameBufferId);
   glBindFramebuffer(GL_DRAW_FRAMEBUFFER,stage.frameBufferId);
   glBlitFramebuffer(0,0,main.width,main.height,0,0,w,h,GL_COLOR_BUFFER_BIT,GL_LINEAR);
   glBindFramebuffer(GL_READ_FRAMEBUFFER,stage.frameBufferId);
   glBindFramebuffer(GL_DRAW_FRAMEBUFFER,main.frameBufferId);
   glBlitFramebuffer(0,0,w,h,0,bottom,w,bottom+h,GL_COLOR_BUFFER_BIT,GL_NEAREST);
  }finally{main.bindWrite(true);}
 }
 @Override public void tick(){
  if(!running)return;
  if(!Playback.active()||Playback.time()>=p.s.length){stop();return;}
  active.clear();for(var effect:graph().runFrom(Playback.time(),1,Map.of()).effects())active.add(effect.node());
 }
 private void store(){stop();var errors=graph().validate();if(!errors.isEmpty()){notice=errors.getFirst().code();return;}p.run(()->p.requestSave(false));notice=p.message;}
 private LogicGraph graph(){return p.s.logic;}
 @Override public void onClose(){minecraft.setScreen(p);}
 private void button(int x,int y,int w,String label,Runnable action){
  addRenderableWidget(Button.builder(Component.literal(label),b->action.run()).bounds(x,y,w,18).build(StudioFont::button));
 }
 private EditBox field(int x,int w,String hint,EditBox old){
  var box=addRenderableWidget(new EditBox(font,x,4,w,18,Component.literal(hint)));
  box.setMaxLength(2048);box.setHint(Component.literal(hint));
  if(old!=null)box.setValue(old.getValue());
  return box;
 }
 @Override protected void init(){
  font=StudioFont.current(minecraft);
  left=width*3/10;canvas=width/2;controls=TOP+Math.min(left*9/16,(height-TOP)/2);
  button(3,3,68,"返回编辑器",this::onClose);button(73,3,35,"保存",this::store);
  button(110,3,35,"撤销",()->history(true));button(147,3,35,"重做",()->history(false));
  button(184,3,35,"复制",this::duplicate);button(221,3,35,"删除",this::delete);
  int half=(width-48)/2;
  text=field(3,half,"文字 / 常量值",text);script=field(5+half,half,"事件 ID / 角色序号",script);
  text.setY(24);script.setY(24);button(width-40,24,37,"应用",this::apply);
  int w=left/3;
  button(1,controls,w-1,"播放",this::play);button(w+1,controls,w-1,"暂停",()->{if(preview){Playback.pause();running=false;}});
  button(2*w+1,controls,w-1,"停止",this::stop);
  search=field(left+3,canvas-left-6,"搜索积木",search);search.setY(TOP+2);search.setResponder(s->scroll=0);
  button(left+3,TOP+22,canvas-left-6,"分类",()->{category=(category+1)%GROUPS.length;scroll=0;});
 }
 private static String name(Op op){return switch(op){
  case PHYSICS_START->"物理接管";case PHYSICS_STOP->"交还时间轴";
  case ANSWER->"普通回答";case CONDITIONAL_ANSWER->"条件回答";
  case SCRIPT_ANSWER->"脚本回答";case END_ANSWER->"结束回答";
  case FORMAL->"正式对话";case BUBBLE->"头顶气泡";case SUBTITLE->"字幕";case WAIT->"等待继续";
  case CONTEXT->"布尔上下文";case GE->"刻数≥";case NOT->"取反";case BRANCH->"条件分支";
  case TICK->"当前刻";case EVENT->"事件";case CONSTANT->"常量";case EMIT->"输出";default->op.name();
 };}
 private void history(boolean back){
  stop();moving=panning=false;selected=null;pending=null;p.run(back?p.undo:p.redo);notice=p.message;
 }
 private boolean save(List<Node> nodes,List<Link> links){
  var next=new LogicGraph(nodes,links);
  var errors=next.validate();
  if(!errors.isEmpty()){
   var e=errors.getFirst();notice=switch(e.code()){
    case "UNBOUND_INPUT"->"请先改连必需输入："+e.location();
    case "CONTROL_CYCLE"->"流程不能成环";default->e.code()+" "+e.location();
   };return false;
  }
  if(preview)stop();p.run(()->p.s.logic=next);pending=null;
  notice=graph()==next?"":p.message;return graph()==next;
 }
 // Store editor coordinates alongside labels so scene snapshots also restore layout.
 private Node place(Node n,int x,int y){
  var labels=new HashMap<>(n.labels());labels.put(X,""+x);labels.put(Y,""+y);return n.localized(labels);
 }
 private Pos position(Node n){
  try{return new Pos(Integer.parseInt(n.labels().get(X)),Integer.parseInt(n.labels().get(Y)));}
  catch(NumberFormatException ignored){int i=graph().nodes().indexOf(n);return new Pos(12+i%2*148,10+i/2*90);}
 }
 private static int size(Node n){return 21+n.ports().size()*13;}
 private void duplicate(){
  Node n=selection();if(n==null){notice="请先选中节点";return;}
  Pos pos=position(n);String id=UUID.randomUUID().toString();
  Node copy=place(new Node(id,n.op(),n.type(),n.literal(),n.key(),n.tick(),n.labels()),pos.x+20,pos.y+24);
  var nodes=new ArrayList<>(graph().nodes());nodes.add(copy);var links=new ArrayList<>(graph().links());
  for(Link l:graph().links())if(l.to().owner().equals(n.id()))links.add(new Link(l.from(),copy.port(l.to().name())));
  if(save(nodes,links))selected=id;
 }
 private void add(Op op,double dropX,double dropY){
  String value=text.getValue(),ref=script.getValue().trim();
  boolean physics=op==Op.PHYSICS_START||op==Op.PHYSICS_STOP;
  if(physics){
   if(target<0||target>=p.s.tracks.size()){notice="请先选择物理轨道";return;}
   var target=p.s.tracks.get(this.target);
   if(target.physics==null){notice="请先在对象的物理交接中配置运行期参数";return;}
   if(target.name.isBlank()||p.s.tracks.stream().filter(t->target.name.equals(t.name)).count()!=1){notice="请给轨道设置唯一名称";return;}
   value=target.name;
  }
  if((op==Op.CONSTANT||op==Op.CONTEXT||op.kind==Kind.ACTION&&op!=Op.WAIT)&&value.isBlank()){ 
   notice=op==Op.CONTEXT?"左框填写布尔上下文键":"请先输入文字";return;
  }
  if((op==Op.SCRIPT_ANSWER||op==Op.EVENT)&&ref.isEmpty()){notice="右框填写对应的事件 ID";return;}
  int actor=0;
  if(op==Op.BUBBLE&&!ref.isEmpty())try{
   actor=Integer.parseInt(ref);if(actor<0)throw new NumberFormatException();
  }catch(NumberFormatException e){notice="右框填写角色序号，从 0 开始";return;}
  var nodes=new ArrayList<>(graph().nodes());var links=new ArrayList<>(graph().links());
  int y=10;
  for(Node n:nodes)y=Math.max(y,position(n).y+size(n)+12);
  String id=UUID.randomUUID().toString();
  Node main;
  if(op==Op.TICK)main=place(Node.at(id,p.t),12,y);
  else if(op==Op.CONSTANT)main=place(Node.constant(id,Value.text(value)),12,y);
  else if(op==Op.EVENT)main=place(new Node(id,op,null,null,ref,-1,Map.of()),12,y);
  else if(op==Op.CONTEXT)main=place(Node.context(id,value.trim(),Type.BOOLEAN),12,y);
  else {
   main=place(new Node(id,op),164,y+12);
   if(op==Op.GE){
    Node clock=place(Node.at(id+".tick",p.t),12,y);
    Node limit=place(Node.constant(id+".limit",Value.number(p.t)),12,y+56);
    nodes.add(clock);nodes.add(limit);
    links.add(clock.to("tick",main,"a"));links.add(limit.to("value",main,"b"));
   }else if(op!=Op.NOT){
    if(pending!=null&&!pending.input()&&pending.type()==Type.FLOW)links.add(new Link(pending,main.port("in")));
    else {
     Node event=place(Node.at(id+".tick",p.t),12,y);nodes.add(event);links.add(event.to("next",main,"in"));
    }
    if(op!=Op.BRANCH&&op!=Op.WAIT){
     Node msg=place(Node.constant(id+".text",physics?Value.object(value):Value.text(value)),12,y+56);
     nodes.add(msg);links.add(msg.to("value",main,physics?"track":"text"));
    }
   }
   if(op==Op.CONDITIONAL_ANSWER||op==Op.BRANCH||op==Op.NOT||op==Op.SCRIPT_ANSWER||op==Op.BUBBLE){
    String port=switch(op){case NOT->"a";case SCRIPT_ANSWER->"scriptId";case BUBBLE->"actor";default->"condition";};
    if(pending!=null&&!pending.input()&&pending.type()==main.port(port).type())links.add(new Link(pending,main.port(port)));
    else {
     Value argValue=op==Op.SCRIPT_ANSWER?Value.object(ref):op==Op.BUBBLE?Value.number(actor):Value.bool(true);
     Node arg=place(Node.constant(id+".arg",argValue),12,y+104);
     nodes.add(arg);links.add(arg.to("value",main,port));
    }
   }
  }
  nodes.add(main);
  if(dropX>=canvas){
   Pos origin=position(main);int sx=(int)((dropX-canvas)/scale)-panX-origin.x-W/2,sy=(int)((dropY-TOP)/scale)-panY-origin.y-8;
   for(int i=graph().nodes().size();i<nodes.size();i++){
    Node n=nodes.get(i);Pos q=position(n);nodes.set(i,place(n,q.x+sx,q.y+sy));
   }
  }
  if(save(nodes,links)){selected=id;if(dropX<canvas){panX=Math.min(0,(int)((width-canvas)/scale)-position(main).x-W-6);panY=10-y;}}
 }
 private void replace(Node old,Node next){
  var nodes=new ArrayList<>(graph().nodes());nodes.set(nodes.indexOf(old),next);save(nodes,graph().links());
 }
 private Node selection(){return graph().nodes().stream().filter(n->n.id().equals(selected)).findFirst().orElse(null);}
 private void apply(){
  Node n=selection();String s=text.getValue();
  if(n==null){notice="选中常量或事件后应用";return;}
  try{
   if(n.op()==Op.TICK)replace(n,Node.at(n.id(),Long.parseLong(s.trim())).localized(n.labels()));
   else if(n.op()==Op.EVENT)replace(n,new Node(n.id(),Op.EVENT,null,null,script.getValue().trim(),-1,n.labels()));
   else if(n.op()==Op.CONTEXT)replace(n,Node.context(n.id(),s.trim(),n.type()).localized(n.labels()));
   else if(n.op()==Op.CONSTANT){
    Value v=switch(n.type()){
     case STRING->Value.text(s);case OBJECT->Value.object(script.getValue().trim());
     case NUMBER->Value.number(Double.parseDouble(s));
     case BOOLEAN->{if(!s.equalsIgnoreCase("true")&&!s.equalsIgnoreCase("false"))throw new IllegalArgumentException();yield Value.bool(Boolean.parseBoolean(s));}
     default->throw new IllegalArgumentException();
    };
    replace(n,Node.constant(n.id(),v).localized(n.labels()));
   }else notice="请选中动作左侧相连的常量修改";
  }catch(IllegalArgumentException ex){notice="检查刻数、常量值或脚本 ID（布尔值 true/false）";}
 }
 private void delete(){
  if(selected==null){notice="请先选中节点";return;}
  var nodes=graph().nodes().stream().filter(n->!n.id().equals(selected)).toList();
  var links=graph().links().stream().filter(l->!l.from().owner().equals(selected)&&!l.to().owner().equals(selected)).toList();
  if(save(nodes,links))selected=null;
 }
 private void connect(Port port){
  if(pending==null||pending.input()==port.input()){pending=port.equals(pending)?null:port;return;}
  if(port.type()!=pending.type()){notice="端口类型不同";return;}
  Link link=port.input()?new Link(pending,port):new Link(port,pending);
  var links=new ArrayList<>(graph().links());
  if(!links.remove(link)){
   if(port.type()!=Type.FLOW)links.removeIf(l->l.to().equals(link.to()));
   links.add(link);
  }
  pending=null;save(graph().nodes(),links);
 }
 private Pos screen(Node n){
  Pos pos=position(n);boolean drag=moving&&n.id().equals(selected);
  return new Pos(pos.x+panX+(drag?dx:0),pos.y+panY+(drag?dy:0));
 }
 private Pos socket(Node n,Port port){
  Pos pos=screen(n);return new Pos(pos.x+(port.input()?4:W-5),pos.y+24+13*n.ports().indexOf(port));
 }
 private List<Node> order(){
  var list=new ArrayList<>(graph().nodes());Node n=selection();if(n!=null){list.remove(n);list.add(n);}return list;
 }
 @Override public boolean mouseClicked(double x,double y,int b){
  if(y<TOP||y>=height-15)return super.mouseClicked(x,y,b);
  setFocused(null);notice="";
  if(b!=0){pending=null;return true;}
  if(x<left){
   if(y<controls+33)return super.mouseClicked(x,y,b);
   int i=tracks+(int)(y-controls-33)/15;if(i<p.s.tracks.size())target=i;return true;
  }
  if(x<canvas){
   if(y<TOP+55)return super.mouseClicked(x,y,b);
   var ops=palette();int i=scroll+(int)(y-TOP-55)/18;if(i<ops.size())dragged=ops.get(i);return true;
  }
  x=(x-canvas)/scale;y=(y-TOP)/scale;
  startX=(int)x;startY=(int)y;dx=dy=0;
  for(Node n:order().reversed()){
   Pos pos=screen(n);
   if(x<pos.x||x>=pos.x+W||y<pos.y||y>=pos.y+size(n))continue;
   for(Port port:n.ports()){
    Pos q=socket(n,port);
    if(Math.abs(y-q.y)<=6&&Math.abs(x-q.x)<W-4){connect(port);return true;}
   }
   pending=null;selected=n.id();moving=true;
   if(n.op()==Op.TICK)text.setValue(""+n.tick());
   if(n.op()==Op.EVENT)script.setValue(n.key());
   if(n.op()==Op.CONTEXT)text.setValue(n.key());
   if(n.op()==Op.CONSTANT)(n.type()==Type.OBJECT?script:text).setValue(n.literal().raw().toString());
   return true;
  }
  selected=null;pending=null;panning=true;return true;
 }
 @Override public boolean mouseDragged(double x,double y,int b,double mx,double my){
  if(b!=0||!moving&&!panning)return super.mouseDragged(x,y,b,mx,my);
  x=(x-canvas)/scale;y=(y-TOP)/scale;
  dx=(int)x-startX;dy=(int)y-startY;
  if(panning){panX+=dx;panY+=dy;startX=(int)x;startY=(int)y;}
  return true;
 }
 @Override public boolean mouseReleased(double x,double y,int b){
  if(b==0&&dragged!=null){Op op=dragged;dragged=null;if(x>=left&&y>=TOP&&y<height-15)add(op,x,y);return true;}
  if(b!=0||!moving&&!panning)return super.mouseReleased(x,y,b);
  Node n=selection();
  if(moving&&n!=null&&(dx!=0||dy!=0)){
   Pos pos=position(n);var links=new ArrayList<>(graph().links());
   snap:for(Port in:n.ports())if(in.input()&&in.type()==Type.FLOW&&links.stream().noneMatch(l->l.to().equals(in))){
    Pos a=socket(n,in);
    for(Node other:graph().nodes())if(other!=n)for(Port out:other.ports()){
     if(out.input()||out.type()!=Type.FLOW||links.stream().anyMatch(l->l.from().equals(out)))continue;
     Pos q=socket(other,out);
     if(Math.abs(a.x-q.x-15)<=10&&Math.abs(a.y-q.y)<=8){dx+=q.x+15-a.x;dy+=q.y-a.y;links.add(new Link(out,in));break snap;}
    }
   }
   var nodes=new ArrayList<>(graph().nodes());nodes.set(nodes.indexOf(n),place(n,pos.x+dx,pos.y+dy));save(nodes,links);
  }
  moving=panning=false;return true;
 }
 @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
  if(y<TOP||moving||panning)return false;
  int step=(int)Math.signum(vertical);
  if(x<left)tracks=Math.clamp(tracks-step,0,Math.max(0,p.s.tracks.size()-Math.max(1,(height-controls-48)/15)));
  else if(x<canvas)scroll=Math.clamp(scroll-step,0,Math.max(0,palette().size()-Math.max(1,(height-TOP-70)/18)));
  else {
   double next=Math.clamp(scale+step*.1,.4,2);
   panX+=(int)Math.round((x-canvas)*(1/next-1/scale));panY+=(int)Math.round((y-TOP)*(1/next-1/scale));scale=next;
  }
  return true;
 }
 @Override public boolean keyPressed(int key,int scan,int mods){
  if(hasControlDown()&&key==83){store();return true;}
  if(!(getFocused() instanceof EditBox)){
   if(key==261){delete();return true;}
   if(hasControlDown()&&(key==90||key==89)){history(key==90&&!hasShiftDown());return true;}
  }
  return super.keyPressed(key,scan,mods);
 }
 private int color(Type type){return type==Type.FLOW?BLUE:INK;}
 private void wire(GuiGraphics g,Pos a,Pos b,int c){
  int mid=(a.x+b.x)/2;
  g.hLine(a.x,mid,a.y,c);g.vLine(mid,Math.min(a.y,b.y)-1,Math.max(a.y,b.y)+1,c);g.hLine(mid,b.x,b.y,c);
 }
 private String title(Node n){return switch(n.op()){
  case TICK->n.tick()<0?"每刻事件":"第 "+n.tick()+" 刻";
  case CONSTANT->"常量 "+n.literal().raw();case EMIT->n.type()==Type.STRING?"显示字幕":"输出 "+n.type();
  case EVENT->"事件 "+n.key();case CONTEXT->n.key();default->name(n.op());
 };}
 @Override public void render(GuiGraphics g,int mx,int my,float partial){
  stage(g);
  g.fill(0,0,width,TOP,PAPER);g.fill(0,controls,left,height,PAPER);g.fill(left,TOP,canvas,height,SOFT);g.fill(canvas,TOP,width,height,FIELD);
  super.render(g,mx,my,partial);
  g.drawString(font,"场景对象",4,controls+21,INK,false);
  for(int i=tracks,y=controls+33;i<p.s.tracks.size()&&y+14<=height-15;i++,y+=15){
   var track=p.s.tracks.get(i);if(i==target)g.fill(1,y,left-1,y+14,HOVER);
   g.drawString(font,font.plainSubstrByWidth(track.name.isBlank()?track.id:track.name,left-8),4,y+3,INK,false);
  }
  g.drawString(font,GROUPS[category],left+4,TOP+43,COLORS[category],false);
  var items=palette();
  for(int i=scroll,y=TOP+55;i<items.size()&&y+16<=height-15;i++,y+=18){
   Op op=items.get(i);g.fill(left+3,y,canvas-3,y+16,tint(op));
   g.drawString(font,font.plainSubstrByWidth(name(op),canvas-left-10),left+5,y+4,0xffffffff,false);
  }
  int cursorX=mx,cursorY=my;
  g.enableScissor(canvas,TOP,width,height-15);g.pose().pushPose();g.pose().translate(canvas,TOP,0);g.pose().scale((float)scale,(float)scale,1);
  mx=(int)((mx-canvas)/scale);my=(int)((my-TOP)/scale);
  var list=order();var points=new HashMap<Port,Pos>();
  for(Node n:list)for(Port port:n.ports())points.put(port,socket(n,port));
  for(Link l:graph().links())wire(g,points.get(l.from()),points.get(l.to()),color(l.from().type()));
  if(pending!=null&&points.containsKey(pending))wire(g,points.get(pending),new Pos(mx,my),BLUE);
  for(Node n:list){
   Pos pos=screen(n);int x=pos.x,y=pos.y;
   g.fill(x,y,x+W,y+size(n),PAPER);g.fill(x,y,x+W,y+16,SOFT);
   g.fill(x,y,x+3,y+16,tint(n.op()));
   g.renderOutline(x,y,W,size(n),active.contains(n.id())?0xff19bd64:n.id().equals(selected)?BLUE:LINE);
   g.drawString(font,font.plainSubstrByWidth(title(n),W-10),x+5,y+4,INK,false);
   for(Port port:n.ports()){
    Pos q=points.get(port);int c=color(port.type());
    String label=port.name()+" : "+port.type();
    if(port.equals(pending)||mx>=x&&mx<x+W&&Math.abs(my-q.y)<=6)g.fill(x+1,q.y-6,x+W-1,q.y+6,HOVER);
    g.fill(q.x-2,q.y-2,q.x+3,q.y+3,c);
    g.drawString(font,label,port.input()?x+10:x+W-10-font.width(label),q.y-4,c,false);
   }
  }
  g.pose().popPose();g.disableScissor();
  if(dragged!=null)g.drawString(font,name(dragged),cursorX+3,cursorY+3,tint(dragged),false);
  g.fill(0,height-15,width,height,PAPER);
  String hint=!notice.isEmpty()?notice:pending!=null?"点同类端口连线，或新增积木接在输出后；重复连流程线断开":"第 "+(preview?Playback.time():p.t)+" 刻 | "+Math.round(100*scale)+"% 滚轮缩放，拖空白平移，点端口连线";
  g.drawString(font,font.plainSubstrByWidth(hint,width-8),4,height-12,INK,false);
 }
}
