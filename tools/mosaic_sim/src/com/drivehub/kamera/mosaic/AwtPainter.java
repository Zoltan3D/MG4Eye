package com.drivehub.kamera.mosaic;
import java.awt.*;
import java.awt.geom.*;
/** PC twin of AndroidPainter, used only to look at the screen without the car. */
public final class AwtPainter implements Painter {
    private final Graphics2D g; private static Font strong, plain;
    public AwtPainter(Graphics2D g){this.g=g;g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        if(strong==null)try{Font f=Font.createFont(Font.TRUETYPE_FONT,new java.io.File(System.getProperty("font")));plain=f;strong=f.deriveFont(java.util.Map.of(java.awt.font.TextAttribute.WEIGHT,java.awt.font.TextAttribute.WEIGHT_MEDIUM));strong=Font.createFont(Font.TRUETYPE_FONT,new java.io.File(System.getProperty("fontStrong")));}catch(Exception e){throw new RuntimeException(e);}}
    private void c(int a){g.setColor(new Color(a,true));}
    private Shape rr(float x,float y,float w,float h,float r){return r<=0?new Rectangle2D.Float(x,y,w,h):new RoundRectangle2D.Float(x,y,w,h,2*r,2*r);}
    public void fillRound(float x,float y,float w,float h,float r,int a){c(a);g.fill(rr(x,y,w,h,r));}
    public void strokeRound(float x,float y,float w,float h,float r,float s,int a){c(a);g.setStroke(new BasicStroke(s));g.draw(rr(x,y,w,h,r));}
    public void cornerMask(float x,float y,float w,float h,float r,int a){Area m=new Area(new Rectangle2D.Float(x-.5f,y-.5f,w+1,h+1));m.subtract(new Area(rr(x,y,w,h,r)));c(a);g.fill(m);}
    public void circle(float x,float y,float r,int a){c(a);g.fill(new Ellipse2D.Float(x-r,y-r,2*r,2*r));}
    public void ring(float x,float y,float r,float s,int a){c(a);g.setStroke(new BasicStroke(s));g.draw(new Ellipse2D.Float(x-r,y-r,2*r,2*r));}
    private Path2D path(float[] v,boolean z){Path2D p=new Path2D.Float();p.moveTo(v[0],v[1]);for(int i=2;i<v.length;i+=2)p.lineTo(v[i],v[i+1]);if(z)p.closePath();return p;}
    public void polyline(float[] v,boolean z,float s,int a){c(a);g.setStroke(new BasicStroke(s,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));g.draw(path(v,z));}
    public void fillPolygon(float[] v,int a){c(a);g.fill(path(v,true));}
    public void gradientDown(float x,float y,float w,float h,int t,int b){g.setPaint(new GradientPaint(0,y,new Color(t,true),0,y+h,new Color(b,true)));g.fill(new Rectangle2D.Float(x,y,w,h));}
    private Font f(float s,boolean b){return (b?strong:plain).deriveFont(s);}
    public boolean image(String name,float x,float y,float w,float h){return false;}
    public float measure(String t,float s,boolean b){return (float)f(s,b).getStringBounds(t,g.getFontRenderContext()).getWidth();}
    public void text(String t,float x,float y,float s,boolean b,int al,int a){c(a);g.setFont(f(s,b));float w=measure(t,s,b);g.drawString(t,al==LEFT?x:al==CENTER?x-w/2:x-w,y+s*.355f);}
}
