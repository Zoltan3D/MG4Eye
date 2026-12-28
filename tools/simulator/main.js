(()=>{
const $=id=>document.getElementById(id),cv=$('gl'),ui=$('ui'),g2=ui.getContext('2d');
gl=cv.getContext('webgl',{antialias:true,alpha:false,depth:true,powerPreference:'high-performance',preserveDrawingBuffer:!!window.SHOT});
if(!gl){$('fail').hidden=false;return}
// ---------- vehicle ----------
const CAL=Uint8Array.from(atob(DATA.cal),c=>c.charCodeAt(0));
const calibration=call(C.birdseye_2f_BirdseyeCalibration,'parse',new Int8Array(CAL.buffer));
const car={x:0,y:0,a:0,v:0,steer:0,gear:'P',left:false,right:false,hits:0,shake:0};
const WB=2.705,REAR=1.40,FRONT=2.13,HALF=.918; // rear axle behind the centre
const Lf=REAR+(-0),place=k=>{demo=null;const s=T.START[k];Object.assign(car,{x:s.x,y:s.y,a:s.a,v:0,steer:0,gear:'P',left:false,right:false});app.close();cam.a=s.a};
const keys={};const down=(...k)=>k.some(x=>keys[x]);
// ---------- programs ----------
const prog=(v,f)=>{const mk=(t,s)=>{const o=gl.createShader(t);gl.shaderSource(o,s);gl.compileShader(o);if(!gl.getShaderParameter(o,gl.COMPILE_STATUS))throw new Error(gl.getShaderInfoLog(o));return o};const p=gl.createProgram();gl.attachShader(p,mk(gl.VERTEX_SHADER,v));gl.attachShader(p,mk(gl.FRAGMENT_SHADER,f));gl.linkProgram(p);if(!gl.getProgramParameter(p,gl.LINK_STATUS))throw new Error(gl.getProgramInfoLog(p));const u={};for(let i=0;i<gl.getProgramParameter(p,gl.ACTIVE_UNIFORMS);i++){const n=gl.getActiveUniform(p,i).name;u[n]=gl.getUniformLocation(p,n)}const a={};for(let i=0;i<gl.getProgramParameter(p,gl.ACTIVE_ATTRIBUTES);i++){const n=gl.getActiveAttrib(p,i).name;a[n]=gl.getAttribLocation(p,n)}return{p,u,a}};
const world=prog(`uniform mat4 uV,uM;attribute vec3 aP,aN;attribute vec4 aC;varying vec3 w,n;varying vec4 c;void main(){vec4 q=uM*vec4(aP,1.);w=q.xyz;n=mat3(uM)*aN;c=aC;gl_Position=uV*q;}`,
`precision highp float;uniform vec3 uE;varying vec3 w,n;varying vec4 c;
float h(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float ns(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h(i),h(i+vec2(1,0)),f.x),mix(h(i+vec2(0,1)),h(i+vec2(1,1)),f.x),f.y);}
vec3 sky(vec3 d){return mix(vec3(.80,.86,.92),vec3(.36,.56,.82),smoothstep(0.,.55,d.z));}
void main(){vec3 m=normalize(n),e=normalize(uE-w),b=c.rgb;float k=floor(c.a+.5);
if(k==9.){gl_FragColor=vec4(0.,0.,0.,b.r);return;}
if(k==1.){b*=.86+.22*ns(w.xy*.7)+.12*(ns(w.xy*24.)-.5);}
if(k==2.)b*=.75+.5*ns(w.xy*2.3);
if(k==4.){vec2 q=abs(fract(w.xy*1.7)-.5);b*=(max(q.x,q.y)>.47?.82:1.)*(.94+.12*h(floor(w.xy*1.7)));}
if(k==6.)b*=.6+.8*ns(w.xy*5.+w.z*3.);
if(k==7.){float r=floor(w.z*9.),u=(w.x+w.y)*3.5+mod(r,2.)*.5;b*=.85+.3*h(vec2(floor(u),r));if(fract(w.z*9.)<.12||fract(u)<.05)b=vec3(.66,.63,.58);}
float gloss=0.;
if(k==5.){float u=(abs(m.x)>.5?w.y:w.x)*.42,v=w.z*.36;vec2 f=vec2(fract(u),fract(v));b*=.94+.1*ns(w.xy*3.+w.z);if(f.x>.28&&f.x<.72&&f.y>.30&&f.y<.82&&w.z>.6){b=mix(vec3(.10,.13,.17),vec3(.30,.36,.42),h(floor(vec2(u,v))));gloss=.35;}else if(f.x>.24&&f.x<.76&&f.y>.26&&f.y<.86&&w.z>.6)b*=1.18;}
float s=max(0.,dot(m,normalize(vec3(-.45,.38,.80))));vec3 l=vec3(.50,.55,.62)*(.62+.38*m.z)+vec3(.95,.88,.76)*s*.82;
vec3 o=b*l;float fr=pow(1.-max(0.,dot(m,e)),4.);if(k==3.)gloss=.16+.7*fr;else if(k==0.&&m.z<.95)gloss=max(gloss,.22*fr);
o=mix(o,sky(reflect(-e,m)),gloss);float d=length(uE-w);o=mix(o,vec3(.80,.86,.92),1.-exp(-d*.0045));gl_FragColor=vec4(pow(o,vec3(.88)),1.);}`);
const skyP=prog(`attribute vec2 aP;varying vec2 p;void main(){p=aP;gl_Position=vec4(aP,.9999,1.);}`,`precision highp float;uniform mat3 uR;uniform vec2 uT;uniform float uO;varying vec2 p;void main(){vec3 d=normalize(uR*vec3((p-vec2(0.,uO))*uT,1.));gl_FragColor=vec4(pow(mix(vec3(.80,.86,.92),vec3(.36,.56,.82),smoothstep(0.,.55,d.z)),vec3(.88)),1.);}`);
// packs the picture exactly like the MG4 cameras do: U Y V Y, two pixels per texel
const TILE=matchMedia('(pointer:coarse)').matches?448:768;
const eye=prog(`attribute vec2 aP;void main(){gl_Position=vec4(aP,0.,1.);}`,`precision highp float;uniform sampler2D uA;uniform vec4 uF,uK;
vec3 at(vec2 q){vec2 m=(q-uF.zw)/uF.xy;float r=length(m);if(r>1.64)return vec3(0.);float t=r;for(int i=0;i<5;i++){float a=t*t;t-=(t*(1.+a*(uK.x+a*(uK.y+a*(uK.z+a*uK.w))))-r)/(1.+3.*uK.x*a+5.*uK.y*a*a);}
if(t>1.68)return vec3(0.);vec3 d=vec3(r<1e-5?vec2(0.):m/r*sin(t),cos(t)),s=abs(d);vec2 f;vec2 o;
if(d.z>=s.x&&d.z>=s.y){f=d.xy/d.z;o=vec2(0.,0.);}else if(s.x>=s.y){if(d.x>0.){f=vec2(-d.z,d.y)/d.x;o=vec2(1.,0.);}else{f=vec2(d.z,d.y)/-d.x;o=vec2(2.,0.);}}else if(d.y<0.){f=vec2(d.x,d.z)/-d.y;o=vec2(0.,1.);}else{f=vec2(d.x,-d.z)/d.y;o=vec2(1.,1.);}
vec2 v=clamp(vec2(f.x,-f.y)*.5+.5,.002,.998);return texture2D(uA,(o+v)/vec2(3.,2.)).rgb;}
void main(){vec2 p=floor(gl_FragCoord.xy);vec3 a=at(vec2(p.x*2.,p.y)),b=at(vec2(p.x*2.+1.,p.y)),m=(a+b)*.5;const vec3 Y=vec3(.257,.504,.098);
gl_FragColor=vec4(.502+dot(m,vec3(-.148,-.291,.439)),.0627+dot(a,Y),.502+dot(m,vec3(.439,-.368,-.071)),.0627+dot(b,Y));}`);
const mini=prog(`uniform mat4 uV,uM;attribute vec3 aP,aN;attribute float aC;varying vec3 n,w;varying float c;void main(){vec4 q=uM*vec4(aP,1.);w=q.xyz;n=mat3(uM)*aN;c=aC;gl_Position=uV*q;}`,
`precision highp float;uniform sampler2D uA;uniform vec3 uE;uniform vec2 uB;varying vec3 n,w;varying float c;void main(){float k=floor(c+.5),r=floor(k/16.),q=k-r*16.;vec3 b=pow(texture2D(uA,vec2((q+.5)/16.,1.-(r+.5)/16.)).rgb,vec3(2.2)),m=normalize(n),e=normalize(uE-w);if(dot(m,e)<0.)m=-m;
float paint=float(k==33.),glass=float(k==7.),black=max(float(k==3.),max(float(k==14.),float(k==6.)));float s=max(0.,dot(m,normalize(vec3(-.45,.38,.80))));vec3 o=b*(vec3(.42,.46,.52)*(.6+.4*m.z)+vec3(1.0,.93,.82)*s);
vec3 rr=reflect(-e,m),sk=mix(vec3(.45,.45,.44),mix(vec3(.80,.86,.92),vec3(.36,.56,.82),smoothstep(0.,.55,rr.z)),smoothstep(-.05,.05,rr.z));float f=pow(1.-max(0.,dot(m,e)),4.);o+=sk*(paint*(.06+.5*f)+glass*(.12+.7*f)+black*(.06+.4*f)+.02);
if(k==32.||k==31.)o+=vec3(.55,.02,.02)*(.35+uB.x);if(k==35.)o+=vec3(.6);gl_FragColor=vec4(pow(o/(1.+.2*o),vec3(.4545)),1.);}`);
const buf=(d,t=gl.ARRAY_BUFFER)=>{const b=gl.createBuffer();gl.bindBuffer(t,b);gl.bufferData(t,d,gl.STATIC_DRAW);return b};
const flat=buf(T.flat),solid=buf(T.solid),moving=buf(T.moving),quad=buf(new Float32Array([-1,-1,1,-1,-1,1,1,1]));
// render targets for the virtual cameras
const atlas=gl.createTexture();gl.bindTexture(gl.TEXTURE_2D,atlas);gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA,TILE*3,TILE*2,0,gl.RGBA,gl.UNSIGNED_BYTE,null);for(const[k,v]of[[gl.TEXTURE_MIN_FILTER,gl.LINEAR],[gl.TEXTURE_MAG_FILTER,gl.LINEAR],[gl.TEXTURE_WRAP_S,gl.CLAMP_TO_EDGE],[gl.TEXTURE_WRAP_T,gl.CLAMP_TO_EDGE]])gl.texParameteri(gl.TEXTURE_2D,k,v);
const db=gl.createRenderbuffer();gl.bindRenderbuffer(gl.RENDERBUFFER,db);gl.renderbufferStorage(gl.RENDERBUFFER,gl.DEPTH_COMPONENT16,TILE*3,TILE*2);
const fb=gl.createFramebuffer();gl.bindFramebuffer(gl.FRAMEBUFFER,fb);gl.framebufferTexture2D(gl.FRAMEBUFFER,gl.COLOR_ATTACHMENT0,gl.TEXTURE_2D,atlas,0);gl.framebufferRenderbuffer(gl.FRAMEBUFFER,gl.DEPTH_ATTACHMENT,gl.RENDERBUFFER,db);const fe=gl.createFramebuffer();gl.bindFramebuffer(gl.FRAMEBUFFER,null);
// ---------- drawing the town ----------
const mul=(a,b)=>{const r=new Float32Array(16);J[ID('android/opengl/Matrix')].multiplyMM$6(r,0,a,0,b,0);return r},I4=new Float32Array([1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]);
const pose=(x,y,a,flip)=>{const c=Math.cos(a),s=Math.sin(a);return new Float32Array([c,s,0,0,-s,c,0,0,0,0,1,0,x,y,0,1])};
const off=()=>{for(let i=0;i<8;i++)gl.disableVertexAttribArray(i)};
const bindW=b=>{gl.bindBuffer(gl.ARRAY_BUFFER,b);for(const[n,s,o]of[['aP',3,0],['aN',3,12],['aC',4,24]]){gl.enableVertexAttribArray(world.a[n]);gl.vertexAttribPointer(world.a[n],s,gl.FLOAT,false,40,o)}};
const others=[{s:0,v:7.5},{s:120,v:8.2},{s:250,v:7}];const LOOP=[[-66,-46],[66,-46],[66,46],[-66,46]],loopAt=d=>{const P=LOOP;let L=[];for(let i=0;i<4;i++)L.push(Math.hypot(P[(i+1)%4][0]-P[i][0],P[(i+1)%4][1]-P[i][1]));const tot=L.reduce((a,b)=>a+b);d%=tot;let i=0;while(d>L[i])d-=L[i++];const p=P[i],q=P[(i+1)%4],t=d/L[i];let a=Math.atan2(q[1]-p[1],q[0]-p[0]);const turn=Math.min(1,Math.min(d,99)/6);if(i>=0&&d<6)a-=Math.PI/2*(1-turn)*.5;if(L[i]-d<6)a+=Math.PI/2*(1-(L[i]-d)/6)*.5;return{x:p[0]+(q[0]-p[0])*t,y:p[1]+(q[1]-p[1])*t,a}};
const town=(V,E,R,tx,ty,oy=0)=>{off();gl.disable(gl.BLEND);gl.disable(gl.DEPTH_TEST);gl.disable(gl.CULL_FACE);gl.useProgram(skyP.p);gl.uniformMatrix3fv(skyP.u.uR,false,R);gl.uniform2f(skyP.u.uT,tx,ty);gl.uniform1f(skyP.u.uO,oy);gl.bindBuffer(gl.ARRAY_BUFFER,quad);gl.enableVertexAttribArray(skyP.a.aP);gl.vertexAttribPointer(skyP.a.aP,2,gl.FLOAT,false,0,0);gl.drawArrays(gl.TRIANGLE_STRIP,0,4);off();
 gl.useProgram(world.p);gl.uniformMatrix4fv(world.u.uV,false,V);gl.uniformMatrix4fv(world.u.uM,false,I4);gl.uniform3fv(world.u.uE,E);gl.enable(gl.BLEND);gl.blendFunc(gl.SRC_ALPHA,gl.ONE_MINUS_SRC_ALPHA);bindW(flat);gl.drawArrays(gl.TRIANGLES,0,T.flat.length/10);gl.disable(gl.BLEND);
 gl.enable(gl.DEPTH_TEST);gl.depthFunc(gl.LEQUAL);gl.depthMask(true);bindW(solid);gl.drawArrays(gl.TRIANGLES,0,T.solid.length/10);bindW(moving);for(const o of others){const p=loopAt(o.s);gl.uniformMatrix4fv(world.u.uM,false,pose(p.x,p.y,p.a));gl.drawArrays(gl.TRIANGLES,0,T.moving.length/10)}off();gl.disable(gl.DEPTH_TEST)};
// ---------- virtual fisheye cameras, same calibration as the app ----------
const P90=new Float32Array(16);J[ID('android/opengl/Matrix')].perspectiveM$6(P90,0,90,1,.04,220);
const FACES=[[[1,0,0],[0,1,0],[0,0,1],0,0],[[0,0,-1],[0,1,0],[1,0,0],1,0],[[0,0,1],[0,1,0],[-1,0,0],2,0],[[1,0,0],[0,0,1],[0,-1,0],0,1],[[1,0,0],[0,0,-1],[0,1,0],1,1]];
const CAMS=[0,1,2,3].map(i=>{const p=call(calibration,'cameraParameters',i);return{f:[p.f_fx,p.f_fy,p.f_cx,p.f_cy],k:[...call(p,'distortion')],R:[...call(p,'rotation')],t:[...call(p,'translation')]}});
const shoot=(i,tex)=>{const K=CAMS[i],c=Math.cos(car.a),s=Math.sin(car.a);
 // world -> car frame (x right, y rear, z down)
 const A=[[-s,c,0],[-c,-s,0],[0,0,-1]],Q=[0,1,2].map(r=>[0,1,2].map(q=>K.R[r*3]*A[0][q]+K.R[r*3+1]*A[1][q]+K.R[r*3+2]*A[2][q])),o=[car.x,car.y,0],tr=[0,1,2].map(r=>K.t[r]/1000-(Q[r][0]*o[0]+Q[r][1]*o[1])),E=[0,1,2].map(q=>-(Q[0][q]*tr[0]+Q[1][q]*tr[1]+Q[2][q]*tr[2]));
 gl.bindFramebuffer(gl.FRAMEBUFFER,fb);gl.depthMask(true);gl.clear(gl.DEPTH_BUFFER_BIT);gl.enable(gl.SCISSOR_TEST);
 for(const[r,d,f,tx,ty]of FACES){const row=v=>[0,1,2].map(q=>v[0]*Q[0][q]+v[1]*Q[1][q]+v[2]*Q[2][q]),T_=v=>v[0]*tr[0]+v[1]*tr[1]+v[2]*tr[2],a=row(r),b=row(d),e=row(f),V=new Float32Array([a[0],-b[0],-e[0],0,a[1],-b[1],-e[1],0,a[2],-b[2],-e[2],0,T_(r),-T_(d),-T_(f),1]);
  gl.viewport(tx*TILE,ty*TILE,TILE,TILE);gl.scissor(tx*TILE,ty*TILE,TILE,TILE);town(mul(P90,V),E,new Float32Array([...a,...b.map(x=>-x),...e]),1,1)}
 gl.disable(gl.SCISSOR_TEST);gl.bindFramebuffer(gl.FRAMEBUFFER,fe);gl.framebufferTexture2D(gl.FRAMEBUFFER,gl.COLOR_ATTACHMENT0,gl.TEXTURE_2D,tex,0);gl.viewport(0,0,360,480);gl.useProgram(eye.p);gl.activeTexture(gl.TEXTURE7);gl.bindTexture(gl.TEXTURE_2D,atlas);gl.uniform1i(eye.u.uA,7);gl.uniform4fv(eye.u.uF,K.f);gl.uniform4fv(eye.u.uK,K.k);gl.bindBuffer(gl.ARRAY_BUFFER,quad);gl.enableVertexAttribArray(eye.a.aP);gl.vertexAttribPointer(eye.a.aP,2,gl.FLOAT,false,0,0);gl.drawArrays(gl.TRIANGLE_STRIP,0,4);off();if(call(R,'wantsPixels',i))gl.readPixels(0,0,360,480,gl.RGBA,gl.UNSIGNED_BYTE,new Uint8Array(pixels.a.buffer));gl.bindTexture(gl.TEXTURE_2D,null);gl.bindFramebuffer(gl.FRAMEBUFFER,null)};let pixels=null;
APP.camera=shoot;
// ---------- the real app ----------
let turnFrame=0,camUs=1000;const stamps=[0,0,0,0];
const frames=impl(C.birdseye_2f_MosaicRenderer$Frames,{copy:(i,b,after)=>{pixels=b;if(stamps[i]<=after)return 0;return stamps[i]},clockUs:()=>camUs,allowed:()=>1});
const saved={get:k=>{try{return localStorage.getItem('mg4eye.'+k)}catch(e){return saved[k]??null}},put:(k,v)=>{saved[k]=v;try{localStorage.setItem('mg4eye.'+k,v)}catch(e){}}};
const R=make(C.birdseye_2f_MosaicRenderer,frames);call(R,'onSurfaceCreated',null,null);if(R.f_error)throw new Error(R.f_error);
call(R,'setBodyMask',0);call(R,'setSurroundings',call(C.birdseye_2f_MosaicRenderer,'prepare',calibration));
const pdc=make(C.parking_2f_PdcGeometry);call(R,'setPdcGeometry',pdc);const model=make(C.steering_2f_SteeringModel);
const ctl=make(C.mosaic_2f_MosaicController,impl(C.mosaic_2f_MosaicController$Store,saved)),st=ctl.f_state,chrome=make(C.mosaic_2f_MosaicChrome);st.f_french=1;
st.f_rec=E(C.mosaic_2f_MosaicState$Rec,'RECORDING');call(R,'setCloseWalls',st.f_panels);
const app={open:false,tile:null,planKey:'',pulledAway:false,close(){app.open=false;app.planKey=''},show(){app.open=true;app.pulledAway=false;call(ctl,'opened');app.planKey=''}};
let S={x:0,y:0,w:0,h:0,k:1};
const setPlan=()=>{let kinds,rects;if(app.open){rects=st.f_zoomed>=0?[call(chrome,'fullCell')]:call(chrome,'cells',st);kinds=rects.map((_,i)=>call(st,'kind',st.f_zoomed>=0?st.f_zoomed:i))}else if(app.tile){const w=Math.round(S.w*.40),h=Math.round(S.h*.60);kinds=[E(C.mosaic_2f_TileKind,app.tile)];rects=[Int32Array.from([Math.round(app.tile==='LEFT'?S.h*.05:S.w-w-S.h*.05),Math.round(S.h*.2),w,h])]}else return false;
 const key=kinds.map(k=>k.$name)+'|'+rects.map(r=>[...r])+'|'+st.f_reversing+!!st.f_park;if(key!==app.planKey){app.planKey=key;app.rects=rects;call(R,'setPlan',make(C.birdseye_2f_MosaicRenderer$Plan,kinds,rects,st.f_reversing,app.open?call(chrome,'topSpanMm',st):0,call(chrome,'topShiftMm')))}return true};
// Painter on a 2D canvas: same calls as in the car
const css=c=>`rgba(${c>>16&255},${c>>8&255},${c&255},${(c>>>24)/255})`,rr=(x,y,w,h,r)=>{r=Math.min(r,w/2,h/2);g2.beginPath();g2.moveTo(x+r,y);g2.arcTo(x+w,y,x+w,y+h,r);g2.arcTo(x+w,y+h,x,y+h,r);g2.arcTo(x,y+h,x,y,r);g2.arcTo(x,y,x+w,y,r);g2.closePath()},line=(v,z)=>{g2.beginPath();g2.moveTo(v[0],v[1]);for(let i=2;i<v.length;i+=2)g2.lineTo(v[i],v[i+1]);if(z)g2.closePath()},font=(s,b)=>g2.font=`${b?500:400} ${s}px Roboto,"Segoe UI",system-ui,sans-serif`;g2.lineCap=g2.lineJoin='round';
const painter=impl(C.mosaic_2f_Painter,{fillRound:(x,y,w,h,r,c)=>{g2.fillStyle=css(c);if(r<=0)g2.fillRect(x,y,w,h);else{rr(x,y,w,h,r);g2.fill()}},strokeRound:(x,y,w,h,r,l,c)=>{g2.strokeStyle=css(c);g2.lineWidth=l;rr(x,y,w,h,r);g2.stroke()},cornerMask:(x,y,w,h,r,c)=>{g2.fillStyle=css(c);rr(x,y,w,h,r);g2.rect(x-.5,y-.5,w+1,h+1);g2.fill('evenodd')},circle:(x,y,r,c)=>{g2.fillStyle=css(c);g2.beginPath();g2.arc(x,y,r,0,7);g2.fill()},ring:(x,y,r,l,c)=>{g2.strokeStyle=css(c);g2.lineWidth=l;g2.beginPath();g2.arc(x,y,r,0,7);g2.stroke()},polyline:(v,z,l,c)=>{g2.strokeStyle=css(c);g2.lineWidth=l;line(v,z);g2.stroke()},fillPolygon:(v,c)=>{g2.fillStyle=css(c);line(v,1);g2.fill()},gradientDown:(x,y,w,h,a,b)=>{const q=g2.createLinearGradient(0,y,0,y+h);q.addColorStop(0,css(a));q.addColorStop(1,css(b));g2.fillStyle=q;g2.fillRect(x,y,w,h)},text:(t,x,y,s,b,al,c)=>{font(s,b);g2.fillStyle=css(c);g2.textAlign=['left','center','right'][al];g2.fillText(t,x,y+s*.355)},measure:(t,s,b)=>{font(s,b);return g2.measureText(t).width}});
// ---------- 3D model ----------
let carVb=null,carN=0,atlasTex=null;
(async()=>{const D=DATA.car,z=new Response(new Blob([Uint8Array.from(atob(D.data),c=>c.charCodeAt(0))]).stream().pipeThrough(new DecompressionStream('gzip'))),b=await z.arrayBuffer(),n=D.n,p=new Int16Array(b,0,3*n),nn=new Int8Array(b,6*n,3*n),c=new Uint8Array(b,9*n,n),d=new Int32Array(b.slice(10*n)),v=new Float32Array(D.m*8),small=new Float32Array(D.m*7);let k=0;
 for(let i=0;i<D.m;i++){k+=d[i];for(let a=0;a<3;a++){v[i*8+a]=p[a*n+k]/10;v[i*8+3+a]=nn[a*n+k]/127}v[i*8+6]=(c[k]%16+.5)/16;v[i*8+7]=(Math.floor(c[k]/16)+.5)/16;
  // chase view: metres, x forward, y right, z up
  small.set([-v[i*8+1]/1000,v[i*8]/1000,-v[i*8+2]/1000,-v[i*8+4],v[i*8+3],-v[i*8+5],c[k]],i*7)}
 carVb=buf(small);carN=D.m;const img=new Image();img.src=DATA.atlas;await img.decode();
 atlasTex=gl.createTexture();gl.activeTexture(gl.TEXTURE6);gl.bindTexture(gl.TEXTURE_2D,atlasTex);gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA,gl.RGBA,gl.UNSIGNED_BYTE,img);for(const[a,q]of[[gl.TEXTURE_MIN_FILTER,gl.NEAREST],[gl.TEXTURE_MAG_FILTER,gl.NEAREST],[gl.TEXTURE_WRAP_S,gl.CLAMP_TO_EDGE],[gl.TEXTURE_WRAP_T,gl.CLAMP_TO_EDGE]])gl.texParameteri(gl.TEXTURE_2D,a,q);
 const cs=document.createElement('canvas');cs.width=cs.height=256;cs.getContext('2d').drawImage(img,0,0,256,256);const list_=D.parts.map(([name,first,count,x,y,z])=>({f_name:name,f_firstVertex:first,f_vertexCount:count,f_pivotX:x,f_pivotY:y,f_pivotZ:z}));
 const paint={f_atlas:{img:cs},f_metallic:.45,f_roughness:.23},m=new C.birdseye_2f_VehicleModel();m.f_vertices=new Buf(v);m.f_parts=list(list_);m[Object.getOwnPropertyNames(C.birdseye_2f_VehicleModel.prototype).find(q=>q.startsWith('paint$'))]=()=>paint;call(R,'setModel',m)})();
// ---------- driving ----------
const corners=(x,y,a)=>{const c=Math.cos(a),s=Math.sin(a);return[[FRONT,-HALF],[FRONT,HALF],[-FRONT,HALF],[-FRONT,-HALF]].map(([l,w])=>[x+l*c-w*s,y+l*s+w*c])};
const overlap=(x,y,a,o)=>{const dx=o.x-x,dy=o.y-y;if(dx*dx+dy*dy>(3+Math.hypot(o.hx,o.hy))**2)return false;const ax=[[Math.cos(a),Math.sin(a)],[-Math.sin(a),Math.cos(a)],[o.c,o.s],[-o.s,o.c]];for(const[u,v]of ax){const d=Math.abs(dx*u+dy*v),r1=FRONT*Math.abs(Math.cos(a)*u+Math.sin(a)*v)+HALF*Math.abs(-Math.sin(a)*u+Math.cos(a)*v),r2=o.hx*Math.abs(o.c*u+o.s*v)+o.hy*Math.abs(-o.s*u+o.c*v);if(d>r1+r2)return false}return true};
const live=()=>others.map(o=>{const p=loopAt(o.s);return{x:p.x,y:p.y,hx:2.12,hy:.9,c:Math.cos(p.a),s:Math.sin(p.a)}});
const ray=(x,y,u,v,max,list)=>{let best=max;for(const o of list){const dx=x-o.x,dy=y-o.y,px=dx*o.c+dy*o.s,py=-dx*o.s+dy*o.c,vx=u*o.c+v*o.s,vy=-u*o.s+v*o.c;let a=0,b=best;for(const[p,d,h]of[[px,vx,o.hx],[py,vy,o.hy]]){if(Math.abs(d)<1e-9){if(Math.abs(p)>h){a=1e9;break}}else{let t0=(-h-p)/d,t1=(h-p)/d;if(t0>t1)[t0,t1]=[t1,t0];a=Math.max(a,t0);b=Math.min(b,t1)}}if(a<=b&&a<best)best=a}return best};
let table=null;const sense=(front,near)=>{const c=Math.cos(car.a),s=Math.sin(car.a),dir=front?1:-1,ox=car.x+c*dir*(2.1435-1.5),oy=car.y+s*dir*(2.1435-1.5),L=new Int32Array(4);let min=999;if(!table){table=[];for(let l=1;l<=9;l++)table.push(call(C.parking_2f_PdcDistanceTable,'cmForLevel',l))}
 for(let i=0;i<4;i++){let d=9;for(let j=0;j<4;j++){const a=(-38+19*(i+(j+.5)/4))*Math.PI/180,l=Math.cos(a)*dir,w=Math.sin(a);d=Math.min(d,ray(ox,oy,l*c-w*s,l*s+w*c,4,near)-1.5)}const cm=Math.max(5,Math.round(d*100));if(cm<=150){min=Math.min(min,cm);let l=1;while(l<9&&table[l-1]<cm)l++;L[i]=l}}return[L,min<999?min:-1]};
const cam={a:0};let last=0,fps=60,demo=null;
const step=dt=>{for(const o of others){const p=loopAt(o.s+6),q=Math.hypot(p.x-car.x,p.y-car.y);o.s+=o.v*dt*(q<6?0:1)}
 const up=down('ArrowUp','KeyW')||touch.up,dn=down('ArrowDown','KeyS')||touch.down,br=down('Space'),still=Math.abs(car.v)<.05;
 if(up&&still&&car.gear!=='D')car.gear='D';if(dn&&still&&car.gear!=='R'&&!dn.used)car.gear='R';
 let acc=0;if(demo&&(up||dn||br||touch.left||touch.right))demo=null;if(demo);else if(car.gear==='D')acc=up?2.6:dn?-6:-.7*Math.sign(car.v);else if(car.gear==='R')acc=dn?-1.5:up?6:-.9*Math.sign(car.v);else acc=-6*Math.sign(car.v);if(br&&!demo)acc=-9*Math.sign(car.v);
 const b=car.v;car.v+=acc*dt;if(b!==0&&Math.sign(b)!==Math.sign(car.v))car.v=0;if(car.gear==='D')car.v=Math.max(0,Math.min(36,car.v));if(car.gear==='R')car.v=Math.min(0,Math.max(-2.2,car.v));
 const want=(down('ArrowRight','KeyD')||touch.right?1:0)-(down('ArrowLeft','KeyA')||touch.left?1:0),lim=.5748/(1+Math.max(0,Math.abs(car.v)-2.2)*.12);if(demo){robot(dt)}else{/* same wheel with or without the parking help; letting go close to straight ahead, on the way back, leaves it straight */if(want&&!car.held)car.from=car.steer;if(!want&&car.held&&Math.abs(car.steer)<.075&&Math.abs(car.from)>.15)car.steer=0;car.held=want;if(want)car.steer+=want*dt*(Math.abs(car.v)<3?1.05:.7);else if(Math.abs(car.v)>1.2)car.steer-=Math.sign(car.steer)*Math.min(Math.abs(car.steer),dt*.55*Math.min(1,Math.abs(car.v)/4))}car.steer=Math.max(-lim,Math.min(lim,car.steer));
 const k=Math.tan(car.steer)/WB,rx=car.x-Math.cos(car.a)*REAR,ry=car.y-Math.sin(car.a)*REAR,na=car.a+k*car.v*dt,nx=rx+Math.cos((na+car.a)/2)*car.v*dt,ny=ry+Math.sin((na+car.a)/2)*car.v*dt,cx=nx+Math.cos(na)*REAR,cy=ny+Math.sin(na)*REAR;
 if([...T.obs,...live()].some(o=>overlap(cx,cy,na,o))){if(Math.abs(car.v)>.15){car.hits++;car.shake=.35;$('hit').textContent='Touché !';$('hit').className='on';setTimeout(()=>$('hit').className='',900)}car.v=0}else{car.x=cx;car.y=cy;car.a=na}
 car.shake=Math.max(0,car.shake-dt);
 // the wheel turns the indicator off after the bend
 if((car.left&&car.wasL&&car.steer>-.05)||(car.right&&car.wasR&&car.steer<.05))car.left=car.right=false;car.wasL=car.left&&(car.wasL||car.steer<-.22);car.wasR=car.right&&(car.wasR||car.steer>.22)};
// the demonstration only does what the screen says, like a driver would
const robot=dt=>{const p=st.f_park;if(p&&call(p,'obstacle')){car.v=0;return}if(p&&app.open&&p.f_phase.$name==='PLACE'&&demo.wait>0){demo.wait-=dt;car.v=0;if(demo.wait<=0){call(ctl,'parkGo');demo.wait=1}return}if(!p||!app.open||!call(p,'guiding')){car.v=0;demo=null;return}const w=call(p,'wantedWheel')*.5748,ready=call(p,'wheelReady'),d=call(p,'distance');demo.wait=Math.max(0,demo.wait-dt);if(p.f_phase.$name!==demo.ph){demo.ph=p.f_phase.$name;demo.wait=.9}
 if(!demo.wait&&(ready||Math.abs(car.v)<.05))car.steer+=Math.max(-.6*dt,Math.min(.6*dt,w-car.steer));let v=0;if(!demo.wait&&ready&&call(p,'moving')&&Math.abs(d)>.09)v=Math.sign(d)*Math.min(.9,.14+Math.abs(d)*.7);if(v)car.gear=v>0?'D':'R';car.v+=Math.max(-2.5*dt,Math.min(2.5*dt,v-car.v));if(!v&&Math.abs(car.v)<.03)car.v=0};
const help=()=>{if(app.open&&st.f_park){call(ctl,'togglePark');return}if(!app.open)app.show();if(car.gear==='P')car.gear='D';call(ctl,'togglePark');app.planKey=''};
const show=()=>{demo=null;place('creneau');help();const p=st.f_park,q=call(p.f_spot,'movedTo',-3.8,3.05);call(ctl,'parkMoved',q);demo={wait:3,ph:''}};
const follow=ds=>{const kmh=Math.abs(car.v)*3.6,rev=car.gear==='R';if(rev&&!app.open)app.show();
 if(car.gear==='P')app.parked=true;if(kmh>8)app.parked=false;if(app.parked&&!app.open&&kmh<.5&&car.left!==car.right){app.parked=false;app.show();const n0=[...T.obs.filter(o=>Math.hypot(o.x-car.x,o.y-car.y)<9)];st.f_frontCm=sense(true,n0)[1];st.f_rearCm=sense(false,n0)[1]}
 // after a manoeuvre: closes once above 15 km/h, and only something new opens it again
 if(app.open&&kmh>15){app.close()}
 app.tile=!app.open&&car.left!==car.right?(car.left?'LEFT':'RIGHT'):null;
 if(call(ctl,'vehicle',{P:1,R:2,D:4}[car.gear],+rev,kmh,+car.left,+car.right))app.planKey='';
 const near=[...T.obs.filter(o=>Math.abs(o.x-car.x)<o.hx+o.hy+6&&Math.abs(o.y-car.y)<o.hx+o.hy+6),...live()],active=rev||kmh<=10&&(car.gear==='D'||st.f_park),[rl,rc]=sense(false,near),[fl,fc]=sense(true,near),none=Int32Array.from([-1,-1,-1,-1]);
 let back=rev||car.gear==='P'&&!!st.f_park,snap=make(C.parking_2f_PdcSnapshot,back?rl:none,back?rc:-1,0,CLOCK);if(active)snap=call(snap,'withFront',Int32Array.from([...fl,fc]));if(!rev&&!active)snap=E(C.parking_2f_PdcSnapshot,'EMPTY');call(pdc,'set',snap);st.f_rearCm=back?rc:-1;st.f_frontCm=active?fc:-1;
 const dir=rev?'REVERSE':car.gear==='D'?'FORWARD':null,sol=call(model,'fromCurvature',Math.tan(car.steer)/WB/1000);call(R.f_steering,'setSolution',sol,+(dir!==null),dir?E(C.steering_2f_WheelGuides$Direction,dir):null);call(R,'setGuides',+(kmh<12),2000);call(R,'setSpeedKmh',car.v*3.6);st.f_cameras=15;if(st.f_park&&app.open){call(ctl,'drive',car.v*3.6*(window.SIM_SPEED||1),Math.tan(car.steer)/WB/1000*(window.SIM_WHEEL||1),ds||0);const got=call(R,'takeLines');if(got)call(ctl,'lines',got);if(CLOCK-(app.lines||0)>200){const w=call(ctl,'wantLines');if(w){call(R,'findLines',w);app.lines=CLOCK}}const ph=st.f_park.f_phase.$name,stop=call(st.f_park,'brake')||call(st.f_park,'obstacle');if(app.ph&&(stop&&!app.stop||ph!==app.ph))beep(stop);app.ph=ph;app.stop=stop}else app.ph=null};
let audio=null;const beep=stop=>{try{audio=audio||new AudioContext();const o=audio.createOscillator(),g=audio.createGain();o.frequency.value=stop?620:980;g.gain.value=.07;o.connect(g);g.connect(audio.destination);o.start();o.stop(audio.currentTime+(stop?.26:.09))}catch(e){}};
// ---------- page ----------
let big=true;const layout=()=>{const d=Math.min(1.5,devicePixelRatio||1),W=innerWidth,H=innerHeight;cv.width=Math.round(W*d);cv.height=Math.round(H*d);const w=Math.min(W*(big?.80:.52),(H*(big?.52:.34))*1780/640),h=w*640/1780;S={w:Math.round(w*d),h:Math.round(h*d),d};S.x=Math.round((W-w)/2*d);S.y=Math.round(26*d);const f=$('screen');f.style.width=w+'px';f.style.height=h+'px';f.style.bottom='26px';ui.width=S.w;ui.height=S.h;g2.lineCap=g2.lineJoin='round';Object.assign(APP,{x:S.x,y:S.y,w:S.w,h:S.h});call(chrome,'size',S.w,S.h);call(R,'onSurfaceChanged',null,S.w,S.h);app.planKey=''};
addEventListener('resize',layout);
const chase=()=>{const W=cv.width,H=cv.height,vh=H,y0=0,up=Math.min(.62,(S.y+S.h)/H*.95);let da=Math.atan2(Math.sin(car.a-cam.a),Math.cos(car.a-cam.a));cam.a+=da*.07;const c=Math.cos(cam.a),s=Math.sin(cam.a),D=8.4,sh=car.shake?Math.sin(performance.now()*.08)*.06*car.shake*4:0,E=[car.x-c*D,car.y-s*D,4.6+sh],tg=[car.x+c*3,car.y+s*3,.6];let f=[tg[0]-E[0],tg[1]-E[1],tg[2]-E[2]];const l=Math.hypot(...f);f=f.map(x=>x/l);
 // Y points south: right-hand side is +Y when looking east
 let r=[-f[1],f[0],0];const q=Math.hypot(r[0],r[1]);r=r.map(x=>x/q);const u=[-(f[1]*r[2]-f[2]*r[1]),-(f[2]*r[0]-f[0]*r[2]),-(f[0]*r[1]-f[1]*r[0])].map(x=>-x),U=u[2]<0?u.map(x=>-x):u,dt=(a,b)=>a[0]*b[0]+a[1]*b[1]+a[2]*b[2],V=new Float32Array([r[0],U[0],-f[0],0,r[1],U[1],-f[1],0,r[2],U[2],-f[2],0,-dt(r,E),-dt(U,E),dt(f,E),1]),P=new Float32Array(16),as=W/vh,ty=Math.tan(32*Math.PI/180);J[ID('android/opengl/Matrix')].perspectiveM$6(P,0,64,as,.2,260);P[9]=-up;const PV=mul(P,V);
 gl.bindFramebuffer(gl.FRAMEBUFFER,null);gl.viewport(0,y0,W,vh);gl.enable(gl.SCISSOR_TEST);gl.scissor(0,y0,W,vh);town(PV,E,new Float32Array([...r,...U,...f]),ty*as,ty,up);
 if(atlasTex){off();gl.useProgram(world.p);gl.uniformMatrix4fv(world.u.uV,false,PV);gl.uniformMatrix4fv(world.u.uM,false,pose(car.x,car.y,car.a));gl.enable(gl.DEPTH_TEST);gl.enable(gl.BLEND);gl.blendFunc(gl.SRC_ALPHA,gl.ONE_MINUS_SRC_ALPHA);gl.depthMask(false);bindW(shade);gl.drawArrays(gl.TRIANGLES,0,18);gl.depthMask(true);gl.disable(gl.BLEND);off();
  gl.useProgram(mini.p);gl.activeTexture(gl.TEXTURE6);gl.bindTexture(gl.TEXTURE_2D,atlasTex);gl.uniform1i(mini.u.uA,6);gl.uniformMatrix4fv(mini.u.uV,false,PV);gl.uniformMatrix4fv(mini.u.uM,false,pose(car.x,car.y,car.a));gl.uniform3fv(mini.u.uE,E);gl.uniform2f(mini.u.uB,down('Space')||(car.gear==='D'&&down('ArrowDown','KeyS'))?1.2:0,0);gl.bindBuffer(gl.ARRAY_BUFFER,carVb);for(const[n,z,o]of[['aP',3,0],['aN',3,12],['aC',1,24]]){gl.enableVertexAttribArray(mini.a[n]);gl.vertexAttribPointer(mini.a[n],z,gl.FLOAT,false,28,o)}gl.drawArrays(gl.TRIANGLES,0,carN);off();gl.disable(gl.DEPTH_TEST)}
 gl.disable(gl.SCISSOR_TEST)};
const shade=(()=>{const o=[];for(const[g,a]of[[.35,.18],[.15,.25],[-.05,.5]]){const x=2.1+g,y=.87+g,p=[[-x,-y],[x,-y],[x,y],[-x,-y],[x,y],[-x,y]];for(const q of p)o.push(q[0],q[1],.02,0,0,1,a,0,0,9)}return buf(new Float32Array(o))})();
const home=()=>{g2.fillStyle='#0b0e12';g2.fillRect(0,0,S.w,S.h);const k=S.h/640;font(30*k,1);g2.textAlign='center';g2.fillStyle='#e9eef3';g2.fillText(app.tile?'':'Écran d’accueil de la MG4',S.w/2,S.h*.46);font(22*k,0);g2.fillStyle='#8a97a5';g2.fillText(app.tile?'':'La vue s’ouvre seule en marche arrière. Touche C pour l’ouvrir.',S.w/2,S.h*.54);
 g2.fillStyle='#ff4b4b';g2.beginPath();g2.arc(40*k,40*k,9*k,0,7);g2.fill();font(20*k,1);g2.textAlign='left';g2.fillText('Dashcam',58*k,47*k)};
const tick=now=>{const dt=Math.min(.05,(now-last)/1000||.016);last=now;fps+=(1/Math.max(.001,dt)-fps)*.05;CLOCK=Math.round(now)+1000;camUs=CLOCK*1000;for(let q=0;q<3;q++)step(dt/3);follow(dt);
 gl.clearColor(.03,.035,.045,1);gl.disable(gl.SCISSOR_TEST);gl.bindFramebuffer(gl.FRAMEBUFFER,null);gl.clear(gl.COLOR_BUFFER_BIT|gl.DEPTH_BUFFER_BIT);chase();
 // two cameras per frame: about 30 pictures per second each, like the car
 turnFrame++;for(let i=0;i<4;i++)if(!stamps[i]||window.SHOT||(i+turnFrame)%2===0)stamps[i]=camUs;
 g2.clearRect(0,0,S.w,S.h);const shown=setPlan();if(shown){call(R,'onDrawFrame',null);if(R.f_error){$('fail').hidden=false;$('fail').textContent='Erreur de rendu : '+R.f_error;return}}
 if(app.open)call(chrome,'draw',painter,st);else{home();if(app.tile&&shown){const r=app.rects[0],k=S.h/640;g2.clearRect(r[0],r[1],r[2],r[3]);painter[Object.keys(painter).find(x=>x.startsWith('cornerMask'))](r[0],r[1],r[2],r[3],20*k,0xFF0B0E12|0);font(23*k,1);g2.textAlign='left';g2.fillStyle='#f2f5f8';g2.fillText(app.tile==='LEFT'?'Côté gauche':'Côté droit',r[0]+22*k,r[1]+38*k)}}
 if(st.f_toast){if(st.f_toast!==tick.t){tick.t=st.f_toast;tick.u=now+3000}if(now>tick.u){st.f_toast='';tick.t=''}}
 $('kmh').textContent=Math.round(Math.abs(car.v)*3.6);for(const g of'PRD')$('g'+g).className=g===car.gear?'on':'';const bl=now%800<400;$('bl').className=car.left&&bl?'on':'';$('br').className=car.right&&bl?'on':'';$('fps').textContent=Math.round(fps)+' i/s';$('hits').textContent=car.hits;
 if(!window.SHOT)requestAnimationFrame(tick)};
// ---------- touch on the car screen ----------
const A=n=>E(C.mosaic_2f_MosaicChrome$Action,n);let press=null,lastTap=0;const pos=e=>{const b=ui.getBoundingClientRect();return[(e.clientX-b.left)*S.w/b.width,(e.clientY-b.top)*S.h/b.height]};
const act=h=>{const V=k=>call(k,'values'),a=h.f_action.$name;({CLOSE:()=>app.close(),SETTINGS:()=>{st.f_toast='Les réglages complets sont dans l’app Android'},SAVE_EVENT:()=>{st.f_toast='Séquence sauvegardée'},PARK:()=>call(ctl,'togglePark'),PARK_KIND:()=>call(ctl,'parkKind'),PARK_SIDE:()=>call(ctl,'parkSide'),PARK_GO:()=>call(ctl,'parkGo'),KERB:()=>call(ctl,'toggleKerb'),ARRANGE:()=>call(ctl,'startEditing'),DONE:()=>call(ctl,'leaveEditing'),RESET:()=>call(ctl,'resetLayout'),PANELS:()=>{call(ctl,'togglePanels');call(R,'setCloseWalls',st.f_panels)},SCENE:()=>call(ctl,'editScene',V(C.mosaic_2f_MosaicScene)[h.f_index]),TEMPLATE:()=>call(ctl,'template',V(C.mosaic_2f_MosaicTemplate)[h.f_index]),CHOICE:()=>call(ctl,'choose',V(C.mosaic_2f_TileKind)[h.f_index]),DISMISS:()=>{st.f_choosing=-1},CELL:()=>{if(st.f_editing)st.f_choosing=h.f_index}}[a]||(()=>{}))();app.planKey=''};
ui.addEventListener('pointerdown',e=>{if(!app.open)return;ui.setPointerCapture(e.pointerId);const[x,y]=pos(e),h=call(chrome,'hit',st,x,y),cell=h.f_action.$name==='CELL'?h.f_index:-1;st.f_grip=call(chrome,'parkGrip',st,x,y);press={x,y,lx:x,ly:y,cell,orbit:cell>=0&&!st.f_editing&&call(st,'kind',cell).$name==='ORBIT',move:false}});
ui.addEventListener('pointermove',e=>{if(!press)return;const[x,y]=pos(e);if(Math.hypot(x-press.x,y-press.y)>12)press.move=true;if(st.f_park&&st.f_grip.$name!=='NONE')call(ctl,'parkMoved',call(chrome,'parkDrag',st,st.f_grip,x-press.lx,y-press.ly));if(press.move&&press.orbit)call(R.f_orbit,'rotate',x-press.lx,y-press.ly);if(press.move&&st.f_editing&&st.f_choosing<0&&press.cell>=0){st.f_dragging=press.cell;st.f_dragX=x;st.f_dragY=y}press.lx=x;press.ly=y});
ui.addEventListener('pointerup',e=>{st.f_grip=E(C.mosaic_2f_ParkPanel$Grip,'NONE');if(!press)return;const[x,y]=pos(e),h=(()=>{const d=st.f_dragging;st.f_dragging=-1;const r=call(chrome,'hit',st,x,y);st.f_dragging=d;return r})();if(st.f_dragging>=0){const f=st.f_dragging;st.f_dragging=-1;if(h.f_action.$name==='CELL')call(ctl,'swap',f,h.f_index);app.planKey=''}else if(!press.move){const n=performance.now();if(press.cell>=0&&!st.f_editing&&n-lastTap<350){call(ctl,'zoom',press.cell);app.planKey='';lastTap=0}else{lastTap=n;act(h)}}press=null});
ui.addEventListener('wheel',e=>{if(app.open){e.preventDefault();call(R.f_orbit,'zoom',e.deltaY<0?1.08:.93)}},{passive:false});
const touch={};for(const k of['up','down','left','right']){const b=$('t'+k);b.addEventListener('pointerdown',e=>{e.preventDefault();b.setPointerCapture(e.pointerId);touch[k]=true});for(const q of['pointerup','pointercancel'])b.addEventListener(q,()=>touch[k]=false)}
const cmd={KeyP:()=>{if(Math.abs(car.v)<.3){car.v=0;car.gear='P'}},KeyC:()=>app.open?app.close():app.show(),KeyK:()=>help(),KeyJ:()=>app.open&&st.f_park&&st.f_park.f_phase.$name==='PLACE'?demo={wait:.6,ph:''}:show(),KeyM:()=>{big=!big;layout()},KeyQ:()=>{car.left=!car.left;car.right=false},KeyE:()=>{car.right=!car.right;car.left=false},Digit1:()=>place('creneau'),Digit2:()=>place('bataille'),Digit3:()=>place('garage'),Digit4:()=>{place('petite');help()},Digit5:()=>{place('sortie');follow(0);car.left=true},Enter:()=>{if(app.open&&st.f_park)call(ctl,'parkGo')}};
addEventListener('keydown',e=>{if(e.repeat){if(keys[e.code])e.preventDefault();return}keys[e.code]=true;if(cmd[e.code])cmd[e.code]();if(/^Arrow|Space/.test(e.code))e.preventDefault()});addEventListener('keyup',e=>{keys[e.code]=false});addEventListener('blur',()=>{for(const k in keys)keys[k]=false});
for(const b of document.querySelectorAll('[data-k]'))b.addEventListener('click',()=>{cmd[b.dataset.k]();b.blur()});
layout();place('creneau');window.SIM={get demo(){return demo},auto(){demo={wait:1.5,ph:''}},T,car,app,st,ctl,R,tick,place,step,keys,layout,call,E,follow};if(!window.SHOT)requestAnimationFrame(tick);
})();
