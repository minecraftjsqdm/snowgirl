package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Scene;
import net.minecraft.client.Minecraft;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

final class Projects {
 private static Path selected;
 private record Meta(String id,long created,String original) {}

 static Path root(){return Minecraft.getInstance().gameDirectory.toPath().resolve("snowgirl").toAbsolutePath().normalize();}
 static Path recovery(Path file){return root().resolve("recovery").resolve(root().relativize(file));}
 static Path main(Path file){
  Path dir=root().resolve("recovery");
  Path sessions=dir.resolve(".sessions");
  if(file.startsWith(sessions)){
   Path rel=sessions.relativize(file);
   if(rel.getNameCount()>=3)return root().resolve(rel.subpath(2,rel.getNameCount()));
  }
  return file.startsWith(dir)?root().resolve(dir.relativize(file)):file;
 }
 static void select(Path file){selected=file;}
 static Path take(String name){
  Path file=selected;selected=null;
  String base=name+".json";
  if(file==null)return root().resolve(base);
  if(!file.getFileName().toString().equals(base))throw new IllegalArgumentException("所选工程名不匹配");
  return main(file);
 }
 static void checkPath(Path path)throws IOException{
  Path dir=root();
  if(!path.startsWith(dir)||!path.equals(path.normalize())||path.startsWith(dir.resolve("assets-pack")))throw new IOException("工程路径越界");
  for(Path part:dir.relativize(path)){
   dir=dir.resolve(part);
   if(Files.isSymbolicLink(dir)||Files.exists(dir,NOFOLLOW_LINKS)&&!dir.toRealPath().startsWith(root().toRealPath()))throw new IOException("工程路径包含外部链接");
  }
 }
 private static boolean valid(Path file){
  String name=file.getFileName().toString();
  return name.endsWith(".json")&&Home.validName(name.substring(0,name.length()-5));
 }
 static void check(Path file)throws IOException{
  checkPath(file);
  if(!valid(file))throw new IOException("工程名无效");
 }
 static List<Path> files(Path dir)throws IOException{
  checkPath(dir);
  List<Path> result=new ArrayList<>();
  if(Files.notExists(dir,NOFOLLOW_LINKS))return result;
  try(var entries=Files.newDirectoryStream(dir,"*.json")){
   for(Path file:entries)if(valid(file)&&Files.isRegularFile(file,NOFOLLOW_LINKS))result.add(file);
  }catch(DirectoryIteratorException ex){throw ex.getCause();}
  return result;
 }
 static Scene read(Path file)throws IOException{
  check(file);
  try(var reader=Files.newBufferedReader(file)){
   return Scene.JSON.fromJson(reader,Scene.class).check();
  }catch(RuntimeException ex){throw new IOException("工程读取失败："+file.getFileName()+" · "+ex.getMessage(),ex);}
 }
 private static Path sidecar(Path file){return file.resolveSibling(file.getFileName()+".meta");}
 private static Meta metadata(Path file)throws IOException{
  check(file);
  Path meta=sidecar(file);checkPath(meta);
  if(Files.exists(meta,NOFOLLOW_LINKS)){
   try{
    Meta value=Scene.JSON.fromJson(Files.readString(meta),Meta.class);
    UUID.fromString(value.id());return value;
   }catch(RuntimeException ex){throw new IOException("工程元数据损坏",ex);}
  }
  long created=0;
  if(Files.isRegularFile(file,NOFOLLOW_LINKS))created=Files.readAttributes(file,BasicFileAttributes.class,NOFOLLOW_LINKS).creationTime().toMillis();
  String key=root().relativize(file).toString()+":"+created;
  return new Meta(UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString(),created,null);
 }
 static String id(Path file)throws IOException{return metadata(main(file)).id();}
 static void ensureIdentity(Path file)throws IOException{
  Meta meta=metadata(file);
  if(Files.notExists(sidecar(file),NOFOLLOW_LINKS))Journal.write(sidecar(file),Scene.JSON.toJson(meta),false);
 }
 static long created(Path file)throws IOException{return metadata(main(file)).created();}
 private static Meta fresh(){return new Meta(UUID.randomUUID().toString(),System.currentTimeMillis(),null);}
 private static void available(Path file)throws IOException{
  check(file);
  if(!main(file).equals(file))throw new IOException("恢复目录仅供自动保存");
  check(recovery(file));
  if(Files.exists(file,NOFOLLOW_LINKS)||Files.exists(sidecar(file),NOFOLLOW_LINKS)||Files.exists(recovery(file),NOFOLLOW_LINKS))throw new IOException("已有同名工程或恢复副本，请更名");
  Files.createDirectories(file.getParent());
 }
 static void create(Path file,Scene scene)throws IOException{
  available(file);
  String data;
  try{data=Scene.JSON.toJson(Scene.JSON.fromJson(Scene.JSON.toJson(scene),Scene.class).check());}
  catch(RuntimeException ex){throw new IOException("工程校验失败："+ex.getMessage(),ex);}
  publish(file,data,fresh());
 }
 private static void publish(Path file,String data,Meta meta)throws IOException{
  Journal.write(sidecar(file),Scene.JSON.toJson(meta),false);
  try{Journal.write(file,data,false);}
  catch(IOException ex){Files.deleteIfExists(sidecar(file));throw ex;}
 }
 static void save(Path file,String data)throws IOException{
  check(file);
  if(!main(file).equals(file))throw new IOException("恢复目录仅供自动保存");
  Files.createDirectories(file.getParent());
  if(!Files.exists(file,NOFOLLOW_LINKS)){
   if(Files.exists(sidecar(file),NOFOLLOW_LINKS)){metadata(file);Journal.write(file,data,false);}
   else publish(file,data,fresh());
   return;
  }
  Meta meta=metadata(file);
  if(Files.notExists(sidecar(file),NOFOLLOW_LINKS))Journal.write(sidecar(file),Scene.JSON.toJson(meta),false);
  Journal.write(file,data);
 }
 static void copyPreview(Path src,Path dest){
  try{ProjectPreviews.copy(id(src),id(dest));}catch(Exception ignored){}
 }
 static void transfer(Path src,Path dest,boolean copy)throws IOException{
  check(src);available(dest);
  if(!main(src).equals(src)||!Files.isRegularFile(src,NOFOLLOW_LINKS))throw new IOException("请选择原工程");
  if(copy){create(dest,read(src));copyPreview(src,dest);return;}
  Path from=recovery(src),to=recovery(dest);check(from);
  boolean backup=Files.exists(from,NOFOLLOW_LINKS);
  if(backup){
   if(!Files.isRegularFile(from,NOFOLLOW_LINKS))throw new IOException("恢复副本异常");
   Files.createDirectories(to.getParent());
  }
  Meta old=metadata(src);
  Path bin=root().resolve("trash");
  String original=dest.startsWith(bin)?(src.startsWith(bin)?old.original():root().relativize(src).toString()):null;
  Meta next=new Meta(old.id(),old.created(),original);
  Journal.write(sidecar(dest),Scene.JSON.toJson(next),false);
  boolean moved=false,backed=false;
  try{
   if(backup){Files.move(from,to);backed=true;}
   Files.move(src,dest);moved=true;
   Files.deleteIfExists(sidecar(src));
  }catch(IOException ex){
   try{
    if(moved)Files.move(dest,src);
    if(backed)Files.move(to,from);
    Files.deleteIfExists(sidecar(dest));
   }catch(IOException rollback){ex.addSuppressed(rollback);}
   throw ex;
  }
 }
 static void trash(Path file)throws IOException{
  Path bin=root().resolve("trash");
  if(file.startsWith(bin))throw new IOException("工程已在回收站");
  Path dest=bin.resolve(file.getFileName());
  if(Files.exists(dest,NOFOLLOW_LINKS))dest=bin.resolve(UUID.randomUUID()+".json");
  transfer(file,dest,false);
 }
 static void purge(Path trashFile)throws IOException{
  check(trashFile);
  if(!root().resolve("trash").equals(trashFile.getParent())||!Files.isRegularFile(trashFile,NOFOLLOW_LINKS))throw new IOException("请选择回收站工程");
  Path backup=recovery(trashFile);check(backup);checkPath(sidecar(backup));
  if(Files.exists(backup,NOFOLLOW_LINKS)&&!Files.isRegularFile(backup,NOFOLLOW_LINKS))throw new IOException("恢复副本异常");
  ProjectPreviews.delete(id(trashFile));
  Files.deleteIfExists(backup);
  Files.deleteIfExists(sidecar(backup));
  Files.delete(trashFile);
  Files.deleteIfExists(sidecar(trashFile));
 }
 static void restore(Path trashFile)throws IOException{
  Path bin=root().resolve("trash");
  if(!trashFile.startsWith(bin))throw new IOException("请选择回收站工程");
  String original=metadata(trashFile).original();
  if(original==null)throw new IOException("缺少原工程路径");
  try{
   Path relative=Path.of(original),dest=root().resolve(relative);
   if(relative.isAbsolute()||dest.startsWith(bin))throw new IOException("原工程路径无效");
   transfer(trashFile,dest,false);
  }catch(InvalidPathException ex){throw new IOException("原工程路径无效",ex);}
 }
}
