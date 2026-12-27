package com.thedims.snowgirl;

import com.google.gson.*;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.*;
import java.io.IOException;
import java.math.*;
import java.util.*;

/** Local ticks include both endpoints [0,duration]. Edits return independent clips. */
@JsonAdapter(RecordedClip.Adapter.class)
public final class RecordedClip {
    private static final Gson JSON = new Gson();
    public String id = "";
    public long startTick, duration;
    public Origin origin = new Origin();
    public List<Actor> actors = new ArrayList<>();
    public List<TransformFrame> transforms = new ArrayList<>();
    public List<AudioEvent> audio = new ArrayList<>();
    public List<SubtitleEvent> subtitles = new ArrayList<>();
    public List<ParticleEvent> particles = new ArrayList<>();
    public List<DiscreteEvent> events = new ArrayList<>();
    public transient JsonObject unknown = new JsonObject();

    public static class Data {
        public transient JsonObject unknown = new JsonObject();
    }
    public static final class Origin extends Data {
        public double x, y, z, heading;
        public Origin() {}
        public Origin(double x, double y, double z, double heading) {
            this.x=x; this.y=y; this.z=z; this.heading=heading;
        }
        /** Heading is in degrees, positive from +Z toward -X. */
        public TransformFrame toWorld(TransformFrame local) { return convert(local,this,new Origin()); }
        public TransformFrame toLocal(TransformFrame world) { return convert(world,new Origin(),this); }
    }
    public static final class Actor extends Data {
        public String id = "", binding = "";
        public Actor() {}
        public Actor(String id, String binding) { this.id=id; this.binding=binding; }
    }
    public static class Timed extends Data {
        public long tick;
        public String actor = "";
    }
    public static final class TransformFrame extends Timed {
        public double x, y, z, heading, pitch, roll, scale=1;
        public TransformFrame() {}
        public TransformFrame(long tick, String actor, double x, double y, double z,
                              double heading, double pitch, double roll, double scale) {
            this.tick=tick; this.actor=actor; this.x=x; this.y=y; this.z=z;
            this.heading=heading; this.pitch=pitch; this.roll=roll; this.scale=scale;
        }
        private TransformFrame at(long t) {
            var f=new TransformFrame(t,actor,x,y,z,heading,pitch,roll,scale);
            f.unknown=unknown.deepCopy();
            return f;
        }
    }
    public static class Event extends Timed {
        public long duration;
        public String value="";
    }
    public static final class AudioEvent extends Event { public double volume=1, pitch=1; }
    public static final class SubtitleEvent extends Event { public String style=""; }
    public static final class ParticleEvent extends Event { public String particle=""; public int count=1; public double x,y,z; }
    public static final class DiscreteEvent extends Event { public String type=""; }

    // Keep extensions at their original JSON level, even with an unconfigured new Gson().
    public static final class Adapter implements TypeAdapterFactory {
        @Override public <T> TypeAdapter<T> create(Gson gson, TypeToken<T> type) {
            TypeAdapter<T> fields=gson.getDelegateAdapter(this,type);
            TypeAdapter<JsonElement> tree=gson.getAdapter(JsonElement.class);
            return new TypeAdapter<T>() {
                @Override public T read(JsonReader in) throws IOException {
                    JsonObject root=tree.read(in).getAsJsonObject();
                    T value=fields.fromJsonTree(root);
                    RecordedClip clip=(RecordedClip)value;
                    clip.validate();
                    extensions(clip,root,true);
                    return value;
                }
                @Override public void write(JsonWriter out,T value) throws IOException {
                    RecordedClip clip=(RecordedClip)value;
                    clip.validate();
                    JsonObject root=fields.toJsonTree(value).getAsJsonObject();
                    extensions(clip,root,false);
                    boolean nulls=out.getSerializeNulls();
                    try { out.setSerializeNulls(true); tree.write(out,root); }
                    finally { out.setSerializeNulls(nulls); }
                }
            };
        }
        private static void extensions(RecordedClip c,JsonObject root,boolean read) {
            merge(c,c.unknown,root,read);
            if(root.has("origin")) merge(c.origin,c.origin.unknown,root.getAsJsonObject("origin"),read);
            var lists=Map.of("actors",c.actors,"transforms",c.transforms,"audio",c.audio,
                    "subtitles",c.subtitles,"particles",c.particles,"events",c.events);
            lists.forEach((key,list)->{
                if(!root.has(key)) return;
                JsonArray array=root.getAsJsonArray(key);
                int i=0;
                for(Data item:list) merge(item,item.unknown,array.get(i++).getAsJsonObject(),read);
            });
        }
        private static void merge(Object value,JsonObject extra,JsonObject json,boolean read) {
            if(!read) {
                extra.entrySet().forEach(e->{ if(!json.has(e.getKey())) json.add(e.getKey(),e.getValue()); });
                return;
            }
            for(var e:json.entrySet()) {
                try {
                    var field=value.getClass().getField(e.getKey());
                    if(!java.lang.reflect.Modifier.isTransient(field.getModifiers())) {
                        if(field.getType()==long.class) {
                            // Gson may otherwise coerce an out-of-range number via double.
                            require(e.getValue().getAsJsonPrimitive().isNumber(),"expected integer tick");
                            e.getValue().getAsBigDecimal().longValueExact();
                        }
                        continue;
                    }
                } catch(NoSuchFieldException ignored) { /* future field */ }
                extra.add(e.getKey(),e.getValue().deepCopy());
            }
        }
    }
    public static RecordedClip fromJson(String text) { return Objects.requireNonNull(JSON.fromJson(text,RecordedClip.class)); }
    public String toJson() { return JSON.toJson(this); }
    public RecordedClip copy() { return fromJson(toJson()); }

    private static void require(boolean ok,String message) {
        if(!ok) throw new IllegalArgumentException(message);
    }
    private static void finite(double... values) {
        for(double v:values) require(Double.isFinite(v),"non-finite transform or event parameter");
    }
    private static void checkFrame(TransformFrame f) {
        finite(f.x,f.y,f.z,f.heading,f.pitch,f.roll,f.scale);
        require(f.tick>=0 && f.scale>0,"invalid frame tick or scale");
    }
    private List<List<? extends Event>> eventLists() { return List.of(audio,subtitles,particles,events); }
    public void validate() {
        require(startTick>=0 && duration>0,"invalid start or duration");
        Math.addExact(startTick,duration);
        finite(origin.x,origin.y,origin.z,origin.heading);
        Set<String> ids=new HashSet<>();
        for(Actor a:actors) require(a.id!=null && !a.id.isBlank() && ids.add(a.id)
                && a.binding!=null && !a.binding.isBlank(),"empty or duplicate actor/binding");
        long prev=-1;
        Set<String> seen=new HashSet<>();
        for(var f:transforms) {
            checkFrame(f);
            if(f.tick!=prev) seen.clear();
            require(f.tick>=prev && f.tick<=duration && ids.contains(f.actor) && seen.add(f.actor),
                    "unordered, duplicate, out-of-range or unbound frame");
            prev=f.tick;
        }
        for(var list:eventLists()) {
            prev=-1;
            for(Event e:list) {
                require(e.tick>=0 && e.tick>=prev && e.tick<=duration && e.duration>=0
                        && e.duration<=duration-e.tick,"invalid event interval or order");
                require(e.actor!=null && (e.actor.isEmpty() || ids.contains(e.actor)),"unbound event");
                if(e instanceof AudioEvent a) finite(a.volume,a.pitch);
                if(e instanceof ParticleEvent p) { finite(p.x,p.y,p.z); require(p.count>=0,"negative particle count"); }
                prev=e.tick;
            }
        }
    }

    private static double angle(double a) { return Math.IEEEremainder(a,360); }
    private static TransformFrame convert(TransformFrame f,Origin from,Origin to) {
        checkFrame(f);
        double r=Math.toRadians(angle(from.heading)-angle(to.heading));
        double c=Math.cos(r),s=Math.sin(r),h=Math.toRadians(-angle(to.heading));
        double dx=from.x-to.x,dz=from.z-to.z;
        var out=f.at(f.tick);
        out.x=f.x*c-f.z*s+dx*Math.cos(h)-dz*Math.sin(h);
        out.z=f.x*s+f.z*c+dx*Math.sin(h)+dz*Math.cos(h);
        out.y=f.y+(from.y-to.y);
        out.heading=angle(angle(f.heading)+angle(from.heading)-angle(to.heading));
        checkFrame(out);
        return out;
    }
    /** Change the reference frame without moving the performance in world space. */
    public RecordedClip rebase(double x,double y,double z,double heading) {
        finite(x,y,z,heading);
        var out=copy();
        var target=new Origin(x,y,z,heading);
        target.unknown=out.origin.unknown;
        out.transforms.replaceAll(f->convert(f,out.origin,target));
        for(var p:out.particles) {
            var v=convert(new TransformFrame(p.tick,p.actor,p.x,p.y,p.z,0,0,0,1),out.origin,target);
            p.x=v.x; p.y=v.y; p.z=v.z;
        }
        out.origin=target;
        return out;
    }
    private static double mix(double a,double b,double u) { return a*(1-u)+b*u; }
    private static double turn(double a,double b,double u) { return angle(angle(a)+angle(angle(b)-angle(a))*u); }
    private static TransformFrame between(TransformFrame a,TransformFrame b,long t) {
        double u=(double)(t-a.tick)/(b.tick-a.tick);
        var f=new TransformFrame(t,a.actor,mix(a.x,b.x,u),mix(a.y,b.y,u),mix(a.z,b.z,u),
                turn(a.heading,b.heading,u),mix(a.pitch,b.pitch,u),turn(a.roll,b.roll,u),mix(a.scale,b.scale,u));
        checkFrame(f);
        return f;
    }
    /** Hold the first/last pose outside the actor's sampled span. */
    public TransformFrame sample(String actor,long tick) {
        validate();
        require(tick>=0 && tick<=duration,"sample outside clip");
        TransformFrame prev=null;
        for(var f:transforms) if(f.actor.equals(actor)) {
            if(f.tick>=tick) return prev==null || f.tick==tick ? f.at(tick) : between(prev,f,tick);
            prev=f;
        }
        require(prev!=null,"actor has no frames");
        return prev.at(tick);
    }
    public static final Set<String> STATES=Set.of("crouch","sprint","use","offhand","leftHanded","walking","airborne");
    public static boolean action(String type) {
        return type!=null && (STATES.contains(type)||type.equals("swing")||type.equals("swingReset")||type.equals("jump"));
    }
    public static String trackName(Actor actor) {
        var name=actor.unknown.get("track");
        return name!=null && name.isJsonPrimitive() ? name.getAsString() : "";
    }
    private static DiscreteEvent state(String actor,long tick,String type,boolean enabled) {
        var e=new DiscreteEvent();e.actor=actor;e.tick=tick;e.type=type;e.value=Boolean.toString(enabled);return e;
    }
    private Set<String> states(String actor,long tick) {
        Set<String> result=new TreeSet<>();
        for(var e:events) {
            if(e.tick>tick) break;
            if(actor.equals(e.actor)&&e.type!=null&&STATES.contains(e.type)) {
                if(Boolean.parseBoolean(e.value)) result.add(e.type); else result.remove(e.type);
            }
        }
        return result;
    }
    public enum Part { ALL, POSITION, ROTATION, ACTIONS }
    /** Replace an inclusive interval with one dense take. Keep unrelated events and channels. */
    public RecordedClip retake(String actor,long start,RecordedClip take,Part part) {
        validate();take.validate();Objects.requireNonNull(part);
        long end=Math.addExact(start,take.duration);
        require(start>=0&&end<=duration&&take.actors.size()==1&&take.transforms.size()-1L==take.duration,
                "重录区间或采样帧数不匹配");
        var out=copy();
        var patch=take.rebase(origin.x,origin.y,origin.z,origin.heading);
        var frames=transforms.stream().filter(f->actor.equals(f.actor)).toList();
        require(!frames.isEmpty(),"目标角色没有动作帧");
        if(part!=Part.ACTIONS) {
            out.transforms.removeIf(f->actor.equals(f.actor)&&f.tick>=start&&f.tick<=end);
            for(long edge:new long[]{start-1,end==duration?-1:end+1})
                if(edge>=0&&frames.stream().noneMatch(f->f.tick==edge))out.transforms.add(sample(actor,edge));
            int i=0;
            for(var f:patch.transforms) {
                long t=start+f.tick;
                while(i+1<frames.size()&&frames.get(i+1).tick<=t)i++;
                var a=frames.get(i);
                var k=a.tick>=t||i+1==frames.size()?a.at(t):between(a,frames.get(i+1),t);
                if(part!=Part.ROTATION){k.x=f.x;k.y=f.y;k.z=f.z;}
                if(part!=Part.POSITION){k.heading=f.heading;k.pitch=f.pitch;}
                out.transforms.add(k);
            }
            out.transforms.sort(Comparator.comparingLong(f->f.tick));
        }
        if(part==Part.ALL||part==Part.ACTIONS) {
            out.events.removeIf(e->actor.equals(e.actor)&&action(e.type)&&e.tick>=start&&e.tick<=end);
            out.events.add(state(actor,start,"swingReset",true));
            for(String type:states(actor,start-1))out.events.add(state(actor,start,type,false));
            for(var e:patch.events)if(action(e.type)&&!e.actor.isEmpty()) {
                e.actor=actor;e.tick+=start;out.events.add(e);
            }
            if(end<duration) {
                // Restore the preceding state BEFORE any original events at end+1.
                var original=states(actor,end);
                var current=take.states(take.actors.getFirst().id,take.duration);
                var bridge=resumeSwing(actor,end+1,end+1);
                for(String type:new TreeSet<>(STATES))if(original.contains(type)!=current.contains(type)) {
                    var restored=state(actor,end+1,type,original.contains(type));
                    for(int i=events.size()-1;i>=0;i--) {
                        var e=events.get(i);
                        if(e.tick<=end&&actor.equals(e.actor)&&type.equals(e.type)) {
                            restored.unknown=e.unknown.deepCopy();break;
                        }
                    }
                    bridge.add(restored);
                }
                if(!original.contains("airborne"))resumeJump(bridge,actor,end+1);
                out.events.addAll(0,bridge);
            }
            out.events.sort(Comparator.comparingLong(e->e.tick));
        }
        out.validate();return out;
    }
    public RecordedClip restoreActor(String actor,RecordedClip backup) {
        var original=backup.copy();
        require(original.duration==duration&&original.startTick==startTick&&original.actors.size()==1
                &&actor.equals(original.actors.getFirst().id)&&!original.transforms.isEmpty()
                &&actors.stream().anyMatch(a->actor.equals(a.id)&&a.binding.equals(original.actors.getFirst().binding))
                &&original.events.stream().allMatch(e->actor.equals(e.actor)&&action(e.type)),"原片备份不匹配");
        var out=copy();
        out.transforms.removeIf(f->actor.equals(f.actor));out.transforms.addAll(original.transforms);
        out.transforms.sort(Comparator.comparingLong(f->f.tick));
        out.events.removeIf(e->actor.equals(e.actor)&&action(e.type));out.events.addAll(original.events);
        out.events.sort(Comparator.comparingLong(e->e.tick));
        out.validate();return out;
    }
    public RecordedClip crop(long start,long end) {
        require(start>=0 && start<end && end<=duration,"invalid crop");
        var out=copy();
        out.startTick=Math.addExact(startTick,start);
        out.duration=end-start;
        Set<String> tracks=new LinkedHashSet<>();
        for(var f:transforms) tracks.add(f.actor);
        out.transforms.removeIf(f->f.tick<=start || f.tick>=end);
        for(String actor:tracks) {
            out.transforms.add(sample(actor,start));
            out.transforms.add(sample(actor,end));
        }
        out.transforms.sort(Comparator.comparingLong(f->f.tick));
        for(var f:out.transforms) f.tick-=start;
        for(var list:out.eventLists()) {
            list.removeIf(e->e.duration==0 ? e.tick<start || e.tick>end : e.tick>=end || e.tick+e.duration<=start);
            for(var e:list) {
                long left=Math.max(start,e.tick);
                e.duration=Math.min(end,e.tick+e.duration)-left;
                e.tick=left-start;
            }
        }
        if(start>0)for(var actor:actors) {
            for(String type:states(actor.id,start-1))out.events.addFirst(state(actor.id,0,type,true));
            var swing=resumeSwing(actor.id,start,0);
            if(swing.size()>1&&swingAge(swing.getLast())>0)out.events.addFirst(swing.getLast());
        }
        out.validate();
        return out;
    }
    // Playback renders a standalone jump as five ticks of airborne pose.
    private void resumeJump(List<DiscreteEvent> bridge,String actor,long tick) {
        long stop=-1;
        for(int i=events.size()-1;i>=0;i--) {
            var e=events.get(i);
            if(!actor.equals(e.actor))continue;
            if(e.tick>=tick) {
                if("airborne".equals(e.type)||"swingReset".equals(e.type)||"jump".equals(e.type))stop=e.tick;
                continue;
            }
            if(tick-e.tick>=5||"swingReset".equals(e.type)||"airborne".equals(e.type)&&!Boolean.parseBoolean(e.value))return;
            if("jump".equals(e.type)) {
                if(stop==tick)return;
                bridge.add(state(actor,tick,"airborne",true));
                if(duration-e.tick>=5&&(stop<0||stop>e.tick+5))stop=e.tick+5;
                if(stop>=0)bridge.add(state(actor,stop,"airborne",false));
                return;
            }
        }
    }
    private List<DiscreteEvent> resumeSwing(String actor,long sourceTick,long destTick) {
        var list=new ArrayList<DiscreteEvent>();
        list.add(state(actor,destTick,"swingReset",true));
        for(int i=events.size()-1;i>=0;i--) {
            var e=events.get(i);
            if(e.tick>=sourceTick||!actor.equals(e.actor))continue;
            if(sourceTick-e.tick>=6||"swingReset".equals(e.type))break;
            if("swing".equals(e.type)) {
                long age=sourceTick-e.tick+ swingAge(e);
                if(age<6) {
                    var swing=state(actor,destTick,"swing",true);swing.value=e.value;
                    swing.unknown=e.unknown.deepCopy();
                    swing.unknown.addProperty("swingAge",age);list.add(swing);
                }
                break;
            }
        }
        return list;
    }
    static int swingAge(DiscreteEvent e) {
        var age=e.unknown.get("swingAge");
        return age!=null&&age.isJsonPrimitive()&&age.getAsJsonPrimitive().isNumber()?Math.clamp(age.getAsInt(),0,5):0;
    }
    public RecordedClip move(long delta) {
        var out=copy();
        out.startTick=Math.addExact(startTick,delta);
        out.validate();
        return out;
    }
    private static long scaled(long tick,BigDecimal factor) {
        return BigDecimal.valueOf(tick).multiply(factor).setScale(0,RoundingMode.HALF_UP).longValueExact();
    }
    public RecordedClip scale(double factor) {
        require(Double.isFinite(factor) && factor>=0.25 && factor<=4,"factor outside [0.25,4]");
        BigDecimal k=BigDecimal.valueOf(factor);
        var out=copy();
        out.duration=scaled(duration,k);
        for(var f:out.transforms) f.tick=scaled(f.tick,k);
        for(var list:out.eventLists()) for(var e:list) {
            long end=scaled(e.tick+e.duration,k);
            e.tick=scaled(e.tick,k);
            e.duration=end-e.tick;
        }
        out.validate(); // Reject collapsed clips and same-actor frame collisions.
        return out;
    }
    public RecordedClip simplifyTransforms(double epsilon) {
        require(Double.isFinite(epsilon) && epsilon>=0,"invalid tolerance");
        var out=copy();
        Map<String,List<TransformFrame>> tracks=new HashMap<>();
        for(var f:out.transforms) {
            var stack=tracks.computeIfAbsent(f.actor,k->new ArrayList<>());
            while(stack.size()>=2) {
                var b=stack.getLast();
                if(b.unknown.size()!=0 || !near(b,between(stack.get(stack.size()-2),f,b.tick),epsilon)) break;
                stack.removeLast();
            }
            stack.add(f);
        }
        Set<TransformFrame> keep=new HashSet<>();
        tracks.values().forEach(keep::addAll);
        out.transforms.removeIf(f->!keep.contains(f));
        return out;
    }
    private static boolean near(TransformFrame a,TransformFrame b,double e) {
        return Math.abs(a.x-b.x)<=e && Math.abs(a.y-b.y)<=e && Math.abs(a.z-b.z)<=e
                && Math.abs(angle(angle(a.heading)-angle(b.heading)))<=e && Math.abs(a.pitch-b.pitch)<=e
                && Math.abs(angle(angle(a.roll)-angle(b.roll)))<=e && Math.abs(a.scale-b.scale)<=e;
    }

    private static void test(boolean ok) { if(!ok) throw new AssertionError(); }
    private static void rejects(Runnable action) {
        try { action.run(); } catch(IllegalArgumentException | ArithmeticException expected) { return; }
        throw new AssertionError("invalid operation accepted");
    }
    public static void main(String[] args) {
        Gson gson=new Gson();
        var c=gson.fromJson("""
            {"duration":100,"future":{"a":null},"actors":[{"id":"a","binding":"player","skin":7}],
             "transforms":[{"tick":0,"actor":"a"},{"tick":50,"actor":"a","x":5},{"tick":100,"actor":"a","x":10}],
             "audio":[{"tick":2,"duration":25}],"subtitles":[{"tick":40,"duration":60}],
             "particles":[{"tick":50,"z":1}],"events":[{"tick":50,"futureCue":true},{"tick":50}]}
            """,RecordedClip.class);
        var d=c.simplifyTransforms(0).crop(10,80).scale(.5).move(2);
        test(d.startTick==12 && d.duration==35 && d.transforms.size()==2 && d.sample("a",0).x==1);
        test(d.audio.getFirst().duration==9 && d.subtitles.getFirst().duration==20 && d.events.size()==2);
        var json=JsonParser.parseString(gson.toJson(d)).getAsJsonObject();
        test(json.getAsJsonObject("future").has("a") && json.getAsJsonArray("actors").get(0).getAsJsonObject().has("skin")
                && json.getAsJsonArray("events").get(0).getAsJsonObject().has("futureCue"));
        var raw=c.copy();raw.events.addFirst(state("a",2,"crouch",true));
        var take=new RecordedClip();take.duration=2;take.actors.add(new Actor("b","player"));
        for(int t=0;t<=2;t++)take.transforms.add(new TransformFrame(t,"b",20+t,0,0,90,0,0,1));
        take.events.add(state("b",0,"use",true));
        var cut=raw.retake("a",49,take,Part.ALL);
        test(cut.sample("a",50).x==21&&raw.sample("a",50).x==5);
        test(near(cut.sample("a",48),raw.sample("a",48),0)&&near(cut.sample("a",52),raw.sample("a",52),0));
        test(cut.states("a",50).equals(Set.of("use"))&&cut.states("a",52).equals(Set.of("crouch")));
        test(cut.crop(50,60).states("a",0).equals(Set.of("use")));
        test(raw.retake("a",49,take,Part.POSITION).sample("a",50).heading==0);
        test(raw.retake("a",49,take,Part.ROTATION).sample("a",50).x==5);
        test(raw.retake("a",49,take,Part.ACTIONS).transforms.size()==3);
        rejects(()->raw.retake("a",99,take,Part.ALL));
        var multi=raw.copy();
        multi.actors.add(new Actor("b","player"));
        multi.transforms.get(1).unknown.addProperty("futurePose",7);
        multi.transforms.addFirst(new TransformFrame(0,"b",8,9,10,170,13,4,2));
        var swing=state("a",50,"swing",true);swing.value="OFF_HAND";swing.unknown.addProperty("futureSwing",4);
        multi.events.add(swing);multi.events.add(state("b",50,"sprint",true));
        multi.events.add(state("a",51,"walking",true));
        multi.events.add(state("a",52,"use",true));multi.events.add(state("a",52,"jump",true));
        multi.events.add(state("a",53,"walking",false));
        var original=multi.copy();original.actors.removeLast();original.transforms.removeFirst();
        original.events.removeIf(e->!"a".equals(e.actor)||!action(e.type));
        var before=multi.toJson();var takeBefore=take.toJson();
        for(var part:Part.values()) {
            var patched=multi.retake("a",49,take,part).copy();
            for(int t=0;t<=100;t++) {
                test(near(patched.sample("b",t),multi.sample("b",t),0)&&patched.states("b",t).equals(multi.states("b",t)));
                boolean inside=t>=49&&t<=51;
                if(!inside||part==Part.ACTIONS)test(near(patched.sample("a",t),multi.sample("a",t),1e-10));
                if(!inside||part==Part.POSITION||part==Part.ROTATION)test(patched.states("a",t).equals(multi.states("a",t)));
                else test(patched.states("a",t).equals(Set.of("use")));
            }
            test(patched.sample("a",50).unknown.get("futurePose").getAsInt()==7);
            test(patched.events.stream().anyMatch(e->e.unknown.has("futureCue")));
            if(part==Part.ALL||part==Part.ACTIONS) {
                var resumed=patched.events.stream().filter(e->e.tick==52&&"swing".equals(e.type)).findFirst().orElseThrow();
                test(swingAge(resumed)==2&&resumed.unknown.has("futureSwing")&&resumed.value.equals("OFF_HAND"));
                test("jump".equals(patched.events.stream().filter(e->e.tick==52).toList().getLast().type));
            }
            var restored=patched.restoreActor("a",original);
            test(restored.transforms.size()==multi.transforms.size()&&restored.events.size()==multi.events.size());
            test(restored.sample("a",50).unknown.has("futurePose")&&restored.states("b",50).contains("sprint"));
            test(restored.events.stream().anyMatch(e->e.tick==50&&e.unknown.has("futureSwing")));
        }
        test(before.equals(multi.toJson())&&takeBefore.equals(take.toJson()));
        rejects(()->multi.restoreActor("a",multi));rejects(()->multi.restoreActor("b",original));
        rejects(()->multi.restoreActor("a",original.move(1)));
        var jumping=raw.copy();jumping.events.add(state("a",51,"jump",true));
        var jumped=jumping.retake("a",49,take,Part.ACTIONS);
        test(jumped.states("a",55).contains("airborne")&&!jumped.states("a",56).contains("airborne"));
        test(raw.retake("a",0,take,Part.ALL).states("a",3).equals(Set.of("crouch")));
        test(raw.retake("a",98,take,Part.ALL).states("a",100).equals(Set.of("use")));
        c.origin=new Origin(10,2,3,90);
        var world=c.origin.toWorld(c.sample("a",50));
        test(Math.abs(world.z-8)<1e-9 && near(world,c.rebase(0,0,0,0).sample("a",50),1e-9));
        test(near(c.origin.toLocal(world),c.sample("a",50),1e-9));
        test(c.scale(.25).duration==25 && c.scale(4).duration==400);
        for(double k:new double[]{0,-1,.249,4.01,Double.NaN,Double.POSITIVE_INFINITY}) rejects(()->c.scale(k));
        rejects(()->c.move(-1)); rejects(()->c.move(Long.MAX_VALUE)); rejects(()->c.crop(2,2));
        c.duration=Long.MAX_VALUE;
        c.transforms.getFirst().tick=Long.MAX_VALUE-4;
        c.transforms.get(1).tick=Long.MAX_VALUE-2;
        c.transforms.getLast().tick=Long.MAX_VALUE;
        test(c.scale(1).sample("a",Long.MAX_VALUE-1).x==7.5);
        rejects(()->c.scale(2));
        c.transforms.get(1).tick=1; rejects(c::validate);
        c.transforms.get(1).tick=Long.MAX_VALUE-2;
        c.transforms.getFirst().x=Double.NaN; rejects(c::validate);
        c.transforms.getFirst().x=0;
        c.events.getLast().tick=Long.MAX_VALUE; c.events.getLast().duration=1; rejects(c::validate);
        c.events.getLast().duration=0; c.events.getFirst().tick=-1; rejects(c::validate);
        System.out.println("RecordedClip self-test OK");
    }
}
