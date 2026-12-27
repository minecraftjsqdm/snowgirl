package com.thedims.snowgirl.creator;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.StringDecomposer;
import net.neoforged.fml.loading.FMLPaths;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import javax.swing.text.StyleContext;
import java.awt.Color;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

final class StudioFont {
    static final List<String> FAMILIES=List.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames(Locale.ENGLISH));
    static final Settings DEFAULT=new Settings(List.of("Microsoft YaHei","Microsoft YaHei UI","PingFang SC","Noto Sans CJK SC","Dialog").stream()
            .filter(FAMILIES::contains).findFirst().orElse("Dialog"),100,false);
    private static final Path FILE=FMLPaths.CONFIGDIR.get().resolve("snowgirl-creator-font.properties");
    record Settings(String family,int percent,boolean bold){
        Settings {
            percent=Math.clamp(percent,80,120);
        }
        java.awt.Font face(float size,boolean heading){
            int style=bold||heading?java.awt.Font.BOLD:java.awt.Font.PLAIN;
            float scaled=size*percent/100f;
            // 优先用选定字体，缺字时走系统回退。
            return StyleContext.getDefaultStyleContext().getFont(family,style,Math.round(scaled)).deriveFont(scaled);
        }
    }
    private static Settings settings=load();
    private static int revision;
    private static PanelFont panel;
    private static ResourceLocation avatar;
    private static Settings load(){
        var p=new Properties();
        if(Files.isRegularFile(FILE))try(var in=Files.newBufferedReader(FILE)){
            p.load(in);String family=p.getProperty("family",DEFAULT.family);
            return new Settings(FAMILIES.contains(family)?family:DEFAULT.family,Integer.parseInt(p.getProperty("percent","100")),Boolean.parseBoolean(p.getProperty("bold")));
        }catch(IOException|IllegalArgumentException ignored){}
        return DEFAULT;
    }
    static Settings settings(){return settings;}
    static void apply(Settings next)throws IOException{
        var p=new Properties();p.setProperty("family",next.family);p.setProperty("percent",Integer.toString(next.percent));p.setProperty("bold",Boolean.toString(next.bold));
        Files.createDirectories(FILE.getParent());
        try(var out=Files.newBufferedWriter(FILE)){p.store(out,null);}
        if(!settings.equals(next)){
            settings=next;revision++;glyphs.clear();reset();
        }
    }
    static int revision(){return revision;}
    static java.awt.Font face(float size,boolean bold){return settings.face(size,bold);}
    static Font current(Minecraft mc){if(panel==null)panel=new PanelFont();return panel;}
    static Button button(Button.Builder builder){
        return new Button(builder){
            @Override public void renderString(GuiGraphics g,Font ignored,int color){
                var font=current(Minecraft.getInstance());
                var label=font.plainSubstrByWidth(getMessage().getString(),getWidth()-4);
                g.drawCenteredString(font,label,getX()+getWidth()/2,getY()+(getHeight()-font.lineHeight)/2,color);
            }
        };
    }
    static void logo(GuiGraphics g,int x,int y,int size){
        if(avatar==null){try(var in=StudioFont.class.getResourceAsStream("/snowgirl_creator.png")){
            if(in==null)return;
            avatar=Minecraft.getInstance().getTextureManager().register("snowgirl_creator",new DynamicTexture(NativeImage.read(in)));
        }catch(IOException ex){return;}}
        g.blit(avatar,x,y,0,0,size,size,size,size);
    }

    private static final int SIZE=2048,SCALE=3;
    private static final ResourceLocation PAGE=ResourceLocation.fromNamespaceAndPath("snowgirl_creator","dynamic/panel_text");
    private static final FontRenderContext FRC=new FontRenderContext(null,true,true);
    private record Glyph(String value,java.awt.Font font,float advance){}
    private record Region(int x,int y,int width,int height){}
    private record Dot(int diameter,int color){}
    private static final Map<Integer,Glyph> glyphs=new HashMap<>();
    private static final Map<Object,Region> cache=new HashMap<>();
    private static int cursorX,cursorY,rowHeight;
    private static AbstractTexture texture;
    private static void reset(){cache.clear();cursorX=cursorY=rowHeight=0;}
    private static Glyph glyph(int cp,boolean bold){
        return glyphs.computeIfAbsent(bold?~cp:cp,key->{
            String s=Character.toString(cp);
            var f=face(29,bold);
            if(!f.canDisplay(cp))f=DEFAULT.face(f.getSize2D(),bold||settings.bold);
            return new Glyph(s,f,(float)f.getStringBounds(s,FRC).getWidth()/SCALE);
        });
    }
    private static Region raster(Object key,MultiBufferSource buffers){
        if(texture==null){
            texture=new AbstractTexture(){
                public void load(net.minecraft.server.packs.resources.ResourceManager manager){
                    TextureUtil.prepareImage(getId(),SIZE,SIZE);setFilter(true,false);StudioFont.reset();
                }
            };
            Minecraft.getInstance().getTextureManager().register(PAGE,texture);
        }
        Region saved=cache.get(key);if(saved!=null)return saved;
        int w=key instanceof Dot d?(d.diameter+2)*SCALE:(int)Math.ceil(((Glyph)key).advance*SCALE)+8*SCALE;
        int h=key instanceof Dot?w:20*SCALE;
        if(cursorX+w>SIZE){cursorX=0;cursorY+=rowHeight;rowHeight=0;}
        if(cursorY+h>SIZE){
            if(buffers instanceof MultiBufferSource.BufferSource source)source.endBatch(RenderType.text(PAGE));
            reset();
        }
        BufferedImage image=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        var pen=image.createGraphics();
        try{
            pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            pen.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            pen.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            if(key instanceof Dot d){pen.setColor(new Color(d.color,true));pen.fillOval(SCALE,SCALE,w-2*SCALE,h-2*SCALE);}
            else{
                Glyph ch=(Glyph)key;pen.setFont(ch.font);pen.setColor(Color.WHITE);
                var metrics=ch.font.getLineMetrics(ch.value,FRC);
                pen.drawString(ch.value,4*SCALE,(h+metrics.getAscent()-metrics.getDescent())/2f);
            }
        }finally{pen.dispose();}
        texture.bind();
        RenderSystem.pixelStore(GL11.GL_UNPACK_ROW_LENGTH,0);
        RenderSystem.pixelStore(GL11.GL_UNPACK_SKIP_PIXELS,0);
        RenderSystem.pixelStore(GL11.GL_UNPACK_SKIP_ROWS,0);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D,0,cursorX,cursorY,w,h,GL12.GL_BGRA,GL12.GL_UNSIGNED_INT_8_8_8_8_REV,((DataBufferInt)image.getRaster().getDataBuffer()).getData());
        var region=new Region(cursorX+SCALE,cursorY+SCALE,w-2*SCALE,h-2*SCALE);
        cache.put(key,region);cursorX+=w;rowHeight=Math.max(rowHeight,h);return region;
    }
    private static final class PanelFont extends Font {
        private final StringSplitter metrics=new StringSplitter((cp,style)->glyph(cp,style.isBold()).advance);
        PanelFont(){super(id->null,false);}
        @Override public StringSplitter getSplitter(){return metrics;}
        @Override public int width(String s){return (int)Math.ceil(metrics.stringWidth(s));}
        @Override public int width(FormattedText s){return (int)Math.ceil(metrics.stringWidth(s));}
        @Override public int width(FormattedCharSequence s){return (int)Math.ceil(metrics.stringWidth(s));}
        @Override public String plainSubstrByWidth(String s,int w){return plainSubstrByWidth(s,w,false);}
        @Override public String plainSubstrByWidth(String s,int w,boolean tail){return tail?metrics.plainTailByWidth(s,w,Style.EMPTY):metrics.plainHeadByWidth(s,w,Style.EMPTY);}
        @Override public FormattedText substrByWidth(FormattedText s,int w){return metrics.headByWidth(s,w,Style.EMPTY);}
        @Override public List<FormattedCharSequence> split(FormattedText s,int w){return Language.getInstance().getVisualOrder(metrics.splitLines(s,w,Style.EMPTY));}
        @Override public int wordWrapHeight(String s,int w){return lineHeight*metrics.splitLines(s,w,Style.EMPTY).size();}
        @Override public int wordWrapHeight(FormattedText s,int w){return lineHeight*metrics.splitLines(s,w,Style.EMPTY).size();}
        @Override public void drawInBatch8xOutline(FormattedCharSequence s,float x,float y,int color,int outline,Matrix4f m,MultiBufferSource buffers,int light){
            FormattedCharSequence edge=sink->s.accept((i,style,cp)->sink.accept(i,style.withColor(outline&0xffffff),cp));
            for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)if(dx!=0||dy!=0)
                drawInBatch(edge,x+dx,y+dy,outline,false,m,buffers,DisplayMode.NORMAL,0,light);
            drawInBatch(s,x,y,color,false,m,buffers,DisplayMode.NORMAL,0,light);
        }
        @Override public int drawInBatch(String s,float x,float y,int color,boolean shadow,Matrix4f m,MultiBufferSource buffers,DisplayMode mode,int bg,int light){
            return drawInBatch(s,x,y,color,shadow,m,buffers,mode,bg,light,isBidirectional());
        }
        @Override public int drawInBatch(String s,float x,float y,int color,boolean shadow,Matrix4f m,MultiBufferSource buffers,DisplayMode mode,int bg,int light,boolean bidi){
            String value=bidi?bidirectionalShaping(s):s;
            return drawInBatch(sink->StringDecomposer.iterateFormatted(value,Style.EMPTY,sink),x,y,color,shadow,m,buffers,mode,bg,light);
        }
        @Override public int drawInBatch(Component s,float x,float y,int color,boolean shadow,Matrix4f m,MultiBufferSource buffers,DisplayMode mode,int bg,int light){
            return drawInBatch(s.getVisualOrderText(),x,y,color,shadow,m,buffers,mode,bg,light);
        }
        @Override public int drawInBatch(FormattedCharSequence s,float x,float y,int color,boolean shadow,Matrix4f m,MultiBufferSource buffers,DisplayMode mode,int bg,int light){
            float[] pen={x};
            int alpha=(color&0xfc000000)==0?0xff000000:color&0xff000000;
            s.accept((i,style,cp)->{
                var ch=glyph(cp,style.isBold());
                if(!Character.isWhitespace(cp)){
                    Region r=raster(ch,buffers);
                    float x0=pen[0]-3,y0=y-5,x1=x0+r.width/(float)SCALE,y1=y0+r.height/(float)SCALE;
                    float u=r.x/(float)SIZE,v=r.y/(float)SIZE,u1=(r.x+r.width)/(float)SIZE,v1=(r.y+r.height)/(float)SIZE;
                    int c=alpha|((style.getColor()==null?color:style.getColor().getValue())&0xffffff);
                    var out=buffers.getBuffer(RenderType.text(PAGE));
                    out.addVertex(m,x0,y0,0).setColor(c).setUv(u,v).setLight(light);
                    out.addVertex(m,x0,y1,0).setColor(c).setUv(u,v1).setLight(light);
                    out.addVertex(m,x1,y1,0).setColor(c).setUv(u1,v1).setLight(light);
                    out.addVertex(m,x1,y0,0).setColor(c).setUv(u1,v).setLight(light);
                }
                pen[0]+=ch.advance;return true;
            });
            return (int)Math.ceil(pen[0]);
        }
    }
    static void text(GuiGraphics g,Font font,String text,int x,int y,int color,boolean heading){
        Font local=current(Minecraft.getInstance());
        if(heading)g.drawString(local,Component.literal(text).withStyle(net.minecraft.ChatFormatting.BOLD),x,y,color,false);
        else g.drawString(local,text,x,y,color,false);
    }
    // 1.21.1 的裁剪矩形使用 GUI 坐标，不随浮窗的平移、缩放自动变化。
    static void clip(GuiGraphics g,int x,int y,int right,int bottom){
        var m=g.pose().last().pose();
        g.enableScissor((int)Math.floor(x*m.m00()+m.m30()),(int)Math.floor(y*m.m11()+m.m31()),
                (int)Math.ceil(right*m.m00()+m.m30()),(int)Math.ceil(bottom*m.m11()+m.m31()));
    }
    // 原生输入框只公开光标位置，选区起点与可见区起点仍是私有字段。
    private static Field indexField(String name){
        try{Field f=EditBox.class.getDeclaredField(name);return f.trySetAccessible()?f:null;}
        catch(ReflectiveOperationException|SecurityException ex){return null;}
    }
    private static final Field ANCHOR=indexField("highlightPos"),START=indexField("displayPos");
    private static int index(EditBox box,Field field,int fallback){
        try{return field==null?fallback:field.getInt(box);}catch(IllegalAccessException ignored){return fallback;}
    }
    static void edit(GuiGraphics g,EditBox box,String display,int color){
        Font font=current(Minecraft.getInstance());
        int x=box.getX()+(box.isBordered()?4:0),y=box.getY()+(box.isBordered()?(box.getHeight()-8)/2:0);
        int room=Math.max(1,box.getInnerWidth());
        int caret=Math.clamp(box.getCursorPosition(),0,display.length());
        int anchor=Math.clamp(index(box,ANCHOR,caret),0,display.length());
        int first=Math.clamp(index(box,START,0),0,caret);
        if(first>0&&first<display.length()&&Character.isSurrogatePair(display.charAt(first-1),display.charAt(first)))first--;
        if(font.width(display.substring(first,caret))>room){
            first=caret-font.plainSubstrByWidth(display.substring(0,caret),room,true).length();
        }
        if(START!=null)try{START.setInt(box,first);}catch(IllegalAccessException ignored){}
        String visible=font.plainSubstrByWidth(display.substring(first),room);
        int cursor=x+Math.min(room-1,font.width(display.substring(first,caret)));
        int other=x+font.width(visible.substring(0,Math.clamp(anchor-first,0,visible.length())));
        clip(g,x,y-4,x+room,y+13);
        try{
            if(box.isFocused()&&caret!=anchor)g.fill(Math.min(cursor,other),y-2,Math.max(cursor,other),y+11,0x805488f5);
            g.drawString(font,visible,x,y,color,false);
            if(box.isFocused()&&Util.getMillis()/530%2==0)g.fill(cursor,y-1,cursor+1,y+10,color);
        }finally{g.disableScissor();}
    }
    static void dot(GuiGraphics g,int x,int y,int radius,int color){
        int d=radius*2;
        var r=raster(new Dot(d,color),g.bufferSource());
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        g.blit(PAGE,x-radius,y-radius,d,d,r.x,r.y,d*SCALE,d*SCALE,SIZE,SIZE);
        RenderSystem.disableBlend();
    }
    static void rounded(GuiGraphics g,int x,int y,int w,int h,int color){
        int min=Math.min(w,h),radius=Math.min(min/2,min>24?9:4);
        if(radius<2){g.fill(x,y,x+w,y+h,color);return;}
        // 渐变只改变着色，所有同半径按钮复用一份圆角蒙版。
        var r=raster(new Dot(2*radius,0xffffffff),g.bufferSource());
        g.fill(x+radius,y,x+w-radius,y+h,color);
        g.fill(x,y+radius,x+radius,y+h-radius,color);
        g.fill(x+w-radius,y+radius,x+w,y+h-radius,color);
        int edge=radius*SCALE;
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f,(color>>>24)/255f);
        for(int i=0;i<2;i++)for(int j=0;j<2;j++)g.blit(PAGE,x+i*(w-radius),y+j*(h-radius),radius,radius,r.x+i*edge,r.y+j*edge,edge,edge,SIZE,SIZE);
        RenderSystem.setShaderColor(1,1,1,1);
        RenderSystem.disableBlend();
    }
    static void close(){
        if(texture!=null){Minecraft.getInstance().getTextureManager().release(PAGE);texture=null;reset();}
    }
}
