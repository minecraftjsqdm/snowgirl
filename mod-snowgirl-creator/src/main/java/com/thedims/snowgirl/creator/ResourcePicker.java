package com.thedims.snowgirl.creator;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.thedims.snowgirl.PlayerSkins;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import java.io.IOException;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.fml.ModList;
import static com.thedims.snowgirl.creator.Studio.*;

final class ResourcePicker extends StudioPanel {
 private static final String[] TABS={"全部","方块","物品","生物","玩家","模型","镜头","最近"};
 private static final int PLAYERS=4, MODELS=5, HISTORY=7;
 private static final String[] APPEARANCE_TABS={"玩家","模型"}, ARMS={"自动","标准","纤细"};
 private static final String VANILLA="minecraft:textures/entity/player/";
 private boolean appearance;
 private int arms,importVersion;
 boolean appearance(){return appearance;}
 void openAppearance(){
  appearance=true;tab=PLAYERS;source=offset=0;query=null;selected=null;
 }
 private boolean attached(){return minecraft.screen==p&&p.windows.assets.open&&p.windows.assets.content==this;}
 private boolean useSkin=true,useYsm,lookingUp;
 private int lookupVersion,refreshTicks;
 private Entry found;
 private List<Entry> online=List.of();
 private static final String[] SOURCES={"全部物品","创造栏","Well 收藏","Well 最近"};
 private static final int COLS=6, RECENT=10;
 private record Entry(int tab,String kind,String id,String title,String search,ItemStack icon,String texture){}
 private final List<Entry> catalog=new ArrayList<>(),recent=new ArrayList<>();
 private final Map<String,Entry> items=new HashMap<>();
 private final int sourceCount=ModList.get().isLoaded("creativewell")?4:2;
 private List<Entry> shown=List.of();
 private NameIndex names;
 private EditBox query,texture;
 private Entry selected,pressed,lastClick;
 private long clickedAt;
 private double pressX,pressY;
 private boolean scrolling;
 private int tab,source,offset,gridY,cellW,cellH,rows;
 private String error="";

 ResourcePicker(Studio p){super(p,"素材库");}
 private static String lower(String s){return s.toLowerCase(Locale.ROOT);}

 static final class NameIndex {
  private static Language generation;
  private static Map<String,String> chinese,english;
  private final Language language;
  private final Map<String,String> zh,en;
  private final Map<String,String> mods=new HashMap<>();
  NameIndex(Minecraft mc){
   language=Language.getInstance();
   if(generation!=language){
    chinese=load(mc,"zh_cn");english=load(mc,"en_us");generation=language;
   }
   zh=chinese;en=english;
   for(var mod:ModList.get().getMods())mods.put(mod.getModId(),mod.getDisplayName());
  }
  private static Map<String,String> load(Minecraft mc,String locale){
   var manager=mc.getResourceManager();Map<String,String> result=new HashMap<>();
   for(String ns:manager.getNamespaces()){
    var id=ResourceLocation.fromNamespaceAndPath(ns,"lang/"+locale+".json");
    for(var resource:manager.getResourceStack(id))try(var reader=resource.openAsReader()){
     JsonParser.parseReader(reader).getAsJsonObject().entrySet().forEach(e->{
      if(e.getValue().isJsonPrimitive())result.put(e.getKey(),e.getValue().getAsString());
     });
    }catch(IOException|com.google.gson.JsonParseException|IllegalStateException ignored){}
   }
   return result;
  }
  private String mod(String id){int i=id.indexOf(':');return i<0?"":mods.getOrDefault(id.substring(0,i),"");}
  String label(String id,String key,String fallback){
   String cn=zh.getOrDefault(key,fallback),us=en.getOrDefault(key,fallback);
   return cn.equals(us)?cn:cn+" / "+us;
  }
  boolean matches(String id,String key,String fallback,String needle){
   String q=lower(needle);
   return q.isEmpty()||lower(id).contains(q)||lower(fallback).contains(q)||lower(zh.getOrDefault(key,"")).contains(q)
     ||lower(en.getOrDefault(key,"")).contains(q)||lower(mod(id)).contains(q);
  }
 }

 private Entry entry(int category,String kind,String id,String key,String fallback,ItemStack icon,String skin){
  String title=names.zh.getOrDefault(key,fallback);
  String search=lower(id+"\n"+title+"\n"+names.en.getOrDefault(key,"")+"\n"+fallback+"\n"+names.mod(id)+"\n"+kind+"\n"+TABS[category]);
  Entry e=new Entry(category,kind,id,title,search,icon,skin);catalog.add(e);return e;
 }
 private void index(){
  names=new NameIndex(minecraft);catalog.clear();items.clear();
  BuiltInRegistries.BLOCK.forEach(b->{
   if(!b.defaultBlockState().isAir())entry(1,"block",BuiltInRegistries.BLOCK.getKey(b).toString(),b.getDescriptionId(),b.getName().getString(),new ItemStack(b),"");
  });
  BuiltInRegistries.ITEM.forEach(item->{
   if(item==Items.AIR)return;
   var stack=new ItemStack(item);String id=BuiltInRegistries.ITEM.getKey(item).toString();
   String key=item.getDescriptionId();
   items.put(id,entry(2,"item",id,key,Component.translatable(key).getString(),stack,""));
  });
  BuiltInRegistries.ENTITY_TYPE.forEach(type->{
   String id=BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();if(id.equals("minecraft:player"))return;
   var egg=SpawnEggItem.byId(type);
   entry(3,"entity",id,type.getDescriptionId(),type.getDescription().getString(),new ItemStack(egg==null?Items.EGG:egg),"");
  });
  var rm=minecraft.getResourceManager();
  for(String name:List.of("Steve","Alex","Ari","Efe","Kai","Makena","Noor","Sunny","Zuri")){
   boolean slim=switch(name){case "Alex","Ari","Kai","Sunny" -> true;default -> false;};
   String title=switch(name){case "Steve" -> "史蒂夫";case "Alex" -> "艾利克斯";default -> name;};
   entry(PLAYERS,"player",VANILLA+(slim?"slim/":"wide/")+lower(name)+".png","",title,ItemStack.EMPTY,"");
  }
  entry(PLAYERS,"player","snowgirl:viewer","","观看者",ItemStack.EMPTY,"");
  entry(PLAYERS,"player","snowgirl:trigger","","触发者(全部触发人)",ItemStack.EMPTY,"");
  Set<ResourceLocation> models=new TreeSet<>();
  for(String dir:List.of("geo","models","glb","snowgirl","cine"))
   models.addAll(rm.listResources(dir,r->r.getPath().endsWith(".geo.json")||r.getPath().endsWith(".glb")).keySet());
  for(var model:models){
   String path=model.getPath();boolean geo=path.endsWith(".geo.json");
   String base=path.substring(path.lastIndexOf('/')+1,path.length()-(geo?9:4));
   String png="";
   if(geo)for(String dir:List.of("textures/entity/","textures/entity/"+base+"/","textures/models/","textures/","textures/block/","textures/item/")){
    var candidate=ResourceLocation.fromNamespaceAndPath(model.getNamespace(),dir+base+".png");
    if(rm.getResource(candidate).isPresent()){png=candidate.toString();break;}
   }
   entry(MODELS,geo?"geo":"glb",model.toString(),"entity."+model.getNamespace()+"."+base,base,new ItemStack(Items.ARMOR_STAND),png);
  }
  entry(6,"camera","","","镜头",new ItemStack(Items.SPYGLASS),"");
 }

 private List<Entry> sourceItems(){
  Set<String> ids=new LinkedHashSet<>();
  if(source==1){
   if(minecraft.player!=null&&minecraft.level!=null)
    CreativeModeTabs.tryRebuildTabContents(minecraft.level.enabledFeatures(),minecraft.player.canUseGameMasterBlocks(),minecraft.level.registryAccess());
   for(var group:CreativeModeTabs.allTabs())collect(ids,group.getDisplayItems());
  }else{
   try{
    var store=Class.forName("com.homemine.creativewell.client.FavoriteStore");
    if(store.getMethod(source==2?"pinnedStacks":"recentStacks").invoke(null) instanceof Iterable<?> stacks)collect(ids,stacks);
   }catch(ReflectiveOperationException|LinkageError ignored){}
  }
  return ids.stream().map(items::get).filter(Objects::nonNull).toList();
 }
 private static void collect(Set<String> ids,Iterable<?> stacks){
  for(Object obj:stacks)if(obj instanceof ItemStack stack&&!stack.isEmpty())ids.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
 }
 private List<Entry> pool=List.of();
 private static Entry player(GameProfile profile){
  String id="snowgirl:profile/"+profile.getId();
  return new Entry(PLAYERS,"player",id,profile.getName(),lower(profile.getName()+"\n"+id+"\n玩家 player"),ItemStack.EMPTY,"");
 }
 private List<Entry> onlinePlayers(){
  var connection=minecraft.getConnection();
  if(connection==null)return List.of();
  return connection.getOnlinePlayers().stream().map(info->player(info.getProfile()))
    .sorted(Comparator.comparing(Entry::title,String.CASE_INSENSITIVE_ORDER)).toList();
 }
 @Override public void tick(){
  super.tick();
  if(appearance||tab!=PLAYERS||++refreshTicks<20||pressed!=null||scrolling||lookingUp)return;
  refreshTicks=0;
  var current=onlinePlayers();
  if(current.equals(online))return;
  online=current;
  filter(true);
 }
 private void lookup(){
  if(lookingUp)return;
  String name=query.getValue().strip();
  if(!name.matches("[A-Za-z0-9_]{1,16}")){error="请输入有效的玩家名";setFocused(query);return;}
  int version=++lookupVersion;
  lookingUp=true;error="";
  PlayerSkins.lookup(name).whenCompleteAsync((profile,failure)->{
   if(version!=lookupVersion||!attached())return;
   lookingUp=false;
   if(failure!=null){error="未找到玩家或网络错误";return;}
   if(pressed!=null||scrolling)return;
   found=player(profile);filter(false);select(found);
  },minecraft);
 }
 private void cancelLookup(){lookupVersion++;lookingUp=false;found=null;}
 private void changeSource(boolean restore){
  if(!restore){importVersion++;cancelLookup();}
  if(tab==PLAYERS)online=appearance?List.of():onlinePlayers();
  pool=switch(tab){
   case HISTORY -> recent;
   case PLAYERS -> catalog.stream().filter(e->e.tab==PLAYERS&&(!appearance||e.id.startsWith(VANILLA))).toList();
   case 2 -> source==0?catalog:sourceItems();
   default -> catalog;
  };
  gridY=56+(tab==2||tab==PLAYERS?23:0);
  cellW=Math.max(1,(width-26)/COLS);
  int available=Math.max(1,height-gridY-43);
  rows=Math.max(1,available/45);
  cellH=available/rows;
  filter(restore);
 }
 private void filter(boolean restore){
  String q=lower(query.getValue().strip());
  if(tab==PLAYERS){
   List<Entry> players=new ArrayList<>();
   if(found!=null)players.add(found);
   for(Entry e:pool)if(e.search.contains(q))players.add(e);
   for(Entry e:online)if(e.search.contains(q)&&(found==null||!found.id.equals(e.id)))players.add(e);
   shown=players;
  }else {
   shown=pool.stream().filter(e->(tab==0||tab==HISTORY||tab==e.tab)&&e.search.contains(q)).toList();
   if(tab==2&&q.indexOf(':')>0&&shown.isEmpty()){
    var id=ResourceLocation.tryParse(q);
    var item=id==null?null:BuiltInRegistries.ITEM.get(id);
    if(item!=null&&item!=Items.AIR){
     var key=item.getDescriptionId();
     shown=List.of(items.computeIfAbsent(q,ignored->entry(2,"item",q,key,Component.translatable(key).getString(),new ItemStack(item),"")));
    }
   }
  }
  offset=restore?Math.min(offset,maxRow()):0;
  lastClick=null;
  Entry previous=selected;
  select(previous==null?null:shown.stream().filter(e->e.kind.equals(previous.kind)&&e.id.equals(previous.id)).findFirst().orElse(null));
 }
 private void select(Entry e){
  if(e==null||selected==null||!selected.kind.equals(e.kind)||!selected.id.equals(e.id))texture.setValue(e==null?"":e.texture);
  if(getFocused()==texture&&(e==null||!e.kind.equals("geo")))setFocused(null);
  selected=e;error="";
  texture.visible=e!=null&&e.kind.equals("geo");
 }

 @Override protected void init(){
  font=p.fontForPanel();
  blur();
  String previous=query==null?"":query.getValue();
  String png=selected==null?"":texture.getValue();
  query=entryField(10,5,width-20,"",previous);
  texture=entryField(10,height-39,width-126,"贴图 ID，例如 mod:textures/entity/name.png",png);
  query.setResponder(s->{cancelLookup();filter(false);});
  setFocused(query);
  if(names==null||names.language!=Language.getInstance()){
   try{index();}
   catch(RuntimeException|LinkageError ex){
    com.mojang.logging.LogUtils.getLogger().error("素材索引初始化失败",ex);
    names=null;catalog.clear();items.clear();
    changeSource(true);error="素材索引失败，请查看日志";return;
   }
  }
  changeSource(true);
 }
 private void text(GuiGraphics g,String s,int x,int y,int color){p.label(g,s,x,y,color);}
 private void center(GuiGraphics g,String s,int x,int y,int w,int color){
  String label=font.plainSubstrByWidth(s,w-4);text(g,label,x+(w-font.width(label))/2,y,color);
 }
 private void box(GuiGraphics g,int x,int y,int w,int h,int edge,int fill){
  p.tile(g,x,y,w,h,edge);p.tile(g,x+1,y+1,w-2,h-2,fill);
 }
 private static boolean inside(double x,double y,int l,int t,int w,int h){return x>=l&&x<l+w&&y>=t&&y<t+h;}
 private String[] categories(){return appearance?APPEARANCE_TABS:TABS;}
 private int tabW(){return (width-20)/categories().length;}
 private int optionCount(){return appearance?3:5;}
 private int optionW(){return (width-20)/optionCount();}
 private int sourceW(){return (width-20)/sourceCount;}
 private int maxRow(){return Math.max(0,(shown.size()+COLS-1)/COLS-rows);}
 private int barH(){return Math.max(12,rows*cellH*rows/(rows+maxRow()));}
 private int barY(){return gridY+(rows*cellH-barH())*offset/Math.max(1,maxRow());}
 private Entry at(double x,double y){
  if(!inside(x,y,10,gridY,cellW*COLS,cellH*rows))return null;
  int i=(offset+(int)(y-gridY)/cellH)*COLS+(int)(x-10)/cellW;
  return i<shown.size()?shown.get(i):null;
 }
 private void icon(GuiGraphics g,Entry e,int cx,int cy,int size){
  if(e.tab==PLAYERS){
   var skin=e.id.startsWith("minecraft:")?ResourceLocation.parse(assetId(e)):PlayerSkins.skin(assetId(e)).texture();
   PlayerFaceRenderer.draw(g,skin,cx-size/2,cy-size/2,size);
   return;
  }
  if(e.icon.isEmpty()){center(g,TABS[e.tab],cx-16,cy-4,32,BLUE);return;}
  g.pose().pushPose();g.pose().translate(cx-size/2f,cy-size/2f,0);g.pose().scale(size/16f,size/16f,1);
  g.renderItem(e.icon,0,0);g.pose().popPose();
 }
 private void tabs(GuiGraphics g,int mx,int my,String[] labels,int count,int active,int y,int w){
  for(int i=0;i<count;i++){
   int x=10+i*w;boolean hot=inside(mx,my,x,y,w,20);
   if(i==active||hot)p.tile(g,x,y,w-2,20,i==active?BLUE:HOVER);
   center(g,labels[i],x,y+6,w-2,i==active?PAPER:INK);
  }
 }
 @Override public void render(GuiGraphics g,int x,int y,float f){
  drawContent(g,x,y,f);
  g.flush();
  // 宿主已经按浮窗裁剪；清除物品深度，避免缩略图盖住后绘制的窗口。
  RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT,Minecraft.ON_OSX);
 }
 private void drawContent(GuiGraphics g,int x,int y,float f){
  query.render(g,x,y,f);
  if(query.getValue().isEmpty()){
   String hint=tab==PLAYERS?(appearance?"搜索原版皮肤":"搜索皮肤或玩家名"):"搜索名称、模组或 ID";
   text(g,font.plainSubstrByWidth(hint,query.getWidth()-4),query.getX()+4,query.getY(),MUTE);
  }
  tabs(g,x,y,categories(),categories().length,appearance?tab-PLAYERS:tab,30,tabW());
  if(tab==2)tabs(g,x,y,SOURCES,sourceCount,source,53,sourceW());
  if(tab==PLAYERS){
   int w=optionW();
   String[] labels=appearance?new String[]{ARMS[arms],"本地导入","恢复真实外观"}
     :new String[]{ARMS[arms],"本地导入",useSkin?"皮肤开":"皮肤关",useYsm?"YSM开":"YSM关",lookingUp?"搜索中":"联网搜索"};
   for(int i=0;i<labels.length;i++){
    int l=10+i*w;boolean active=appearance||i<2||(i==2?useSkin:i==3?useYsm:!lookingUp);
    p.tile(g,l,53,w-2,20,active?BLUE:inside(x,y,l,53,w,20)?HOVER:SOFT);
    center(g,labels[i],l,59,w-2,active?PAPER:INK);
   }
  }
  for(int i=0;i<rows*COLS&&offset*COLS+i<shown.size();i++){
   Entry e=shown.get(offset*COLS+i);int l=10+i%COLS*cellW,t=gridY+i/COLS*cellH;
   boolean hot=inside(x,y,l,t,cellW,cellH),active=e==selected;
   box(g,l,t,cellW-4,cellH-4,active?BLUE:LINE,active||hot?HOVER:FIELD);
   icon(g,e,l+(cellW-4)/2,t+(cellH-16)/2,Math.min(44,cellH-19));
   center(g,e.title.startsWith("触发者(")?"触发者":e.title,l,t+cellH-16,cellW-4,active?BLUE:INK);
   if(tab==HISTORY&&e.tab==PLAYERS&&(e.id.endsWith("/ysm")||e.id.endsWith("/plain"))){
    String badge=e.id.endsWith("/ysm")?"YSM":"无皮肤";
    p.tile(g,l+1,t+1,font.width(badge)+4,11,BLUE);text(g,badge,l+3,t+2,PAPER);
   }
  }
  if(shown.isEmpty())center(g,"没有匹配素材",0,gridY+20,width,MUTE);
  if(maxRow()>0){g.fill(width-10,gridY,width-7,gridY+rows*cellH,LINE);g.fill(width-10,barY(),width-7,barY()+barH(),BLUE);}
  Entry hover=at(x,y);
  if(texture.visible)texture.render(g,x,y,f);
  else{
   String hint=hover==null?shown.size()+" 项 · "+(appearance?"双击替换外观":"双击添加到场景"):hover.title+"  "+assetId(hover);
   text(g,font.plainSubstrByWidth(hint,width-128),12,height-34,MUTE);
  }
  String status=selected==null?"":("已选："+selected.title+"  "+assetId(selected));
  text(g,font.plainSubstrByWidth(error.isEmpty()?status:error,width-128),12,height-16,error.isEmpty()?BLUE:INK);
  boolean hot=inside(x,y,width-108,height-33,98,25);
  p.tile(g,width-108,height-33,98,25,selected==null?SOFT:hot?PRIMARY_HOVER:BLUE);
  center(g,appearance?"替换外观":"添加到场景",width-108,height-25,98,selected==null?MUTE:PAPER);
 }

 private String assetId(Entry e){
  if(tab==PLAYERS&&arms!=0&&e.id.startsWith(VANILLA))
   return VANILLA+(arms==2?"slim":"wide")+e.id.substring(e.id.lastIndexOf('/'));
  if(tab!=PLAYERS||e.tab!=PLAYERS||!e.id.startsWith("snowgirl:"))return e.id;
  return e.id+(useYsm?"/ysm":useSkin?"":"/plain");
 }
 private void replace(String kind,String id,String png){
  if(p.replaceAppearance(kind,id,png))onClose();
  else error=p.message;
 }
 private void importLocal(){
  int version=++importVersion;
  lookupVersion++;lookingUp=false;
  ProjectAssets.choose(p,arms==2,asset->minecraft.execute(()->{
   if(version!=importVersion||!attached()||asset==null)return;
   importVersion++;names=null;
   if(appearance){replace(asset.kind(),asset.id(),asset.texture());return;}
   String id=asset.kind().equals("geo")?asset.id()+" "+asset.texture():asset.id();
   if(p.placeAsset(asset.kind(),id,asset.title()))onClose();
   else error=p.message;
  }),message->minecraft.execute(()->{
   if(version!=importVersion||!attached())return;
   importVersion++;error=message==null?"":message;
  }));
 }
 private void place(){
  Entry e=selected;if(e==null)return;
  String asset=assetId(e),id=asset;
  if(e.kind.equals("geo")){
   var png=ResourceLocation.tryParse(texture.getValue().strip());
   if(png==null||!png.getPath().endsWith(".png")||minecraft.getResourceManager().getResource(png).isEmpty()){
    error="请填写有效的 PNG 贴图 ID";setFocused(texture);return;
   }
   id+=" "+png;
  }
  if(appearance){replace(e.kind,asset,e.kind.equals("geo")?texture.getValue().strip():e.texture);return;}
  if(!p.placeAsset(e.kind,id,e.title)){error=p.message;return;}
  recent.removeIf(old->old.kind.equals(e.kind)&&old.id.equals(asset));
  String savedTexture=e.kind.equals("geo")?texture.getValue().strip():e.texture;
  recent.addFirst(new Entry(e.tab,e.kind,asset,e.title,e.search,e.icon,savedTexture));
  if(recent.size()>RECENT)recent.removeLast();
  onClose();
 }
 private void scrollTo(double y){
  offset=Math.clamp((int)Math.round((y-gridY-barH()/2.0)*maxRow()/(rows*cellH-barH())),0,maxRow());
 }
 @Override void blur(){
  super.blur();pressed=null;scrolling=false;
 }
 @Override public boolean mouseClicked(double x,double y,int button){
  if(button!=0||!inside(x,y,0,0,width,height))return true;
  pressed=null;scrolling=false;
  if(super.mouseClicked(x,y,button)){lastClick=null;return true;}
  if(inside(x,y,10,30,tabW()*categories().length,20)){
   int next=(int)(x-10)/tabW()+(appearance?PLAYERS:0);
   if(next!=tab&&(appearance||next==HISTORY||tab==PLAYERS))query.setValue("");
   tab=next;source=0;changeSource(false);
  }else if(tab==PLAYERS&&inside(x,y,10,53,optionW()*optionCount(),20)){
   lastClick=null;error="";
   switch((int)(x-10)/optionW()){
    case 0 -> arms=(arms+1)%ARMS.length;
    case 1 -> importLocal();
    case 2 -> {if(appearance)replace("","","");else{useSkin=!useSkin;if(!useSkin)useYsm=false;}}
    case 3 -> {useYsm=!useYsm;if(useYsm)useSkin=true;}
    case 4 -> lookup();
   }
  }else if(tab==2&&inside(x,y,10,53,sourceW()*sourceCount,20)){
   source=(int)(x-10)/sourceW();changeSource(false);
  }else if(inside(x,y,width-108,height-33,98,25))place();
  else if(maxRow()>0&&inside(x,y,width-14,gridY,12,rows*cellH)){
   lastClick=null;scrolling=true;scrollTo(y);
  }else if((pressed=at(x,y))!=null){
   if(lookingUp)cancelLookup();
   select(pressed);pressX=x;pressY=y;
  }
  return true;
 }
 @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
  if(button!=0)return true;
  if(scrolling)scrollTo(y);
  else if(pressed!=null){if(Math.hypot(x-pressX,y-pressY)>=4){
   pressed=lastClick=null;
  }}
  else super.mouseDragged(x,y,button,dx,dy);
  return true;
 }
 @Override public boolean mouseReleased(double x,double y,int button){
  if(button!=0)return true;
  super.mouseReleased(x,y,button);
  Entry e=pressed;pressed=null;scrolling=false;
  if(e!=null&&at(x,y)==e){
   long now=net.minecraft.Util.getMillis();
   if(e==lastClick&&now-clickedAt<300){lastClick=null;place();}
   else{lastClick=e;clickedAt=now;}
  }
  return true;
 }
 @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
  if(pressed==null&&!scrolling&&inside(mx,my,0,0,width,height)){
   offset=Math.clamp(offset-(int)Math.signum(dy),0,maxRow());lastClick=null;
  }
  return true;
 }
 @Override public boolean keyPressed(int key,int scan,int mods){
  if(key==256){
   if(pressed!=null||scrolling){pressed=lastClick=null;scrolling=false;error="";}
   else onClose();
   return true;
  }
  if(pressed!=null||scrolling)return true;
  if(key==257||key==335){place();return true;}
  return super.keyPressed(key,scan,mods);
 }
 void cancelPending(){importVersion++;cancelLookup();lastClick=null;}
 @Override public void removed(){
  cancelPending();
  if(appearance){appearance=false;tab=source=offset=0;query=null;selected=null;}
  super.removed();
 }
}


