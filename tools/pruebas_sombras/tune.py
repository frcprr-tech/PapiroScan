import numpy as np, cv2, itertools, algos
from synth import make
from eval import lum
gt,shot=make("dura")
h,w=gt.shape[:2]
m=np.zeros((h,w),np.uint8)
cv2.fillPoly(m,[np.array([[0,int(h*0.45)],[int(w*0.62),int(h*0.38)],[int(w*0.75),h],[0,h]],np.int32)],255)
edge=cv2.morphologyEx(m,cv2.MORPH_GRADIENT,np.ones((61,61),np.uint8))>0
g=lum(gt); paper=g>200
def score(out):
    o=lum(out); sc=np.median(g[paper])/np.median(o[paper]); o=o*sc
    return round(float(np.abs(o-g)[edge&paper].mean()),1), round(float(o[paper].std()),1), round(float(np.abs(o-g).mean()),1)
print("actual",score(algos.old(shot)))
import inspect
src=inspect.getsource(algos.new)
for S in (640,1024):
  for med in (True,False):
    for epsf in (0.02,0.05):
        code=src.replace("def new(bgr, S=640):","def f(bgr, S=%d):"%S).replace("eps=(0.02*255)**2","eps=(%g*255)**2"%epsf)
        if not med: code=code.replace("illum=cv2.medianBlur(illum.astype(np.float32),5)","illum=illum.astype(np.float32)")
        ns={}; exec("import numpy as np, cv2\nfrom algos import box, guided\n"+code,ns)
        print(S,med,epsf,score(ns['f'](shot)))
