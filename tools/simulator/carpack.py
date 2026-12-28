"""Shrinks the CC BY-NC-SA MG4 mesh for the browser: 16-bit positions, 8-bit normals, palette cells."""
import numpy as np,gzip,base64,json,sys
b=open(sys.argv[1],'rb').read();v=np.frombuffer(b[236:],'<f4').reshape(-1,8)
parts=[]
for g in range(5):
    r=b[56+36*g:92+36*g];parts.append([r[:16].rstrip(b'\0').decode(),*np.frombuffer(r[16:24],'<i4').tolist(),*[round(x,2) for x in np.frombuffer(r[24:],'<f4').tolist()]])
p=np.round(v[:,:3]*10).astype('<i2');n=np.round(v[:,3:6]/np.maximum(1e-6,np.linalg.norm(v[:,3:6],axis=1,keepdims=True))*127).astype('i1');c=(np.floor(v[:,6]*16)+16*np.floor(v[:,7]*16)).astype('u1')
raw=np.zeros(len(v),dtype=[('p','<i2',3),('n','i1',3),('c','u1')]);raw['p']=p;raw['n']=n;raw['c']=c
u,i=np.unique(raw,return_inverse=True);i=i.ravel()
# order vertices by first use so indices compress well
first=np.full(len(u),len(i));np.minimum.at(first,i,np.arange(len(i)));o=np.argsort(first);rank=np.empty(len(u),int);rank[o]=np.arange(len(u));i=rank[i];u=u[o]
d=np.diff(i,prepend=0).astype('<i4')
blob=u['p'].T.tobytes()+u['n'].T.tobytes()+u['c'].tobytes()+d.tobytes()
z=base64.b64encode(gzip.compress(blob,9)).decode();json.dump(dict(n=len(u),m=len(i),parts=parts,data=z),open(sys.argv[2],'w'));print(len(u),len(i),len(z)//1024,'KB')
