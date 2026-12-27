package com.thedims.snowgirl.creator;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import com.thedims.snowgirl.Scene;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import static com.thedims.snowgirl.creator.Studio.*;
import static com.thedims.snowgirl.creator.BuildingImport.*;

final class BuildingScreen extends Screen {
 interface Backdrop {
  int overlaps(Scene scene,long tick,Set<BlockPos> positions);
  void append(Scene scene,long tick,String group,Map<BlockPos,Scene.Block> cells)throws Exception;
 }
 static final Backdrop backdrop=new Backdrop(){
  public int overlaps(Scene scene,long tick,Set<BlockPos> positions){
   var current=scene.backdropAt(tick);int count=0;
   for(var pos:positions){var prior=current.get(pos);if(prior!=null&&!prior.state.equals("minecraft:air"))count++;}
   return count;
  }
  public void append(Scene scene,long tick,String group,Map<BlockPos,Scene.Block> cells){appendFrame(scene,group,tick,cells);}
 };
 public static void appendFrame(Scene scene,String name,long tick,Map<BlockPos,Scene.Block> cells){
  if(cells.isEmpty())return;
  var frame=new Scene.Backdrop();frame.id=UUID.randomUUID().toString();frame.name=name;frame.tick=tick;
  Map<BlockPos,Scene.Chunk> chunks=new LinkedHashMap<>();
  cells.forEach((pos,source)->{
   int x=pos.getX(),y=pos.getY(),z=pos.getZ();
   var chunk=chunks.computeIfAbsent(new BlockPos(x&~15,y&~15,z&~15),origin->{
    var c=new Scene.Chunk();c.x=origin.getX();c.y=origin.getY();c.z=origin.getZ();return c;
   });
   var b=new Scene.Block();b.x=x&15;b.y=y&15;b.z=z&15;
   b.state=source.state;b.nbt=source.nbt;b.dataVersion=source.dataVersion;chunk.blocks.add(b);
  });
  frame.chunks.addAll(chunks.values());scene.backdrops.add(frame);
 }
 private final Studio p;
 private BuildingImport reading,data;
 private EditBox input,target;
 private Button apply,sourceFile,sourceAI,run,rotate,flip,policy;
 private boolean aiMode;
 private String fileText="",prompt="",status="",summary="",group="";
 private int left,top,panel,canvas,edge,row,footer;
 private int minU,maxU,minV,maxV;
 private int rotation;
 private boolean mirror,replace;
 private Map<BlockPos,Scene.Block> plan;
 private final int[] pixels=new int[96*96];
 BuildingScreen(Studio p){super(Component.literal("建筑导入"));this.p=p;}
 private Button button(int x,int y,int w,String title,Runnable action){
  return addRenderableWidget(new UiMotion.Control(x,y,w,19,title,b->action.run()){
   void draw(GuiGraphics g){
    boolean primary=active&&(this==apply||this==run&&plan==null);
    boolean selected=this==(aiMode?sourceAI:sourceFile)||this==flip&&mirror||this==policy&&replace;
    p.tile(g,getX(),getY(),getWidth(),19,primary?tint(BLUE,PRIMARY_HOVER):tint(selected?SOFT:FIELD,HOVER));
    String text=font.plainSubstrByWidth(getMessage().getString(),getWidth()-4);
    p.label(g,text,getX()+(getWidth()-font.width(text))/2,getY()+5,!active?MUTE:primary?PAPER:selected?BLUE:tint(INK,BLUE));
   }
  });
 }
 private EditBox field(int x,int y,int w,String name,String value){
  var box=addRenderableWidget(new EditBox(font,x,y,w,19,Component.literal(name)){
   public void renderWidget(GuiGraphics g,int mx,int my,float partial){
    if(isFocused())p.tile(g,getX()-1,getY()-1,getWidth()+2,21,BLUE);
    p.tile(g,getX(),getY(),getWidth(),19,FIELD);
    if(isFocused())StudioFont.edit(g,this,getValue(),INK);
    else{
     String text=getValue().isEmpty()?(aiMode?"描述想要建造的建筑":"拖入文件或粘贴路径"):getValue();
     if(this==input&&!aiMode&&font.width(text)>getWidth()-10)text="…"+font.plainSubstrByWidth(text,getWidth()-20,true);
     p.label(g,font.plainSubstrByWidth(text,getWidth()-9),getX()+5,getY()+5,getValue().isEmpty()?MUTE:INK);
    }
   }
  });
  box.setMaxLength(1500);box.setTextColor(INK);box.setValue(value);return box;
 }
 protected void init(){
  font=p.fontForPanel();edge=Math.clamp(width/48,6,18);top=height<320?32:44;footer=height-(height<320?32:40);
  panel=Math.clamp(width*36/100,148,318);left=edge+Math.min(14,edge);int w=panel-2*(left-edge),half=(w-4)/2;
  canvas=edge+panel+edge;row=Math.clamp((footer-top-24)/8,20,44);int y=top+Math.max(5,(footer-top-row*7-22)/5);
  sourceFile=button(left,y,half,"文件导入",()->mode(false));sourceAI=button(left+half+4,y,w-half-4,"AI 建筑",()->mode(true));
  input=field(left,y+row+row/2,w,"建筑来源",input==null?"":input.getValue());input.setResponder(v->clear());
  run=button(left,y+row*2+row/2,w,"",()->load(aiMode));
  target=field(left,y+row*4+row/2,w,"目标点 X Y Z",target==null?"0 0 0":target.getValue());target.setResponder(v->invalidatePlan());
  rotate=button(left,y+row*5+row/2,half,"",()->{rotation=(rotation+1)%4;preview();});
  flip=button(left+half+4,y+row*5+row/2,w-half-4,"",()->{mirror=!mirror;preview();});
  policy=button(left,y+row*6+row/2,w,"",()->{replace=!replace;preview();});
  int base=footer+(height-footer-19)/2;
  button(edge,base,54,"取消",this::onClose);button(width-edge-146,base,60,"预览",this::preview);
  apply=button(width-edge-80,base,80,"确认导入",this::commit);apply.active=plan!=null;
 }
 private void mode(boolean ai){
  if(aiMode==ai)return;
  if(aiMode)prompt=input.getValue();else fileText=input.getValue();
  aiMode=ai;input.setValue(ai?prompt:fileText);clear();setFocused(input);
 }
 public void onFilesDrop(List<Path> files){if(files.size()==1){mode(false);input.setValue(files.getFirst().toString());load(false);}}
 private void invalidatePlan(){plan=null;summary="";apply.active=false;}
 private void clear(){if(reading!=null)reading.cancelled=true;reading=null;data=null;invalidatePlan();status="";}
 private void load(boolean ai){
  clear();String text=input.getValue().strip();if(text.isEmpty())return;
  var job=new BuildingImport();reading=job;var root=p.root();var mc=minecraft;status="后台生成预览中…";
  CompletableFuture.supplyAsync(()->{
   try{
    if(ai)BuildingAI.generate(job,root,text);else job.read(Path.of(text.replaceAll("^\"|\"$","")));
    return "";
   }catch(Exception e){return ai?"AI 请求或建筑格式无效，请检查助手配置":Objects.toString(e.getMessage(),"结构格式错误");}
  }).whenComplete((error,ex)->mc.execute(()->{
   if(reading!=job||job.cancelled)return;reading=null;
   if(ex!=null||!error.isEmpty()){status=ex==null?error:"建筑解析失败";return;}
   data=job;group=ai?"AI 建筑":"导入建筑";preview();
  }));
 }
 private void preview(){
  invalidatePlan();if(data==null)return;
  try{
   String[] xyz=target.getValue().strip().split("\\s+");require(xyz.length==3,"目标点格式：X Y Z");
   int x=coordinate(Integer.parseInt(xyz[0])),z=coordinate(Integer.parseInt(xyz[1])),y=coordinate(Integer.parseInt(xyz[2]));
   Rotation turn=Rotation.values()[rotation];Mirror flip=mirror?Mirror.FRONT_BACK:Mirror.NONE;
   Map<BlockState,String> states=new IdentityHashMap<>();Map<BlockPos,Scene.Block> result=new LinkedHashMap<>();Arrays.fill(pixels,-1);
   int dx=data.maxX-data.minX,dz=data.maxZ-data.minZ,span=Math.max(1,Math.max(dx,dz));
   var corner=new BlockPos(mirror?-dx:dx,0,dz).rotate(turn);
   minU=Math.min(0,corner.getX());maxU=Math.max(0,corner.getX());minV=Math.min(0,corner.getZ());maxV=Math.max(0,corner.getZ());
   for(var e:data.cells.entrySet()){
    var cell=e.getValue();var s=cell.state();if(s==null){if(!replace)continue;s=Blocks.STONE.defaultBlockState();}
    var pos=e.getKey();int u=pos.getX()-data.minX,v=pos.getZ()-data.minZ,h=pos.getY()-data.minY;
    if(mirror)u=-u;var local=new BlockPos(u,h,v).rotate(turn);
    var out=local.offset(x,y,z);coordinate(out.getX());coordinate(out.getY());coordinate(out.getZ());
    var block=new Scene.Block();block.dataVersion=cell.version();block.nbt=cell.nbt();
    block.state=states.computeIfAbsent(s,b->net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(b.mirror(flip).rotate(turn)));
    result.put(out,block);
    int scale=Math.min(95,span);
    int i=(local.getX()-minU)*scale/span+96*((local.getZ()-minV)*scale/span);pixels[i]=Math.max(pixels[i],h);
   }
   require(!result.isEmpty(),"全部状态缺失，可切换为石头替换");
   int overlap=backdrop==null?-1:backdrop.overlaps(p.s,p.t,result.keySet());
   summary="计划 "+result.size()+" · 覆盖 "+(overlap<0?"未知":overlap)+" · 第 "+p.t+" 刻";
   plan=result;apply.active=backdrop!=null&&overlap>=0;status=apply.active?"确认后整组写入，可一次撤销":"布景接口未连接，仅可预览";
  }catch(Exception e){status=Objects.toString(e.getMessage(),"预览失败");}
 }
 private void commit(){
  if(!apply.active||plan==null)return;
  var before=p.journal.state();
  try{backdrop.append(p.s,p.t,group,Collections.unmodifiableMap(plan));p.s.check();p.journal.commit(before);}
  catch(Exception e){p.journal.restore(before);p.error(e);status=p.message;return;}
  p.message="已导入 "+plan.size()+" 个方块";onClose();
 }
 private void fit(GuiGraphics g,String text,int x,int y,int w,int color){
  if(w>8)p.label(g,font.width(text)>w?font.plainSubstrByWidth(text,w-8)+"…":text,x,y,color);
 }
 private void map(GuiGraphics g,int x,int y,int w,int h){
  p.tile(g,x,y,w,h,FIELD);
  int cx=x+w/2,cy=y+h/2;
  for(int i=cx%16+x/16*16;i<x+w-3;i+=16)if(i>x+2)g.fill(i,y+3,i+1,y+h-3,LINE);
  for(int i=cy%16+y/16*16;i<y+h-3;i+=16)if(i>y+2)g.fill(x+3,i,x+w-3,i+1,LINE);
  if(plan==null){
   String msg=reading!=null?"正在生成预览…":data!=null?"请检查放置参数":aiMode?"生成后在这里查看建筑":"读取后在这里查看建筑";
   int n=Math.min(w-8,font.width(msg));p.tile(g,cx-n/2-4,cy-10,n+8,20,PAPER);fit(g,msg,cx-n/2,cy-5,n,BLUE);return;
  }
  int du=maxU-minU,dv=maxV-minV,span=Math.max(1,Math.max(du,dv)),sample=Math.min(95,span);
  double step=(Math.min(w,h)-12.0)/(sample+1);
  double ox=cx-(du*sample/span+1)*step/2,oy=cy-(dv*sample/span+1)*step/2;
  for(int i=0;i<pixels.length;i++)if(pixels[i]>=0){
   double u=ox+i%96*step,v=oy+i/96*step;
   int shade=54*pixels[i]/Math.max(1,data.maxY-data.minY);
   int color=(dark?0xff476ca6:0xff3159ab)+shade*0x010101;
   g.fill((int)u,(int)v,(int)Math.ceil(u+step),(int)Math.ceil(v+step),color);
  }
 }
 public void render(GuiGraphics g,int mx,int my,float dt){
  int bottom=footer-5,right=width-edge,space=right-canvas,pad=Math.min(14,edge);
  g.fill(0,0,width,height,FIELD);g.fill(0,0,width,top-6,PAPER);g.fill(0,footer,width,height,PAPER);
  int mid=(top-6)/2;
  StudioBar.feather(g,edge,mid-9);StudioFont.text(g,font,"建筑工作台",edge+25,mid-5,INK,true);
  String tick="当前帧   "+p.t+" t";p.label(g,tick,right-font.width(tick),mid-5,BLUE);
  p.tile(g,edge,top,panel,bottom-top,PAPER);p.tile(g,canvas,top,space,bottom-top,PAPER);
  int labelY=input.getY()-(row>26?16:11);
  fit(g,aiMode?"建筑描述":"建筑文件   /   NBT · MCArch ZIP",left,labelY,input.getWidth(),INK);
  if(row>=26)fit(g,aiMode?"只向助手发送上方描述":"支持直接拖入文件",left,run.getY()+24,input.getWidth(),MUTE);
  fit(g,"目标点    X 横向   Y 纵深   Z 高度",left,target.getY()-(row>26?16:12),input.getWidth(),INK);
  if(policy.getY()+46<bottom)fit(g,"以最小角为锚点 · 跳过空气",left,policy.getY()+28,input.getWidth(),MUTE);
  run.active=reading==null&&!input.getValue().isBlank();
  run.setMessage(Component.literal(reading!=null?"处理中…":aiMode?"生成 AI 草稿":"读取文件"));
  rotate.setMessage(Component.literal("旋转  "+rotation*90+"°"));flip.setMessage(Component.literal("镜像  "+(mirror?"开":"关")));
  policy.setMessage(Component.literal("缺失方块   /   "+(replace?"替换为石头":"跳过")));
  int x=canvas+pad,w=space-2*pad;
  StudioFont.text(g,font,"俯视预览",x,top+10,INK,true);
  if(space>230&&plan!=null)fit(g,summary,x+70,top+10,w-70,BLUE);
  int report=data==null?0:Math.min(82,Math.max(45,(bottom-top)/4));
  int end=bottom-pad-report;
  map(g,x,top+28,w,end-top-28);
  if(data!=null){
   int step=report/4;
   fit(g,"尺寸  "+(data.maxX-data.minX+1)+" × "+(data.maxZ-data.minZ+1)+" × "+(data.maxY-data.minY+1)+"     分片  "+data.parts+"     记录  "+data.records,x,end+5,w,INK);
   fit(g,"缺失或不兼容  "+data.unknown+"    "+String.join("、",data.missing),x,end+5+step,w,data.unknown>0?(dark?0xffffbb73:0xffa34d06):BLUE);
   fit(g,"保留标签  "+data.tags+"     跳过空气  "+data.air+"     实体  "+data.entities,x,end+5+2*step,w,MUTE);
   fit(g,space>230?"数据版本  "+data.version+"   /   "+group:summary,x,end+5+3*step,w,MUTE);
  }
  String hint=status.isEmpty()?"预览后确认写入当前帧":status;
  fit(g,hint,edge+66,apply.getY()+5,width-edge*2-222,plan==null&&!status.isEmpty()?BLUE:MUTE);
  super.render(g,mx,my,dt);
 }
 public void renderBackground(GuiGraphics g,int x,int y,float f){}
 public void removed(){clear();}
 public void onClose(){minecraft.setScreen(p);}
}
