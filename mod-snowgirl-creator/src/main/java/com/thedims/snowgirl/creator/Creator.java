package com.thedims.snowgirl.creator;
import com.thedims.snowgirl.*;
import static com.thedims.snowgirl.Scene.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.common.Mod;
import net.neoforged.api.distmarker.Dist;
import java.nio.file.*;
import java.util.*;
@Mod(value="snowgirl_creator",dist=Dist.CLIENT)
public class Creator {
 static boolean open;
 private long pageStart;
 private void fadePage(ScreenEvent.Render.Post event){
  if(pageStart<0)return;
  Screen page=event.getScreen();
  int color;
  if(page instanceof LibraryScreen library)color=library.nightMode()?0x151619:0xf6f7f9;
  else if(page instanceof BackdropScreen)color=0x151619;
  else if(page instanceof BuildingScreen||page instanceof LogicScreen||page instanceof GraphLab||page instanceof AgentScreen)color=Studio.FIELD;
  else if(page instanceof ObjectScreen)color=Studio.PAPER;
  else return;
  long now=net.minecraft.Util.getMillis();
  if(pageStart==0)pageStart=now;
  int alpha=Math.round(184*(1-UiMotion.ease(now-pageStart,190)));
  if(alpha==0){pageStart=-1;return;}
  var g=event.getGuiGraphics();
  g.flush();g.fill(0,0,page.width,page.height,500,(alpha<<24)|(color&0xffffff));g.flush();
 }
 public Creator(net.neoforged.bus.api.IEventBus bus){
  NeoForge.EVENT_BUS.addListener((ScreenEvent.Opening e)->pageStart=0);
  NeoForge.EVENT_BUS.addListener(this::fadePage);
  ProjectAssets.register(bus);
  StudioWorld.register();
  TakeRecorder.register();
  FieldTools.register();
  NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Post e)->{
   if(e.getScreen() instanceof net.minecraft.client.gui.screens.TitleScreen title)
    e.addListener(Button.builder(Component.literal("雪羽工作室"),b->StudioWorld.enter()).bounds(title.width/2-48,title.height-28,96,20).build());
  });
  NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e)->StudioFont.close());
  NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e)->e.getDispatcher().register(net.minecraft.commands.Commands.literal("cinecreator").executes(c->{open=true;return 1;})));
  NeoForge.EVENT_BUS.addListener((InputEvent.Key e)->{if(e.getAction()==1&&e.getKey()==295&&Minecraft.getInstance().screen==null&&!FieldTools.active())open=true;});
  NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e)->{var m=Minecraft.getInstance();if(open&&m.player!=null){open=false;try{m.setScreen(new Home());}catch(Exception ex){m.player.displayClientMessage(Component.literal(ex.toString()),false);}}});
 }
}
class Studio extends Screen {
 private static final Path THEME_FILE=net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("snowgirl-creator-theme.txt");
 static int PAPER,INK,MUTE,BLUE,SOFT,FIELD,LINE,HOVER,PRIMARY_HOVER;
 static boolean dark;
 static {
  boolean initialDark=true;
  try{if(Files.isRegularFile(THEME_FILE))initialDark=!Files.readString(THEME_FILE).trim().equalsIgnoreCase("light");}
  catch(java.io.IOException ignored){}
  applyTheme(initialDark);
 }
 private static void applyTheme(boolean night){
  dark=night;
  PAPER=night?0xff1d1e23:0xfffafafa; INK=night?0xfff1f1f4:0xff202127;
  MUTE=night?0xffb2b3bc:0xff63646b; BLUE=night?0xff91b5ff:0xff275ccd;
  SOFT=night?0xff273754:0xffe6eeff; FIELD=night?0xff27282e:0xffeeeeF1;
  LINE=night?0xff36373e:0xffddddE2; HOVER=night?0xff383b46:0xffdee5f5;
  PRIMARY_HOVER=night?0xffbad1ff:0xff1946ad;
 }
 private void toggleTheme(){
  applyTheme(!dark);
  for(var child:children())if(child instanceof EditBox edit)edit.setTextColor(INK);
  updateSearchHint();
  try{Files.createDirectories(THEME_FILE.getParent());Files.writeString(THEME_FILE,dark?"dark":"light");}
  catch(java.io.IOException ex){message="主题已切换，但无法保存设置";}
 }
 private void updateSearchHint(){search.setHint(Component.literal("搜索名称或资源 ID").withColor(MUTE&0xffffff));}
 static final String[] AXES={"X","Y","Z","偏","俯","滚","缩放","FOV"};
 static final List<String> CURVES=List.of("linear","smooth","in","out","cut");
 Academy.Practice practice;
 int captures,picks;
 Scene s; int row,first,zoom=1,rail,side,right,lines,listSize,w,h; long t,start; float ui;
 Key drag,clip;boolean playing,advanced,scrub,free,aiOpen;
 AgentScreen agent;
 final List<AbstractWidget> agentWidgets=new ArrayList<>();
 final StudioBar bar=new StudioBar();
 final ViewCompass compass=new ViewCompass();
 final StudioWindows windows=new StudioWindows();
 boolean hidden;
 int objectFirst;
 StudioWindows.Pane focusPane,bodyFocus,bodyDrag;
 Track physicsTarget;
 Scene panelScene;
 String savedStatus="";
 long nextStatus;
 String message="拖动菱形调整关键帧时间",curve="smooth";
 EditBox project,resource,search;EditBox[] fields=new EditBox[11];
 List<AbstractWidget> extras=new ArrayList<>();
 Button interp,play,view;
 ResourcePicker picker;
 final Journal journal;
 final ProjectPreviews previews=new ProjectPreviews();
 private boolean openingConfirmation;
 final Set<Key> selected=new HashSet<>();
 boolean played,exported;
 Studio(Scene scene,String name,boolean existing){super(Component.literal("雪羽工作室"));s=scene;journal=new Journal(this,name,existing);}
 Font fontForPanel(){return font;}
 Track track(){return s.tracks.get(row);}
 interface Action{void run()throws Exception;}
 final Action undo=()->{},redo=()->{};
 void run(Action action){
  if(action==undo||action==redo){journal.history(action==undo);return;}
  var before=journal.state();
  try{action.run();journal.commit(before);}
  catch(Exception ex){journal.restore(before);error(ex);}
 }
 void error(Exception ex){message="操作未完成："+(ex instanceof NumberFormatException?"请输入有效数字":ex instanceof java.io.IOException?"读写失败，请检查路径与权限":Objects.toString(ex.getMessage(),"请检查输入"));}
 void confirm(String question,Action yes){
  openingConfirmation=true;
  try{minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(ok->{minecraft.setScreen(this);if(ok)run(yes);},Component.literal(question),Component.literal("工程："+project.getValue())));}
  finally{openingConfirmation=false;}
 }
 void leave(Screen next){
  if(practice!=null){practice.exit(this);return;}
  if(!journal.dirty()){finishExit(next,true);return;}
  openingConfirmation=true;
  try{minecraft.setScreen(new Screen(Component.literal("工程尚未保存")){
   protected void init(){
    String[] labels={"保存并返回","不保存返回","取消"};
    for(int i=0;i<3;i++){
     int choice=i;
     addRenderableWidget(Button.builder(Component.literal(labels[i]),b->{
      onClose();
      if(choice==1)finishExit(next,false);
      if(choice==0)try{requestWrite(()->{save();finishExit(next,true);});}catch(Exception e){error(e);}
     }).bounds(width/2-150+i*102,height/2,96,20).build());
    }
   }
   public void render(GuiGraphics g,int x,int y,float partial){super.render(g,x,y,partial);g.drawCenteredString(font,title,width/2,height/2-26,0xffffffff);}
   public void onClose(){minecraft.setScreen(Studio.this);}
  });}finally{openingConfirmation=false;}
 }
 void finishExit(Screen next,boolean capture){
  if(capture)previews.capture(journal.file);
  playing=false;BlockMask.clear();Playback.stop();openingConfirmation=true;
  try{minecraft.setScreen(next==null?new Home():next);}finally{openingConfirmation=false;}
 }
 public void onClose(){leave(null);}
 boolean replaceAppearance(String kind,String id,String texture){
  var before=journal.state();
  try{
   var a=track();
   if(!a.kind.equals("player")||a.locked)throw new IllegalArgumentException("请选择未锁定的玩家轨道");
   a.appearanceKind=kind;a.appearance=id;a.texture=kind.equals("geo")?texture:"";
   checkAppearance(a);locate(t);journal.commit(before);
   message=kind.isEmpty()?"已恢复角色原始外观":"已替换外观，保留玩家身份";return true;
  }catch(Exception e){journal.restore(before);error(e);return false;}
 }
 void checkAppearance(Track a){
  if(!a.kind.equals("player"))return;
  if(a.id.startsWith("snowgirl_local:"))requireResource(a.id);
  if(a.appearanceKind.isEmpty())return;
  requireResource(a.appearance);
  if(a.appearanceKind.equals("geo"))requireResource(a.texture);
 }
 void requireResource(String id){
  if(minecraft.getResourceManager().getResource(ResourceLocation.parse(id)).isEmpty())throw new IllegalArgumentException("缺失外观资源："+id);
 }
 boolean placeAsset(String kind,String id,String title){
  Key k=new Key();k.t=t;k.y=2;k.z=kind.equals("camera")?-2:4;
  var before=journal.state();
  try{
   addTrack(kind,id,title,k);journal.commit(before);
   message="已添加："+track().name;return true;
  }catch(Exception e){journal.restore(before);error(e);return false;}
 }
 void requestSave(boolean pack)throws Exception{
  requestWrite(pack?this::export:this::save);
 }
 void requestWrite(Action write)throws Exception{
  if(practice!=null){write.run();return;}
  Path target=file();Projects.check(target);
  boolean exists=Files.exists(target);
  if(!name().equals(journal.name)){
   if(exists)throw new IllegalArgumentException("另存为需要未使用的工程名");
   write.run();return;
  }
  if(exists?(journal.saved==null||!JSON.toJson(Projects.read(target)).equals(journal.saved)):journal.saved!=null)
   confirm("磁盘工程已变化，确认写入当前版本？",write);
  else write.run();
 }
 void label(GuiGraphics g,String text,int x,int y,int c){StudioFont.text(g,font,text,x,y,c,false);}
 void tile(GuiGraphics g,int x,int y,int width,int height,int c){StudioFont.rounded(g,x,y,width,height,c);}
 Button button(int x,int y,int size,String name,Action action){return button(x,y,size,name,false,action);}
 Button button(int x,int y,int size,String name,boolean primary,Action action){
  return addRenderableWidget(new UiMotion.Control(x,y,size,19,name,b->run(action)){
   void draw(GuiGraphics g){
    String title=font.plainSubstrByWidth(getMessage().getString(),getWidth()-4);
    tile(g,getX(),getY(),getWidth(),19,primary?tint(BLUE,PRIMARY_HOVER):tint(FIELD,HOVER));
    label(g,title,getX()+(getWidth()-font.width(title))/2,getY()+5,primary?PAPER:!active?MUTE:tint(INK,BLUE));
   }
  });
 }
 EditBox box(int x,int y,int size,String name,String value){
  EditBox b=addRenderableWidget(new EditBox(font,x,y,size,19,Component.literal(name)){
   public void renderWidget(GuiGraphics g,int mx,int my,float f){
    int left=getX()-4,top=getY()-5;
    if(isFocused())tile(g,left-1,top-1,getWidth()+10,21,BLUE);
    tile(g,left,top,getWidth()+8,19,FIELD);
    if(isFocused())StudioFont.edit(g,this,getValue(),INK);
    else {boolean hint=getValue().isEmpty()&&this==search;label(g,font.plainSubstrByWidth(hint?"搜索名称或资源 ID":getValue(),getWidth()),getX(),getY(),hint?MUTE:INK);}
   }
  });
  b.setBordered(false);b.setX(x+4);b.setY(y+5);b.setWidth(size-8);b.setHeight(12);b.setTextColor(INK);b.setMaxLength(512);b.setValue(value);return b;
 }
 Path root(){return practice==null?minecraft.gameDirectory.toPath():practice.root();}
 String name(){String n=project.getValue().strip();if(!n.matches("[\\p{IsHan}A-Za-z0-9_-]{1,48}")||n.equals(".")||n.equals(".."))throw new IllegalArgumentException("工程名使用汉字、字母、数字、下划线或短横线");return n;}
 Path file(){return practice==null?journal.file.resolveSibling(name()+".json"):root().resolve("snowgirl/"+name()+".json");}
 String exportId(){String id=java.text.Normalizer.normalize(name(),java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+","_").replaceAll("^[_-]+|[_-]+$","");if(!name().chars().allMatch(c->c<128)){
   String suffix=UUID.nameUUIDFromBytes(name().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
   return (id.isEmpty()?"scene":id)+"_"+suffix;
  }
  return id.isEmpty()?"scene":id;}
 void save()throws Exception{journal.save();message="已保存："+file().getFileName();}
 void paste(boolean mirror){if(clip==null)throw new IllegalArgumentException("请先复制姿态");Key k=clip.copy();k.t=t;if(mirror){k.x=-k.x;k.yaw=-k.yaw;k.roll=-k.roll;}track().put(k);locate(t);}
 void mix(float delta){var b=track();if(b.layer==0)throw new IllegalArgumentException("请选择导入的骨骼轨道");float weight=Math.clamp(b.weight+delta,0f,1f);boolean mode=delta==0?!b.override:b.override;
  for(var a:s.tracks)if(a.layer==b.layer&&a.target.equals(b.target)){a.weight=weight;a.override=mode;}message="第 "+b.layer+" 层 "+(mode?"覆盖":"叠加")+" 权重 "+Math.round(weight*100)+"%";}
 void copyAsset(Path dir,String asset)throws Exception{
  var id=ResourceLocation.parse(asset);Path out=dir.resolve("assets").resolve(id.getNamespace()).resolve(id.getPath()).normalize();if(!out.startsWith(dir.resolve("assets").normalize()))throw new IllegalArgumentException("资源路径错误");Files.createDirectories(out.getParent());try(var in=minecraft.getResourceManager().open(id)){Files.copy(in,out,StandardCopyOption.REPLACE_EXISTING);}
 }
 void export()throws Exception{
  for(var a:s.tracks){if(a.kind.equals("bone")||a.kind.equals("camera"))continue;var id=ResourceLocation.parse(a.id);
   checkAppearance(a);
   if(!switch(a.kind){case "entity"->BuiltInRegistries.ENTITY_TYPE.containsKey(id);case "item"->BuiltInRegistries.ITEM.containsKey(id);case "block"->BuiltInRegistries.BLOCK.containsKey(id);case "player"->true;case "glb"->minecraft.getResourceManager().getResource(id).isPresent();case "geo"->minecraft.getResourceManager().getResource(id).isPresent()&&minecraft.getResourceManager().getResource(ResourceLocation.parse(a.texture)).isPresent();default->false;})throw new IllegalArgumentException("缺失资源："+a.id);
  }
  save();String id=exportId();Path dir=root().resolve("resourcepacks/Snowgirl_"+name());Files.createDirectories(dir.resolve("assets/snowgirl/cine"));Files.writeString(dir.resolve("pack.mcmeta"),"{\"pack\":{\"pack_format\":34,\"description\":\"雪羽 · "+name()+"\"}}");Files.copy(file(),dir.resolve("assets/snowgirl/cine/"+id+".json"),StandardCopyOption.REPLACE_EXISTING);Path sources=dir.resolve("sources");Set<String> copied=new HashSet<>();
  for(var a:s.tracks){
   if(a.kind.equals("player")){
    if(a.id.startsWith("snowgirl_local:"))copyAsset(dir,a.id);
    if(!a.appearanceKind.isEmpty()&&!a.appearance.startsWith("minecraft:textures/entity/player/"))copyAsset(dir,a.appearance);
    if(a.appearanceKind.equals("geo"))copyAsset(dir,a.texture);
   }
   if(a.kind.equals("glb"))copyAsset(dir,a.id);if(a.kind.equals("geo")){copyAsset(dir,a.id);copyAsset(dir,a.texture);}if(!a.source.isEmpty()&&copied.add(a.source)){Path src=Motion.path(root(),a.source);Files.createDirectories(sources);Files.copy(src,sources.resolve(a.source),StandardCopyOption.REPLACE_EXISTING);}}
  exported=true;message=practice!=null?"已导出至练习目录 · 未启用资源包":"启用资源包后 /cine play snowgirl:"+exportId();
 }
 void preview(){
  Playback.preview(s);locate(t);
  if(eye==null){
   eye=new Key();free=true;stageView.align(eye);
   var bounds=StageView.backdropBounds(s,t);
   if(bounds!=null){
    cx=(bounds.minX+bounds.maxX)*.5;cy=(bounds.minY+bounds.maxY)*.5;cz=(bounds.minZ+bounds.maxZ)*.5;
    // 俯视下时间轴占去下方约四分之一，立面视图同样保留物体底边。
    double reach=Math.max(bounds.maxX-cx,Math.max(bounds.maxY-cy,bounds.maxZ-cz));
    distance=Math.max(distance,reach*2.35/Math.tan(Math.toRadians(eye.fov)*.5));
   }else for(var a:s.tracks){var k=a.at(t);distance=Math.max(distance,2.6*Math.max(Math.abs(k.x)*height/width,Math.abs(k.z)));}
   targetDistance=distance=Math.min(distance,2048);
  }
  if(free)orbit();
 }
 void locate(long pos){
  playing=false;t=Math.clamp(pos,0L,s.editableLength());
  if(!Playback.active()){Playback.preview(s);if(free)Playback.editorView(eye);}
  Playback.pause();Playback.seek(t);
  if(t<start||t>start+span())center();
  var k=track().at(t);float[] data=StageView.properties(k);
  for(int i=0;i<fields.length;i++)fields[i].setValue(Float.toString(data[i]));curve=k.curve;
 }
 void toggle(){
  if(playing){Playback.pause();t=Playback.time();playing=false;return;}
  if(t>=s.length)locate(0);
  if(!Playback.active())preview();
  Playback.resume();
  playing=played=true;
 }
 void insert(){
  float[] v=new float[fields.length];for(int i=0;i<fields.length;i++)v[i]=Float.parseFloat(fields[i].getValue());
  var k=track().at(t).copy();k.t=t;StageView.properties(k,v);k.curve=curve;
  if(!Float.isFinite(k.x+k.y+k.z+k.yaw+k.pitch+k.roll+k.scale+k.fov+k.scaleX+k.scaleY+k.scaleZ)||k.scaleX<=0||k.scaleY<=0||k.scaleZ<=0||k.scale<=0||k.fov<1||k.fov>175)throw new IllegalArgumentException("数值越界");
  if(objects.chosen.size()>1&&objects.chosen.contains(track())){
   new ObjectTransform(s,objects.chosen,t,true).write(track(),k);
  }else track().put(k);
  locate(t);message="已写入第 "+t+" 刻";
 }
 void addTrack(String kind,String id,String title,Key k){
  var a=new Track();a.kind=kind;
  if(!kind.equals("camera")&&!kind.equals("bone"))a.objectKind=kind.equals("block")?"display":"entity";
  String[] v=id.strip().split("\\s+",2);
  if(!kind.equals("camera"))a.id=ResourceLocation.parse(v[0]).toString();
  if(kind.equals("geo")){
   if(v.length!=2)throw new IllegalArgumentException("请选择模型贴图");
   a.texture=ResourceLocation.parse(v[1]).toString();
  }
  Set<String> used=new HashSet<>();
  for(var existing:s.tracks){used.add(existing.name);used.add(title(existing));}
  a.name=title;
  for(int n=2;used.contains(a.name);n++)a.name=title+" "+n;
  a.put(k);s.tracks.add(a);row=s.tracks.size()-1;first=Math.max(0,row-lines+1);
  search.setValue("");selected.clear();objects.single(a);locate(t);
 }
 void removeTrack(){
  objects.delete(List.of(track()));
 }
 Key eye;boolean flying;
 StageView stageView=StageView.TOP;
 float orbitYaw=StageView.PERSPECTIVE.yaw,orbitPitch=StageView.PERSPECTIVE.pitch;
 double cx,cy=1,cz,distance=18,targetDistance=18,vx,vy,vz;
 long lastMove;
 float halfHeight(){return (float)(distance*Math.tan(Math.toRadians(eye.fov)*.5));}
 void orbit(){
  // 正交缩放只改变画幅，避免滚轮推近时穿过建筑。
  double depth=stageView==StageView.PERSPECTIVE?distance:Math.min(40,minecraft.options.getEffectiveRenderDistance()*8);
  double a=Math.toRadians(eye.yaw),b=Math.toRadians(eye.pitch);
  eye.x=(float)(cx+depth*Math.sin(a)*Math.cos(b));eye.y=(float)(cy+depth*Math.sin(b));eye.z=(float)(cz-depth*Math.cos(a)*Math.cos(b));
  Playback.editorView(eye);
 }
 void setStageView(StageView next){
  stopMoving();stageView=next;next.align(eye);
  if(next==StageView.PERSPECTIVE){eye.yaw=orbitYaw;eye.pitch=orbitPitch;}
  orbit();viewHint();
 }
 void viewHint(){
  message=stageView==StageView.PERSPECTIVE?"透视 · 右键环绕 · WASD 移动 · 空格 / Shift 升降 · 滚轮缩放 · K 写入镜头":
    stageView.title+"正交 · 右键平移 · 滚轮缩放 · 点击右上角坐标轴切换视图";
 }
 void stopMoving(){moving.clear();vx=vy=vz=0;lastMove=0;}
 final Set<Integer> moving=new HashSet<>();
 void camera(){
  if(!track().kind.equals("camera"))throw new IllegalArgumentException("请选择镜头轨道");
  if(free&&stageView!=StageView.PERSPECTIVE){message="正交视图仅用于编辑 · 请先切到透视再按 K 捕获机位";return;}
  Key k=free?eye.copy():Playback.currentView();k.t=t;track().target="";track().put(k);Playback.editorView(null);free=false;locate(t);captures++;message="已捕获机位 · "+t+"t";
 }
 void changeView(){
  locate(playing?Playback.time():t);free=!free;
  stopMoving();
  if(free){orbit();viewHint();}else{Playback.editorView(null);message="镜头预览";}
 }
 int held(int k){return moving.contains(k)?1:0;}
 void fly(){
  if(!minecraft.isWindowActive()||minecraft.screen!=this||objects.hasMenu()||getFocused() instanceof EditBox||bodyFocus!=null&&bodyFocus.content!=null&&bodyFocus.content.typing()){stopMoving();return;}
  long now=System.nanoTime();double dt=lastMove==0?0:Math.min(.1,(now-lastMove)*1e-9);lastMove=now;
  double yaw=Math.toRadians(eye.yaw),f=held(87)-held(83),r=held(68)-held(65),u=held(32)-Math.max(held(340),held(344));
  if(stageView==StageView.SIDE||stageView==StageView.FRONT){u=f;f=0;}
  double speed=(stageView==StageView.PERSPECTIVE?5:halfHeight()*.85)/Math.max(1,Math.sqrt(f*f+r*r+u*u)),alpha=1-Math.exp(-12*dt);
  vx+=((-Math.sin(yaw)*f-Math.cos(yaw)*r)*speed-vx)*alpha;
  vz+=((Math.cos(yaw)*f-Math.sin(yaw)*r)*speed-vz)*alpha;vy+=(u*speed-vy)*alpha;
  cx+=vx*dt;cy+=vy*dt;cz+=vz*dt;distance+=(targetDistance-distance)*alpha;orbit();
 }
 boolean transition;
 final List<Button> lensButtons=new ArrayList<>();
 final List<String> views=List.of("restore","first","back","front","free"),curves=List.of("smooth","linear","in","out");
 long exitTicks(){return s.returnTick<0?0:s.length-s.returnTick;}
 void capture(boolean end){
  if(!track().kind.equals("camera"))throw new IllegalArgumentException("请选择镜头轨道");
  long tick=end?s.editableLength():0;track().target="";Key captured=Playback.capturedKey(tick);captured.t=tick;track().put(captured);
  if(end)s.returnTick=-1;else s.enterTicks=0;
  locate(tick);message="已写入进入编辑器前的机位，当前端改为硬切";
 }
 void lensPanel(){
  lensButtons.clear();
  Action[] actions={()->s.enterTicks=Math.max(0,s.enterTicks-1),()->s.enterTicks=Math.min(s.length-exitTicks(),s.enterTicks+1),
   ()->s.enterCurve=curves.get((curves.indexOf(s.enterCurve)+1)%4),()->capture(false),
   ()->s.returnTick=exitTicks()<=1?-1:s.returnTick+1,()->s.returnTick=Math.max(s.enterTicks,s.length-exitTicks()-1),
   ()->s.exitCurve=curves.get((curves.indexOf(s.exitCurve)+1)%4),()->capture(true),
   ()->s.endView=views.get((views.indexOf(s.endView)+1)%5),()->s.followView=!s.followView,()->s.avoidWalls=!s.avoidWalls};
  int[] offsets={0,28,57,137,0,28,57,137,0,109,180},sizes={25,25,77,109,25,25,77,109,106,68,66};
  for(int i=0;i<actions.length;i++){
   Action a=actions[i];lensButtons.add(button(30+offsets[i],89+i/4*24,sizes[i],"",()->{a.run();s.check();refreshLens();locate(t);}));
  }
  refreshLens();
 }
 void refreshLens(){
  var labels=List.of("平滑","线性","加速","减速");
  String[] texts={"-","+","入 "+s.enterTicks+"t "+(s.enterTicks==0?"硬切":labels.get(curves.indexOf(s.enterCurve))),"捕获为起点","-","+","出 "+exitTicks()+"t "+(exitTicks()==0?"硬切":labels.get(curves.indexOf(s.exitCurve))),"捕获为终点","结束："+List.of("恢复原视角","第一人称","第三人称背面","第三人称正面","恢复自由视角").get(views.indexOf(s.endView)),"追踪："+(s.followView?"开":"关"),"避障："+(s.avoidWalls?"开":"关")};
  for(int i=0;i<texts.length;i++){var b=lensButtons.get(i);b.visible=transition;b.setMessage(Component.literal(texts[i]));}
 }
 void panels(){
  refreshLens();
  extras.forEach(b->b.visible=advanced);
  setFocused(null);
 }
 void openAgent(){
  if(agent==null)agent=new AgentScreen(this);
  windows.ai.widgets.clear();aiOpen=windows.ai.open=true;agent.attach(this);agent.initSidebar(this,5,28,windows.ai.width-10,windows.ai.height-5);
 }
 void clearAgentWidgets(){agentWidgets.forEach(this::removeWidget);agentWidgets.clear();}
 void addAgentWidget(AbstractWidget widget){agentWidgets.add(widget);addRenderableWidget(widget);}
 void closeAgent(){
  if(agent!=null&&agent.previewing())agent.stopPreview();
  aiOpen=windows.ai.open=false;windows.save();
  if(agent!=null){
   agent.detach();agent.clearSecret();
   windows.ai.widgets.addAll(agentWidgets);clearAgentWidgets();
  }
  setFocused(null);
 }
 void collect(StudioWindows.Pane pane,int start){
  for(int i=start;i<children().size();i++)if(children().get(i) instanceof AbstractWidget widget)pane.widgets.add(widget);
 }
 void assets(){
  if(agent!=null&&agent.previewing())agent.stopPreview();
  if(playing)locate(t);
  if(windows.assets.open&&picker!=null&&picker.appearance())panel(windows.assets);
  showPanel(windows.assets);
  bodyFocus=windows.assets;
 }
 void clearPanelFocus(){
  if(bodyFocus!=null&&bodyFocus.content!=null)bodyFocus.content.blur();
  bodyFocus=null;focusPane=null;setFocused(null);
 }
 void attachPanel(StudioWindows.Pane a){
  if(a==bodyDrag)bodyDrag=null;
  if(a==bodyFocus)clearPanelFocus();
  a.detach();
  a.content=switch(a.id){
   case "assets"->{if(picker==null)picker=new ResourcePicker(this);yield picker;}
   case "curves"->new CurveScreen(this);
   case "physics"->{physicsTarget=track();yield new PhysicsScreen(this);}
   case "effects"->new EffectsScreen(this);
   case "bones"->new AssetScreen(this);
   case "record"->new ClipScreen(this);
   default->throw new IllegalArgumentException(a.id);
  };
  a.content.init(minecraft,a.width,a.height-StudioWindows.Pane.TITLE);
 }
 void syncPanels(){
  for(var a:windows.panels)if(a.open&&(a.content==null||panelScene!=s||a==windows.physics&&physicsTarget!=track()))attachPanel(a);
  panelScene=s;
 }
 void closePanel(StudioPanel content){
  for(var a:windows.panels)if(a.content==content){panel(a);return;}
 }
 void showPanel(StudioWindows.Pane a){
  clearPanelFocus();if(!a.open)a.detach();
  a.open=true;a.fold=false;windows.fit(a);windows.front(a);
  if(a==windows.ai)openAgent();else syncPanels();
  windows.save();
 }
 void panel(StudioWindows.Pane pane){
  if(!pane.open){showPanel(pane);return;}
  clearPanelFocus();
  if(pane==windows.ai){closeAgent();return;}
  if(bodyDrag==pane)bodyDrag=null;
  pane.open=false;
  if(pane.content!=null)pane.content.blur();
  if(pane.content instanceof ResourcePicker resources)resources.cancelPending();
  windows.save();
 }
 void dispatch(String id){
  switch(id){
   case "back"->leave(new Home());
   case "objects"->panel(windows.objects);
   case "properties"->panel(windows.properties);
   case "timeline"->panel(windows.time);
   case "assets"->{if(windows.assets.open&&!windows.assets.fold)panel(windows.assets);else assets();}
   case "camera"->run(this::changeView);
   case "curves"->panel(windows.curves);
   case "effects"->panel(windows.effects);
   case "bones"->panel(windows.bones);
   case "logic"->minecraft.setScreen(new LogicScreen(this));
   case "physics"->panel(windows.physics);
   case "record"->panel(windows.record);
   case "world","live"->FieldTools.enter(this,id.equals("live"));
   case "building"->minecraft.setScreen(new BuildingScreen(this));
   case "backdrop"->minecraft.setScreen(new BackdropScreen(this));
   case "undo"->run(undo);
   case "redo"->run(redo);
   case "layout"->panel(windows.tools);
   case "hide"->hidden=true;
   case "theme"->toggleTheme();
   case "fonts"->minecraft.setScreen(new FontSettingsScreen(this));
   case "save"->run(()->requestSave(false));
   case "export"->minecraft.setScreen(new MovieOptionsScreen(this,this));
   case "ai"->{if(practice!=null)practice.replay(this);else panel(windows.ai);}
  }
 }
 protected void init(){
  font=StudioFont.current(minecraft);
  ui=Math.min(width/1100f,height/680f);w=(int)(width/ui);h=(int)(height/ui);
  clearPanelFocus();bodyDrag=null;
  windows.init(w,h,false);
  side=154;right=windows.time.width-8;rail=0;lines=4;listSize=7;
  extras.clear();agentWidgets.clear();
  int mark=children().size();
  search=box(10,36,134,"搜索",search==null?"":search.getValue());updateSearchHint();
  button(10,246,134,"＋ 添加素材",true,this::assets);
  collect(windows.objects,mark);mark=children().size();
  project=box(10,35,167,"工程名",project==null?journal.name:project.getValue());
  button(181,35,50,"另存为",()->requestSave(false));
  button(235,35,65,"重置布局",()->{if(aiOpen)closeAgent();windows.init(w,h,true);rebuildWidgets();});
  resource=box(30,135,242,"动作文件名 / 骨骼映射",resource==null?"":resource.getValue());
  extras.add(resource);
  view=button(10,61,68,"镜头预览",this::changeView);
  button(81,61,58,"对象",()->minecraft.setScreen(new ObjectScreen(this)));
  button(142,61,76,"高级工具",()->{transition=false;advanced=true;panels();});
  button(221,61,79,"镜头衔接",()->{advanced=false;transition=true;panels();});
  advanced=!transition;
  lensPanel();
  String[] names={"选曲","动作","权重-","权重+","层模式","复制","粘贴","镜像","机位","删轨"};
  Action[] actions={()->{resource.setValue(Motion.next(root(),resource.getValue()));message="在动作文件名后追加 源骨=目标骨，点动作";},()->{int layer=Motion.load(s,track(),resource.getValue(),root(),t);first=Math.max(0,s.tracks.size()-lines);locate(t);message="已导入第 "+layer+" 层";},()->mix(-.1f),()->mix(.1f),()->mix(0),()->{clip=track().at(t).copy();message="已复制当前轨姿态";},()->paste(false),()->paste(true),this::camera,this::removeTrack};
  for(int i=0;i<10;i++)extras.add(button(30+i%5*49,89+i/5*23,46,names[i],actions[i]));
  collect(windows.tools,mark);mark=children().size();
  int w=windows.properties.width,x=12,size=w-24,col=(size+3)/3;
  button(w-48,34,36,"重置",()->locate(t));
  appearanceButton=button(w-105,34,53,"换外观",()->{
   if(playing)locate(t);
   if(picker==null)picker=new ResourcePicker(this);
   if(windows.assets.open)panel(windows.assets);
   windows.assets.detach();picker.openAppearance();showPanel(windows.assets);bodyFocus=windows.assets;
  });
  for(int i=0;i<6;i++)fields[i]=box(x+i%3*col+10,88+i/3*29,col-14,AXES[i],"");
  for(int i=0;i<3;i++)fields[i+8]=box(x+i*col+16,146,col-20,"缩放"+AXES[i],"");
  fields[6]=box(x,191,size/4,"缩放","");fields[7]=box(x+size/4+5,191,size/4,"FOV","");
  interp=button(x+size/2+10,191,size/2-10,"平滑",()->curve=CURVES.get((CURVES.indexOf(curve)+1)%CURVES.size()));
  button(x,241,size-49,"写入关键帧",true,this::insert);button(w-56,241,44,"删帧",()->{if(track().keys.size()>1)track().keys.removeIf(k->k.t==t);locate(t);});
  autoButton=button(x,216,size/2-2,"",()->auto=!auto);
  button(x+size/2+2,216,size/2-2,"对象详情",()->minecraft.setScreen(new ObjectScreen(this)));
  collect(windows.properties,mark);mark=children().size();
  w=windows.time.width;
  button(w/2-64,rail+6,36,"开头",()->locate(0));play=button(w/2-23,rail+6,46,"播放",true,this::toggle);button(w/2+28,rail+6,36,"结尾",()->locate(s.editableLength()));
  button(w-139,rail+6,22,"-",()->{zoom=Math.max(1,zoom/2);center();});button(w-73,rail+6,22,"+",()->{zoom=Math.min(16,zoom*2);center();});
  button(9,rail+33,34,"锁轨",()->track().locked=!track().locked);
  button(46,rail+33,34,"分组",timeline::group);
  button(83,rail+33,34,"×½",()->timeline.retime(.5f));button(120,rail+33,34,"×2",()->timeline.retime(2));
  button(w/2+70,rail+6,30,"上帧",()->jump(-1));button(w/2+104,rail+6,30,"下帧",()->jump(1));
  collect(windows.time,mark);
  panels();
  if(windows.ai.open&&practice==null)openAgent();else windows.ai.open=false;
  if(aiOpen&&agent!=null&&agent.previewing())agent.stopPreview();else preview();
  syncPanels();
 }
 public boolean isPauseScreen(){return false;}
 public void removed(){objects.cancel();rightTarget=null;stopMoving();flying=false;if(!openingConfirmation)try{journal.backup();}catch(Exception ex){error(ex);}}
 public void tick(){
  if(!objects.dragging()&&drag==null&&journal.countdown>0&&--journal.countdown==0)try{journal.backup();}catch(Exception ex){error(ex);journal.countdown=200;}
  if(practice!=null&&!objects.dragging()&&drag==null&&!scrub)practice.check(this);

  syncPanels();
  for(var a:windows.panels)if(a.open&&a.content!=null)a.content.tick();
  if(aiOpen&&agent!=null)agent.tick();
 }
 public void renderBackground(GuiGraphics g,int x,int y,float f){}
 int timelineLeft(){return side+16;}
 int timelineRight(){return right-16;}
 double timelineWidth(){return Math.max(1,timelineRight()-timelineLeft());}
 long end(){return s.editableLength();}
 long span(){return Math.ceilDiv(end(),(long)zoom);}
 void center(){start=Math.clamp(t-span()/2,0,Math.max(0,end()-span()));}
 int px(long v){return timelineLeft()+(int)Math.round(timelineWidth()*((double)(v-start)/span()));}
 long tickAt(double x){return start+Math.clamp(Math.round((x-timelineLeft())*span()/timelineWidth()),0L,Math.min(span(),end()-start));}
 int color(Track a){return a.kind.equals("camera")?(dark?0xffc6acff:0xff653bc3):BLUE;}
 String title(Track a){return (a.locked?"锁 · ":"")+(a.group.isEmpty()?"":a.group+" · ")+(a.id.equals("minecraft:blue_ice")&&a.name.matches("block-?\\d+")?"蓝冰":a.name.equals("Camera")?"主摄像机":a.name);}
 void diamond(GuiGraphics g,int x,int y,int c){for(int i=-4;i<=4;i++){int d=4-Math.abs(i);g.fill(x-d,y+i,x+d+1,y+i+1,c);}}
 List<Track> matches(){String q=search.getValue().toLowerCase(Locale.ROOT);return s.tracks.stream().filter(a->(title(a)+a.name+a.id).toLowerCase(Locale.ROOT).contains(q)).toList();}
 void sidebar(GuiGraphics g,int mx,int my){
  objects.controls(g,mx,my);
   var list=matches();int offset=Math.min(objectFirst,Math.max(0,list.size()-listSize));
   for(int i=0;i<listSize&&i+offset<list.size();i++){
    Track a=list.get(i+offset);int y=59+22*i;boolean picked=objects.highlight(a);
    if(picked)tile(g,8,y,side-16,20,SOFT);
    diamond(g,19,y+10,color(a));
    String badges=(a.sceneGroup.isEmpty()?"":"组")+(a.linkId.isEmpty()?"":"联");
    int badgeWidth=badges.isEmpty()?0:font.width(badges)+5;
    label(g,font.plainSubstrByWidth(title(a),side-44-badgeWidth),32,y+6,picked?BLUE:INK);
    if(!badges.isEmpty())label(g,badges,side-10-badgeWidth,y+6,BLUE);
   }
   g.fill(10,214,side-10,215,LINE);
 }
 void timeline(GuiGraphics g){
  int w=windows.time.width,h=windows.time.height;
  label(g,String.format(Locale.ROOT,"%.2f s  /  %.2f s",t/20d,s.length/20d),71,rail+11,BLUE);
  label(g,zoom+" x",w-112,rail+11,BLUE);
  g.fill(7,rail+31,w-7,rail+51,FIELD);
  int n=Math.min(10,Math.max(1,(int)(timelineWidth()/50)));
  for(int i=0;i<=n;i++){
   long tick=start+Math.round((double)span()*i/n);int x=px(tick);
   g.fill(x,rail+46,x+1,h-18,LINE);label(g,tick%20==0?tick/20+"s":tick+"t",x-7,rail+35,MUTE);
  }
  for(int i=first;i<Math.min(first+lines,s.tracks.size());i++){
   Track a=s.tracks.get(i);int y=rail+51+21*(i-first),c=color(a);
   g.fill(side,y+2,right-1,y+20,a==track()?SOFT:FIELD);diamond(g,17,y+10,c);
   label(g,font.plainSubstrByWidth(title(a),side-76),28,y+6,c);label(g,a.keys.size()+" 帧",side-39,y+6,MUTE);
   g.fill(px(start),y+10,px(start+span()),y+11,a==track()?(dark?0xff5577a3:0xffb5ccff):LINE);
   for(Key k:a.keys)if(k.t>=start&&k.t<=start+span()){diamond(g,px(k.t),y+10,selected.contains(k)?0xffef852e:c);if(i==row&&k.t==t)g.fill(px(t)-1,y+9,px(t)+2,y+12,PAPER);}
  }
  if(t>=start&&t<=start+span()){
   g.fill(px(t),rail+45,px(t)+1,h-18,BLUE);String stamp=""+t;int d=font.width(stamp)/2;
   tile(g,px(t)-d-4,rail+32,d*2+9,14,BLUE);label(g,stamp,px(t)-d,rail+35,PAPER);
  }
  String shortcut=free&&stageView==StageView.PERSPECTIVE?"空格 / Shift  升降":"空格  播放 / 暂停";
  if(practice!=null)shortcut+="    F1  返回选课";
  int hintX=w-font.width(shortcut)-14;
  g.fill(8,h-18,w-8,h-17,LINE);label(g,font.plainSubstrByWidth(message,hintX-23),11,h-13,MUTE);label(g,shortcut,hintX,h-13,MUTE);
 }
 public void render(GuiGraphics g,int mx,int my,float f){
  if(playing){
   t=Playback.time();if(t>start+span())center();
   if(t>=s.length||!Playback.active()){playing=false;Playback.pause();}
  }
  if(free&&eye!=null&&Playback.observing())fly();
  if(aiOpen)agent.captureScene();
  if(hidden){
   if(my<=24){tile(g,width/2-54,2,108,20,FIELD);label(g,"恢复界面 · Tab",width/2-40,8,INK);}
   return;
  }
  g.pose().pushPose();g.pose().scale(ui,ui,1);
  mx=(int)(mx/ui);my=(int)(my/ui);
  marker(g);
  appearanceButton.visible=track().kind.equals("player");
  appearanceButton.active=appearanceButton.visible&&!track().locked;
  autoButton.setMessage(Component.literal(auto?"自动帧 · 开":"自动帧 · 关"));
  interp.setMessage(Component.literal(switch(curve){case "linear"->"线性";case "smooth"->"平滑";case "in"->"缓入";case "out"->"缓出";default->"切换";}+"  >"));
  view.setMessage(Component.literal(free?"镜头预览":"自由机位"));play.setMessage(Component.literal(playing?"暂停":"播放"));
  Set<String> ids=new HashSet<>();
  if(free)ids.add("camera");
  syncPanels();
  long now=net.minecraft.Util.getMillis();
  for(var a:windows.order){
   if(a.open)ids.add(a==windows.tools?"layout":a.id);
   if(!a.animate(now,a==windows.time)&&!a.open){
    if(a.content!=null)a.detach();
    if(a==windows.ai)a.widgets.clear();
   }
  }
  var hovered=windows.hit(mx,my);
  if(free&&Playback.observing())compass.draw(this,g,mx,my);
  for(var a:windows.order)if(a.visibleBottom>a.visibleTop){
   g.pose().pushPose();g.pose().translate(a.x,a.displayY(),0);g.pose().scale(a.scale,a.scale,1);
   boolean clip=a.visibleTop>0||a.visibleBottom<a.height&&!(a.fold&&a.visibleBottom==StudioWindows.Pane.TITLE);
   if(clip){g.flush();StudioFont.clip(g,-3,a.visibleTop==0?-2:a.visibleTop,a.width+3,a.visibleBottom==a.height?a.height+4:a.visibleBottom);}
   a.frame(this,g);
   if(a.visibleBottom>StudioWindows.Pane.TITLE){
    int u=a==hovered?(int)a.localX(mx):-100,v=a==hovered?(int)a.localY(my):-100;
    if(a==windows.objects)sidebar(g,u,v);
    if(a==windows.properties)properties(g);
    if(a==windows.time)timeline(g);
    if(a==windows.tools)gizmo(g);
    if(a==windows.ai)agent.renderSidebar(g,u,v,f);
    if(a.content!=null){
     g.pose().pushPose();g.pose().translate(0,StudioWindows.Pane.TITLE,0);
     StudioFont.clip(g,0,0,a.width,a.height-StudioWindows.Pane.TITLE);
     try{a.content.render(g,u,v-StudioWindows.Pane.TITLE,f);}
     finally{g.disableScissor();g.pose().popPose();}
    }
    for(var widget:a==windows.ai&&a.open?agentWidgets:a.widgets)widget.render(g,u,v,f);
   }
   g.flush();if(clip)g.disableScissor();g.pose().popPose();
  }
  if(now>=nextStatus){savedStatus=journal.dirty()?"未保存":"已保存";nextStatus=now+750;}
  bar.render(g,w,h,mx,my,dark,project.getValue(),savedStatus,objects.status(),ids,practice!=null);
  if(practice!=null)practice.render(this,g);
  objects.drawMenu(g,mx,my);
  g.pose().popPose();
 }
 void properties(GuiGraphics g){
   int w=windows.properties.width,x=12,size=w-24,col=(size+3)/3;
   label(g,font.plainSubstrByWidth(title(track()),appearanceButton.visible?71:121),x,39,INK);
   if(track().kind.equals("player")){
    boolean group=track().id.startsWith("snowgirl:trigger");
    int n=group?3:2;
    for(int i=0;i<n;i++){
     boolean active=i==0?track().id.startsWith("snowgirl:viewer"):i==1&&group;
     int px=x+i*size/n;
     tile(g,px,54,size/n-2,16,active?HOVER:FIELD);
     label(g,i==0?"观看者":i==1?"触发者":"预览×"+Playback.previewCount,px+4,58,active?BLUE:INK);
    }
   }else label(g,font.plainSubstrByWidth(track().id.isEmpty()?track().kind:track().id,size-18),x+17,57,MUTE);
   g.fill(x,72,w-12,73,LINE);label(g,"位置   /   X 横向   Y 纵深   Z 高度",x,76,MUTE);
   for(int i=0;i<6;i++)label(g,AXES[i],x+i%3*col,93+i/3*29,i<3?StageView.color(i,dark):INK);
   for(int i=0;i<3;i++)label(g,"S"+AXES[i],x+i*col,151,StageView.color(i,dark));
   label(g,"缩放",x,176,INK);label(g,"FOV",x+size/4+5,176,INK);label(g,"插值曲线",x+size/2+10,176,INK);
 }
 final Timeline timeline=new Timeline(this);
 final ObjectTools objects=new ObjectTools(this);
 static final int FREE_MOVE=70,SURFACE=FREE_MOVE,MOVE=71,ROTATE=82,SCALE=-2;
 static final int[] TOOLS={FREE_MOVE,MOVE,ROTATE,SCALE};
 static final String[] MODES={"F 自由贴面","G 轴移动","R 旋转","缩放"};
 static final String[] SCALES={"整体","X","Y","Z","XY","YZ","XZ"};
 int scaleMode;
 boolean auto=true;Button autoButton,appearanceButton;int tool=FREE_MOVE,axis;
 void jump(int dir){long n=dir>0?s.length:0;for(Key k:track().keys)if(dir>0&&k.t>t)n=Math.min(n,k.t);else if(dir<0&&k.t<t)n=Math.max(n,k.t);locate(n);}
 void gizmo(GuiGraphics g){
  int left=12;
  for(int i=0;i<7;i++){
   int size=i<4?56:21;
   boolean active=i<4?tool==TOOLS[i]:tool==MOVE&&axis==i-4||tool==SCALE&&SCALES[scaleMode].contains(AXES[i-4]);
   String name=i<4?MODES[i]:AXES[i-4];
   int accent=i<4?BLUE:StageView.color(i-4,dark);
   tile(g,left,168,size-2,15,active?accent:SOFT);
   label(g,name,left+(size-2-font.width(name))/2,171,active?PAPER:i<4?INK:accent);left+=size;
  }
  label(g,"Ctrl 吸附    K 捕获    Tab 隐藏 / 恢复界面",12,194,MUTE);
 }
 void marker(GuiGraphics g){
  if(playing)return;
  if(objects.chosen.isEmpty()){if(objects.highlight(track()))marker(g,track());}
  else for(Track a:objects.chosen)marker(g,a);
 }
 void marker(GuiGraphics g,Track a){
  var p=EditorViewport.marker(s,a);if(p==null)return;
  int x=Math.round((1+p.x)*width/(2*ui)),y=Math.round((1-p.y)*height/(2*ui));
  if(x<10||x>=w-10||y<10||y>=h-10)return;
  for(int dx:new int[]{-1,1})for(int dy:new int[]{-1,1}){
   int cx=x+8*dx,cy=y+8*dy;
   g.fill(cx,cy,cx-5*dx,cy-dy,0xffffb347);g.fill(cx,cy,cx-dx,cy-5*dy,0xffffb347);
  }
 }
 void chooseTool(int value){
  tool=value;message=switch(tool){case FREE_MOVE->"拖到最近的方块或模型表面";case MOVE->"拖动沿 "+AXES[axis]+" 轴移动";case ROTATE->"拖动轨迹球旋转 · 绕圈翻滚";default->"左右拖动调整"+SCALES[scaleMode]+"缩放 · 右键选择缩放轴";};
 }
 void chooseAxis(int i){axis=i;if(tool==SCALE)scaleMode=i+1;chooseTool(tool==SCALE?SCALE:MOVE);}
 EditorViewport.Hit trace(double x,double y,Set<Track> exclude){
  double u=x*ui/width,v=y*ui/height;
  var hit=EditorViewport.traceExcept(s,u,v,exclude,pos->BlockMask.hidden(minecraft.level,pos.getX(),pos.getY(),pos.getZ()));
  return free&&!hidden&&exclude.isEmpty()&&Playback.active()?CinemaCamera.pick(this,u,v,hit):hit;
 }
 Track rightTarget;
 double rightX,rightY;
 public boolean keyReleased(int key,int scan,int mods){moving.remove(key);return super.keyReleased(key,scan,mods);}
 public boolean charTyped(char c,int mods){
  if(bodyFocus!=null&&bodyFocus.content.typing())return bodyFocus.content.charTyped(c,mods);
  return super.charTyped(c,mods);
 }
 public boolean keyPressed(int key,int scan,int mods){
  if(objects.dragging()){if(key==256)objects.cancel();return true;}
  if(key==258||hidden&&key==256){objects.cancel();clearPanelFocus();hidden=!hidden;return true;}
  if(objects.hasMenu()){if(key==256)objects.escape();return true;}
  if(key==290&&practice!=null&&drag==null&&bodyDrag==null){practice.exit(this);return true;}
  if(bodyFocus==windows.assets&&bodyFocus.content!=null&&(key==256||key==257||key==335))return bodyFocus.content.keyPressed(key,scan,mods);
  if(bodyDrag!=null)return true;
  if(bodyFocus!=null&&bodyFocus.content.typing()){
   if(key==256||key==257)clearPanelFocus();else bodyFocus.content.keyPressed(key,scan,mods);
   return true;
  }
  if(drag!=null){if(key==256){drag=null;journal.restore(timeline.before);}return true;}
  if(key==256&&!(getFocused() instanceof EditBox)&&objects.escape())return true;
  if(aiOpen&&agent.focused()){if(key==256){setFocused(null);return true;}return super.keyPressed(key,scan,mods);}
  if(!hidden&&key==256&&!(getFocused() instanceof EditBox)){
   for(var a:windows.order.reversed())if(a.open&&(a==windows.ai||a.content!=null)){panel(a);return true;}
  }
  boolean control=(mods&2)!=0||hasControlDown();
  if(control&&key==83){run(()->requestSave(false));return true;}
  if(free&&!control&&!(getFocused() instanceof EditBox)&&switch(key){case 87,83,65,68->true;case 32,340,344->stageView==StageView.PERSPECTIVE;default->false;}){moving.add(key);return true;}
  if(hasControlDown()&&(key==90||key==89)){journal.history(key==90&&!hasShiftDown());return true;}
  if(getFocused() instanceof EditBox){if(key==257||key==256){if(key==257&&Arrays.asList(fields).contains(getFocused()))run(this::insert);setFocused(null);return true;}return super.keyPressed(key,scan,mods);}
  if(control&&key==82){hidden=false;showPanel(windows.record);return true;}
  if(hasControlDown()&&key==77){run(()->MovieExport.start(this));return true;}
  if(hasControlDown()&&key==67){run(timeline::copy);return true;}
  if(hasControlDown()&&key==86){run(timeline::paste);return true;}
  if(key==261){run(timeline::delete);return true;}
  if(key==FREE_MOVE||key==MOVE||key==ROTATE){chooseTool(key);return true;}
  if(key>=88&&key<=90){chooseAxis(key-88);return true;}
  if(key==256&&tool!=FREE_MOVE){chooseTool(FREE_MOVE);return true;}
  if(key==75){run(this::camera);return true;}
  if(key==263||key==262){int dir=key==263?-1:1;if(hasShiftDown())jump(dir);else locate(dir>0&&t==Long.MAX_VALUE?t:t+dir);return true;}
  if(key==32){run(this::toggle);return true;}
  return super.keyPressed(key,scan,mods);
 }
 public boolean mouseScrolled(double x,double y,double dx,double dy){
  if(objects.hasMenu()||objects.dragging())return true;
  var a=hidden?null:windows.hit(x/ui,y/ui);
  if(a!=null&&a.fold)return true;
  if(a!=null&&a.content!=null){
   if(a.bodyY(y/ui)>=0)a.content.mouseScrolled(a.localX(x/ui),a.bodyY(y/ui),dx,dy);
   return true;
  }
  if(a==windows.ai)return agent.sidebarMouseScrolled(a.localX(x/ui),a.localY(y/ui),dx,dy);
  if(a==windows.objects)objectFirst=Math.clamp(objectFirst-(int)Math.signum(dy),0,Math.max(0,matches().size()-listSize));
  if(a==windows.time){
   if(hasShiftDown()){long step=Math.max(1,span()/10);start=Math.clamp(start-(int)Math.signum(dy)*step,0L,end()-span());}
   else first=Math.clamp(first-(int)Math.signum(dy),0,Math.max(0,s.tracks.size()-lines));
  }
  if(a==null&&free&&dy!=0)targetDistance=Math.clamp(targetDistance*Math.exp(-dy*.16),.25,2048);
  return true;
 }
 public boolean mouseClicked(double x,double y,int b){
  if(hidden&&b==0&&y<=24&&Math.abs(x-width/2)<=54){hidden=false;return true;}
  if(objects.dragging()||rightTarget!=null||drag!=null||flying||bodyDrag!=null||windows.drag!=null)return true;
  x/=ui;y/=ui;
  if(objects.hasMenu()){objects.clickMenu(x,y,b);return true;}
  clearPanelFocus();syncPanels();
  String id=hidden?null:bar.hit(x,y,b==0);
  if(id!=null){if(b==0)dispatch(id);return true;}
  var pane=hidden?null:windows.hit(x,y);
  if(pane==null){
   if(!hidden&&free&&Playback.observing()&&compass.click(this,x,y,b))return true;
   if(b==1){
    var hit=hidden?null:trace(x,y,Set.of());
    if(hit!=null&&hit.track()!=null){rightTarget=hit.track();rightX=x;rightY=y;}
    else{if(!free)changeView();flying=true;}
   }
   if(b==0&&!hidden)objects.press(trace(x,y,Set.of()),x,y);
   return true;
  }
  windows.front(pane);
  double screenX=x,screenY=y;x=pane.localX(x);y=pane.localY(y);
  if(pane.content!=null&&!pane.fold&&y>=StudioWindows.Pane.TITLE&&!(x>pane.width-14&&y>pane.height-14)){
   bodyFocus=pane;
   if(b==0)bodyDrag=pane;
   pane.content.mouseClicked(x,y-StudioWindows.Pane.TITLE,b);
   return true;
  }
  if(pane==windows.objects&&!pane.fold&&x>=8&&x<side-8){
   if(b==0&&y>=220&&y<240){objects.controlClick(x);return true;}
   if((b==0||b==1)&&y>=59&&y<59+22*listSize){
    var list=matches();int i=Math.min(objectFirst,Math.max(0,list.size()-listSize))+(int)(y-59)/22;
    if(i<list.size())objects.listClick(list.get(i),b,screenX,screenY);return true;
   }
  }
  if(b!=0)return true;
  if(y<28&&x>=pane.width-25){panel(pane);return true;}
  if(y<28&&x>=pane.width-47){pane.fold=!pane.fold;windows.fit(pane);windows.save();return true;}
  if(!pane.fold){
   for(var widget:pane==windows.ai?agentWidgets:pane.widgets){
    if(widget.visible&&widget.mouseClicked(x,y,b)){
     if(widget instanceof EditBox&&children().contains(widget)){setFocused(widget);focusPane=pane;setDragging(true);}
     return true;
    }
   }
  }
  if(pane.fold||y<28||x>pane.width-14&&y>pane.height-14){windows.start(pane,screenX,screenY,!pane.fold&&y>=28);return true;}
  if(pane==windows.properties&&track().kind.equals("player")&&x>=12&&x<pane.width-12&&y>=54&&y<70){
   int right=0,size=pane.width-24,n=track().id.startsWith("snowgirl:trigger")?3:2;
   if(n==3&&x>=right+12+2*size/3){Playback.previewCount=Playback.previewCount%6+1;return true;}
   boolean viewer=x<right+12+size/n;
   run(()->{
    var a=track();if(a.locked)throw new IllegalArgumentException("请先解锁轨道");
    String suffix=a.id.endsWith("/plain")?"/plain":a.id.endsWith("/ysm")?"/ysm":"";
    a.id=(viewer?"snowgirl:viewer":"snowgirl:trigger")+suffix;
    message=viewer?"各自显示观看者":"按触发顺序显示所有触发者";
    locate(t);
   });return true;
  }
  if(pane==windows.tools&&x>=12&&y>=168&&y<184){
   int i=(int)x-12;
   if(i<224)chooseTool(TOOLS[i/56]);else if(i<287)chooseAxis((i-224)/21);
   return true;
  }
  if(pane!=windows.time)return true;
  if(b==0&&y>=rail+31&&y<rail+51&&x>=timelineLeft()&&x<=timelineRight()){scrub=true;locate(tickAt(x));return true;}
  if(b==0&&y>=rail+51&&y<pane.height-18&&x>=0&&x<right){int i=first+(int)(y-rail-51)/21;if(i>=s.tracks.size()||i>=first+lines)return true;row=i;objects.single(track());drag=null;for(var k:track().keys)if(Math.abs(px(k.t)-x)<5&&x>=timelineLeft()&&x<=timelineRight()){locate(k.t);timeline.select(k,hasShiftDown()||hasControlDown(),hasAltDown());return true;}selected.clear();locate(x<timelineLeft()?t:tickAt(x));return true;}
  return true;
 }
 public boolean mouseDragged(double x,double y,int b,double dx,double dy){
  if(bodyDrag!=null){
   var a=bodyDrag;
   a.content.mouseDragged(a.localX(x/ui),a.bodyY(y/ui),b,dx/ui/a.scale,dy/ui/a.scale);return true;
  }
  if(objects.dragging()&&b==0){objects.drag(x/ui,y/ui);return true;}
  if(rightTarget!=null&&b==1){
   if(Math.hypot(x/ui-rightX,y/ui-rightY)<3)return true;
   rightTarget=null;if(!free)changeView();flying=true;
  }
  if(windows.drag!=null){windows.move(x/ui,y/ui);return true;}
  if(focusPane!=null&&getFocused() instanceof EditBox edit)return edit.mouseDragged(focusPane.localX(x/ui),focusPane.localY(y/ui),b,dx/ui/focusPane.scale,dy/ui/focusPane.scale);
  if(free&&flying&&b==1){
   if(stageView==StageView.PERSPECTIVE){
    orbitYaw=eye.yaw+=(float)dx*.5f;orbitPitch=eye.pitch=Math.clamp(eye.pitch+(float)dy*.5f,-90f,90f);
   }else{
    double step=2*halfHeight()/height;
    if(stageView==StageView.SIDE)cz+=dx*step;else cx-=dx*step;
    if(stageView==StageView.TOP)cz-=dy*step;else cy+=dy*step;
   }
   orbit();
   return true;
  }
  long n=tickAt(windows.time.localX(x/ui));if(scrub){locate(n);return true;}if(drag!=null){timeline.move(n,1);return true;}return true;
 }
 public boolean mouseReleased(double x,double y,int b){
  if(bodyDrag!=null&&b==0){
   var a=bodyDrag;bodyDrag=null;
   a.content.mouseReleased(a.localX(x/ui),a.bodyY(y/ui),b);return true;
  }
  if(windows.drag!=null){windows.drag=null;windows.save();return true;}
  setDragging(false);
  if(focusPane!=null&&getFocused() instanceof EditBox edit)edit.mouseReleased(focusPane.localX(x/ui),focusPane.localY(y/ui),b);
  if(b==1&&rightTarget!=null){
   if(!hidden&&s.tracks.contains(rightTarget))objects.listClick(rightTarget,1,rightX,rightY);
   rightTarget=null;return true;
  }
  if(objects.dragging()&&b==0){objects.release();return true;}
  if(drag!=null){
   if(b!=0)return true;
   try{journal.commit(timeline.before);}catch(Exception ex){journal.restore(timeline.before);error(ex);}
   drag=null;
  }
  flying=scrub=false;return true;
 }
}
