"""Documentos sintéticos (nada de fotos reales) con sombras conocidas, para medir quitar-sombras."""
import numpy as np, cv2
from PIL import Image, ImageDraw, ImageFont
FONT="/usr/share/fonts/truetype/google-fonts/ofl/opensans/OpenSans[wdth,wght].ttf"
def document(w=1600,h=2100,seed=0):
    rng=np.random.default_rng(seed)
    im=Image.new("RGB",(w,h),(246,243,236)); d=ImageDraw.Draw(im)
    f=ImageFont.truetype(FONT,30); fb=ImageFont.truetype(FONT,56)
    d.text((120,110),"FACTURA DE VENTA No. 004512",font=fb,fill=(20,20,20))
    d.rectangle([1250,90,1480,300],fill=(200,30,40))           # logo rojo
    d.text((1275,170),"ACME",font=fb,fill=(255,255,255))
    y=360
    words="Lorem ipsum dolor sit amet consectetur adipiscing elit sed do eiusmod tempor incididunt ut labore".split()
    for i in range(30):
        line=" ".join(rng.choice(words,size=9)); d.text((120,y),line,font=f,fill=(25,25,30)); y+=42
        if i==12:
            d.rectangle([120,y+10,780,y+380],fill=(40,60,90)); # bloque oscuro (foto)
            for k in range(25): d.ellipse([140+k*24,y+60+(k%5)*50,190+k*24,y+110+(k%5)*50],fill=(90+k*5,130,60))
            d.text((820,y+40),"Tabla de valores",font=f,fill=(10,60,160))
            for r in range(6):
                d.rectangle([820,y+90+r*44,1480,y+132+r*44],outline=(60,60,60),width=2)
                d.text((840,y+96+r*44),f"Item {r+1}    $ {rng.integers(1000,99999):,}",font=f,fill=(30,30,30))
            y+=400
    d.text((120,y+30),"Firma: ______________________",font=f,fill=(20,20,120))
    return np.array(im)[:,:,::-1].astype(np.float32)  # BGR

def shadow_field(w,h,kind):
    yy,xx=np.mgrid[0:h,0:w].astype(np.float32)
    illum=np.ones((h,w,3),np.float32)
    # luz no pareja (viñeta suave) en todos
    illum*= (0.92 - 0.18*((xx/w-0.3)**2+(yy/h-0.2)**2))[...,None]
    if kind in ("dura","mixta"):
        # sombra dura del teléfono/mano: polígono, 45 % de luz, tinte azul, borde casi nítido
        m=np.zeros((h,w),np.uint8)
        cv2.fillPoly(m,[np.array([[0,int(h*0.45)],[int(w*0.62),int(h*0.38)],[int(w*0.75),h],[0,h]],np.int32)],255)
        m=cv2.GaussianBlur(m.astype(np.float32)/255,(0,0),4)
        tint=np.array([0.52,0.46,0.42],np.float32)  # B,G,R: sombra azulada
        illum=illum*(1-m[...,None])+illum*tint*m[...,None]
    if kind in ("suave","mixta"):
        g=np.clip((xx/w-0.55)/0.45,0,1)*np.clip((yy/h-0.0)/0.6,0,1)
        illum*= (1-0.45*g)[...,None]
    return illum

def make(kind,seed=0):
    doc=document(seed=seed); h,w=doc.shape[:2]
    il=shadow_field(w,h,kind)
    rng=np.random.default_rng(seed+7)
    shot=doc*il + rng.normal(0,2.5,doc.shape)  # ruido del sensor
    return doc.clip(0,255).astype(np.uint8), shot.clip(0,255).astype(np.uint8)
