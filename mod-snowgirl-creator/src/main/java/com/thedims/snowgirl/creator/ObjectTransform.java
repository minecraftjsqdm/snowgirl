package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Scene;
import static com.thedims.snowgirl.Scene.*;
import java.util.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** 每次手势只取一次初始姿态，避免拖动过程中累积误差。 */
final class ObjectTransform {
    private record Start(Key local, Key world, Quaternionf parent) {}
    private final Map<Track, Start> starts = new LinkedHashMap<>();
    private final Scene scene;
    private final long time;
    private final Vector3f pivot = new Vector3f();

    ObjectTransform(Scene scene, Collection<Track> tracks, long time, boolean auto) {
        this.scene=scene;
        this.time=time;
        Map<String,Track> parents=new HashMap<>();
        for(Track a:scene.tracks)if(a.objectKind.equals("structure")){
            parents.put(a.name,a);
            if(!a.structureId.isEmpty())parents.put(a.structureId,a);
        }
        for(Track a:tracks){
            if(a.locked)throw new IllegalArgumentException("请先解锁："+a.name);
            if(a.kind.equals("bone"))throw new IllegalArgumentException("请选择场景素材");
            if(a.kind.equals("camera")&&!a.target.isEmpty())throw new IllegalArgumentException("请先解除镜头跟随");
            boolean inherited=false;
            for(Track b=parents.get(a.parent);b!=null;b=parents.get(b.parent)){
                if(tracks.contains(b)){inherited=true;break;}
            }
            if(inherited)continue;
            if(!auto&&a.keys.stream().noneMatch(k->k.t==time))throw new IllegalArgumentException("请开启自动帧或先写入当前帧："+a.name);
            Key local=a.at(time).copy(),world=scene.worldKey(a,time);
            local.t=time;
            if(a.objectKind.equals("block")){
                local.x=a.blockX+.5f;local.y=a.blockY+.5f;local.z=a.blockZ+.5f;
                local.yaw=local.pitch=local.roll=0;local.scale=local.scaleX=local.scaleY=local.scaleZ=1;
            }
            starts.put(a,new Start(local,world,world.rotation().mul(local.rotation().conjugate())));
            pivot.add(world.x,world.y,world.z);
        }
        pivot.div(starts.size());
    }

    private static void display(Track a,Key local){
        if(!a.objectKind.equals("block"))return;
        for(Key k:a.keys){
            k.x=local.x;k.y=local.y;k.z=local.z;k.yaw=k.pitch=k.roll=0;k.scale=k.scaleX=k.scaleY=k.scaleZ=1;
        }
        a.objectKind="display";
    }

    void write(Track active,Key key){
        var start=starts.get(active);
        if(start==null)throw new IllegalArgumentException("请选中组内结构的父对象后写帧");
        var original=start.local;
        Vector3f movement=new Vector3f(key.x-original.x,key.y-original.y,key.z-original.z);
        if(!active.parent.isEmpty()){
            Key local=new Key();local.yaw=active.localYaw;local.pitch=active.localPitch;local.roll=active.localRoll;
            var offset=local.rotation();offset.transform(movement);
            movement.mul(start.world.sx()/original.sx(),start.world.sy()/original.sy(),start.world.sz()/original.sz());
            new Quaternionf(start.parent).mul(offset.conjugate()).transform(movement);
        }
        var rotation=new Quaternionf(start.parent).mul(key.rotation()).mul(start.world.rotation().conjugate());
        pivot.set(start.world.x,start.world.y,start.world.z);
        apply(movement,rotation,key.scale/original.scale,new Vector3f(key.scaleX/original.scaleX,key.scaleY/original.scaleY,key.scaleZ/original.scaleZ));
        active.put(key);
    }

    void apply(Vector3f translation,Quaternionf turn,float factor){apply(translation,turn,factor,new Vector3f(1));}
    void apply(Vector3f translation,Quaternionf turn,float factor,Vector3f axes){
        for(var entry:starts.entrySet()){
            Track a=entry.getKey();Start start=entry.getValue();
            Key k=start.local.copy(),world=start.world;
            display(a,k);
            Vector3f pos=new Vector3f(world.x,world.y,world.z).sub(pivot).mul(factor).mul(axes);
            turn.transform(pos).add(pivot).add(translation);
            scene.setWorldPosition(a,time,k,pos.x,pos.y,pos.z);
            if(turn.x!=0||turn.y!=0||turn.z!=0){
                var angles=new Quaternionf(start.parent).conjugate().mul(turn).mul(world.rotation()).getEulerAnglesYXZ(new Vector3f());
                k.pitch=(float)Math.toDegrees(angles.x);k.yaw=(float)-Math.toDegrees(angles.y);k.roll=(float)Math.toDegrees(angles.z);
            }
            k.scale=Math.max(.00001f,k.scale*factor);
            k.scaleX*=axes.x;k.scaleY*=axes.y;k.scaleZ*=axes.z;
            a.put(k);
        }
    }

    // 复制只调整摆放偏移，不插入或重定时副本的关键帧。
    void offsetCopies(Vector3f delta){
        for(var entry:starts.entrySet()){
            Track a=entry.getKey();Start start=entry.getValue();
            display(a,start.local);
            var k=start.local.copy();var w=start.world;
            scene.setWorldPosition(a,time,k,w.x+delta.x,w.y+delta.y,w.z+delta.z);
            var current=a.at(time);
            float x=k.x-current.x,y=k.y-current.y,z=k.z-current.z;
            for(Key frame:a.keys){frame.x+=x;frame.y+=y;frame.z+=z;}
            for(var point:a.curves.getOrDefault(Axis.X,List.of()))point.value+=x;
            for(var point:a.curves.getOrDefault(Axis.Y,List.of()))point.value+=y;
            for(var point:a.curves.getOrDefault(Axis.Z,List.of()))point.value+=z;
        }
    }
}
