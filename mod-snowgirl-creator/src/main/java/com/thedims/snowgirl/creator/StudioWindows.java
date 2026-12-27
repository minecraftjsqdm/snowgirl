package com.thedims.snowgirl.creator;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import java.nio.file.*;
import java.util.*;
import static com.thedims.snowgirl.creator.Studio.*;

final class StudioWindows {
 static final class Pane {
  final String id,title;
  final int width,height;
  int x,y; float scale; boolean open,fold;
  final List<AbstractWidget> widgets=new ArrayList<>();
  StudioPanel content;
  static final int TITLE=28;
  private final UiMotion reveal=new UiMotion(),expand=new UiMotion();
  private float offset;
  int visibleTop,visibleBottom;
  double bodyY(double a){return localY(a)-TITLE;}
  float displayY(){return y+offset;}
  boolean animate(long now,boolean fromBottom){
   float shown=reveal.towards(open,now,open?180:145);
   float body=expand.towards(!fold,now,155);
   int extent=TITLE+Math.round((height-TITLE)*body);
   int pixels=Math.round(extent*shown);
   offset=(fromBottom?1:-1)*(1-shown)*7*scale;
   visibleTop=fromBottom?extent-pixels:0;
   visibleBottom=visibleTop+pixels;
   return pixels>0;
  }
  void settle(){
   reveal.snap(open);expand.snap(!fold);offset=0;
   visibleTop=0;visibleBottom=open?(fold?TITLE:height):0;
  }
  void detach(){if(content!=null){content.blur();content.removed();content=null;}}
  Pane(String id,String title,int width,int height){this.id=id;this.title=title;this.width=width;this.height=height;}
  double localX(double a){return (a-x)/scale;}
  double localY(double a){return (a-displayY())/scale;}
  int wide(){return Math.round(width*scale);}
  int high(){return Math.round((fold?28:height)*scale);}
  boolean contains(double a,double b){
   double v=localY(b);
   return open&&a>=x&&a<x+wide()&&v>=visibleTop&&v<visibleBottom&&(!fold||v<TITLE);
  }
  void frame(Studio p,GuiGraphics g){
   int bottom=visibleBottom<=TITLE&&fold?TITLE:height;
   p.tile(g,-2,1,width+4,bottom+3,0x22000000);
   p.tile(g,-1,-1,width+2,bottom+2,LINE);p.tile(g,0,0,width,bottom,PAPER);
   String caption=content instanceof ResourcePicker picker&&picker.appearance()?"更换外观":title;
   StudioFont.text(g,p.fontForPanel(),caption,11,10,INK,true);
   p.label(g,fold?"+":"−",width-39,10,MUTE);p.label(g,"×",width-19,10,MUTE);
   if(!fold){g.fill(9,27,width-9,28,LINE);for(int i=0;i<3;i++)g.fill(width-5-i*2,height-5-i*2,width-4-i*2,height-4,MUTE);}
  }
 }
 final Pane objects=new Pane("objects","场景对象",154,277),properties=new Pane("properties","对象属性",192,273),time=new Pane("timeline","时间轴",710,154),ai=new Pane("ai","AI 助手",300,370),tools=new Pane("tools","工程与高级工具",310,220);
 final Pane curves=new Pane("curves","曲线编辑",602,340),effects=new Pane("effects","特效",454,330),
  bones=new Pane("bones","骨骼编辑",600,372),physics=new Pane("physics","物理模拟",374,288),record=new Pane("record","动作录制",430,293);
 final Pane assets=new Pane("assets","素材库",492,350);
 final List<Pane> panels=List.of(curves,effects,bones,physics,record,assets);
 final List<Pane> order=new ArrayList<>(List.of(objects,properties,time,ai,tools,curves,effects,bones,physics,record,assets));
 private final Path file=net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("snowgirl-windows.properties");
 Properties practiceLayout;
 private int w,h,top; private double sx,sy; private boolean resize;
 Pane drag;
 void init(int width,int height,boolean reset){
  w=width;h=height;top=Math.round(h*.104f)+(practiceLayout==null?0:40);
  Properties saved=new Properties();
  if(!reset&&practiceLayout!=null)saved=practiceLayout;
  else if(!reset&&Files.isRegularFile(file))try(var in=Files.newInputStream(file)){saved.load(in);}catch(Exception ignored){}
  for(Pane a:order){
   a.detach();a.widgets.clear();a.fold=false;a.open=a==objects||a==properties||a==time;a.scale=Math.min(w/1140f,h/710f);
   int slot=panels.indexOf(a);
   a.x=a==objects?14:a==properties?w-14-a.wide():a==ai?w-28-Math.round(properties.width*a.scale)-a.wide():(w-a.wide())/2;
   a.y=a==time?h-14-a.high():a==ai?h-28-Math.round(time.height*a.scale)-a.high():top;
   if(a==assets)a.y+=(h-top-Math.round(time.height*a.scale)-a.high())/2;
   else if(slot>=0){a.x+=(slot-2)*17;a.y+=22+slot*23;}
   String[] data=saved.getProperty(a.id,"").split(",");
   if(data.length==5)try{
    a.x=Math.round(Float.parseFloat(data[0])*w);a.y=Math.round(Float.parseFloat(data[1])*h);a.scale=Float.parseFloat(data[2])*h;
    a.open=Boolean.parseBoolean(data[3]);a.fold=Boolean.parseBoolean(data[4]);
   }catch(NumberFormatException ignored){}
   fit(a);
   a.expand.snap(!a.fold);
   if(!a.open)a.settle();
  }
  if(reset)save();
 }
 void fit(Pane a){
  float max=Math.min((w-12f)/a.width,(h-top-6f)/a.height);
  a.scale=Math.clamp(Float.isFinite(a.scale)?a.scale:1f,Math.min(.67f,max),max);
  a.x=Math.clamp(a.x,6,w-6-a.wide());a.y=Math.clamp(a.y,top,h-6-a.high());
  int corner=Math.round(Math.min(w/1600f,h/1000f)*108);
  if(a==ai&&a.x+a.wide()>w-corner&&a.y+a.high()>h-corner)a.y=Math.max(top,h-corner-a.high());
 }
 void save(){
  Properties all=new Properties();
  for(Pane a:order)all.setProperty(a.id,(a.x/(float)w)+","+(a.y/(float)h)+","+(a.scale/h)+","+a.open+","+a.fold);
  if(practiceLayout!=null){practiceLayout=all;return;}
  try(var out=Files.newOutputStream(file)){all.store(out,null);}catch(java.io.IOException ignored){}
 }
 Pane hit(double x,double y){for(Pane a:order.reversed())if(a.contains(x,y))return a;return null;}
 void front(Pane a){order.remove(a);order.add(a);}
 void start(Pane a,double x,double y,boolean size){a.settle();drag=a;resize=size;sx=x-a.x;sy=y-a.y;}
 void move(double x,double y){
  Pane a=drag;
  if(resize)a.scale=(float)Math.max((x-a.x)/a.width,(y-a.y)/a.height);
  else{
   a.x=(int)(x-sx);a.y=(int)(y-sy);
   if(a.x<20)a.x=12;if(a.y<top+8)a.y=top;
   if(w-a.x-a.wide()<20)a.x=w-a.wide()-12;if(h-a.y-a.high()<20)a.y=h-a.high()-12;
  }
  fit(a);
 }
}
