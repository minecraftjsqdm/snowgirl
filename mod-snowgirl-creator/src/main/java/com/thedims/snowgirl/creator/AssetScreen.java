package com.thedims.snowgirl.creator;

import static com.thedims.snowgirl.Scene.*;
import static com.thedims.snowgirl.creator.Studio.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import org.joml.Vector3f;
import java.nio.file.*;
import java.util.*;

final class AssetScreen extends StudioPanel {
 private record Entry(String id,String title,ItemStack icon,int depth){}
 private static final String[] TABS={"方块","物品","实体","模型","骨骼摆姿","动画混合"};
 private static final int x=323,rows=10,LIST_Y=62,STEP=25;
 private Track model,focus;
 private String modelId="",focusId="",target="";
 private long tick;
 private int layerIndex;
 private final List<Entry> all=new ArrayList<>();
 private List<Entry> shown=List.of();
 private final ResourcePicker.NameIndex names=new ResourcePicker.NameIndex(Minecraft.getInstance());
 private String actorName="",selected="",note="";
 private AssetRig rig;
 private int tab=4,offset;
 private EditBox query,texture,preset,spec;
 private final EditBox[] fields=new EditBox[9];
 AssetScreen(Studio p){super(p,"骨骼编辑");}
 private Track current(){return p.row>=0&&p.row<p.s.tracks.size()?p.track():null;}
 private boolean isModel(Track a){return a!=null&&(a.kind.equals("geo")||a.kind.equals("glb"));}
 private Track resolve(Track a){
  if(isModel(a))return a;
  boolean bone=a!=null&&a.kind.equals("bone");
  for(var b:p.s.tracks)if(isModel(b)&&(!bone||b.name.equals(a.target)))return b;
  return null;
 }
 private Track actor(){return model;}
 private boolean syncSelection(){
  var a=current();var next=resolve(a);
  if(a!=focus||next!=model||a!=null&&(!focusId.equals(a.id)||!target.equals(a.target)||layerIndex!=a.layer)
    ||next!=null&&(!actorName.equals(next.name)||!modelId.equals(next.id))){
   if(tab<4&&a!=null&&(isModel(a)||a.kind.equals("bone")))tab=4;
   init();return true;
  }
  if(tick!=p.t){tick=p.t;if(tab==4&&!selected.isEmpty()){readPose();return true;}}
  return false;
 }
 private void button(int left,int y,int size,String name,boolean primary,Studio.Action action){
  control(left,y,size,name,primary,()->{if(syncSelection())return;try{action.run();}catch(Exception e){note=Objects.toString(e.getMessage(),"请检查输入");}});
 }
 private EditBox box(int left,int y,int size,String hint,String value){return entryField(left,y,size,hint,value);}
 private void edit(Studio.Action change,String message){
  p.run(()->{change.run();p.locate(p.t);p.message=message;});note=p.message;
 }
 protected void init(){
  font=p.fontForPanel();setFocused(null);clearWidgets();offset=0;selected="";all.clear();shown=List.of();rig=null;
  focus=current();model=resolve(focus);tick=p.t;
  actorName=model==null?"":model.name;modelId=model==null?"":model.id;
  if(focus!=null){focusId=focus.id;target=focus.target;layerIndex=focus.layer;}
  int left=12;
  for(int j:new int[]{4,5,3,0,1,2}){int w=j>=4?84:57;button(left,7,w,TABS[j],j==tab,()->{tab=j;note="";init();});left+=w+(j==5?18:5);}
  if(tab>=4&&model==null){chooseModel();return;}
  try{populate();}catch(Exception ex){note="读取失败："+Objects.toString(ex.getMessage(),"检查模型文件");}
  if(tab==4&&all.isEmpty()){chooseModel();return;}
  query=box(12,37,286,tab==4?"搜索骨骼":tab==5?"搜索动画层或动作":"搜索名称 / ID","");query.setResponder(s->filter());
  filter();
  if(tab<4){
   if(tab==3)texture=box(x,151,262,"Geo 贴图 ID / GLB 可留空","");
   else button(x,211,262,"资源选择器",false,p::assets);
   button(x,182,262,tab==3?"添加模型并摆姿":"添加到当前刻",true,this::addAsset);
  }else if(tab==4)posePanel();else animationPanel();
  if(!shown.isEmpty()){
   int index=0;
   if(tab>=4&&focus!=null&&focus.kind.equals("bone")){
    String wanted=tab==4?focus.id:"层 "+focus.layer;
    for(int i=0;i<shown.size();i++)if(shown.get(i).id.equals(wanted)){index=i;break;}
    if(tab==4&&!shown.get(index).id.equals(wanted)){note="模型中找不到轨道对应的骨骼，请在左侧选择";return;}
   }
   select(shown.get(index));offset=Math.clamp(index-rows/2,0,Math.max(0,shown.size()-rows));
  }
 }
 private void chooseModel(){
  button(235,185,130,"选择模型",true,()->{tab=3;note="";init();});
 }
 private void entry(String id,String title,ItemStack stack){all.add(new Entry(id,title,stack,0));}
 private void populate()throws Exception{
  switch(tab){
   case 0->BuiltInRegistries.BLOCK.forEach(b->{if(!b.defaultBlockState().isAir())entry(BuiltInRegistries.BLOCK.getKey(b).toString(),b.getName().getString(),new ItemStack(b));});
   case 1->BuiltInRegistries.ITEM.forEach(i->{var stack=new ItemStack(i);if(!stack.isEmpty())entry(BuiltInRegistries.ITEM.getKey(i).toString(),stack.getHoverName().getString(),stack);});
   case 2->BuiltInRegistries.ENTITY_TYPE.forEach(e->{var egg=SpawnEggItem.byId(e);entry(BuiltInRegistries.ENTITY_TYPE.getKey(e).toString(),e.getDescription().getString(),egg==null?ItemStack.EMPTY:new ItemStack(egg));});
   case 3->{Set<ResourceLocation> ids=new LinkedHashSet<>();
    for(String dir:List.of("geo","models","glb","snowgirl","cine"))ids.addAll(minecraft.getResourceManager().listResources(dir,r->r.getPath().endsWith(".glb")||r.getPath().endsWith(".geo.json")).keySet());
    for(var a:p.s.tracks)if(a.kind.equals("geo")||a.kind.equals("glb"))ids.add(ResourceLocation.parse(a.id));
    for(var id:ids)entry(id.toString(),id.getPath().substring(id.getPath().lastIndexOf('/')+1),ItemStack.EMPTY);}
   default->{var a=actor();if(a==null){note="先添加模型，或在工作室选中模型轨道";return;}
    if(tab==5){Set<Integer> layers=new TreeSet<>();for(var b:p.s.tracks)if(b.kind.equals("bone")&&b.target.equals(a.name)&&b.layer>0&&!b.source.isEmpty()&&layers.add(b.layer))entry("层 "+b.layer,b.source,ItemStack.EMPTY);}
    rig=new AssetRig(minecraft.getResourceManager(),a);
    if(tab==4){Map<String,List<String>> children=new HashMap<>();for(var b:rig.bones.values())children.computeIfAbsent(b.parent(),k->new ArrayList<>()).add(b.name());
     var stack=new ArrayDeque<Entry>();stack.push(new Entry("","",ItemStack.EMPTY,-1));while(!stack.isEmpty()){var b=stack.pop();if(b.depth>=0)all.add(b);var list=children.get(b.id);if(list!=null)for(var child:list.reversed())stack.push(new Entry(child,child,ItemStack.EMPTY,b.depth+1));}}
    else if(a.kind.equals("glb")){entry("绑定","静态绑定姿势",ItemStack.EMPTY);for(String clip:rig.clips)entry("内置："+clip,clip,ItemStack.EMPTY);}
   }
  }
  if(tab<4)all.sort(Comparator.comparing(Entry::id));
 }
 private String translationKey(Entry e){var id=ResourceLocation.tryParse(e.id);if(id==null)return "";return switch(tab){case 0->BuiltInRegistries.BLOCK.get(id).getDescriptionId();case 1->BuiltInRegistries.ITEM.get(id).getDescriptionId();case 2->BuiltInRegistries.ENTITY_TYPE.get(id).getDescriptionId();default->"";};}
 private void filter(){String q=query.getValue().strip().toLowerCase(Locale.ROOT);shown=q.isEmpty()?all:all.stream().filter(e->names.matches(e.id,translationKey(e),e.title,q)).sorted(Comparator.comparingInt((Entry e)->names.label(e.id,translationKey(e),e.title).toLowerCase(Locale.ROOT).startsWith(q)?0:1).thenComparing(Entry::title).thenComparing(Entry::id)).toList();offset=0;}
 private void select(Entry e){selected=e.id;
  if(tab==3){var id=ResourceLocation.parse(selected);String file=e.title.replace(".geo.json",".png");texture.setValue(selected.endsWith(".glb")?"":id.getNamespace()+":textures/entity/"+file);}
  if(tab==4){note="";readPose();}
 }
 private void readPose(){
  var k=AssetRig.key(p.s.poses(actorName,p.t).get(selected));float[] values={k.x,k.y,k.z,k.pitch,k.yaw,k.roll};
  for(int i=0;i<6;i++)fields[i].setValue(Float.toString(values[i]));
 }
 private void addAsset(){if(selected.isEmpty())throw new IllegalArgumentException("请选择素材");
  edit(()->{var a=new Track();a.kind=switch(tab){case 0->"block";case 1->"item";case 2->"entity";default->selected.endsWith(".glb")?"glb":"geo";};a.id=selected;
   if(tab==3){a.texture=texture.getValue().strip();if((a.kind.equals("geo")||!a.texture.isEmpty())&&minecraft.getResourceManager().getResource(ResourceLocation.parse(a.texture)).isEmpty())throw new IllegalArgumentException("请填写有效的贴图 ID");}
   a.name=a.kind+System.nanoTime();var k=new Key();k.t=p.t;k.y=2;k.z=4;a.put(k);p.s.tracks.add(a);p.row=p.s.tracks.size()-1;p.first=Math.max(0,p.row-p.lines+1);p.search.setValue("");},"已添加："+selected);
  if(tab==3&&isModel(current())&&current()!=focus&&current().id.equals(selected)){tab=4;init();}
 }
 private void posePanel(){
  for(int i=0;i<9;i++)fields[i]=box(x+i%3*89,i<3?90:i<6?129:263,83,"","0");
  button(x,154,84,"写入姿势",true,()->write(false));button(x+89,154,84,"镜像到对侧",false,()->write(true));button(x+178,154,84,"归零",false,()->{for(int i=0;i<6;i++)fields[i].setValue("0");write(false);});
  preset=box(x,198,120,"预设名","默认");button(x+126,198,65,"保存",false,this::savePose);button(x+196,198,65,"应用",false,this::applyPose);
  button(x,288,128,"求解二骨 IK",true,()->ik(false));button(x+134,288,127,"反向弯曲",false,()->ik(true));
 }
 private float number(int i){float n=Float.parseFloat(fields[i].getValue());if(!Float.isFinite(n))throw new IllegalArgumentException("请输入有限数字");return n;}
 private void write(boolean mirror){if(selected.isEmpty())throw new IllegalArgumentException("请先选择骨骼");edit(()->{var k=AssetRig.key(p.s.poses(actorName,p.t).get(selected));k.x=number(0);k.y=number(1);k.z=number(2);k.pitch=number(3);k.yaw=number(4);k.roll=number(5);
  if(mirror){k.x=-k.x;k.yaw=-k.yaw;k.roll=-k.roll;}AssetRig.write(p,actor(),mirror?rig.mirror(selected):selected,k);},"已写入："+(mirror?rig.mirror(selected):selected));}
 private void ik(boolean flip){if(selected.isEmpty())throw new IllegalArgumentException("请先选择骨骼");edit(()->rig.solve(p,actor(),selected,new Vector3f(number(6),number(7),number(8)),flip),"已写入两级父骨");}
 private Path presetFile(){String n=preset.getValue().strip();if(!n.matches("[\\p{L}0-9_-]{1,48}"))throw new IllegalArgumentException("预设名使用汉字、字母、数字、下划线或短横线");return p.root().resolve("snowgirl/poses").resolve(n+".json");}
 private void savePose()throws Exception{Path file=presetFile();Map<String,Key> data=new LinkedHashMap<>();var poses=p.s.poses(actorName,p.t);for(String b:rig.bones.keySet())data.put(b,AssetRig.key(poses.get(b)));Files.createDirectories(file.getParent());Files.writeString(file,JSON.toJson(data),StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,LinkOption.NOFOLLOW_LINKS);note="已保存："+file.getFileName();}
 private void applyPose()throws Exception{Path file=presetFile();if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>4194304)throw new IllegalArgumentException("预设不存在或过大");var data=JSON.fromJson(Files.readString(file),com.google.gson.JsonObject.class);
  edit(()->{int count=0;var poses=p.s.poses(actorName,p.t);for(String b:rig.bones.keySet())if(data.has(b)){var k=JSON.fromJson(data.get(b),Key.class);count++;if(!poses.containsKey(b)&&k.x==0&&k.y==0&&k.z==0&&k.pitch==0&&k.yaw==0&&k.roll==0&&k.scale==1)continue;AssetRig.write(p,actor(),b,k);}if(count==0)throw new IllegalArgumentException("没有同名骨骼");},"已应用姿势预设");if(!selected.isEmpty())readPose();
 }
 private Track layer(){for(var a:p.s.tracks)if(a.target.equals(actorName)&&selected.equals("层 "+a.layer)&&a.kind.equals("bone"))return a;return null;}
 private void mix(float delta){var a=layer();if(a==null)throw new IllegalArgumentException("请选择已导入的动画层");edit(()->{float w=Math.clamp(a.weight+delta,0f,1f);boolean override=delta==0?!a.override:a.override;for(var b:p.s.tracks)if(b.target.equals(actorName)&&b.layer==a.layer){b.weight=w;b.override=override;}},"动画层已更新");}
 private void animationPanel(){
  button(x,108,83,"权重 -10%",false,()->mix(-.1f));button(x+89,108,83,"权重 +10%",false,()->mix(.1f));button(x+178,108,83,"叠加/覆盖",false,()->mix(0));
  spec=box(x,158,262,"文件名 动作名 源骨=目标骨",p.resource.getValue());button(x,183,126,"切换动作",false,()->spec.setValue(Motion.next(p.root(),spec.getValue())));
  button(x+132,183,130,"导入为新层",true,()->{int[] added={0};edit(()->added[0]=Motion.load(p.s,actor(),spec.getValue(),p.root(),p.t),"已导入动作");if(added[0]>0){init();selected="层 "+added[0];}});
  if(actor().kind.equals("glb")){button(x,243,126,"使用所选内置动作",true,()->{if(!selected.equals("绑定")&&!selected.startsWith("内置："))throw new IllegalArgumentException("请选择内置动作");edit(()->actor().animation=selected.equals("绑定")?"":selected.substring(3),"已切换内置动作");});button(x+132,243,130,"切换循环",false,()->edit(()->actor().loop=!actor().loop,"已切换循环"));}
 }
 private void text(GuiGraphics g,String s,int y){p.label(g,font.plainSubstrByWidth(s,262),x,y,INK);}
 private void center(GuiGraphics g,String s,int y,int color){p.label(g,s,(width-font.width(s))/2,y,color);}
 public void render(GuiGraphics g,int mx,int my,float f){
  syncSelection();
  String time="第 "+p.t+" 刻";p.label(g,time,width-14-font.width(time),12,MUTE);
  g.fill(12,31,width-12,32,LINE);g.fill(12,317,width-12,318,LINE);
  if(tab>=4&&(model==null||tab==4&&all.isEmpty())){
   center(g,model==null?"尚未关联模型":rig==null?"无法读取模型":"模型中没有可编辑的骨骼",134,INK);
   center(g,"选择时间轴上的模型轨道，或添加 Geo / GLB 模型",156,MUTE);
  }else{
   g.fill(310,38,311,310,LINE);
   for(int i=0;i<rows&&offset+i<shown.size();i++){
    var e=shown.get(offset+i);int y=LIST_Y+i*STEP,left=37+Math.min(80,10*e.depth);boolean active=selected.equals(e.id);
    if(active||mx>=12&&mx<298&&my>=y&&my<y+STEP)p.tile(g,12,y,286,24,active?SOFT:HOVER);
    if(!e.icon.isEmpty())g.renderItem(e.icon,16,y+4);else p.label(g,tab==4?(e.depth==0?"◇":"└"):tab==3?"3D":"•",left-18,y+7,active?BLUE:MUTE);
    p.label(g,font.plainSubstrByWidth(e.title,292-left),left,y+(tab==4?7:2),active?BLUE:INK);
    if(tab!=4)p.label(g,font.plainSubstrByWidth(e.id,292-left),left,y+13,MUTE);
   }
   if(shown.size()>rows){int size=Math.max(12,STEP*rows*rows/shown.size());int top=LIST_Y+(STEP*rows-size)*offset/(shown.size()-rows);g.fill(302,top,304,top+size,MUTE);}
   if(shown.isEmpty())p.label(g,tab==5&&all.isEmpty()?"尚未导入动作":"暂无匹配项",18,80,MUTE);
   p.label(g,font.plainSubstrByWidth(tab<4?"素材  /  "+TABS[tab]:"模型  /  "+actorName,262),x,40,MUTE);
   text(g,selected,56);
  if(tab<4){text(g,"第 "+p.t+" 刻  ·  添加为独立轨道",87);if(tab==3)text(g,"贴图 ID（GLB 可留空）",134);}
  else if(tab==4){
   for(int i=0;i<3;i++){
    p.label(g,"位移 "+"XYZ".charAt(i),x+89*i,76,MUTE);
    p.label(g,switch(i){case 0->"俯仰 X°";case 1->"偏航 Y°";default->"翻滚 Z°";},x+89*i,115,MUTE);
   }
   text(g,"整套姿势预设  /  同名覆盖",183);g.fill(x,229,x+262,230,LINE);
   text(g,"末端目标  ·  模型空间 X / Y / Z",242);
  }
  else if(actor()!=null&&tab==5){var a=layer();text(g,a==null?"选择动画层调整混合":(a.override?"覆盖":"叠加")+"  ·  权重 "+Math.round(a.weight*100)+"%",85);text(g,"从 snowgirl 导入 BVH / animation.json",140);if(actor().kind.equals("glb"))text(g,(actor().loop?"循环":"单次")+"  /  "+actor().animation,222);}
  }
  String count=shown.isEmpty()?"":(offset+1)+"–"+Math.min(shown.size(),offset+rows)+" / "+shown.size()+"    ";
  p.label(g,font.plainSubstrByWidth(count+note,width-24),12,326,MUTE);super.render(g,mx,my,f);
 }
 public boolean mouseClicked(double mx,double my,int b){
  if(syncSelection())return true;
  int index=offset+(int)((my-LIST_Y)/STEP);
  if(b==0&&mx>=12&&mx<298&&my>=LIST_Y&&index<offset+rows&&index<shown.size()){setFocused(null);select(shown.get(index));return true;}
  boolean handled=super.mouseClicked(mx,my,b);
  if(getFocused()!=null&&!children().contains(getFocused()))blur();
  return handled;
 }
 public boolean mouseScrolled(double mx,double my,double dx,double dy){
  if(mx<310&&my>=LIST_Y&&my<LIST_Y+STEP*rows){offset=Math.clamp(offset-(int)Math.signum(dy)*3,0,Math.max(0,shown.size()-rows));return true;}
  return super.mouseScrolled(mx,my,dx,dy);
 }
}
