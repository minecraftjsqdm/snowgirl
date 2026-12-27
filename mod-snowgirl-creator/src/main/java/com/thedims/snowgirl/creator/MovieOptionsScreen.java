package com.thedims.snowgirl.creator;

import net.minecraft.client.gui.screens.Screen;
import java.util.List;
import java.util.concurrent.CancellationException;

final class MovieOptionsScreen extends LibraryScreen {
 private final Screen parent;
 private final Studio p;
 private TextField from,to,outputWidth,outputHeight,fps,name;
 private boolean sound=true,subtitles=true,blocks=true,pack,busy;
 private volatile boolean cancelled;
 private volatile String status="";
 private int crf=23;
 private String error="";

 MovieOptionsScreen(Screen parent,Studio p){
  super("导出工程");this.parent=parent;this.p=p;
 }
 @Override boolean nightMode(){return Studio.dark;}
 @Override public void onClose(){
  if(busy){cancelled=true;invalidate();return;}
  minecraft.setScreen(parent);
 }
 @Override public void removed(){if(busy)cancelled=true;super.removed();}
 @Override void error(String reason){error=reason;invalidate();}
 private TextField number(String label,long initial){
  var box=new TextField(label,Long.toString(initial),19);
  box.setFilter(s->s.chars().allMatch(c->c>='0'&&c<='9'));
  box.setResponder(s->error(""));
  return box;
 }
 @Override protected void init(){
  super.init();
  if(from!=null)return;
  var target=minecraft.getMainRenderTarget();
  from=number("起始刻",0);to=number("结束刻",p.s.length);
  outputWidth=number("宽度",target.width&~1);outputHeight=number("高度",target.height&~1);
  fps=number("帧率",20);
  name=new TextField("资源包名称","Snowgirl_"+p.journal.name,96);
  name.setResponder(s->error(""));
 }
 private void format(int x,int y,boolean resource,String title,String desc){
  boolean selected=resource==pack;
  boolean hot=hit(x,y,282,88,()->{pack=resource;error="";resetHits();});
  rect(x,y,282,88,15,selected?soft:hot?hover(card,background):card,selected?primary:stroke,selected?1.8:1);
  icon(resource?"cube":"rec",x+30,y+43,25,selected?blue:mid);
  text(title,x+56,y+30,19,selected?blue:ink,true);
  text(desc,x+56,y+59,15,mid,false);
  if(selected){rect(x+244,y+17,22,22,11,primary);icon("check",x+255,y+28,14,WHITE);}
 }
 private void destination(int x,int y){
  icon("folder",x+11,y,22,mid);text("输出位置",x+33,y,16,mid,true);
  String folder=pack?"resourcepacks/":"snowgirl/movies/";
  if(p.practice!=null)folder="练习目录 / "+folder;
  label(folder,x,y+35,268,16,ink,false);
  String detail=pack?(p.practice==null?name.getValue():"Snowgirl_"+p.project.getValue().strip()):outputWidth.getValue()+" × "+outputHeight.getValue()+"   ·   "+fps.getValue()+" FPS";
  label(detail,x,y+66,268,15,subtle,false);
 }
 private void toggle(int x,int y,int w,String title,boolean on,Action change){
  boolean hot=hit(x,y-22,w,44,change);
  text(title,x,y,17,hot?hover(ink,blue):ink,false);
  rect(x+w-44,y-12,44,24,12,on?(hot?hover(primary,blue):primary):(hot?hover(stroke,subtle):stroke));
  rect(x+w-(on?21:41),y-9,18,18,9,WHITE);
 }
 private void video(int x,int y){
  text("视频设置",x,y,24,ink,true);
  text("MP4",x+565,y,16,blue,true);
  line(x,y+36,x+618,y+36,edge);
  text("宽度 · px",x,y+72,16,mid,false);text("高度 · px",x+212,y+72,16,mid,false);text("帧率 · FPS",x+424,y+72,16,mid,false);
  outputWidth.draw(x,y+93,194,48,16,"宽度");outputHeight.draw(x+212,y+93,194,48,16,"高度");fps.draw(x+424,y+93,194,48,16,"帧率");
  text("起始刻",x,y+177,16,mid,false);text("结束刻（不含）",x+318,y+177,16,mid,false);
  String range="共 "+p.s.length+" 刻";text(range,x+618-measure(range,15,false),y+177,15,subtle,false);
  from.draw(x,y+198,300,48,16,"0");to.draw(x+318,y+198,300,48,16,Long.toString(p.s.length));
  text("画质",x,y+300,18,ink,true);
  int[] values={28,23,18};String[] titles={"经济","标准","高"};
  rect(x+172,y+275,446,50,12,background);
  for(int i=0;i<3;i++){
   int at=x+176+i*146,value=values[i];boolean selected=crf==value;
   boolean hot=hit(at,y+279,146,42,()->crf=value);
   if(selected||hot)rect(at,y+279,146,42,10,selected?soft:hover(background,stroke));
   centered(titles[i],at+73,y+300,17,selected?blue:mid,selected);
  }
  line(x,y+353,x+618,y+353,edge);
  toggle(x,y+396,213,"包含场景方块",blocks,()->blocks=!blocks);
  toggle(x+269,y+396,144,"字幕",subtitles,()->subtitles=!subtitles);
  toggle(x+469,y+396,149,"声音",sound,()->sound=!sound);
 }
 private void resourcePack(int x,int y){
  boolean practice=p.practice!=null;
  text(practice?"练习资源包":"资源包设置",x,y,24,ink,true);
  line(x,y+36,x+618,y+36,edge);
  text("资源包名称",x,y+78,17,mid,false);
  if(practice){
   rect(x,y+101,618,52,12,background);
   label("Snowgirl_"+p.project.getValue().strip(),x+16,y+127,580,18,mid,false);
  }else name.draw(x,y+101,618,52,16,"输入资源包名称");
  text("导出内容",x,y+204,18,ink,true);
  rect(x,y+232,618,115,15,background);
  icon("page",x+30,y+264,21,blue);label(p.project.getValue().strip(),x+54,y+264,535,17,ink,true);
  icon("link",x+30,y+313,21,mid);text("工程场景与引用的本地素材",x+54,y+313,16,mid,false);
  if(practice)text("写入独立练习目录，资源包不会自动启用。",x,y+396,17,blue,false);
  else toggle(x,y+396,618,"包含场景方块",blocks,()->blocks=!blocks);
 }
 @Override void paint(){
  rect(0,0,W,94,0,panel);line(0,94,W,94,edge);brand(32,47);line(242,30,242,64,stroke);
  if(!busy){
   boolean back=hit(261,25,152,44,this::onClose);
   icon("back",280,47,21,back?blue:mid);text(parent==p?"返回编辑器":"返回对象详情",302,47,17,back?blue:mid,false);
  }
  String project=fit(p.project.getValue().strip(),W/3,17,false);
  int px=W-40-measure(project,17,false);icon("page",px-24,47,21,subtle);text(project,px,47,17,mid,false);
  if(busy){
   int cx=W/2,cy=(H+94)/2;
   surface(cx-292,cy-145,584,290,22,edge);
   icon("export",cx,cy-90,32,blue);centered(cancelled?"正在取消":"正在导出资源包",cx,cy-34,24,ink,true);
   String note=fit(status,520,17,false);centered(note,cx,cy+12,17,mid,false);
   if(!cancelled)action(cx-80,cy+60,160,48,null,"取消导出",false,this::onClose);
   return;
  }
  int x=(W-1040)/2,y=(H+94-664)/2;
  text("导出工程",x,y+26,34,ink,true);
  if(p.practice!=null)text("雪羽学院  /  独立练习",x+176,y+29,17,blue,true);
  surface(x,y+83,330,494,20,edge);
  text("导出格式",x+26,y+131,21,ink,true);
  format(x+24,y+171,false,"MP4 视频","渲染为可播放的影片");
  format(x+24,y+275,true,"资源包","打包工程与本地素材");
  line(x+26,y+397,x+304,y+397,edge);destination(x+27,y+437);
  surface(x+356,y+83,684,494,20,edge);
  if(pack)resourcePack(x+389,y+131);else video(x+389,y+131);
  String note=pack?"资源包名称需与已有资源包区分。":"宽高为 2–8192 的偶数，帧率为 1–240 FPS。";
  if(p.practice!=null)note=pack?"点「开始导出」保存并校验练习资源包。":"导出练习资源包时，选择左侧「资源包」。";
  else if(!pack&&p.free)note="渲染前，请在编辑器点击「摄像机」切换到镜头预览。";
  label(error.isEmpty()?note:error,x+1,y+636,675,16,error.isEmpty()?mid:red,false);
  action(x+702,y+610,136,52,null,"取消",false,this::onClose);
  action(x+854,y+610,186,52,"export","开始导出",true,this::export);
 }
 private void exportPack(){
  String id=p.exportId(),target=name.getValue();
  var scene=PackIO.snapshot(p.s,blocks);
  status="正在写入工程…";cancelled=false;busy=true;resetHits();
  Thread.ofPlatform().daemon().name("snowgirl-pack").start(()->{
   try{
    String result=PackIO.export(List.of(),target,id,scene,s->{
     if(cancelled)throw new CancellationException();
     status=s;minecraft.execute(this::invalidate);
    });
    minecraft.execute(()->{
     busy=false;p.message=result;
     if(minecraft.screen==this)minecraft.setScreen(p);
    });
   }catch(Exception ex){
    minecraft.execute(()->{
     busy=false;error(ex instanceof CancellationException?"已取消导出":"资源包导出失败："+ex.getMessage());resetHits();
    });
   }
  });
 }
 private void export(){
  try{
   if(pack&&p.practice!=null){p.requestSave(true);minecraft.setScreen(p);return;}
   if(pack){exportPack();return;}
   long start=Long.parseLong(from.getValue()),end=Long.parseLong(to.getValue());
   int x=Integer.parseInt(outputWidth.getValue()),y=Integer.parseInt(outputHeight.getValue());
   int rate=Integer.parseInt(fps.getValue());
   if(start<0||start>=end||end>p.s.length){error("范围：0 ≤ 起始刻 < 结束刻 ≤ "+p.s.length);return;}
   if(x<2||y<2||x>8192||y>8192||((x|y)&1)!=0){error("宽高须为 2–8192 之间的偶数");return;}
   if(rate<1||rate>240){error("帧率须为 1–240 FPS");return;}
   var options=new MovieExport.Options(start,end,x,y,rate,sound,subtitles,crf,blocks);
   minecraft.setScreen(p);
   MovieExport.start(p,options);
  }catch(NumberFormatException e){error("请填全数字并检查数值大小");}
  catch(Exception ex){
   error("导出失败："+ex.getMessage());
   if(minecraft.screen==p)minecraft.setScreen(this);
  }
 }
}
