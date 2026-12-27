package com.thedims.snowgirl.creator;

import com.google.gson.*;
import com.thedims.snowgirl.Scene;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import net.minecraft.client.Minecraft;

final class PackIO {
 private static final String LOCAL="assets/snowgirl_local/";
 private static final int MB=1024*1024;
 private static Path packs(){return Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize().resolve("resourcepacks");}
 private static void component(String s)throws IOException{
  if(s==null||s.isBlank()||s.endsWith(".")||!s.equals(s.strip())||s.matches(".*[\\p{Cntrl}<>:\"/\\\\|?*].*")||s.matches("(?i)(con|prn|aux|nul|com[1-9]|lpt[1-9])(\\..*)?"))throw new IOException("无效的资源包路径："+s);
 }
 private static Path safe(Path root,String relative)throws IOException{
  Path p=root;
  if(Files.isSymbolicLink(p))throw new IOException("目录为链接："+p);
  for(String part:relative.split("/",-1)){
   component(part);p=p.resolve(part);
   if(Files.isSymbolicLink(p))throw new IOException("拒绝链接："+p);
  }
  if(!p.normalize().startsWith(root))throw new IOException("路径越界");
  return p;
 }
 private static void vacant(Path p)throws IOException{
  if(Files.exists(p,LinkOption.NOFOLLOW_LINKS))throw new IOException("已存在，未覆盖："+p.getFileName());
 }
 private static void clean(Path dir)throws IOException{
  if(Files.notExists(dir))return;
  try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}
 }
 private static void dependencies(JsonElement value,Set<String> out)throws IOException{
  if(value.isJsonObject()){
   for(var e:value.getAsJsonObject().entrySet())dependencies(e.getValue(),out);
  }else if(value.isJsonArray()){
   for(var e:value.getAsJsonArray())dependencies(e,out);
  }else if(value.isJsonPrimitive()&&value.getAsString().startsWith("snowgirl_local:")){
   String key=value.getAsString().substring("snowgirl_local:".length());
   if(!key.matches("(textures/[a-z0-9_./-]+\\.png|models/[a-z0-9_./-]+\\.glb|geo/[a-z0-9_./-]+\\.geo\\.json)"))throw new IOException("无效素材引用："+key);
   out.add(LOCAL+key);
  }
 }
 private static String resourcePath(String name){
  if(name.matches("[a-z0-9_./-]+"))return name;
  return "project_"+UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8))+".json";
 }
 static Scene snapshot(Scene original,boolean blocks){
  Scene copy=Scene.JSON.fromJson(Scene.JSON.toJson(original),Scene.class);
  if(!blocks)copy.backdrops.clear();
  return copy.check();
 }
 static String export(List<Path> files,String packName)throws Exception{
  return export(files,packName,null,null,s->{});
 }
 static String export(List<Path> files,String packName,String id,Scene snapshot,java.util.function.Consumer<String> progress)throws Exception{
  component(packName);
  if(files.isEmpty()&&snapshot==null)return "请先选择工程";
  Path target=safe(packs(),packName);vacant(target);
  Files.createDirectories(packs());
  Path stage=Files.createTempDirectory(packs(),".snowgirl-");
  try{
   Files.writeString(stage.resolve("pack.mcmeta"),"{\"pack\":{\"pack_format\":34,\"description\":\"雪羽工作室\"}}");
   Set<String> refs=new LinkedHashSet<>();List<String> names=new ArrayList<>();
   if(snapshot!=null){
    String name=resourcePath(id+".json");
    Path dest=safe(stage,"assets/snowgirl/cine/"+name);
    Files.createDirectories(dest.getParent());
    var data=Scene.JSON.toJsonTree(snapshot);
    dependencies(data,refs);names.add(name);
    try(var writer=Files.newBufferedWriter(dest)){Scene.JSON.toJson(data,writer);}
   }
   Path root=Projects.root().toAbsolutePath().normalize();
   for(Path file:files){
    if(!file.isAbsolute()||!file.normalize().startsWith(root)||!file.toString().endsWith(".json"))throw new IOException("无效工程："+file);
    String name=root.relativize(file.normalize()).toString().replace('\\','/');
    Path source=safe(root,name),dest=safe(stage,"assets/snowgirl/cine/"+resourcePath(name));
    vacant(dest);Files.createDirectories(dest.getParent());Files.copy(source,dest);
    Projects.read(dest);dependencies(JsonParser.parseString(Files.readString(dest)),refs);names.add(name);
   }
   int index=0;
   for(String key:refs){
    progress.accept("复制素材 "+(++index)+" / "+refs.size());
    Path source=safe(ProjectAssets.root(),key),dest=safe(stage,key);
    if(!Files.isRegularFile(source)||Files.size(source)>64L*MB)throw new IOException("素材缺失或过大："+key);
    Files.createDirectories(dest.getParent());Files.copy(source,dest);
   }
   progress.accept("正在保存资源包…");
   Files.move(stage,target);
   return "已导出至 "+packName+"："+String.join("、",names)+"，素材 "+refs.size()+" 项";
  }finally{clean(stage);}
 }
 private static boolean scene(String key){return key.matches("assets/[a-z0-9_.-]+/cine/[a-z0-9_./-]+\\.json");}
 private static void unpack(Path source,Path stage)throws IOException{
  long remaining=256L*MB;
  try(ZipFile zip=new ZipFile(source.toFile())){
   if(zip.size()>10000)throw new IOException("压缩包条目过多");
   var entries=zip.entries();
   while(entries.hasMoreElements()){
    ZipEntry entry=entries.nextElement();String key=entry.getName();
    if(entry.isDirectory())continue;
    Path dest=safe(stage,key);
    if(!scene(key)&&!key.startsWith(LOCAL))continue;
    long size=entry.getSize();
    if(size<0||size>remaining||size>64L*MB)throw new IOException("压缩包展开超限："+key);
    remaining-=size;Files.createDirectories(dest.getParent());
    try(var in=zip.getInputStream(entry);var out=Files.newOutputStream(dest,StandardOpenOption.CREATE_NEW)){
     byte[] buffer=new byte[8192];CRC32 crc=new CRC32();
     for(int n;(n=in.read(buffer))!=-1;){
      if((size-=n)<0)throw new IOException("解压大小异常："+key);
      out.write(buffer,0,n);crc.update(buffer,0,n);
     }
     if(size!=0||crc.getValue()!=entry.getCrc())throw new IOException("压缩包损坏："+key);
    }
   }
  }
 }
 static String importPack(String packName)throws Exception{
  component(packName);
  Path source=safe(packs(),packName);
  if(Files.notExists(source)&&!packName.toLowerCase(Locale.ROOT).endsWith(".zip"))source=safe(packs(),packName+".zip");
  Path target=safe(Projects.root(),"packs/"+packName);vacant(target);
  Files.createDirectories(target.getParent());
  Path tmp=Files.createTempDirectory(target.getParent(),".import-");
  List<Path> created=new ArrayList<>();
  try{
   if(Files.isRegularFile(source)){
    Path extracted=Files.createDirectory(tmp.resolve("source"));unpack(source,extracted);source=extracted;
   }
   if(!Files.isDirectory(source))throw new IOException("未找到资源包："+packName);
   Path work=Files.createDirectory(tmp.resolve("work"));
   Map<Path,Scene> scenes=new LinkedHashMap<>();Set<String> refs=new LinkedHashSet<>();
   try(var paths=Files.walk(source)){
    for(var it=paths.iterator();it.hasNext();){
     Path file=it.next();String key=source.relativize(file).toString().replace('\\','/');
     if(!scene(key)||!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))continue;
     if(Files.size(file)>64L*MB)throw new IOException("工程过大："+key);
     String[] parts=key.split("/",4);
     Path dest=safe(work,parts[1]+"/"+parts[3]);
     if(scenes.putIfAbsent(dest,Projects.read(file))!=null)throw new IOException("工程重名："+key);
     dependencies(JsonParser.parseString(Files.readString(file)),refs);
    }
   }
   if(scenes.isEmpty())return "未找到可识别的雪羽工程";
   Map<Path,Path> missing=new LinkedHashMap<>();
   for(String key:refs){
    Path from=safe(source,key),to=safe(ProjectAssets.root(),key);
    if(!Files.isRegularFile(from)||Files.size(from)>64L*MB)throw new IOException("素材缺失或过大："+key);
    if(Files.notExists(to))missing.put(to,from);
    else if(Files.mismatch(from,to)!=-1)throw new IOException("本地素材冲突："+key);
   }
   for(var e:scenes.entrySet()){
    Files.createDirectories(e.getKey().getParent());Projects.create(e.getKey(),e.getValue());
   }
   for(var e:missing.entrySet()){
    Path dest=e.getKey();Files.createDirectories(dest.getParent());
    try(var out=Files.newOutputStream(dest,StandardOpenOption.CREATE_NEW)){
     created.add(dest);Files.copy(e.getValue(),out);
    }
   }
   Files.move(work,target);created.clear();
   if(!missing.isEmpty())Minecraft.getInstance().reloadResourcePacks();
   return "已导入 "+packName+"："+String.join("、",scenes.keySet().stream().map(p->work.relativize(p).toString()).toList());
  }finally{
   for(Path p:created)Files.deleteIfExists(p);
   clean(tmp);
  }
 }
}
