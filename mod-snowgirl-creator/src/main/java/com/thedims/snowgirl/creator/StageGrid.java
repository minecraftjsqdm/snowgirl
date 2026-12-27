package com.thedims.snowgirl.creator;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.thedims.snowgirl.Playback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class StageGrid {
    private static void quad(VertexConsumer out,Matrix4f pose,float x,float y,float x2,float y2,int color){
        out.addVertex(pose,x,y,0).setColor(color);out.addVertex(pose,x,y2,0).setColor(color);
        out.addVertex(pose,x2,y2,0).setColor(color);out.addVertex(pose,x2,y,0).setColor(color);
    }

    static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL||StageBlock.hidden||!StudioWorld.managed())return;
        var mc=Minecraft.getInstance();
        Studio p=mc.screen instanceof Studio studio?studio:null;
        if(p!=null?(p.hidden||!p.free||!Playback.observing()):Playback.active())return;
        var view=p==null?StageView.PERSPECTIVE:p.stageView;
        boolean side=view==StageView.SIDE,vertical=side||view==StageView.FRONT;
        var origin=p==null?new Vec3(0,64,0):Playback.previewOrigin();
        var camera=e.getCamera().getPosition().subtract(origin);
        // AFTER_LEVEL 已退出世界矩阵栈，网格与电影机各自只应用一次视图矩阵。
        var pose=new Matrix4f(e.getModelViewMatrix()).translate((float)-camera.x,(float)-camera.y,(float)-camera.z);
        if(vertical){
            // 立面网格放到物体后方，避免穿过布景。侧视时 +Y 在画面左侧。
            if(side)pose.translate((float)p.cx-96,0,0).rotateY(-(float)Math.PI/2);
            else pose.translate(0,0,(float)p.cz-96);
        }else pose.translate(0,.009f,0).rotateX((float)Math.PI/2);
        var buffers=mc.renderBuffers().bufferSource();var type=RenderType.debugQuads();var out=buffers.getBuffer(type);
        int u=side?1:0,v=vertical?2:1;
        float x=(float)(side?camera.z:camera.x),y=(float)(vertical?camera.y:camera.z);
        boolean ortho=view!=StageView.PERSPECTIVE;
        float unit=ortho?2*p.halfHeight()/mc.getWindow().getHeight():.018f;
        int step=unit>1?100:unit>.15f?10:1;
        int cx=Math.round(x/step)*step,cy=Math.round(y/step)*step;
        int extent=ortho?(int)Math.ceil(p.halfHeight()*Math.max(1,(double)p.width/p.height))+step*2:90;
        int count=(extent+step-1)/step;
        for(int i=-count;i<=count;i++)for(int axis=0;axis<2;axis++){
            int n=(axis==0?cx:cy)+i*step;
            boolean major=n%(step*10)==0;
            float w=unit*(n==0?1.55f:major?.9f:.55f);
            int color=n==0?StageView.color(axis==0?v:u,true):major?0xb5bfd9f1:0x55a9c7e1;
            if(axis==0)quad(out,pose,n-w,cy-extent,n+w,cy+extent,color);
            else quad(out,pose,cx-extent,n-w,cx+extent,n+w,color);
        }
        if(!ortho){
            var up=new Matrix4f(e.getModelViewMatrix()).translate((float)-camera.x,(float)-camera.y,(float)-camera.z);
            up.rotateY((float)Math.toRadians(-e.getCamera().getYRot()));
            quad(out,up,-.028f,.01f,.028f,extent,StageView.color(2,true));
        }
        buffers.endBatch(type);
        int interval=step*(unit/step>.075f?20:10);
        int radius=ortho?Math.min(4,count/10+1):2;
        for(int i=-radius;i<=radius;i++)for(int j=-radius;j<=radius;j++){
            int a=(Math.round(x/interval)+i)*interval,b=(Math.round(y/interval)+j)*interval;
            String label=a==0&&b==0?"O (0,0)":Studio.AXES[u]+a+"  "+Studio.AXES[v]+b;
            var pt=pose.transformPosition(new Vector3f(a,b,0));
            if(pt.z>=-.1f)continue;
            float size=ortho?unit*1.55f:Math.clamp(-pt.z*.0018f,.012f,.068f);
            var text=new Matrix4f().translation(pt.x,pt.y,pt.z+.003f).scale(size,-size,size);
            mc.font.drawInBatch(label,4,4,0xffe7f2ff,false,text,buffers,Font.DisplayMode.NORMAL,0x88233142,15728880);
        }
        buffers.endBatch();
    }
}
