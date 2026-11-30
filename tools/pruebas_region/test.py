import numpy as np, cv2
from region import *
rng=np.random.default_rng(1)
# imagen "derecha" sintética con mucho detalle fino
H,W=3000,4000
up=(rng.random((H,W,3))*255).astype(np.uint8); up=cv2.GaussianBlur(up,(3,3),0)
for i in range(0,W,37): cv2.line(up,(i,0),(W-i,H),(0,0,255),1)
cv2.putText(up,"PRISMA 123",(1500,1500),cv2.FONT_HERSHEY_SIMPLEX,6,(255,255,255),12)
quads=[np.array([[0.30,0.25],[0.72,0.28],[0.70,0.80],[0.28,0.77]]),
       np.array([[0.05,0.02],[0.98,0.04],[0.96,0.97],[0.02,0.99]]),
       np.array([[0.55,0.10],[0.95,0.12],[0.93,0.45],[0.57,0.43]])]
worst=0
for rot in (0,90,180,270):
    # crudo = derecho girado en sentido contrario (así EXIF 'rot' lo endereza)
    raw = orient(up, (360-rot)%360); rh,rw = raw.shape[:2]
    assert np.array_equal(orient(raw,rot), up)
    for qi,q in enumerate(quads):
        ref = warp(up, q)
        (x0,y0,x1,y1), s, q2, urect, (uw,uh) = plan(q, rw, rh, rot, max_dim=4096)
        crop = raw[y0:y1, x0:x1]
        crop_up = orient(crop, rot)
        # el recorte enderezado debe ser exactamente esa zona de la imagen derecha
        u0,v0,u1,v1 = urect
        assert crop_up.shape[:2]==(v1-v0,u1-u0), (rot,qi,crop_up.shape,urect)
        assert np.array_equal(crop_up, up[v0:v1,u0:u1]), (rot,qi)
        got = warp(crop_up, q2)
        d = np.abs(ref.astype(int)-got.astype(int)).mean()
        worst=max(worst,d)
        # punto a punto: quad remapeado + desplazamiento == quad original en px
        back = q2*[u1-u0,v1-v0]+[u0,v0]
        assert np.allclose(back, q*[uw,uh], atol=1e-6)
        print(f"rot={rot:3d} quad={qi} recorte crudo=({x0},{y0},{x1},{y1}) sample={s} difPix={d:.3f}")
print("peor diferencia media por píxel:", round(worst,3))
