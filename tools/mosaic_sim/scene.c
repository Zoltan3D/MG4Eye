// Four synthetic MG4 fisheye cameras in a car park, 720x480 UYVY like the car. No real footage involved.
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
typedef struct{float x,y,z;}V;
static V v(float x,float y,float z){V a={x,y,z};return a;}static V add(V a,V b){return v(a.x+b.x,a.y+b.y,a.z+b.z);}static V mul(V a,float k){return v(a.x*k,a.y*k,a.z*k);}
static float dot(V a,V b){return a.x*b.x+a.y*b.y+a.z*b.z;}static V nrm(V a){return mul(a,1/sqrtf(dot(a,a)));}
static float hash(int x,int y){unsigned n=x*374761393u+y*668265263u;n=(n^(n>>13))*1274126177u;return ((n^(n>>16))&65535)/65535.f;}
static float noise(float x,float y){int i=floorf(x),j=floorf(y);float a=x-i,b=y-j;a=a*a*(3-2*a);b=b*b*(3-2*b);return (hash(i,j)*(1-a)+hash(i+1,j)*a)*(1-b)+(hash(i,j+1)*(1-a)+hash(i+1,j+1)*a)*b;}
static float fbm(float x,float y){return .5f*noise(x,y)+.25f*noise(2*x+7,2*y)+.15f*noise(4*x,4*y+3)+.1f*noise(9*x,9*y);}
typedef struct{V c,h;V col;int kind;}Box; // kind 0 paint,1 glass,2 wall,3 kerb,4 hedge,5 tyre,6 bin
static Box B[80];static int nb;
static void box(float x,float y,float z,float hx,float hy,float hz,V c,int k){B[nb].c=v(x,y,z);B[nb].h=v(hx,hy,hz);B[nb].col=c;B[nb++].kind=k;}
static void car(float x,float y,V c){box(x,y,.62,.90,2.15,.34,c,0);box(x,y+.15,1.17,.78,1.25,.27,v(.05,.06,.08),1);box(x,y+.2,1.46,.72,1.0,.035,mul(c,.95),0);
 for(int s=-1;s<=1;s+=2)for(int e=-1;e<=1;e+=2)box(x+s*.84,y+e*1.35,.32,.10,.32,.32,v(.03,.03,.03),5);
 box(x,y-2.16,.66,.80,.02,.07,v(.95,.96,1.0),7);box(x,y+2.16,.74,.80,.02,.06,v(.8,.03,.03),7);}
static V sun;
static V ground(float x,float y){float a=fbm(x*3,y*3),g=noise(x*70,y*70);float t=.235f+.05f*a+.05f*(g-.5f);V c=v(t,t*1.005f,t*1.02f);
 float wear=noise(x*11,y*11)*.18f; // bay lines every 2.6 m, bay from y=-2.5 to 2.6
 float lx=fmodf(fabsf(x-1.3f)+1.3f,2.6f);if(fabsf(lx-1.3f)<.055f&&y>-2.7f&&y<2.75f)c=v(.80-wear,.80-wear,.78-wear);
 if(fabsf(y-2.75f)<.055f&&x>-8&&x<9)c=v(.80-wear,.80-wear,.78-wear);
 if(fabsf(y+7.6f)<.06f&&fmodf(fabsf(x+40),3.f)<1.7f)c=v(.78-wear,.78-wear,.76-wear);
 float ax=x+.9f,ay=y+5.f;if(fabsf(ay)<.07f&&fabsf(ax)<.9f)c=v(.78,.78,.76);if(ax>-1.3f&&ax<-.8f&&fabsf(ay)<(ax+1.3f)*.75f)c=v(.78,.78,.76);
 float mx=x-.2f,my=y-4.3f,mr=sqrtf(mx*mx+my*my);if(fabsf(mr-.33f)<.045f)c=v(.13,.13,.135);
 float cr=fabsf(y-3.7f-.5f*noise(x*.8f,3)-.15f*noise(x*5,9));if(cr<.012f)c=mul(c,.55f);
 if(noise(x*.9f+4,y*.9f)>.80f)c=mul(c,.86f);
 if(y>5.3f){float q=.42f+.05f*hash(floorf(x*2.5f),floorf(y*2.5f));float fx=fabsf(fmodf(x*2.5f+400,1.f)-.5f),fy=fabsf(fmodf(y*2.5f,1.f)-.5f);c=v(q*1.02,q,q*.95);if(fx>.47f||fy>.47f)c=mul(c,.7f);}
 return c;}
static V sky(V d){float t=d.z<0?0:d.z;V c=add(mul(v(.80,.84,.88),1-powf(t,.45f)),mul(v(.33,.50,.76),powf(t,.45f)));float cl=fbm(d.x/(t+.12f)*1.2f,d.y/(t+.12f)*1.2f);float k=cl>.52f?(cl-.52f)*3.2f:0;if(k>.8f)k=.8f;c=add(mul(c,1-k),mul(v(.96,.96,.97),k));
 float az=atan2f(d.x,d.y)*9;int b=floorf(az);float h=.05f+.17f*hash(b,3);if(d.z<h&&d.z>-.05f){float s=.36f+.2f*hash(b,7);V w=v(s*1.05,s,s*.93);float wx=fmodf((az-b)*5,1),wy=fmodf(d.z*42,1);if(wx>.3f&&wx<.75f&&wy>.35f&&wy<.85f&&d.z<h-.02f)w=mul(w,.45f);c=w;}
 else if(d.z<.10f+.05f*noise(az*4,1)&&d.z>-.05f)c=v(.16,.24,.13);return c;}
static float hit(V o,V d,int*id,V*n){float best=1e9;*id=-1;if(d.z<-1e-5f){best=-o.z/d.z;*id=1000;*n=v(0,0,1);}
 for(int i=0;i<nb;i++){float t0=1e-3,t1=best;int ax=-1;float sg=0;V l=add(B[i].c,mul(B[i].h,-1)),h=add(B[i].c,B[i].h);float*oo=&o.x,*dd=&d.x,*ll=&l.x,*hh=&h.x;int ok=1;
  for(int a=0;a<3;a++){if(fabsf(dd[a])<1e-7f){if(oo[a]<ll[a]||oo[a]>hh[a]){ok=0;break;}continue;}float a0=(ll[a]-oo[a])/dd[a],a1=(hh[a]-oo[a])/dd[a];float s=-1;if(a0>a1){float t=a0;a0=a1;a1=t;s=1;}if(a0>t0){t0=a0;ax=a;sg=s;}if(a1<t1)t1=a1;if(t0>t1){ok=0;break;}}
  if(ok&&ax>=0&&t0<best){best=t0;*id=i;*n=v(ax==0?sg:0,ax==1?sg:0,ax==2?sg:0);}}
 return best;}
static V shade(V o,V d,int depth){int id;V n;float t=hit(o,d,&id,&n);if(id<0)return sky(d);V p=add(o,mul(d,t));V c;
 if(id==1000){if(fabsf(p.x)>45||fabsf(p.y)>45)return sky(v(d.x,d.y,.01));c=ground(p.x,p.y);}
 else{c=B[id].col;int k=B[id].kind;if(k==2){float r=floorf(p.z/.075f),u=(fabsf(n.x)>.5f?p.y:p.x)/.22f+fmodf(r,2)*.5f;float f=.85f+.3f*hash(floorf(u)+500,r);c=mul(c,f);if(fmodf(p.z,.075f)<.010f||fmodf(u+1000,1.f)<.05f)c=v(.62,.59,.54);}
  if(k==4)c=mul(c,.55f+.9f*fbm(p.x*9+p.y*7,p.z*11+p.y*3));if(k==3)c=mul(c,.9f+.2f*noise(p.y*20,p.x*20));if(k==7)return c;}
 int sid;V sn;float ndl=dot(n,sun);if(ndl<0)ndl=0;if(ndl>0){float st=hit(add(p,mul(n,.002)),sun,&sid,&sn);if(sid>=0&&sid<1000&&st<60)ndl=0;}
 float ao=1;if(id==1000)for(int i=0;i<nb;i++)if(B[i].kind==0&&B[i].h.z>.2){float dx=fabsf(p.x-B[i].c.x)-B[i].h.x,dy=fabsf(p.y-B[i].c.y)-B[i].h.y;dx=dx>0?dx:0;dy=dy>0?dy:0;float q=sqrtf(dx*dx+dy*dy);if(q<.5f)ao*=.45f+1.1f*q;}
 V r=mul(c,(.55f+.12f*n.z)*ao+.85f*ndl);
 if(depth<1&&id<1000&&(B[id].kind==0||B[id].kind==1)){V rd=add(d,mul(n,-2*dot(d,n)));float f=powf(1-fabsf(dot(d,n)),4);float k=B[id].kind==1?.12f+.7f*f:.05f+.5f*f;r=add(mul(r,1-k),mul(shade(add(p,mul(n,.002)),rd,depth+1),k));}
 float fog=1-expf(-t*.008f);return add(mul(r,1-fog),mul(v(.78,.81,.85),fog));}
int main(int c,char**a){ // world in metres here: x right, y towards the rear, z UP
 sun=nrm(v(-.45,.35,.72));
 car(-2.62,.15,v(.62,.05,.05));car(2.66,-.1,v(.78,.79,.80));car(5.25,.2,v(.09,.17,.32));car(-7.85,0,v(.85,.86,.84));car(-1.4,-10.2,v(.16,.30,.20));car(4.9,-10,v(.5,.5,.52));
 box(0,5.32,.06,30,.08,.06,v(.62,.61,.59),3);box(0,9.2,1.25,30,.15,1.25,v(.55,.30,.22),2);box(-6.2,8.5,.65,2.6,.42,.65,v(.17,.31,.12),4);
 box(1.15,5.75,.52,.055,.055,.52,v(.85,.45,.05),3);box(-1.55,5.75,.52,.055,.055,.52,v(.85,.45,.05),3);box(3.7,8.4,.55,.32,.34,.55,v(.10,.38,.22),6);
 box(-5.25,-1.2,.0,.02,.02,.02,v(0,0,0),6);
 FILE*f=fopen(a[1],"rb");double k[65];if(fread(k,8,65,f)!=65)return 1;fclose(f);
 double exposure[4]={.80,1.22,1.0,1.08};
 for(int q=0;q<4;q++){double*p=k+1+q*16;double rx=p[10],ry=p[11],rz=p[12],th=sqrt(rx*rx+ry*ry+rz*rz),R[9];{double x=rx/th,y=ry/th,z=rz/th,C=cos(th),S=sin(th),W=1-C;double m[9]={C+x*x*W,x*y*W-z*S,x*z*W+y*S,y*x*W+z*S,C+y*y*W,y*z*W-x*S,z*x*W-y*S,z*y*W+x*S,C+z*z*W};memcpy(R,m,72);}
  double*t=p+13,o[3];for(int i=0;i<3;i++)o[i]=-(R[i]*t[0]+R[3+i]*t[1]+R[6+i]*t[2]);
  unsigned char*out=malloc(720*480*2);float*rgb=malloc(720*480*12);
  for(int y=0;y<480;y++)for(int x=0;x<720;x++){V s=v(0,0,0);double nx0=(x-p[2])/p[0],ny0=(y-p[3])/p[1];
   for(int e=0;e<4;e++){double nx=nx0+((e&1)-.5)*.5/p[0],ny=ny0+((e>>1)-.5)*.5/p[1],r=hypot(nx,ny),h=r;for(int i=0;i<12;i++){double h2=h*h;double g=h*(1+h2*(p[6]+h2*(p[7]+h2*(p[8]+h2*p[9]))))-r;double dg=1+h2*(3*p[6]+h2*5*p[7]);h-=g/dg;}
    if(h>1.68)continue;double sc=r<1e-9?1:sin(h)/r;double L[3]={nx*sc,ny*sc,cos(h)},w[3];for(int i=0;i<3;i++)w[i]=R[i]*L[0]+R[3+i]*L[1]+R[6+i]*L[2];
    V col=shade(v(o[0]/1000,o[1]/1000,-o[2]/1000),nrm(v(w[0],w[1],-w[2])),0);s=add(s,mul(col,.25));}
   float vg=1-.20f*(nx0*nx0+ny0*ny0)/2.6f;float*z=rgb+(y*720+x)*3;float n=(hash(x+q*1000,y)-.5f)*.012f;float cc[3]={s.x,s.y,s.z};for(int i=0;i<3;i++){float l=cc[i]*vg*exposure[q];l=powf(l<0?0:l,.72f)*.95f+n;z[i]=(l<0?0:l>1?1:l)*255;}}
  for(int y=0;y<480;y++)for(int x=0;x<720;x+=2){float*z=rgb+(y*720+x)*3;float Y0=16+.257f*z[0]+.504f*z[1]+.098f*z[2],Y1=16+.257f*z[3]+.504f*z[4]+.098f*z[5];float r=(z[0]+z[3])/2,g=(z[1]+z[4])/2,b=(z[2]+z[5])/2;unsigned char*u=out+(y*720+x)*2;u[0]=128-.148f*r-.291f*g+.439f*b;u[1]=Y0;u[2]=128+.439f*r-.368f*g-.071f*b;u[3]=Y1;}
  char nm[300];snprintf(nm,300,"%s/cam%d.uyvy",a[2],q);f=fopen(nm,"wb");fwrite(out,1,720*480*2,f);fclose(f);free(out);free(rgb);}
 return 0;}
