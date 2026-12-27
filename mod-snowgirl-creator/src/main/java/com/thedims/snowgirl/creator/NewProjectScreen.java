package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Scene;
import net.minecraft.resources.ResourceLocation;

import java.awt.Color;
import java.awt.Shape;
import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;

final class NewProjectScreen extends LibraryScreen {
    private enum Mode { TEMPLATE, LOCATION, SOURCE }
    private record Card(String label, Path path, boolean folder) {}
    private static final Card TUTORIAL=new Card("新手教程",null,false);
    private boolean tutorial(){return mode==Mode.TEMPLATE&&cards.get(selected)==TUTORIAL;}
    private final Home parent;
    private final Path root=Projects.root().toAbsolutePath().normalize();
    private final Path packs=root.resolve("packs"), templates=root.resolve(".templates");
    private final List<Card> cards=new ArrayList<>();
    private Path dir,browse,selectedTemplate;
    private Mode mode=Mode.TEMPLATE;
    private TextField name;
    private boolean busy,dragging;
    private int left=351,top=462,bottom=827,scroll,savedScroll,selected,dragOffset;
    private int scrollbarTop=464,scrollbarBottom=823;
    private int maximum;
    private String message="";

    NewProjectScreen(Home parent,Path dir,boolean dark){
        super("新建工程");
        this.parent=parent;
        this.dir=dir.toAbsolutePath().normalize();
    }

    @Override protected void init(){
        super.init();
        left=(W-898)/2;
        top=462-compactOffset();
        bottom=Math.min(H-176,827);
        scrollbarTop=top+2;scrollbarBottom=bottom-4;
        String value=name==null?"":name.getValue();
        name=new TextField("工程名称",value,48);
        name.setResponder(text->{message="";invalidate();});
        if(cards.isEmpty()&&mode==Mode.TEMPLATE)loadTemplates();
        focus(tutorial()?null:name);
        layoutScroll();
    }

    private int columns(){return mode==Mode.TEMPLATE?2:1;}
    private int cellW(){return mode==Mode.TEMPLATE?438:Math.max(1,898-14);}
    private int rowH(){return mode==Mode.TEMPLATE?127:58;}
    private void layoutScroll(){
        int content=((cards.size()+columns()-1)/columns())*rowH()-18;
        maximum=Math.max(0,content-(bottom-top));
        scroll=Math.clamp(scroll,0,maximum);
    }
    private int thumb(){int h=scrollbarBottom-scrollbarTop;return maximum<=0?h:Math.max(24,h*h/(h+maximum));}
    private int thumbY(){int range=scrollbarBottom-scrollbarTop-thumb();return scrollbarTop+(maximum==0?0:range*scroll/maximum);}
    private String location(Path path){
        Path base=path.startsWith(packs)?packs:root;
        return (base==packs?"资源包":"本地")+(base.equals(path)?"":" / "+base.relativize(path).toString().replace("\\"," / "));
    }
    private int compactOffset(){return Math.min(90,Math.max(0,1000-H)/2);}
    private int titleY(){return 169-compactOffset()/2;}
    private int templateLabelY(){return 426-compactOffset();}

    @Override void error(String reason){message=reason;invalidate();}

    @Override void paint(){
        rect(0,0,W,98,0,panel);line(0,98,W,98,edge);brand(31,51);line(240,34,240,67,stroke);
        boolean back=hit(269,32,138,38,()->minecraft.setScreen(parent));
        icon("back",279,51,22,back?hover(mid,blue):mid);text("返回工程库",302,51,17,back?blue:mid,false);
        boolean switchTheme=hit(W-74,31,34,40,this::theme);
        icon(dark?"sun":"moon",W-57,51,23,switchTheme?hover(mid,blue):mid);

        String title=switch(mode){case TEMPLATE->"新建工程";case LOCATION->"选择保存位置";case SOURCE->"选择源工程";};
        centered(title,W/2,titleY(),35,ink,true);
        int fy=263-compactOffset(),fx=left,fw=898;
        if(tutorial()){
            rect(fx,fy-27,fw,130,17,soft);
            var image=resource("tutorial");
            if(image!=null)picture(image,fx+16,fy-11,160,98,12);
            text("雪羽学院",fx+204,fy+17,24,ink,true);
            text("在独立练习中学习，进度自动保存。无需填写工程名称。",fx+204,fy+61,17,mid,false);
        }else{
            String path=location(mode==Mode.TEMPLATE?dir:browse);
            drawInputRow(fy,"保存位置");
            boolean locationHit=hit(fx+121,fy-27,fw-121,54,()->{message="";openFolder(dir,Mode.LOCATION);});
            icon("cube",fx+151,fy,21,mid);
            label(path,fx+173,fy,fw-220,17.5f,ink,false);
            icon("folder",fx+fw-18,fy,21,locationHit?blue:mid);
            int ny=339-compactOffset();drawInputRow(ny,"工程名称");text("*",fx+80,ny,19,new Color(0xe85553),true);
            name.draw(fx+121,ny-27,fw-121,54,24,"请输入工程名称");
        }

        int ly=templateLabelY();
        String section=switch(mode){case TEMPLATE->"选择模板";case LOCATION->"选择保存目录";case SOURCE->"选择已有工程";};
        text(section,fx,ly,19,ink,true);
        boolean sectionHit=hit(fx,ly-15,220,30,()->{
            if(mode!=Mode.TEMPLATE){message="";loadTemplates();}
            else{scroll=selected/2*rowH();layoutScroll();}
        });
        icon("down",fx+measure(section,19,true)+22,ly,18,sectionHit?blue:mid);

        int cw=cellW();
        Shape old=g.getClip();g.clipRect(fx-8,top-2,fw+16,bottom-top+4);
        for(int i=scroll/rowH()*columns();i<cards.size();i++){
            final int index=i;
            int x=fx+i%columns()*(cw+22),y=top+i/columns()*rowH()-scroll;
            if(y>=bottom)break;
            Card card=cards.get(i);boolean customAdd=mode==Mode.TEMPLATE&&i==cards.size()-1;
            boolean active=mode==Mode.TEMPLATE&&i==selected;
            boolean hot=hit(x,y,cw,rowH()-18,()->choose(index));
            surface(x,y,cw,rowH()-18,16,active?primary:hot?hover(edge,blue):edge);
            if(active)rect(x,y,cw,109,16,null,primary,2);
            if(mode==Mode.TEMPLATE){
                if(customAdd){rect(x+16,y+15,110,79,10,soft);icon("plus",x+71,y+54.5,32,blue);}
                else if(i==3){rect(x+16,y+15,110,79,10,background);icon("page",x+71,y+54.5,32,subtle);}
                else if(card.path!=null){
                    try{cover(Projects.id(card.path),x+16,y+15,110,79);}catch(IOException ex){cover(null,x+16,y+15,110,79);}
                }else{
                    String asset=i==0?"story":i==1?"motion":"tutorial";
                    var image=resource(asset);
                    if(image!=null)picture(image,x+16,y+15,110,79,10);
                    else{rect(x+16,y+15,110,79,10,soft);icon("page",x+71,y+54.5,32,subtle);}
                }
                String desc=switch(i){case 0->"角色与场景对白";case 1->"物体运动与镜头跟随";case 2->"跟随引导，学习基础操作";case 3->"从空白场景开始创作";default->customAdd?"":"自定义模板";};
                label(card.label,x+147,y+(desc.isEmpty()?55:37),cw-201,19,customAdd?blue:ink,true);
                if(!desc.isEmpty())text(desc,x+147,y+72,15.7f,subtle,false);
                if(active){rect(x+cw-43,y+42.5,24,24,12,primary);icon("check",x+cw-31,y+54.5,16,WHITE);}
            }else{
                boolean folder=card.folder;
                if(folder){icon("folder",x+20,y+(rowH()-18)/2d,23,mid);}else icon("page",x+20,y+(rowH()-18)/2d,23,mid);
                label(card.label,x+48,y+(rowH()-18)/2, cw-72,17,ink,false);
            }
        }
        g.setClip(old);
        if(maximum>0){
            hit(fx+fw+10,scrollbarTop,19,scrollbarBottom-scrollbarTop,()->{
                int thumbTop=thumbY();
                dragOffset=my>=thumbTop&&my<thumbTop+thumb()?my-thumbTop:thumb()/2;
                dragging=true;dragScroll(my);
            });
            rect(fx+fw+17,scrollbarTop,5,scrollbarBottom-scrollbarTop,2.5,edge);
            rect(fx+fw+17,thumbY(),5,thumb(),2.5,dark?new Color(0x52565f):new Color(0xc6cbd4));
        }

        String action=switch(mode){case TEMPLATE->tutorial()?"开始学习":"开始摇滚吧";case SOURCE->"取消选择";case LOCATION->"保存到此目录";};
        boolean mainHot=hit(W/2-238,H-117,476,66,()->{
            if(busy)return;
            message="";
            if(mode==Mode.TEMPLATE)submit();
            else if(mode==Mode.LOCATION&&browse.equals(packs))message="请先选择一个资源包";
            else{if(mode==Mode.LOCATION)dir=browse;loadTemplates();}
        });
        rect(W/2-238,H-117,476,66,33,mainHot?hover(primary,blue):primary);
        centered(action,W/2,H-84,23,WHITE,true);
        if(!message.isEmpty())label(message,Math.max(20,(W-Math.min(measure(message,16,false),898))/2),Math.min(H-145,bottom+27),Math.min(898,W-40),16,red,false);
    }
    private void drawInputRow(int y,String label){
        text(label,left,y,18,ink,true);rect(left+121,y-27,898-121,54,12,field,stroke,1.2);
    }
    private void choose(int i){
        if(busy)return;
        message="";Card card=cards.get(i);
        if(mode==Mode.TEMPLATE){
            if(i==cards.size()-1){openFolder(dir,Mode.SOURCE);return;}
            selected=i;selectedTemplate=card.path;
        }else if(card.folder)openFolder(card.path,mode);
        else addTemplate(card.path);
        invalidate();
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        int px=pageX(x),py=pageY(y);
        if(px<left||px>left+923||py<top||py>=bottom)return false;
        scroll-=(int)Math.round(vertical*rowH());layoutScroll();invalidate();return true;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(!dragging)return super.mouseDragged(x,y,button,dx,dy);
        dragScroll(pageY(y));return true;
    }
    private void dragScroll(int y){
        int range=scrollbarBottom-scrollbarTop-thumb();
        scroll=(int)((y-scrollbarTop-dragOffset)*maximum/(double)Math.max(1,range));
        layoutScroll();invalidate();
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(mode==Mode.TEMPLATE&&(key==257||key==335)){
            if(!busy)submit();
            return true;
        }
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean mouseReleased(double x,double y,int button){dragging=false;return super.mouseReleased(x,y,button);}
    @Override public void onClose(){
        if(mode==Mode.TEMPLATE)minecraft.setScreen(parent);
        else{message="";loadTemplates();invalidate();}
    }

    private static String basename(Path file){String s=file.getFileName().toString();return s.substring(0,s.length()-5);}
    private void loadTemplates(){
        if(selected>=4)selected=0;
        mode=Mode.TEMPLATE;cards.clear();
        cards.add(new Card("故事模式对话",null,false));
        cards.add(new Card("基础运动",null,false));
        cards.add(TUTORIAL);
        cards.add(new Card("空白工程",null,false));
        try{
            for(Path file:Projects.files(templates).stream().sorted().toList()){
                if(file.equals(selectedTemplate))selected=cards.size();
                cards.add(new Card(basename(file),file,false));
            }
        }catch(IOException ex){message="读取模板失败："+ex.getMessage();}
        if(selected>=cards.size())selected=0;
        cards.add(new Card("添加自定义模板",null,false));scroll=savedScroll;layoutScroll();invalidate();
    }
    private boolean allowed(Path path){
        return path.startsWith(root)&&!path.startsWith(root.resolve("academy"))&&!path.startsWith(templates)&&!path.startsWith(root.resolve("trash"))
            &&!path.startsWith(root.resolve("recovery"))&&!path.startsWith(root.resolve("assets-pack"));
    }
    private void openFolder(Path path,Mode next){
        try{
            if(!allowed(path))throw new IOException("请选择本地或资源包目录");
            List<Path> files=Projects.files(path);List<Card> entries=new ArrayList<>();
            if(!path.equals(root))entries.add(new Card("..  上一级",path.getParent(),true));
            if(Files.isDirectory(path))try(var folders=Files.list(path)){
                for(Path child:folders.filter(p->Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS)&&allowed(p))
                        .filter(p->!p.getFileName().toString().startsWith(".")).sorted().toList())
                    entries.add(new Card(child.equals(packs)?"资源包":child.getFileName().toString(),child,true));
            }
            if(next==Mode.SOURCE&&!path.equals(packs))for(Path file:files.stream().sorted().toList())entries.add(new Card(basename(file),file,false));
            if(mode==Mode.TEMPLATE)savedScroll=scroll;
            browse=path;mode=next;scroll=0;cards.clear();cards.addAll(entries);
            if(entries.isEmpty())message="当前目录为空";
            layoutScroll();invalidate();
        }catch(IOException|java.io.UncheckedIOException ex){message="无法打开目录："+ex.getMessage();invalidate();}
    }
    private void addTemplate(Path source){
        try{
            Path target=templates.resolve(source.getFileName());
            if(Files.exists(target))throw new IOException("已有同名模板，请选择其他工程");
            Projects.create(target,checkedCopy(Projects.read(source)));
            ProjectPreviews.copy(Projects.id(source),Projects.id(target));
            selectedTemplate=target;loadTemplates();scroll=selected/2*rowH();layoutScroll();
        }catch(IOException|RuntimeException ex){message="添加模板失败："+ex.getMessage();invalidate();}
    }
    private static Scene story(){
        Scene scene=Home.template(false);scene.length=180;
        for(int side:new int[]{-1,1}){
            Scene.Track actor=new Scene.Track();actor.kind="entity";actor.objectKind="entity";
            actor.name=side<0?"村民":"旅商";actor.id=side<0?"minecraft:villager":"minecraft:wandering_trader";
            Scene.Key key=new Scene.Key();key.x=side*0.9f;key.z=4;key.yaw=side*115;actor.put(key);scene.tracks.add(actor);
        }
        scene.cues.add(new Scene.Cue(0,55,"text","村民：你从雪山那边来吗？"));
        scene.cues.add(new Scene.Cue(60,55,"text","旅商：是啊，山口开满了蓝花。"));
        scene.cues.add(new Scene.Cue(120,55,"text","村民：明早带我去看看吧！"));
        return scene;
    }
    private Scene example()throws IOException{
        return switch(selected){
            case 0->story();case 1->Home.template(true);
            case 3->Home.template(false);default->Projects.read(cards.get(selected).path);
        };
    }
    private Scene checkedCopy(Scene scene)throws IOException{
        Scene copy=Scene.JSON.fromJson(Scene.JSON.toJson(scene),Scene.class).check();
        for(Scene.Track track:copy.tracks){
            if("geo".equals(track.kind)||"glb".equals(track.kind)||track.id!=null&&track.id.startsWith("snowgirl_local:"))checkAsset(track.id);
            if(track.texture!=null&&!track.texture.isEmpty())checkAsset(track.texture);
        }
        return copy;
    }
    private void checkAsset(String value)throws IOException{
        ResourceLocation id=ResourceLocation.tryParse(value);
        if(id==null||minecraft.getResourceManager().getResource(id).isEmpty())throw new IOException("缺少素材："+value);
    }
    private void submit(){
        if(tutorial()){minecraft.setScreen(new Academy(this));return;}
        String value=name.getValue();
        if(!Home.validName(value)){message=value.isBlank()?"请填写项目名称":"名称限 1–48 位汉字、字母、数字、_ 或 -，避开系统保留名";focus(name);return;}
        busy=true;boolean created=false;
        try{
            if(!allowed(dir)||dir.equals(packs)||(!dir.equals(root)&&!Files.isDirectory(dir)))throw new IOException("请重新选择保存位置");
            if(Files.exists(dir)&&!Files.isWritable(dir))throw new IOException("所选目录不可写");
            Path file=dir.resolve(value+".json");Scene scene=checkedCopy(example());
            Projects.create(file,scene);created=true;Projects.select(file);
            minecraft.setScreen(new Studio(scene,value,true));
        }catch(IOException|RuntimeException ex){message=(created?"已保存，请从工程库打开：":"创建失败：")+ex.getMessage();busy=false;invalidate();}
    }
}
