package com.thedims.snowgirl.creator;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.thedims.snowgirl.Playback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import java.io.IOException;
import java.nio.file.*;
import java.util.concurrent.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static org.lwjgl.opengl.GL30.*;

@EventBusSubscriber(modid="snowgirl_creator",value=Dist.CLIENT)
final class ProjectPreviews {
 private static final int WIDTH=438,HEIGHT=336;
 private static final ExecutorService IO=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("Snowgirl previews").factory());
 private static volatile long revision;
 private static TextureTarget frame;
 private static ProjectPreviews owner;

 static long revision(){return revision;}

 // 仅缓存最后一帧场景，弹窗不更新缓存，也不触发像素回读。
 @SubscribeEvent static void world(RenderLevelStageEvent event){
  if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
  Minecraft mc=Minecraft.getInstance();
  if(!(mc.screen instanceof Studio p)||p.practice!=null||!Playback.active()||mc.getOverlay()!=null)return;
  var main=mc.getMainRenderTarget();
  int w=main.viewWidth,h=main.viewHeight;
  if(w<2||h<2)return;
  int cw=Math.min(w,h*WIDTH/HEIGHT),ch=Math.min(h,w*HEIGHT/WIDTH);
  int x=(w-cw)/2,y=(h-ch)/2;
  owner=null;
  try{
   if(frame==null)frame=new TextureTarget(WIDTH,HEIGHT,false,Minecraft.ON_OSX);
   glBindFramebuffer(GL_READ_FRAMEBUFFER,main.frameBufferId);
   glBindFramebuffer(GL_DRAW_FRAMEBUFFER,frame.frameBufferId);
   glBlitFramebuffer(x,y,x+cw,y+ch,0,0,WIDTH,HEIGHT,GL_COLOR_BUFFER_BIT,GL_LINEAR);
   owner=p.previews;
  }catch(RuntimeException ignored){}
  finally{main.bindWrite(true);}
 }

 void capture(Path file){
  if(owner!=this)return;
  try{
   Projects.ensureIdentity(file);
   String id=Projects.id(file);
   int texture=glGetInteger(GL_TEXTURE_BINDING_2D);
   NativeImage image;
   try{image=Screenshot.takeScreenshot(frame);}finally{RenderSystem.bindTexture(texture);}
   try{IO.execute(()->{try(image){replace(id,image::writeToFile);}catch(Exception ignored){}});}
   catch(RuntimeException ex){image.close();}
  }catch(Exception ignored){}
 }

 private static Path imagePath(String id)throws IOException{
  if(id==null||!id.matches("[a-zA-Z0-9_-]+"))throw new IOException("预览 ID 无效");
  Path path=Projects.root().resolve("thumbnails").resolve(id+".png");
  Projects.checkPath(path);
  return path;
 }
 private interface Writer{void write(Path tmp)throws IOException;}
 private static void replace(String id,Writer writer)throws IOException{
  Path dest=imagePath(id);
  Files.createDirectories(dest.getParent());
  Path tmp=Files.createTempFile(dest.getParent(),".preview-",".tmp");
  try{
   writer.write(tmp);
   Files.move(tmp,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
   revision++;
  }finally{Files.deleteIfExists(tmp);}
 }
 static void copy(String fromId,String toId){
  if(fromId==null||fromId.equals(toId))return;
  IO.execute(()->{
   try{
    Path src=imagePath(fromId);
    if(Files.isRegularFile(src,NOFOLLOW_LINKS))replace(toId,tmp->Files.copy(src,tmp,StandardCopyOption.REPLACE_EXISTING));
   }catch(Exception ignored){}
  });
 }
 static void delete(String id)throws IOException{
  // 等待已有写入完成，防止永久删除后又被较晚的编码任务恢复。
  try{
   IO.submit(()->{Files.deleteIfExists(imagePath(id));revision++;return null;}).get();
  }catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IOException(ex);}
  catch(ExecutionException ex){throw new IOException("预览删除失败",ex.getCause());}
 }
}
