package com.drivehub.kamera.birdseye;
import android.opengl.GLES20;
import android.os.SystemClock;
import com.drivehub.kamera.mosaic.*;
import com.drivehub.kamera.parking.*;
import com.drivehub.kamera.steering.*;
import java.awt.image.BufferedImage;
import java.awt.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
/** Runs the real renderer and interface on a simulated 1920x720 MG4 screen. */
public final class MosaicSim implements MosaicRenderer.Frames {
    final byte[][] cam=new byte[4][]; long clock=1_000_000; int missing;
    public long copy(int c,ByteBuffer out,long after){if((missing>>c&1)!=0||clock<=after)return 0;out.position(0);out.put(cam[c]);out.position(0);return clock;}
    public long clockUs(){return clock;} public boolean allowed(){return true;}
    static final int W=1780,H=640,X=140,Y=80;
    final MosaicRenderer r=new MosaicRenderer(this,0); final MosaicChrome chrome=new MosaicChrome(); final PdcGeometry pdc=new PdcGeometry(l->new int[]{0,30,42,56,69,84,100,118,135,150}[l]);
    MosaicSim(String dir,String assets) throws Exception {
        for(int i=0;i<4;i++)cam[i]=Files.readAllBytes(Paths.get(dir,"cams/cam"+i+".uyvy"));
        SystemClock.fixed=1000;GLES20.simInit(2*W,2*H);r.onSurfaceCreated(null,null);r.onSurfaceChanged(null,2*W,2*H);
        if(r.error!=null)throw new IllegalStateException(r.error);
        r.setModel(VehicleModel.load(new android.content.res.AssetManager(assets)));
        r.setSurroundings(MosaicRenderer.prepare(BirdseyeCalibration.load(Paths.get(dir,"calib.bin"))));
        r.setBodyMask(false);r.setPdcGeometry(pdc);chrome.size(W,H);
    }
    void steer(double curvature,WheelGuides.Direction d){r.steering.setSolution(new SteeringModel().fromCurvature(curvature),d!=null,d);}
    int[] frame(MosaicState m,int frames){
        int n=m.zoomed>=0?1:m.layout.size();TileKind[] k=new TileKind[n];for(int i=0;i<n;i++)k[i]=m.layout.tile(m.zoomed>=0?m.zoomed:i);
        int[][] q=m.zoomed>=0?new int[][]{chrome.fullCell()}:chrome.cells(m);for(int[] c:q)for(int i=0;i<4;i++)c[i]*=2;r.setPlan(new MosaicRenderer.Plan(k,q,m.reversing)); // twice the size: plain antialiasing
        for(int i=0;i<frames;i++){clock+=33_000;SystemClock.fixed+=33;if(m.rearCm>0)pdc.set(new PdcSnapshot(levels,m.rearCm,0,SystemClock.fixed));r.onDrawFrame(null);if(r.error!=null)throw new IllegalStateException(r.error);}
        int[] b=new int[4*W*H],px=new int[W*H];GLES20.simRead(2*W,2*H,b);
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){int o=2*y*2*W+2*x,c=0;for(int k2=0;k2<24;k2+=8)c|=((b[o]>>k2&255)+(b[o+1]>>k2&255)+(b[o+2*W]>>k2&255)+(b[o+2*W+1]>>k2&255)+2)/4<<k2;px[y*W+x]=c;}return px;
    }
    int[] levels={6,3,4,8};
    void shot(MosaicState m,String file,int frames) throws Exception {
        int[] px=frame(m,frames);BufferedImage gl=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);gl.setRGB(0,0,W,H,px,0,W);
        BufferedImage o=new BufferedImage(1920,720,BufferedImage.TYPE_INT_RGB);Graphics2D g=o.createGraphics();
        Graphics2D v=(Graphics2D)g.create(X,Y,W,H);v.drawImage(gl,0,0,null);chrome.draw(new AwtPainter(v),m);
        AwtPainter p=new AwtPainter(g); // neutral stand-in for the car's own bars
        p.text("10:52",1866,40,28,false,Painter.RIGHT,0xFF8A939D);
        for(int i=0;i<4;i++)p.strokeRound(50,150+i*140,40,40,10,3,0xFF3A424C);
        javax.imageio.ImageIO.write(o,"png",new java.io.File(file));
    }
    public static void main(String[] a) throws Exception {
        MosaicSim s=new MosaicSim(a[0],a[1]);String out=a[2]+"/";MosaicState m=new MosaicState();m.rec=MosaicState.Rec.RECORDING;m.canEdit=true;
        m.scene=MosaicScene.REVERSE;m.reversing=true;m.layout=MosaicLayout.defaultFor(m.scene);m.rearCm=52;s.steer(1/7200.0,WheelGuides.Direction.REVERSE);s.shot(m,out+"1-marche-arriere.png",60);
        m.scene=MosaicScene.KERB;m.layout=MosaicLayout.defaultFor(m.scene);s.shot(m,out+"2-creneau.png",3);
        m.reversing=false;m.rearCm=-1;s.pdc.set(PdcSnapshot.EMPTY);s.steer(-1/9000.0,WheelGuides.Direction.FORWARD);
        m.scene=MosaicScene.MANUAL;m.layout=MosaicLayout.parse("full orbit",m.scene);s.shot(m,out+"3-vue-3d-avant.png",3);s.r.setCloseWalls(true);s.shot(m,out+"3-vue-3d.png",3);
        m.scene=MosaicScene.TURN_LEFT;m.layout=MosaicLayout.defaultFor(m.scene);s.shot(m,out+"4-clignotant.png",3);
        m.scene=MosaicScene.MANUAL;m.layout=MosaicLayout.parse("trio top front orbit",m.scene);m.editing=true;m.rec=MosaicState.Rec.RECORDING;s.shot(m,out+"5-reorganiser.png",3);
        m.choosing=1;s.shot(m,out+"6-choisir.png",3);m.choosing=-1;m.editing=false;
        m.layout=MosaicLayout.parse("corners orbit wheel_fl wheel_fr wheel_rl wheel_rr",m.scene);s.shot(m,out+"7-roues.png",3);
        System.out.println("gains "+java.util.Arrays.toString(new float[]{s.gain(0),s.gain(1),s.gain(2),s.gain(3)}));
    }
    float gain(int i) throws Exception{java.lang.reflect.Field f=MosaicRenderer.class.getDeclaredField("gains");f.setAccessible(true);return ((float[])f.get(r))[i];}
}
