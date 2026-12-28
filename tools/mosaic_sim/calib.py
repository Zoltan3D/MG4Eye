"""Synthetic calibration in the 520-byte layout (order: left, right, front, rear). Plausible poses, not a real car."""
import numpy as np,sys
def rvec(R):
    import cv2
    return cv2.Rodrigues(R)[0].ravel()
def cam(C,fwd):
    f=np.array(fwd,float);f/=np.linalg.norm(f);r=np.cross(np.array([0,0,1.]),f);r/=np.linalg.norm(r);d=np.cross(f,r);R=np.stack([r,d,f]);assert np.allclose(R@R.T,np.eye(3)) and np.linalg.det(R)>0
    return R,-R@np.array(C,float)
out=[1.]
for C,f in [((-1010,-560,-1010),(-1,.03,.95)),((1012,-560,-1012),(1,.02,.96)),((6,-2090,-640),(0,-1,.42)),((-12,2065,-905),(.0,1,.62))]:
    R,t=cam(C,f);out+=[212,206,361.5,238.5,0,0,-.032,.0021,-.0004,0,*rvec(R),*t]
np.array(out,'<f8').tofile(sys.argv[1])
