package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Scene;
import com.thedims.snowgirl.Scene.Cue;
import java.util.*;

final class EventLessons {
 record Goal(int type,int tick,int duration){
  String label(){return EffectsScreen.LABELS[type];}
  String hint(){return label()+" · 开始 "+tick+"，持续 "+duration+" 刻"+(type==0?"，填字幕":"")+"，点新增";}
  boolean matches(Cue c){
   return c.type().equals(EffectsScreen.TYPES.get(type))&&Math.abs(c.t()-tick)<=1&&Math.abs(c.duration()-duration)<=1
    &&(type>=2||c.value()!=null&&!c.value().isBlank());
  }
  Cue sample(){return new Cue(tick,duration,EffectsScreen.TYPES.get(type),switch(type){
   case 0->"星光升起";case 1->"minecraft:block.note_block.chime";default->"";
  });}
 }
 static List<Goal> goals(int index){return switch(index){
  case 0->List.of(new Goal(0,20,40));
  case 1->List.of(new Goal(5,1,15),new Goal(3,45,6),new Goal(4,80,20));
  case 2->List.of(new Goal(0,10,30),new Goal(2,50,10),new Goal(3,50,5));
  case 3->List.of(new Goal(1,20,10),new Goal(2,20,10));
  case 4->List.of(new Goal(5,1,10),new Goal(0,15,40),new Goal(1,30,10),new Goal(2,30,10),new Goal(4,80,20));
  default->throw new IllegalArgumentException();
 };}
 static Scene scene(int index,boolean demo){
  Scene s=Home.template(true);
  if(demo)for(Goal goal:goals(index))s.cues.add(goal.sample());
  return s;
 }
 static List<Academy.Step> steps(int index){
  var result=new ArrayList<Academy.Step>();
  for(Goal goal:goals(index))result.add(new Academy.Step("「特效」→「事件编辑」→ "+goal.hint(),"@effects",p->p.s.cues.stream().anyMatch(goal::matches)));
  result.add(new Academy.Step("在「特效」中点「从头预览」，看到片尾","@effects",p->p.practice.reviewed));
  return result;
 }
}
