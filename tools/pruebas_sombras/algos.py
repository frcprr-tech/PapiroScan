import numpy as np, cv2
def old(bgr):
    h,w=bgr.shape[:2]; s=min(320/max(w,h),1)
    k=cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(15,15)); out=[]
    for c in cv2.split(bgr):
        sm=cv2.resize(c,(max(16,round(w*s)),max(16,round(h*s))),interpolation=cv2.INTER_AREA)
        bg=cv2.dilate(sm,k); bg=cv2.medianBlur(bg,21); bg=cv2.GaussianBlur(bg,(0,0),6)
        bg=cv2.resize(bg,(w,h),interpolation=cv2.INTER_LINEAR).astype(np.float32); bg=np.maximum(bg,20)
        out.append(np.clip(c.astype(np.float32)/bg*245,0,255).astype(np.uint8))
    return cv2.merge(out)

def box(x,r): return cv2.boxFilter(x,-1,(2*r+1,2*r+1),borderType=cv2.BORDER_REFLECT)
def guided(I,p,r,eps):
    mI=box(I,r); mp=box(p,r); cIp=box(I*p,r)-mI*mp; vI=box(I*I,r)-mI*mI
    a=cIp/(vI+eps); b=mp-a*mI
    return box(a,r)*I+box(b,r)

def new(bgr, S=640):
    h,w=bgr.shape[:2]; s=min(S/max(w,h),1.0)
    sw,sh=max(32,round(w*s)),max(32,round(h*s))
    small=cv2.resize(bgr,(sw,sh),interpolation=cv2.INTER_AREA).astype(np.float32)
    gray=cv2.cvtColor(small.astype(np.uint8),cv2.COLOR_BGR2GRAY).astype(np.float32)
    # 1) Fondo local = "papel" en cada zona: cierre morfológico pequeño (borra letras) sobre cada canal.
    b=max(5,round(max(sw,sh)/90))|1
    k=cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(b,b))
    bg=np.stack([cv2.morphologyEx(small[...,c],cv2.MORPH_CLOSE,k) for c in range(3)],-1)
    bg=cv2.dilate(bg,cv2.getStructuringElement(cv2.MORPH_RECT,(3,3)))
    L=bg.mean(-1)
    # 2) Validez: es papel si es claro respecto a su vecindario amplio y poco saturado respecto al papel.
    big=max(9,round(max(sw,sh)/12))|1
    Lmax=cv2.dilate(L,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(big,big)))
    ref=np.percentile(bg.reshape(-1,3),95,axis=0)                    # color del papel bien iluminado
    chroma=np.abs(bg/np.maximum(L[...,None],1)-ref/ref.mean()).sum(-1)
    texture=cv2.Laplacian(gray,cv2.CV_32F,ksize=3); texture=box(np.abs(texture),2)
    valid=((L>0.30*ref.mean())&(chroma<0.30)).astype(np.float32)
    # quitar validez donde hay mucha textura sin papel claro (fotos, bloques oscuros)
    # 3) Rellenar zonas no válidas desde el papel vecino (convolución normalizada, varias escalas).
    est=np.zeros_like(bg); wsum=np.zeros_like(L)
    filled=np.zeros_like(bg); have=np.zeros_like(L)
    for sig in (2,6,16,40):
        num=cv2.GaussianBlur(bg*valid[...,None],(0,0),sig); den=cv2.GaussianBlur(valid,(0,0),sig)
        cand=num/np.maximum(den[...,None],1e-6); ok=(den>0.15)&(have<0.5)
        filled[ok]=cand[ok]; have[ok]=1
    filled[have<0.5]=ref
    illum=np.where(valid[...,None]>0.5,bg,filled)
    illum=cv2.medianBlur(illum.astype(np.float32),5)
    # 4) Suavizar respetando los bordes de la sombra (filtro guiado con la imagen en grises).
    r=max(4,b); eps=(0.02*255)**2
    illum=np.stack([guided(gray,illum[...,c],r,eps) for c in range(3)],-1)
    illum=cv2.GaussianBlur(illum,(0,0),1.0)
    # 5) Volver a tamaño completo y dividir.
    illumF=cv2.resize(illum,(w,h),interpolation=cv2.INTER_CUBIC)
    illumF=np.maximum(illumF,12)
    target=np.array([248,248,248],np.float32)
    out=bgr.astype(np.float32)*(target/illumF)
    # 6) Ruido: donde se aclaró mucho, suavizar un poco el papel (no el texto).
    gain=(target.mean()/illumF.mean(-1))
    wgt=np.clip((gain-1.5)/1.2,0,0.6)[...,None]
    if wgt.max()>0:
        den=cv2.bilateralFilter(np.clip(out,0,255).astype(np.uint8),5,18,5).astype(np.float32)
        out=out*(1-wgt)+den*wgt
    return np.clip(out,0,255).astype(np.uint8)
