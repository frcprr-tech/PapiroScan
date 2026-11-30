import numpy as np, cv2
from region import orient
from strips import kotlin_region
rng=np.random.default_rng(3)
H,W=6144,8160
up=np.full((H,W,3),200,np.uint8)
up[:]=(rng.random((H,W,1))*60+150).astype(np.uint8)
for x in range(0,W,29): cv2.line(up,(x,0),(x,H),(40,40,160),1)
for y in range(0,H,31): cv2.line(up,(0,y),(W,y),(160,40,40),1)
for y in range(200,H,120): cv2.putText(up,"Cota 12.45 Eje B-7 1:50",(300,y),cv2.FONT_HERSHEY_SIMPLEX,1.4,(10,10,10),2,cv2.LINE_AA)
quads=[np.array([[0.32,0.22],[0.66,0.24],[0.67,0.78],[0.30,0.76]]),np.array([[0.20,0.06],[0.80,0.08],[0.82,0.95],[0.18,0.93]]),np.array([[0.03,0.02],[0.97,0.03],[0.98,0.98],[0.02,0.97]])]
for rot in (0,90,180,270):
    raw=orient(up,(360-rot)%360)
    for i,q in enumerate(quads):
        got,(u0,v0,u1,v1),sc=kotlin_region(raw,q,rot,4096)
        ref=up[v0:v1,u0:u1]
        if sc<1:
            # misma reducción (muestreo 1/s + bilineal) pero de una sola vez, sin franjas
            s_=1
            while s_*2<=1.0/sc: s_*=2
            r2=ref if s_==1 else cv2.resize(ref,((ref.shape[1]+s_-1)//s_,(ref.shape[0]+s_-1)//s_),interpolation=cv2.INTER_AREA)
            ref=cv2.resize(r2,(got.shape[1],got.shape[0]),interpolation=cv2.INTER_LINEAR)
        assert ref.shape==got.shape,(ref.shape,got.shape)
        d=np.abs(ref.astype(int)-got.astype(int))
        rowerr=d.mean(axis=(1,2))
        # corrimiento: correlación de bordes en x e y
        g1=cv2.Canny(cv2.cvtColor(ref,cv2.COLOR_BGR2GRAY),50,150).astype(np.float32); g2=cv2.Canny(cv2.cvtColor(got,cv2.COLOR_BGR2GRAY),50,150).astype(np.float32)
        (dx,dy),_=cv2.phaseCorrelate(g1,g2)
        print(f"rot={rot:3d} caso={i} recorte {got.shape[1]}x{got.shape[0]} escala={sc:.3f} PSNR={cv2.PSNR(ref,got):5.1f} dB  peor franja={rowerr.max():5.2f}  desplazamiento=({dx:+.2f},{dy:+.2f}) px")
