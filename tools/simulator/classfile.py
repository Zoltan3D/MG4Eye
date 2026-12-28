"""Minimal JVM class-file reader."""
import struct
class R:
    def __init__(s,b):s.b=b;s.p=0
    def u1(s):s.p+=1;return s.b[s.p-1]
    def u2(s):s.p+=2;return struct.unpack_from('>H',s.b,s.p-2)[0]
    def u4(s):s.p+=4;return struct.unpack_from('>I',s.b,s.p-4)[0]
    def n(s,k):s.p+=k;return s.b[s.p-k:s.p]
class Class:
    def __init__(s,data):
        r=R(data);r.n(8);n=r.u2();c=s.c=[None]*n;i=1
        while i<n:
            t=r.u1()
            if t==1:c[i]=('u',r.n(r.u2()).decode('utf-8','surrogatepass'))
            elif t==3:c[i]=('int',struct.unpack('>i',r.n(4))[0])
            elif t==4:c[i]=('float',struct.unpack('>f',r.n(4))[0])
            elif t==5:c[i]=('long',struct.unpack('>q',r.n(8))[0])
            elif t==6:c[i]=('double',struct.unpack('>d',r.n(8))[0])
            elif t in(7,8,16):c[i]=({7:'class',8:'str',16:'mt'}[t],r.u2())
            elif t in(9,10,11,12,18,17):c[i]=({9:'f',10:'m',11:'m',12:'nt',18:'indy',17:'condy'}[t],r.u2(),r.u2())
            elif t==15:c[i]=('mh',r.u1(),r.u2())
            else:raise Exception(t)
            i+=2 if t in(5,6) else 1
        s.flags=r.u2();s.name=s.cls(r.u2());sup=r.u2();s.sup=s.cls(sup) if sup else None
        s.ifs=[s.cls(r.u2()) for _ in range(r.u2())]
        s.fields=[s.member(r) for _ in range(r.u2())];s.methods=[s.member(r) for _ in range(r.u2())]
        s.attrs=s.attr(r);s.boot=[]
        if 'BootstrapMethods' in s.attrs:
            q=R(s.attrs['BootstrapMethods'])
            for _ in range(q.u2()):
                m=q.u2();s.boot.append((m,[q.u2() for _ in range(q.u2())]))
    def attr(s,r):
        o={}
        for _ in range(r.u2()):
            k=s.c[r.u2()][1];o[k]=r.n(r.u4())
        return o
    def member(s,r):f=r.u2();n=s.c[r.u2()][1];d=s.c[r.u2()][1];return dict(flags=f,name=n,desc=d,attrs=s.attr(r))
    def cls(s,i):return s.c[s.c[i][1]][1]
    def nt(s,i):return s.c[s.c[i][1]][1],s.c[s.c[i][2]][1]
    def ref(s,i):return (s.cls(s.c[i][1]),)+s.nt(s.c[i][2])
def args(desc):
    o=[];i=1
    while desc[i]!=')':
        j=i
        while desc[j]=='[':j+=1
        j=desc.index(';',j)+1 if desc[j]=='L' else j+1
        o.append(desc[i:j]);i=j
    return o,desc[i+1:]
