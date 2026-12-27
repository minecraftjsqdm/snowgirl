package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Playback;
import com.thedims.snowgirl.Scene.Key;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public enum StageView {
    SIDE("侧视",90,0), FRONT("正视",180,0), TOP("俯视",180,90), PERSPECTIVE("透视",145,28);

    final String title;
    final float yaw,pitch;
    StageView(String title,float yaw,float pitch){this.title=title;this.yaw=yaw;this.pitch=pitch;}

    void align(Key eye){eye.yaw=yaw;eye.pitch=pitch;eye.roll=0;eye.shake=0;}

    // 舞台 XYZ = 世界 XZY；工程和引擎仍使用世界坐标。
    static int worldAxis(int axis){return axis==0?0:3-axis;}
    static Vector3f direction(int axis){return new Vector3f().setComponent(worldAxis(axis),1);}
    static Vector3f screenAxis(Key eye,int axis){
        var v=direction(axis).rotateY((float)Math.toRadians(eye.yaw-180)).rotateX((float)Math.toRadians(eye.pitch));
        return v.mul(1,-1,1);
    }
    static int color(int axis,boolean dark){
        return switch(axis){
            case 0 -> dark?0xffff686f:0xffc52d43;
            case 1 -> dark?0xff4fdf92:0xff00824b;
            default -> dark?0xff65a7ff:0xff2564d6;
        };
    }
    static float[] properties(Key k){
        return new float[]{k.x,k.z,k.y,k.yaw,k.pitch,k.roll,k.scale,k.fov,k.scaleX,k.scaleZ,k.scaleY};
    }
    static void properties(Key k,float[] v){
        k.x=v[0];k.z=v[1];k.y=v[2];k.yaw=v[3];k.pitch=v[4];k.roll=v[5];
        k.scale=v[6];k.fov=v[7];k.scaleX=v[8];k.scaleZ=v[9];k.scaleY=v[10];
    }

    static net.minecraft.world.phys.AABB backdropBounds(com.thedims.snowgirl.Scene scene,long tick){
        var min=new Vector3f(Float.POSITIVE_INFINITY);var max=new Vector3f(Float.NEGATIVE_INFINITY);
        var pos=new Vector3f();
        for(var entry:scene.backdropAt(tick).entrySet()){
            if(entry.getValue().state.equals("minecraft:air"))continue;
            var b=entry.getKey();pos.set(b.getX(),b.getY(),b.getZ());min.min(pos);max.max(pos);
        }
        return !min.isFinite()?null:new net.minecraft.world.phys.AABB(min.x,min.y,min.z,max.x+1,max.y+1,max.z+1);
    }

    static Matrix4f orthographic(float halfHeight,float aspect,float far,boolean cull){
        float halfWidth=halfHeight*aspect;
        // 原版会沿视线后退直到装下 8 格相机立方体，平行投影后退无法扩大视野。
        if(cull){halfWidth=Math.max(16,halfWidth);halfHeight=Math.max(16,halfHeight);}
        return new Matrix4f().ortho(-halfWidth,halfWidth,-halfHeight,halfHeight,cull?-16:.05f,far);
    }

    public static Matrix4f projection(Matrix4f original,boolean cull){
        var mc=Minecraft.getInstance();
        if(!(mc.screen instanceof Studio p)||!p.free||p.stageView==PERSPECTIVE||!Playback.observing())return original;
        var window=mc.getWindow();
        return orthographic(p.halfHeight(),(float)window.getWidth()/window.getHeight(),mc.gameRenderer.getDepthFar(),cull);
    }
}
