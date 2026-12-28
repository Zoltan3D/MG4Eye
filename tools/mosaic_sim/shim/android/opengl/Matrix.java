package android.opengl;
/** Same contracts as the framework class (column-major). */
public class Matrix {
    public static void multiplyMM(float[] r,int ro,float[] a,int ao,float[] b,int bo){float[] t=new float[16];for(int c=0;c<4;c++)for(int i=0;i<4;i++){float s=0;for(int k=0;k<4;k++)s+=a[ao+k*4+i]*b[bo+c*4+k];t[c*4+i]=s;}System.arraycopy(t,0,r,ro,16);}
    public static void orthoM(float[] m,int o,float l,float r,float b,float t,float n,float f){java.util.Arrays.fill(m,o,o+16,0);m[o]=2/(r-l);m[o+5]=2/(t-b);m[o+10]=-2/(f-n);m[o+12]=-(r+l)/(r-l);m[o+13]=-(t+b)/(t-b);m[o+14]=-(f+n)/(f-n);m[o+15]=1;}
    public static void frustumM(float[] m,int o,float l,float r,float b,float t,float n,float f){java.util.Arrays.fill(m,o,o+16,0);m[o]=2*n/(r-l);m[o+5]=2*n/(t-b);m[o+8]=(r+l)/(r-l);m[o+9]=(t+b)/(t-b);m[o+10]=(f+n)/(n-f);m[o+14]=2*f*n/(n-f);m[o+11]=-1;}
    public static void perspectiveM(float[] m,int o,float fovy,float aspect,float n,float f){float t=(float)Math.tan(Math.toRadians(fovy/2))*n;frustumM(m,o,-t*aspect,t*aspect,-t,t,n,f);}
    public static void setLookAtM(float[] m,int o,float ex,float ey,float ez,float cx,float cy,float cz,float ux,float uy,float uz){float fx=cx-ex,fy=cy-ey,fz=cz-ez,k=1/(float)Math.sqrt(fx*fx+fy*fy+fz*fz);fx*=k;fy*=k;fz*=k;float sx=fy*uz-fz*uy,sy=fz*ux-fx*uz,sz=fx*uy-fy*ux;k=1/(float)Math.sqrt(sx*sx+sy*sy+sz*sz);sx*=k;sy*=k;sz*=k;float vx=sy*fz-sz*fy,vy=sz*fx-sx*fz,vz=sx*fy-sy*fx;
        float[] v={sx,vx,-fx,0,sy,vy,-fy,0,sz,vz,-fz,0,-(sx*ex+sy*ey+sz*ez),-(vx*ex+vy*ey+vz*ez),fx*ex+fy*ey+fz*ez,1};System.arraycopy(v,0,m,o,16);}
}
