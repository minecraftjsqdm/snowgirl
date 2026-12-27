package com.thedims.snowgirl;

import com.google.gson.*;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Pattern;

/** Baked data only. A bake level describes captured channels, not portability. */
@JsonAdapter(BakedPerformance.Codec.class)
public final class BakedPerformance {
 private static final Gson JSON=new Gson();
 private static final Pattern SHA256=Pattern.compile("[0-9a-fA-F]{64}");
 public enum BakeLevel { motion, visual, full }
 public int formatVersion=1;
 public String id="";
 public BakeLevel bakeLevel=BakeLevel.motion;
 public List<TargetResource> resources=new ArrayList<>();
 public List<String> captureSourceIds=new ArrayList<>();
 public Sampling sampling=new Sampling();
 public List<PropTransform> props=new ArrayList<>();
 public List<ActorTransform> actors=new ArrayList<>();
 public List<MaterialTexture> materials=new ArrayList<>();
 public List<Capture> captures=new ArrayList<>();
 @JsonAdapter(Codec.class)
 public static final class Capture extends Entry {
  public String track="",source="",renderer="",failure="";
  public long firstTick,frames,vertices;
  public List<String> materialIds=new ArrayList<>();
 }
 public List<AudioCue> audioCues=new ArrayList<>();
 /** Only live requirements belong here. Historical dependencies are per resource. */
 public List<Dependency> dependencies=new ArrayList<>();
 private transient JsonObject extensions=new JsonObject();

 public abstract static class Entry {
  private transient JsonObject extensions=new JsonObject();
 }
 @JsonAdapter(Codec.class)
 public static final class Sampling extends Entry {
  public long tickStart,tickEnd;
  public int ticksPerSample=1, ticksPerSecond=20, framesPerSecond=60;
 }
 @JsonAdapter(Codec.class)
 public static final class TargetResource extends Entry {
  public String id="",target="",contentHash="";
  public boolean optional,detached;
  /** Local caches never imply permission to redistribute geometry. */
  public boolean localOnly;
  /** Original mod/API id -> captured version. Detachment never erases provenance. */
  public Map<String,String> originalDependencies=new TreeMap<>();
  public List<String> captureSourceIds=new ArrayList<>();
  public boolean matches(byte[] content){return sha256(content).equalsIgnoreCase(contentHash);}
 }
 @JsonAdapter(Codec.class)
 public static final class Dependency extends Entry {
  public String kind="mod",id="",version="";
  /** True only when the live requirement was satisfied inside the package. */
  public boolean resolved;
 }
 public abstract static class Timed extends Entry {
  public long tick,frame;
 }
 public abstract static class Transform extends Timed {
  public String resourceId="",materialId="";
  public double x,y,z,yaw,pitch,roll,scale=1,scaleX=1,scaleY=1,scaleZ=1;
 }
 @JsonAdapter(Codec.class)
 public static final class PropTransform extends Transform { public String propId=""; }
 @JsonAdapter(Codec.class)
 public static final class ActorTransform extends Transform { public String actorId=""; }
 @JsonAdapter(Codec.class)
 public static final class MaterialTexture extends Entry {
  public String materialId="",textureId="",uvSet="";
  public JsonObject metadata=new JsonObject();
 }
 @JsonAdapter(Codec.class)
 public static final class AudioCue extends Timed {
  public String id="",resourceId="";
  public long durationTicks;
  public double volume=1,pitch=1;
 }

 public static String sha256(byte[] content){
  try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));}
  catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
 }
 public record ResourceStatus(String id,String target,Map<String,String> originalDependencies,
                              boolean optional,boolean detached,boolean validHash) {}
 public record DependencyReport(boolean independent,List<ResourceStatus> resources,
                                List<String> unresolvedLiveDependencies,List<String> blockers) {}

 /** Manifest-only verification checks hash syntax. Supply target -> bytes to verify payloads too. */
 public DependencyReport dependencyReport(){return report(null);}
 public DependencyReport dependencyReport(Map<String,byte[]> payloads){return report(Objects.requireNonNull(payloads));}
 public boolean independent(){return dependencyReport().independent();}
 private DependencyReport report(Map<String,byte[]> payloads){
  List<ResourceStatus> status=new ArrayList<>();
  List<String> live=new ArrayList<>(), blockers=new ArrayList<>();
  if(formatVersion!=1||bakeLevel==null) blockers.add("unsupported manifest");
  if(resources==null||resources.isEmpty()) blockers.add("missing resources");
  if(captures==null) blockers.add("missing capture list");
  else for(Capture c:captures){
   if(c==null||c.failure==null) blockers.add("invalid capture");
   else if(!c.failure.isEmpty()) blockers.add(c.track+": "+c.failure);
   else if(c.frames<=0||c.vertices<=0||c.materialIds==null||c.materialIds.isEmpty()) blockers.add(c.track+": empty capture");
  }
  Set<String> ids=new HashSet<>();
  if(resources!=null) for(TargetResource r:resources){
   if(r==null||r.id==null||r.id.isBlank()||!ids.add(r.id)){
    blockers.add("missing or duplicate resource id"); continue;
   }
   boolean valid=r.contentHash!=null&&SHA256.matcher(r.contentHash).matches();
   if(valid&&payloads!=null){
    byte[] data=r.target==null?null:payloads.get(r.target);
    valid=data!=null&&r.matches(data);
   }
   Map<String,String> origins=r.originalDependencies==null?Map.of():Collections.unmodifiableMap(new TreeMap<>(r.originalDependencies));
   status.add(new ResourceStatus(r.id,r.target,origins,r.optional,r.detached,valid));
   if(r.localOnly) blockers.add(r.id+": local only; redistribution not authorized");
   if(!r.optional){
    if(!r.detached) blockers.add(r.id+": not detached");
    if(!valid) blockers.add(r.id+": invalid SHA-256");
   }
  }
  if(dependencies==null) blockers.add("missing dependency list");
  else for(Dependency d:dependencies){
   if(d==null||d.id==null||d.id.isBlank()) blockers.add("invalid live dependency");
   else if(!d.resolved) live.add(d.kind+":"+d.id+"@"+d.version);
  }
  return new DependencyReport(blockers.isEmpty()&&live.isEmpty(),List.copyOf(status),List.copyOf(live),List.copyOf(blockers));
 }

 public static BakedPerformance fromJson(String text){
  BakedPerformance result=JSON.fromJson(text,BakedPerformance.class);
  if(result==null) throw new JsonParseException("Expected manifest object");
  return result;
 }
 public String toJson(){return JSON.toJson(this);}

 /** Default Gson handles typed fields. Keep unrecognized members on their owning object. */
 public static final class Codec implements TypeAdapterFactory {
  private static JsonObject extensions(Object value){
   return value instanceof BakedPerformance p?p.extensions:((Entry)value).extensions;
  }
  @Override public <T> TypeAdapter<T> create(Gson gson,TypeToken<T> type){
   TypeAdapter<T> delegate=gson.getDelegateAdapter(this,type);
   TypeAdapter<JsonElement> tree=gson.getAdapter(JsonElement.class);
   Map<String,Class<?>> fields=new HashMap<>();
   for(var field:type.getRawType().getFields()) fields.put(field.getName(),field.getType());
   return new TypeAdapter<T>(){
    @Override public T read(JsonReader in) throws IOException {
     JsonObject object=tree.read(in).getAsJsonObject();
     for(var e:object.entrySet()){
      Class<?> field=fields.get(e.getKey());
      if(field==boolean.class&&(!e.getValue().isJsonPrimitive()||!e.getValue().getAsJsonPrimitive().isBoolean()))
       throw new JsonParseException("Expected boolean: "+e.getKey());
     }
     T value=delegate.fromJsonTree(object);
     JsonObject extra=extensions(value);
     for(var e:object.entrySet()) if(!fields.containsKey(e.getKey())) extra.add(e.getKey(),e.getValue());
     return value;
    }
    @Override public void write(JsonWriter out,T value) throws IOException {
     JsonObject object=delegate.toJsonTree(value).getAsJsonObject();
     for(var e:extensions(value).entrySet()) object.add(e.getKey(),e.getValue());
     if(value instanceof BakedPerformance p) object.addProperty("independent",p.independent());
     boolean previous=out.getSerializeNulls();
     out.setSerializeNulls(true);
     try{tree.write(out,value instanceof BakedPerformance?canonical(object):object);}
     finally{out.setSerializeNulls(previous);}
    }
   };
  }
 }
 private static JsonElement canonical(JsonElement value){
  if(value.isJsonArray()){
   JsonArray array=new JsonArray();
   for(JsonElement item:value.getAsJsonArray()) array.add(canonical(item));
   return array;
  }
  if(!value.isJsonObject()) return value;
  JsonObject sorted=new JsonObject();
  value.getAsJsonObject().entrySet().stream().sorted(Map.Entry.comparingByKey())
    .forEach(e->sorted.add(e.getKey(),canonical(e.getValue())));
  return sorted;
 }

 private static void require(boolean condition,String message){
  if(!condition) throw new AssertionError(message);
 }
 public static void main(String[] args){
  Gson gson=new Gson();
  byte[] bytes={97,98,99};
  String hash="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
  require(hash.equals(sha256(bytes)),"SHA-256 test vector");
  String input="""
   {"bakeLevel":"full","independent":true,"future":{"z":null,"a":[1,"<tag>"]},
    "resources":[{"id":"body","target":"body.glb","contentHash":"%s","detached":true,
      "originalDependencies":{"source":"1.0","api":"2"},"extra":null},
      {"id":"fallback","optional":true,"extra":42}],
    "captureSourceIds":["take:1"],"sampling":{"tickEnd":20,"framesPerSecond":30,"ext":1},
    "props":[{"propId":"hat","tick":5,"frame":8,"yaw":15,"ext":2}],
    "actors":[{"actorId":"hero","resourceId":"body","x":1.5,"ext":3}],
    "materials":[{"materialId":"skin","textureId":"atlas","metadata":{"srgb":true},"ext":4}],
    "audioCues":[{"id":"step","tick":5,"volume":0.5,"ext":5}],
    "dependencies":[{"kind":"api","id":"anim","version":"3","resolved":true,"ext":6}]}
   """.formatted(hash);
  BakedPerformance p=gson.fromJson(input,BakedPerformance.class);
  String first=gson.toJson(p);
  require(first.equals(fromJson(first).toJson()),"stable default Gson round trip");
  String swapped=input.replace("\"source\":\"1.0\",\"api\":\"2\"","\"api\":\"2\",\"source\":\"1.0\"")
    .replace("\"z\":null,","").replace("\"<tag>\"]","\"<tag>\"],\"z\":null");
  require(first.equals(fromJson(swapped).toJson()),"key order");
  JsonObject out=JsonParser.parseString(first).getAsJsonObject();
  require(out.getAsJsonObject("future").equals(JsonParser.parseString(input).getAsJsonObject().get("future")),"unknown root tree");
  require(out.getAsJsonObject("sampling").get("ext").getAsInt()==1,"sampling extension");
  int ext=2;
  for(String key:List.of("props","actors","materials","audioCues","dependencies"))
   require(out.getAsJsonArray(key).get(0).getAsJsonObject().get("ext").getAsInt()==ext++,key);
  require(p.props.getFirst().frame==8&&p.actors.getFirst().x==1.5&&p.audioCues.getFirst().volume==0.5,"sample data");
  DependencyReport verified=p.dependencyReport(Map.of("body.glb",bytes));
  require(verified.independent()&&verified.resources().getFirst().originalDependencies().get("api").equals("2"),"provenance and optional resource");
  require(!p.dependencyReport(Map.of()).independent()&&!p.dependencyReport(Map.of("body.glb",new byte[0])).independent(),"missing or changed bytes");
  Collections.reverse(p.resources);
  JsonArray reordered=JsonParser.parseString(p.toJson()).getAsJsonObject().getAsJsonArray("resources");
  require(reordered.get(0).getAsJsonObject().get("extra").getAsInt()==42&&reordered.get(1).getAsJsonObject().get("extra").isJsonNull(),"extensions follow entries");
  TargetResource body=p.resources.getLast();
  for(BakeLevel level:BakeLevel.values()){
   p.bakeLevel=level;
   require(fromJson(p.toJson()).bakeLevel==level&&p.independent(),"level "+level);
   body.detached=false;
   require(!p.independent()&&!JsonParser.parseString(p.toJson()).getAsJsonObject().get("independent").getAsBoolean(),"stale claim");
   body.detached=true;
  }
  body.localOnly=true;
  require(!fromJson(p.toJson()).independent(),"no redistribution grant");
  body.localOnly=false;
  Capture failed=new Capture();failed.track="hero";failed.failure="unsupported renderer";p.captures.add(failed);
  require(!fromJson(p.toJson()).independent(),"failed capture");p.captures.clear();
  for(String bad:Arrays.asList(null,"",hash.substring(1),"g".repeat(64),hash+"0")){
   body.contentHash=bad; require(!p.independent(),"invalid hash");
  }
  body.contentHash=hash.toUpperCase(Locale.ROOT);
  require(p.independent(),"upper-case hash");
  for(String kind:List.of("mod","api")){
   Dependency d=p.dependencies.getFirst(); d.kind=kind; d.resolved=false;
   require(!p.independent()&&p.dependencyReport().unresolvedLiveDependencies().equals(List.of(kind+":anim@3")),kind);
  }
  require(!fromJson(input.replace("\"resolved\":true,","")).independent(),"missing resolution");
  require(!fromJson("{\"independent\":true}").independent(),"empty manifest");
  try{fromJson(input.replace("\"detached\":true","\"detached\":\"true\""));throw new AssertionError("string flag");}
  catch(JsonParseException expected){}
  System.out.println("BakedPerformance regression tests passed");
 }
}
