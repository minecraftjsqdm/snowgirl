package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Scene;
import com.thedims.snowgirl.Scene.Backdrop;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class BackdropScreen extends Screen {
 private final Studio editor;
 private final Set<Backdrop> selection=new LinkedHashSet<>();
 private int first;
 private String clipboard;
 BackdropScreen(Studio editor){super(Component.literal("场景方块"));this.editor=editor;}
 private void button(int x,int y,int w,String name,Runnable action){
  addRenderableWidget(Button.builder(Component.literal(name),b->action.run()).bounds(x,y,w,18).build());
 }
 protected void init(){
  button(8,6,54,"返回",this::onClose);
  button(68,6,48,"撤销",()->history(true));button(120,6,48,"重做",()->history(false));
  button(172,6,54,"全选",()->{selection.addAll(editor.s.backdrops);rebuildWidgets();});
  button(230,6,54,"取消选择",()->{selection.clear();rebuildWidgets();});
  List<Backdrop> frames=editor.s.backdrops.stream().sorted(Comparator.comparingLong(a->a.tick)).toList();
  first=Math.clamp(first,0,Math.max(0,frames.size()-rows()));
  for(int i=first;i<Math.min(first+rows(),frames.size());i++){
   var frame=frames.get(i);int y=42+(i-first)*20;
   button(8,y,width-86,(selection.contains(frame)?"[选中]  ":"")+frame.tick+"t   "+frame.name+"   ·   "+frame.chunks.size()+" 分片",()->{
    if(!selection.remove(frame))selection.add(frame);rebuildWidgets();
   });
   button(width-74,y,66,"定位",()->{onClose();editor.locate(frame.tick);});
  }
  String[] labels={"前移一刻","后移一刻","复制","粘贴到此刻","此刻清空","删除帧"};
  int w=(width-16)/6;
  for(int i=0;i<labels.length;i++){int action=i;button(8+i*w,height-40,w-2,labels[i],()->apply(action));}
 }
 private int rows(){return Math.max(1,(height-86)/20);}
 private void history(boolean back){editor.journal.history(back);selection.clear();rebuildWidgets();}
 private void apply(int action){
  if(action!=3&&selection.isEmpty()){editor.message="请先选择布景帧";return;}
  if(action==2){clipboard=Scene.JSON.toJson(selection);editor.message="已复制 "+selection.size()+" 帧";return;}
  if(action==3&&clipboard==null){editor.message="请先复制布景帧";return;}
  editor.run(()->{
   if(action<2){
    for(var frame:selection)frame.tick=Math.addExact(frame.tick,action==0?-1:1);
   }else if(action==5)editor.s.backdrops.removeAll(selection);
   else{
    var copies=Scene.JSON.fromJson(action==3?clipboard:Scene.JSON.toJson(selection),Backdrop[].class);
    long start=Arrays.stream(copies).mapToLong(b->b.tick).min().orElseThrow();
    for(var frame:copies){
     frame.id=UUID.randomUUID().toString();frame.tick=action==3?Math.addExact(editor.t,frame.tick-start):editor.t;
     if(action==4){
      frame.name="清空 · "+frame.name;
      for(var chunk:frame.chunks)for(var cell:chunk.blocks){cell.state="minecraft:air";cell.nbt="";}
     }
     editor.s.backdrops.add(frame);
    }
   }
   editor.s.check();editor.preview();editor.message="已更新布景帧";
  });
  selection.clear();rebuildWidgets();
 }
 public boolean mouseScrolled(double x,double y,double dx,double dy){first-=(int)Math.signum(dy);rebuildWidgets();return true;}
 public void render(GuiGraphics g,int x,int y,float partial){
  super.render(g,x,y,partial);g.drawString(font,"场景方块 · "+editor.t+"t  /  已选 "+selection.size()+" 帧",10,29,0xffffffff);
  g.drawString(font,font.plainSubstrByWidth(editor.message,width-20),10,height-16,0xffffffff);
 }
 public void onClose(){minecraft.setScreen(editor);}
}
