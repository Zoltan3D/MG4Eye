// A small town to drive in. Metres: X east, Y south, Z up. Everything here is invented.
const T=(()=>{
const flat=[],solid=[],obs=[];let rnd=7;const R=()=>(rnd=(rnd*16807)%2147483647)/2147483647;
const push=(o,p,n,c,k)=>o.push(p[0],p[1],p[2],n[0],n[1],n[2],c[0],c[1],c[2],k);
const quad=(o,a,b,c,d,n,col,k)=>{for(const p of[a,b,c,a,c,d])push(o,p,n,col,k)};
const rect=(x0,y0,x1,y1,col,k=0)=>quad(flat,[x0,y0,0],[x1,y0,0],[x1,y1,0],[x0,y1,0],[0,0,1],col,k);
const box=(x0,y0,x1,y1,z0,z1,col,k=0,top=col,tk=0)=>{const s=solid;quad(s,[x0,y0,z1],[x1,y0,z1],[x1,y1,z1],[x0,y1,z1],[0,0,1],top,tk);quad(s,[x0,y1,z0],[x1,y1,z0],[x1,y1,z1],[x0,y1,z1],[0,1,0],col,k);quad(s,[x0,y0,z0],[x1,y0,z0],[x1,y0,z1],[x0,y0,z1],[0,-1,0],col,k);quad(s,[x1,y0,z0],[x1,y1,z0],[x1,y1,z1],[x1,y0,z1],[1,0,0],col,k);quad(s,[x0,y0,z0],[x0,y1,z0],[x0,y1,z1],[x0,y0,z1],[-1,0,0],col,k)};
const block=(x,y,hx,hy,a=0,h=1,soft=false)=>obs.push({x,y,hx,hy,c:Math.cos(a),s:Math.sin(a),h,soft});
const line=[.86,.86,.83];
// car seen by the cameras: side outline extruded, narrower at the roof
const OUT=[[-2.12,.32],[-2.14,.62],[-2.0,.84],[-1.25,.98],[-.62,1.42],[.62,1.47],[1.45,1.30],[2.0,.98],[2.12,.72],[2.1,.34]];
const carMesh=(o,x,y,a,col,sc=1)=>{const c=Math.cos(a),s=Math.sin(a),W=(l,z,w)=>[x+(l*c-w*s)*sc,y+(l*s+w*c)*sc,z*sc],N=(l,z,w)=>[l*c-w*s,l*s+w*c,z];
 const half=z=>z<.95?.90:.90-(z-.95)*.42;
 for(let i=0;i<OUT.length-1;i++){const[p,q]=[OUT[i],OUT[i+1]],w0=half(p[1]),w1=half(q[1]),dl=q[0]-p[0],dz=q[1]-p[1],L=Math.hypot(dl,dz);let n=N(-dz/L,dl/L,0);const glass=(i===3||i===5||i===6),cc=glass?[.05,.07,.09]:i===0?[.9,.9,.86]:i>=8?[.55,.03,.03]:col;
  // front of the outline is -l; flip so that -l faces forward
  quad(o,W(-p[0],p[1],-w0),W(-p[0],p[1],w0),W(-q[0],q[1],w1),W(-q[0],q[1],-w1),N(dz/L,dl/L,0),cc,glass?3:0)}
 for(const sd of[-1,1]){const P=OUT.map(p=>W(-p[0],p[1],sd*half(p[1])));for(let i=1;i<OUT.length-1;i++)for(const p of[P[0],P[i],P[i+1]])push(o,p,N(0,.15,sd),col,0);
  const g=(l,z)=>W(-l,z,sd*(half(z)+.012));quad(o,g(-1.02,1.0),g(-.02,1.0),g(-.02,1.40),g(-.62,1.38),N(0,.2,sd),[.05,.07,.09],3);quad(o,g(.06,1.0),g(1.45,1.0),g(1.2,1.33),g(.06,1.40),N(0,.2,sd),[.05,.07,.09],3);
  for(const l of[-1.27,1.42]){const m=14,r=.335,w=sd*.915,C=W(-l,r,w);for(let i=0;i<m;i++){const A=i/m*6.2832,B=(i+1)/m*6.2832,pt=(t,q)=>W(-l+Math.cos(t)*q,r+Math.sin(t)*q,w);for(const p of[C,pt(A,r),pt(B,r)])push(o,p,N(0,0,sd),[.025,.025,.028],0);const pt2=(t,q)=>W(-l+Math.cos(t)*q,r+Math.sin(t)*q,w+sd*.008),C2=W(-l,r,w+sd*.008);for(const p of[C2,pt2(A,r*.62),pt2(B,r*.62)])push(o,p,N(0,0,sd),i%3?[.45,.46,.48]:[.12,.12,.13],0)}}}
};
const shadow=(x,y,a)=>{const c=Math.cos(a),s=Math.sin(a),W=(l,w)=>[x+l*c-w*s,y+l*s+w*c,0];for(const[g,al]of[[.35,.18],[.15,.28],[-.05,.5]])quad(flat,W(-2.1-g,-.85-g),W(2.1+g,-.85-g),W(2.1+g,.85+g),W(-2.1-g,.85+g),[0,0,1],[al,0,0],9)};
const PAL=[[.62,.05,.05],[.75,.76,.77],[.09,.17,.32],[.82,.83,.82],[.07,.08,.09],[.33,.35,.37],[.13,.30,.20],[.72,.36,.06],[.16,.34,.55]];
const parked=(x,y,a)=>{x+=(R()-.5)*.16;y+=(R()-.5)*.16;a+=(R()-.5)*.03;shadow(x,y,a);carMesh(solid,x,y,a,PAL[Math.floor(R()*PAL.length)]);block(x,y,2.12,.9,a)};
// ---- ground ----
rect(-140,-120,140,120,[.24,.34,.17],2);rect(-78,-56,78,56,[.20,.20,.21],1);
const dash=(x0,y0,x1,y1)=>{const L=Math.hypot(x1-x0,y1-y0),n=Math.floor(L/6);for(let i=0;i<n;i++){const a=(i*6+1)/L,b=(i*6+4)/L,h=x1!==x0;rect(x0+(x1-x0)*a-(h?0:.07),y0+(y1-y0)*a-(h?.07:0),x0+(x1-x0)*b+(h?0:.07),y0+(y1-y0)*b+(h?.07:0),line)}};
dash(-62,-48,62,-48);dash(-62,24,62,24);dash(-62,48,62,48);dash(-70,-42,-70,42);dash(70,-42,70,42);
const pave=(x0,y0,x1,y1)=>{box(x0,y0,x1,y1,0,.13,[.55,.54,.52],0,[.50,.49,.47],4);
 for(const q of[[x0,y0,x1,y0+.18],[x0,y1-.18,x1,y1],[x0,y0,x0+.18,y1],[x1-.18,y0,x1,y1]])quad(solid,[q[0],q[1],.132],[q[2],q[1],.132],[q[2],q[3],.132],[q[0],q[3],.132],[0,0,1],[.66,.65,.62],0)};
const house=(x0,y0,x1,y1,h,c)=>{box(x0,y0,x1,y1,.13,h,c,5,[.32,.31,.31]);block((x0+x1)/2,(y0+y1)/2,(x1-x0)/2,(y1-y0)/2,0,h)};
const tree=(x,y)=>{box(x-.13,y-.13,x+.13,y+.13,0,2.2,[.27,.19,.12]);block(x,y,.16,.16,0,2);const g=[.13+R()*.06,.30+R()*.10,.10];for(const[z,r]of[[2,1.5],[2.9,1.7],[3.8,1.25],[4.7,.7]])box(x-r,y-r,x+r,y+r,z,z+.95,g,6)};
const post=(x,y,h=1,c=[.85,.42,.05])=>{box(x-.06,y-.06,x+.06,y+.06,0,h,c);box(x-.065,y-.065,x+.065,y+.065,h*.72,h*.86,[.92,.92,.9]);block(x,y,.07,.07,0,h)};
// outer ring of houses
const HC=[[.72,.66,.56],[.66,.52,.42],[.78,.76,.71],[.55,.56,.60],[.70,.60,.48],[.62,.42,.34]];
for(let x=-76;x<76;){const w=9+R()*7;for(const y of[-1,1]){const h=6+R()*9;if(y<0){pave(x,-58,Math.min(x+w,76),-52.5);house(x+.2,-72,Math.min(x+w-.4,76),-56,h,HC[Math.floor(R()*6)])}else{pave(x,52.5,Math.min(x+w,76),58);house(x+.2,56,Math.min(x+w-.4,76),72,h,HC[Math.floor(R()*6)])}}x+=w}
for(let y=-52;y<52;){const w=9+R()*6;for(const s of[-1,1]){const h=6+R()*8,a=s<0?[-95,-79]:[79,95];pave(s<0?-81:74.5,y,s<0?-74.5:81,Math.min(y+w,52));house(a[0],y+.2,a[1],Math.min(y+w-.4,52),h,HC[Math.floor(R()*6)])}y+=w}
// left block and southern blocks
pave(-64,-42,-14,18);house(-61,-39,-40,-22,9,HC[0]);house(-37,-39,-17,-24,7,HC[3]);house(-61,-16,-44,14,12,HC[1]);for(let i=0;i<5;i++)tree(-36+i*5,-12+(i%2)*5);for(let i=0;i<4;i++)tree(-34+i*5.5,8);
pave(-64,30,-6,42);house(-61,33,-46,40,7,HC[4]);house(-42,33,-26,40,9,HC[2]);house(-22,33,-9,40,6,HC[5]);
// two houses with a narrow garage between them
pave(-3,30,18.4,42);house(0,32,18.2,40,7,HC[1]);pave(21.6,30,64,42);house(21.8,32,40,40,8,HC[2]);house(43,33,61,40,6,HC[0]);
box(18.4,39.6,21.6,40,0,3.4,[.5,.42,.36]);block(20,39.8,1.6,.2);box(18.2,32,21.8,40,3.0,3.4,[.45,.44,.44]);post(18.55,30.3,1);post(21.45,30.3,1);
// car park
pave(-10,-42,64,-39.5);for(let i=0;i<7;i++)tree(-5+i*11,-40.8);box(-10,-39.7,64,-39.45,.13,1.9,[.56,.31,.23],7);block(27,-39.57,37,.13);
const free=[];const row=(y0,y1,a,keep)=>{for(let i=0;i<=26;i++){const x=-6+i*2.55;rect(x-.05,y0,x+.05,y1,line);if(i<26){const cx=x+1.275,cy=(y0+y1)/2;if(keep.includes(i))free.push([cx,cy,a]);else if(R()<.8)parked(cx,cy,a+(R()<.35?Math.PI:0));else free.push([cx,cy,a])}}};
row(-39.2,-34.2,-Math.PI/2,[9]);row(-27.4,-22.4,Math.PI/2,[4,17]);rect(-6,-22.44,60.3,-22.34,line);row(-22.3,-17.3,-Math.PI/2,[12]);
row(-10.4,-5.4,Math.PI/2,[7,20]);pave(-10,-5.2,64,-3);for(let i=0;i<7;i++)tree(-4+i*10.5,-4.1);
for(const[x,y,d]of[[4,-30.8,1],[34,-30.8,1],[18,-13.9,-1],[48,-13.9,-1]]){rect(x-1.1,y-.08,x+1.1,y+.08,line);const t=x+d*1.1;for(const p of[[t+d*.9,y,0],[t,y-.45,0],[t,y+.45,0]])push(flat,p,[0,0,1],line,0)}
for(const[x,y]of[[62,-30],[62,-20],[-9,-30],[-9,-14]])post(x,y,1.1);
// kerb parking along the street
pave(-10,5,64,17.8);house(-7,-1.5+8,12,15,8,HC[3]);house(16,6.5,33,15,10,HC[5]);house(37,6.5,60,15,7,HC[4]);
// the second free space is a tight one: 5.45 m between the bumpers
for(let i=0;i<=11;i++){const x=i===7?35.8:i===8?41.7:-7+i*6.1;rect(x-.05,17.9,x+.05,20,line);if(i<11&&![3,7].includes(i))if(i===6||i===8){const q=i===6?33.905:43.595;shadow(q,18.95,Math.PI);carMesh(solid,q,18.95,Math.PI,PAL[i]);block(q,18.95,2.12,.9,Math.PI)}else parked(-7+i*6.1+3.05,18.95,Math.PI);}rect(-7,19.96,60.1,20.06,line);
// a narrow one-way street: one line of cars, and a kerb only 3.5 m away from them
pave(-60,23.4,-24,24.9);for(let i=0;i<6;i++){const x=-57+i*5.9;rect(x-.05,17.9,x+.05,20,line);if(i<5&&i!==2)parked(x+2.95,18.95,Math.PI)}rect(-27.55,17.9,-27.45,20,line);rect(-57,19.96,-27.5,20.06,line);for(let i=0;i<4;i++)post(-54+i*8,24.2,.95,[.12,.14,.17]);
for(let i=0;i<9;i++)post(-8+i*8.4,17.2,.95,[.12,.14,.17]);
// three free spaces one after the other, on the other side of the street
for(let i=0;i<=6;i++){const x=24.4+i*6;rect(x-.05,28,x+.05,30,line);if(i<6&&(i<1||i>3))parked(x+3,29,0)}rect(24.4,27.96,60.4,28.06,line);
for(const x of[-66,66])for(const y of[-44.6,20.6]){for(let i=0;i<7;i++)rect(x-3.4+i*1.05,y-1.4,x-2.9+i*1.05,y+1.4,line)}
const moving=[];carMesh(moving,0,0,0,[.80,.12,.08]);
// people for the surveillance test: +x is where they look
const person=(()=>{const o=[],keep=solid.length;const add=(...a)=>box(...a);add(-.09,-.17,.09,-.03,0,.82,[.10,.13,.22]);add(-.09,.03,.09,.17,0,.82,[.10,.13,.22]);add(-.14,-.22,.14,.22,.82,1.46,[.62,.16,.12]);add(-.07,-.30,.07,-.22,.85,1.42,[.55,.14,.10]);add(-.07,.22,.07,.30,.85,1.42,[.55,.14,.10]);add(-.10,-.09,.10,.09,1.50,1.76,[.78,.58,.46]);add(-.11,-.10,.05,.10,1.70,1.80,[.12,.08,.05]);o.push(...solid.splice(keep));return o})();
const trolley=(()=>{const keep=solid.length;box(.25,-.28,1.05,.28,.35,1.0,[.62,.65,.68]);box(.22,-.28,.28,.28,1.0,1.08,[.75,.12,.10]);for(const x of[.35,.95])for(const y of[-.24,.2])box(x,y,x+.1,y+.04,0,.12,[.05,.05,.05]);return solid.splice(keep)})();
const START={creneau:{x:8.9,y:22.3,a:Math.PI,t:'Créneau'},bataille:{x:10.6,y:-30.6,a:0,t:'En bataille'},petite:{x:33.3,y:22.3,a:Math.PI,t:'Petite place'},sortie:{x:38.7,y:18.98,a:Math.PI,t:'Sortir'},garage:{x:14.6,y:25.6,a:Math.PI,t:'Garage étroit'},rue:{x:-44.5,y:21.75,a:Math.PI+.09,t:'Rue étroite'},serre:{x:8.4,y:-29.3,a:-.14,t:'Mal placé'},trois:{x:25,y:26.2,a:0,t:'Trois places'}};
// a small box trailer: axle at the origin, drawbar of length L towards the car
const trailer=L=>{const keep=solid.length,f=Math.min(L*.62,2.6),b=Math.min(L*.42,1.7),g=[.55,.58,.62],k=[.07,.07,.08];box(-b,-.62,f,.62,.42,.50,k);box(-b,-.64,f,-.60,.50,.82,g);box(-b,.60,f,.64,.50,.82,g);box(f-.04,-.62,f,.62,.50,.82,g);box(-b,-.62,-b+.04,.62,.50,.82,g);box(f,-.04,L-.04,.04,.38,.46,k);for(const y of[-.80,.66]){box(-.29,y,.29,y+.14,.12,.46,k);box(-.17,y,.17,y+.14,.0,.58,k)}for(const y of[-.6,.46])box(-b-.02,y,-b,y+.14,.55,.63,[.8,.08,.06]);return new Float32Array(solid.splice(keep))};
return{trailer,flat:new Float32Array(flat),solid:new Float32Array(solid),moving:new Float32Array(moving),person:new Float32Array(person),trolley:new Float32Array(trolley),obs,free,START};
})();
if(typeof module!=='undefined')module.exports=T;
