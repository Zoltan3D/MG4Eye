package android.graphics;
public class Bitmap { public final int w,h; public final int[] px; Bitmap(int w,int h,int[] px){this.w=w;this.h=h;this.px=px;}
 public enum Config{ALPHA_8,RGB_565,ARGB_4444,ARGB_8888} public int getWidth(){return w;} public int getHeight(){return h;} public void recycle(){} public int getPixel(int x,int y){return px[y*w+x];} public void getPixels(int[] o,int off,int st,int x,int y,int ww,int hh){for(int j=0;j<hh;j++)System.arraycopy(px,(y+j)*w+x,o,off+j*st,ww);} }
