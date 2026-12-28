"""Desktop GLES20: constants from the Ubuntu android.jar, calls forwarded to libGLESv2 through JNI."""
import subprocess,re,sys
out=sys.argv[1]
j=subprocess.run(['javap','-constants','-cp','/usr/lib/android-sdk/platforms/android-23/android.jar','android.opengl.GLES20'],capture_output=True,text=True).stdout
consts=re.findall(r'public static final int (\w+) = (-?\d+);',j)
simple='''void ActiveTexture(int)|void AttachShader(int,int)|void BindBuffer(int,int)|void BindTexture(int,int)|void BlendFuncSeparate(int,int,int,int)|void Clear(int)|void ClearColor(float,float,float,float)|void CompileShader(int)|int CreateProgram()|int CreateShader(int)|void CullFace(int)|void DeleteProgram(int)|void DeleteShader(int)|void DepthFunc(int)|void DepthMask(boolean)|void Disable(int)|void DisableVertexAttribArray(int)|void DrawArrays(int,int,int)|void Enable(int)|void EnableVertexAttribArray(int)|void FrontFace(int)|int GetError()|void LinkProgram(int)|void Scissor(int,int,int,int)|void TexParameteri(int,int,int)|void Uniform1f(int,float)|void Uniform1i(int,int)|void Uniform2f(int,float,float)|void Uniform3f(int,float,float,float)|void Uniform4f(int,float,float,float,float)|void UseProgram(int)|void BindFramebuffer(int,int)|void FramebufferTexture2D(int,int,int,int,int)|void ColorMask(boolean,boolean,boolean,boolean)|int CheckFramebufferStatus(int)|void Viewport(int,int,int,int)'''.split('|')
J=['package android.opengl;','import java.nio.*;','public class GLES20 {','static { System.loadLibrary("glshim"); }','public static native void simInit(int w,int h);','public static native void simRead(int w,int h,int[] argb);']
J+=[f'public static final int {n}={v};' for n,v in consts]
C=['''#include <jni.h>
#include <EGL/egl.h>
#include <GLES2/gl2.h>
#include <stdlib.h>
#include <stdio.h>
#define F(r,n) JNIEXPORT r JNICALL Java_android_opengl_GLES20_##n
static EGLint cfgA[]={EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_DEPTH_SIZE,16,EGL_SAMPLES,0,EGL_NONE};
F(void,simInit)(JNIEnv*e,jclass c,jint w,jint h){EGLDisplay d=eglGetDisplay(EGL_DEFAULT_DISPLAY);if(!eglInitialize(d,0,0)){fprintf(stderr,"EGL init %x\\n",eglGetError());exit(2);}eglBindAPI(EGL_OPENGL_ES_API);EGLConfig g;EGLint n=0;eglChooseConfig(d,cfgA,&g,1,&n);if(!n){cfgA[13]=0;eglChooseConfig(d,cfgA,&g,1,&n);}
EGLint pa[]={EGL_WIDTH,w,EGL_HEIGHT,h,EGL_NONE},ca[]={EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE};EGLSurface s=eglCreatePbufferSurface(d,g,pa);EGLContext x=eglCreateContext(d,g,0,ca);if(!eglMakeCurrent(d,s,s,x)){fprintf(stderr,"EGL %x\\n",eglGetError());exit(2);}GLint sm=0;glGetIntegerv(GL_SAMPLES,&sm);fprintf(stderr,"GL: %s, %d samples\\n",glGetString(GL_RENDERER),sm);}
F(void,simRead)(JNIEnv*e,jclass c,jint w,jint h,jintArray a){unsigned char*p=malloc(w*h*4);glReadPixels(0,0,w,h,GL_RGBA,GL_UNSIGNED_BYTE,p);jint*o=(*e)->GetIntArrayElements(e,a,0);for(int y=0;y<h;y++)for(int x=0;x<w;x++){unsigned char*q=p+((h-1-y)*w+x)*4;o[y*w+x]=0xff000000|q[0]<<16|q[1]<<8|q[2];}(*e)->ReleaseIntArrayElements(e,a,o,0);free(p);}
static void*addr(JNIEnv*e,jobject b,int size){if(!b)return 0;jclass k=(*e)->GetObjectClass(e,b);jint pos=(*e)->CallIntMethod(e,b,(*e)->GetMethodID(e,k,"position","()I"));return (char*)(*e)->GetDirectBufferAddress(e,b)+pos*size;}
static int esz(JNIEnv*e,jobject b){if(!b)return 1;jclass f=(*e)->FindClass(e,"java/nio/FloatBuffer"),s=(*e)->FindClass(e,"java/nio/ShortBuffer"),i=(*e)->FindClass(e,"java/nio/IntBuffer");return (*e)->IsInstanceOf(e,b,f)||(*e)->IsInstanceOf(e,b,i)?4:(*e)->IsInstanceOf(e,b,s)?2:1;}
F(void,glBufferData)(JNIEnv*e,jclass c,jint t,jint n,jobject b,jint u){glBufferData(t,n,addr(e,b,esz(e,b)),u);}
F(void,glVertexAttribPointer__IIIZII)(JNIEnv*e,jclass c,jint i,jint s,jint t,jboolean n,jint st,jint off){glVertexAttribPointer(i,s,t,n,st,(void*)(long)off);}
F(void,glVertexAttribPointer__IIIZILjava_nio_Buffer_2)(JNIEnv*e,jclass c,jint i,jint s,jint t,jboolean n,jint st,jobject b){glVertexAttribPointer(i,s,t,n,st,addr(e,b,esz(e,b)));}
F(void,glDrawElements)(JNIEnv*e,jclass c,jint m,jint n,jint t,jint off){glDrawElements(m,n,t,(void*)(long)off);}
F(void,glTexImage2D)(JNIEnv*e,jclass c,jint t,jint l,jint in,jint w,jint h,jint b,jint f,jint ty,jobject p){glTexImage2D(t,l,in,w,h,b,f,ty,addr(e,p,esz(e,p)));}
F(void,glTexSubImage2D)(JNIEnv*e,jclass c,jint t,jint l,jint x,jint y,jint w,jint h,jint f,jint ty,jobject p){glTexSubImage2D(t,l,x,y,w,h,f,ty,addr(e,p,1));}
F(void,glShaderSource)(JNIEnv*e,jclass c,jint s,jstring t){const char*z=(*e)->GetStringUTFChars(e,t,0);glShaderSource(s,1,&z,0);(*e)->ReleaseStringUTFChars(e,t,z);}
F(jstring,glGetShaderInfoLog)(JNIEnv*e,jclass c,jint s){char b[8192]={0};glGetShaderInfoLog(s,8191,0,b);return (*e)->NewStringUTF(e,b);}
F(jstring,glGetProgramInfoLog)(JNIEnv*e,jclass c,jint s){char b[8192]={0};glGetProgramInfoLog(s,8191,0,b);return (*e)->NewStringUTF(e,b);}
#define OUT(n,call) F(void,n)(JNIEnv*e,jclass c,jint a,jint b,jintArray r,jint o){GLint v=0;call(a,b,&v);jint j=v;(*e)->SetIntArrayRegion(e,r,o,1,&j);}
OUT(glGetShaderiv,glGetShaderiv) OUT(glGetProgramiv,glGetProgramiv)
F(void,glGetShaderPrecisionFormat)(JNIEnv*e,jclass c,jint s,jint t,jintArray r,jint o,jintArray p,jint q){GLint a[2],b;glGetShaderPrecisionFormat(s,t,a,&b);(*e)->SetIntArrayRegion(e,r,o,2,a);(*e)->SetIntArrayRegion(e,p,q,1,&b);}
#define GEN(n) F(void,n)(JNIEnv*e,jclass c,jint k,jintArray r,jint o){GLuint v[16];n(k,v);(*e)->SetIntArrayRegion(e,r,o,k,(jint*)v);}
GEN(glGenBuffers) GEN(glGenTextures) GEN(glGenFramebuffers)
#define DEL(n) F(void,n)(JNIEnv*e,jclass c,jint k,jintArray r,jint o){GLuint v[16];(*e)->GetIntArrayRegion(e,r,o,k,(jint*)v);n(k,v);}
DEL(glDeleteBuffers) DEL(glDeleteTextures)
#define LOC(n) F(jint,n)(JNIEnv*e,jclass c,jint p,jstring t){const char*z=(*e)->GetStringUTFChars(e,t,0);jint r=n(p,z);(*e)->ReleaseStringUTFChars(e,t,z);return r;}
LOC(glGetUniformLocation) LOC(glGetAttribLocation)
#define UV(n) F(void,n)(JNIEnv*e,jclass c,jint l,jint k,jfloatArray a,jint o){jfloat*v=(*e)->GetFloatArrayElements(e,a,0);n(l,k,v+o);(*e)->ReleaseFloatArrayElements(e,a,v,JNI_ABORT);}
UV(glUniform3fv) UV(glUniform4fv)
F(void,glUniformMatrix4fv)(JNIEnv*e,jclass c,jint l,jint k,jboolean t,jfloatArray a,jint o){jfloat*v=(*e)->GetFloatArrayElements(e,a,0);glUniformMatrix4fv(l,k,t,v+o);(*e)->ReleaseFloatArrayElements(e,a,v,JNI_ABORT);}
''']
for s in simple:
    m=re.match(r'(\w+) (\w+)\((.*)\)',s);r,n,a=m.groups();a=[x for x in a.split(',') if x]
    J.append(f"public static native {r} gl{n}({','.join(f'{t} p{i}' for i,t in enumerate(a))});")
    jr={'void':'void','int':'jint'}[r]
    C.append(f"F({jr},gl{n})(JNIEnv*e,jclass c{''.join(f',j{t} p{i}' for i,t in enumerate(a))}){{{'return ' if r=='int' else ''}gl{n}({','.join(f'p{i}' for i in range(len(a)))});}}")
J.append('''public static native void glBufferData(int t,int n,Buffer b,int u);
public static native void glVertexAttribPointer(int i,int s,int t,boolean n,int st,int off);
public static native void glVertexAttribPointer(int i,int s,int t,boolean n,int st,Buffer b);
public static native void glDrawElements(int m,int n,int t,int off);
public static native void glTexImage2D(int t,int l,int in,int w,int h,int b,int f,int ty,Buffer p);
public static native void glTexSubImage2D(int t,int l,int x,int y,int w,int h,int f,int ty,Buffer p);
public static native void glShaderSource(int s,String t);
public static native String glGetShaderInfoLog(int s);
public static native String glGetProgramInfoLog(int s);
public static native void glGetShaderiv(int a,int b,int[] r,int o);
public static native void glGetProgramiv(int a,int b,int[] r,int o);
public static native void glGetShaderPrecisionFormat(int s,int t,int[] r,int o,int[] p,int q);
public static native void glGenBuffers(int n,int[] r,int o);
public static native void glGenFramebuffers(int n,int[] r,int o);
public static native void glGenTextures(int n,int[] r,int o);
public static native void glDeleteBuffers(int n,int[] r,int o);
public static native void glDeleteTextures(int n,int[] r,int o);
public static native int glGetUniformLocation(int p,String n);
public static native int glGetAttribLocation(int p,String n);
public static native void glUniform3fv(int l,int k,float[] a,int o);
public static native void glUniform4fv(int l,int k,float[] a,int o);
public static native void glUniformMatrix4fv(int l,int k,boolean t,float[] a,int o);
}''')
open(out+'/android/opengl/GLES20.java','w').write('\n'.join(J));open(out+'/glshim.c','w').write('\n'.join(C))
