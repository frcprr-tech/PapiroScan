# Réplica paso a paso del ShadowRemover.kt para verificar que el port hace lo mismo que el prototipo.
import numpy as np, cv2
def box(x,r): return cv2.boxFilter(x,-1,(2*r+1,2*r+1),normalize=True,borderType=cv2.BORDER_REFLECT)
def p95(c):
    c8=np.clip(c,0,255).astype(np.uint8); hist=np.bincount(c8.ravel(),minlength=256); t=int(c8.size*0.95); acc=0
    for i in range(256):
        acc+=hist[i]
        if acc>=t: return max(float(i),40.0)
def remove(bgr):
    h,w=bgr.shape[:2]; s=min(640/max(w,h),1.0); sw=max(32,round(w*s)); sh=max(32,round(h*s))
    small8=cv2.resize(bgr,(sw,sh),interpolation=cv2.INTER_AREA); small=small8.astype(np.float32)
    gray=cv2.cvtColor(small8,cv2.COLOR_BGR2GRAY).astype(np.float32)
    b=max(5,round(max(sw,sh)/90))|1
    bg=cv2.morphologyEx(small,cv2.MORPH_CLOSE,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(b,b)))
    bg=cv2.dilate(bg,cv2.getStructuringElement(cv2.MORPH_RECT,(3,3)))
    ch=cv2.split(bg); lum=(ch[0]+ch[1]+ch[2])*(1/3)
    ref=[p95(c) for c in ch]; rm=max(np.mean(ref),1)
    ls=np.maximum(lum,1); chroma=sum(np.abs(ch[c]/ls-ref[c]/rm) for c in range(3))
    valid8=((lum>0.30*rm)&(chroma<0.30)).astype(np.uint8)*255; vf=valid8.astype(np.float32)/255
    bgm=bg*vf[...,None]; filled=np.zeros_like(bg); have=np.zeros((sh,sw),np.uint8)
    for sig in (2,6,16,40):
        num=cv2.GaussianBlur(bgm,(0,0),sig); den=cv2.GaussianBlur(vf,(0,0),sig)
        ok=(den>0.15)&(have==0); den=np.maximum(den,1e-6); cand=num/den[...,None]
        filled[ok]=cand[ok]; have[ok]=255
    filled[have==0]=ref; filled[valid8>0]=bg[valid8>0]
    r=max(4,b); eps=(0.02*255)**2
    mI=box(gray,r); vI=box(gray*gray,r)-mI*mI+eps; g=[]
    for c in range(3):
        p=filled[...,c]; mp=box(p,r); cIp=box(gray*p,r)-mI*mp; a=cIp/vI; bb=mp-a*mI
        q=box(a,r)*gray+box(bb,r); g.append(cv2.GaussianBlur(q,(0,0),1.0))
    out=[]
    for c in range(3):
        full=cv2.resize(g[c],(w,h),interpolation=cv2.INTER_CUBIC); full=np.maximum(full,12); full=248/full
        out.append(np.clip(bgr[...,c].astype(np.float32)*full+0.5,0,255).astype(np.uint8))  # convertTo redondea
    out=cv2.merge(out)
    mean=(g[0]+g[1]+g[2])/3; strong=(mean<248/1.7).astype(np.uint8)*255
    if strong.any():
        sf=cv2.resize(strong,(w,h),interpolation=cv2.INTER_NEAREST); sm=cv2.bilateralFilter(out,5,18,5); out[sf>0]=sm[sf>0]
    return out
