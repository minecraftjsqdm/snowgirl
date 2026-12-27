package com.thedims.snowgirl.creator;

import com.thedims.snowgirl.Scene;
import com.thedims.snowgirl.Scene.Key;
import com.thedims.snowgirl.Scene.Track;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import java.awt.Color;
import java.awt.Shape;
import java.io.IOException;
import java.nio.file.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

public final class Home extends LibraryScreen {
    private static final Pattern NAME=Pattern.compile("(?!(?i:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])$)[\\p{IsHan}A-Za-z0-9_-]{1,48}");
    static boolean validName(String name){return name!=null&&NAME.matcher(name).matches();}
    static void logo(GuiGraphics g,int x,int y,int size){StudioFont.logo(g,x,y,size);}
    static Path root(){return Projects.root();}
    static Scene template(boolean simple){
        Scene scene=new Scene();Track camera=new Track();Key eye=new Key();eye.y=1.6f;camera.put(eye);scene.tracks.add(camera);
        if(simple){
            scene.length=100;Track ice=new Track();ice.kind="block";ice.name="蓝冰";ice.id="minecraft:blue_ice";
            for(long t:new long[]{0,50,100}){Key k=new Key();k.t=t;k.z=4;k.y=t==50?2.1f:0.6f;k.yaw=t*1.8f;ice.put(k);}
            scene.tracks.add(ice);
        }
        return scene;
    }
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("yyyy.MM.dd").withZone(ZoneId.systemDefault());
    private static final Set<String> INTERNAL=Set.of("academy","packs","recovery","trash","assets-pack","movies","templates",".templates","exports","cache","thumbnails");
    private static final String[] SORT={"最近编辑","创建时间","工程名称","工程时长"};
    private static Path directory;
    private static String query="";
    private static int sort,scroll,treeScroll;
    private static final Set<Path> expanded=new HashSet<>();
    private final Path packs=root().resolve("packs"),trash=root().resolve("trash"),autos=root().resolve("recovery");
    private record Card(Path file,String name,long edited,long created,String id,long ticks,String duration,List<Features.Row> features,String error){}
    private record Node(Path path,String label,int depth,boolean branch){}
    private final Map<Path,Card> cache=new HashMap<>();
    private final List<Card> cards=new ArrayList<>(),visible=new ArrayList<>();
    private final List<Node> tree=new ArrayList<>();
    private final Set<Path> selection=new LinkedHashSet<>();
    private boolean batch,sorting;
    private Path active,lastClick,previousCard;
    private long clickedAt;
    private int side=250,treeTop=268,treeEnd,maxScroll,maxTree,gridTop=121,gridBottom,toolbarX,sortWidth=151,drag=-1,dragOffset;
    private String notice="",question="",problem="",hint="";
    private TextField search,input;
    private interface Submit {void accept(String value)throws Exception;}
    private Submit submit;
    private List<String> details=List.of();
    private int detailScroll;

    public Home(){
        super("雪羽工作室");
        if(directory==null){directory=root();expanded.add(root());expanded.add(packs);}
    }
    @Override protected void init(){
        super.init();side=250;gridBottom=H-104;treeEnd=H-234;
        search=new TextField("搜索工程",query,256);
        search.setResponder(value->{query=value;scroll=0;active=lastClick=null;filter();invalidate();});
        if(input!=null){input=new TextField(hint,input.getValue(),256);focus(input);}
        refresh();
    }
    @Override public void onClose(){if(StudioWorld.managed())StudioWorld.exit(null);else minecraft.setScreen(minecraft.level==null?new TitleScreen():null);}
    private boolean writable(){return !directory.equals(trash)&&!directory.equals(autos)&&!directory.equals(packs);}
    @Override void error(String reason){notice=reason;invalidate();}
    private static String base(Path path){String n=path.getFileName().toString();return n.substring(0,n.length()-5);}
    private static String reason(Exception e){return Objects.toString(e.getMessage(),e.getClass().getSimpleName());}
    private Card summary(Path file){
        long modified=file.toFile().lastModified();Card old=cache.get(file);
        if(old!=null&&old.edited==modified&&old.error.isEmpty())return old;
        try{
            Scene scene=Projects.read(file);long seconds=scene.length/20;
            String duration=seconds>=3600?String.format(Locale.ROOT,"%02d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60):String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60);
            return new Card(file,base(file),modified,Projects.created(file),Projects.id(file),scene.length,duration,Features.rows(file,scene),"");
        }catch(Exception e){return new Card(file,base(file),modified,0,"—",0,"读取失败",List.of(),reason(e));}
    }
    private List<Path> folders(Path parent)throws IOException{
        if(!Files.isDirectory(parent,NOFOLLOW_LINKS))return List.of();
        try(var stream=Files.list(parent)){
            return stream.filter(p->Files.isDirectory(p,NOFOLLOW_LINKS)&&!p.getFileName().toString().startsWith("."))
                    .filter(p->!parent.equals(root())||!INTERNAL.contains(p.getFileName().toString().toLowerCase(Locale.ROOT))).sorted().toList();
        }
    }
    private void children(Path parent,int depth)throws IOException{
        if(!expanded.contains(parent))return;
        for(Path p:folders(parent)){
            boolean branch=!folders(p).isEmpty();tree.add(new Node(p,p.getFileName().toString(),depth,branch));
            if(branch)children(p,depth+1);
        }
    }
    private void refresh(){
        resetHits();lastClick=null;cards.clear();tree.clear();
        if(writable()&&!Files.isDirectory(directory,NOFOLLOW_LINKS))directory=root();
        try{
            for(Path p:folders(root()))tree.add(new Node(p,p.getFileName().toString(),0,!folders(p).isEmpty()));
            List<Node> local=List.copyOf(tree);tree.clear();
            for(Node n:local){tree.add(n);if(n.branch)children(n.path,1);}
            tree.add(new Node(packs,"资源包",0,true));children(packs,1);
        }catch(Exception e){notice=reason(e);}
        try{
            if(directory.equals(autos)&&Files.isDirectory(autos,NOFOLLOW_LINKS)){
                try(var dirs=Files.walk(autos)){
                    for(Path d:dirs.filter(p->Files.isDirectory(p,NOFOLLOW_LINKS)).toList())for(Path f:Projects.files(d))cards.add(summary(f));
                }
            }else if(!directory.equals(packs))for(Path f:Projects.files(directory))cards.add(summary(f));
        }catch(Exception e){notice=reason(e);}
        cache.clear();for(Card c:cards)cache.put(c.file,c);
        if(!cache.containsKey(active))active=null;
        selection.retainAll(cache.keySet());filter();
    }
    private void filter(){
        visible.clear();String term=query.strip().toLowerCase(Locale.ROOT);
        Comparator<Card> order=switch(sort){
            case 1->Comparator.comparingLong(Card::created).reversed();
            case 2->Comparator.comparing(Card::name,String.CASE_INSENSITIVE_ORDER);
            case 3->Comparator.comparingLong(Card::ticks).reversed();
            default->Comparator.comparingLong(Card::edited).reversed();
        };
        cards.stream().filter(c->(c.name+" "+c.id).toLowerCase(Locale.ROOT).contains(term)).sorted(order.thenComparing(Card::name)).forEach(visible::add);
        invalidate();
    }
    private void visit(Path path){
        directory=path;active=null;scroll=0;notice="";sorting=false;expanded.add(path);
        for(Path p=path.getParent();p!=null&&p.startsWith(root());p=p.getParent())expanded.add(p);
        refresh();
    }
    private Studio studio(Card c)throws IOException{
        Scene scene=Projects.read(c.file);boolean recover=c.file.startsWith(autos);
        Path target=Projects.main(c.file);
        Projects.select(target);Studio studio=new Studio(scene,c.name,!recover);
        if(recover)studio.journal.restored();return studio;
    }
    private void open(Card c)throws IOException{if(c.file.startsWith(trash)){restore(c);return;}minecraft.setScreen(studio(c));}
    private void click(Card c)throws IOException{
        sorting=false;
        if(batch){if(writable()&&!selection.add(c.file))selection.remove(c.file);return;}
        long now=Util.getMillis();
        if(c.file.equals(lastClick)&&now-clickedAt<=300){lastClick=null;open(c);return;}
        previousCard=active;lastClick=active=c.file;clickedAt=now;
    }
    private static void nameCheck(String name)throws IOException{
        if(!validName(name))throw new IOException("名称限 1–48 位汉字、字母、数字、下划线或短横线，避开系统保留名");
    }
    private void folder(){
        Path parent=writable()?directory:root();
        ask("新建文件夹 · "+relative(parent),"文件夹名称","",value->{
            nameCheck(value);
            if(parent.equals(root())&&INTERNAL.contains(value.toLowerCase(Locale.ROOT)))throw new IOException("此名称由工作室保留");
            Path target=parent.resolve(value);checkDirectory(parent);Files.createDirectories(parent);Files.createDirectory(target);visit(target);
        });
    }
    private String relative(Path path){return path.equals(root())?"本地":root().relativize(path).toString().replace('\\','/');}
    private void checkDirectory(Path path)throws IOException{
        if(!path.startsWith(root())||!path.normalize().equals(path)||Files.isSymbolicLink(root()))throw new IOException("目录无效");
        Path current=root();
        for(Path part:root().relativize(path)){
            current=current.resolve(part);
            if(Files.isSymbolicLink(current)||Files.exists(current,NOFOLLOW_LINKS)&&!current.toRealPath().startsWith(root().toRealPath()))throw new IOException("目录包含外部链接");
        }
    }
    private void transfer(Card c,boolean copy,boolean rename){
        boolean bin=c.file.startsWith(trash);String prefix=rename||bin||directory.equals(root())?"":relative(directory)+"/";
        ask(rename?"重命名":bin?"还原到其他位置":copy?"复制工程":"移动工程",rename?"新工程名":"相对路径，如 packs/包名/文件夹/工程名",prefix+c.name+(copy&&c.name.length()<46?"_副本":""),value->{
            Path rel=Path.of(value);if(rel.isAbsolute()||rel.getRoot()!=null||!rel.normalize().equals(rel))throw new IOException("请填写相对路径");
            String name=rel.getFileName().toString();nameCheck(name);
            if(rename&&!value.equals(name))throw new IOException("请仅填写工程名");
            Path parent=rename?directory:root().resolve(rel).getParent();checkDirectory(parent);
            if(!parent.equals(root())){
                String first=root().relativize(parent).getName(0).toString().toLowerCase(Locale.ROOT);
                if(INTERNAL.contains(first)&&(!parent.startsWith(packs)||parent.equals(packs)))throw new IOException("请指定本地文件夹或资源包内的目录");
            }
            if(!Files.isDirectory(parent,NOFOLLOW_LINKS))throw new IOException("目标文件夹不存在，请先新建");
            Path dest=parent.resolve(name+".json");Projects.transfer(c.file,dest,copy);visit(parent);active=dest;notice="已完成："+name;
        });
    }
    private void restore(Card c){
        try{Projects.restore(c.file);refresh();notice="已还原："+c.name;}
        catch(IOException e){transfer(c,false,false);problem=reason(e)+"，请指定新的路径或名称";}
    }
    private void export(List<Path> files){
        if(files.isEmpty()){notice="请先选择工程";return;}
        ask("导出至资源包 · "+files.size()+" 个工程","资源包名称","Snowgirl_"+base(files.getFirst()),name->{notice=PackIO.export(files,name);batch=false;selection.clear();});
    }
    private void previewPack(String name)throws IOException{
        Path base=root().resolveSibling("resourcepacks");
        if(name.isBlank()||name.matches(".*[/:\\\\].*")||name.equals(".")||name.equals(".."))throw new IOException("请输入资源包名称");
        Path path=base.resolve(name);if(Files.notExists(path,NOFOLLOW_LINKS))path=base.resolve(name+".zip");
        List<String> entries;String pattern="assets/[a-z0-9_.-]+/cine/[a-z0-9_./-]+\\.json";
        if(Files.isDirectory(path,NOFOLLOW_LINKS)){
            Path dir=path;
            try(var paths=Files.walk(dir)){entries=paths.filter(p->Files.isRegularFile(p,NOFOLLOW_LINKS)).map(p->dir.relativize(p).toString().replace('\\','/')).filter(s->s.matches(pattern)).sorted().toList();}
        }else if(Files.isRegularFile(path,NOFOLLOW_LINKS)){
            try(ZipFile zip=new ZipFile(path.toFile())){entries=zip.stream().map(e->e.getName()).filter(s->s.matches(pattern)).sorted().toList();}
        }else throw new IOException("未找到资源包："+name);
        if(entries.isEmpty())throw new IOException("未找到可识别的雪羽工程");
        if(Files.exists(packs.resolve(name),NOFOLLOW_LINKS))throw new IOException("发现 "+entries.size()+" 个工程，已有同名工作副本");
        ask("确认导入 · "+entries.size()+" 个工程",null,null,ignored->{
            String report=PackIO.importPack(name);Path target=packs.resolve(name);if(Files.isDirectory(target,NOFOLLOW_LINKS))visit(target);notice=report;
        });details=entries;
    }
    private void ask(String title,String label,String value,Submit callback){
        question=title;hint=label;problem="";details=List.of();detailScroll=0;submit=callback;sorting=false;
        input=label==null?null:new TextField(label,value,256);focus(input);resetHits();
    }
    private void dismiss(){submit=null;input=null;focus(null);resetHits();}
    private void confirm(){
        Submit action=submit;
        try{action.accept(input==null?"":input.getValue().strip());if(action==submit)dismiss();}
        catch(Exception ex){problem=reason(ex);invalidate();}
    }
    private void nav(int y,String kind,String title,boolean chosen,Action task){
        boolean hot=hit(18,y-23,214,46,task);
        if(chosen||hot)rect(18,y-23,214,46,11,chosen?soft:hover(panel,background));
        Color color=chosen?blue:mid;icon(kind,43,y,22,color);text(title,66,y,18,chosen?blue:ink,chosen);
    }
    private void sidebar(){
        rect(0,0,side,H,0,panel);line(side,0,side,H,edge);brand(31,51);
        nav(144,"folder","本地工程",directory.equals(root()),()->visit(root()));
        nav(200,"history","自动保存",directory.equals(autos),()->visit(autos));
        line(30,245,220,245,edge);
        maxTree=Math.max(0,tree.size()*49-(treeEnd-treeTop));treeScroll=Math.clamp(treeScroll,0,maxTree);
        Shape old=g.getClip();g.clipRect(0,treeTop,side,treeEnd-treeTop);
        int y=treeTop+22-treeScroll;
        for(Node n:tree){
            if(y+23>=treeTop&&y-23<=treeEnd){
                boolean chosen=n.path.equals(directory);int x=43+Math.min(4,n.depth)*27;
                boolean hot=hit(18,y-23,214,46,()->visit(n.path));
                if(chosen||hot)rect(18,y-23,214,46,11,chosen?soft:hover(panel,background));
                if(n.depth>0)line(x-27,y-24,x-27,y+24,stroke);
                String kind=n.path.equals(packs)||n.path.startsWith(packs)&&n.depth==1?"cube":"folder";
                Color c=chosen?blue:mid;icon(kind,x,y,n.depth==0?22:19,c);
                label(n.label,x+23,y,side-x-(n.branch?54:32),n.depth==0?18:16.5f,chosen?blue:n.depth==0?ink:mid,chosen);
                if(n.branch){
                    icon(expanded.contains(n.path)?"down":"right",211,y,17,subtle);
                    hit(195,y-23,35,46,()->{if(!expanded.add(n.path))expanded.remove(n.path);refresh();});
                }
            }
            y+=49;
        }
        g.setClip(old);scrollBar(side-5,treeTop,treeEnd,treeScroll,maxTree);
        if(maxTree>0)hit(side-12,treeTop,12,treeEnd-treeTop,()->beginDrag(1));
        nav(H-191,"folderplus","新建文件夹",false,this::folder);
        nav(H-135,"trash","回收站",directory.equals(trash),()->visit(trash));
        line(30,H-91,220,H-91,edge);
        nav(H-49,dark?"sun":"moon","深色模式",false,this::theme);
        rect(175,H-60,41,22,11,dark?primary:new Color(0xd8dde5));rect(dark?196:178,H-57,17,17,8.5,WHITE);
    }
    private String heading(){return directory.equals(root())?"本地工程":directory.equals(trash)?"回收站":directory.equals(autos)?"自动保存":directory.equals(packs)?"资源包":directory.getFileName().toString();}
    private void tools(){
        int right=W-44;toolbarX=right-552;
        int button=toolbarX-116;
        label(heading(),side+44,64,button-side-58,33,ink,true);
        action(button,43,102,43,null,"字体设置",false,()->{sorting=false;minecraft.setScreen(new FontSettingsScreen(this));});
        boolean sortHot=hit(toolbarX,43,151,43,()->{sorting=!sorting;resetHits();});
        rect(toolbarX,43,151,43,11,sortHot?hover(card,soft):card,stroke,1.1);
        icon("sort",toolbarX+22,64.5,19,mid);text(SORT[sort],toolbarX+43,64.5,16,ink,false);
        icon("down",toolbarX+132,64.5,15,mid);
        action(toolbarX+165,43,220,43,"export",batch?"导出已选 ("+selection.size()+")":"批量导出至资源包",batch,()->{
            if(batch)export(List.copyOf(selection));else if(writable()){batch=true;active=null;notice="";}
            else notice="请在本地或资源包内选择工程";
        });
        action(toolbarX+399,43,153,43,batch?null:"import",batch?"取消选择":"导入资源包",false,()->{
            if(batch){batch=false;selection.clear();}else ask("导入资源包","resourcepacks 中的目录名或 ZIP 名","",this::previewPack);
        });
        int sx=W-409,sy=H-83;
        if(batch)action(side+44,sy,130,49,null,"全选当前",false,()->{for(Card c:visible)selection.add(c.file);});
        else if(!notice.isEmpty())label(notice,side+44,sy+25,Math.max(30,sx-side-62),16,subtle,false);
        search.draw(sx,sy,298,49,47,"搜索工程");icon("search",sx+26,sy+24.5,21,subtle);
        boolean hot=hit(W-96,sy-2,56,56,()->minecraft.setScreen(new NewProjectScreen(this,writable()?directory:root(),dark)));
        rect(W-96,sy-2,56,56,28,hot?hover(primary,blue):primary);icon("plus",W-68,sy+26,29,WHITE);
    }
    private int body(Card c){return 160+c.features.size()*33;}
    private int actions(Card c){return !c.file.equals(active)||batch?0:writable()?106:58;}
    private void card(Card c,int x,int y,int w){
        int h=body(c),extra=actions(c);boolean selected=batch?selection.contains(c.file):c.file.equals(active);
        boolean hot=hit(x,y,w,h,()->click(c));
        surface(x,y,w,h+extra,18,selected?blue:hot?hover(edge,stroke):edge);
        int tw=Math.min(146,(int)(w*.36)),tx=x+tw+41,room=x+w-tx-20;
        cover(c.id,x+20,y+20,tw,112);
        label(c.name,tx,y+33,room,22,ink,true);
        String date=c.created>0?DATE.format(Instant.ofEpochMilli(c.created)):"日期未知";
        String[] data={date,c.duration,"ID  "+c.id};String[] types={"calendar","clock","hash"};
        for(int i=0;i<3;i++){
            int cy=y+68+i*28;icon(types[i],tx+8,cy,16.5,subtle);
            label(data[i],tx+25,cy,room-25,16.5f,i==1&&!c.error.isEmpty()?red:subtle,false);
        }
        if(hot&&!c.error.isEmpty())tip(c.error);
        if(batch){rect(x+w-31,y+12,18,18,5,selected?primary:card,selected?primary:stroke,1);if(selected)icon("check",x+w-22,y+21,13,WHITE);}
        if(!c.features.isEmpty())line(x+21,y+152,x+w-21,y+152,edge);
        for(int i=0;i<c.features.size();i++){
            Features.Row row=c.features.get(i);int cy=y+179+i*33;icon(row.icon(),x+32,cy,19,mid);
            label(row.label(),x+54,cy,w-109-measure(row.value(),16,false),16.3f,mid,false);
            if(!row.value().isEmpty())text(row.value(),x+w-23-measure(row.value(),16,false),cy,16,subtle,false);
            if(mx>=x&&mx<x+w&&Math.abs(my-cy)<15)tip(row.detail());
        }
        if(extra==0)return;
        int ay=y+h+5;line(x+21,y+h,x+w-21,y+h,edge);
        if(directory.equals(autos))cardAction(x,ay,w,0,1,"恢复并打开",()->open(c));
        else if(directory.equals(trash)){
            cardAction(x,ay,w,0,3,"还原",()->restore(c));cardAction(x,ay,w,1,3,"另存还原",()->transfer(c,false,false));
            cardAction(x,ay,w,2,3,"永久删除",()->ask("永久删除「"+c.name+"」及其预览？",null,null,s->{Projects.purge(c.file);refresh();notice="已永久删除";}));
        }else{
            cardAction(x,ay,w,0,4,"复制",()->transfer(c,true,false));cardAction(x,ay,w,1,4,"移动",()->transfer(c,false,false));
            cardAction(x,ay,w,2,4,"改名",()->transfer(c,false,true));cardAction(x,ay,w,3,4,"删除",()->ask("移入回收站？ · "+c.name,null,null,s->{Projects.trash(c.file);refresh();notice="已移入回收站";}));
            cardAction(x,ay+47,w,0,3,"资源包",()->export(List.of(c.file)));cardAction(x,ay+47,w,1,3,"MP4",()->MovieExport.start(studio(c),false));
            cardAction(x,ay+47,w,2,3,"全景",()->MovieExport.start(studio(c),true));
        }
    }
    private void cardAction(int x,int y,int w,int index,int count,String title,Action task){
        int cell=(w-32)/count;action(x+16+cell*index,y,cell-6,38,null,title,false,task);
    }
    private void grid(){
        int gap=22,space=W-side-88,cols=Math.clamp((space+gap)/360,1,3),w=(space-(cols-1)*gap)/cols;
        int total=0;boolean keeping=Util.getMillis()-clickedAt<=300;
        for(int i=0;i<visible.size();i+=cols){
            int tallest=0;
            for(int j=0;j<cols&&i+j<visible.size();j++){
                Card c=visible.get(i+j);int h=body(c)+actions(c);
                if(keeping&&lastClick!=null&&c.file.equals(previousCard)&&actions(c)==0)h+=writable()?106:58;
                tallest=Math.max(tallest,h);
            }
            total+=tallest+gap;
        }
        maxScroll=Math.max(0,total-gap-(gridBottom-gridTop));scroll=Math.clamp(scroll,0,maxScroll);
        Shape old=g.getClip();g.clipRect(side+24,gridTop-10,W-side-48,gridBottom-gridTop+10);
        int offset=0;
        for(int i=0;i<visible.size();i+=cols){
            int tallest=0;
            for(int j=0;j<cols&&i+j<visible.size();j++){
                Card c=visible.get(i+j);int h=body(c)+actions(c),y=gridTop+offset-scroll;
                if(y+h>gridTop&&y<gridBottom)card(c,side+44+j*(w+gap),y,w);
                if(keeping&&lastClick!=null&&c.file.equals(previousCard)&&actions(c)==0)h+=writable()?106:58;
                tallest=Math.max(tallest,h);
            }
            offset+=tallest+gap;
        }
        if(visible.isEmpty()){
            String empty=!query.isBlank()?"未找到匹配的工程":directory.equals(autos)?"暂无自动保存副本":directory.equals(trash)?"回收站为空":directory.equals(packs)?"选择左侧资源包或导入资源包":"暂无工程 · 点击右下角新建";
            icon("folder",side+(W-side)/2d,H/2d-40,42,subtle);centered(empty,side+(W-side)/2d,H/2d+20,19,subtle,false);
        }
        g.setClip(old);scrollBar(W-17,gridTop,gridBottom,scroll,maxScroll);
        hit(W-26,gridTop,22,gridBottom-gridTop,()->beginDrag(0));
    }
    private void dropdown(){
        surface(toolbarX,95,151,184,12,stroke);
        hit(toolbarX,95,151,184,()->{});
        for(int i=0;i<SORT.length;i++){
            final int choice=i;int y=101+i*43;boolean hot=hit(toolbarX+5,y,141,40,()->{sort=choice;scroll=0;sorting=false;filter();resetHits();});
            if(hot||i==sort)rect(toolbarX+5,y,141,40,8,i==sort?soft:hover(card,soft));
            text(SORT[i],toolbarX+17,y+20,16,i==sort?blue:ink,false);
            if(i==sort)icon("check",toolbarX+126,y+20,16,blue);
        }
    }
    private void dialog(){
        blockHits();rect(0,0,W,H,0,new Color(0,0,0,dark?125:75));
        int w=Math.min(640,W-80),x=(W-w)/2,h=details.isEmpty()?290:390,y=(H-h)/2;
        surface(x,y,w,h,18,stroke);label(question,x+26,y+36,w-52,21,ink,true);
        if(input!=null){input.draw(x+25,y+70,w-50,51,16,hint);label(hint,x+26,y+147,w-52,15,subtle,false);}
        for(int i=0;i<5&&i+detailScroll<details.size();i++)label(details.get(i+detailScroll),x+26,y+86+i*38,w-62,16,mid,false);
        if(details.size()>5)scrollBar(x+w-18,y+65,y+269,detailScroll,details.size()-5);
        if(!problem.isEmpty())label(problem,x+26,y+h-94,w-52,15,red,false);
        action(x+w-254,y+h-67,105,42,null,"取消",false,this::dismiss);action(x+w-131,y+h-67,105,42,null,"确认",true,this::confirm);
    }
    @Override void paint(){
        sidebar();tools();grid();if(sorting)dropdown();if(submit!=null)dialog();
    }
    @Override void outside(){
        if(submit==null){active=null;lastClick=null;sorting=false;}invalidate();
    }
    private void beginDrag(int target){
        int top=target==0?gridTop:treeTop,bottom=target==0?gridBottom:treeEnd;
        int max=target==0?maxScroll:maxTree,offset=target==0?scroll:treeScroll,h=bottom-top,len=Math.max(24,h*h/(max+h));
        int thumb=top+(h-len)*offset/Math.max(1,max);
        drag=target;dragOffset=my>=thumb&&my<thumb+len?my-thumb:len/2;moveBar(my);
    }
    private void moveBar(int y){
        int top=drag==0?gridTop:treeTop,bottom=drag==0?gridBottom:treeEnd;
        int max=drag==0?maxScroll:maxTree,h=bottom-top,len=Math.max(24,h*h/(max+h));
        int next=Math.clamp((y-top-dragOffset)*max/Math.max(1,h-len),0,max);
        if(drag==0)scroll=next;else treeScroll=next;resetHits();
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(drag<0)return super.mouseDragged(x,y,button,dx,dy);moveBar(pageY(y));return true;
    }
    @Override public boolean mouseReleased(double x,double y,int button){drag=-1;return super.mouseReleased(x,y,button);}
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        lastClick=null;int amount=(int)Math.round(dy*65);
        if(submit!=null)detailScroll=Math.clamp(detailScroll-(int)Math.signum(dy),0,Math.max(0,details.size()-5));
        else if(pageX(x)<=side)treeScroll=Math.clamp(treeScroll-amount,0,maxTree);
        else scroll=Math.clamp(scroll-amount,0,maxScroll);
        resetHits();return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        invalidate();
        if(submit!=null){
            if(key==256)dismiss();else if(key==257||key==335)confirm();else if(input!=null)input.keyPressed(key,scan,mods);
            return true;
        }
        if(key==294){cache.clear();refresh();return true;}
        if(key==70&&hasControlDown()){focus(search);return true;}
        if(key==256){
            if(sorting){sorting=false;return true;}
            if(search.isFocused()){focus(null);return true;}
            if(batch){batch=false;selection.clear();return true;}
            if(active!=null){active=null;return true;}
        }
        return super.keyPressed(key,scan,mods);
    }
}
