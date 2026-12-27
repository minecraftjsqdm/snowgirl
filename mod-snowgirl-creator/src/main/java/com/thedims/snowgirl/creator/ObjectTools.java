package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.EditorViewport;
import com.thedims.snowgirl.Playback;
import com.thedims.snowgirl.Scene.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;
import static com.thedims.snowgirl.creator.Studio.*;

final class ObjectTools {
    private final Studio p;
    final LinkedHashSet<Track> chosen=new LinkedHashSet<>();
    private boolean multi,copy,linked;
    private EditorViewport.Hit pressed;
    private double startX,startY;
    private Journal.State before;
    private ObjectTransform transform;
    private Track toggleOnRelease;
    private final List<Option> menu=new ArrayList<>();
    private record Option(String label,boolean active,Runnable action){}
    private int menuX,menuY;
    private static final int WIDTH=156,ROW=20;

    ObjectTools(Studio p){this.p=p;}
    static boolean material(Track a){return !a.kind.equals("camera")&&!a.kind.equals("bone");}
    boolean highlight(Track a){return chosen.contains(a)||!multi&&chosen.isEmpty()&&a==p.track();}
    boolean dragging(){return pressed!=null;}
    boolean hasMenu(){return !menu.isEmpty();}
    void restore(List<String> names){
        chosen.clear();menu.clear();
        for(Track a:p.s.tracks)if(names.contains(a.name))chosen.add(a);
        reveal();
    }
    void reconcile(){
        chosen.retainAll(p.s.tracks);
        if(!chosen.isEmpty()&&!chosen.contains(p.track()))single(p.track());
    }
    void single(Track a){chosen.clear();addGroup(a);}
    private void addGroup(Track a){
        chosen.add(a);
        if(material(a)&&!a.sceneGroup.isEmpty())for(Track b:p.s.tracks)if(material(b)&&a.sceneGroup.equals(b.sceneGroup))chosen.add(b);
    }
    private void reveal(){
        p.first=Math.clamp(p.first,p.row-p.lines+1,p.row);p.first=Math.max(0,p.first);
        int index=p.matches().indexOf(p.track());
        if(index>=0)p.objectFirst=Math.max(0,Math.clamp(p.objectFirst,index-p.listSize+1,index));
    }
    private void focus(Track a,boolean fromScene){
        p.row=p.s.tracks.indexOf(a);p.selected.clear();
        if(fromScene&&!p.search.getValue().isEmpty())p.search.setValue("");
        p.locate(p.playing?Playback.time():p.t);reveal();
    }
    private void deselect(Track a){
        chosen.removeIf(b->a==b||!a.sceneGroup.isEmpty()&&a.sceneGroup.equals(b.sceneGroup));
        if(!chosen.isEmpty())focus(chosen.getLast(),false);
        p.message="已选 "+chosen.size()+" 个素材";
    }
    private void select(Track a,boolean fromScene,boolean context){
        if(!material(a)){multi=copy=false;single(a);}
        else if(!chosen.contains(a)){
            if(!multi||chosen.stream().anyMatch(b->!material(b)))chosen.clear();
            addGroup(a);
        }else if(!context&&multi){
            if(!fromScene){deselect(a);return;}
            toggleOnRelease=a;
        }
        focus(a,fromScene);
    }
    void listClick(Track a,int button,double x,double y){
        select(a,false,button==1);
        if(button==1)openMenu(x,y);
    }
    private void copyMode(boolean value){
        copy=value;multi=false;
        if(!value)single(p.track());
        p.message=value?"拖动素材生成"+(linked?"关联":"独立")+"副本 · Esc 退出":"已退出复制";
    }
    private void multiMode(){
        multi=!multi;copy=false;
        if(multi)chosen.clear();else single(p.track());
        p.message=multi?"单击加入或取消选择，右键操作选区":"已退出多选";
    }
    boolean escape(){
        if(hasMenu()){menu.clear();return true;}
        if(dragging()){cancel();return true;}
        if(copy){copyMode(false);return true;}
        if(multi){multiMode();return true;}
        return false;
    }
    void controls(GuiGraphics g,int x,int y){
        control(g,x,y,10,43,"复制",copy);
        control(g,x,y,55,31,linked?"关联":"独立",linked);
        control(g,x,y,88,56,multi?"多选 · "+chosen.size():"多选",multi);
    }
    private void control(GuiGraphics g,int x,int y,int l,int width,String text,boolean on){
        boolean over=x>=l&&x<l+width&&y>=220&&y<240;
        p.tile(g,l,220,width,20,on?SOFT:over?HOVER:FIELD);
        var font=p.fontForPanel();String label=font.plainSubstrByWidth(text,width-2);
        p.label(g,label,l+(width-font.width(label))/2,226,on||over?BLUE:INK);
        if(on)g.fill(l+6,238,l+width-6,239,BLUE);
    }
    void controlClick(double x){
        if(x>=10&&x<53)copyMode(!copy);
        if(x>=55&&x<86){linked=!linked;p.message=linked?"关联复制：位置、旋转和缩放独立，其余内容同步":"独立复制：副本可单独修改";}
        if(x>=88&&x<144)multiMode();
    }
    String status(){
        if(copy)return linked?"关联复制":"独立复制";
        return switch(p.tool){case MOVE->AXES[p.axis]+" 轴移动";case ROTATE->"轨迹球旋转";case SCALE->SCALES[p.scaleMode]+"缩放";default->"自由移动";};
    }
    private void mode(String text,int tool,int axis){
        menu.add(new Option(text,!copy&&p.tool==tool&&(tool!=MOVE||p.axis==axis),()->{copy=false;p.axis=axis;p.chooseTool(tool);}));
    }
    void openMenu(double x,double y){
        menu.clear();
        if(!p.track().kind.equals("bone")){
            mode("自由移动 · 贴面",FREE_MOVE,p.axis);
            for(int i=0;i<3;i++)mode("仅沿 "+AXES[i]+" 轴移动",MOVE,i);
            mode("轨迹球旋转",ROTATE,p.axis);
        }
        if(material(p.track())&&chosen.stream().allMatch(ObjectTools::material)){
            for(int i=0;i<SCALES.length;i++){
                int index=i;
                menu.add(new Option(SCALES[i]+"缩放",!copy&&p.tool==SCALE&&p.scaleMode==i,()->{copy=false;p.scaleMode=index;p.chooseTool(SCALE);}));
            }
            menu.add(new Option("拖动复制 · "+(linked?"关联":"独立"),copy,()->copyMode(!copy)));
            if(chosen.size()>1&&chosen.stream().anyMatch(a->a.sceneGroup.isEmpty()||!a.sceneGroup.equals(p.track().sceneGroup)))
                menu.add(new Option("组成组合",false,()->p.run(()->group(true))));
            if(chosen.stream().anyMatch(a->!a.sceneGroup.isEmpty()))menu.add(new Option("取消组合",false,()->p.run(()->group(false))));
            if(chosen.stream().anyMatch(a->!a.linkId.isEmpty()))menu.add(new Option("解除关联",false,()->p.run(()->{
                for(Track a:chosen)a.linkId="";clearSingletons();p.message="已解除关联，保留当前内容";
            })));
        }
        menu.add(new Option("删除",false,()->p.run(()->delete(List.copyOf(chosen)))));
        menuX=Math.clamp((int)x,5,p.w-WIDTH-5);menuY=Math.clamp((int)y,5,p.h-menuHeight()-5);
    }
    private int menuHeight(){return 32+menu.size()*ROW;}
    private int optionAt(double x,double y){return x<menuX||x>=menuX+WIDTH||y<menuY+27?-1:(int)((y-menuY-27)/ROW);}
    void clickMenu(double x,double y,int button){
        int index=optionAt(x,y);
        Option action=button==0&&index>=0&&index<menu.size()?menu.get(index):null;
        menu.clear();if(action!=null)action.action.run();
    }
    void drawMenu(GuiGraphics g,int x,int y){
        if(!hasMenu())return;
        int h=menuHeight();
        p.tile(g,menuX-2,menuY+1,WIDTH+4,h+3,0x30000000);p.tile(g,menuX-1,menuY-1,WIDTH+2,h+2,LINE);
        p.tile(g,menuX,menuY,WIDTH,h,PAPER);
        String name=chosen.size()>1?"已选 "+chosen.size()+" 个对象":p.title(p.track());
        p.label(g,p.fontForPanel().plainSubstrByWidth(name,WIDTH-20),menuX+10,menuY+9,MUTE);
        g.fill(menuX+8,menuY+24,menuX+WIDTH-8,menuY+25,LINE);
        for(int i=0;i<menu.size();i++){
            int top=menuY+27+i*ROW;Option opt=menu.get(i);boolean hot=optionAt(x,y)==i;
            if(hot||opt.active)p.tile(g,menuX+4,top,WIDTH-8,ROW-1,hot?HOVER:SOFT);
            p.label(g,opt.label,menuX+12,top+5,i==menu.size()-1?(dark?0xffff9494:0xffbf2929):opt.active?BLUE:INK);
            if(opt.active)p.tile(g,menuX+WIDTH-18,top+7,5,5,BLUE);
        }
    }
    private void group(boolean join){
        String id=join?UUID.randomUUID().toString():"";
        for(Track a:chosen)a.sceneGroup=id;
        clearSingletons();
        multi=!join;copy=false;p.message=join?"已组合 · 拖动任一成员可操作整组":"已取消组合";
    }
    private void clearSingletons(){
        Map<String,Integer> groups=new HashMap<>(),links=new HashMap<>();
        for(Track a:p.s.tracks){groups.merge(a.sceneGroup,1,Integer::sum);links.merge(a.linkId,1,Integer::sum);}
        for(Track a:p.s.tracks)if(!a.locked){
            if(groups.get(a.sceneGroup)==1)a.sceneGroup="";
            if(links.get(a.linkId)==1)a.linkId="";
        }
    }
    void delete(Collection<Track> targets){
        Set<String> removed=new HashSet<>(),structures=new HashSet<>();
        for(Track a:targets){removed.add(a.name);if(a.objectKind.equals("structure")){structures.add(a.name);structures.add(a.structureId);}}
        if(p.s.tracks.stream().noneMatch(a->a.kind.equals("camera")&&!removed.contains(a.name)))throw new IllegalArgumentException("至少保留一个镜头轨道");
        boolean changed;
        do{
            changed=false;
            for(Track a:p.s.tracks)if(a.kind.equals("bone")&&removed.contains(a.target))changed|=removed.add(a.name);
        }while(changed);
        for(Track a:p.s.tracks){
            if(a.locked&&(removed.contains(a.name)||removed.contains(a.target)))throw new IllegalArgumentException("请先解锁："+a.name);
            if(!removed.contains(a.name)&&!a.parent.isEmpty()&&structures.contains(a.parent))throw new IllegalArgumentException("请先解绑子对象："+a.name);
        }
        p.s.tracks.removeIf(a->removed.contains(a.name));
        for(Track a:p.s.tracks)if(removed.contains(a.target))a.target="";
        clearSingletons();chosen.clear();p.selected.clear();
        p.row=Math.min(p.row,p.s.tracks.size()-1);reveal();p.locate(p.t);
        p.message="已删除 "+targets.size()+" 个对象 · Ctrl+Z 撤销";
    }
    void press(EditorViewport.Hit hit,double x,double y){
        if(hit==null||hit.track()==null){chosen.clear();p.message="点击场景中的素材";return;}
        select(hit.track(),true,false);p.picks++;pressed=hit;startX=x;startY=y;
    }
    private final Quaternionf accumulated=new Quaternionf();
    private Vector3f previous;
    private Vector3f ball(double x,double y){
        float radius=Math.max(45,Math.min(p.w,p.h)*.18f);
        float u=(float)(startX-x)/radius,v=(float)(startY-y)/radius;
        return new Vector3f(u,v,-(float)Math.sqrt(Math.max(0,1-u*u-v*v))).normalize();
    }
    private void begin(){
        if(p.track().kind.equals("camera")&&p.tool==SCALE)throw new IllegalArgumentException("请选择移动或旋转工具");
        accumulated.identity();previous=ball(startX,startY);
        before=p.journal.state();toggleOnRelease=null;
        if(copy){
            var source=p.track();var originals=List.copyOf(chosen);
            var copies=ObjectCopies.duplicate(p.s,originals,linked);
            chosen.clear();for(var a:originals)chosen.add(copies.get(a));
            focus(copies.get(source),true);
        }
        transform=new ObjectTransform(p.s,chosen,p.t,copy||p.auto);
    }
    void drag(double x,double y){
        if(x<0||x>=p.w||y<0||y>=p.h)return;
        if(before==null&&Math.hypot(x-startX,y-startY)<3)return;
        try{
            if(before==null)begin();
            var delta=new Vector3f();var rotation=new Quaternionf();float scale=1;
            boolean snap=Screen.hasControlDown();
            if(copy){
                delta=EditorViewport.dragVector(pressed.point(),startX*p.ui/p.width,startY*p.ui/p.height,x*p.ui/p.width,y*p.ui/p.height).toVector3f();
                if(snap)delta.mul(4).round().mul(.25f);
            }else if(p.tool==FREE_MOVE){
                var hit=p.trace(x,y,chosen);
                if(hit==null){p.message="未命中表面，保持当前位置";return;}
                Vec3 pos=material(p.track())?EditorViewport.placement(p.s,p.track(),hit,snap):hit.point();
                var world=p.s.worldKey(p.track(),p.t);
                delta=pos.subtract(world.x,world.y,world.z).toVector3f().add(surfaceDelta);surfaceDelta.set(delta);
            }else{
                float d=(float)(x-startX)*.02f;
                if(p.tool==MOVE){
                    var step=EditorViewport.dragVector(pressed.point(),startX*p.ui/p.width,startY*p.ui/p.height,x*p.ui/p.width,y*p.ui/p.height);
                    var dir=StageView.direction(p.axis);
                    var projected=dir.rotate(net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().rotation().conjugate(new Quaternionf()));
                    float lengthSq=projected.x*projected.x+projected.y*projected.y;
                    d=lengthSq<.025f?(float)(startY-y)*.02f:step.toVector3f().get(StageView.worldAxis(p.axis))/lengthSq;
                }
                if(snap)d=Math.round(d*4)*.25f;
                if(p.tool==SCALE)scale=Math.max(.01f,1+d);
                else if(p.tool==ROTATE){
                    var next=ball(x,y);
                    var view=EditorViewport.cameraKey().rotation();
                    var step=new Quaternionf(view).mul(new Quaternionf().rotationTo(previous,next)).mul(view.conjugate());
                    rotation.set(accumulated.premul(step).normalize());previous=next;
                }
                else delta.setComponent(StageView.worldAxis(p.axis),d);
            }
            if(copy)transform.offsetCopies(delta);
            else {
                var axes=new Vector3f(1);
                if(p.tool==SCALE&&p.scaleMode!=0){
                    String mask=SCALES[p.scaleMode];
                    for(int i=0;i<3;i++)if(mask.contains(AXES[i]))axes.setComponent(StageView.worldAxis(i),scale);
                    scale=1;
                }
                transform.apply(delta,rotation,scale,axes);
            }
            Playback.invalidateBake();p.locate(p.t);
        }catch(Exception ex){cancel();p.error(ex);}
    }
    private final Vector3f surfaceDelta=new Vector3f();
    private void clearGesture(){pressed=null;before=null;transform=null;toggleOnRelease=null;surfaceDelta.zero();}
    void cancel(){
        var snapshot=before;clearGesture();menu.clear();
        if(snapshot!=null)p.journal.restore(snapshot);
    }
    void release(){
        if(before==null){if(toggleOnRelease!=null)deselect(toggleOnRelease);clearGesture();return;}
        try{p.journal.commit(before);if(copy)p.message="已"+status()+" "+chosen.size()+" 个素材 · Ctrl+Z 撤销";}
        catch(Exception ex){p.journal.restore(before);p.error(ex);}
        clearGesture();
    }
}
