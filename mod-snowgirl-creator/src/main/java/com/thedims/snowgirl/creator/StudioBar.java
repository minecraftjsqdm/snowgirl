package com.thedims.snowgirl.creator;

import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Set;

final class StudioBar {
    private static final String[] IDS={
        "back","objects","properties","timeline","assets","camera","curves","effects","bones","logic","physics","record",
        "world","live","building","backdrop","undo","redo","layout","hide","theme","fonts","save","export","ai"};
    private static final String[] TIPS={
        "返回工程首页","场景对象","对象属性","时间轴","素材库","摄像机","曲线编辑","特效","骨骼编辑","逻辑编辑器","物理模拟","动作录制",
        "进入世界","实时录制","建筑导入","布景帧","撤销","重做","窗口布局","隐藏界面","切换主题","字体设置","保存工程","导出工程","AI 助手"};
    private static final int AI=IDS.length-1, PITCH=52, FIRST=350, RADIUS=20;
    private static final int W=1780,H=228,CORNER_H=144, HOT_Y=118;
    private static int tipX(int i){return 60+120*(i%13);}
    private static int tipY(int i){return 164+40*(i/13);}
    private static final ResourceLocation PAGE=ResourceLocation.fromNamespaceAndPath("snowgirl_creator","dynamic/studio_bar");
    private static final BufferedImage IMAGE=new BufferedImage(W*2,H*2,BufferedImage.TYPE_INT_ARGB);
    private record State(boolean dark,String name,String status,String tool,int mask,int fontRevision,boolean practice){}
    private final UiMotion[] light=new UiMotion[IDS.length];
    private int pressed=-1,tip=-1;
    private long pressStart,tipStart;
    StudioBar(){java.util.Arrays.setAll(light,i->new UiMotion());}
    private static State cached;
    private static final AbstractTexture TEXTURE=new AbstractTexture(){
        @Override public void load(ResourceManager resources){
            TextureUtil.prepareImage(getId(),W*2,H*2);setFilter(true,false);cached=null;
        }
    };
    private static boolean registered;
    private float scale,left,cornerScale,cornerX,cornerY;

    static void feather(GuiGraphics g,int x,int y){
        if(cached!=null)g.blit(PAGE,x,y,18,18,35,34,36,36,W,H);
    }
    private static int center(int i){return FIRST+PITCH*i;}
    private int locate(double x,double y){
        if(scale<=0)return -1;
        double dx=(x-cornerX)/cornerScale-118,dy=(y-cornerY)/cornerScale-86;
        if(dx*dx+dy*dy<=1225)return AI;
        x=(x-left)/scale;y/=scale;
        if(y<22||y>=82)return -1;
        if(Math.abs(y-52)<RADIUS){
            int i=(int)Math.round((x-FIRST)/PITCH);
            if(i>=0&&i<AI&&Math.abs(x-center(i))<RADIUS)return i;
        }
        double cx=x<307?Math.clamp(x,37,281):Math.clamp(x,333,1563);
        return Math.hypot(x-cx,y-Math.clamp(y,39,65))<=17?-2:-1;
    }
    String hit(double x,double y,boolean click){
        int i=locate(x,y);
        if(click&&i>=0){pressed=i;pressStart=net.minecraft.Util.getMillis();}
        return i==-1?null:i==-2?"":IDS[i];
    }
    void highlight(GuiGraphics g,String id,int color){
        for(int i=0;i<AI;i++)if(IDS[i].equals(id)){
            int size=Math.round(44*scale);
            g.renderOutline(Math.round(left+(center(i)-22)*scale),Math.round(30*scale),size,size,color);
            return;
        }
    }
    void render(GuiGraphics g,int w,int h,int mx,int my,boolean dark,String name,String status,String tool,Set<String> active,boolean practice){
        cornerScale=Math.min(w/1600f,h/1000f);
        scale=cornerScale*.9f;left=(w-1600*scale)/2;
        cornerX=w-180*cornerScale;cornerY=h-CORNER_H*cornerScale;
        int mask=0;
        for(int i=0;i<IDS.length;i++)if(active.contains(IDS[i]))mask|=1<<i;
        State state=new State(dark,name,status,tool,mask,StudioFont.revision(),practice);
        if(!registered){Minecraft.getInstance().getTextureManager().register(PAGE,TEXTURE);registered=true;}
        if(!state.equals(cached)){
            paint(state);TEXTURE.bind();
            RenderSystem.pixelStore(GL11.GL_UNPACK_ROW_LENGTH,0);
            RenderSystem.pixelStore(GL11.GL_UNPACK_SKIP_PIXELS,0);
            RenderSystem.pixelStore(GL11.GL_UNPACK_SKIP_ROWS,0);
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,0,W*2,H*2,GL12.GL_BGRA,GL12.GL_UNSIGNED_INT_8_8_8_8_REV,
                    ((DataBufferInt)IMAGE.getRaster().getDataBuffer()).getData());
            cached=state;
        }
        long now=net.minecraft.Util.getMillis();
        int hover=locate(mx,my);
        if(hover!=tip){tip=hover;tipStart=now;}
        float k=UiMotion.press(now-pressStart);
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        g.pose().pushPose();g.pose().translate(left,0,0);g.pose().scale(scale,scale,1);
        g.blit(PAGE,0,0,0,0,1600,90,W,H);
        for(int i=0;i<AI;i++){
            float amount=light[i].towards(hover==i,now,120);
            boolean down=pressed==i&&k!=1;
            if(amount==0&&!down)continue;
            int x=center(i);
            if(down){
                g.blit(PAGE,x-22,30,18,HOT_Y-22,44,44,W,H);
                g.pose().pushPose();UiMotion.scaleAt(g,x,52,k);
                g.blit(PAGE,x-22,30,x-22,30,44,44,W,H);
            }
            blend(g,x-22,30,x-22,HOT_Y-22,44,44,amount);
            if(down)g.pose().popPose();
        }
        if(tip>=0&&tip<AI)drawTip(g,Math.clamp(center(tip),80,1520),110,now);
        g.pose().popPose();
        g.pose().pushPose();g.pose().translate(cornerX,cornerY,0);g.pose().scale(cornerScale,cornerScale,1);
        g.blit(PAGE,0,0,1600,0,180,CORNER_H,W,H);
        blend(g,81,49,1681,147,74,74,light[AI].towards(hover==AI,now,120));
        g.pose().pushPose();
        if(pressed==AI)UiMotion.scaleAt(g,118,86,k);
        g.blit(PAGE,98,66,98,HOT_Y-20,40,40,W,H);
        g.pose().popPose();
        if(tip==AI)drawTip(g,118,26,now);
        g.pose().popPose();
        RenderSystem.disableBlend();
    }
    private void drawTip(GuiGraphics g,int x,int y,long now){
        float amount=UiMotion.ease(now-tipStart-90,115);
        blend(g,x-58,y-18,tipX(tip)-58,tipY(tip)-18,116,36,amount);
    }
    private static void blend(GuiGraphics g,int x,int y,int u,int v,int w,int h,float alpha){
        if(alpha<=0)return;
        RenderSystem.setShaderColor(1,1,1,alpha);
        g.blit(PAGE,x,y,u,v,w,h,W,H);
        RenderSystem.setShaderColor(1,1,1,1);
    }
    private static void paint(State s){
        Graphics2D g=IMAGE.createGraphics();
        g.setBackground(new Color(0,true));g.clearRect(0,0,W*2,H*2);g.scale(2,2);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        boolean d=s.dark;
        Color panel=new Color(d?0x1c1d21:0xffffff),ink=new Color(d?0xf3f4f6:0x202124),mid=new Color(d?0xc8ccd5:0x515865);
        Color subtle=new Color(d?0xa0a6b1:0x687384),stroke=new Color(d?0x393b42:0xe1e5eb),blue=new Color(d?0x81abff:0x326ff1);
        Color soft=new Color(d?0x253451:0xeaf1ff),hover=new Color(d?0x344564:0xdce8ff);
        surface(g,20,22,278,60,17,panel);surface(g,316,22,1264,60,17,panel);
        LibraryIcons.feather(g,35,34,36,blue,panel);
        text(g,s.name,82,52,18,ink,true,false,95);
        text(g,s.status,235,41,13,subtle,false,true,104);
        text(g,s.tool,235,63,14,blue,true,true,104);
        // 同一张图集分行缓存常态、悬停态和提示文字，移动鼠标只混合图块。
        g.setColor(panel);g.fillRect(16,HOT_Y-24,48,48);
        for(int i=0;i<AI;i++){
            String id=IDS[i];int x=center(i);
            boolean selected=(s.mask&(1<<i))!=0,primary=id.equals("export");
            switch(id){
                case "camera","world","undo","save" -> {g.setColor(stroke);g.drawLine(x-PITCH/2,40,x-PITCH/2,64);}
            }
            if(selected||primary){
                g.setColor(primary?new Color(d?0x447cee:0x3978f6):soft);
                g.fillRoundRect(x-RADIUS,52-RADIUS,2*RADIUS,2*RADIUS,20,20);
            }
            glyph(g,id,x,primary?Color.WHITE:selected?blue:mid,d);
            g.translate(0,HOT_Y-52);
            g.setColor(panel);g.fillRect(x-23,29,46,46);
            g.setColor(primary?new Color(0x568dff):hover);
            g.fillRoundRect(x-RADIUS,52-RADIUS,2*RADIUS,2*RADIUS,20,20);
            glyph(g,id,x,primary?Color.WHITE:blue,d);
            g.translate(0,52-HOT_Y);
        }
        boolean ai=(s.mask&(1<<AI))!=0;
        surface(g,1683,51,70,70,35,panel);
        for(int y:new int[]{86,184}){
            if(y!=86){g.setColor(new Color(d?0x292b31:0xf2f5fc));g.fillOval(1683,y-35,70,70);}
            g.setColor(ai?mid:stroke);g.setStroke(new BasicStroke(ai?2:1));g.drawOval(1683,y-35,70,70);
        }
        g.setColor(ink);
        if(s.practice)g.fillPolygon(new int[]{111,111,129},new int[]{HOT_Y-11,HOT_Y+11,HOT_Y},3);
        else{star(g,114,HOT_Y+4,12);star(g,126,HOT_Y-8,5.5);}
        for(int i=0;i<TIPS.length;i++){
            int x=tipX(i),y=tipY(i);
            String tip=s.practice&&i==AI?"看演示":s.practice&&i==0?"返回选课":TIPS[i];int width=tip.length()*15+24;
            g.setColor(ink);g.fillRoundRect(x-width/2,y-16,width,32,16,16);
            text(g,tip,x,y,14,panel,false,true,width);
        }
        g.dispose();
    }
    private static void surface(Graphics2D g,int x,int y,int w,int h,int r,Color color){
        g.setColor(new Color(0,0,0,5));
        for(int i=12;i>0;i--){
            int spread=y==22?i/4:i;
            g.fillRoundRect(x-i,y-spread,w+2*i,h+2*spread,2*(r+i),2*(r+spread));
        }
        g.setColor(color);g.fillRoundRect(x,y,w,h,2*r,2*r);
    }
    private static void text(Graphics2D g,String value,int x,int y,int size,Color color,boolean bold,boolean center,int room){
        g.setFont(StudioFont.face(size,bold));g.setColor(color);
        FontMetrics fm=g.getFontMetrics();
        if(fm.stringWidth(value)>room){
            int end=0;
            while(end<value.length()){
                int next=value.offsetByCodePoints(end,1);
                if(fm.stringWidth(value.substring(0,next)+"…")>room)break;
                end=next;
            }
            value=value.substring(0,end)+"…";
        }
        g.drawString(value,x-(center?fm.stringWidth(value)/2f:0),y+(fm.getAscent()-fm.getDescent())/2f);
    }
    private static void star(Graphics2D g,int x,int y,double r){
        Path2D p=new Path2D.Double();p.moveTo(x+r,y);
        for(int i=1;i<=128;i++){
            double t=i*Math.PI/64,c=Math.cos(t),s=Math.sin(t);p.lineTo(x+r*c*c*c,y+r*s*s*s);
        }
        g.fill(p);
    }
    private static void line(Graphics2D g,double... xy){
        Path2D p=new Path2D.Double();p.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2)p.lineTo(xy[i],xy[i+1]);
        g.draw(p);
    }
    private static void circle(Graphics2D g,int x,int y,double r){g.draw(new Ellipse2D.Double(x-r,y-r,2*r,2*r));}
    private static void glyph(Graphics2D parent,String id,int x,Color color,boolean dark){
        Graphics2D g=(Graphics2D)parent.create();g.translate(x,52);g.setColor(color);
        g.setStroke(new BasicStroke(1.75f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        switch(id){
            case "world" -> {
                line(g,-3,-6,-3,-10,9,-10,9,10,-3,10,-3,6);
                line(g,-11,0,4,0);line(g,-1,-5,4,0,-1,5);
            }
            case "live" -> {
                g.fill(new Ellipse2D.Double(-3,-3,6,6));
                for(int r:new int[]{7,11}){
                    g.drawArc(-r,-r,2*r,2*r,-45,90);g.drawArc(-r,-r,2*r,2*r,135,90);
                }
            }
            case "building" -> {
                line(g,-11,-1,0,-10,11,-1);line(g,-8,-2,-8,10,8,10,8,-2);
                line(g,0,-3,0,6);line(g,-4,2,0,6,4,2);
            }
            case "backdrop" -> {
                g.drawRoundRect(-7,-10,17,16,4,4);line(g,-11,-5,-11,10,5,10);
                circle(g,-2,-5,1.4);line(g,-7,3,-3,-1,0,2,5,-3,10,2);
            }
            case "fonts" -> {line(g,-8,-5,-8,-9,8,-9,8,-5);line(g,0,-9,0,9);line(g,-4,9,4,9);}
            case "save" -> {
                line(g,-10,-10,5,-10,10,-5,10,10,-10,10,-10,-10);
                line(g,-5,-10,-5,-3,4,-3,4,-10);line(g,-6,10,-6,2,6,2,6,10);
            }
            case "objects" -> {line(g,-10,-5,0,-10,10,-5,0,0,-10,-5);line(g,-10,0,0,5,10,0);line(g,-10,5,0,10,10,5);}
            case "properties" -> {
                int y=-7;
                for(int a:new int[]{-4,4,-2}){line(g,-10,y,a-3,y);circle(g,a,y,2.6);line(g,a+3,y,10,y);y+=7;}
            }
            case "timeline" -> {line(g,-9,-10,-9,10);line(g,-6,-7,8,-7);line(g,-6,0,2,0);line(g,-6,7,10,7);line(g,5,-3,8,0,5,3,2,0,5,-3);}
            case "camera" -> {g.drawRoundRect(-10,-7,14,14,6,6);line(g,4,-3,10,-7,10,7,4,3);}
            case "curves" -> {
                Path2D p=new Path2D.Double();p.moveTo(-8,8);
                for(int i=-15;i<=16;i++)p.lineTo(i/2.,-8*Math.sin(i*Math.PI/32));
                g.draw(p);circle(g,-8,8,2.3);circle(g,8,-8,2.3);
            }
            case "effects" -> {line(g,-2,-6,0,0,6,2,0,4,-2,10,-4,4,-10,2,-4,0,-2,-6);line(g,7,-10.5,9,-9,10.5,-7,9,-5,7,-3.5,5,-5,3.5,-7,5,-9,7,-10.5);}
            case "bones" -> {line(g,-8,3,3,-8);line(g,-3,8,8,-3);circle(g,-8,6,3);circle(g,-5,9,3);circle(g,5,-9,3);circle(g,8,-6,3);}
            case "logic" -> {g.drawRoundRect(-12,-3,6,6,3,3);g.drawRoundRect(5,-10,6,6,3,3);g.drawRoundRect(5,4,6,6,3,3);line(g,-6,0,0,0,0,-7,5,-7);line(g,0,0,0,7,5,7);}
            case "physics" -> {for(int i=0;i<3;i++){g.drawOval(-10,-4,20,8);g.rotate(Math.PI/3);}}
            case "undo","redo" -> {if(id.equals("redo"))g.scale(-1,1);line(g,-4,-8,-10,-2,-4,4);line(g,-9,-2,3,-2,7,-1,9,2,9,8);}
            default -> LibraryIcons.draw(g,switch(id){
                case "assets" -> "folderplus";case "layout" -> "cube";case "hide" -> "eye";
                case "theme" -> dark?"sun":"moon";case "record" -> "rec";default -> id;
            },0,0,id.equals("back")?20:22,color);
        }
        g.dispose();
    }
}
