package com.thedims.snowgirl;
import net.minecraft.client.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import static com.thedims.snowgirl.Scene.*;
import java.util.*;

@EventBusSubscriber(modid="snowgirl_engine",value=Dist.CLIENT)
public class Playback {
 static Minecraft mc(){return Minecraft.getInstance();}
 static Scene scene; static Engine.Signal request,pending;
 private static VertexBake baked;
 public static void invalidateBake(){baked=null;}
 public static void previewBake(java.nio.file.Path dir)throws java.io.IOException{
  if(!editing||scene==null)throw new IllegalStateException("请在预览中加载烘焙");
  baked=VertexBake.load(dir);
 }
 static Vec3 origin; static Entity old,eye,anchor; static CameraType view;
 static float returnBlend;
 static boolean editing;
 static float lastFov=70,blendFov,partial=1;
 private static com.mojang.blaze3d.pipeline.TextureTarget studioTarget;
 private static ResourceLocation studioTexture;
 private static final Set<Track> unavailable=new HashSet<>();
 public static String studioWarning(){return unavailable.isEmpty()?"":"有 "+unavailable.size()+" 个对象无法独立预览，请切换到世界模式";}
 private static Scene studioScene;
 private static long studioTime,studioBase;
 private static double studioStart;
 private static boolean studioPlaying,studioFree;private static Key studioEye=new Key();
 public static void studioFreeView(Key eye){studioFree=true;studioEye=eye.copy();}
 public static void studioTrackView(){studioFree=false;}
 public static void studioFreeEye(Key eye){studioEye=eye.copy();}
 public static Key studioCurrentView(){
  if(studioFree)return studioEye.copy();
  Track cam=null;
  for(var a:studioScene.tracks)if(a.kind.equals("camera")&&(cam==null||a.keys.getFirst().t<=studioTime&&a.keys.getFirst().t>=cam.keys.getFirst().t))cam=a;
  var view=studioScene.worldKey(cam,studioTime);
  for(var a:studioScene.tracks)if(a.name.equals(cam.target)){
   var p=studioScene.worldKey(a,studioTime);double x=p.x-view.x,z=p.z-view.z;
   view.yaw=(float)Math.toDegrees(Math.atan2(-x,z));view.pitch=(float)Math.toDegrees(Math.atan2(view.y-p.y,Math.hypot(x,z)));
  }
  view.yaw+=view.shake*(float)Math.sin(studioTime*4d);view.pitch+=view.shake*(float)Math.cos(studioTime*3d);
  return view;
 }
 public static boolean studioActive(){return studioScene!=null;}
 public static boolean studioOwns(Scene value){return studioScene==value;}
 public static long studioTime(){return studioTime;}
 public static void studioStart(Scene value,long at){unavailable.clear();StudioAssets.preload(value);studioScene=value;studioTime=Math.clamp(at,0,value.editableLength());studioBase=studioTime;studioStart=net.minecraft.Util.getMillis()/50d;studioPlaying=false;studioFree=false;}
 public static void studioStop(){boolean active=studioScene!=null;if(active)StudioAssets.release(studioScene);studioScene=null;studioPlaying=false;unavailable.clear();if(studioTarget!=null){studioTarget.destroyBuffers();studioTarget=null;}if(studioTexture!=null){mc().getTextureManager().release(studioTexture);studioTexture=null;}if(active){StudioBlockEntities.clear();StudioEntities.clear();GlbRenderer.clear();}}
 public static void studioSeek(long at){if(studioScene!=null){studioTime=Math.clamp(at,0,studioScene.editableLength());studioBase=studioTime;studioStart=net.minecraft.Util.getMillis()/50d;}}
 public static void studioResume(){if(studioScene!=null){studioPlaying=true;studioBase=studioTime;studioStart=net.minecraft.Util.getMillis()/50d;}}
 public static void studioPause(){if(studioPlaying)studioTick();studioPlaying=false;}
 static void studioTick(){if(studioPlaying&&studioScene!=null){double now=net.minecraft.Util.getMillis()/50d;studioTime=Math.min(studioScene.length,studioBase+Math.max(0,(long)((now-studioStart)*studioScene.speed)));if(studioTime>=studioScene.length)studioPlaying=false;}}
 static Shot entry,fixedExit;
 static Camera probe;
 static CameraBridge bridge;
 record Shot(Vec3 pos,float yaw,float pitch,float fov){
  static Shot read(Camera c,float fov){return new Shot(c.getPosition(),c.getYRot(),c.getXRot(),fov);}
 }
 public static Key capturedKey(long tick){
  if(entry==null)throw new IllegalStateException("请先预览工程");
  Vec3 v=entry.pos.subtract(origin);Key k=new Key();k.t=tick;k.x=(float)v.x;k.y=(float)v.y;k.z=(float)v.z;
  k.yaw=entry.yaw;k.pitch=entry.pitch;k.fov=Math.clamp(entry.fov,1f,175f);return k;
 }
 static CameraType destination(){return switch(scene.endView){
  case "first"->CameraType.FIRST_PERSON;case "back"->CameraType.THIRD_PERSON_BACK;case "front"->CameraType.THIRD_PERSON_FRONT;default->view;
 };}
 static boolean restoreEntity(){return scene.endView.equals("restore")||scene.endView.equals("free");}
 static Shot target(){
  var m=mc();var type=destination();
  if(restoreEntity()){
   Shot external=bridge.target(entry);if(external!=null)return external;
   if(old!=m.player)return entry;
  }
  probe.setup(m.level,m.player,!type.isFirstPerson(),type.isMirrored(),partial);
  return Shot.read(probe,lastFov);
 }
 static float ease(float u,String curve){return switch(curve){case "in"->u*u;case "out"->u*(2-u);case "linear"->u;default->u*u*(3-2*u);};}
 static Vec3 clip(Vec3 from,Vec3 to){
  var hit=mc().level.clip(new net.minecraft.world.level.ClipContext(from,to,net.minecraft.world.level.ClipContext.Block.VISUAL,net.minecraft.world.level.ClipContext.Fluid.NONE,mc().player));
  if(hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS)return to;
  return from.add(to.subtract(from).normalize().scale(Math.max(0,from.distanceTo(hit.getLocation())-.18)));
 }
 static long time,base; static double start; static boolean paused;
 static Key editorEye;
 public static boolean observing(){return editing&&editorEye!=null&&active()&&mc().getCameraEntity()==eye;}
 @SubscribeEvent static void editorDistance(CalculateDetachedCameraDistanceEvent e){
  if(observing()&&e.getCamera()==mc().gameRenderer.getMainCamera())e.setDistance(0);
 }
 public static void editorView(Key k){
  if(!editing||!active())return;
  editorEye=k;
  mc().options.setCameraType(k==null?CameraType.FIRST_PERSON:CameraType.THIRD_PERSON_BACK);
  update();
 }
 public static Key currentView(){
  var k=lens.copy();var v=eye.getEyePosition().subtract(origin);
  k.x=(float)v.x;k.y=(float)v.y;k.z=(float)v.z;k.yaw=eye.getYRot();k.pitch=eye.getXRot();k.shake=0;
  k.fov=lens.fov+(blendFov-lens.fov)*returnBlend;return k;
 }
 static Key lens; static Map<Track,Entity> actors=new HashMap<>();
 public static long time(){return time;}
 public static boolean active(){return scene!=null;}
 public static Scene read(String id)throws Exception{
  try(var r=mc().getResourceManager().openAsReader(ResourceLocation.parse(id).withPrefix("cine/").withSuffix(".json"))){return JSON.fromJson(r,Scene.class).check();}
 }
 public static void play(Scene s){begin(s,false);}
 public static void preview(Scene s){begin(s,true);}
 public static Vec3 previewOrigin(){return origin;}
 private static Entity source(Track a){
  if(!mc().level.dimension().location().toString().equals(a.sourceDimension))return null;
  for(var entity:mc().level.entitiesForRendering())if(entity.getStringUUID().equals(a.sourceEntity)&&BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals(a.id))return entity;
  return null;
 }
 private static Key targetKey(Track a){
  var k=scene.worldKey(a,time);
  if(!"real".equals(a.bindingKind)||!mc().level.dimension().location().toString().equals(a.sourceDimension))return k;
  Vec3 pos;
  if("block".equals(a.kind))pos=new net.minecraft.core.BlockPos(a.sourceX,a.sourceY,a.sourceZ).getCenter();
  else {var entity=source(a);if(entity==null)return k;pos=entity.getEyePosition();}
  var d=pos.subtract(origin);k.x=(float)d.x;k.y=(float)d.y;k.z=(float)d.z;return k;
 }
 static void begin(Scene s,boolean preview){
  var m=mc();s.check();var c=m.gameRenderer.getMainCamera();
  if(!active()&&c.getEntity()==m.getCameraEntity())entry=Shot.read(c,lastFov);
  stop();StudioAssets.preload(s);editing=preview;origin=m.player.position();old=m.getCameraEntity();view=m.options.getCameraType();
  if(entry==null)entry=new Shot(m.player.getEyePosition(),m.player.getYRot(),m.player.getXRot(),lastFov);
  if(!s.anchorEntity.isEmpty()){
   Entity closest=null;
   for(Entity e:m.level.entitiesForRendering())if(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals(s.anchorEntity)&&(closest==null||e.distanceToSqr(m.player)<closest.distanceToSqr(m.player)))closest=e;
   if(closest!=null){anchor=closest;origin=closest.position();}
  }
  eye=new RemotePlayer(m.level,m.player.getGameProfile());scene=s;paused=false;firstFrame=true;start=m.level.getGameTime();time=base=0;
  try{bridge=new CameraBridge();bridge.suspend();old=m.getCameraEntity();probe=new Camera();probe.setup(m.level,m.player,false,false,1);for(int i=0;i<32;i++)probe.tick();fixedExit=restoreEntity()?entry:target();update();m.options.setCameraType(CameraType.FIRST_PERSON);m.setCameraEntity(eye);KeyMapping.releaseAll();}catch(RuntimeException ex){stop();throw ex;}
 }
 public static void physics(String trackName,long tick,boolean takeover){
  if(scene!=null)MotionPhysics.trigger(scene,trackName,tick,takeover);
 }
 public static void pause(){paused=true;}
 private static boolean firstFrame;
 private static String subtitle;
 private static long subtitleTick;
 public static void resume(){if(scene!=null){seek(time);paused=false;}}
 public static void seek(long t){if(scene!=null){if(t!=time){subtitle=null;Dialogue.reset();}base=time=Math.clamp(t,0L,scene.length);start=mc().level.getGameTime();update();}}
 public static void stop(){finish("skip");}
 public static void reload(){stop();mc().reloadResourcePacks();}
 static void finish(String result){
  var m=mc();var msg=request;request=null;pending=null;
  baked=null;anchor=null;returnBlend=0;editorEye=null;subtitle=null;Dialogue.reset();
  EditorViewport.clear();
  GlbRenderer.clear();
  if(scene!=null){
   boolean apply=!editing&&result.equals("done");
   m.options.setCameraType(apply?destination():view);
   if(m.getCameraEntity()==eye)m.setCameraEntity((!apply||restoreEntity())&&old!=null&&!old.isRemoved()&&old.level()==m.level?old:m.player);
   boolean restore=!apply||restoreEntity();
   boolean valid=m.player!=null&&m.player.isAlive()&&m.level!=null&&eye.level()==m.level&&m.getCameraEntity()==(restore?old:m.player);
   MotionPhysics.reset(scene);StudioAssets.release(scene);scene=null;actors.clear();eye=old=null;probe=null;
   if(valid)bridge.finish(restore,m.options.getCameraType());
   bridge=null;
  }
  if(msg!=null&&m.getConnection()!=null)PacketDistributor.sendToServer(new Engine.Signal(result,msg.id(),msg.tick()));
 }
 static void error(Exception e){finish("error");com.mojang.logging.LogUtils.getLogger().error("雪羽播放异常",e);}
 static void receive(Engine.Signal s){try{switch(s.op()){
  case "play"->{stop();try{
   var show=read(s.id());
   var level=mc().level;
   pending=s;
   PermissionScreen.ask(s.id(),show,()->{
    if(pending!=s||mc().level!=level||mc().player==null)return;
    pending=null;
    try{play(show);start=s.tick();request=s;}catch(RuntimeException ex){request=s;throw ex;}
   },()->{if(pending==s){pending=null;if(mc().getConnection()!=null)PacketDistributor.sendToServer(new Engine.Signal("skip",s.id(),s.tick()));}});
  }catch(Exception ex){request=s;throw ex;}}
  case "cast"->{if(request!=null&&request.tick()==s.tick()&&request.id().equals(s.id()))request=s;}
  case "pause"->pause();case "resume"->resume();case "seek"->seek(s.tick());case "reload"->reload();default->stop();
 }}catch(Exception e){error(e);}}
 static void update(){
  Track cam=null;for(var a:scene.tracks)if(a.kind.equals("camera")&&(cam==null||a.keys.getFirst().t<=time&&a.keys.getFirst().t>=cam.keys.getFirst().t))cam=a;
  lens=scene.worldKey(cam,time);float yaw=lens.yaw,pitch=lens.pitch;
  for(var a:scene.tracks)if(a.name.equals(cam.target)){var p=targetKey(a);double x=p.x-lens.x,z=p.z-lens.z;yaw=(float)Math.toDegrees(Math.atan2(-x,z));pitch=(float)Math.toDegrees(Math.atan2(lens.y-p.y,Math.hypot(x,z)));}
  Vec3 p=origin.add(lens.x,lens.y,lens.z);
  boolean entering=time<scene.enterTicks;
  returnBlend=0;
  if(entering||(scene.returnTick>=0&&scene.returnTick<scene.length&&time>=scene.returnTick)){
   Shot dest=entering?entry:scene.followView?target():fixedExit;
   returnBlend=entering?1-ease((float)time/scene.enterTicks,scene.enterCurve):ease((float)(time-scene.returnTick)/(scene.length-scene.returnTick),scene.exitCurve);
   blendFov=dest.fov;
   p=p.lerp(dest.pos,returnBlend);
   if(scene.avoidWalls&&returnBlend>0)p=clip(dest.pos,p);
   yaw+=net.minecraft.util.Mth.wrapDegrees(dest.yaw-yaw)*returnBlend;
   pitch+=(dest.pitch-pitch)*returnBlend;
  }
  if(editorEye!=null){lens=editorEye;p=origin.add(lens.x,lens.y,lens.z);yaw=lens.yaw;pitch=lens.pitch;returnBlend=0;}
  float shake=lens.shake*(1-returnBlend);
  eye.moveTo(p.x,p.y-eye.getEyeHeight(),p.z,yaw+shake*(float)Math.sin(time*4),pitch+shake*(float)Math.cos(time*3));eye.setYHeadRot(eye.getYRot());((RemotePlayer)eye).yHeadRotO=eye.getYRot();eye.setOldPosAndRot();
 }
 @SubscribeEvent static void frame(net.neoforged.neoforge.client.event.RenderFrameEvent.Pre e){if(scene==null)return;try{
  var m=mc();if(m.level==null||m.player==null||eye.level()!=m.level||m.getCameraEntity()!=eye||!m.player.isAlive()){stop();return;}
  partial=e.getPartialTick().getGameTimeDeltaPartialTick(false);
  if(!paused){long prev=time;double now=m.level.getGameTime()+e.getPartialTick().getGameTimeDeltaPartialTick(false);time=base+Math.min(scene.length-base,(long)(Math.max(0,now-start)*scene.speed));
   if(firstFrame&&prev==0)prev=-1;
   firstFrame=false;
   if(time>prev&&!scene.logic.nodes().isEmpty()){
    long first=prev+1;
    if(time-first>255)time=first+255;
    var result=Dialogue.advance(scene.logic,first,(int)(time-first+1),java.util.Map.of());
    if(Dialogue.waiting()){time=Dialogue.tick();pause();}
    if(!result.success())throw new IllegalArgumentException(result.errors().getFirst().toString());
    for(var effect:result.effects())if(effect.op()==LogicGraph.Op.EMIT&&effect.value().type()==LogicGraph.Type.STRING)
     {subtitle=(String)effect.value().raw();subtitleTick=effect.tick();}
   }
   for(var c:scene.cues)if(prev<c.t()&&time>=c.t()){
    if(c.type().equals("sound")&&StudioAssets.allowSound(scene,c))m.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.parse(c.value())),1));
    if(c.type().equals("particle"))for(int i=0;i<StudioAssets.particleCount();i++)m.level.addParticle(net.minecraft.core.particles.ParticleTypes.END_ROD,origin.x,origin.y+2,origin.z+4,Math.random()*.3-.15,Math.random()*.2,Math.random()*.3-.15);
   }
   if(time>=scene.length&&!Dialogue.waiting()){if(!editing){finish("done");return;}time=scene.length;paused=true;}
  }update();
 }catch(Exception ex){error(ex);}}
 @SubscribeEvent static void cameraTick(ClientTickEvent.Post e){if(probe!=null)probe.tick();}
 @SubscribeEvent static void leave(ClientPlayerNetworkEvent.LoggingOut e){request=null;stop();entry=null;}
 @SubscribeEvent static void key(InputEvent.Key e){if(e.getAction()==1&&e.getKey()==80&&(e.getModifiers()&3)==3&&mc().screen==null&&mc().player!=null){PermissionScreen.manage();return;}if(active()&&mc().screen==null&&e.getAction()==1){if(e.getKey()==256||e.getKey()==259)stop();else if(e.getKey()==32){if(paused)resume();else pause();}}}
 @SubscribeEvent static void input(MovementInputUpdateEvent e){if(active()){var i=e.getInput();i.forwardImpulse=i.leftImpulse=0;i.up=i.down=i.left=i.right=i.jumping=i.shiftKeyDown=false;}}
 @SubscribeEvent static void click(InputEvent.InteractionKeyMappingTriggered e){if(active()){e.setSwingHand(false);e.setCanceled(true);}}
 public static boolean studioPlayerHidden;
 @SubscribeEvent static void hideEditor(RenderPlayerEvent.Pre e){if((active()&&editing||studioPlayerHidden)&&e.getEntity()==mc().player)e.setCanceled(true);}
 @SubscribeEvent static void hand(RenderHandEvent e){if(active())e.setCanceled(true);}
 @SubscribeEvent static void angle(ViewportEvent.ComputeCameraAngles e){if(active()&&e.getCamera()==mc().gameRenderer.getMainCamera()&&e.getCamera().getEntity()==eye&&lens!=null){e.setRoll(lens.roll*(1-returnBlend));e.setYaw(eye.getYRot());e.setPitch(eye.getXRot());}}
 @SubscribeEvent static void fov(ViewportEvent.ComputeFov e){if(e.usedConfiguredFov()){if(!active())lastFov=(float)e.getFOV();else if(e.getCamera().getEntity()==eye&&lens!=null)e.setFOV(lens.fov+(blendFov-lens.fov)*returnBlend);}}
 @SubscribeEvent static void gui(RenderGuiEvent.Pre e){if(!active())return;e.setCanceled(true);var g=e.getGuiGraphics();int w=g.guiWidth(),h=g.guiHeight();
  g.fill(0,0,w,h/10,0xff000000);g.fill(0,h-h/10,w,h,0xff000000);
  Dialogue.render(g,time);
  if(subtitle!=null&&time>=subtitleTick&&time-subtitleTick<40){
   var lines=mc().font.split(net.minecraft.network.chat.Component.literal(subtitle),w-32);
   int y=h-h/10-lines.size()*10-4;
   for(var line:lines){g.drawCenteredString(mc().font,line,w/2,y,0xffffff);y+=10;}
  }
  for(var c:scene.cues)if(c.t()<=time&&time<c.t()+c.duration())switch(c.type()){
   case "text"->g.drawCenteredString(mc().font,c.value(),w/2,h-h/17,0xffffff);
   case "flash","fade","in"->{float u=(float)(time-c.t())/c.duration();g.fill(0,0,w,h,((int)(255*(c.type().equals("fade")?u:1-u))<<24)|(c.type().equals("flash")?0xffffff:0));}
  }
 }
 public static org.joml.Quaternionf orientation(Key view){
  return new org.joml.Quaternionf().rotateZ((float)Math.toRadians(view.roll)).rotateX((float)Math.toRadians(view.pitch)).rotateY((float)Math.toRadians(view.yaw+180));
 }
 public static org.joml.Vector3f studioProject(Key at,int width,int height){
  var view=studioCurrentView();var v=new org.joml.Vector3f(at.x-view.x,at.y-view.y,at.z-view.z).rotate(orientation(view));
  if(v.z>=-.05f)return null;
  float scale=(float)(height/(-2*v.z*Math.tan(Math.toRadians(view.fov)*.5)));
  return v.set(width*.5f+v.x*scale,height*.5f-v.y*scale,-v.z);
 }
 private static void grid(org.joml.Matrix4f pose){
  RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
  var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
  for(int i=-32;i<=32;i++){
   int c=i==0?0xff7797c7:i%4==0?0xff485e7d:0xff31425b;
   float d=i%4==0?.012f:.006f;
   mesh.addVertex(pose,i-d,0,-32).setColor(c);mesh.addVertex(pose,i-d,0,32).setColor(c);mesh.addVertex(pose,i+d,0,32).setColor(c);mesh.addVertex(pose,i+d,0,-32).setColor(c);
   mesh.addVertex(pose,-32,0,i-d).setColor(c);mesh.addVertex(pose,-32,0,i+d).setColor(c);mesh.addVertex(pose,32,0,i+d).setColor(c);mesh.addVertex(pose,32,0,i-d).setColor(c);
  }
  BufferUploader.drawWithShader(mesh.buildOrThrow());
 }
 public static void studioRender(int guiX,int guiY,int guiWidth,int guiHeight,net.minecraft.client.gui.GuiGraphics gui,boolean showGrid){
  if(studioScene==null||guiWidth<2||guiHeight<2)return;
  studioTick();var m=mc();gui.flush();double scale=m.getWindow().getGuiScale()*gui.pose().last().pose().m00();
  int w=Math.max(1,(int)Math.round(guiWidth*scale)),h=Math.max(1,(int)Math.round(guiHeight*scale));
  if(studioTarget==null){studioTarget=new com.mojang.blaze3d.pipeline.TextureTarget(w,h,true,true);studioTexture=ResourceLocation.fromNamespaceAndPath("snowgirl_engine","studio_stage");m.getTextureManager().register(studioTexture,new net.minecraft.client.renderer.texture.AbstractTexture(){public void load(net.minecraft.server.packs.resources.ResourceManager manager){}@Override public int getId(){return studioTarget.getColorTextureId();}});}
  else if(studioTarget.width!=w||studioTarget.height!=h)studioTarget.resize(w,h,true);
  var target=studioTarget;var stack=new PoseStack();var buf=m.renderBuffers().bufferSource();
  var projection=new org.joml.Matrix4f(RenderSystem.getProjectionMatrix());
  var model=RenderSystem.getModelViewStack();model.pushMatrix();model.identity();RenderSystem.applyModelViewMatrix();
  try{
   RenderSystem.enableDepthTest();RenderSystem.depthMask(true);target.setClearColor(.095f,.14f,.21f,1);target.clear(Minecraft.ON_OSX);target.bindWrite(true);
   var view=studioCurrentView();float fov=Math.clamp(view.fov,1f,175f);
   RenderSystem.setProjectionMatrix(new org.joml.Matrix4f().perspective((float)Math.toRadians(fov),(float)w/h,.05f,1000f),VertexSorting.DISTANCE_TO_ORIGIN);
   stack.mulPose(orientation(view));stack.translate(-view.x,-view.y,-view.z);
   if(showGrid){RenderSystem.disableCull();try{grid(stack.last().pose());}finally{RenderSystem.enableCull();}}
   drawBackdrop(studioScene,studioTime,stack,buf,Vec3.ZERO,new Vec3(view.x,view.y,view.z));
   unavailable.retainAll(studioScene.tracks);
   for(var a:studioScene.tracks){if(a.kind.equals("camera")||a.kind.equals("bone")||studioTime<a.keys.getFirst().t)continue;

    if(unavailable.contains(a))continue;
    var k=studioScene.worldKey(a,studioTime);stack.pushPose();try{stack.translate(k.x,k.y,k.z);stack.mulPose(k.rotation());stack.scale(k.sx(),k.sy(),k.sz());
     if(StudioAssets.handleMissing(studioScene,a,stack,buf))continue;
     var id=ResourceLocation.parse(a.id);
     if((a.kind.equals("item")||a.kind.equals("entity"))&&id.equals(StudioModels.CART)){
      StudioModels.cart(stack,buf,a.kind.equals("entity"));continue;
     }
     if(a.kind.equals("entity")&&id.equals(StudioModels.PACKAGE)){
      StudioModels.packageBox(stack,buf);continue;
     }
     if((a.kind.equals("block")||a.kind.equals("item"))&&StudioModels.machine(id,stack,buf,studioTime()))continue;
     switch(a.kind){
      case "block"->{if(!StudioAssets.block(id,stack,buf,studioTime))unavailable.add(a);}
      case "item"->StudioAssets.item(id,stack,buf);
      case "entity"->{if(!StudioEntities.draw(id,stack,buf,studioTime) && !StudioAssets.substitute(id,stack,buf))unavailable.add(a);}
      case "glb"->GlbRenderer.draw(id,a,studioScene,studioTime,stack,buf);
      case "geo"->Geo.draw(id,a,studioScene,studioTime,stack,buf);
      case "player"->drawPlayers(a,studioScene,stack,buf,studioTime,null,previewCount);
      default->unavailable.add(a);
     }
    }catch(RuntimeException ex){unavailable.add(a);com.mojang.logging.LogUtils.getLogger().warn("独立舞台无法绘制 {}",a.id,ex);}finally{stack.popPose();}
   }
   buf.endBatch();
  }finally{
   model.popMatrix();RenderSystem.applyModelViewMatrix();RenderSystem.setProjectionMatrix(projection,VertexSorting.ORTHOGRAPHIC_Z);
   m.getMainRenderTarget().bindWrite(true);RenderSystem.disableBlend();RenderSystem.setShaderColor(1,1,1,1);
  }
  RenderSystem.disableDepthTest();gui.blit(studioTexture,guiX,guiY,guiWidth,guiHeight,0f,(float)h,w,-h,w,h);RenderSystem.enableDepthTest();
 }
 public static int previewCount=1;
 static Vec3 playerOffset(int i){
  int slot=i%5;
  return new Vec3((slot%2==0?1:-1)*((slot+1)/2)*1.25,0,-1.4*(i/5));
 }
 private static net.minecraft.world.level.block.state.BlockState backdropState(String text){
  try{
   return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),text,false).blockState();
  }catch(com.mojang.brigadier.exceptions.CommandSyntaxException ex){return net.minecraft.world.level.block.Blocks.BARRIER.defaultBlockState();}
 }
 private static void drawBackdrop(Scene source,long tick,PoseStack stack,net.minecraft.client.renderer.MultiBufferSource buf,Vec3 offset,Vec3 eyePos){
  if(source.backdrops.isEmpty())return;
  double radius=mc().options.getEffectiveRenderDistance()*16.0;
  var blocks=source.backdropAt(tick,(b,c)->eyePos.distanceToSqr((double)b.x+c.x+8,(double)b.y+c.y+8,(double)b.z+c.z+8)<=(radius+14)*(radius+14));
  var states=new HashMap<String,net.minecraft.world.level.block.state.BlockState>();
  var renderer=mc().getBlockRenderer();
  for(var entry:blocks.entrySet()){
   var pos=entry.getKey();if(eyePos.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)>radius*radius)continue;
   var state=states.computeIfAbsent(entry.getValue().state,Playback::backdropState);
   if(state.isAir())continue;
   stack.pushPose();try{
    stack.translate(offset.x+pos.getX(),offset.y+pos.getY(),offset.z+pos.getZ());
    renderer.renderSingleBlock(state,stack,buf,15728880,655360);
   }finally{stack.popPose();}
  }
 }
 public static void drawTakePlayers(RenderLevelStageEvent event,Scene source,Vec3 fixedOrigin,long tick){
  if(active()||event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
  var stack=event.getPoseStack();var buf=mc().renderBuffers().bufferSource();
  var d=fixedOrigin.subtract(event.getCamera().getPosition());
  boolean drawn=false;
  try{
   for(var track:source.tracks){
    if(!"player".equals(track.kind)||track.visibilityPaused||!"virtual".equals(track.bindingKind)
      ||track.keys.isEmpty()||tick<track.keys.getFirst().t)continue;
    var k=source.worldKey(track,tick);stack.pushPose();
    try{
     stack.translate(d.x+k.x,d.y+k.y,d.z+k.z);stack.mulPose(k.rotation());stack.scale(k.sx(),k.sy(),k.sz());
     drawn=true;drawPlayers(track,source,stack,buf,tick,null,1);
    }finally{stack.popPose();}
   }
  }finally{if(drawn)buf.endBatch();}
 }
 static void drawPlayers(Track a,Scene s,PoseStack stack,net.minecraft.client.renderer.MultiBufferSource buf,long tick,Engine.Signal signal,int count){
  String id=a.id,role="snowgirl:trigger";
  boolean trigger=id.startsWith(role);
  if(!trigger)count=1;
  else if(signal!=null)count=signal.cast().size();
  String kind=a.appearance==null||a.appearance.isBlank()||a.appearanceKind==null?"":a.appearanceKind;
  ResourceLocation model=kind.equals("glb")||kind.equals("geo")?ResourceLocation.parse(a.appearance):null;
  for(int i=0;i<count;i++){
   stack.pushPose();try{
    var offset=playerOffset(i);
    stack.translate(offset.x,offset.y,offset.z);
    switch(kind){
     case "glb"->GlbRenderer.draw(model,a,s,tick,stack,buf);
     case "geo"->Geo.draw(model,a,s,tick,stack,buf);
     case "player"->PlayerSkins.render(a.appearance,stack,buf,tick,s,a);
     default->{
      String actor=trigger&&signal!=null?"snowgirl:profile/"+signal.cast().get(i)+id.substring(role.length()):i==0?id:
       "minecraft:textures/entity/player/"+(i%2==1?"slim/alex.png":"wide/steve.png");
      PlayerSkins.render(actor,stack,buf,tick,s,a);
     }
    }
   }finally{stack.popPose();}
  }
 }
 @SubscribeEvent static void world(RenderLevelStageEvent e){if(!active()||e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
  var m=mc();var stack=e.getPoseStack();var buf=m.renderBuffers().bufferSource();var d=origin.subtract(e.getCamera().getPosition());
  if(editing)EditorViewport.frame(e);
  int actorIndex=0;
  try{
   drawBackdrop(scene,time,stack,buf,d,d.scale(-1));
   for(var a:scene.tracks){if(a.kind.equals("camera")||a.kind.equals("bone")||time<a.keys.getFirst().t)continue;
   if(a.visibilityPaused||a.bindingKind.equals("real"))continue;
   if(baked!=null&&a.physics==null&&a.parent.isEmpty()&&baked.replay(a.name,time,stack,buf,d.x,d.y,d.z))continue;
   boolean mapped="mapped".equals(a.bindingKind);
   var k=scene.worldKey(a,time);stack.pushPose();try{stack.translate(d.x+k.x,d.y+k.y,d.z+k.z);
    if("player".equals(a.kind)||"entity".equals(a.kind))Dialogue.bubble(stack,buf,time,actorIndex++);
    stack.mulPose(k.rotation());stack.scale(k.sx(),k.sy(),k.sz());
    if(StudioAssets.handleMissing(scene,a,stack,buf))continue;
    var id=ResourceLocation.parse(a.id);switch(a.kind){
     case "block"->{
      var state=BuiltInRegistries.BLOCK.get(id).defaultBlockState();
      if(mapped&&m.level.dimension().location().toString().equals(a.sourceDimension)){
       var pos=new net.minecraft.core.BlockPos(a.sourceX,a.sourceY,a.sourceZ);
       if(m.level.hasChunkAt(pos)&&m.level.getBlockState(pos).is(state.getBlock()))state=m.level.getBlockState(pos);
      }
      stack.translate(-.5,-.5,-.5);m.getBlockRenderer().renderSingleBlock(state,stack,buf,15728880,655360);
     }
     case "entity"->{
      var live=mapped?source(a):null;
      if(live!=null)m.getEntityRenderDispatcher().render(live,0,0,0,live.getYRot(),partial,stack,buf,15728880);
      else {var mob=actors.computeIfAbsent(a,x->BuiltInRegistries.ENTITY_TYPE.get(id).create(m.level));if(mob!=null){mob.tickCount=(int)(time%Integer.MAX_VALUE);mob.setPos(origin.add(k.x,k.y,k.z));m.getEntityRenderDispatcher().render(mob,0,0,0,0,0,stack,buf,15728880);}}
     }
     case "item"->m.getItemRenderer().renderStatic(BuiltInRegistries.ITEM.get(id).getDefaultInstance(),net.minecraft.world.item.ItemDisplayContext.FIXED,15728880,655360,stack,buf,m.level,0);
     case "glb"->GlbRenderer.draw(id,a,scene,time,stack,buf);
     case "geo"->Geo.draw(id,a,scene,time,stack,buf);
     case "player"->drawPlayers(a,scene,stack,buf,time,request,editing?previewCount:1);
     default->{}
    }
   }finally{stack.popPose();}
  }buf.endBatch();}catch(Exception ex){error(ex);}
 }
}
