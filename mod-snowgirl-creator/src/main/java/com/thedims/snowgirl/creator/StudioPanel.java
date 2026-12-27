package com.thedims.snowgirl.creator;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import static com.thedims.snowgirl.creator.Studio.*;

/** 只管理内容区的控件与焦点；窗口边框和坐标变换由工作室负责。 */
abstract class StudioPanel extends Screen {
 final Studio p;
 StudioPanel(Studio p,String title){super(Component.literal(title));this.p=p;}
 @Override public final void renderBackground(GuiGraphics g,int mx,int my,float f){}
 @Override public final void onClose(){p.closePanel(this);}
 void blur(){setFocused(null);setDragging(false);}
 boolean typing(){return getFocused() instanceof EditBox;}
 @Override public boolean mouseClicked(double x,double y,int button){
  boolean handled=super.mouseClicked(x,y,button);
  if(!handled)blur();
  return handled;
 }
 Button control(int x,int y,int w,String label,boolean primary,Runnable action){
  return addRenderableWidget(new UiMotion.Control(x,y,w,19,label,b->action.run()){
   void draw(GuiGraphics g){
    p.tile(g,getX(),getY(),getWidth(),19,!active?FIELD:primary?tint(BLUE,PRIMARY_HOVER):tint(FIELD,HOVER));
    String text=font.plainSubstrByWidth(getMessage().getString(),getWidth()-6);
    p.label(g,text,getX()+(getWidth()-font.width(text))/2,getY()+5,!active?MUTE:primary?PAPER:tint(INK,BLUE));
   }
  });
 }
 EditBox entryField(int x,int y,int w,String hint,String value){
  EditBox b=addRenderableWidget(new EditBox(font,x+5,y+5,w-10,12,Component.literal(hint)){
   @Override public boolean isMouseOver(double mx,double my){
    return visible&&active&&mx>=getX()-5&&mx<getX()+getWidth()+5&&my>=getY()-5&&my<getY()+14;
   }
   @Override public void renderWidget(GuiGraphics g,int mx,int my,float f){
    int l=getX()-5,t=getY()-5;
    p.tile(g,l,t,getWidth()+10,19,isFocused()?BLUE:LINE);
    p.tile(g,l+1,t+1,getWidth()+8,17,FIELD);
    setTextColor(INK);
    if(isFocused())StudioFont.edit(g,this,getValue(),INK);
    else p.label(g,font.plainSubstrByWidth(getValue().isEmpty()?hint:getValue(),getWidth()),getX(),getY(),getValue().isEmpty()?MUTE:INK);
   }
  });
  b.setBordered(false);b.setMaxLength(Math.max(1024,value.length()));b.setValue(value);return b;
 }
}
