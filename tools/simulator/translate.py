"""Turns the app's compiled Java classes into JavaScript, method by method, without interpreting their meaning."""
import sys,json,struct,os,re
from classfile import *
root,out=sys.argv[1],sys.argv[2];roots=sys.argv[3:]
PRE='com/drivehub/'
classes={};todo=list(roots);lib=set()
OPS='nop aconst_null iconst_m1 iconst_0 iconst_1 iconst_2 iconst_3 iconst_4 iconst_5 lconst_0 lconst_1 fconst_0 fconst_1 fconst_2 dconst_0 dconst_1 bipush sipush ldc ldc_w ldc2_w iload lload fload dload aload'.split()
def ident(s):return re.sub(r'[^A-Za-z0-9_$]',lambda m:'_%x_'%ord(m.group(0)),s)
def mname(n,d):return ident(n+args_key(d))
def args_key(d):return '$'+d[1:d.index(')')].replace('/','.').replace('com.drivehub.kamera.','')
def load(n):
    if n in classes:return
    c=Class(open(f'{root}/{n}.class','rb').read());classes[n]=c
    for m in [c.sup]+c.ifs:
        if m and m.startswith(PRE):load(m)
def q(v):return json.dumps(v)
def cn(n):
    if n.startswith(PRE):
        load(n) if n not in classes else None
        return 'C.'+ident(n[len(PRE)+7:])
    return 'J.'+ident(n)
def num(v):
    if v!=v:return 'NaN'
    if v in(float('inf'),float('-inf')):return 'Infinity' if v>0 else '-Infinity'
    return repr(v) if v>=0 and not(v==0 and str(v)[0]=='-') else '('+repr(v)+')'
ZERO={'I':'0','J':'0','F':'0','D':'0','Z':'0','B':'0','S':'0','C':'0'}
def method(c,m):
    code=R(m['attrs']['Code']);ms=code.u2();ml=code.u2();b=code.n(code.u4());ex=[(code.u2(),code.u2(),code.u2(),code.u2()) for _ in range(code.u2())]
    st=bool(m['flags']&8);A,_=args(m['desc']);pn=[];k=0 if st else 1
    for a in A:pn.append(f'l{k}');k+=2 if a in 'JD' else 1
    ins={};leaders={0};p=0
    s2=lambda i:struct.unpack_from('>h',b,i)[0];s4=lambda i:struct.unpack_from('>i',b,i)[0];u2=lambda i:struct.unpack_from('>H',b,i)[0]
    L=[]
    while p<len(b):
        o=b[p];n=1;w=None
        if o==0xc4:
            o2=b[p+1];w=u2(p+2)
            if o2==0x84:L.append((p,'iinc',(w,s2(p+4)),p+6));p+=6
            else:L.append((p,o2,w,p+4));p+=4
            continue
        if o in(16,18,188) or 21<=o<=25 or 54<=o<=58 or o==169:arg=b[p+1];n=2;
        elif o in(17,19,20,187,189,192,193) or 178<=o<=184:arg=u2(p+1);n=3
        elif o==132:L.append((p,'iinc',(b[p+1],struct.unpack_from('b',b,p+2)[0]),p+3));p+=3;continue
        elif 153<=o<=168 or o in(198,199):arg=p+s2(p+1);n=3;leaders|={arg,p+3}
        elif o in(185,186):arg=u2(p+1);n=5
        elif o in(170,171):
            q0=(p+4)&~3;df=p+s4(q0)
            if o==170:lo,hi=s4(q0+4),s4(q0+8);T=[(lo+i,p+s4(q0+12+4*i)) for i in range(hi-lo+1)];e=q0+12+4*(hi-lo+1)
            else:k2=s4(q0+4);T=[(s4(q0+8+8*i),p+s4(q0+12+8*i)) for i in range(k2)];e=q0+8+8*k2
            leaders|={df,e}|{t for _,t in T};L.append((p,o,(df,T),e));p=e;continue
        elif o==197:arg=(u2(p+1),b[p+3]);n=4
        else:arg=None
        if o==16:arg=struct.unpack_from('b',b,p+1)[0]
        if o==17:arg=s2(p+1)
        L.append((p,o,arg,p+n));p+=n
    for a,e,h,t in ex:leaders|={h,a,e}
    # stack depth and value widths: words tracked per entry
    byp={x[0]:i for i,x in enumerate(L)};st_in={0:()};work=[0];body={}
    for a,e,h,t in ex:st_in[h]=('A',);work.append(h)
    done=set()
    while work:
        start=work.pop()
        if start in done:continue
        done.add(start);S=list(st_in[start]);i=byp[start];J=[]
        nv=lambda:f's{len(S)}'
        def push(e,t='I'):J.append(f's{len(S)}={e}');S.append(t)
        def pop():S.pop();return f's{len(S)}'
        def go(t):
            if t in st_in:assert len(st_in[t])==len(S),(c.name,m['name'],t)
            else:st_in[t]=tuple(S)
            if t not in done:work.append(t)
            return f'pc={t};continue'
        ended=False
        while i<len(L):
            p,o,a,nx=L[i]
            if p!=start and p in leaders:J.append(go(p));ended=True;break
            i+=1
            if o=='iinc':J.append(f'l{a[0]}=(l{a[0]}+{a[1]})|0'.replace('+-','-'))
            elif o==0:pass
            elif o==1:push('null','A')
            elif 2<=o<=8:push(str(o-3))
            elif o in(9,10):push(str(o-9),'J')
            elif 11<=o<=13:push(str(o-11),'F')
            elif o in(14,15):push(str(o-14),'D')
            elif o in(16,17):push(str(a))
            elif o in(18,19,20):
                k=c.c[a]
                if k[0]=='str':push(q(c.c[k[1]][1]),'A')
                elif k[0]=='class':push(q(c.c[k[1]][1]),'A')
                else:push(num(k[1]),{'int':'I','float':'F','long':'J','double':'D'}[k[0]])
            elif 21<=o<=25:push(f'l{a}','IJFDA'[o-21])
            elif 26<=o<=45:push(f'l{(o-26)%4}','IJFDA'[(o-26)//4])
            elif 46<=o<=53:
                x=pop();y=pop();push(f'$ck({y},{x})[{x}]','IJFDAIII'[o-46])
            elif 54<=o<=58:x=pop();J.append(f'l{a}={x}')
            elif 59<=o<=78:x=pop();J.append(f'l{(o-59)%4}={x}')
            elif 79<=o<=86:v=pop();x=pop();y=pop();J.append(f'$ck({y},{x})[{x}]={v}')
            elif o==87:pop()
            elif o==88:
                if S.pop() not in 'JD':S.pop()
            elif o==89:push(f's{len(S)-1}',S[-1])
            elif o==90:
                n=len(S);J.append(f's{n}=s{n-1};s{n-1}=s{n-2};s{n-2}=s{n}');S[-2:]=[S[-1],S[-2],S[-1]]
            elif o==91:
                n=len(S)
                if S[-2] in 'JD':J.append(f's{n}=s{n-1};s{n-1}=s{n-2};s{n-2}=s{n}');S[-2:]=[S[-1],S[-2],S[-1]]
                else:J.append(f's{n}=s{n-1};s{n-1}=s{n-2};s{n-2}=s{n-3};s{n-3}=s{n}');S[-3:]=[S[-1],S[-3],S[-2],S[-1]]
            elif o==92:
                n=len(S)
                if S[-1] in 'JD':push(f's{n-1}',S[-1])
                else:J.append(f's{n}=s{n-2};s{n+1}=s{n-1}');S+=S[-2:]
            elif o==93:
                n=len(S);assert S[-1] in 'JD'
                J.append(f's{n}=s{n-1};s{n-1}=s{n-2};s{n-2}=s{n}');S[-2:]=[S[-1],S[-2],S[-1]]
            elif o==94:
                n=len(S);assert S[-1] in 'JD'
                if S[-2] in 'JD':J.append(f's{n}=s{n-1};s{n-1}=s{n-2};s{n-2}=s{n}');S[-2:]=[S[-1],S[-2],S[-1]]
                else:J.append(f's{n}=s{n-1};s{n-1}=s{n-2};s{n-2}=s{n-3};s{n-3}=s{n}');S[-3:]=[S[-1],S[-3],S[-2],S[-1]]
            elif o==95:n=len(S);J.append(f't=s{n-1};s{n-1}=s{n-2};s{n-2}=t');S[-1],S[-2]=S[-2],S[-1]
            elif 96<=o<=115:
                y=pop();x=pop();k=(o-96)//4;t='IJFD'[(o-96)%4];sy='+-*/%'[k]
                if t=='I':e=[f'({x}+{y})|0',f'({x}-{y})|0',f'Math.imul({x},{y})',f'$idiv({x},{y})',f'$irem({x},{y})'][k]
                elif t=='J':e=f'{x}{sy}{y}' if k!=3 else f'Math.trunc({x}/{y})'
                elif t=='F':e=f'Math.fround({x}{sy}{y})'
                else:e=f'{x}{sy}{y}'
                push(e,t)
            elif 116<=o<=119:x=pop();t='IJFD'[o-116];push(f'(-{x})|0' if t=='I' else f'-{x}',t)
            elif 120<=o<=131:
                y=pop();x=pop();t='IJ'[(o-120)%2];sy=['<<','>>','>>>','&','|','^'][(o-120)//2]
                if t=='I':push(f'({x}{sy}{y})|0')
                else:push(f'$l({q(sy)},{x},{y})','J')
            elif 133<=o<=147:
                x=pop();e,t=[(x,'J'),(f'Math.fround({x})','F'),(x,'D'),(f'{x}|0','I'),(f'Math.fround({x})','F'),(x,'D'),(f'$i({x})','I'),(f'Math.trunc({x})','J'),(x,'D'),(f'$i({x})','I'),(f'Math.trunc({x})','J'),(f'Math.fround({x})','F'),(f'{x}<<24>>24','I'),(f'{x}&65535','I'),(f'{x}<<16>>16','I')][o-133];push(e,t)
            elif 148<=o<=152:y=pop();x=pop();push(f'{x}>{y}?1:{x}==={y}?0:{x}<{y}?-1:{-1 if o in(149,151) else 1}')
            elif 153<=o<=158:x=pop();J.append(f'if({x}{["===","!==","<",">=",">","<="][o-153]}0){{{go(a)}}}')
            elif 159<=o<=166:y=pop();x=pop();J.append(f'if({x}{["===","!==","<",">=",">","<=","===","!=="][o-159]}{y}){{{go(a)}}}')
            elif o in(198,199):x=pop();J.append(f'if({x}{"===" if o==198 else "!=="}null){{{go(a)}}}')
            elif o==167:J.append(go(a));ended=True;break
            elif o in(170,171):
                x=pop();J.append(f'switch({x}){{'+''.join(f'case {k}:pc={t};break;' for k,t in a[1])+f'default:pc={a[0]};}}continue')
                for t in {a[0]}|{t for _,t in a[1]}:go(t)
                ended=True;break
            elif 172<=o<=176:J.append(f'return {pop()}');ended=True;break
            elif o==177:J.append('return');ended=True;break
            elif o in(178,179):
                w_,n,d=c.ref(a);r=cn(w_);own=w_
                acc=f'$s({r}).{ident("f_"+n)}'
                if not w_.startswith(PRE):lib.add(('static',w_,n,d))
                if o==178:push(acc,d[0] if d[0] in 'JFD' else 'A' if d[0] in 'L[' else 'I')
                else:x=pop();J.append(f'{acc}={x}')
            elif o in(180,181):
                w_,n,d=c.ref(a)
                if not w_.startswith(PRE):lib.add(('field',w_,n,d))
                if o==180:x=pop();push(f'{x}.{ident("f_"+n)}',d[0] if d[0] in 'JFD' else 'A' if d[0] in 'L[' else 'I')
                else:v=pop();x=pop();J.append(f'{x}.{ident("f_"+n)}={v}')
            elif 182<=o<=185:
                w_,n,d=c.ref(a);AA,rt=args(d);V=[pop() for _ in AA][::-1];recv=None if o==184 else pop();mine=w_.startswith(PRE)
                if mine:
                    f=mname(n,d);cn(w_)
                    if o==184:e=f'$s({cn(w_)}).{f}({",".join(V)})'
                    elif o==183:e=f'{cn(w_)}.prototype.{f}.call({",".join([recv]+V)})'
                    else:e=f'{recv}.{f}({",".join(V)})'
                elif w_.startswith('['):e=f'{recv}.slice()'
                else:
                    lib.add(({182:'v',183:'sp',184:'st',185:'v'}[o],w_,n,d));key=ident(n)+'$'+str(len(AA))
                    if o==184:e=f'{cn(w_)}.{key}({",".join(V)})'
                    elif o==183 and n=='<init>':e=f'{cn(w_)}.init$({",".join([recv]+V)})' if False else f'$new({recv},{cn(w_)},[{",".join(V)}],{q(d)})'
                    else:e=f'$v({recv},{q(key)},[{",".join(V)}],{q(w_)},{q(d)})'
                if rt=='Z':e=f'+({e})'
                if rt=='V':J.append(e)
                else:push(e,rt if rt in 'JFD' else 'A' if rt[0] in 'L[' else 'I')
            elif o==186:
                _,bi,nt=c.c[a];n,d=c.nt(nt);AA,rt=args(d);V=[pop() for _ in AA][::-1];mh,ba=c.boot[bi]
                bn=c.ref(c.c[mh][2])
                if bn[1]=='makeConcatWithConstants':
                    rec=c.c[c.c[ba[0]][1]][1];parts=[];vi=0;buf='';extra=1
                    for ch in rec:
                        if ch in '\x01\x02':
                            if buf:parts.append(q(buf));buf=''
                            if ch=='\x01':parts.append(f'$str({V[vi]},{q(AA[vi])})');vi+=1
                            else:parts.append('""')
                        else:buf+=ch
                    if buf:parts.append(q(buf))
                    push('""+'+'+'.join(parts) if parts else '""','A')
                else:
                    h=c.c[ba[1]];kind=h[1];tw,tn,td=c.ref(h[2]);TA,_=args(td);sam=c.c[c.c[ba[0]][1]][1];SA,_=args(sam);mine=tw.startswith(PRE)
                    P=[f'a{i}' for i in range(len(SA))];cap=[f'c{i}' for i in range(len(V))];al=cap+P
                    if mine:
                        f=mname(tn,td)
                        if kind==6:call=f'$s({cn(tw)}).{f}({",".join(al)})'
                        elif kind==8:call=f'(t=>(t.{f}({",".join(al)}),t))(new ({cn(tw)})())'
                        else:call=f'{al[0]}.{f}({",".join(al[1:])})'
                    else:
                        lib.add(('st' if kind==6 else 'v',tw,tn,td))
                        call=f'{cn(tw)}.{ident(tn)}${len(al)}({",".join(al)})' if kind==6 else f'$v({al[0]},{q(ident(tn)+"$"+str(len(al)-1))},[{",".join(al[1:])}],{q(tw)},{q(td)})'
                    push(f'$fn(({",".join(cap)})=>({",".join(P)})=>{call},[{",".join(V)}],{q(ident(n))},{q(mname(n,sam))})','A')
            elif o==187:
                w_=c.cls(a);r=cn(w_)
                if not w_.startswith(PRE):lib.add(('new',w_,'',''))
                push(f'new ({"$s("+r+")" if w_.startswith(PRE) else "J.$Box"})()','A')
            elif o==188:x=pop();push('new '+{4:'Uint8Array',5:'Uint16Array',6:'Float32Array',7:'Float64Array',8:'Int8Array',9:'Int16Array',10:'Int32Array',11:'Float64Array'}[a]+f'({x})','A')
            elif o==189:x=pop();push(f'new Array({x}).fill(null)','A')
            elif o==190:x=pop();push(f'{x}.length')
            elif o==191:J.append(f'throw {pop()}');ended=True;break
            elif o==192:pass
            elif o==193:
                x=pop();w_=c.cls(a);push(f'$is({x},{cn(w_) if w_.startswith(PRE) else q(w_)})')
            elif o in(194,195):pop()
            elif o==197:
                D=[pop() for _ in range(a[1])][::-1];push(f'$multi({q(c.cls(a[0]))},[{",".join(D)}])','A')
            else:raise Exception(('op',o,c.name,m['name']))
        body[start]=';'.join(J)
    vars_=[f's{i}' for i in range(ms+2)]+[f'l{i}' for i in range(ml+1) if f'l{i}' not in pn and not(not st and i==0)]+['t']
    head=f'({",".join(pn)}){{'+('' if st else 'let l0=this;')+f'let {",".join(vars_)};'
    if len(body)==1 and not ex:return head+body[0]+'}'
    sw=f'switch(pc){{'+''.join(f'case {k}:{v};' for k,v in sorted(body.items()))+'}'
    if not ex:return head+'let pc=0;for(;;){'+sw+'}}'
    # exception ranges are checked against the block where the throw happened
    H=''.join(f'if(pc>={a}&&pc<{e}&&{"true" if t==0 else "$is(x,"+(cn(c.cls(t)) if c.cls(t).startswith(PRE) else q(c.cls(t)))+")"}){{s0=x;pc={h};continue}}' for a,e,h,t in ex)
    return head+'let pc=0;for(;;){try{'+sw+f'}}catch(x){{x=$exc(x);{H}throw x}}}}}}'
def emit(c):
    r=cn(c.name);J=[f'{r}=class {ident(c.name.split("/")[-1])}{" extends "+(cn(c.sup) if c.sup.startswith(PRE) else "J.$Obj")}{{constructor(){{super();']
    J.append(''.join(f'this.{ident("f_"+f["name"])}={ZERO.get(f["desc"],"null")};' for f in c.fields if not f['flags']&8)+'}')
    cl=False
    for m in c.methods:
        if 'Code' not in m['attrs']:continue
        if m['name']=='<clinit>':cl=True
        J.append(('static ' if m['flags']&8 else '')+mname(m['name'],m['desc'])+method(c,m))
    J.append('};')
    J.append(f'{r}.$n={q(c.name)};{r}.$ifs={json.dumps(c.ifs)};{r}.$up={cn(c.sup) if c.sup.startswith(PRE) else "null"};{r}.$cl={"true" if cl else "false"};{r}.$ok=false;')
    ab={m['name']+'/'+str(len(args(m['desc'])[0])):mname(m['name'],m['desc']) for m in c.methods if 'Code' not in m['attrs']}
    if ab:J.append(f'{r}.$abs={json.dumps(ab)};')
    J.append(''.join(f'{r}.{ident("f_"+f["name"])}={ZERO.get(f["desc"],"null")};' for f in c.fields if f['flags']&8))
    if any(m for m in c.methods if 'Code' in m['attrs'] and not m['flags']&8) and c.flags&0x200:J.append(f'{r}.$def=1;')
    return ''.join(J)
for r in roots:load(r)
outp={}
while len(outp)<len(classes):
    for n in list(classes):
        if n not in outp:outp[n]=emit(classes[n])
order=[];seen=set()
def visit(n):
    if n in seen or n not in classes:return
    seen.add(n);visit(classes[n].sup) if classes[n].sup else None;[visit(i) for i in classes[n].ifs];order.append(n)
for n in classes:visit(n)
open(out,'w').write('\n'.join(outp[n] for n in order))
print(len(classes),'classes',os.path.getsize(out)//1024,'KB')
for x in sorted(lib):print(*x)
