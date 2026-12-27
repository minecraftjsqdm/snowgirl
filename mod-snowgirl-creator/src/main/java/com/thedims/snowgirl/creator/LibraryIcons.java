package com.thedims.snowgirl.creator;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

final class LibraryIcons {
    private LibraryIcons() {}

    static void feather(Graphics2D g,double left,double top,double size,Color blue,Color panel) {
        Graphics2D p=(Graphics2D)g.create();
        try {
            p.translate(left,top);
            p.scale(size/48,size/48);
            Path2D.Double path=new Path2D.Double();
            path.moveTo(2,44);
            path.curveTo(5,40,8,36,11,32);
            path.curveTo(8,20,15,11,29,7);
            path.curveTo(35,5,41,4,46,1);
            path.curveTo(45,9,44,13,41,18);
            path.curveTo(36,20,31,21,27,23);
            path.curveTo(32,22,36,22,39,22);
            path.curveTo(36,27,32,30,27,32);
            path.curveTo(24,33,19,33,14,34);
            path.curveTo(10,38,7,42,4,46);
            path.curveTo(3,47,1,46,2,44);
            path.closePath();
            p.setColor(blue);
            p.fill(path);
            path.reset();
            path.moveTo(5,40);
            path.curveTo(9,31,19,21,35,13);
            path.curveTo(27,19,18,26,12,35);
            path.closePath();
            p.setColor(panel);
            p.fill(path);
        } finally {
            p.dispose();
        }
    }

    static void draw(Graphics2D g,String kind,double centerX,double centerY,double size,Color color) {
        Graphics2D p=(Graphics2D)g.create();
        try {
            p.translate(centerX-size/2,centerY-size/2);
            p.scale(size/24,size/24);
            p.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            p.setColor(color);
            float width=switch(kind) {
                case "calendar","clock","hash" -> 1.75f;
                case "check" -> 2.7f;
                case "page" -> 1.6f;
                case "plus" -> size==32 ? 1.6f : 2.25f;
                default -> 1.8f;
            };
            p.setStroke(new BasicStroke(width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            icon(p,kind,width/2);
        } finally {
            p.dispose();
        }
    }

    private static void icon(Graphics2D g,String kind,double inset) {
        switch(kind) {
            case "folder","folderplus" -> {
                line(g,2,8, 2,6, 2.5,4.7, 4,4, 9,4, 11.5,6.5, 20,6.5, 21.5,7.3, 22,8.5,
                        22,18, 21.5,19.4, 20,20, 4,20, 2.6,19.4, 2,18, 2,8);
                if(kind.equals("folderplus")) {
                    line(g,9,13.5, 15,13.5);
                    line(g,12,10.5, 12,16.5);
                }
            }
            case "history" -> {
                arc(g,12,12,9,215,505);
                line(g,2.7,3.5, 2.7,8.4, 7.7,8.4);
                line(g,12,7.6, 12,12, 15.3,14.2);
            }
            case "cube" -> {
                line(g,12,2, 21,7, 21,17, 12,22, 3,17, 3,7, 12,2);
                line(g,3,7, 12,12, 21,7);
                line(g,12,12, 12,22);
            }
            case "down" -> line(g,6,9, 12,15, 18,9);
            case "right" -> line(g,9,6, 15,12, 9,18);
            case "back" -> {
                line(g,20,12, 4,12);
                line(g,11,5, 4,12, 11,19);
            }
            case "trash" -> {
                line(g,3,6, 21,6);
                line(g,9,6, 9,3, 15,3, 15,6);
                line(g,5,6, 6,20, 7.5,21.2, 16.5,21.2, 18,20, 19,6);
                line(g,10,10, 10.2,17);
                line(g,14,10, 13.8,17);
            }
            case "help" -> {
                g.draw(circle(12,12,10.5-inset));
                arc(g,12,10,3,195,400);
                line(g,14.3,11.9, 12,13.5, 12,14.2);
                g.fill(circle(12,17.5,1));
            }
            case "moon" -> {
                arc(g,12,12,9.5,0,265);
                arc(g,19.2,4.6,10,75,190);
            }
            case "sun" -> {
                g.draw(circle(12,12,5.3-inset));
                for(int n=0;n<8;n++) {
                    double u=Math.cos(n*Math.PI/4),v=Math.sin(n*Math.PI/4);
                    line(g,12+8*u,12+8*v, 12+10*u,12+10*v);
                }
            }
            case "search" -> {
                g.draw(circle(10.4,10.4,8.4-inset));
                line(g,16,16, 21,21);
            }
            case "plus" -> {
                line(g,4,12, 20,12);
                line(g,12,4, 12,20);
            }
            case "check" -> line(g,5,12, 10,17, 19,7);
            case "sort" -> {
                line(g,7,3, 7,20);
                line(g,3,7, 7,3, 11,7);
                line(g,17,4, 17,21);
                line(g,13,17, 17,21, 21,17);
            }
            case "export","import" -> {
                line(g,3,14, 3,19, 4.5,20.5, 19.5,20.5, 21,19, 21,14);
                line(g,12,3, 12,15);
                if(kind.equals("export")) line(g,7,8, 12,3, 17,8);
                else line(g,7,10, 12,15, 17,10);
            }
            case "event" -> line(g,13.5,1.8, 3.7,13.5, 11,13.5, 10,22, 20.2,10, 13,10, 13.5,1.8);
            case "chat" -> {
                rect(g,2,3,20,15.5,5,inset);
                line(g,6.5,18, 5,21, 11,18.3);
                for(int x=8;x<=16;x+=4) g.fill(circle(x,11,1));
            }
            case "eye" -> {
                line(g,2,12, 4,9, 7,6.5, 10,5.5, 14,5.5, 17,6.5, 20,9, 22,12,
                        20,15, 17,17.5, 14,18.5, 10,18.5, 7,17.5, 4,15, 2,12);
                g.draw(circle(12,12,3.8-inset));
            }
            case "link" -> {
                arc(g,16,8,4.9,225,405);
                arc(g,8,16,4.9,45,225);
                line(g,8.4,8.6, 12.55,4.55);
                line(g,19.45,11.45, 15.5,15.4);
                line(g,4.55,12.55, 8.5,8.6);
                line(g,11.45,19.45, 15.5,15.4);
                line(g,8.7,15.3, 15.3,8.7);
            }
            case "rec" -> {
                g.draw(circle(12,12,10.5-inset));
                g.fill(circle(12,12,4.1));
            }
            case "clock" -> {
                g.draw(circle(12,12,10.3-inset));
                line(g,12,6.7, 12,12, 15.6,14.2);
            }
            case "calendar" -> {
                rect(g,2.5,4.5,19,17,3,inset);
                line(g,3,10, 21,10);
                line(g,7,2, 7,7);
                line(g,17,2, 17,7);
            }
            case "hash" -> {
                line(g,9.8,3, 6.5,21);
                line(g,17.5,3, 14.2,21);
                line(g,4,8.7, 21,8.7);
                line(g,3,15.3, 20,15.3);
            }
            case "pointer" -> {
                g.draw(circle(12,12,8.5-inset));
                g.draw(circle(12,12,3.5-inset));
                line(g,12,1, 12,5);
                line(g,12,19, 12,23);
                line(g,1,12, 5,12);
                line(g,19,12, 23,12);
            }
            case "user" -> {
                g.draw(circle(12,7,4.8-inset));
                arc(g,12,20.5,7.5,180,360);
                line(g,4.5,20.5, 19.5,20.5);
            }
            case "page" -> {
                rect(g,4,2,16,20,2.5,inset);
                line(g,8,9, 16,9);
                line(g,8,14, 13,14);
            }
            default -> throw new IllegalArgumentException(kind);
        }
    }

    private static void line(Graphics2D g,double... xy) {
        Path2D.Double path=new Path2D.Double();
        path.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2) path.lineTo(xy[i],xy[i+1]);
        g.draw(path);
    }

    private static Ellipse2D circle(double x,double y,double r) {
        return new Ellipse2D.Double(x-r,y-r,2*r,2*r);
    }

    private static void arc(Graphics2D g,double x,double y,double r,double start,double end) {
        g.draw(new Arc2D.Double(x-r,y-r,2*r,2*r,-start,start-end,Arc2D.OPEN));
    }

    private static void rect(Graphics2D g,double x,double y,double w,double h,double r,double inset) {
        double d=2*(r-inset);
        g.draw(new RoundRectangle2D.Double(x+inset,y+inset,w-2*inset,h-2*inset,d,d));
    }
}
