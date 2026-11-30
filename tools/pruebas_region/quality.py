import numpy as np, cv2
from region import plan, orient
from warpk import warp_doc
# Foto sintética de 50 MP: hoja con letra pequeña y líneas finas de plano, en perspectiva
W,H=8160,6144
page=np.full((4400,3200,3),245,np.uint8)
for y in range(80,4300,46):
    cv2.putText(page,"Cota 12.45 m  Eje B-7  Muro 0.15  escala 1:50",(60,y),cv2.FONT_HERSHEY_SIMPLEX,0.9,(30,30,30),1,cv2.LINE_AA)
for x in range(0,3200,23): cv2.line(page,(x,0),(x,4400),(90,90,200),1)
frame=np.full((H,W,3),(60,110,70),np.uint8)
def test(qn,name):
    dst=np.float32(np.array(qn)*[W,H])
    M=cv2.getPerspectiveTransform(np.float32([[0,0],[3199,0],[3199,4399],[0,4399]]),dst)
    img=frame.copy(); cv2.warpPerspective(page,M,(W,H),img,flags=cv2.INTER_AREA,borderMode=cv2.BORDER_TRANSPARENT)
    q=np.array(qn)
    # ANTES: foto completa reducida a 4096 px y luego enderezar
    s=4096/max(W,H); small=cv2.resize(img,(round(W*s),round(H*s)),interpolation=cv2.INTER_LINEAR)
    old,aold=warp_doc(small,q)
    # AHORA: solo la zona del documento, a resolución completa (o /2 si excede el presupuesto)
    (x0,y0,x1,y1),smp,q2,(u0,v0,u1,v1),(uw,uh)=plan(q,W,H,0,4096)
    crop=img[y0:y1,x0:x1]
    if smp>1: crop=cv2.resize(crop,((x1-x0)//smp,(y1-y0)//smp),interpolation=cv2.INTER_AREA)
    sx=crop.shape[1]/(u1-u0)
    new,anew=warp_doc(crop,q2,frame=(u0*sx,v0*sx,uw*sx,uh*sx))
    # Referencia ideal: enderezar desde la foto completa sin reducir, al tamaño de la nueva
    ref,_=warp_doc(img,q)
    ref=cv2.resize(ref,(new.shape[1],new.shape[0]),interpolation=cv2.INTER_AREA)
    up_old=cv2.resize(old,(new.shape[1],new.shape[0]),interpolation=cv2.INTER_CUBIC)
    psnr=lambda a,b: cv2.PSNR(a,b)
    sharp=lambda a: cv2.Laplacian(cv2.cvtColor(a,cv2.COLOR_BGR2GRAY),cv2.CV_64F).var()
    print(f"{name}: página antes {old.shape[1]}x{old.shape[0]}  ahora {new.shape[1]}x{new.shape[0]} (muestra 1/{smp})")
    print(f"   proporción antes {aold:.4f} ahora {anew:.4f}   fidelidad (PSNR vs ideal) antes {psnr(up_old,ref):.1f} dB ahora {psnr(new,ref):.1f} dB   nitidez antes {sharp(up_old):.0f} ahora {sharp(new):.0f}")
    return old,new
test([[0.32,0.22],[0.66,0.24],[0.67,0.78],[0.30,0.76]],"Hoja ocupando ~1/3 del ancho")
o,n=test([[0.20,0.06],[0.80,0.08],[0.82,0.95],[0.18,0.93]],"Plano ocupando ~60%")
test([[0.03,0.02],[0.97,0.03],[0.98,0.98],[0.02,0.97]],"Hoja llenando la foto")
