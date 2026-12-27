package com.thedims.snowgirl.creator;

import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Vector3f;
import static com.thedims.snowgirl.creator.Studio.*;

final class ViewCompass {
    private static final int W=116,H=137,R=32;
    private static final StageView[] FACES={StageView.SIDE,StageView.FRONT,StageView.TOP};
    private final Vector3f[] ends={new Vector3f(),new Vector3f(),new Vector3f()};
    private final int[] order={0,1,2};
    private int x,y;

    private void layout(Studio p){
        y=Math.round(p.h*.104f)+(p.practice==null?0:40);x=p.w-W-14;
        for(var pane:p.windows.order)if(pane.open&&pane.x>p.w/2&&pane.y<y+H+8&&pane.x+pane.wide()>x-8)
            x=Math.min(x,pane.x-W-10);
        for(int i=0;i<3;i++)ends[i].set(StageView.screenAxis(p.eye,i)).mul(R);
        for(int i=0;i<2;i++)for(int j=i+1;j<3;j++)if(ends[order[i]].z>ends[order[j]].z){
            int tmp=order[i];order[i]=order[j];order[j]=tmp;
        }
    }
    private StageView hit(double mx,double my){
        if(my>=H-24&&my<H-4&&mx>=4&&mx<W-4)return FACES[(int)(mx-4)/36];
        if(my>=4&&my<24&&mx>=W-42&&mx<W-4)return StageView.PERSPECTIVE;
        double nearest=12;StageView face=null;
        for(int j=2;j>=0;j--){
            int i=order[j];var v=ends[i];
            double d=Math.hypot(mx-W/2-v.x,my-68-v.y);
            if(d<nearest){nearest=d;face=FACES[i];}
        }
        return face;
    }
    boolean click(Studio p,double mx,double my,int button){
        layout(p);mx-=x;my-=y;
        if(mx<0||mx>=W||my<0||my>=H)return false;
        var face=hit(mx,my);
        if(button==0&&face!=null)p.setStageView(face);
        return true;
    }
    private static void line(GuiGraphics g,Vector3f v,int color){
        var stack=g.pose();stack.pushPose();stack.translate(W/2,68,0);
        stack.mulPose(Axis.ZP.rotation((float)Math.atan2(v.y,v.x)));
        int length=(int)Math.round(Math.hypot(v.x,v.y));
        g.fill(-length,-1,0,1,LINE);g.fill(0,-1,length,1,color);stack.popPose();
    }
    private static void button(Studio p,GuiGraphics g,StageView face,StageView hover,int x,int y,int tint){
        boolean active=p.stageView==face;
        p.tile(g,x,y,34,18,active?SOFT:hover==face?HOVER:FIELD);
        String title=face.title;
        p.label(g,title,x+17-p.fontForPanel().width(title)/2,y+4,active?tint:hover==face?INK:MUTE);
        if(active)g.fill(x+9,y+16,x+25,y+18,tint);
    }
    void draw(Studio p,GuiGraphics g,int mx,int my){
        layout(p);
        StageView hover=hit(mx-x,my-y);
        g.pose().pushPose();g.pose().translate(x,y,0);
        p.tile(g,-1,-1,W+2,H+2,LINE);p.tile(g,0,0,W,H,PAPER);
        p.label(g,p.stageView==StageView.PERSPECTIVE?"自由环绕":p.stageView.title+" · 正交",8,9,INK);
        button(p,g,StageView.PERSPECTIVE,hover,W-40,5,BLUE);
        for(int i:order){
            var v=ends[i];int tint=StageView.color(i,dark);
            line(g,v,tint);
            if(Math.hypot(v.x,v.y)>12)StudioFont.dot(g,W/2-Math.round(v.x),68-Math.round(v.y),3,MUTE);
        }
        StudioFont.dot(g,W/2,68,4,INK);
        for(int i:order){
            int cx=W/2+Math.round(ends[i].x),cy=68+Math.round(ends[i].y);
            if(hover==FACES[i])StudioFont.dot(g,cx,cy,12,INK);
            StudioFont.dot(g,cx,cy,10,StageView.color(i,dark));
            StudioFont.text(g,p.fontForPanel(),AXES[i],cx-p.fontForPanel().width(AXES[i])/2,cy-5,PAPER,true);
        }
        for(int i=0;i<3;i++)button(p,g,FACES[i],hover,5+36*i,H-23,StageView.color(i,dark));
        g.pose().popPose();
    }
}
