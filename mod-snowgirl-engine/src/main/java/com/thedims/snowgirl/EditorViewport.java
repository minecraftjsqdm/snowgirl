package com.thedims.snowgirl;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import static com.thedims.snowgirl.Scene.*;

public final class EditorViewport {
    private static final Matrix4f projection = new Matrix4f(), inverse = new Matrix4f();
    private static Vec3 camera;
    private static final AABB CUBE = new AABB(-.5,-.5,-.5,.5,.5,.5);

    static void clear() { camera = null; }
    static void frame(RenderLevelStageEvent event) {
        frame(event.getCamera().getPosition().subtract(Playback.origin),event.getProjectionMatrix(),event.getModelViewMatrix());
    }
    static void frame(Vec3 eye, Matrix4f lens, Matrix4f view) {
        camera = eye;
        projection.set(lens).mul(view);
        projection.invert(inverse);
    }

    public static Key cameraKey() {
        Key key = Playback.currentView();
        if (camera != null) {
            key.x = (float)camera.x; key.y = (float)camera.y; key.z = (float)camera.z;
        }
        return key;
    }

    private static AABB bounds(Track a, Scene scene, long tick) {
        if (StudioAssets.missingChoice(scene,a) != null) return CUBE;
        boolean skin = a.kind.equals("player") && a.appearance!=null && !a.appearance.isBlank()
            && ("glb".equals(a.appearanceKind) || "geo".equals(a.appearanceKind));
        var id = ResourceLocation.tryParse(skin ? a.appearance : a.id);
        if (id == null) return CUBE;
        AABB box = switch (skin ? a.appearanceKind : a.kind) {
            case "glb" -> GlbRenderer.bounds(id,a,scene,tick);
            case "geo" -> Geo.bounds(id,a,scene,tick);
            case "player" -> new AABB(-.48,0,-.25,.48,1.875,.25);
            case "entity" -> {
                var entity = Playback.actors.get(a);
                if (entity != null) yield entity.getBoundingBox().move(entity.position().scale(-1));
                var type = BuiltInRegistries.ENTITY_TYPE.get(id);
                double r = type.getWidth()*.5;
                yield new AABB(-r,0,-r,r,type.getHeight(),r);
            }
            case "item" -> new AABB(-.5,-.5,-.125,.5,.5,.125);
            case "block" -> {
                var level = Playback.mc().level;
                var pos = new BlockPos(a.sourceX,a.sourceY,a.sourceZ);
                var state = BuiltInRegistries.BLOCK.get(id).defaultBlockState();
                if ("mapped".equals(a.bindingKind) && level.dimension().location().toString().equals(a.sourceDimension)
                    && level.hasChunkAt(pos) && level.getBlockState(pos).is(state.getBlock())) state = level.getBlockState(pos);
                var shape = state.getShape(level,pos);
                yield shape.isEmpty() ? CUBE : shape.bounds().move(-.5,-.5,-.5);
            }
            default -> CUBE;
        };
        return box == null ? CUBE : box;
    }

    static Vec3 rotate(Quaternionf q, Vec3 v) { return new Vec3(q.transform(v.toVector3f())); }
    static Vec3 position(Key k) { return new Vec3(k.x,k.y,k.z); }
    static record Box(Vec3 pivot, Quaternionf rotation, AABB local) {
        Box(Key k, AABB shape) {
            this(position(k), k.rotation(), new AABB(shape.minX*k.sx(),shape.minY*k.sy(),shape.minZ*k.sz(),
                shape.maxX*k.sx(),shape.maxY*k.sy(),shape.maxZ*k.sz()));
        }
        Vec3 center() { return pivot.add(rotate(rotation,local.getCenter())); }
        Hit intersect(Track a, Vec3 from, Vec3 to) {
            var inv = new Quaternionf(rotation).conjugate();
            var hit = AABB.clip(List.of(local),rotate(inv,from.subtract(pivot)),rotate(inv,to.subtract(pivot)),BlockPos.ZERO);
            if (hit == null) return null;
            var normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
            return new Hit(a,pivot.add(rotate(rotation,hit.getLocation())),rotate(rotation,normal).normalize());
        }
        // 在命中面的法线方向取有向包围盒的支撑半径，保留枢轴与盒心之间的偏移。
        Vec3 place(Vec3 point, Vec3 normal, boolean snap) {
            Vec3 n = rotate(new Quaternionf(rotation).conjugate(),normal);
            double radius = .5*(Math.abs(n.x)*local.getXsize()+Math.abs(n.y)*local.getYsize()+Math.abs(n.z)*local.getZsize());
            Vec3 target = point.add(normal.scale(radius+.002)).subtract(rotate(rotation,local.getCenter()));
            if (!snap) return target;
            Vec3 delta = new Vec3(Math.round(target.x*4)*.25,Math.round(target.y*4)*.25,Math.round(target.z*4)*.25).subtract(target);
            return target.add(delta).subtract(normal.scale(delta.dot(normal)));
        }
    }
    public record Hit(Track track, Vec3 point, Vec3 normal) {}
    private static boolean visible(Track a, long tick) {
        return !a.visibilityPaused && !"real".equals(a.bindingKind) && !a.kind.equals("camera") && !a.kind.equals("bone")
            && !a.keys.isEmpty() && tick >= a.keys.getFirst().t
            && StudioAssets.missingChoice(Playback.scene,a)!=PlaybackDependencies.Choice.IGNORE;
    }
    private static Vec3 unproject(double u, double v, float z) {
        return camera.add(new Vec3(inverse.transformProject(new Vector3f((float)(2*u-1),(float)(1-2*v),z))));
    }
    public record Ray(Vec3 from, Vec3 direction) {}
    public static Ray ray(double u, double v) {
        if (camera == null) return null;
        // 正交视图每个像素的射线起点不同，透视视图则由同一机位发散。
        Vec3 from = unproject(u,v,-1);
        return new Ray(from,unproject(u,v,0).subtract(from).normalize());
    }
    public static Vector3f marker(Scene scene, Track a) {
        if (camera == null || Playback.scene != scene || !visible(a,Playback.time)) return null;
        var box = new Box(scene.worldKey(a,Playback.time),bounds(a,scene,Playback.time));
        var p = projection.transformProject(box.center().subtract(camera).toVector3f());
        return p.z >= -1 && p.z <= 1 ? p : null;
    }
    // 在按下时的深度上反投影两次，透视和镜头滚转都与视口一致。
    public static Vec3 dragVector(Vec3 anchor, double u, double v, double toU, double toV) {
        if (camera == null) return Vec3.ZERO;
        float z = projection.transformProject(anchor.subtract(camera).toVector3f()).z;
        return unproject(toU,toV,z).subtract(unproject(u,v,z));
    }
    public static Hit trace(Scene scene, double u, double v, Track exclude, Predicate<BlockPos> hidden) {
        return traceExcept(scene,u,v,exclude == null ? java.util.Set.of() : java.util.Set.of(exclude),hidden);
    }
    public static Hit traceExcept(Scene scene, double u, double v, java.util.Set<Track> excluded, Predicate<BlockPos> hidden) {
        if (camera == null || Playback.scene != scene) return null;
        var m = Playback.mc();
        Ray ray = ray(u,v);
        Vec3 from = ray.from;
        Vec3 to = from.add(ray.direction.scale(m.options.getEffectiveRenderDistance()*16.0));
        Vec3 origin = Playback.origin;
        var block = m.level.clip(new ClipContext(from.add(origin),to.add(origin),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,m.player){
            @Override public VoxelShape getBlockShape(BlockState state, BlockGetter level, BlockPos pos) {
                return hidden.test(pos) ? Shapes.empty() : super.getBlockShape(state,level,pos);
            }
        });
        Hit nearest = null;
        if (block.getType()!=HitResult.Type.MISS) {
            to = block.getLocation().subtract(origin);
            nearest = new Hit(null,to,Vec3.atLowerCornerOf(block.getDirection().getNormal()));
        }
        for (var entity : m.level.getEntities(m.player,new AABB(from.add(origin),to.add(origin)).inflate(1),
            e -> e!=Playback.eye && e!=Playback.anchor && !e.isInvisibleTo(m.player) && !e.isSpectator() && e.isPickable())) {
            var box = new Box(Vec3.ZERO,new Quaternionf(),entity.getBoundingBox().move(origin.scale(-1)));
            var hit = box.intersect(null,from,to);
            if (hit!=null) { nearest=hit; to=hit.point; }
        }
        long tick = Playback.time;
        for (Track a : scene.tracks) {
            if (excluded.contains(a) || !visible(a,tick)) continue;
            var k = scene.worldKey(a,tick);
            var shape = bounds(a,scene,tick);
            int count = a.kind.equals("player") && a.id.startsWith("snowgirl:trigger") ? Playback.previewCount : 1;
            for (int i=0;i<count;i++) {
                var offset = Playback.playerOffset(i);
                var hit = new Box(k,shape.move(offset)).intersect(a,from,to);
                if (hit!=null) { nearest=hit; to=hit.point; }
            }
        }
        return nearest;
    }
    public static Vec3 placement(Scene scene, Track a, Hit surface, boolean snap) {
        var k = scene.worldKey(a,Playback.time);
        return new Box(k,bounds(a,scene,Playback.time)).place(surface.point,surface.normal,snap);
    }
}
