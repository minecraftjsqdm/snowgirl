package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Scene;
import java.nio.file.Path;
import java.util.*;

final class Features {
    record Row(String icon,String label,String value,String detail) {}
    static List<Row> rows(Path file,Scene scene){
        List<Row> rows=new ArrayList<>();Map<String,Integer> counts=new LinkedHashMap<>();
        for(var cue:scene.cues){
            if(cue.type()==null||cue.value()==null||cue.value().isBlank())continue;
            String name=switch(cue.type()){case "text"->"字幕";case "particle"->"粒子";case "sound"->"音效";default->null;};
            if(name!=null)counts.merge(name,1,Integer::sum);
        }
        if(!counts.isEmpty()){
            var detail=new StringJoiner("\n");counts.forEach((name,n)->detail.add(name+" × "+n));
            rows.add(new Row("event","场景事件","× "+counts.values().stream().mapToInt(Integer::intValue).sum(),detail.toString()));
        }
        if(!scene.anchorEntity.isBlank())rows.add(new Row("pointer","实体锚点","",scene.anchorEntity));
        List<String> bound=new ArrayList<>(),structures=new ArrayList<>();
        for(var track:scene.tracks){
            if("real".equals(track.bindingKind)||"mapped".equals(track.bindingKind))bound.add(track.name);
            if("structure".equals(track.objectKind))structures.add(track.name);
        }
        if(!bound.isEmpty())rows.add(new Row("user","实体绑定","× "+bound.size(),String.join("、",bound)));
        if(!scene.recordings.isEmpty())rows.add(new Row("rec","玩家录制","× "+scene.recordings.size(),"已保存的录制片段"));
        if(!structures.isEmpty())rows.add(new Row("cube","结构动画","× "+structures.size(),String.join("、",structures)));
        return List.copyOf(rows);
    }
}
