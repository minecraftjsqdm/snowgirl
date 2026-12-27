package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Playback;
import com.thedims.snowgirl.Scene.Key;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;

public final class FieldTools {
 private static Studio studio;
 private static boolean busy,live;
 private static long entered;
 private static net.minecraft.world.entity.Entity observer;
 private static net.minecraft.client.CameraType camera;
 public static boolean active(){return studio!=null;}
 static void enter(Studio p){enter(p,false);}
 static void enter(Studio p,boolean realtime){
  if(active())return;
  if(!StudioWorld.managed())throw new IllegalStateException("请在摄影棚中使用");
  var m=Minecraft.getInstance();var server=m.getSingleplayerServer();var player=m.player;
  String project;
  try{project=Projects.id(p.journal.file);}catch(java.io.IOException ex){throw new IllegalStateException("无法识别工程",ex);}
  if(p.playing)p.t=Playback.time();
  p.playing=false;Playback.pause();Playback.seek(p.t);
  var origin=BlockPos.containing(Playback.previewOrigin());
  var backdrop=java.util.Map.copyOf(p.s.backdropAt(p.t));
  studio=p;live=realtime;entered=p.t;busy=true;
  observer=m.getCameraEntity();camera=m.options.getCameraType();
  long tick=entered;var uuid=player.getUUID();
  server.submit(()->{
   var user=server.getPlayerList().getPlayer(uuid);
   if(user==null||user.serverLevel()!=server.overworld()||!user.isCreative())throw new IllegalStateException("请使用摄影棚创造模式");
   StageBlock.supply(user);
   try{StageSession.begin(server.overworld(),project,tick,realtime,origin,backdrop);}
   catch(java.io.IOException ex){throw new java.io.UncheckedIOException(ex);}
   return true;
  }).whenCompleteAsync((ok,error)->{
   if(studio!=p||m.getSingleplayerServer()!=server)return;
   busy=false;
   if(error!=null){studio=null;observer=null;p.message="进入布景失败："+error.getMessage();return;}
   Playback.studioPlayerHidden=false;m.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
   m.setCameraEntity(player);m.setScreen(null);
  },m);
 }
 private static void leave(Runnable after){
  if(busy||studio==null)return;
  var m=Minecraft.getInstance();var server=m.getSingleplayerServer();var p=studio;
  if(server==null)return;
  busy=true;
  server.submit(()->{
   try{return StageSession.finish(server.overworld());}
   catch(java.io.IOException ex){throw new java.io.UncheckedIOException(ex);}
  }).whenCompleteAsync((changes,error)->{
   if(studio!=p||m.getSingleplayerServer()!=server)return;
   busy=false;
   if(error!=null){m.player.displayClientMessage(Component.literal("布景保存失败，请重试："+error.getMessage()),false);return;}
   studio=null;Playback.studioPlayerHidden=true;m.options.setCameraType(camera);
   if(observer!=null&&!observer.isRemoved())m.setCameraEntity(observer);
   observer=null;p.t=entered;m.setScreen(p);
   if(!changes.isEmpty()||after!=null)p.run(()->{
    String name=live?"实时录制":"玩家布景";
    for(var frame:changes.entrySet())BuildingScreen.appendFrame(p.s,name,frame.getKey(),frame.getValue());
    if(after!=null)after.run();
    p.s.check();
   });
   p.locate(entered);
  },m);
 }
 private static Rect2i returnButton(Screen screen){
  if(!active()||!(screen instanceof AbstractContainerScreen<?> inv))return null;
  if(!(inv instanceof CreativeModeInventoryScreen||inv instanceof InventoryScreen||
      inv.getClass().getName().equals("com.homemine.creativewell.client.CreativeGridScreen")))return null;
  int left=inv.getGuiLeft(),right=left+inv.getXSize(),y=Math.max(6,inv.getGuiTop());
  if(left>=96)return new Rect2i(left-92,y,86,21);
  if(right+96<=inv.width)return new Rect2i(right+6,y,86,21);
  // 全宽物品栏的搜索框贴着顶边，底部快捷栏下方留有 14 像素。
  return new Rect2i(inv.width/2-43,Math.min(inv.height-15,inv.getGuiTop()+inv.getYSize()-13),86,14);
 }
 public static boolean clickReturn(AbstractContainerScreen<?> inv,double x,double y,int button){
  var r=returnButton(inv);if(r==null||!r.contains((int)x,(int)y))return false;
  if(button==0&&!busy&&inv.getMenu().getCarried().isEmpty()){
   inv.onClose();leave(null);
  }
  return true;
 }
 static void register(){
  var bus=NeoForge.EVENT_BUS;
  // CreativeWell 会清理外部控件，绘制和点击共用同一个屏幕区域。
  bus.addListener((ScreenEvent.Render.Post e)->{
   var r=returnButton(e.getScreen());if(r==null)return;
   var inv=(AbstractContainerScreen<?>)e.getScreen();
   boolean carrying=!inv.getMenu().getCarried().isEmpty();
   boolean hot=r.contains(e.getMouseX(),e.getMouseY());
   var g=e.getGuiGraphics();var font=StudioFont.current(Minecraft.getInstance());
   String text=busy?"正在返回…":carrying?"请先放下物品":"返回编辑器";
   g.pose().pushPose();g.pose().translate(0,0,400);
   int x=r.getX(),y=r.getY(),w=r.getWidth(),h=r.getHeight();
   StudioFont.rounded(g,x,y,w,h,busy||carrying?Studio.FIELD:hot?Studio.PRIMARY_HOVER:Studio.BLUE);
   StudioFont.text(g,font,text,x+(w-font.width(text))/2,y+(h-font.lineHeight)/2,busy||carrying?Studio.MUTE:Studio.PAPER,true);
   g.pose().popPose();
  });
  bus.addListener((ClientPlayerNetworkEvent.LoggingOut e)->{studio=null;observer=null;busy=false;BlockMask.clear();});
  bus.addListener((RenderGuiEvent.Post e)->{
   var m=Minecraft.getInstance();var p=studio;if(p==null||m.screen!=null)return;
   var g=e.getGuiGraphics();int w=Math.min(355,g.guiWidth()-10);
   g.pose().pushPose();g.pose().translate((g.guiWidth()-w)/2-5,0,0);
   g.fill(5,5,5+w,49,0xcc192232);
   g.drawString(StudioFont.current(m),StudioFont.current(m).plainSubstrByWidth((live?"实时录制":"玩家布景")+"  ·  "+p.track().name+"  ·  起始刻 "+entered,w-10),10,10,0xffffff);
   String key=m.options.keyInventory.getTranslatedKeyMessage().getString();
   g.drawString(StudioFont.current(m),"F6 布景菜单  ·  "+key+" 物品栏 / F7 返回编辑器  ·  [ ] 参照逐刻",10,22,0x9bc6ff);
   g.drawString(StudioFont.current(m),"对准目标后打开菜单，选择引用、映射或暂停渲染",10,34,0x9bc6ff);
   g.fill(5,47,5+(int)(w*Math.min(1,p.t/(double)p.s.length)),49,0xff9bc6ff);
   g.pose().popPose();
  });
  bus.addListener((InputEvent.Key e)->{
   var m=Minecraft.getInstance();var p=studio;
   if(busy||p==null||m.screen!=null||m.player==null||e.getAction()!=1||e.getModifiers()!=0)return;
   int key=e.getKey();
   if(key==91||key==93){p.t=Math.clamp(p.t+(key==91?-1:1),0L,p.s.length);Playback.seek(p.t);return;}
   if(key==295)m.setScreen(new Menu(m.hitResult));
   if(key==296)leave(null);
  });
 }
 private static final class Menu extends net.minecraft.client.gui.screens.Screen {
  final HitResult hit;
  Menu(HitResult target){super(Component.literal("布景操作"));hit=target;}
  protected void init(){
   String[] names={"暂停或恢复方块渲染","引用实物","映射副本","返回编辑器"};
   int[] keys={72,74,75,295};
   for(int i=0;i<keys.length;i++){
    int code=keys[i];
    addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.literal(names[i]),b->choose(code)).bounds(width/2-76,height/2-44+i*22,152,20).build(StudioFont::button)).active=i>=3||hit!=null&&hit.getType()!=HitResult.Type.MISS&&(i>0||hit instanceof BlockHitResult);
   }
  }
  void choose(int key){
   var p=studio;var m=minecraft;
   if(key==72){BlockMask.toggle(((BlockHitResult)hit).getBlockPos());onClose();return;}
   if(key==295){leave(null);return;}
   String kind,id,uuid;Vec3 at;BlockPos block;
   if(hit instanceof BlockHitResult b&&b.getType()==HitResult.Type.BLOCK){
    block=b.getBlockPos();var state=m.level.getBlockState(block);
    if(state.is(StageBlock.FLOOR.get())){onClose();m.player.displayClientMessage(Component.literal("请选择布景方块"),true);return;}
    kind="block";id=BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();at=block.getCenter();uuid="";
   }else if(hit instanceof EntityHitResult h){
    var entity=h.getEntity();kind="entity";id=BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();at=entity.position();uuid=entity.getStringUUID();block=null;
   }else return;
   var delta=at.subtract(Playback.previewOrigin());
   leave(()->{
    Key k=new Key();k.t=p.t;k.x=(float)delta.x;k.y=(float)delta.y;k.z=(float)delta.z;
    p.addTrack(kind,id,(key==74?"实物 · ":"映射 · ")+id,k);
    var a=p.track();a.bindingKind=key==74?"real":"mapped";a.sourceEntity=uuid;a.sourceDimension=m.level.dimension().location().toString();
    if(block!=null){a.sourceX=block.getX();a.sourceY=block.getY();a.sourceZ=block.getZ();}
    p.message=key==74?"已引用实物":"已创建映射副本，可独立编辑";
   });
  }
 }
}
