package com.thedims.snowgirl.creator;

import com.google.gson.JsonObject;
import com.thedims.snowgirl.Scene;
import com.thedims.snowgirl.Scene.Axis;
import com.thedims.snowgirl.Scene.Track;
import java.util.*;

final class ObjectCopies {
 private ObjectCopies(){}
 private static final Set<Axis> LOCAL_AXES=EnumSet.complementOf(EnumSet.of(Axis.FOV,Axis.SHAKE,Axis.WEIGHT));
 private static final Set<String> LOCAL=Set.of("name","locked","group","sceneGroup","linkId","structureId","parent","target",
   "localX","localY","localZ","localYaw","localPitch","localRoll","blockX","blockY","blockZ","spline","pathSpeed");

 private static String fresh(Set<String> used,String base){
  String name=base+" 副本";
  for(int i=2;!used.add(name);i++)name=base+" 副本"+i;
  return name;
 }
 private static Set<String> names(Scene scene){
  Set<String> used=new HashSet<>();
  for(var a:scene.tracks){used.add(a.name);used.add(a.structureId);}
  return used;
 }
 private static String group(String id,Map<String,String> groups,Set<String> used){
  return id.isEmpty()?"":groups.computeIfAbsent(id,k->fresh(used,k));
 }
 private static Track copy(Track a){return Scene.JSON.fromJson(Scene.JSON.toJsonTree(a),Track.class);}
 private static boolean bone(Track a){return "bone".equals(a.kind);}
 private static void capacity(int count){if(count>256)throw new IllegalArgumentException("复制后轨道数超过 256");}

 static Map<Track,Track> duplicate(Scene scene,Collection<Track> sources,boolean linked){
  Set<Track> selected=new LinkedHashSet<>(sources);
  if(!scene.tracks.containsAll(selected))throw new IllegalArgumentException("对象不在场景中");
  Set<String> used=names(scene),usedGroups=new HashSet<>();
  Map<String,Track> targets=new HashMap<>(),parents=new HashMap<>();
  for(var a:scene.tracks){
   usedGroups.add(a.group);usedGroups.add(a.sceneGroup);targets.put(a.name,a);
   if("structure".equals(a.objectKind)){
    parents.put(a.name,a);if(!a.structureId.isEmpty())parents.put(a.structureId,a);
   }
  }
  boolean added;
  do{
   added=false;
   for(var a:scene.tracks)if(selected.contains(parents.get(a.parent))||bone(a)&&selected.contains(targets.get(a.target)))added|=selected.add(a);
  }while(added);
  capacity(scene.tracks.size()+selected.size());
  for(var a:selected)if(a.locked)throw new IllegalArgumentException("请先解锁轨道："+a.name);
  Map<Track,Track> copies=new LinkedHashMap<>();
  Map<String,String> timeline=new HashMap<>(),objects=new HashMap<>();
  for(var a:scene.tracks)if(selected.contains(a)){
   var b=copy(a);b.name=fresh(used,a.name);
   if(!a.structureId.isEmpty())b.structureId=a.structureId.equals(a.name)?b.name:fresh(used,a.structureId);
   b.group=group(a.group,timeline,usedGroups);b.sceneGroup=group(a.sceneGroup,objects,usedGroups);
   b.linkId=linked&&!bone(a)?(a.linkId.isEmpty()?UUID.randomUUID().toString():a.linkId):"";
   copies.put(a,b);
  }
  copies.forEach((a,b)->{
   var parent=parents.get(a.parent);var p=copies.get(parent);
   if(p!=null)b.parent=a.parent.equals(parent.name)?p.name:p.structureId;
   var target=copies.get(targets.get(a.target));if(target!=null)b.target=target.name;
   if(linked&&!bone(a))a.linkId=b.linkId;
  });
  scene.tracks.addAll(copies.values());return copies;
 }

 private static JsonObject content(Track a){
  var data=Scene.JSON.toJsonTree(a).getAsJsonObject();
  LOCAL.forEach(data::remove);
  if(!bone(a)){
   data.remove("keys");
   var curves=data.getAsJsonObject("curves");
   for(var axis:LOCAL_AXES)curves.remove(axis.name());
  }
  return data;
 }

 // 只替换本次变更的属性，保留轨道与关键帧引用。
 private static void apply(Track target,JsonObject old,JsonObject now){
  var fields=new HashSet<>(old.keySet());fields.addAll(now.keySet());
  var current=content(target);
  fields.removeIf(k->Objects.equals(old.get(k),now.get(k))||Objects.equals(current.get(k),now.get(k)));
  if(fields.isEmpty())return;
  var changes=new JsonObject();
  for(var field:fields)if(now.has(field))changes.add(field,now.get(field).deepCopy());
  var values=Scene.JSON.fromJson(changes,Track.class);
  for(var field:fields){
   if(field.equals("curves")&&!bone(target)){
    for(var axis:Axis.values())if(!LOCAL_AXES.contains(axis)){
     if(Objects.equals(old.getAsJsonObject(field).get(axis.name()),now.getAsJsonObject(field).get(axis.name())))continue;
     if(values.curves.containsKey(axis))target.curves.put(axis,values.curves.get(axis));else target.curves.remove(axis);
    }
   }else try{
    var f=Track.class.getField(field);f.set(target,f.get(values));
   }catch(NoSuchFieldException ignored){
    // 扩展属性由场景序列化器保留。
   }catch(IllegalAccessException e){throw new IllegalStateException(e);}
  }
 }

 private static List<Track> bones(Scene scene,Track owner){
  List<Track> result=new ArrayList<>();Set<String> targets=new HashSet<>();targets.add(owner.name);
  int size;
  do{
   size=targets.size();
   for(var a:scene.tracks)if(bone(a)&&targets.contains(a.target)&&targets.add(a.name))result.add(a);
  }while(targets.size()!=size);
  return result;
 }
 private static Map<String,Track> indexed(Scene scene){
  Map<String,Track> out=new HashMap<>();for(var a:scene.tracks)out.put(a.name,a);return out;
 }
 private static boolean syncBones(Scene before,Scene after,Track oldOwner,Track owner,List<Track> peers,Map<String,Track> previous){
  var old=bones(before,oldOwner);var now=bones(after,owner);
  var oldData=old.stream().map(ObjectCopies::content).toList();var data=now.stream().map(ObjectCopies::content).toList();
  if(oldData.equals(data))return false;
  int count=after.tracks.size();
  for(var peer:peers)if(peer!=owner)count+=now.size()-bones(after,peer).size();
  capacity(count);
  var used=names(after);
  for(var peer:peers)if(peer!=owner){
   var current=bones(after,peer);var prior=previous.get(peer.name);
   var original=prior==null?current:bones(before,prior);
   Map<String,Track> live=indexed(after);
   Map<String,String> targets=new HashMap<>();targets.put(owner.name,peer.name);
   Set<Track> keep=new HashSet<>();
   for(int i=0;i<now.size();i++){
    var src=now.get(i);int index=old.indexOf(previous.get(src.name));
    Track dst=index>=0&&index<original.size()?live.get(original.get(index).name):null;
    if(dst==null||!current.contains(dst)){
     dst=copy(src);dst.name=fresh(used,src.name);dst.linkId="";dst.group=peer.group;dst.sceneGroup="";
     after.tracks.add(dst);
    }else apply(dst,oldData.get(index),data.get(i));
    dst.target=targets.get(src.target);targets.put(src.name,dst.name);keep.add(dst);
   }
   current.removeAll(keep);after.tracks.removeAll(current);
  }
  return true;
 }

 static void synchronize(Scene before,Scene after){
  Map<String,List<Track>> links=new LinkedHashMap<>();
  for(var a:after.tracks)if(!bone(a)&&!a.linkId.isEmpty())links.computeIfAbsent(a.linkId,k->new ArrayList<>()).add(a);
  if(links.isEmpty())return;
  var previous=indexed(before);
  for(var peers:links.values())if(peers.size()>1){
   Map<Track,JsonObject> edits=new LinkedHashMap<>();
   boolean poseChanged=false;
   for(var owner:peers){
    var old=previous.get(owner.name);
    if(old==null||!old.linkId.equals(owner.linkId))continue;
    var data=content(owner);
    if(!content(old).equals(data))edits.put(owner,data);
    if(!poseChanged)poseChanged=syncBones(before,after,old,owner,peers,previous);
   }
   edits.forEach((owner,data)->{
    var prior=content(previous.get(owner.name));
    for(var peer:peers)apply(peer,prior,data);
   });
  }
 }
}
