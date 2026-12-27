package com.thedims.snowgirl.creator;

import com.mojang.blaze3d.platform.NativeImage;
import com.thedims.snowgirl.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static com.thedims.snowgirl.creator.AgentClient.*;
import static com.thedims.snowgirl.creator.Studio.*;

public final class AgentScreen extends Screen {
 private final Studio p;
 private int row;
 private boolean attached;
 private final Path file;
 private boolean embedded;
 private int panelX,panelY,panelWidth,panelBottom;
 private <T extends AbstractWidget> T register(T widget){if(embedded)p.addAgentWidget(widget);else addRenderableWidget(widget);return widget;}
 private void refreshUi(){if(embedded){if(attached&&p.aiOpen)refreshSidebar();}else refresh();}
 boolean inSidebar(double x,double y){return embedded&&x/p.ui>=panelX&&x/p.ui<panelX+panelWidth&&y/p.ui>=panelY&&y/p.ui<panelBottom;}
 private Profiles profiles=new Profiles(List.of(),-1);
 private final List<Turn> history=new ArrayList<>();
 private static final String[] MODES={"Ask 问答","Plan 规划","Agent 编辑"};
 private int mode,type,left,w,top,bottom,scroll;
 private long lo,hi;
 private String status="仅发送选区数据和对话，默认不附图",question="",from,to,snapshot,report="";
 private boolean settings,busy,playing,confirm,broken;
 private EditBox url,model,key;
 private Scene draft;
 private Future<?> job;
 private Runnable capture;
 private List<FormattedCharSequence> lines=List.of();
 public AgentScreen(Studio p){
  super(Component.literal("雪羽 · 动画助手"));this.p=p;row=p.row;file=p.root().resolve("config/snowgirl-agent.json");
  from=""+p.t;to=""+Math.min(p.t+100,p.s.length);
  try{profiles=Profiles.read(file);}catch(Exception e){broken=true;status="配置损坏，已阻止覆盖，请检查 config/snowgirl-agent.json";}
  settings=current()==null;
  if(settings&&!broken)status="配置并保存模型后即可开始对话";
 }
 private Model current(){return profiles.selected()<0?null:profiles.models().get(profiles.selected());}
 void attach(Studio p){embedded=true;attached=true;row=p.row;}
 void detach(){attached=false;}
 void clearSecret(){if(key!=null)key.setValue("");}
 boolean focused(){return embedded?p.agentWidgets.contains(p.getFocused())&&p.getFocused() instanceof EditBox:getFocused()!=null;}
 boolean previewing(){return playing;}
 void initSidebar(Studio host,int x,int y,int panelWidth,int bottom){
  embedded=true;this.panelX=x;panelY=y;this.panelWidth=panelWidth;panelBottom=bottom;row=p.row;
  font=p.fontForPanel();left=x+6;w=Math.max(1,panelWidth-12);top=y+7;this.bottom=bottom-7;
  host.clearAgentWidgets();host.setFocused(null);
  int actions=this.bottom-46,n=(w+5)/3;
  if(settings){configSidebar(actions);return;}
  if(confirm){
   button(left,actions,w/2-3,"取消",false,()->{confirm=false;refreshSidebar();});
   button(left+w/2+3,actions,w/2-3,"仅本次授权并发送",true,()->{confirm=false;capture=()->send(true);});
   wrapSidebar();return;
  }
  if(draft!=null){
   if(playing)button(left+w-104,actions,104,"结束草稿预览",true,this::stopPreview);
   else{
    button(left,actions,n-5,"预览草稿",false,this::preview);
    button(left+n,actions,n-5,"拒绝",false,()->{draft=null;report="";status="已拒绝，工程未修改";refreshSidebar();});
    button(left+2*n,actions,w-2*n,"接受并应用",true,this::acceptEmbedded);
   }
   wrapSidebar();return;
  }
  button(left+w-66,top,66,"模型配置",false,()->{settings=true;status="选择接口并填写模型信息";refreshSidebar();});
  for(int i=0;i<MODES.length;i++){
   int j=i;choice(left+i*n,top+25,n-5,MODES[i],()->mode==j,()->{mode=j;wrapSidebar();});
  }
  input(left+w-127,top+50,46,"起刻",from,5,s->from=s);
  input(left+w-46,top+50,46,"止刻",to,5,s->to=s);
  button(left+w-66,top+75,66,"清空对话",false,()->{history.clear();status="对话已清空";wrapSidebar();});
  input(left,actions-25,w,"输入动画需求…",question,1500,s->question=s);
  button(left,actions,92,"附当前画面…",false,()->{if(question.isBlank()){status="请先输入问题";return;}confirm=true;refreshSidebar();});
  button(left+w-74,actions,74,"发送",true,()->send(false));
  wrapSidebar();
 }
 private Profiles editing;
 private void configSidebar(int actions){
  Model m=current();boolean resume=editing==profiles;
  if(!resume)type=m==null?0:m.type();
  editing=profiles;
  button(left+w-66,top,66,"返回对话",false,()->{if(current()==null){status="请先保存模型";return;}clearSecret();editing=null;settings=false;status="仅发送选区数据和对话，默认不附图";refreshSidebar();});
  String name=m==null?"新配置":(profiles.selected()+1)+"/"+profiles.models().size()+" · "+m.model();
  button(left,top+25,w-98,profiles.models().isEmpty()?name:"切换 · "+name,false,()->{if(!profiles.models().isEmpty())select((profiles.selected()+1)%profiles.models().size());});
  button(left+w-92,top+25,43,"新增",false,()->select(-1));
  button(left+w-43,top+25,43,"删除",false,()->{if(m!=null)store(true,false);});
  int n=(w+5)/3;
  for(int i=0;i<AgentClient.TYPES.length;i++){
   int j=i;choice(left+i*n,top+74,n-5,AgentClient.TYPES[i],()->type==j,()->{
    if(type!=j){type=j;url.setValue(BASE[j]);clearSecret();status="已选 "+AgentClient.TYPES[j]+"，请核对地址及密钥";}
   });
  }
  url=input(left,top+117,w,"https://…/v1",resume?url.getValue():m==null?BASE[type]:m.url(),512,s->{});
  model=input(left,top+160,w,"填写服务商提供的模型 ID",resume?model.getValue():m==null?"":m.model(),128,s->{});
  if(!resume)clearSecret();
  key=resume?register(key):input(left,top+203,w,"可留空 · Windows DPAPI 加密","",512,s->{});
  key.setFocused(false);key.setEditable(!busy);
  key.setFormatter((s,i)->FormattedCharSequence.forward("*".repeat(s.length()),net.minecraft.network.chat.Style.EMPTY));
  button(left,actions,92,"测试连接",false,()->store(false,true));
  button(left+w-104,actions,104,"保存并使用",true,()->store(false,false));
 }
 private void refreshSidebar(){initSidebar(p,panelX,panelY,panelWidth,panelBottom);}
 private void text(GuiGraphics g,String s,int x,int y,int max,int color){p.label(g,font.plainSubstrByWidth(s,Math.max(1,max)),x,y,color);}
 private int bodyTop(){return top+(confirm||draft!=null?42:99);}
 private int bodyBottom(){return bottom-(confirm||draft!=null?54:79);}
 private int sidebarRows(){return Math.max(1,(bodyBottom()-bodyTop()-12)/12);}
 private void wrapSidebar(){
  StringBuilder b=new StringBuilder();
  if(confirm)b.append("仅本次截取当前游戏画面，可能包含 HUD。\n随选区和对话一起发送，不保存图片。\n最长边 768 像素 · PNG 不超过 1 MB\n\n发送至\n").append(current().endpoint());
  else if(draft!=null)b.append(report);
  else for(Turn t:history){
   if(!b.isEmpty())b.append("\n\n");
   b.append(t.role().equals("user")?"我 · ":"助手 · ").append(t.content());
  }
  if(b.isEmpty())b.append(switch(mode){
   case 0->"输入动画问题，助手会结合选区回答。";
   case 1->"描述想要的动作，获取分步动画方案。";
   default->"描述要修改的动画，预览草稿后再应用。";
  }).append("\n\n选区上限为 1200 刻、128 个关键帧。\n发送画面前会单独请求确认。");
  lines=font.split(Component.literal(b.toString()),w-20);
  scroll=confirm||draft!=null?0:Math.max(0,lines.size()-sidebarRows());
 }
 void captureScene(){if(capture!=null){Runnable r=capture;capture=null;r.run();}}
 private void line(GuiGraphics g,FormattedCharSequence chars,int x,int y,int color){
  StringBuilder s=new StringBuilder();chars.accept((i,style,c)->{s.appendCodePoint(c);return true;});
  p.label(g,s.toString(),x,y,color);
 }
 void renderSidebar(GuiGraphics g,int mx,int my,float f){
  String footer=status;
  if(settings){
   p.label(g,"模型配置",left,top+5,INK);
   g.fill(left,top+50,left+w,top+51,LINE);
   p.label(g,"接口类型",left,top+59,MUTE);
   p.label(g,"接口地址",left,top+102,MUTE);
   p.label(g,"模型 ID",left,top+145,MUTE);
   p.label(g,"访问密钥",left,top+188,MUTE);
   Model m=current();
   boolean reuse=m!=null&&!m.cipher().isEmpty()&&type==m.type()&&url.getValue().strip().equals(m.url());
   text(g,reuse?"留空沿用当前地址的已保存密钥":"密钥仅在本机加密保存",left,top+230,w,MUTE);
   g.fill(left,bottom-56,left+w,bottom-55,LINE);
   if(broken)footer="配置损坏，已阻止覆盖，请检查 config/snowgirl-agent.json";
  }else{
   if(confirm){
    p.label(g,"附图确认",left,top+5,INK);
    text(g,"接收模型 · "+current().model(),left,top+23,w,MUTE);
    footer="仅授权本次发送";
   }else if(draft!=null){
    p.label(g,playing?"正在预览草稿":"草稿差异",left,top+5,INK);
    text(g,lo+" 至 "+hi+" 刻 · 尚未应用到工程",left,top+23,w,MUTE);
    if(playing)footer="预览结束后返回草稿";
   }else{
    text(g,"模型 · "+current().model(),left,top+5,w-74,INK);
    text(g,"轨道 · "+p.track().name,left,top+55,w-165,MUTE);
    p.label(g,"起刻",left+w-154,top+55,MUTE);
    p.label(g,"止刻",left+w-73,top+55,MUTE);
    p.label(g,"对话",left,top+80,INK);
   }
   int y=bodyTop(),height=bodyBottom()-y,rows=sidebarRows();
   p.tile(g,left,y,w,height,FIELD);
   int color=history.isEmpty()&&!confirm&&draft==null?MUTE:INK;
   for(int i=0;i<rows&&i+scroll<lines.size();i++)line(g,lines.get(i+scroll),left+8,y+7+i*12,color);
   if(lines.size()>rows){
    int span=height-14,thumb=Math.max(10,span*rows/lines.size());
    int pos=y+7+(span-thumb)*scroll/(lines.size()-rows);
    g.fill(left+w-5,pos,left+w-3,pos+thumb,MUTE);
   }
  }
  var notices=font.split(Component.literal(footer),w);
  for(int i=0;i<Math.min(2,notices.size());i++)line(g,notices.get(i),left,bottom-21+i*11,busy||broken?BLUE:MUTE);
 }
 boolean sidebarMouseClicked(double x,double y,int button){
  double sx=x/p.ui,sy=y/p.ui;
  if(sx<panelX||sx>=panelX+panelWidth||sy<panelY||sy>=panelBottom)return false;
  if(button==0)for(var child:p.agentWidgets)if(child instanceof EditBox edit)edit.setFocused(false);
  return super.mouseClicked(sx,sy,button);
 }
 boolean sidebarMouseReleased(double x,double y,int button){return super.mouseReleased(x/p.ui,y/p.ui,button);}
 boolean sidebarMouseDragged(double x,double y,int button,double dx,double dy){return super.mouseDragged(x/p.ui,y/p.ui,button,dx/p.ui,dy/p.ui);}
 boolean sidebarKeyPressed(int key,int scan,int mods){return super.keyPressed(key,scan,mods);}
 boolean sidebarCharTyped(char c,int mods){return super.charTyped(c,mods);}
 boolean sidebarMouseScrolled(double sx,double sy,double dx,double dy){
  if(!settings&&sx>=left&&sx<left+w&&sy>=bodyTop()&&sy<bodyBottom()){scroll=Math.clamp(scroll-(int)Math.signum(dy)*3,0,Math.max(0,lines.size()-sidebarRows()));return true;}
  return false;
 }
 private void button(int x,int y,int size,String name,boolean primary,Runnable action){
  control(x,y,size,name,primary,()->false,action);
 }
 private void choice(int x,int y,int size,String name,java.util.function.BooleanSupplier selected,Runnable action){
  control(x,y,size,name,false,selected,action);
 }
 private void control(int x,int y,int size,String name,boolean primary,java.util.function.BooleanSupplier selected,Runnable action){
  register(new UiMotion.Control(x,y,size,18,name,b->{if(!busy&&capture==null)action.run();}){
   void draw(GuiGraphics g){
    boolean disabled=busy||capture!=null,chosen=selected.getAsBoolean();
    int bg=disabled?FIELD:primary?tint(BLUE,PRIMARY_HOVER):tint(chosen?SOFT:FIELD,HOVER);
    p.tile(g,getX(),getY(),size,18,bg);
    if(chosen)g.fill(getX()+7,getY()+17,getX()+size-7,getY()+18,disabled?LINE:BLUE);
    String s=font.plainSubstrByWidth(name,size-6);
    p.label(g,s,getX()+(size-font.width(s))/2,getY()+5,disabled?MUTE:primary?PAPER:chosen?BLUE:tint(INK,BLUE));
   }
  });
 }
 private EditBox input(int x,int y,int size,String hint,String value,int max,Consumer<String> update){
  EditBox b=register(new EditBox(font,x+4,y+5,size-8,12,Component.literal(hint)){
   private int hintColor;
   public void renderWidget(GuiGraphics g,int mx,int my,float f){
    if(hintColor!=MUTE){
     hintColor=MUTE;setTextColor(INK);setTextColorUneditable(MUTE);
     setHint(Component.literal(hint).withColor(MUTE&0xffffff));
    }
    int l=getX()-4,t=getY()-5;
    p.tile(g,l,t,size,18,!busy&&isHovered()?HOVER:FIELD);
    g.fill(l+4,t+17,l+size-4,t+18,isFocused()?BLUE:LINE);
    if(isFocused()||this==key&&!getValue().isEmpty())StudioFont.edit(g,this,this==key?"*".repeat(getValue().length()):getValue(),busy?MUTE:INK);
    else p.label(g,font.plainSubstrByWidth(getValue().isEmpty()?hint:getValue(),getWidth()),getX(),getY(),getValue().isEmpty()?MUTE:INK);
   }
   protected net.minecraft.network.chat.MutableComponent createNarrationMessage(){return this==key?Component.literal("密钥，内容已隐藏"):super.createNarrationMessage();}
   public boolean keyPressed(int code,int scan,int mods){if(this==key&&(Screen.isCopy(code)||Screen.isCut(code)))return true;return super.keyPressed(code,scan,mods);}
  });
  b.setBordered(false);b.setMaxLength(max);b.setValue(value);b.setResponder(update);b.setEditable(!busy);return b;
 }
 protected void init(){
  font=p.fontForPanel();
  left=Math.max(8,(width-600)/2);w=width-2*left;top=Math.max(5,(height-385)/2);bottom=height-top;
  if(playing){button(width/2-50,height-26,100,"结束预览",true,this::stopPreview);return;}
  button(left+w-45,top,45,"返回",false,this::onClose);
  if(settings){config();return;}
  if(confirm){
   button(left,top+89,w/2-2,"取消",false,()->{confirm=false;refresh();});
   button(left+w/2+2,top+89,w/2-2,"仅本次授权并发送",true,()->{confirm=false;capture=()->send(true);});return;
  }
  if(draft!=null){
   int n=w/3;
   button(left,bottom-39,n-2,"播放草稿",false,this::preview);
   button(left+n,bottom-39,n-2,"拒绝",false,()->{draft=null;report="";status="已拒绝，工程未修改";refresh();});
   button(left+2*n,bottom-39,n,"接受并返回",true,this::accept);wrap();return;
  }
  button(left+w-106,top,57,"模型配置",false,()->{settings=true;refresh();});
  int n=(w-60)/3;
  for(int i=0;i<3;i++){int j=i;button(left+i*n,top+22,n-3,MODES[i],mode==i,()->{mode=j;refresh();});}
  button(left+3*n,top+22,60,"清空对话",false,()->{history.clear();refresh();});
  input(left+w-105,top+44,46,"起刻",from,5,s->from=s);input(left+w-46,top+44,46,"止刻",to,5,s->to=s);
  input(left,bottom-39,w-106,"输入动画需求…",question,1500,s->question=s);
  button(left+w-102,bottom-39,55,"附图…",false,()->{if(question.isBlank()){status="请先输入问题";return;}confirm=true;refresh();});
  button(left+w-43,bottom-39,43,"发送",true,()->send(false));wrap();
 }
 private void refresh(){if(embedded){if(attached&&p.aiOpen)refreshSidebar();return;}clearWidgets();setFocused(null);init();}
 private void config(){
  Model m=current();type=m==null?0:m.type();int x=left+60,n=w-60;
  button(left+w-102,top,53,"对话",false,()->{if(current()==null){status="请先保存模型";return;}settings=false;refresh();});
  button(left,top+23,w-124,m==null?"新配置":(profiles.selected()+1)+"/"+profiles.models().size()+" · "+m.model()+"  切换",false,()->{
   if(!profiles.models().isEmpty())select((profiles.selected()+1)%profiles.models().size());});
  button(left+w-120,top+23,58,"新增",false,()->select(-1));
  button(left+w-58,top+23,58,"删除",false,()->{if(m!=null)store(true,false);});
  for(int i=0;i<3;i++){int j=i;choice(x+i*(n/3),top+46,n/3-2,AgentClient.TYPES[i],()->type==j,()->{
   if(type!=j){type=j;url.setValue(BASE[j]);key.setValue("");status="已选："+AgentClient.TYPES[j]+"，请核对接口及密钥";}
  });}
  url=input(x,top+69,n,"https://…/v1",m==null?BASE[0]:m.url(),512,s->{});
  model=input(x,top+92,n,"模型 ID",m==null?"":m.model(),128,s->{});
  key=input(x,top+115,n,m!=null&&!m.cipher().isEmpty()?"已加密 · 留空沿用同地址密钥":"可留空 · Windows DPAPI","",512,s->{});
  key.setFormatter((s,i)->FormattedCharSequence.forward("*".repeat(s.length()),net.minecraft.network.chat.Style.EMPTY));
  button(left,top+140,w/2-2,"测试连接",false,()->store(false,true));
  button(left+w/2+2,top+140,w/2-2,"保存并使用",true,()->store(false,false));
 }
 private void select(int i){profiles=new Profiles(profiles.models(),i);history.clear();status="切换模型已清空对话";refresh();}
 private <T> void async(String pending,Callable<T> work,Consumer<T> done){
  busy=true;status=pending;if(embedded){p.setFocused(null);for(var c:p.agentWidgets)if(c instanceof EditBox e)e.setEditable(false);}else{setFocused(null);for(var c:children())if(c instanceof EditBox e)e.setEditable(false);}
  var mc=Minecraft.getInstance();CompletableFuture<T> task=CompletableFuture.supplyAsync(()->{try{return work.call();}catch(Exception e){throw new CompletionException(e);}});job=task;
  task.orTimeout(80,TimeUnit.SECONDS).whenComplete((value,error)->mc.execute(()->{
   if(job!=task)return;job=null;busy=false;
   if(embedded){for(var c:p.agentWidgets)if(c instanceof EditBox e)e.setEditable(true);}else for(var c:children())if(c instanceof EditBox e)e.setEditable(true);
   if(error!=null){Throwable cause=error instanceof CompletionException?error.getCause():error;status=cause instanceof Status?cause.getMessage():"操作失败，请检查配置、DPAPI、网络或返回格式";return;}
   done.accept(value);
  }));
 }
 private void store(boolean delete,boolean test){
  if(broken)return;Model old=current();String base=url.getValue().strip(),secret=key.getValue();int index=profiles.selected();
  Model m=new Model(type,base,model.getValue().strip(),old!=null&&type==old.type()&&base.equals(old.url())?old.cipher():"");
  if(test){async("正在测试…",()->sendTest(m.secure(secret)),s->status="连接成功");return;}
  if(index<0&&profiles.models().size()>=24){status="最多保存 24 个模型";return;}
  async("正在保存…",()->{
   List<Model> list=new ArrayList<>(profiles.models());int selected=index;
   if(delete){list.remove(index);selected=list.size()-1;}else if(index<0){list.add(m.secure(secret));selected=list.size()-1;}else list.set(index,m.secure(secret));
   Profiles next=new Profiles(list,selected);next.save(file);return next;
  },next->{profiles=next;key.setValue("");history.clear();settings=delete;status=delete?"配置已删除":"模型已保存";refresh();});
 }
 private static String sendTest(Model m)throws Exception{return AgentClient.send(m,"仅回复 OK",List.of(),"测试",null);}
 private byte[] image()throws Exception{
  var target=Minecraft.getInstance().getMainRenderTarget();if((long)target.width*target.height>16777216)throw new IllegalArgumentException();
  try(var src=Screenshot.takeScreenshot(target)){
   int x=src.getWidth(),y=src.getHeight();double f=Math.min(1,768.0/Math.max(x,y));
   try(var small=new NativeImage(Math.max(1,(int)(x*f)),Math.max(1,(int)(y*f)),false)){
    src.resizeSubRectTo(0,0,x,y,small);return small.asByteArray();
   }
  }
 }
 private void send(boolean vision){
  if(mode==2&&!AgentDraft.restriction(p.track()).isEmpty()){status=AgentDraft.restriction(p.track());if(vision)refreshUi();return;}
  String q=question.strip();if(q.isEmpty()){status="请先输入问题";return;}
  try{
   row=p.row;lo=Long.parseLong(from);hi=Long.parseLong(to);String context=AgentDraft.context(p.s,row,lo,hi);
   Model m=current();int action=mode;String system=switch(action){case 0->"用中文回答动画问题，只提供文字。";case 1->"用中文给出分步动画方案，只提供文字。";default->AgentDraft.RULES;};
   snapshot=action==2?G.toJson(p.s):null;byte[] png=vision?image():null;
   if(vision)refreshUi();List<Turn> turns=List.copyOf(history);
   async("正在请求 · "+m.model(),()->AgentClient.send(m,system,turns,"选区："+context+"\n需求："+q,png),answer->{
    String reply=answer;
    if(action==2){try{var result=AgentDraft.parse(snapshot,row,lo,hi,answer);draft=result.scene();report=result.diff();reply=report;}
     catch(RuntimeException e){status="草稿格式、数值或范围无效，已整批拒绝";return;}}
    history.add(new Turn("user",q));history.add(new Turn("assistant",reply));
    while(history.size()>12||history.size()>2&&history.stream().mapToInt(t->t.content().length()).sum()>30000){history.removeFirst();history.removeFirst();}
    question="";status=draft==null?"回答完成 · 滚轮查看":"仅草稿，尚未修改工程 · 滚轮查看";refreshUi();
   });
  }catch(Exception e){if(vision)refreshUi();status="请检查选区（最多1200刻、128帧）或画面尺寸";}
 }
 private void preview(){
  try{
   if(p.playing)p.locate(Playback.time());
   Playback.preview(draft);Playback.pause();Playback.seek(lo);Playback.resume();
   playing=true;refreshUi();
  }catch(Exception e){status="草稿预览失败";stopPreview();}
 }
 void stopPreview(){
  playing=false;p.preview();refreshUi();
 }
 public void tick(){
  if(playing&&(!Playback.active()||Playback.time()>=Math.min(hi,draft.length)))stopPreview();
 }
 private void accept(){
  if(row!=p.row||!snapshot.equals(G.toJson(p.s))){status="工程或轨道已变化，请重新生成";return;}
  stopPreview();
  p.run(()->{p.s=draft;p.locate(p.t);});
  if(p.s==draft){minecraft.setScreen(p);p.preview();}else status=p.message;
 }
 private void acceptEmbedded(){
  if(row!=p.row||!snapshot.equals(G.toJson(p.s))){status="工程或轨道已变化，请重新生成";refreshSidebar();return;}
  if(playing)stopPreview();
  p.run(()->{p.s=draft;p.locate(p.t);});
  if(p.s==draft){p.closeAgent();p.preview();}else{status=p.message;refreshSidebar();}
 }
 private void wrap(){
  StringBuilder b=new StringBuilder();if(draft!=null)b.append(report);else for(Turn t:history)b.append(t.role().equals("user")?"我 · ":"助手 · ").append(t.content()).append("\n\n");
  if(b.isEmpty())b.append("问答与规划只返回文字。编辑模式会先展示关键帧差异。\n输入起止刻选择范围，最多 1200 刻、128 个关键帧。");
  lines=font.split(Component.literal(b.toString()),w-14);scroll=draft==null?Math.max(0,lines.size()-rows()):0;
 }
 private int listY(){return top+(draft==null?66:30);}
 private int rows(){return Math.max(1,(bottom-47-listY())/11);}
 public boolean mouseScrolled(double x,double y,double dx,double dy){if(!settings&&!playing&&!confirm){scroll=Math.clamp(scroll-(int)Math.signum(dy)*3,0,Math.max(0,lines.size()-rows()));return true;}return super.mouseScrolled(x,y,dx,dy);}
 public void renderBackground(GuiGraphics g,int x,int y,float f){}
 public void render(GuiGraphics g,int mx,int my,float f){
  if(capture!=null){Runnable r=capture;capture=null;r.run();return;}
  if(!playing){
   g.fill(0,0,width,height,FIELD);g.fill(left-5,top-4,left+w+5,bottom+3,PAPER);
   text(g,settings?"模型配置":draft!=null?"草稿差异 · "+lo+" 至 "+hi+" 刻":"雪羽助手 / "+current().model(),left,top+5,w-110,INK);
   if(settings){String[] labels={"协议","接口地址","模型 ID","密钥"};for(int i=0;i<4;i++)text(g,labels[i],left,top+51+23*i,58,MUTE);}
   else if(confirm){text(g,"仅本次截取游戏画面（可能含 HUD），发送至：",left,top+30,w,INK);text(g,current().endpoint().toString(),left,top+47,w,BLUE);text(g,"最长边 768 像素 · PNG ≤ 1 MB · 不保存图片",left,top+64,w,MUTE);}
   else{
    if(draft==null){text(g,p.track().name+" · 起止刻",left,top+49,w-110,MUTE);text(g,"至",left+w-58,top+49,12,MUTE);}
    int y=listY();g.fill(left,y,left+w,bottom-44,FIELD);
    for(int i=0;i<rows()&&i+scroll<lines.size();i++)g.drawString(font,lines.get(i+scroll),left+6,y+3+i*11,INK,false);
   }
   text(g,status,left,bottom-14,w,BLUE);
  }
  super.render(g,mx,my,f);
 }
 public boolean isPauseScreen(){return false;}
 public void removed(){if(job!=null){var active=job;job=null;active.cancel(true);}if(key!=null)key.setValue("");}
 public void onClose(){if(playing){stopPreview();return;}minecraft.setScreen(p);}
}
