package android.graphics;
public class BitmapFactory { public static class Options{public boolean inJustDecodeBounds,inScaled,inPremultiplied,inMutable;public int inSampleSize=1,outWidth,outHeight;public Bitmap.Config inPreferredConfig;public String outMimeType;}
 public static Bitmap decodeByteArray(byte[] d,int o,int n,Options q){return decodeStream(new java.io.ByteArrayInputStream(d,o,n),null,q);}
 public static Bitmap decodeStream(java.io.InputStream in){return decodeStream(in,null,new Options());}
 public static Bitmap decodeStream(java.io.InputStream in,Object r,Options q){try{java.awt.image.BufferedImage i=javax.imageio.ImageIO.read(in);q.outWidth=i.getWidth();q.outHeight=i.getHeight();q.outMimeType="image/png";if(q.inJustDecodeBounds)return null;int s=Math.max(1,q.inSampleSize),w=i.getWidth()/s,h=i.getHeight()/s;int[] p=new int[w*h];for(int y=0;y<h;y++)for(int x=0;x<w;x++)p[y*w+x]=i.getRGB(x*s+s/2,y*s+s/2);return new Bitmap(w,h,p);}catch(java.io.IOException e){return null;}} }
