package com.thedims.snowgirl.creator;
import static com.thedims.snowgirl.Scene.*;
import com.thedims.snowgirl.Scene;
import java.util.*;

final class Timeline {
 final Studio p;
 record Frame(String name,Key key){}
 List<Frame> clipboard=List.of();
 final Map<Key,Long> original=new HashMap<>();
 Journal.State before;
 long anchor;
 Timeline(Studio p){this.p=p;}
 private void locate(long tick){p.locate(Math.clamp(tick,0L,p.s.editableLength()));}
 List<Frame> selection(){
  List<Frame> out=new ArrayList<>();
  for(var track:p.s.tracks)for(var key:track.keys)if(p.selected.contains(key))out.add(new Frame(track.name,key));
  if(out.isEmpty())for(var key:p.track().keys)if(key.t==p.t)out.add(new Frame(p.track().name,key));
  if(out.isEmpty())throw new IllegalArgumentException("请先选中菱形关键帧");return out;
 }
 void copy(){clipboard=selection().stream().map(f->new Frame(f.name,f.key.copy())).toList();p.message="已复制 "+clipboard.size()+" 帧";}
 void paste(){
  if(clipboard.isEmpty())throw new IllegalArgumentException("请先复制关键帧");
  long offset=Math.subtractExact(p.t,clipboard.stream().mapToLong(f->f.key.t).min().orElseThrow());
  boolean single=clipboard.stream().map(Frame::name).distinct().count()==1;List<Frame> pasted=new ArrayList<>();long end=p.s.length;
  for(var frame:clipboard){var track=single?p.track():p.s.tracks.stream().filter(a->a.name.equals(frame.name)).findFirst().orElseThrow();
   var k=frame.key.copy();k.t=Math.addExact(k.t,offset);end=Math.max(end,k.t);pasted.add(new Frame(track.name,k));}
  p.selected.clear();for(var frame:pasted){var track=p.s.tracks.stream().filter(a->a.name.equals(frame.name)).findFirst().orElseThrow();track.put(frame.key);p.selected.add(frame.key);}
  p.s.length=end;locate(Math.clamp(p.t,0L,p.s.editableLength()));
 }
 void delete(){for(var frame:selection())for(var a:p.s.tracks)if(a.name.equals(frame.name)){
  if(a.keys.size()==1)throw new IllegalArgumentException("每条轨道至少保留一帧");a.keys.remove(frame.key);
 }p.selected.clear();locate(p.t);}
 void begin(long tick){before=p.journal.state();anchor=tick;original.clear();for(var frame:selection())original.put(frame.key,frame.key.t);}
 void retime(float factor){long first=selection().stream().mapToLong(f->f.key.t).min().orElseThrow();begin(first);if(!move(first,factor))throw new IllegalArgumentException("变速后关键帧重叠或超出时长");}
 boolean move(long tick,float factor){
  if(!moveKeys(p.s,original,anchor,tick,factor))return false;
  locate(tick);return true;
 }
 static boolean moveKeys(Scene scene,Map<Key,Long> original,long anchor,long tick,float factor){
  Map<Key,Long> dest=new HashMap<>();
  long end=scene.length;
  for(var a:scene.tracks){Set<Long> used=new HashSet<>();for(var k:a.keys){
   long n;
   try{
    n=k.t;
    if(original.containsKey(k)){
     long delta=original.get(k)-anchor;
     if(factor==2)delta=Math.multiplyExact(delta,2L);
     else if(factor==.5f)delta=Math.ceilDiv(delta,2L);
     else if(factor!=1)return false;
     n=Math.addExact(tick,delta);
    }
   }
   catch(ArithmeticException ex){return false;}
   if(n<0||!used.add(n)||a.locked&&n!=k.t)return false;
   end=Math.max(end,n);if(original.containsKey(k))dest.put(k,n);
  }}
  dest.forEach((k,n)->k.t=n);for(var a:scene.tracks)a.keys.sort(Comparator.comparingLong(k->k.t));scene.length=end;return true;
 }
 void group(){
  var tracks=p.s.tracks.stream().filter(a->a==p.track()||a.keys.stream().anyMatch(p.selected::contains)).toList();
  String id=tracks.size()==1?"":"组"+Integer.toUnsignedString((int)System.nanoTime(),36);
  for(var a:tracks)a.group=id;p.message=id.isEmpty()?"已取消本轨分组":"已分组："+tracks.size()+" 轨 · Alt 点击菱形选整组";
 }
 void select(Key k,boolean more,boolean group){
  if(!more&&!p.selected.contains(k))p.selected.clear();
  if(group&&(!p.track().group.isEmpty()||!p.track().sceneGroup.isEmpty())){
   for(var a:p.s.tracks)if(!p.track().group.isEmpty()?a.group.equals(p.track().group):a.sceneGroup.equals(p.track().sceneGroup))p.selected.addAll(a.keys);
  }
  else if(!p.selected.add(k)&&more){p.selected.remove(k);return;}
  p.drag=k;begin(k.t);
 }
}
