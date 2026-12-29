package com.drivehub.kamera.birdseye;

import com.drivehub.kamera.rivela.BowlShaders;

/** GLSL ES 2.0 used by {@link MosaicRenderer}. */
final class MosaicShaders {
    private MosaicShaders() {}

    /** Brighter at night: dark parts gain most, lamps do not burn out. */
    private static final String LIFT = "uniform float uCrisp;vec3 lift(vec3 c){c=clamp(c*(1.0+uNight)/(1.0+uNight*c),0.0,1.0);return mix(c,c*c*(3.0-2.0*c),uCrisp);}";

    static final String GROUND_VERTEX =
            "uniform mat4 uMvp;attribute vec3 aPos;attribute vec2 aT0,aT1,aT2,aT3;attribute vec4 aW;"
            + "varying vec2 t0,t1,t2,t3,g;varying vec4 w;"
            + "void main(){gl_Position=uMvp*vec4(aPos,1.0);t0=aT0;t1=aT1;t2=aT2;t3=aT3;w=aW;g=aPos.xy;}";

    /** Bowl painted by the four cameras, evened out in brightness, with a soft shadow under the car. */
    static final String GROUND_FRAGMENT = BowlShaders.PRECISION
            + "uniform sampler2D tex0,tex1,tex2,tex3;uniform vec4 uLive,uGain,uCar;uniform float uBodyMask,uKeep,uShade,uNight,uHatch;uniform vec3 uFog;"
            + "varying vec2 t0,t1,t2,t3,g;varying vec4 w;\n"
            + PackedUyvyShader.SAMPLING + BirdseyeRearMask.GLSL + LIFT
            + "void main(){"
            // Metres keep the distance inside mediump range.
            + "vec2 q=(abs(g-uCar.xy)-uCar.zw)*0.001+0.30;"
            + "float d=length(max(q,vec2(0.0)))+min(max(q.x,q.y),0.0)-0.30;"
            // Haze belongs to the distance, never to the gap under the bumper.
            + "vec3 fog=mix(vec3(0.075,0.086,0.106),uFog,smoothstep(0.4,1.6,d));"
            + "vec4 k=max(w,vec4(0.0))*uLive;vec2 s=vec2(720.0,480.0);"
            + "if(uBodyMask>0.5)k.w*=rearBodyVisibility(t3*s);"
            + "vec3 c=vec3(0.0);float sum=dot(k,vec4(1.0));"
            + "if(k.x>0.002)c+=k.x*uGain.x*camera(tex0,t0*s);"
            + "if(k.y>0.002)c+=k.y*uGain.y*camera(tex1,t1*s);"
            + "if(k.z>0.002)c+=k.z*uGain.z*camera(tex2,t2*s);"
            + "if(k.w>0.002)c+=k.w*uGain.w*camera(tex3,t3*s);"
            + "c=sum>0.004?c/sum:fog;float seen=min(1.0,sum);c=mix(fog,uKeep>0.5?c:lift(c),seen);"
            // Filling the memory of the ground: only what a camera really sees.
            + "if(uKeep>0.5){if(seen<0.6)discard;gl_FragColor=vec4(c,1.0);return;}"
            + "c*=1.0-uShade*(1.0-smoothstep(-0.10,0.34,d));"
            // Stripes every 24 cm where no camera has a picture.
            + "if(uHatch>0.5&&seen<0.5&&d>0.02){float s=fract((g.x+g.y)*0.001*4.0);c=mix(vec3(0.10,0.115,0.135),vec3(0.46,0.49,0.53),step(0.5,s));}"
            + "gl_FragColor=vec4(c,1.0);}";

    /** The remembered ground under the car. */
    static final String MEMORY_VERTEX =
            "uniform mat4 uMvp;uniform vec3 uU,uV;attribute vec2 aPos;varying vec2 uv;"
            + "void main(){gl_Position=uMvp*vec4(aPos,0.0,1.0);uv=vec2(dot(uU,vec3(aPos,1.0)),dot(uV,vec3(aPos,1.0)));}";
    static final String MEMORY_FRAGMENT = BowlShaders.PRECISION
            + "uniform sampler2D tex;uniform vec3 uFog;uniform float uShade,uNight;varying vec2 uv;" + LIFT
            + "void main(){vec4 c=texture2D(tex,uv);gl_FragColor=vec4(mix(uFog,lift(c.rgb),c.a)*(1.0-uShade*0.6),1.0);}";

    static final String LENS_VERTEX =
            "attribute vec4 aLens;attribute float aUsable;varying vec2 uv,p;varying float usable;"
            + "void main(){gl_Position=vec4(aLens.xy,0.0,1.0);p=aLens.xy;uv=aLens.zw;usable=aUsable;}";
    static final String LENS_FRAGMENT = BowlShaders.PRECISION
            + "uniform sampler2D tex;uniform float uGain,uLive,uNight;uniform vec3 uFog;varying vec2 uv,p;varying float usable;\n"
            + PackedUyvyShader.SAMPLING + LIFT
            + "void main(){vec3 c=uFog;if(uLive>0.5&&usable>0.01){c=mix(uFog,lift(uGain*camera(tex,uv*vec2(720.0,480.0))),usable);}"
            + "float v=dot(p,p);c*=1.0-0.10*v*v*0.25;gl_FragColor=vec4(c,1.0);}";

    static final String SKY_VERTEX = "attribute vec2 aPos;varying float h;void main(){h=aPos.y*0.5+0.5;gl_Position=vec4(aPos,0.0,1.0);}";
    static final String SKY_FRAGMENT = BowlShaders.PRECISION
            + "uniform vec3 uFog,uTop;varying float h;void main(){gl_FragColor=vec4(mix(uFog,uTop,smoothstep(0.55,1.0,h)),1.0);}";

    /** Darkness with a few stars, for the little planet. */
    static final String SPACE_VERTEX = "attribute vec2 aPos;uniform vec2 uAt;varying vec2 p;void main(){p=vec2(aPos.x*uAt.x+uAt.y,aPos.y);gl_Position=vec4(aPos,0.0,1.0);}";
    static final String SPACE_FRAGMENT = BowlShaders.PRECISION
            + "varying vec2 p;float n(vec2 q){q=fract(q*vec2(0.1031,0.1130));q+=dot(q,q.yx+33.33);return fract((q.x+q.y)*q.y);}"
            + "void main(){vec2 g=p*22.0,i=floor(g);float a=n(i+7.0),b=n(i+51.0),s=step(0.80,n(i+113.0));"
            + "float d=length(fract(g)-vec2(0.2+0.6*a,0.2+0.6*b));float l=s*(0.25+0.75*b)*smoothstep(0.03+0.05*a,0.0,d);"
            + "gl_FragColor=vec4(vec3(0.027,0.035,0.055)*(1.15-0.25*p.y)+vec3(l),1.0);}";

    static final String CAR_VERTEX =
            "uniform mat4 uMvp;uniform vec3 uCenter,uPivot;uniform vec4 uTurn;attribute vec3 aPos,aNormal;attribute vec2 aUv;"
            + "varying vec2 uv;varying vec3 n,world;"
            // uTurn: steering cos/sin, rolling cos/sin
            + "vec3 turn(vec3 v){v=vec3(v.x,uTurn.z*v.y-uTurn.w*v.z,uTurn.w*v.y+uTurn.z*v.z);"
            + "return vec3(uTurn.x*v.x-uTurn.y*v.y,uTurn.y*v.x+uTurn.x*v.y,v.z);}"
            + "void main(){n=turn(aNormal);world=turn(aPos-uPivot)+uPivot;uv=aUv;gl_Position=uMvp*vec4(world+uCenter,1.0);}";

    /**
     * Studio look: soft sky from above, one long light over the roof, clear-coat reflections that grow towards the
     * silhouette. The model keeps one 16x16 palette cell per material, so the cell tells paint, glass and lamps apart.
     */
    static final String CAR_FRAGMENT = BowlShaders.PRECISION
            + "uniform sampler2D uAtlas;uniform vec3 uEye,uGlow;uniform vec2 uFinish;uniform float uAlpha;varying vec2 uv;varying vec3 n,world;"
            + "float cell(float c,float r){vec2 k=floor(uv*16.0);return step(abs(k.x-c)+abs(k.y-r),0.5);}"
            + "vec3 studio(vec3 r){float up=-r.z;vec3 c=mix(vec3(0.10,0.11,0.13),vec3(0.42,0.47,0.54),smoothstep(-0.15,0.75,up));"
            + "c+=vec3(0.95,0.97,1.0)*smoothstep(0.80,0.96,up)*smoothstep(0.62,0.20,abs(r.x));"
            + "c+=vec3(0.55,0.58,0.62)*smoothstep(0.10,0.0,abs(up-0.22))*0.55;return c;}"
            + "void main(){vec3 base=texture2D(uAtlas,vec2(uv.x,1.0-uv.y)).rgb;base=pow(base,vec3(2.2));"
            + "vec3 m=normalize(n),e=normalize(uEye-world);if(dot(m,e)<0.0)m=-m;"
            + "float paint=cell(1.0,2.0),glass=cell(7.0,0.0),gloss=max(cell(3.0,0.0),max(cell(14.0,0.0),cell(6.0,0.0)));"
            + "float tyre=cell(0.0,1.0),tail=max(cell(0.0,2.0),cell(15.0,1.0)),head=cell(3.0,2.0);"
            + "float up=-m.z,light=0.16+0.30*(up*0.5+0.5)+0.66*max(0.0,dot(m,normalize(vec3(-0.50,-0.30,-0.80))));"
            + "float f=pow(1.0-max(0.0,dot(m,e)),4.0);vec3 env=studio(reflect(-e,m));"
            + "vec3 c=base*light*mix(1.0,0.78,paint*uFinish.x);"
            + "float coat=paint*(0.055+0.55*f)+glass*(0.10+0.75*f)+gloss*(0.045+0.45*f)+(1.0-max(max(paint,glass),max(gloss,tyre)))*(0.03+0.22*f);"
            + "c+=env*coat;c+=paint*uFinish.x*base*env*0.55;c+=glass*vec3(0.010,0.016,0.024);c+=tyre*vec3(0.012)*light;"
            + "c+=tail*vec3(0.95,0.02,0.02)*uGlow.x+head*vec3(0.95,0.97,1.0)*uGlow.y;"
            + "c=c/(1.0+0.18*c);gl_FragColor=vec4(sqrt(clamp(c,0.0,1.0)),uAlpha);}";
}
