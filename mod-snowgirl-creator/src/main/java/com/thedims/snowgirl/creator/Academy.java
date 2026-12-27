package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Playback;
import com.thedims.snowgirl.Scene;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.awt.Color;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;
import static com.thedims.snowgirl.creator.Studio.*;

final class Academy extends LibraryScreen {
 static final String[] ROUTES={"场景","动画","镜头","事件","逻辑","剧情","工程"};
 private static final String[] ICONS={"cube","clock","eye","event","link","chat","folder"};
 private static final String[] INTRO={
  "从一块蓝冰开始，练习摆放、旋转和缩放物体。",
  "在时间轴上记录动作，再用录制、骨骼和物理丰富表演。",
  "安排机位，衔接镜头，控制画面如何回到玩家视角。",
  "用时间刻安排字幕、画面过渡、音效和粒子。",
  "连接节点端口，运行并观察数据和执行路径。",
  "编排对话和回答，让不同选择通向不同结局。",
  "整理轨道、保存练习工程，再检查导出的资源包。"
 };
 static final String[] LEVELS={"初级","中级","高级"};
 static final String[][] TITLES={
  {"选中与变换","搭建场景","自定义模型"},
  {"自动帧与时间轴","角色录制","骨骼与物理"},
  {"捕获机位","镜头衔接","追踪与避障"},
  {"定时字幕","闪白与淡入淡出","关键帧同步","音效与粒子","组合事件","事件联动"},
  {"执行线与数据线","条件与分支","物理接管与交还"},
  {"对话、气泡与等待","回答与事件 ID","守卫与多结局"},
  {"保存与导出","资源管理","部署验证"}
 };
 record Step(String hint,String target,Predicate<Studio> done) {}
 record Lesson(int route,int index){
  int level(){return index%3;}
  String id(){return route+"-"+index;}
  String title(){return TITLES[route][index];}
  boolean graph(){return route==4||route==5||route==3&&index==5;}
  List<Step> steps(){return route==3?EventLessons.steps(index):StudioLessons.steps(route,level());}
  List<String> hints(){
   if(!graph())return steps().stream().map(Step::hint).toList();
   GraphLesson lab=new GraphLesson(route,level());
   List<String> hints=new ArrayList<>();
   for(var wire:lab.wires)hints.add(wire.hint());
   for(var trial:lab.trials)hints.add(trial.prompt());
   return hints;
  }
  int count(){return HINTS.get(this).size();}
  Scene scene(boolean demo){return (route==3?EventLessons.scene(index,demo):StudioLessons.scene(route,level(),demo)).check();}
 }
 static final List<Lesson> ALL=new ArrayList<>();
 private static final Map<Lesson,List<String>> HINTS=new HashMap<>();
 static {
  for(int l=0;l<3;l++)for(int r=0;r<ROUTES.length;r++)for(int i=l;i<TITLES[r].length;i+=3){
   var course=new Lesson(r,i);ALL.add(course);HINTS.put(course,course.hints());
  }
 }
 private static final class Progress {
  String last="0-0";
  Map<String,Integer> steps=new HashMap<>();
  Set<String> passed=new HashSet<>(),skipped=new HashSet<>();
 }
 private final NewProjectScreen parent;
 private final int previewCount=Playback.previewCount;
 private Progress progress;
 private Lesson lesson;
 private String error="";
 Academy(NewProjectScreen parent){super("雪羽学院");this.parent=parent;}
 private Path root(){return minecraft.gameDirectory.toPath().resolve("snowgirl/academy");}
 private Path indexFile(){return root().resolve("progress.json");}
 private void load(){
  try{
   progress=Files.exists(indexFile())?Scene.JSON.fromJson(Files.readString(indexFile()),Progress.class):new Progress();
   Objects.requireNonNull(progress.steps);Objects.requireNonNull(progress.passed);Objects.requireNonNull(progress.skipped);
  }catch(Exception e){progress=new Progress();error="进度文件读取失败，已加载默认课程";}
  lesson=ALL.stream().filter(a->a.id().equals(progress.last)).findFirst().orElse(ALL.getFirst());
 }
 private void save(){
  try{Journal.write(indexFile(),Scene.JSON.toJson(progress));}
  catch(Exception ex){error="进度未写入，请检查练习目录权限";}
 }
 private void record(int n){
  String id=lesson.id();progress.last=id;progress.steps.put(id,n);progress.skipped.remove(id);
  if(n>=lesson.count())progress.passed.add(id);else progress.passed.remove(id);
  save();
 }
 private int done(Lesson a){return Math.clamp(progress.steps.getOrDefault(a.id(),0),0,a.count());}
 private String state(Lesson a){
  if(progress.skipped.contains(a.id()))return "已跳过";
  int n=done(a);return n==a.count()?"已完成":n==0?"未开始":n+" / "+a.count();
 }
 private void choose(Lesson a){lesson=a;error="";resetHits();}
 private void next(){
  int i=ALL.indexOf(lesson);
  for(int j=1;j<=ALL.size();j++){
   Lesson a=ALL.get((i+j)%ALL.size());
   if(!progress.passed.contains(a.id())&&!progress.skipped.contains(a.id())){choose(a);return;}
  }
  choose(ALL.get((i+1)%ALL.size()));
 }
 private void hub(){Playback.stop();minecraft.setScreen(this);}
 @Override public void onClose(){Playback.stop();Playback.previewCount=previewCount;minecraft.setScreen(parent);}
 @Override protected void init(){super.init();if(progress==null)load();}
 @Override void error(String reason){error=reason;invalidate();}
 private Lesson last(){return ALL.stream().filter(a->a.id().equals(progress.last)).findFirst().orElse(lesson);}
 private void progressBar(int x,int y,int w,int n,int count){
  rect(x,y,w,5,2.5,stroke);
  if(n>0)rect(x,y,Math.max(5,w*n/count),5,2.5,primary);
 }
 private void navigation(int x,int y,int w,int h){
  surface(x,y,w,h,20,edge);
  text("学习进度",x+25,y+39,19,ink,true);
  int total=(int)ALL.stream().filter(a->progress.passed.contains(a.id())).count();
  centered(total+" / "+ALL.size(),x+w-56,y+39,17,blue,true);
  progressBar(x+25,y+70,w-50,total,ALL.size());
  int pitch=(h-214)/ROUTES.length;
  for(int i=0;i<ROUTES.length;i++){
   int route=i,top=y+104+pitch*i,cy=top+(pitch-7)/2;
   var options=ALL.stream().filter(a->a.route==route).toList();
   long passed=options.stream().filter(a->progress.passed.contains(a.id())).count();
   boolean active=i==lesson.route;
   boolean hot=hit(x+13,top,w-26,pitch-7,()->{
    if(!active)choose(last().route==route?last():options.stream().filter(a->!progress.passed.contains(a.id())).findFirst().orElse(options.getFirst()));
   });
   Color color=active?blue:hot?hover(mid,blue):mid;
   if(active||hot)rect(x+13,top,w-26,pitch-7,12,active?soft:hover(card,soft));
   icon(ICONS[i],x+42,cy,22,color);text(ROUTES[i],x+70,cy,18,active?blue:ink,active);
   centered(passed+" / "+options.size(),x+w-54,cy,15,color,false);
  }
  line(x+22,y+h-96,x+w-22,y+h-96,edge);
  boolean hot=hit(x+13,y+h-85,w-26,72,()->choose(last()));
  icon("history",x+41,y+h-49,22,hot?blue:mid);
  text("上次学习",x+67,y+h-63,14,subtle,false);
  label(last().title(),x+67,y+h-36,w-88,16,hot?blue:ink,true);
 }
 private void courseCard(Lesson a,int x,int y,int w,int h){
  boolean selected=a.equals(lesson),hot=hit(x,y,w,h,()->choose(a));
  int n=done(a);
  surface(x,y,w,h,16,selected?primary:hot?hover(edge,blue):edge);
  if(selected)rect(x,y,w,h,16,null,primary,2);
  rect(x+19,y+16,51,25,7,selected?soft:background);
  centered(LEVELS[a.level()],x+44,y+28,14,selected?blue:mid,true);
  String state=state(a);text(state,x+w-20-measure(state,14,false),y+28,14,n>0?blue:subtle,false);
  label(a.title(),x+20,y+h/2+5,w-40,19,ink,true);
  progressBar(x+20,y+h-23,w-40,n,a.count());
 }
 @Override void paint(){
  rect(0,0,W,94,0,panel);line(0,94,W,94,edge);brand(32,47);line(242,30,242,64,stroke);
  boolean back=hit(261,25,144,44,this::onClose);
  icon("back",280,47,21,back?blue:mid);text("返回选模板",302,47,17,back?blue:mid,false);
  boolean hot=hit(W-78,26,42,42,this::theme);
  icon(nightMode()?"sun":"moon",W-57,47,23,hot?hover(mid,blue):mid);
  int w=Math.min(W-88,1392),h=Math.min(828,H-164),x=(W-w)/2,y=(H+94-h)/2;
  int nav=Math.clamp(w/5,226,268),left=x+nav+36,room=w-nav-36;
  navigation(x,y,nav,h);
  text("雪羽学院",left,y+24,32,ink,true);
  text(INTRO[lesson.route],left,y+69,17,mid,false);
  String title=ROUTES[lesson.route]+"  /  "+TITLES[lesson.route].length+" 节课";
  text(title,x+w-measure(title,16,true),y+27,16,blue,true);
  int cols=3,cw=(room-36)/cols,rows=TITLES[lesson.route].length/cols;
  int ch=Math.min(rows==1?170:144,(h-383)/2);
  for(int i=0;i<TITLES[lesson.route].length;i++){
   int col=i%cols,row=i/cols;
   courseCard(new Lesson(lesson.route,i),left+col*(cw+18),y+108+row*(ch+16),col==2?room-2*(cw+18):cw,ch);
  }
  int top=y+108+rows*(ch+16)+10;
  detail(left,top,room,y+h-top);
 }
 private void detail(int x,int y,int w,int h){
  surface(x,y,w,h,19,edge);
  int n=done(lesson),count=lesson.count();boolean finished=n==count;
  String name=lesson.title();
  icon(ICONS[lesson.route],x+39,y+40,24,blue);text(name,x+64,y+40,22,ink,true);
  String status=finished?"已完成":(n+1)+" / "+count+" 步";
  text(status,x+w-27-measure(status,16,true),y+40,16,blue,true);
  line(x+26,y+75,x+w-26,y+75,edge);
  var hints=HINTS.get(lesson);
  int rows=Math.min(count,Math.max(1,(h-170)/39));
  int first=Math.min(n,count-rows);
  for(int i=first;i<first+rows;i++){
   int cy=y+105+(i-first)*39;
   rect(x+27,cy-13,26,26,13,i==n?primary:i<n?soft:background);
   if(i<n)icon("check",x+40,cy,16,blue);else centered(Integer.toString(i+1),x+40,cy,14,i==n?WHITE:mid,true);
   label(hints.get(i),x+67,cy,w-96,17,i==n?ink:mid,i==n);
  }
  int by=y+h-69;
  if(!error.isEmpty())label(error,x+26,by-16,w-52,15,red,false);
  boolean passed=progress.passed.contains(lesson.id());
  action(x+24,by,113,44,null,passed?"下一课":"跳过本课",false,()->{
   if(!passed)progress.skipped.add(lesson.id());next();progress.last=lesson.id();save();
  });
  if(n>0&&!finished)action(x+149,by,116,44,"history","重新练习",false,()->start(true));
  action(x+w-331,by,135,44,"eye","看演示",false,()->demo(null));
  action(x+w-184,by,160,44,"right",finished?"重新练习":n>0?"继续练习":"开始练习",true,()->start(false));
 }
 private void start(boolean reset){
  error="";int n=reset?0:done(lesson);if(n==lesson.count())n=0;
  try{
   if(lesson.graph()){
    record(n);minecraft.setScreen(new GraphLab(lesson.route,lesson.level(),false,n,this::record,this::hub,()->demo(null),null));return;
   }
   Practice practice=new Practice();Studio p=practice.open(n);minecraft.setScreen(p);practice.checkpoint(p);
  }catch(Exception e){hub();error="练习载入失败，请点重新练习："+e.getMessage();}
 }
 private void demo(Studio current){
  Runnable back=()->{if(current==null)start(false);else minecraft.setScreen(current);};
  try{
   if(lesson.graph())minecraft.setScreen(new GraphLab(lesson.route,lesson.level(),true,0,n->{},this::hub,()->demo(null),back));
   else minecraft.setScreen(new Demo(lesson.scene(true),back));
  }catch(Exception e){hub();error="演示加载失败："+e.getMessage();}
 }
 private final class Demo extends Screen {
  final Scene scene;final Runnable back;
  Demo(Scene scene,Runnable back){super(Component.literal("目标演示"));this.scene=scene;this.back=back;}
  private void play(){Playback.preview(scene);Playback.resume();}
  @Override protected void init(){
  font=StudioFont.current(minecraft);
   play();int cx=width/2;
   addRenderableWidget(Button.builder(Component.literal("再演示"),b->play()).bounds(cx+26,4,54,18).build(StudioFont::button));
   addRenderableWidget(Button.builder(Component.literal("亲手做"),b->back.run()).bounds(cx+82,4,60,18).build(StudioFont::button));
  }
  @Override public void onClose(){hub();}
  @Override public boolean keyPressed(int key,int scan,int mods){
   if(key==290){onClose();return true;}
   return super.keyPressed(key,scan,mods);
  }
  @Override public void removed(){Playback.stop();}
  @Override public boolean isPauseScreen(){return false;}
  @Override public void renderBackground(GuiGraphics g,int mx,int my,float f){
   g.fill(0,0,width,26,0xdd122039);
   g.drawString(font,"目标 · "+lesson.title()+"  "+Playback.time()+"t",8,9,0xffffffff,false);
   var steps=lesson.steps();int i=(int)Math.min(steps.size()-1,Playback.time()*steps.size()/scene.length);
   g.fill(0,26,width,42,0xbb122039);g.drawString(font,font.plainSubstrByWidth((i+1)+". "+steps.get(i).hint,width-12),8,30,0xffb5ecff,false);
  }
 }
 private record Snapshot(Scene scene,int step,int row,long time,String name,boolean played,boolean exported,int picks,int captures) {}
 final class Practice {
  private final Lesson course=lesson;
  private final List<Step> steps=course.steps();
  int step;
  boolean reviewed;
  String id(){return course.id();}
  Path root(){return Academy.this.root().resolve(id());}
  private Path file(){return root().resolve("practice.json");}
  Studio open(int n)throws Exception{
   Snapshot saved=n>0?Scene.JSON.fromJson(Files.readString(file()),Snapshot.class):null;
   Studio p=new Studio(saved==null?course.scene(false):saved.scene.check(),saved==null?"练习_"+course.route+"_"+course.index:saved.name,false);
   p.practice=this;p.windows.practiceLayout=new Properties();
   if(saved!=null){
    step=Math.clamp(saved.step,0,steps.size());p.row=Math.clamp(saved.row,0,p.s.tracks.size()-1);p.t=saved.time;
    p.played=saved.played;p.exported=saved.exported;p.picks=saved.picks;p.captures=saved.captures;
    Path project=root().resolve("snowgirl/"+saved.name+".json");
    if(Files.isRegularFile(project))p.journal.saved=Files.readString(project);
   }
   return p;
  }
  void checkpoint(Studio p)throws Exception{
   var snapshot=new Snapshot(p.s.check(),step,p.row,p.t,p.journal.name,p.played,p.exported,p.picks,p.captures);
   Journal.write(file(),Scene.JSON.toJson(snapshot));record(step);
  }
  void exit(Studio p){try{checkpoint(p);}catch(Exception e){p.error(e);return;}p.playing=false;hub();}
  void replay(Studio p){p.playing=false;demo(p);}
  boolean events(){return course.route==3;}
  EventLessons.Goal goal(){var goals=EventLessons.goals(course.index);return step<goals.size()?goals.get(step):null;}
  void review(Studio p){
   if(complete()||goal()!=null)return;
   var goals=EventLessons.goals(course.index);
   for(int i=0;i<goals.size();i++)if(!steps.get(i).done.test(p)){step=i;return;}
   reviewed=true;check(p);
  }
  boolean complete(){return step>=steps.size();}
  Step current(){return complete()?null:steps.get(step);}
  void check(Studio p){
   if(complete()||!current().done.test(p))return;
   step++;
   try{checkpoint(p);}catch(Exception ex){p.error(ex);p.journal.countdown=60;}
  }
  private void outline(Studio p,GuiGraphics g,StudioWindows.Pane pane,int x,int y,int w,int h){
   if(!pane.open){p.bar.highlight(g,pane==p.windows.tools?"layout":pane.id,BLUE);return;}
   if(pane.fold){x=pane.width-47;y=4;w=22;h=20;}
   if(y<pane.visibleTop||y+h>pane.visibleBottom)return;
   g.renderOutline(pane.x+Math.round(x*pane.scale),Math.round(pane.displayY()+y*pane.scale),Math.round(w*pane.scale),Math.round(h*pane.scale),BLUE);
  }
  private void highlight(Studio p,GuiGraphics g,String target){
   var win=p.windows;
   if(target.equals("镜头预览")&&!p.free)target="播放";
   switch(target){
    case "@view"->{}
    case "@time"->outline(p,g,win.time,p.timelineLeft(),31,(int)p.timelineWidth(),20);
    case "@keys"->outline(p,g,win.time,p.timelineLeft()-6,51,(int)p.timelineWidth()+12,p.lines*21);
    case "@tracks"->outline(p,g,win.objects,7,58,p.side-14,p.listSize*22);
    case "@effects"->{if(!win.effects.open||win.effects.fold)outline(p,g,win.effects,0,0,0,0);}
    case "@save","@export","@camera"->p.bar.highlight(g,target.substring(1),BLUE);
    default->{
     if(target.equals("@record")||target.equals("@physics")){
      var pane=target.equals("@record")?win.record:win.physics;
      if(!pane.open||pane.fold){outline(p,g,pane,0,0,0,0);return;}
      target=target.equals("@record")?"生成可编辑轨道":"此刻接管";
     }
     for(var pane:win.order){
      var items=pane.content==null?pane.widgets:pane.content.children();
      for(var item:items)if(item instanceof AbstractWidget b){
       boolean match=switch(target){
        case "@enter"->b==p.lensButtons.get(1);
        case "@exit"->b==p.lensButtons.get(5);
        case "播放"->b==p.play;
        default->b.getMessage().getString().equals(target)||target.endsWith(" ")&&b.getMessage().getString().startsWith(target)||target.endsWith("：")&&b.getMessage().getString().startsWith(target);
       };
       if(!match)continue;
       if(!b.visible&&pane==win.tools){highlight(p,g,"镜头衔接");return;}
       int dx=b instanceof EditBox?5:1,dy=b instanceof EditBox?6:1;
       outline(p,g,pane,b.getX()-dx,b.getY()-dy+(pane.content==null?0:StudioWindows.Pane.TITLE),b.getWidth()+2*dx,b.getHeight()+2*dy);
       return;
      }
     }
    }
   }
  }
  void render(Studio p,GuiGraphics g){
   if(!complete())highlight(p,g,current().target);
   var font=p.fontForPanel();
   String title=course.title()+"   "+Math.min(step+1,steps.size())+" / "+steps.size();
   String hint=complete()?"练习完成，已保存进度":current().hint;
   String back="F1  返回选课";
   int w=Math.min(p.w-36,Math.max(490,font.width(title)+font.width(hint)+font.width(back)+83));
   int x=(p.w-w)/2,y=Math.round(p.h*.104f)+9,tw=font.width(title)+18;
   p.tile(g,x-1,y-1,w+2,28,LINE);p.tile(g,x,y,w,26,PAPER);
   p.tile(g,x+4,y+4,tw,18,SOFT);p.label(g,title,x+13,y+8,BLUE);
   p.label(g,hint,x+tw+16,y+8,INK);p.label(g,back,x+w-12-font.width(back),y+8,MUTE);
  }
 }
}
