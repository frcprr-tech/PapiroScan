"""Fotos sintéticas de documentos (sin fotos reales) para probar la app web: documento en perspectiva
sobre distintos fondos, con sombra y ruido. Guarda RGBA crudo (cabecera: ancho, alto) + esquinas reales."""
import sys, json, numpy as np, cv2
sys.path.insert(0, __import__('os').path.join(__import__('os').path.dirname(__file__), '..', 'pruebas_sombras'))
from synth import document, shadow_field
rng=np.random.default_rng(3)
def background(kind,w,h):
    yy,xx=np.mgrid[0:h,0:w].astype(np.float32)
    if kind=="madera":
        base=np.stack([40+10*np.sin(xx/37+yy/300),70+15*np.sin(xx/29),110+20*np.sin(xx/31+yy/500)],-1)
    elif kind=="gris":
        base=np.full((h,w,3),(95,98,102),np.float32)
    else:
        base=np.full((h,w,3),(170,190,205),np.float32)
    return base+rng.normal(0,6,(h,w,3))
cases=[("madera",[[520,380],[2480,300],[2700,3550],[380,3650]],"suave"),
       ("gris",[[700,600],[2350,520],[2550,3300],[560,3420]],"dura"),
       ("clara",[[450,450],[2600,420],[2620,3700],[420,3720]],"mixta"),
       ("madera",[[900,300],[2900,700],[2300,3900],[200,3400]],"suave")]
W,H=3024,4032
out=[]
for i,(bgk,corners,sh) in enumerate(cases):
    doc=document(seed=i); dh,dw=doc.shape[:2]
    il=shadow_field(dw,dh,sh); docs=(doc*il)
    Hm=cv2.getPerspectiveTransform(np.float32([[0,0],[dw,0],[dw,dh],[0,dh]]),np.float32(corners))
    warped=cv2.warpPerspective(docs,Hm,(W,H),flags=cv2.INTER_LINEAR)
    mask=cv2.warpPerspective(np.ones((dh,dw),np.float32),Hm,(W,H))
    img=background(bgk,W,H)*(1-mask[...,None])+warped*mask[...,None]
    img=(img+rng.normal(0,3,img.shape)).clip(0,255).astype(np.uint8)
    rgba=cv2.cvtColor(img,cv2.COLOR_BGR2RGBA)
    name=f"foto{i}"
    with open(name+".raw","wb") as f: f.write(np.array([W,H],np.uint32).tobytes()); f.write(rgba.tobytes())
    cv2.imwrite(name+".jpg",img,[cv2.IMWRITE_JPEG_QUALITY,80])
    out.append(dict(name=name,corners=corners,fondo=bgk,sombra=sh))
json.dump(out,open("casos.json","w"),indent=1)
print("ok",len(out))
