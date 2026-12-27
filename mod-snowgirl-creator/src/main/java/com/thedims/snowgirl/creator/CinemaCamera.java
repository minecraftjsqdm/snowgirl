package com.thedims.snowgirl.creator;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.thedims.snowgirl.EditorViewport;
import com.thedims.snowgirl.Playback;
import com.thedims.snowgirl.Scene.Key;
import com.thedims.snowgirl.Scene.Track;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Intersectionf;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid="snowgirl_creator",value=Dist.CLIENT)
final class CinemaCamera {
    private static final int DARK=0x18212d, BODY=0x394758, STEEL=0x8197aa, SILVER=0xc3d2da;
    private static final int TRIM=0x64dbef, SELECTED=0xffb349, RED=0xff5356;
    private static final float UNIT=1f/16;
    private static final List<Face> HEAD=new ArrayList<>(), STAND=new ArrayList<>();
    private static Vec3 eye;

    private record Face(Vector3f a,Vector3f b,Vector3f c,Vector3f d,int color) {
        void draw(VertexConsumer out,Matrix4f pose,boolean selected){
            int tint=selected&&color==TRIM?SELECTED:color;
            quad(out,pose,a,b,c,d,0xff000000|tint);
        }
        float hit(Vector3f from,Vector3f dir){
            float t=Intersectionf.intersectRayTriangle(from,dir,a,b,c,.00001f);
            return t>=0?t:Intersectionf.intersectRayTriangle(from,dir,a,c,d,.00001f);
        }
    }
    private static void quad(VertexConsumer out,Matrix4f pose,Vector3f a,Vector3f b,Vector3f c,Vector3f d,int tint){
        out.addVertex(pose,a.x,a.y,a.z).setColor(tint);out.addVertex(pose,b.x,b.y,b.z).setColor(tint);
        out.addVertex(pose,c.x,c.y,c.z).setColor(tint);out.addVertex(pose,d.x,d.y,d.z).setColor(tint);
    }
    private static int shade(int rgb,float amount){
        return (int)((rgb>>16)*amount)<<16|(int)((rgb>>8&255)*amount)<<8|(int)((rgb&255)*amount);
    }
    private static void box(List<Face> mesh,Matrix4f pose,int color,float x,float y,float z,float w,float h,float depth){
        var v=new Vector3f[8];
        for(int i=0;i<8;i++)v[i]=pose.transformPosition(new Vector3f(x+((i&1)==0?-w:w)/2,y+((i&2)==0?-h:h)/2,z+((i&4)==0?-depth:depth)/2));
        mesh.add(new Face(v[4],v[5],v[7],v[6],color));
        mesh.add(new Face(v[0],v[2],v[3],v[1],color));
        mesh.add(new Face(v[2],v[6],v[7],v[3],color));
        mesh.add(new Face(v[0],v[1],v[5],v[4],shade(color,.54f)));
        mesh.add(new Face(v[0],v[4],v[6],v[2],shade(color,.85f)));
        mesh.add(new Face(v[1],v[3],v[7],v[5],shade(color,.72f)));
    }
    private static void part(int color,float x,float y,float z,float w,float h,float d){
        box(HEAD,new Matrix4f(),color,x,y,z,w,h,d);
    }
    private static Vector3f rim(int n,float radius,float z){
        double angle=(n+.5)*Math.PI/8;
        return new Vector3f((float)Math.cos(angle)*radius,(float)Math.sin(angle)*radius,z);
    }
    private static void barrel(float z,float end,float radius,float inner,int edge,int front){
        for(int i=0;i<16;i++){
            Vector3f a=rim(i,radius,end),b=rim(i+1,radius,end);
            HEAD.add(new Face(rim(i,radius,z),rim(i+1,radius,z),b,a,shade(edge,.77f+.2f*a.y/radius)));
            HEAD.add(new Face(a,b,rim(i+1,inner,end),rim(i,inner,end),front));
        }
    }
    static {
        // 以光轴为局部 +Z，单位为 1/16 格。机身、遮光斗和镜组共用一个转动中心。
        part(BODY,0,0,-1,13,10,13);
        part(DARK,0,0,5.4f,12,9,.9f);
        part(STEEL,0,5,-1,12,.7f,12);
        part(DARK,0,-5.2f,-1,11,1,13);
        part(STEEL,0,6.4f,-5,2,2.5f,1.6f);
        part(STEEL,0,6.4f,3,2,2.5f,1.6f);
        part(DARK,0,7.8f,-1,2.7f,1.6f,11);
        part(TRIM,0,8.65f,-1,1.5f,.2f,6);
        part(RED,4.7f,4.8f,4.9f,2,1.7f,1.5f);
        for(int side:new int[]{-1,1}){
            part(DARK,side*6.65f,0,-1,1,8,10);
            part(STEEL,side*7.15f,1.6f,2,1,3,3);
            part(TRIM,side*7.65f,1.6f,2,.2f,1.6f,1.6f);
            for(int i=0;i<4;i++)part(BODY,side*7.22f,0,-5+i*1.25f,.45f,5,.65f);
        }
        // 后电池、指示灯和铰接侧监视器。
        part(DARK,0,0,-9,10,8,3.4f);
        part(BODY,0,.2f,-10.8f,8,6,.5f);
        for(int i=0;i<4;i++)part(i==3?RED:TRIM,-2.7f+i*1.8f,1,-11.15f,1.2f,1.8f,.3f);
        part(STEEL,7.1f,0,-6,2.2f,4,2);
        var monitor=new Matrix4f().translate(7,0,-6).rotateY(-.32f);
        box(HEAD,monitor,DARK,5,0,0,10,7,1.2f);
        box(HEAD,monitor,0x2d76a3,5,0,-.64f,8.6f,5.8f,.25f);
        box(HEAD,monitor,0x93ddf0,5,1,-.81f,8.1f,2.9f,.15f);
        box(HEAD,monitor,0x426278,3,-.6f,-.91f,3,2,.18f);
        box(HEAD,monitor,RED,8.2f,1.6f,-1,.8f,.8f,.25f);
        box(HEAD,monitor,BODY,5,0,.72f,8,5,.45f);
        box(HEAD,monitor,TRIM,5,0,1,4,.65f,.2f);
        barrel(5.8f,7,4.5f,3.3f,STEEL,DARK);
        barrel(7,9.3f,4,3.5f,DARK,STEEL);
        barrel(9.3f,10.1f,4.25f,3.6f,TRIM,TRIM);
        barrel(10.1f,12,4.5f,3.6f,BODY,DARK);
        barrel(12,13,5,4.2f,DARK,STEEL);
        barrel(13,13.2f,4.22f,3.35f,DARK,DARK);
        barrel(13.2f,13.3f,3.4f,2.7f,0x285377,0x397eb2);
        barrel(13.3f,13.4f,2.7f,1.7f,0x27558c,0x153860);
        barrel(13.4f,13.5f,1.7f,0,0x112035,0x081322);
        part(0x93edff,-1.25f,1.4f,13.62f,1.6f,.8f,.22f);
        part(0x42a5ee,1.4f,-1.55f,13.6f,1,.5f,.18f);
        var center=new Matrix4f();
        box(STAND,center,DARK,0,-5.9f,0,6,2.6f,6);
        box(STAND,center,STEEL,0,-7.4f,0,5,.6f,5);
        box(STAND,center,BODY,0,-9.1f,0,3.5f,3,3.5f);
        for(int i=0;i<3;i++){
            var leg=new Matrix4f().rotateY(i*2.0943952f).translate(0,-9,1.5f).rotateX(-.47f);
            box(STAND,leg,BODY,0,-4.8f,0,1.8f,10,1.8f);
            box(STAND,leg,STEEL,0,-13,0,1.2f,8,1.2f);
            box(STAND,leg,DARK,0,-9.2f,0,2.1f,1.8f,2.1f);
            box(STAND,leg,TRIM,0,-9,0,2.2f,.52f,2.2f);
            box(STAND,leg,DARK,0,-17.3f,0,2.2f,2,2.2f);
        }
    }
    private static Key key(Studio p,Track a){
        long tick=p.playing?Playback.time():p.t;
        if(!a.kind.equals("camera")||a.visibilityPaused||a.keys.isEmpty()||tick<a.keys.getFirst().t)return null;
        Key k=p.s.worldKey(a,tick).copy();
        if(!a.target.isEmpty())for(Track target:p.s.tracks)if(target.name.equals(a.target)){
            Key at=p.s.worldKey(target,tick);double dx=at.x-k.x,dz=at.z-k.z;
            k.yaw=(float)Math.toDegrees(Math.atan2(-dx,dz));k.pitch=(float)Math.toDegrees(Math.atan2(k.y-at.y,Math.hypot(dx,dz)));break;
        }
        return eye.distanceToSqr(k.x,k.y,k.z)<1.35?null:k;
    }
    private static Matrix4f pose(Key k,boolean head){
        var matrix=new Matrix4f().translation((float)(k.x-eye.x),(float)(k.y-eye.y),(float)(k.z-eye.z));
        return (head?matrix.rotate(k.rotation()):matrix.rotateY((float)Math.toRadians(-k.yaw))).scale(UNIT);
    }
    private static void frustum(VertexConsumer out,Matrix4f pose,Key k){
        float half=(float)Math.toRadians(k.fov*.5),z=14+40*(float)Math.cos(half),r=40*(float)Math.sin(half);
        var tip=new Vector3f(0,0,14);
        for(int i=0;i<16;i++){
            var a=rim(i,r,z);var b=rim(i+1,r,z);
            quad(out,pose,tip,a,b,tip,0x104bbdee);
            quad(out,pose,a,b,rim(i+1,r+.28f,z),rim(i,r+.28f,z),0x8859cbff);
            if(i%4==0)quad(out,pose,tip,a,new Vector3f(a).rotateZ(.014f),tip,0x8865d1ff);
        }
    }
    // 工程封面先复制干净的画面，再向有深度测试的世界缓冲区绘制编辑辅助物。
    @SubscribeEvent(priority=EventPriority.LOWEST)
    static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
        var mc=Minecraft.getInstance();eye=null;
        if(!(mc.screen instanceof Studio p)||!p.free||p.hidden||!Playback.observing()||mc.getOverlay()!=null)return;
        eye=e.getCamera().getPosition().subtract(Playback.previewOrigin());
        var buffers=mc.renderBuffers().bufferSource();var type=RenderType.debugQuads();var out=buffers.getBuffer(type);
        for(Track a:p.s.tracks){
            Key k=key(p,a);if(k==null)continue;
            boolean selected=p.objects.highlight(a);
            var head=new Matrix4f(e.getModelViewMatrix()).mul(pose(k,true));
            var stand=new Matrix4f(e.getModelViewMatrix()).mul(pose(k,false));
            for(Face face:STAND)face.draw(out,stand,selected);
            for(Face face:HEAD)face.draw(out,head,selected);
            frustum(out,head,k);
        }
        buffers.endBatch(type);
    }
    static EditorViewport.Hit pick(Studio p,double u,double v,EditorViewport.Hit nearest){
        var ray=EditorViewport.ray(u,v);
        if(eye==null||ray==null)return nearest;
        var start=ray.from().subtract(eye);
        double limit=nearest==null?Double.POSITIVE_INFINITY:nearest.point().distanceTo(ray.from());
        for(Track a:p.s.tracks){
            Key k=key(p,a);if(k==null)continue;
            for(var mesh:List.of(STAND,HEAD)){
                var local=pose(k,mesh==HEAD).invert();var from=local.transformPosition(start.toVector3f());
                var dir=local.transformDirection(ray.direction().toVector3f());
                for(Face f:mesh){
                    float t=f.hit(from,dir);if(t<0||t>=limit)continue;
                    limit=t;nearest=new EditorViewport.Hit(a,ray.from().add(ray.direction().scale(t)),Vec3.ZERO);
                }
            }
        }
        return nearest;
    }
}
