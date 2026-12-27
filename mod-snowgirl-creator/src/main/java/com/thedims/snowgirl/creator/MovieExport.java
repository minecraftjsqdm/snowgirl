package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Playback;
import com.thedims.snowgirl.Scene;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import java.io.*;
import java.math.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public final class MovieExport {
 private MovieExport(){}
 // [from,to) in scene ticks; dimensions are the encoded size, not a window resize.
 public record Options(long from,long to,int width,int height,int fps,boolean sound,boolean subtitles,int crf,boolean blocks){
  public Options(long from,long to,int width,int height,int fps,boolean sound,boolean subtitles){
   this(from,to,width,height,fps,sound,subtitles,23,true);
  }
  public Options{if(crf<0||crf>51)throw new IllegalArgumentException("画质 CRF 须为 0–51");}
 }
 public static void start(Studio p)throws Exception{
  var target=Minecraft.getInstance().getMainRenderTarget();
  start(p,new Options(0,p.s.length,target.width&~1,target.height&~1,20,true,true));
 }
 public static void start(Studio p,boolean panorama)throws Exception{
  var target=Minecraft.getInstance().getMainRenderTarget();
  int side=Math.min(2048,target.height)&~1;
  if(panorama&&target.width<target.height)throw new IllegalArgumentException("全景导出请使用横向窗口");
  start(p,new Options(0,p.s.length,panorama?4*side:target.width&~1,panorama?2*side:target.height&~1,20,true,!panorama),panorama);
 }
 private static Job current;
 public static void start(Studio p,Options o)throws Exception{
  if(Minecraft.getInstance().screen!=p)throw new IllegalStateException("请在工作室内导出");
  start(p,o,false);
 }
 private static void start(Studio p,Options o,boolean panorama)throws Exception{
  var mc=Minecraft.getInstance();
  if(current!=null||mc.screen==null||mc.level==null||mc.player==null||Playback.studioActive())
   throw new IllegalStateException("请在真实世界工作室内单独导出");
  if(p.free||p.aiOpen||"free".equals(p.s.endView))throw new IllegalArgumentException("请关闭助手、处理未决草稿并切换到固定镜头");
  Scene s=PackIO.snapshot(p.s,o.blocks);
  if(!s.logic.nodes().isEmpty())throw new IllegalArgumentException("请先将积木演出确定为固定时间轴再导出");
  if(!s.requiredCapabilities.isEmpty())throw new IllegalArgumentException("存在未确认的场景能力："+s.requiredCapabilities);
  for(var track:s.tracks){
   var data=Scene.JSON.toJsonTree(track).getAsJsonObject();
   if((data.has("bindingKind")&&!"virtual".equals(data.get("bindingKind").getAsString()))||
      (data.has("authority")&&"physics".equals(data.get("authority").getAsString())))
    throw new IllegalArgumentException("请先烘焙实时绑定或物理轨道："+track.name);
   if(!Set.of("camera","entity","item","block","player","glb","geo","bone").contains(track.kind))
    throw new IllegalArgumentException("未决或交互轨道："+track.name);
  }
  if(!s.anchorEntity.isEmpty()){
   var id=ResourceLocation.parse(s.anchorEntity);
   boolean found=false;
   for(var entity:mc.level.entitiesForRendering())if(id.equals(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))){found=true;break;}
   if(!found)throw new IllegalArgumentException("未解析场景锚点："+id);
  }
  if(o.to>s.length)throw new IllegalArgumentException("导出范围超出场景");
  var clock=new Clock(o,s.speed);
  for(var c:s.cues)if(!Set.of("text","sound","in","flash","fade").contains(c.type()))
   throw new IllegalArgumentException("请先处理交互分支或不支持的逐帧事件："+c.type());
  if(!o.subtitles)s.cues.removeIf(c->c.type().equals("text"));
  Path dir=Files.createDirectories((mc.screen==p?p.root():mc.gameDirectory.toPath()).resolve("snowgirl/movies"));
  String id=mc.screen==p?p.exportId():p.journal.name.replaceAll("[^\\p{IsHan}A-Za-z0-9_-]","_");
  Path dest=dir.resolve(id+"-"+System.currentTimeMillis()+(panorama?"-360.mp4":".mp4"));
  var job=new Job(p,clock,Files.createTempDirectory(dir,".encoding-"),dest,panorama);
  current=job;
  try{job.begin(s);}catch(Exception ex){job.end(null);throw new IllegalStateException("无法启动导出："+ex.getMessage(),ex);}
 }
 static final class Clock {
  final Options options;
  final BigDecimal rate;
  final long frames;
  Clock(Options o,float speed){
   if(o.from<0||o.to<=o.from||o.fps<1||o.fps>240||!(speed>0&&speed<=10)||o.width<2||o.height<2||o.width>8192||o.height>8192||((o.width|o.height)&1)!=0)
    throw new IllegalArgumentException("检查刻范围、偶数分辨率和帧率 (1–240)");
   options=o;rate=new BigDecimal(Float.toString(speed)).multiply(BigDecimal.valueOf(20));
   frames=BigDecimal.valueOf(o.to-o.from).multiply(BigDecimal.valueOf(o.fps)).divide(rate,0,RoundingMode.CEILING).longValueExact();
  }
  long tick(long frame){
   if(frame<0||frame>=frames)throw new IndexOutOfBoundsException();
   return options.from+rate.multiply(BigDecimal.valueOf(frame)).divide(BigDecimal.valueOf(options.fps),0,RoundingMode.DOWN).longValueExact();
  }
  long millis(long tick){return BigDecimal.valueOf(tick-options.from).movePointRight(3).divide(rate,0,RoundingMode.HALF_UP).longValueExact();}
 }
 record Audio(Path file,long delay){}
 static final class Encoder {
 static Process encode(Clock clock,int w,int h,List<Audio> sounds,Path output,Path log)throws IOException{
  return encode(clock,w,h,sounds,output,log,false);
 }
 static Process encode(Clock clock,int w,int h,List<Audio> sounds,Path output,Path log,boolean panorama)throws IOException{
  Options o=clock.options;
  var cmd=new ArrayList<>(List.of(System.getProperty("snowgirl.ffmpeg","ffmpeg"),"-nostdin","-hide_banner","-loglevel","error","-n","-f","rawvideo","-pixel_format","rgba","-video_size",w+"x"+h,"-framerate",""+o.fps,"-i","pipe:0"));
  StringBuilder filters=new StringBuilder(),inputs=new StringBuilder();
  int n=0;
  for(Audio a:sounds){
   cmd.addAll(List.of("-i",a.file.toString()));
   filters.append("[").append(++n).append(":a]aresample=48000,adelay=").append(a.delay).append(":all=1[a").append(n).append("];");
   inputs.append("[a").append(n).append("]");
  }
  String projection=panorama?"v360=input=c6x1:output=e:in_forder=rludfb:w="+o.width+":h="+o.height+",":"";
  cmd.addAll(List.of("-map","0:v:0","-vf",projection+"scale="+o.width+":"+o.height+":force_original_aspect_ratio=decrease:force_divisible_by=2,pad="+o.width+":"+o.height+":(ow-iw)/2:(oh-ih)/2,setsar=1","-c:v","libx264","-crf",""+o.crf,"-pix_fmt","yuv420p"));
  if(n>0){
   filters.append(inputs).append("amix=inputs=").append(n).append(":normalize=0,apad,atrim=end_sample=").append(Math.multiplyExact(clock.frames,48000L)/o.fps).append("[mix]");
   cmd.addAll(List.of("-filter_complex",filters.toString(),"-map","[mix]","-c:a","aac"));
  }
  if(!panorama)cmd.addAll(List.of("-movflags","+faststart"));
  cmd.add(output.toString());
  return new ProcessBuilder(cmd).redirectError(log.toFile()).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
 }

 }
 public static final class Job extends Screen {
  final Minecraft mc=Minecraft.getInstance();
  final Object world=mc.level;
  final int w=mc.getMainRenderTarget().width,h=mc.getMainRenderTarget().height;
  final boolean hidden=mc.options.hideGui,playing;
  final long position;
  final Studio p;
  final Clock clock;
  final Path tmp,dest,part,log;
  final BlockingQueue<int[]> queue=new ArrayBlockingQueue<>(2);
  volatile boolean ended;
  volatile long progress=System.nanoTime();
  boolean registered,armed,started;
  long prepared=-1;
  long frame;
  Process process;
  Thread worker;
  final Screen previous=mc.screen;
  final boolean panorama;
  int face;
  boolean angles,fov;
  float yaw;
  net.minecraft.world.phys.Vec3 origin;
  Job(Studio p,Clock clock,Path tmp,Path dest,boolean panorama){
   super(Component.literal("影片导出 · Esc 取消"));this.p=p;this.clock=clock;this.tmp=tmp;this.dest=dest;this.panorama=panorama;
   part=tmp.resolve("movie.mp4");log=tmp.resolve("ffmpeg.log");playing=p.playing;position=playing?Playback.time():p.t;
  }
  void begin(Scene s)throws Exception{
   var sounds=new ArrayList<Audio>();
   for(var c:s.cues)if(clock.options.sound&&c.type().equals("sound")&&c.t()>=clock.options.from&&c.t()<clock.options.to){
    var event=mc.getSoundManager().getSoundEvent(ResourceLocation.parse(c.value()));
    if(event==null||event.getWeight()==0)throw new IllegalArgumentException("缺失声音："+c.value());
    var path=event.getSound(RandomSource.create(c.t())).getPath();
    Path out=tmp.resolve(sounds.size()+".ogg");
    try(var in=mc.getResourceManager().open(path)){Files.copy(in,out);}
    sounds.add(new Audio(out,clock.millis(c.t())));
   }
   process=Encoder.encode(clock,panorama?6*h:w,h,sounds,part,log,panorama);
   started=true;p.playing=false;mc.setScreen(this);
   if(mc.screen!=this)throw new IllegalStateException("无法切换导出界面");
   StudioWorld.hideStage(true);
   mc.options.hideGui=panorama;Playback.preview(s);Playback.pause();Playback.editorView(null);
   NeoForge.EVENT_BUS.register(this);registered=true;
   worker=Thread.ofPlatform().daemon().name("snowgirl-mp4").start(this::write);
  }
  public boolean isPauseScreen(){return panorama;}
  public void renderBackground(GuiGraphics g,int x,int y,float partial){}
  protected void init(){
   font=StudioFont.current(mc);
   int right=(width+Math.min(width-24,520))/2;
   var cancel=net.minecraft.client.gui.components.Button.builder(Component.literal("取消 · Esc"),b->onClose()).bounds(right-96,height-48,84,24);
   addRenderableWidget(new net.minecraft.client.gui.components.Button(cancel){
    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float delta){
     StudioFont.rounded(g,getX(),getY(),getWidth(),getHeight(),isHoveredOrFocused()?Studio.HOVER:Studio.FIELD);
     g.drawCenteredString(font,getMessage(),getX()+42,getY()+8,Studio.INK);
    }
   });
  }
  public void render(GuiGraphics g,int x,int y,float partial){
   if(armed&&!ended&&mc.getOverlay()==null){g.flush();capture();}
   if(ended)return;
   int w=Math.min(width-24,520),left=(width-w)/2,span=w-126,top=height-60;
   double fraction=(double)frame/clock.frames;
   StudioFont.rounded(g,left,top,w,48,Studio.PAPER);
   String status=frame==clock.frames?"正在封装 MP4…":"导出影片   "+frame+" / "+clock.frames+" 帧";
   g.drawString(font,font.plainSubstrByWidth(status,span-38),left+14,top+11,Studio.INK,false);
   String percent=(int)(fraction*100)+"%";
   g.drawString(font,percent,left+14+span-font.width(percent),top+11,Studio.BLUE,false);
   StudioFont.rounded(g,left+14,top+30,span,5,Studio.LINE);
   if(frame>0)StudioFont.rounded(g,left+14,top+30,Math.max(4,(int)(span*fraction)),5,Studio.BLUE);
   super.render(g,x,y,partial);
  }
  public void onClose(){end("已取消导出");}
  public void removed(){if(!ended)abort("已离开导出界面");}
  @SubscribeEvent public void logout(ClientPlayerNetworkEvent.LoggingOut e){abort("已退出世界");}
  private void abort(String message){started=false;end(message);}
  private boolean valid(){return mc.screen==this&&mc.level==world&&mc.player!=null&&Playback.active()&&mc.getMainRenderTarget().width==w&&mc.getMainRenderTarget().height==h;}
  @SubscribeEvent public void pre(RenderFrameEvent.Pre e){
   armed=angles=fov=false;
   if(ended)return;
   if(!valid()){end("导出中断：预览结束或窗口尺寸改变");return;}
   if(System.nanoTime()-progress>TimeUnit.SECONDS.toNanos(90)){end("导出超时");return;}
   if(frame==clock.frames||queue.remainingCapacity()==0||mc.getOverlay()!=null)return;
   try{
    long tick=clock.tick(frame);
    Playback.pause();
    if(prepared!=tick){Playback.seek(tick);prepared=tick;return;}
    armed=true;
   }catch(Exception ex){end("定位失败："+ex.getMessage());}
  }
  @SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.LOWEST)
  public void camera(ViewportEvent.ComputeCameraAngles e){
   if(!panorama||!armed||e.getCamera()!=mc.gameRenderer.getMainCamera()||e.getCamera().getEntity()!=mc.getCameraEntity())return;
   if(face==0&&!angles)yaw=e.getYaw();
   e.setYaw(yaw+switch(face){case 0->90;case 1->-90;case 5->180;default->0;});
   e.setPitch(face==2?-90:face==3?90:0);e.setRoll(0);angles=true;
  }
  @SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.LOWEST)
  public void lens(ViewportEvent.ComputeFov e){
   if(panorama&&armed&&e.usedConfiguredFov()&&e.getCamera()==mc.gameRenderer.getMainCamera()){
    e.setFOV(90);fov=true;
   }
  }
  private void capture(){
   armed=false;
   if(!valid()||Playback.time()!=clock.tick(frame)){end("导出中断：预览已变化");return;}
   try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
    if(panorama){
     var position=mc.gameRenderer.getMainCamera().getPosition();
     if(face==0)origin=position;
     if(!angles||!fov||origin.distanceToSqr(position)>1e-8)throw new IOException("全景镜头未生效或机位移动");
    }
    queue.add(image.getPixelsRGBA());
    if(!panorama||++face==6){face=0;frame++;}
   }catch(Exception ex){end("抓帧失败："+ex.getMessage());}
  }
  void write(){
   try{
    var bytes=ByteBuffer.allocate(Math.multiplyExact(panorama?6*h*h:w*h,4)).order(ByteOrder.LITTLE_ENDIAN);
    var pixels=bytes.asIntBuffer();
    try(var stdin=process.getOutputStream()){
     for(long i=0;i<clock.frames;i++){
      for(int side=0;side<(panorama?6:1);side++){
       int[] rgba;
       while((rgba=queue.poll(1,TimeUnit.SECONDS))==null)if(!process.isAlive()||ended)throw new IOException("编码器已退出");
       if(rgba.length!=w*h)throw new IOException("帧尺寸不一致");
       if(panorama){
        for(int y=0;y<h;y++)pixels.put((y*6+side)*h,rgba,y*w+(w-h)/2,h);
       }else pixels.clear().put(rgba);
      }
      stdin.write(bytes.array());progress=System.nanoTime();
     }
    }
    if(!process.waitFor(60,TimeUnit.SECONDS)||process.exitValue()!=0||Files.size(part)==0)throw new IOException("FFmpeg 未正常完成");
    if(panorama)SphericalMp4.tag(part);
    mc.execute(()->{
     if(ended)return;
     try{Files.move(part,dest);end("已导出："+dest);}catch(IOException ex){end("保存失败："+ex.getMessage());}
    });
   }catch(Exception ex){
    if(ended)return;
    String detail=ex.getMessage();
    try(var reader=Files.newBufferedReader(log)){String line=reader.readLine();if(line!=null)detail=line;}catch(IOException ignored){}
    String reason="编码失败："+detail;mc.execute(()->end(reason));
   }
  }
  void end(String message){
   if(ended)return;ended=true;current=null;
   if(registered)NeoForge.EVENT_BUS.unregister(this);
   if(worker!=null)worker.interrupt();
   if(process!=null&&process.isAlive())process.destroyForcibly();
   Thread.ofPlatform().daemon().start(()->{
    try{
     if(process!=null)process.waitFor();
     if(worker!=null)worker.join();
     try(var files=Files.list(tmp)){for(Path path:files.toList())Files.deleteIfExists(path);}
     Files.deleteIfExists(tmp);
    }catch(Exception ex){System.getLogger("snowgirl").log(System.Logger.Level.WARNING,"清理导出目录失败："+tmp,ex);}
   });
   mc.options.hideGui=hidden;
   StudioWorld.hideStage(false);
   if(started||mc.screen==this)Playback.stop();
   if(started&&mc.screen==this&&mc.level==world&&mc.player!=null){
    p.t=position;mc.setScreen(previous);
    if(playing&&mc.screen==p){Playback.resume();p.playing=true;}
    if(previous!=p&&message!=null)mc.player.displayClientMessage(Component.literal(message),false);
   }
   if(message!=null)p.message=message;
  }
 }
}
