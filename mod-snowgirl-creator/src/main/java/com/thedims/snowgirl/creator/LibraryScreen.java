package com.thedims.snowgirl.creator;

import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.List;

abstract class LibraryScreen extends Screen {
    static boolean dark=true;
    static final Color WHITE=Color.WHITE;
    Color background,panel,card,ink,mid,subtle,edge,stroke,blue,soft,primary,field,red;
    int W,H,mx,my;
    Graphics2D g;
    private static final ResourceLocation PAGE=ResourceLocation.fromNamespaceAndPath("snowgirl_creator","dynamic/library");
    private int fontRevision=-1;
    private final Map<String,Optional<BufferedImage>> pictures=new LinkedHashMap<>(64,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,Optional<BufferedImage>> entry){return size()>64;}
    };
    private long revision;
    private BufferedImage canvas;
    private AbstractTexture texture;
    private boolean dirty=true,blink;
    private int pointer=-1;
    private long hoverStart;
    private float fade;
    private String tooltip="";
    private final List<Hit> hits=new ArrayList<>();
    private TextField focused;
    private boolean selecting;

    interface Action {void run() throws Exception;}
    private record Hit(Rectangle bounds,Action action){}

    LibraryScreen(String title){super(Component.literal(title));}
    boolean nightMode(){return dark;}
    private Color tone(int light,int night){return new Color(nightMode()?night:light);}
    private void palette(){
        background=tone(0xf6f7f9,0x151619);panel=tone(0xffffff,0x1c1d21);card=tone(0xffffff,0x232429);
        ink=tone(0x202124,0xf3f4f6);mid=tone(0x515865,0xc8ccd5);subtle=tone(0x687384,0xa0a6b1);
        edge=tone(0xe9ebef,0x303238);stroke=tone(0xe1e5eb,0x393b42);blue=tone(0x326ff1,0x81abff);
        soft=tone(0xeaf1ff,0x253451);primary=tone(0x3978f6,0x447cee);field=tone(0xffffff,0x202126);
        red=tone(0xc63542,0xff9398);
    }
    void theme(){dark=!dark;palette();invalidate();}
    @Override protected void init(){
        font=StudioFont.current(minecraft);
        var window=minecraft.getWindow();
        int pw=window.getWidth(),ph=window.getHeight();
        double unit=Math.min(Math.min(pw/1100d,ph/800d),Math.max(pw/1720d,ph/1000d));
        W=(int)Math.round(pw/unit);H=(int)Math.round(ph/unit);
        double scale=Math.min(1,Math.min(3840d/pw,2400d/ph));
        int tw=(int)Math.round(pw*scale),th=(int)Math.round(ph*scale);
        if(canvas==null||canvas.getWidth()!=tw||canvas.getHeight()!=th){
            if(texture!=null)minecraft.getTextureManager().release(PAGE);
            canvas=new BufferedImage(tw,th,BufferedImage.TYPE_INT_ARGB);
            texture=new AbstractTexture(){
                @Override public void load(ResourceManager resources){
                    TextureUtil.prepareImage(getId(),tw,th);setFilter(true,false);invalidate();
                }
            };
            minecraft.getTextureManager().register(PAGE,texture);
        }
        palette();resetHits();
    }
    @Override public void removed(){
        if(texture!=null)minecraft.getTextureManager().release(PAGE);
        texture=null;canvas=null;pictures.clear();resetHits();
    }
    abstract void paint();
    abstract void error(String reason);
    void invalidate(){dirty=true;}
    void resetHits(){hits.clear();pointer=-1;invalidate();}
    void blockHits(){hits.clear();tooltip="";}
    int pageX(double x){return (int)(x*W/width);}
    int pageY(double y){return (int)(y*H/height);}
    private int at(int x,int y){
        for(int i=hits.size()-1;i>=0;i--)if(hits.get(i).bounds.contains(x,y))return i;
        return -1;
    }
    boolean hit(int x,int y,int w,int h,Action action){
        Rectangle area=new Rectangle(x,y,w,h);
        Rectangle clip=g.getClipBounds();if(clip!=null)area=area.intersection(clip);
        if(area.isEmpty())return false;
        hits.add(new Hit(area,action));return area.contains(mx,my);
    }
    Color hover(Color base,Color target){
        return new Color(Math.round(base.getRed()+(target.getRed()-base.getRed())*fade),
                Math.round(base.getGreen()+(target.getGreen()-base.getGreen())*fade),
                Math.round(base.getBlue()+(target.getBlue()-base.getBlue())*fade));
    }
    @Override public final void render(GuiGraphics gui,int mouseX,int mouseY,float delta){
        if(fontRevision!=StudioFont.revision()){fontRevision=StudioFont.revision();invalidate();}
        long now=Util.getMillis(),version=ProjectPreviews.revision();
        if(revision!=version){revision=version;pictures.clear();invalidate();}
        int x=pageX(mouseX),y=pageY(mouseY),target=at(x,y);
        if(x!=mx||y!=my)invalidate();
        if(target!=pointer){pointer=target;hoverStart=now;invalidate();}
        float next=target<0?0:UiMotion.ease(now-hoverStart,125);
        if(next!=fade){fade=next;invalidate();}
        boolean cursor=focused!=null&&now/530%2==0;
        if(cursor!=blink){blink=cursor;invalidate();}
        if(dirty){
            dirty=false;mx=x;my=y;hits.clear();tooltip="";
            int tw=canvas.getWidth(),th=canvas.getHeight();
            g=canvas.createGraphics();
            try{
                g.scale((double)tw/W,(double)th/H);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
                g.setColor(background);g.fillRect(0,0,W,H);paint();
                if(!tooltip.isEmpty())drawTip();
            }finally{g.dispose();g=null;}
            pointer=at(x,y);
            texture.bind();
            RenderSystem.pixelStore(GL11.GL_UNPACK_ROW_LENGTH,0);
            RenderSystem.pixelStore(GL11.GL_UNPACK_SKIP_PIXELS,0);
            RenderSystem.pixelStore(GL11.GL_UNPACK_SKIP_ROWS,0);
            // ARGB 整型按 BGRA 直接上传，避免逐像素转换和每帧创建纹理。
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,0,tw,th,GL12.GL_BGRA,GL12.GL_UNSIGNED_INT_8_8_8_8_REV,
                    ((DataBufferInt)canvas.getRaster().getDataBuffer()).getData());
        }
        gui.blit(PAGE,0,0,0,0,width,height,width,height);
    }
    void outside(){}
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button!=0)return false;
        mx=pageX(x);my=pageY(y);int index=at(mx,my);
        focus(null);invalidate();
        if(index<0)outside();
        else try{hits.get(index).action.run();}catch(Exception ex){error(Objects.toString(ex.getMessage(),ex.getClass().getSimpleName()));}
        return true;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(!selecting||focused==null)return false;
        focused.position(pageX(x),true);invalidate();return true;
    }
    @Override public boolean mouseReleased(double x,double y,int button){selecting=false;return true;}
    @Override public boolean keyPressed(int key,int scan,int mods){
        invalidate();
        if(focused!=null&&focused.keyPressed(key,scan,mods))return true;
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean charTyped(char ch,int mods){
        if(focused==null)return false;
        invalidate();return focused.charTyped(ch,mods);
    }
    void focus(TextField box){
        if(focused!=null)focused.setFocused(false);
        focused=box;selecting=false;
        if(box!=null)box.setFocused(true);
        invalidate();
    }
    Font type(float size,boolean bold){return StudioFont.face(size,bold);}
    int measure(String value,float size,boolean bold){return g.getFontMetrics(type(size,bold)).stringWidth(value);}
    void text(String value,double x,double center,float size,Color color,boolean bold){
        g.setFont(type(size,bold));g.setColor(color);FontMetrics fm=g.getFontMetrics();
        g.drawString(value,(float)x,(float)(center+(fm.getAscent()-fm.getDescent())/2d));
    }
    void centered(String value,double x,double center,float size,Color color,boolean bold){
        text(value,x-measure(value,size,bold)/2d,center,size,color,bold);
    }
    String fit(String value,int room,float size,boolean bold){
        if(measure(value,size,bold)<=room)return value;
        int i=value.length();
        while(i>0&&measure(value.substring(0,i)+"…",size,bold)>room)i=value.offsetByCodePoints(i,-1);
        return i==0?"":value.substring(0,i)+"…";
    }
    void label(String value,int x,int y,int room,float size,Color color,boolean bold){
        String clipped=fit(value,room,size,bold);text(clipped,x,y,size,color,bold);
        if(!clipped.equals(value)&&mx>=x&&mx<x+room&&Math.abs(my-y)<14)tip(value);
    }
    void tip(String value){tooltip=value;}
    void rect(double x,double y,double w,double h,double radius,Color color){rect(x,y,w,h,radius,color,null,1);}
    void rect(double x,double y,double w,double h,double radius,Color color,Color border,double width){
        RoundRectangle2D shape=new RoundRectangle2D.Double(x,y,w,h,radius*2,radius*2);
        if(color!=null){g.setColor(color);g.fill(shape);}
        if(border!=null){g.setColor(border);g.setStroke(new BasicStroke((float)width));g.draw(shape);}
    }
    void line(double x,double y,double endX,double endY,Color color){
        g.setStroke(new BasicStroke(1));g.setColor(color);g.draw(new Line2D.Double(x,y,endX,endY));
    }
    void surface(int x,int y,int w,int h,int radius,Color border){
        for(int i=7;i>=1;i--){
            Color shade=nightMode()?new Color(0,0,0,3):new Color(41,57,88,1);
            rect(x-i,y+3-i,w+2*i,h+2*i,radius+i,shade);
        }
        rect(x,y,w,h,radius,card,border,1.1);
    }
    void icon(String kind,double x,double y,double size,Color color){LibraryIcons.draw(g,kind,x,y,size,color);}
    void brand(int x,int y){
        LibraryIcons.feather(g,x,y-22,43,blue,panel);text("雪羽工作室",x+53,y,23,ink,true);
    }
    void action(int x,int y,int w,int h,String kind,String title,boolean main,Action task){
        boolean hot=hit(x,y,w,h,task);
        rect(x,y,w,h,11,main?(hot?hover(primary,blue):primary):(hot?hover(card,soft):card),main?null:stroke,1.1);
        int tw=measure(title,16,false),total=tw+(kind==null?0:29);
        int start=x+(w-total)/2;
        if(kind!=null)icon(kind,start+9,y+h/2d,19,main?WHITE:mid);
        text(title,start+(kind==null?0:29),y+h/2d,16,main?WHITE:ink,false);
    }
    void scrollBar(int x,int top,int bottom,int offset,int max){
        if(max<=0)return;
        int h=bottom-top,len=Math.max(24,h*h/(max+h));
        rect(x,top,4,h,2,edge);rect(x,top+(h-len)*offset/max,4,len,2,nightMode()?new Color(0x52565f):new Color(0xc6cbd4));
    }
    void picture(BufferedImage image,int x,int y,int w,int h,int radius){
        Shape old=g.getClip();g.clip(new RoundRectangle2D.Double(x,y,w,h,radius*2,radius*2));
        double scale=Math.max((double)w/image.getWidth(),(double)h/image.getHeight());
        int iw=(int)Math.ceil(image.getWidth()*scale),ih=(int)Math.ceil(image.getHeight()*scale);
        g.drawImage(image,x+(w-iw)/2,y+(h-ih)/2,iw,ih,null);g.setClip(old);
    }
    BufferedImage preview(String id){
        if(id==null||!id.matches("[A-Za-z0-9_-]+"))return null;
        return pictures.computeIfAbsent(id,key->{
            Path file=Projects.root().resolve("thumbnails").resolve(key+".png");
            try{
                if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>4*1024*1024)return Optional.empty();
                try(var stream=ImageIO.createImageInputStream(file.toFile())){
                    var readers=ImageIO.getImageReaders(stream);if(!readers.hasNext())return Optional.empty();
                    var reader=readers.next();
                    try{
                        reader.setInput(stream);int w=reader.getWidth(0),h=reader.getHeight(0);
                        if(w<1||h<1||w>2048||h>2048)return Optional.empty();
                        return Optional.ofNullable(reader.read(0));
                    }finally{reader.dispose();}
                }
            }catch(IOException ex){return Optional.empty();}
        }).orElse(null);
    }
    BufferedImage resource(String name){
        return pictures.computeIfAbsent("builtin/"+name,key->{
            try(var in=LibraryScreen.class.getResourceAsStream("/assets/snowgirl_creator/textures/gui/"+name+".png")){
                return in==null?Optional.empty():Optional.ofNullable(ImageIO.read(in));
            }catch(IOException ex){return Optional.empty();}
        }).orElse(null);
    }
    void cover(String id,int x,int y,int w,int h){
        BufferedImage image=preview(id);
        if(image!=null)picture(image,x,y,w,h,11);
        else{rect(x,y,w,h,11,soft);icon("page",x+w/2d,y+h/2d,32,subtle);}
    }
    private void drawTip(){
        String[] rows=tooltip.split("\\n");int w=0;int count=Math.min(8,rows.length);
        for(int i=0;i<count;i++)w=Math.max(w,measure(fit(rows[i],480,15,false),15,false));
        w+=26;int h=count*24+16,x=Math.clamp(mx+16,10,W-w-10),y=my+24;
        if(y+h>H-10)y=Math.max(10,my-h-12);
        rect(x,y,w,h,10,panel,stroke,1);
        for(int i=0;i<count;i++)text(fit(rows[i],w-26,15,false),x+13,y+20+i*24,15,ink,false);
    }
    final class TextField extends EditBox {
        private int anchor,offset,origin;
        private FontMetrics metrics;
        TextField(String hint,String value,int limit){
            super(LibraryScreen.this.font,0,0,900,30,Component.literal(hint));
            setMaxLength(limit);setBordered(false);setValue(value);
        }
        @Override public void setHighlightPos(int pos){super.setHighlightPos(pos);anchor=Math.clamp(pos,0,getValue().length());}
        void position(int x,boolean extend){
            String text=getValue();int i=0,prev=0;
            while(i<text.length()){
                int next=text.offsetByCodePoints(i,1),end=metrics.stringWidth(text.substring(0,next));
                if(x-origin+offset<(end+prev)/2)break;
                prev=end;i=next;
            }
            moveCursorTo(i,extend);
        }
        void draw(int x,int y,int w,int h,int inset,String hint){
            boolean hot=hit(x,y,w,h,()->{focus(this);position(mx,hasShiftDown());selecting=true;});
            rect(x,y,w,h,12,field,isFocused()?blue:hot?subtle:stroke,1.3);
            origin=x+inset;int room=w-inset-16;
            int center=y+h/2;String value=getValue();
            metrics=g.getFontMetrics(type(18,false));
            int cursor=metrics.stringWidth(value.substring(0,getCursorPosition()));
            offset=Math.clamp(offset,Math.max(0,cursor-room+2),cursor);
            Shape old=g.getClip();g.clipRect(origin-1,y+1,room+2,h-2);
            if(isFocused()){
                int other=metrics.stringWidth(value.substring(0,Math.min(anchor,value.length())));
                rect(origin-offset+Math.min(cursor,other),center-13,Math.abs(cursor-other),26,2,soft);
            }
            if(value.isEmpty())text(hint,origin,center,17,subtle,false);
            else text(value,origin-offset,center,18,ink,false);
            if(isFocused()&&blink)rect(origin+cursor-offset,center-12,2,24,1,blue);
            g.setClip(old);
        }
    }
}
