package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Scene;
import java.nio.file.*;
import java.util.*;
import static com.thedims.snowgirl.Scene.*;

final class Journal {
 record Selection(int track,int key) {}
 record State(String data,int row,long time,List<Selection> selection,List<String> objects) {}
 final Studio p;
 final Deque<State> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
 Path file;
 String name,saved,checkpoint;
 int countdown;
 long revision;
 boolean ownsRecovery;
 Journal(Studio p,String name,boolean existing){
  if(!Home.validName(name))throw new IllegalArgumentException("工程名无效");
  this.p=p;this.name=name;file=Projects.take(name);
  if(existing)saved=checkpoint=JSON.toJson(p.s);else countdown=100;
 }
 State state(){
  List<Selection> selection=new ArrayList<>();
  if(!p.selected.isEmpty())for(int i=0;i<p.s.tracks.size();i++){
   var keys=p.s.tracks.get(i).keys;
   for(int j=0;j<keys.size();j++)if(p.selected.contains(keys.get(j)))selection.add(new Selection(i,j));
  }
  return new State(JSON.toJson(p.s),p.row,p.t,selection,p.objects.chosen.stream().map(a->a.name).toList());
 }
 boolean dirty(){return saved==null||!saved.equals(JSON.toJson(p.s));}
 void restore(State state){
  p.s=JSON.fromJson(state.data,Scene.class);p.row=state.row;p.t=state.time;
  p.first=Math.max(0,p.row-p.lines+1);p.selected.clear();
  p.objects.restore(state.objects);
  for(var item:state.selection)p.selected.add(p.s.tracks.get(item.track).keys.get(item.key));
  p.center();p.refreshLens();
  p.preview();
  revision++;countdown=60;
 }
 void history(boolean back){
  var from=back?undo:redo;var to=back?redo:undo;
  if(from.isEmpty()){p.message=back?"没有可撤销的操作":"没有可重做的操作";return;}
  to.push(state());restore(from.pop());p.message=back?"已撤销":"已重做";
 }
 void commit(State old){
  if(old.data.equals(JSON.toJson(p.s)))return;
  Scene before=JSON.fromJson(old.data,Scene.class);
  if(p.s.tracks.stream().anyMatch(a->!a.linkId.isEmpty()))ObjectCopies.synchronize(before,p.s);
  p.s.check();
  p.objects.reconcile();
  for(Track a:before.tracks)if(a.locked){
   Track b=p.s.tracks.stream().filter(v->v.name.equals(a.name)).findFirst().orElseThrow(()->new IllegalArgumentException("请先解锁："+a.name));
   a.locked=b.locked;
   if(!JSON.toJson(a).equals(JSON.toJson(b)))throw new IllegalArgumentException("请先解锁："+a.name);
  }
  com.thedims.snowgirl.Playback.invalidateBake();
  undo.push(old);redo.clear();long size=0;
  for(var entry:undo)size+=entry.data.length();
  while(undo.size()>1&&(size>16000000||undo.size()>64))size-=undo.removeLast().data.length();
  revision++;countdown=40;
 }
 Path sessionDraft;
 void restored(){checkpoint=JSON.toJson(p.s);}
 Path recovery(){return sessionDraft==null?Projects.recovery(file):sessionDraft;}
 boolean backup()throws Exception{
  if(p.practice!=null){p.practice.checkpoint(p);return false;}
  String data=JSON.toJson(p.s.check());if(data.equals(checkpoint))return false;
  Projects.check(file);Projects.check(recovery());
  boolean changed=false;
  if(data.equals(saved)){
   if(ownsRecovery)changed=Files.deleteIfExists(recovery());
   ownsRecovery=false;
  }else{
   Projects.ensureIdentity(file);
   Path next=Projects.root().resolve("recovery/.sessions").resolve(Projects.id(file)).resolve(revision+"-"+UUID.randomUUID()).resolve(Projects.root().relativize(file));
   Projects.check(next);write(next,data,false);
   Path prior=sessionDraft;sessionDraft=next;ownsRecovery=true;changed=true;
   if(prior!=null)Files.deleteIfExists(prior);
  }
  checkpoint=data;
  if(changed)p.previews.capture(file);
  return changed;
 }
 void save()throws Exception{
  String target=p.name();
  if(!Home.validName(target))throw new IllegalArgumentException("工程名无效");
  boolean rename=!target.equals(name);Path targetFile=file.resolveSibling(target+".json");
  if(p.practice!=null){
   Path practiceFile=p.root().resolve("snowgirl/"+target+".json");
   String data=JSON.toJson(p.s.check());write(practiceFile,data,!rename);
   name=target;saved=checkpoint=data;return;
  }
  Projects.check(file);Projects.check(recovery());
  if(!rename&&Files.exists(file)&&!Files.isWritable(file))throw new java.io.IOException("工程只读，请另存为");
  String data=JSON.toJson(p.s.check());
  if(rename){Projects.create(targetFile,p.s);Projects.copyPreview(file,targetFile);}
  else Projects.save(targetFile,data);
  Path prior=sessionDraft;
  sessionDraft=null;ownsRecovery=false;file=targetFile;name=target;saved=checkpoint=data;
  if(!rename&&prior!=null)try{Files.deleteIfExists(prior);}catch(java.io.IOException ignored){}
 }
 static void write(Path file,String data)throws java.io.IOException{write(file,data,true);}
 static void write(Path file,String data,boolean replace)throws java.io.IOException{
  Files.createDirectories(file.getParent());Path tmp=Files.createTempFile(file.getParent(),".sg-",".tmp");
  try{Files.writeString(tmp,data,java.nio.charset.StandardCharsets.UTF_8);
   if(!replace){Files.move(tmp,file);return;}
   try{Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
   catch(AtomicMoveNotSupportedException ex){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}}
  finally{Files.deleteIfExists(tmp);}
 }
}
