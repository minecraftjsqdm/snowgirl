package com.thedims.snowgirl.creator;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor;

final class UiMotion {
    private float from, target;
    private long start;
    private int duration;

    static float ease(long elapsed,int ms){
        float remaining=1-Math.clamp(elapsed/(float)ms,0f,1f);
        return 1-remaining*remaining;
    }
    float value(long now){
        if(duration==0||now>=start+duration)return target;
        return from+(target-from)*ease(now-start,duration);
    }
    float towards(boolean on,long now,int ms){
        float next=on?1:0;
        if(next!=target){
            from=value(now);target=next;start=now;
            duration=Math.round(ms*Math.abs(target-from));
        }
        return value(now);
    }
    void snap(boolean on){from=target=on?1:0;duration=0;}
    static float press(long elapsed){
        if(elapsed<0||elapsed>=150)return 1;
        return 1-.08f*(elapsed<45?ease(elapsed,45):1-ease(elapsed-45,105));
    }
    static void scaleAt(GuiGraphics g,float x,float y,float amount){
        g.pose().translate(x*(1-amount),y*(1-amount),0);
        g.pose().scale(amount,amount,1);
    }
    static abstract class Control extends Button {
        private final UiMotion hover=new UiMotion();
        private long pressed=-150;
        private float light;
        Control(int x,int y,int w,int h,String title,OnPress action){
            super(x,y,w,h,Component.literal(title),action,s->s.get());
        }
        @Override public void onPress(){pressed=Util.getMillis();super.onPress();}
        int tint(int base,int hot){return FastColor.ARGB32.lerp(light,base,hot);}
        @Override protected final void renderWidget(GuiGraphics g,int mx,int my,float partial){
            long now=Util.getMillis();
            light=hover.towards(active&&isHoveredOrFocused(),now,125);
            float k=press(now-pressed);
            if(k!=1){
                g.pose().pushPose();
                scaleAt(g,getX()+getWidth()*.5f,getY()+getHeight()*.5f,1-(1-k)*.45f);
            }
            draw(g);
            if(k!=1)g.pose().popPose();
        }
        abstract void draw(GuiGraphics g);
    }
}
