package com.thedims.snowgirl.creator;

import net.minecraft.client.gui.screens.Screen;
import java.awt.Shape;
import java.util.List;
import java.util.Locale;

final class FontSettingsScreen extends LibraryScreen {
    private final Screen parent;
    private StudioFont.Settings draft=StudioFont.settings();
    private List<String> families=StudioFont.FAMILIES;
    private TextField search;
    private int scroll;
    private String message="";
    private static final int ROW=43,ROWS=10;

    FontSettingsScreen(Screen parent){
        super("字体设置");this.parent=parent;
        reveal();
    }
    @Override boolean nightMode(){return parent instanceof Studio?Studio.dark:Home.dark;}
    @Override protected void init(){
        super.init();
        if(search==null){
            search=new TextField("搜索字体","",80);
            search.setResponder(value->{
                String term=value.strip().toLowerCase(Locale.ROOT);
                families=StudioFont.FAMILIES.stream().filter(s->s.toLowerCase(Locale.ROOT).contains(term)).toList();
                scroll=0;resetHits();
            });
        }
    }
    private void reveal(){scroll=Math.clamp(families.indexOf(draft.family())-ROWS/2,0,Math.max(0,families.size()-ROWS));}
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override void error(String reason){message="保存失败："+reason;invalidate();}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        scroll=Math.clamp(scroll-(int)Math.signum(vertical)*3,0,Math.max(0,families.size()-ROWS));
        resetHits();return true;
    }
    private void scale(int delta){draft=new StudioFont.Settings(draft.family(),draft.percent()+delta,draft.bold());}
    private void weight(int x,int y,boolean bold){
        action(x,y,112,44,null,bold?"粗体":"常规",draft.bold()==bold,()->draft=new StudioFont.Settings(draft.family(),draft.percent(),bold));
    }
    private void sample(String value,int x,int y,float size,boolean heading){
        g.setFont(draft.face(size,heading));g.setColor(heading?ink:mid);
        var fm=g.getFontMetrics();g.drawString(value,x,y+(fm.getAscent()-fm.getDescent())/2);
    }
    @Override void paint(){
        int x=(W-990)/2,y=(H-730)/2,right=x+990,controls=x+436;
        text("字体设置",x,y+31,31,ink,true);
        text("应用到首页、新建工程和编辑器",x+190,y+34,17,subtle,false);
        surface(x,y+88,410,566,19,edge);
        search.draw(x+20,y+108,370,48,46,"搜索系统字体");icon("search",x+44,y+132,20,subtle);
        int top=y+173;
        if(families.isEmpty())centered("没有匹配的字体",x+205,top+99,18,subtle,false);
        for(int i=0;i<ROWS&&i+scroll<families.size();i++){
            String name=families.get(i+scroll);int row=top+i*ROW;
            boolean selected=name.equals(draft.family());
            boolean hot=hit(x+16,row,372,ROW,()->draft=new StudioFont.Settings(name,draft.percent(),draft.bold()));
            if(selected||hot)rect(x+16,row,372,ROW-2,9,selected?soft:hover(card,background));
            label(name,x+32,row+20,312,17,selected?blue:ink,selected);
            if(selected)icon("check",x+363,row+20,18,blue);
        }
        scrollBar(x+397,top,top+ROWS*ROW,scroll*ROW,(families.size()-ROWS)*ROW);
        text("共 "+families.size()+" 种字体",x+29,y+627,15,subtle,false);
        surface(controls,y+88,554,566,19,edge);
        int left=controls+32;
        text("字号比例",left,y+152,19,ink,true);
        action(right-272,y+130,56,44,null,"−",false,()->scale(-5));
        centered(draft.percent()+"%",right-152,y+152,20,blue,true);
        action(right-88,y+130,56,44,null,"+",false,()->scale(5));
        line(left,y+200,right-32,y+200,edge);
        text("字重",left,y+248,19,ink,true);
        weight(right-272,y+226,false);weight(right-144,y+226,true);
        line(left,y+298,right-32,y+298,edge);
        text("预览",left,y+341,19,ink,true);
        label(draft.family(),left+82,y+341,400,17,subtle,false);
        rect(left,y+380,490,234,15,background);
        Shape old=g.getClip();g.clipRect(left+16,y+388,458,218);
        sample("雪羽工作室",left+28,y+439,27,true);
        sample("新建工程   时间轴   镜头与关键帧",left+28,y+500,19,false);
        sample("Snow Studio   Aa 0123456789",left+28,y+554,18,false);
        g.setClip(old);
        action(x,y+681,142,46,null,"恢复默认",false,()->{draft=StudioFont.DEFAULT;search.setValue("");reveal();message="";});
        label(message,x+165,y+704,495,16,red,false);
        action(right-280,y+681,126,46,null,"取消",false,this::onClose);
        action(right-138,y+681,138,46,null,"应用",true,()->{StudioFont.apply(draft);onClose();});
    }
}
