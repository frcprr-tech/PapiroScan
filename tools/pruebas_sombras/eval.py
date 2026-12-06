import numpy as np, cv2, sys
from synth import make
from algos import old,new
def lum(x): return cv2.cvtColor(x,cv2.COLOR_BGR2GRAY).astype(np.float32)
def metrics(gt,out):
    # normalizar escala global (el blanco objetivo puede diferir): ajustar por mediana del papel
    g=lum(gt); o=lum(out)
    paper=g>200
    sc=np.median(g[paper])/max(np.median(o[paper]),1)
    o2=np.clip(o*sc,0,255)
    paper_std=o2[paper].std()
    ink=(g<80)
    contrast=np.median(o2[paper])-np.median(o2[ink])
    err=np.abs(o2-g).mean()
    # color del logo rojo y bloque oscuro (fidelidad)
    logo=out[100:290,1260:1470].reshape(-1,3).mean(0); gl=gt[100:290,1260:1470].reshape(-1,3).mean(0)
    blk=lum(out)[1000:1200,150:700].mean()*sc; gb=g[1000:1200,150:700].mean()
    return dict(paperStd=round(float(paper_std),1),contraste=round(float(contrast),1),errMedio=round(float(err),1),
                logoBGR=[int(v) for v in logo],logoGT=[int(v) for v in gl],bloque=int(blk),bloqueGT=int(gb))
for kind in ("dura","suave","mixta"):
    gt,shot=make(kind)
    for name,f in (("foto",lambda x:x),("actual",old),("nuevo",new)):
        out=f(shot); m=metrics(gt,out); print(kind,name,m)
        cv2.imwrite(f"{kind}_{name}.jpg",out,[cv2.IMWRITE_JPEG_QUALITY,85])
    cv2.imwrite(f"{kind}_gt.jpg",gt)
