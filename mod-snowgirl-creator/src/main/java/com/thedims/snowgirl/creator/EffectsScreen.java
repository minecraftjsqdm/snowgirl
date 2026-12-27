package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Playback;
import com.thedims.snowgirl.Scene.Cue;
import com.thedims.snowgirl.Scene.Key;
import com.thedims.snowgirl.Scene.Track;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.Comparator;
import java.util.List;
import static com.thedims.snowgirl.creator.Studio.*;

final class EffectsScreen extends StudioPanel {
 static final List<String> TYPES=List.of("text","sound","particle","flash","fade","in");
 static final String[] LABELS={"字幕","音频","粒子","闪白","淡出","淡入"};
 private static final String[] SHOTS={"环绕","跟随","推进","拉远","摇镜","平移","升降"};
 private boolean camera,reviewing;
 private int left,w,rows,first,selected=-1,type,shot;
 private String lens,target,notice="点击时间尺定位，点击事件行编辑";
 private String subtitle="",sound="minecraft:block.note_block.chime";
 private EditBox start,duration,value,radius,lift,angle;
 private Button update,delete,preview;

 EffectsScreen(Studio p){
  super(p,"特效");
  Track a=p.track().kind.equals("camera")?p.track():cameras().getFirst();
  lens=a.name;target=targets().stream().map(t->t.name).filter(n->n.equals(a.target)||n.equals(p.track().name)).findFirst().orElse("");
 }
 private void locate(long tick){if(minecraft.level==null||minecraft.player==null)p.t=Math.clamp(tick,0L,p.s.editableLength());else p.locate(Math.clamp(tick,0L,p.s.length));}
 private List<Track> cameras(){return p.s.tracks.stream().filter(a->a.kind.equals("camera")).toList();}
 private List<Track> targets(){return p.s.tracks.stream().filter(a->!a.kind.equals("camera")&&!a.kind.equals("bone")).toList();}
 private String next(List<Track> list,String name,boolean empty){
  int i=0;while(i<list.size()&&!list.get(i).name.equals(name))i++;
  if(i==list.size())i=0;else i++;
  return i<list.size()?list.get(i).name:empty?"":list.getFirst().name;
 }
 private Button button(int x,int y,int size,String title,boolean primary,Runnable action){
  return control(left+x,y,size,title,primary,action);
 }
 private EditBox field(int x,int y,int size,String title,String initial){
  return entryField(left+x,y,size,title,initial);
 }
 private String keep(EditBox box,String fallback){return box==null?fallback:box.getValue();}
 protected void init(){
  font=p.fontForPanel();
  left=12;w=width-2*left;rows=(height-180)/20;
  first=Math.clamp(first,0,Math.max(0,p.s.cues.size()-rows));
  button(0,6,56,"镜头模板",camera,()->tab(true));button(60,6,56,"事件编辑",!camera,()->tab(false));
  preview=button(w-92,6,92,"预览",false,this::play);
  start=field(26,32,48,"开始刻",keep(start,""+Math.max(0,p.t)));
  duration=field(106,32,48,"持续刻",keep(duration,"40"));
  button(160,32,46,"当前刻",false,()->start.setValue(""+p.t));
  if(camera){
   int half=w/2;
   button(0,55,half-2,"镜头："+lens,false,()->{lens=next(cameras(),lens,false);rebuildWidgets();});
   button(half+2,55,w-half-2,"目标："+(target.isEmpty()?"场景原点":target),false,()->{target=next(targets(),target,true);rebuildWidgets();});
   for(int i=0;i<SHOTS.length;i++){int n=i;button(i*w/7,78,w/7-2,SHOTS[i],shot==i,()->{shot=n;rebuildWidgets();});}
   radius=field(26,101,44,"距离",keep(radius,"5"));lift=field(100,101,42,"高度",keep(lift,"2"));angle=field(172,101,46,"方位角",keep(angle,"0"));
   button(222,101,w-222,"应用模板",true,()->change(this::apply,"已写入镜头区间"));
  }else{
   for(int i=0;i<LABELS.length;i++){int n=i;button(i*w/6,55,w/6-2,LABELS[i],type==i,()->choose(n));}
   value=field(46,78,w-46,"事件内容",keep(value,content()));value.visible=type<2;
   int q=w/4;
   button(0,101,q-3,"新增",true,()->save(false));
   update=button(q,101,q-3,"修改",false,()->save(true));
   delete=button(2*q,101,q-3,"删除",false,()->change(()->{p.s.cues.remove(selected);selected=-1;},"已删除事件"));
   button(3*q,101,w-3*q,"取消选择",false,()->{selected=-1;refresh();});refresh();
  }
 }
 private void tab(boolean cam){camera=cam;notice=cam?"应用将替换区间内关键帧，朝向写入关键帧并解除整轨目标":"点击时间尺定位，点击事件行编辑";rebuildWidgets();}
 private String content(){return type==0?subtitle:type==1?sound:"";}
 private void choose(int n){
  if(type==0)subtitle=value.getValue();if(type==1)sound=value.getValue();
  type=n;value=null;rebuildWidgets();
 }
 private void refresh(){if(!camera)update.active=delete.active=selected>=0&&selected<p.s.cues.size();}
 private void select(int i){
  Cue c=p.s.cues.get(i);int n=TYPES.indexOf(c.type());
  if(n<0){notice="暂不支持此事件类型";return;}
  selected=i;choose(n);start.setValue(""+c.t());duration.setValue(""+c.duration());
  if(type<2){value.setMaxLength(Math.max(1024,c.value().length()));value.setValue(c.value());}
  locate(c.t());notice="正在编辑第 "+(i+1)+" 条事件";
 }
 private long read(EditBox field){return Long.parseLong(field.getValue().trim());}
 private long begin(){long t=read(start);if(t<0)throw new IllegalArgumentException("开始刻不能为负数");return t;}
 private long span(long t){long d=read(duration);if(d<1)throw new IllegalArgumentException("持续时间至少为 1 刻");try{Math.addExact(t,d);}catch(ArithmeticException ex){throw new IllegalArgumentException("事件结束时刻超出刻数范围",ex);}return d;}
 private void change(Studio.Action action,String ok){
  p.run(()->{action.run();locate(p.t);p.message=ok;});
  notice=p.message;first=Math.clamp(first,0,Math.max(0,p.s.cues.size()-rows));refresh();
 }
 private void save(boolean replace){
  change(()->{
   long t=begin(),d=span(t);String v=type<2?value.getValue():"";
   if(type==0&&v.isBlank())throw new IllegalArgumentException("请输入字幕");
   if(type==1){var id=ResourceLocation.tryParse(v.trim());if(id==null||!BuiltInRegistries.SOUND_EVENT.containsKey(id))throw new IllegalArgumentException("音效 ID 不存在");v=id.toString();}
   if((type==1||type==2)&&t==0)throw new IllegalArgumentException("音频与粒子请从第 1 刻开始");
   Cue cue=new Cue(t,d,TYPES.get(type),v);var list=p.s.cues;
   if(replace)list.set(selected,cue);else list.add(cue);
   list.sort(Comparator.comparingLong(Cue::t));
   p.s.length=Math.max(p.s.length,Math.addExact(t,d));
   for(int i=0;i<list.size();i++)if(list.get(i)==cue){selected=i;break;}
   first=Math.max(0,selected-rows+1);p.t=Math.min(t,p.s.length);
  },replace?"已更新事件":"已新增事件");
 }
 private void apply(){
  long t=begin(),d=span(t);float r=Float.parseFloat(radius.getValue()),h=Float.parseFloat(lift.getValue()),a=Float.parseFloat(angle.getValue());
  if(!(r>0)||!Float.isFinite(r+h+a))throw new IllegalArgumentException("请填写正距离和有效高度、角度");
  if(shot==0&&d<4)throw new IllegalArgumentException("环绕至少需要 4 刻");
  if(shot==1&&target.isEmpty())throw new IllegalArgumentException("请选择跟随目标");
  Track cam=cameras().stream().filter(v->v.name.equals(lens)).findFirst().orElseThrow();
  Track subject=target.isEmpty()?null:targets().stream().filter(v->v.name.equals(target)).findFirst().orElseThrow();
  Key base=cam.at(t).copy();long fifth=d/5+(d%5==0?0:1);int steps=(int)Math.min(d,Math.min(4096L,Math.max(32L,fifth)));
  long end=Math.addExact(t,d);cam.keys.removeIf(k->k.t>=t&&k.t<=end);cam.target="";p.s.length=Math.max(p.s.length,end);
  for(int i=0;i<=steps;i++){
   long offset=(d/steps)*i+(d%steps)*i/steps;long tick=Math.addExact(t,offset);float u=(float)(offset/(double)d);
   Key focus=subject==null?new Key():subject.at(shot==4?t:tick);
   float yaw=a+(shot==0?360*u:0),dist=r*(shot==2?1-.65f*u:shot==3?.35f+.65f*u:1);
   float side=shot==5?r*(u-.5f):0,up=h+(shot==6?r*u:0);
   float sin=(float)Math.sin(Math.toRadians(yaw)),cos=(float)Math.cos(Math.toRadians(yaw));
   Key k=base.copy();k.t=tick;k.curve=i==steps?base.curve:"linear";
   k.x=focus.x+dist*sin+side*cos;k.y=focus.y+up;k.z=focus.z-dist*cos+side*sin;
   k.yaw=yaw+(shot==4?90*u-45:0);k.pitch=(float)Math.toDegrees(Math.atan2(up,dist));
   cam.keys.add(k);
  }
  cam.keys.sort(Comparator.comparingLong(k->k.t));
  p.s.length=Math.max(p.s.length,Math.addExact(t,d));p.t=t;
 }
 private boolean training(){return p.practice!=null&&p.practice.events();}
 private void play(){
  if(p.playing){p.locate(Playback.time());reviewing=false;return;}
  if(minecraft.level==null||minecraft.player==null){notice="预览需要进入工作室世界模式";return;}
  try{
   long t=training()?0:begin();p.locate(Math.min(Math.max(0,t-1),p.s.length));
   p.toggle();reviewing=training();blur();
  }catch(NumberFormatException e){notice="请输入有效开始刻";}
  catch(IllegalArgumentException|IllegalStateException e){notice=e.getMessage();}
 }
 @Override public void tick(){
  if(!reviewing)return;
  if((p.playing?Playback.time():p.t)>=p.s.length){p.practice.review(p);reviewing=false;}
  if(!p.playing)reviewing=false;
 }
 private int pos(long tick){return left+(int)Math.round((w-1)*(double)tick/p.s.editableLength());}
 public void render(GuiGraphics g,int x,int y,float f){
  preview.setMessage(Component.literal(p.playing?"暂停预览":training()?"从头预览":"从开始刻预览"));
  p.label(g,"场景事件  /  "+p.s.cues.size(),left+134,11,MUTE);
  p.label(g,"开始",left,37,MUTE);p.label(g,"持续",left+80,37,MUTE);
  p.label(g,p.t+" / "+p.s.length+" 刻",left+211,37,BLUE);
  if(camera){p.label(g,"距离",left,106,MUTE);p.label(g,"高度",left+74,106,MUTE);p.label(g,"方位",left+146,106,MUTE);}
  else p.label(g,switch(type){case 0->"字幕内容";case 1->"音效 ID";case 2->"末地烛粒子 · 在开始刻触发";default->"画面效果 · 按持续刻数播放";},left,83,MUTE);
  p.label(g,font.plainSubstrByWidth(notice,w),left,125,MUTE);
  p.tile(g,left,139,w,13,SOFT);
  var list=p.s.cues;
  for(int i=0;i<list.size();i++){
   Cue c=list.get(i);int n=TYPES.indexOf(c.type()),color=n==0?BLUE:n==1?0xff008b79:0xff9960c9;
   int at=pos(c.t()),lane=140+4*Math.clamp(n,0,2);
   g.fill(at,lane,Math.min(left+w,Math.max(at+2,pos(c.t()+c.duration()))),lane+3,color);
   if(i<first||i>=first+rows)continue;
   int top=158+(i-first)*20;
   p.tile(g,left,top,w,18,i==selected?SOFT:y>=top&&y<top+18?HOVER:FIELD);
   p.label(g,c.t()+" +"+c.duration(),left+4,top+4,MUTE);
   p.label(g,n<0?"其他":LABELS[n],left+86,top+4,color);
   p.label(g,font.plainSubstrByWidth(c.value()==null?"":c.value(),w-122),left+116,top+4,INK);
  }
  g.fill(pos(p.t),137,pos(p.t)+1,154,INK);
  if(list.isEmpty())p.label(g,"暂无事件 · 选择类型后点击新增",left+5,160,MUTE);
  p.label(g,"事件 "+list.size()+" 条  ·  滚轮翻阅  ·  20 刻 = 1 秒",left,height-12,MUTE);
  super.render(g,x,y,f);
  if(training())coach(g);
 }
 private void coach(GuiGraphics g){
  var goal=p.practice.goal();int c=0xffffb347;
  String hint;
  if(p.practice.complete()){hint="练习完成 · F1 返回选课";}
  else if(camera){hint="切回事件编辑";g.renderOutline(left+59,5,58,20,c);}
  else if(goal==null){hint=reviewing?"正在预览，请看到片尾":"点击「从头预览」，看到片尾";g.renderOutline(left+w-93,5,94,21,c);}
  else{
   hint=goal.hint();
   if(type!=goal.type())g.renderOutline(left+goal.type()*w/6-1,54,w/6,20,c);
   else if(!near(start,goal.tick()))g.renderOutline(left+25,31,50,20,c);
   else if(!near(duration,goal.duration()))g.renderOutline(left+105,31,50,20,c);
   else if(type<2&&value.getValue().isBlank())g.renderOutline(left+45,77,w-44,20,c);
   else g.renderOutline(left-1,100,w/4,20,c);
  }
  g.fill(left,height-16,left+w,height-2,PAPER);
  p.label(g,font.plainSubstrByWidth("学院 · "+hint,w),left,height-12,BLUE);
 }
 private boolean near(EditBox field,long target){try{return Math.abs(read(field)-target)<=1;}catch(NumberFormatException ex){return false;}}
 public boolean mouseClicked(double x,double y,int b){
  if(b==0&&x>=left&&x<left+w){
   if(y>=137&&y<154){locate(Math.round((x-left)*p.s.editableLength()/(w-1d)));start.setValue(""+p.t);return true;}
   if(y>=158&&y<158+20*rows){int i=first+(int)(y-158)/20;if(i<p.s.cues.size()){if(camera)tab(false);select(i);}return true;}
  }
  return super.mouseClicked(x,y,b);
 }
 public boolean mouseScrolled(double x,double y,double dx,double dy){first=Math.clamp(first-(int)Math.signum(dy),0,Math.max(0,p.s.cues.size()-rows));return true;}
}
