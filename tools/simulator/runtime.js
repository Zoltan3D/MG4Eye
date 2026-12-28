// Java library surface used by the translated app classes, backed by plain JavaScript and WebGL.
const C={},J={};let gl=null;
const $exc=x=>{if(x&&x.$java)return x;const e=new J.java_2f_lang_2f_RuntimeException();e.msg=String(x&&x.stack||x);return e};
const $ck=(a,i)=>{if(a==null)throw $mk('java_2f_lang_2f_NullPointerException','array');if(!(i>=0&&i<a.length))throw $mk('java_2f_lang_2f_ArrayIndexOutOfBoundsException',i+' of '+a.length);return a};
const $i=x=>x!==x?0:x>=2147483647?2147483647:x<=-2147483648?-2147483648:Math.trunc(x);
const $idiv=(a,b)=>{if(b===0)throw $mk('java_2f_lang_2f_ArithmeticException','/ by zero');return (a/b)|0},$irem=(a,b)=>{if(b===0)throw $mk('java_2f_lang_2f_ArithmeticException','/ by zero');return (a%b)|0};
const $l=(o,a,b)=>{a=BigInt(a);b=BigInt(b);const r=o==='<<'?a<<(b&63n):o==='>>'?a>>(b&63n):o==='>>>'?BigInt.asUintN(64,a)>>(b&63n):o==='&'?a&b:o==='|'?a|b:a^b;return Number(BigInt.asIntN(64,r))};
const $s=k=>{if(k.$ok)return k;k.$ok=true;if(k.$up)$s(k.$up);if(k.$cl)k['_3c_clinit_3e_$']();return k};
const $is=(x,t)=>{if(x==null)return 0;if(typeof t!=='string'){let k=x.constructor;for(;k&&k!==J.$Obj;k=k.$up)if(k===t||(k.$ifs||[]).some(i=>C[ID(i.slice(19))]===t))return 1;return +(x instanceof t)}
 if(t==='java/lang/String')return +(typeof x==='string');if(t==='java/lang/Number'||t==='java/lang/Integer'||t==='java/lang/Float')return +(typeof x==='number');const k=J[ID(t)];return +(!!k&&x instanceof k)};
const ID=s=>s.replace(/[^A-Za-z0-9_$]/g,m=>'_'+m.charCodeAt(0).toString(16)+'_');
const $mk=(n,m)=>{const e=new J[n]();e.msg=m;return e};
const $multi=(t,d)=>{const f=i=>{const a=i===d.length-1?new({D:Float64Array,F:Float32Array,I:Int32Array,B:Int8Array,S:Int16Array}[t[i+1]]||Array)(d[i]):new Array(d[i]);if(i<d.length-1)for(let j=0;j<d[i];j++)a[j]=f(i+1);else if(Array.isArray(a))a.fill(null);return a};return f(0)};
const $fn=(mk,cap,name,mangled)=>{const f=mk(...cap),o={call:f};o[mangled]=f;return new Proxy(o,{get:(t,k)=>k in t?t[k]:typeof k==='string'&&k.startsWith(name+'$')?f:undefined})};
const $new=(o,k,a,d)=>{if(o.constructor===J.$Box){Object.setPrototypeOf(o,k.prototype)}if(k.prototype.$init)k.prototype.$init.call(o,a,d)};
const $v=(o,k,a,own,d)=>{if(o==null)throw $mk('java_2f_lang_2f_NullPointerException',own+'.'+k);
 if(typeof o==='string'){if(!STR[k])throw new Error('String.'+k);return STR[k](o,...a)}if(typeof o==='number'){return k==='intValue$0'||k==='longValue$0'||k==='floatValue$0'||k==='doubleValue$0'?o:String(o)}
 if(own==='java/lang/StringBuilder'&&k==='append$1'){const x=a[0];o.s+=d[1]==='C'?String.fromCharCode(x):d[1]==='Z'?(x?'true':'false'):String(x);return o}
 if(!o[k])throw new Error(own+'.'+k+' on '+(o.constructor&&o.constructor.name));return o[k](...a)};
const STR={charAt$1:(s,i)=>s.charCodeAt(i),length$0:s=>s.length,isEmpty$0:s=>s.length===0,equals$1:(s,o)=>s===o,startsWith$1:(s,o)=>s.startsWith(o),endsWith$1:(s,o)=>s.endsWith(o),trim$0:s=>s.trim(),
 split$1:(s,r)=>{const a=s.split(new RegExp(r));while(a.length>1&&a[a.length-1]==='')a.pop();return a},hashCode$0:s=>{let h=0;for(let i=0;i<s.length;i++)h=(Math.imul(h,31)+s.charCodeAt(i))|0;return h},toString$0:s=>s,getBytes$1:s=>new TextEncoder().encode(s),substring$1:(s,a)=>s.substring(a),substring$2:(s,a,b)=>s.substring(a,b),indexOf$1:(s,x)=>s.indexOf(typeof x==='number'?String.fromCharCode(x):x),replace$2:(s,a,b)=>s.split(typeof a==='number'?String.fromCharCode(a):a).join(typeof b==='number'?String.fromCharCode(b):b),toCharArray$0:s=>Uint16Array.from(s,c=>c.charCodeAt(0)),matches$1:(s,r)=>new RegExp('^(?:'+r+')$').test(s)};
J.$Obj=class{ordinal$(){return this.$ord}name$(){return this.$name}toString$0(){return this.$name||'object'}equals$1(o){return this===o}hashCode$0(){return this.$ord||1}compareTo$1(o){return this.$ord-o.$ord}};
J.$Box=class{};
const lib=(n,k)=>J[ID(n)]=k;
lib('java/lang/Object',class{});lib('java/lang/Enum',class{$init(a){this.$name=a[0];this.$ord=a[1]}});
const thr=(n,up)=>{const b=up?J[ID('java/lang/'+up)]:class{};lib(n,class extends b{$init(a){this.msg=typeof a[0]==='string'?a[0]:a[0]&&a[0].msg||null;this.at=new Error().stack}getMessage$0(){return this.msg}addSuppressed$1(){}get $java(){return true}toString(){return n+': '+this.msg+'\n'+(this.at||'')}})};
thr('java/lang/Throwable');thr('java/lang/Exception','Throwable');thr('java/lang/RuntimeException','Exception');thr('java/lang/Error','Throwable');for(const e of['IllegalArgumentException','IllegalStateException','NullPointerException','ArithmeticException','ArrayIndexOutOfBoundsException'])thr('java/lang/'+e,'RuntimeException');thr('java/lang/AssertionError','Error');thr('java/io/IOException','Exception');thr('java/io/EOFException','Exception');thr('java/security/NoSuchAlgorithmException','Exception');
lib('java/lang/StringBuilder',class{$init(a){this.s=typeof a[0]==='string'?a[0]:''}toString$0(){return this.s}length$0(){return this.s.length}});
lib('java/util/ArrayList',class{$init(){this.a=[]}add$1(x){this.a.push(x);return 1}get$1(i){return $ck(this.a,i)[i]}size$0(){return this.a.length}isEmpty$0(){return this.a.length===0}clear$0(){this.a.length=0}iterator$0(){const a=this.a;let i=0;return{hasNext$0:()=>i<a.length,next$0:()=>a[i++]}}});
const list=a=>{const l=new J[ID('java/util/ArrayList')]();l.a=a;return l};
lib('java/util/Collections',{emptyList$0:()=>list([]),unmodifiableList$1:l=>l,unmodifiableMap$1:m=>m});
lib('java/util/Objects',{requireNonNull$1:x=>{if(x==null)throw $mk('java_2f_lang_2f_NullPointerException','required');return x}});
lib('java/util/Arrays',{fill$2:(a,v)=>a.fill(v),fill$4:(a,s,e,v)=>a.fill(v,s,e),copyOf$2:(a,n)=>{const r=Array.isArray(a)?new Array(n).fill(null):new a.constructor(n);for(let i=0;i<Math.min(n,a.length);i++)r[i]=a[i];return r},sort$2:(a,c)=>a.sort((x,y)=>c.call(x,y)),toString$1:a=>'['+Array.from(a).join(', ')+']'});
lib('java/lang/System',{arraycopy$5:(a,ai,b,bi,n)=>{if(Array.isArray(a)){const t=a.slice(ai,ai+n);for(let i=0;i<n;i++)b[bi+i]=t[i]}else b.set(a.subarray(ai,ai+n),bi)},nanoTime$0:()=>Math.round(performance.now()*1e6)});
const M=Math;lib('java/lang/Math',{abs$1:M.abs,asin$1:M.asin,acos$1:M.acos,atan$1:M.atan,atan2$2:M.atan2,ceil$1:M.ceil,floor$1:M.floor,cos$1:M.cos,sin$1:M.sin,tan$1:M.tan,exp$1:M.exp,expm1$1:M.expm1,log$1:M.log,sqrt$1:M.sqrt,pow$2:M.pow,hypot$2:M.hypot,max$2:M.max,min$2:M.min,round$1:x=>x!==x?0:M.floor(x+.5),signum$1:M.sign,copySign$2:(a,b)=>(b<0||Object.is(b,-0))?-M.abs(a):M.abs(a),toRadians$1:x=>x/180*M.PI,toDegrees$1:x=>x*180/M.PI});
lib('java/lang/Double',{isFinite$1:Number.isFinite,isNaN$1:Number.isNaN});lib('java/lang/Float',{isFinite$1:Number.isFinite,parseFloat$1:parseFloat,valueOf$1:x=>x});lib('java/lang/Integer',{valueOf$1:x=>x,parseInt$1:x=>parseInt(x),toHexString$1:x=>(x>>>0).toString(16)});lib('java/lang/Boolean',{valueOf$1:x=>x});lib('java/lang/Long',{valueOf$1:x=>x,parseLong$1:x=>{const v=parseInt(x);if(v!==v)throw $mk('java_2f_lang_2f_IllegalArgumentException',x);return v}});
lib('java/lang/String',{valueOf$1:x=>String(x),format$3:()=>'00'});lib('java/util/Locale',{f_ROOT:null});
let CLOCK=0;lib('android/os/SystemClock',{elapsedRealtime$0:()=>CLOCK,uptimeMillis$0:()=>CLOCK});
lib('android/util/Log',{w$3:(a,b,e)=>{console.warn(a,b,String(e));return 0},w$2:(a,b)=>{console.warn(a,b);return 0},i$2:()=>0,e$2:(a,b)=>{console.error(a,b);return 0}});
lib('java/security/MessageDigest',{getInstance$1:()=>({digest$1:()=>new Int8Array(32),update$1:()=>{}})});
// ---- NIO ----
lib('java/nio/ByteOrder',{nativeOrder$0:()=>1,f_LITTLE_ENDIAN:1,f_BIG_ENDIAN:0});
class Buf{constructor(a){this.a=a;this.p=0;this.l=a.length}position$0(){return this.p}position$1(p){this.p=p;return this}limit$0(){return this.l}limit$1(l){this.l=l;return this}capacity$0(){return this.a.length}remaining$0(){return this.l-this.p}hasRemaining$0(){return this.p<this.l}flip$0(){this.l=this.p;this.p=0;return this}clear$0(){this.p=0;this.l=this.a.length;return this}order$1(){return this}get view(){return this.a.subarray(this.p,this.l)}
 put$1(x){if(typeof x==='number')$ck(this.a,this.p)[this.p++]=x;else{this.a.set(x,this.p);this.p+=x.length}return this}put$2(i,x){this.a[i]=x;return this}get$1(i){return $ck(this.a,i)[i]}get$0(){return this.a[this.p++]}duplicate$0(){const b=new Buf(this.a);b.p=this.p;b.l=this.l;return b}asReadOnlyBuffer$0(){return this.duplicate$0()}
 asFloatBuffer$0(){return new Buf(new Float32Array(this.a.buffer,this.a.byteOffset,this.a.length>>2))}asShortBuffer$0(){return new Buf(new Int16Array(this.a.buffer,this.a.byteOffset,this.a.length>>1))}getDouble$0(){const d=new DataView(this.a.buffer,this.a.byteOffset).getFloat64(this.p,true);this.p+=8;return d}}
lib('java/nio/ByteBuffer',{allocateDirect$1:n=>new Buf(new Int8Array(n)),allocate$1:n=>new Buf(new Int8Array(n)),wrap$1:a=>new Buf(a)});
// ---- android.opengl.Matrix ----
const F=Float32Array;lib('android/opengl/Matrix',{multiplyMM$6:(r,ro,a,ao,b,bo)=>{const t=new F(16);for(let c=0;c<4;c++)for(let i=0;i<4;i++){let s=0;for(let k=0;k<4;k++)s+=a[ao+k*4+i]*b[bo+c*4+k];t[c*4+i]=s}r.set(t,ro)},
 orthoM$8:(m,o,l,r,b,t,n,f)=>{m.fill(0,o,o+16);m[o]=2/(r-l);m[o+5]=2/(t-b);m[o+10]=-2/(f-n);m[o+12]=-(r+l)/(r-l);m[o+13]=-(t+b)/(t-b);m[o+14]=-(f+n)/(f-n);m[o+15]=1},
 frustumM$8:(m,o,l,r,b,t,n,f)=>{m.fill(0,o,o+16);m[o]=2*n/(r-l);m[o+5]=2*n/(t-b);m[o+8]=(r+l)/(r-l);m[o+9]=(t+b)/(t-b);m[o+10]=(f+n)/(n-f);m[o+14]=2*f*n/(n-f);m[o+11]=-1},
 perspectiveM$6:(m,o,fy,as,n,f)=>{const t=M.tan(fy/360*M.PI)*n;J[ID('android/opengl/Matrix')].frustumM$8(m,o,-t*as,t*as,-t,t,n,f)},
 setLookAtM$11:(m,o,ex,ey,ez,cx,cy,cz,ux,uy,uz)=>{let fx=cx-ex,fy=cy-ey,fz=cz-ez,k=1/M.hypot(fx,fy,fz);fx*=k;fy*=k;fz*=k;let sx=fy*uz-fz*uy,sy=fz*ux-fx*uz,sz=fx*uy-fy*ux;k=1/M.hypot(sx,sy,sz);sx*=k;sy*=k;sz*=k;const vx=sy*fz-sz*fy,vy=sz*fx-sx*fz,vz=sx*fy-sy*fx;m.set([sx,vx,-fx,0,sy,vy,-fy,0,sz,vz,-fz,0,-(sx*ex+sy*ey+sz*ez),-(vx*ex+vy*ey+vz*ez),fx*ex+fy*ey+fz*ez,1],o)}});
// ---- GLES20 on WebGL, drawn into one rectangle of the page ----
const APP={x:0,y:0,camera:null};const obj=[null];const reg=o=>obj.push(o)-1;const locs=new Map();const streams=[];
const G=new Proxy({},{get(t,k){if(k in t)return t[k];const n=k.slice(2,k.lastIndexOf('$')),f=n[0].toLowerCase()+n.slice(1);if(typeof gl[f]!=='function')throw new Error('GLES20 '+k);return t[k]=(...a)=>gl[f](...a)}});J[ID('android/opengl/GLES20')]=G;
Object.assign(G,{glViewport$4:(x,y,w,h)=>APP.fbo?gl.viewport(x,y,w,h):gl.viewport(x+APP.x,y+APP.y,w,h),glBindFramebuffer$2:(t,f)=>{gl.bindFramebuffer(t,obj[f]);APP.fbo=f>0},glGenFramebuffers$3:(n,r,o)=>{for(let i=0;i<n;i++)r[o+i]=reg(gl.createFramebuffer())},glFramebufferTexture2D$5:(t,a,b,x,l)=>gl.framebufferTexture2D(t,a,b,obj[x],l),glColorMask$4:(a,b,c,d)=>gl.colorMask(!!a,!!b,!!c,!!d),glScissor$4:(x,y,w,h)=>gl.scissor(x+APP.x,y+APP.y,w,h),
 glClear$1:m=>{if(APP.fbo){gl.clear(m);return}gl.enable(gl.SCISSOR_TEST);gl.scissor(APP.x,APP.y,APP.w,APP.h);gl.clear(m);gl.disable(gl.SCISSOR_TEST)},
 glCreateProgram$0:()=>reg(gl.createProgram()),glCreateShader$1:t=>reg(gl.createShader(t)),glShaderSource$2:(s,t)=>gl.shaderSource(obj[s],t),glCompileShader$1:s=>gl.compileShader(obj[s]),glAttachShader$2:(p,s)=>gl.attachShader(obj[p],obj[s]),glLinkProgram$1:p=>gl.linkProgram(obj[p]),glUseProgram$1:p=>gl.useProgram(obj[p]),glDeleteShader$1:s=>gl.deleteShader(obj[s]),glDeleteProgram$1:p=>gl.deleteProgram(obj[p]),
 glGetShaderiv$4:(s,q,r,o)=>{r[o]=+gl.getShaderParameter(obj[s],q)},glGetProgramiv$4:(s,q,r,o)=>{r[o]=+gl.getProgramParameter(obj[s],q)},glGetShaderInfoLog$1:s=>gl.getShaderInfoLog(obj[s])||'',glGetProgramInfoLog$1:s=>gl.getProgramInfoLog(obj[s])||'',
 glGetShaderPrecisionFormat$6:(s,t,r,o,p,q)=>{const f=gl.getShaderPrecisionFormat(s,t);r[o]=f.rangeMin;r[o+1]=f.rangeMax;p[q]=f.precision},
 glGenBuffers$3:(n,r,o)=>{for(let i=0;i<n;i++)r[o+i]=reg(gl.createBuffer())},glDeleteBuffers$3:(n,r,o)=>{for(let i=0;i<n;i++)gl.deleteBuffer(obj[r[o+i]])},glBindBuffer$2:(t,b)=>gl.bindBuffer(t,obj[b]),glBufferData$4:(t,n,b,u)=>gl.bufferData(t,b.view,u),
 glGenTextures$3:(n,r,o)=>{for(let i=0;i<n;i++)r[o+i]=reg(gl.createTexture())},glDeleteTextures$3:(n,r,o)=>{for(let i=0;i<n;i++)gl.deleteTexture(obj[r[o+i]])},glBindTexture$2:(t,b)=>{gl.bindTexture(t,obj[b]);APP.bound=obj[b]},glActiveTexture$1:u=>{gl.activeTexture(u);APP.unit=u-gl.TEXTURE0},
 glTexImage2D$9:(t,l,i,w,h,b,f,y,p)=>gl.texImage2D(t,l,i,w,h,b,f,y,p?new Uint8Array(p.a.buffer):null),glTexSubImage2D$9:()=>APP.camera(APP.unit,APP.bound),
 glGetUniformLocation$2:(p,n)=>{const k=p+n;if(!locs.has(k)){const l=gl.getUniformLocation(obj[p],n);locs.set(k,l?reg(l):0)}return locs.get(k)},glGetAttribLocation$2:(p,n)=>gl.getAttribLocation(obj[p],n),
 glUniform1f$2:(l,a)=>gl.uniform1f(obj[l],a),glUniform1i$2:(l,a)=>gl.uniform1i(obj[l],a),glUniform2f$3:(l,a,b)=>gl.uniform2f(obj[l],a,b),glUniform3f$4:(l,a,b,c)=>gl.uniform3f(obj[l],a,b,c),glUniform4f$5:(l,a,b,c,d)=>gl.uniform4f(obj[l],a,b,c,d),glUniform3fv$4:(l,n,v,o)=>gl.uniform3fv(obj[l],v.subarray(o,o+3*n)),glUniform4fv$4:(l,n,v,o)=>gl.uniform4fv(obj[l],v.subarray(o,o+4*n)),glUniformMatrix4fv$5:(l,n,t,v,o)=>gl.uniformMatrix4fv(obj[l],!!t,v.subarray(o,o+16)),
 glVertexAttribPointer$6:(i,s,t,n,st,b)=>{if(typeof b==='number')return gl.vertexAttribPointer(i,s,t,!!n,st,b);const v=streams[i]||(streams[i]=gl.createBuffer());gl.bindBuffer(gl.ARRAY_BUFFER,v);gl.bufferData(gl.ARRAY_BUFFER,b.view,gl.STREAM_DRAW);gl.vertexAttribPointer(i,s,t,!!n,st,0);gl.bindBuffer(gl.ARRAY_BUFFER,null)},
 glDepthMask$1:b=>gl.depthMask(!!b)});
lib('android/opengl/GLUtils',{texImage2D$4:(t,l,b)=>gl.texImage2D(t,l,gl.RGBA,gl.RGBA,gl.UNSIGNED_BYTE,b.img)});
/** Implements a Java interface with JavaScript functions, keyed by method name. */
const impl=(k,fns)=>{const o={};for(const n in k.$abs){const f=fns[n.split('/')[0]];if(!f)throw new Error('missing '+n);o[k.$abs[n]]=f}return o};
/** Calls a translated method by its Java name; overloads are told apart by argument count. */
const names=new Map();const call=(o,n,...a)=>{const key=(o.constructor===Function||o.$n?o.$n:o.constructor.$n)+n+a.length;let m=names.get(key);if(!m){for(let p=typeof o==='function'?o:Object.getPrototypeOf(o);p&&!m;p=Object.getPrototypeOf(p))m=Object.getOwnPropertyNames(p).find(x=>x.startsWith(n+'$')&&cnt(x.slice(n.length+1))===a.length);if(!m)throw new Error('no '+n+'/'+a.length);names.set(key,m)}if(typeof o==='function')$s(o);return o[m](...a)};
const cnt=s=>{s=s.replace(/_5b_/g,'[').replace(/_3b_/g,';').replace(/_2e_/g,'.');let n=0,i=0;while(i<s.length){while(s[i]==='[')i++;if(s[i]==='L')i=s.indexOf(';',i)+1;else i++;n++}return n};
const make=(k,...a)=>{$s(k);const o=new k();const m=Object.getOwnPropertyNames(k.prototype).find(x=>x.startsWith('_3c_init_3e_$')&&cnt(x.slice(13))===a.length);o[m](...a);return o};
const E=(k,n)=>$s(k)['f_'+n];
