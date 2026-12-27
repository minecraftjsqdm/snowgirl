package com.thedims.snowgirl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.CameraType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

// 只接管播放前已经启用的相机，不注册快捷键或修改模组配置文件。
final class CameraBridge {
 private static final String SHOULDER="com.github.exopandora.shouldersurfing.api.client.";
 private static final String FREE="net.xolt.freecam.Freecam";
 private static final String TWEAK="fi.dy.masa.tweakeroo.";
 private Class<?> api,perspective;
 private Object shoulder,toggle;
 private boolean offset,detached;
 private Vec3 position,playerPosition;
 private float yaw,pitch;
 private final Minecraft mc=Minecraft.getInstance();
 private void warn(Throwable ex){com.mojang.logging.LogUtils.getLogger().warn("雪羽：外部视角切换失败",ex);}
 private void perspective(String name)throws ReflectiveOperationException{
  if(shoulder!=null)api.getMethod("changePerspective",perspective).invoke(shoulder,perspective.getField(name).get(null));
 }
 private Entity camera()throws ReflectiveOperationException{
  if(toggle!=null)return (Entity)Class.forName(TWEAK+"util.CameraEntity").getMethod("getCamera").invoke(null);
  return (Entity)Class.forName(FREE).getMethod("getFreeCamera").invoke(null);
 }
 private boolean enabled()throws ReflectiveOperationException{
  return toggle!=null?(boolean)toggle.getClass().getMethod("getBooleanValue").invoke(toggle):(boolean)Class.forName(FREE).getMethod("isEnabled").invoke(null);
 }
 private void switchCamera(boolean on)throws ReflectiveOperationException{
  if(enabled()==on)return;
  if(toggle!=null)toggle.getClass().getMethod("setBooleanValue",boolean.class).invoke(toggle,on);
  else Class.forName(FREE).getMethod("toggle").invoke(null);
 }
 void suspend(){
  Entity e=mc.getCameraEntity();playerPosition=mc.player.position();
  try{
   String type=e.getClass().getName();
   if(type.equals(TWEAK+"util.CameraEntity")||type.equals("net.xolt.freecam.util.FreeCamera" )||net.neoforged.fml.ModList.get().isLoaded("freecam")){
    if(type.equals(TWEAK+"util.CameraEntity"))toggle=Class.forName(TWEAK+"config.FeatureToggle").getField("TWEAK_FREE_CAMERA").get(null);
    if(enabled()&&camera()!=null){
     Entity c=camera();position=c.position();yaw=c.getYRot();pitch=c.getXRot();
     switchCamera(false);detached=!enabled();
    }
   }
  }catch(ReflectiveOperationException|LinkageError|RuntimeException ex){warn(ex);}
  if(!net.neoforged.fml.ModList.get().isLoaded("shouldersurfing"))return;
  try{
   api=Class.forName(SHOULDER+"IShoulderSurfing");perspective=Class.forName(SHOULDER+"Perspective");
   shoulder=api.getMethod("getInstance").invoke(null);offset=(boolean)api.getMethod("isShoulderSurfing").invoke(shoulder);
   if(offset)perspective("FIRST_PERSON");
  }catch(ReflectiveOperationException|LinkageError|RuntimeException ex){warn(ex);}
 }
 Playback.Shot target(Playback.Shot entry){
  if(detached)return entry;
  if(!offset)return null;
  return new Playback.Shot(entry.pos().add(mc.player.position().subtract(playerPosition)),entry.yaw(),entry.pitch(),entry.fov());
 }
 void finish(boolean restore,CameraType type){
  try{
   if(offset||!restore)perspective(restore?"SHOULDER_SURFING":type.name());
  }catch(ReflectiveOperationException|LinkageError|RuntimeException ex){warn(ex);}
  if(!restore||!detached)return;
  try{
   switchCamera(true);
   if(!enabled())return;
   Entity c=camera();if(c==null||c==mc.player)return;
   c.moveTo(position.x,position.y,position.z,yaw,pitch);c.setYHeadRot(yaw);c.setOldPosAndRot();
   if(toggle!=null)c.getClass().getMethod("setCameraRotations",float.class,float.class).invoke(c,yaw,pitch);
  }catch(ReflectiveOperationException|LinkageError|RuntimeException ex){warn(ex);}
 }
}
