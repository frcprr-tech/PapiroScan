import numpy as np, cv2
from region import orient
def plan_kt(q,rawW,rawH,rot,budget,margin=0.02):
    import math
    swap=rot in (90,270); upW,upH=(rawH,rawW) if swap else (rawW,rawH)
    xs=np.clip(q[:,0],0,1)*upW; ys=np.clip(q[:,1],0,1)*upH
    u0=max(0,math.floor(xs.min()-margin*upW)); u1=min(upW,math.ceil(xs.max()+margin*upW))
    v0=max(0,math.floor(ys.min()-margin*upH)); v1=min(upH,math.ceil(ys.max()+margin*upH))
    r={0:(u0,v0,u1,v1),90:(v0,rawH-u1,v1,rawH-u0),180:(rawW-u1,rawH-v1,rawW-u0,rawH-v0),270:(rawW-v1,u0,rawW-v0,u1)}[rot]
    sc=min(1.0,math.sqrt(budget*budget/((u1-u0)*(v1-v0))))
    return r,(u0,v0,u1,v1),sc,max(1,round((u1-u0)*sc)),max(1,round((v1-v0)*sc))
def affine(rot,w,h):
    return {0:[1,0,0,1,0,0],90:[0,-1,1,0,h,0],180:[-1,0,0,-1,w,h],270:[0,1,-1,0,0,w]}[rot]
def kotlin_region(raw,q,rot,budget):
    rawH,rawW=raw.shape[:2]
    (rx0,ry0,rx1,ry1),up,sc,outW,outH=plan_kt(q,rawW,rawH,rot,budget)
    swap=rot in (90,270); rsW=float(outH if swap else outW); rsH=float(outW if swap else outH)
    scaleY=rsH/(ry1-ry0)
    s=1
    while s*2<=1.0/sc: s*=2
    # lienzo en coords crudas escaladas (luego se endereza con la afín, igual que canvas.concat)
    canvas=np.zeros((int(round(rsH)),int(round(rsW)),3),np.float32)
    strip=512*s; ov=4*s; y=ry0
    while y<ry1:
        yEnd=min(y+strip,ry1); dt=max(ry0,y-ov); db=min(ry1,yEnd+ov)
        reg=raw[dt:db,rx0:rx1]
        piece=reg if s==1 else cv2.resize(reg,((reg.shape[1]+s-1)//s,(reg.shape[0]+s-1)//s),interpolation=cv2.INTER_AREA)  # inSampleSize
        st=min(max(round((y-dt)/s),0),piece.shape[0]-1); sb=min(max(round((yEnd-dt)/s),st+1),piece.shape[0])
        dT=(y-ry0)*scaleY; dB=(yEnd-ry0)*scaleY
        # drawBitmap(src rect -> dst rect) con filtro bilineal (sin restringir al src: puede leer el solape)
        sx=piece.shape[1]/rsW; sy=(sb-st)/(dB-dT)
        r0=int(np.floor(dT)); r1=int(np.ceil(dB))
        rows=np.arange(r0,min(r1,canvas.shape[0]))
        centers=rows+0.5; keep=(centers>=dT)&(centers<dB); rows=rows[keep]
        if len(rows):
            mapy=((rows+0.5-dT)*sy+st-0.5).astype(np.float32)
            mapx=((np.arange(canvas.shape[1])+0.5)*sx-0.5).astype(np.float32)
            MX,MY=np.meshgrid(mapx,mapy)
            canvas[rows]=cv2.remap(piece.astype(np.float32),MX,MY,cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE)
        y=yEnd
    a=affine(rot,rsW,rsH)
    # Android usa coordenadas continuas (centro del píxel = i+0.5); en índices de OpenCV la traslación
    # de un eje invertido es (w-1) en vez de w.
    tx=a[4]-(1 if (a[0]<0 or a[1]<0) else 0); ty=a[5]-(1 if (a[2]<0 or a[3]<0) else 0)
    M=np.float32([[a[0],a[1],tx],[a[2],a[3],ty]])
    out=cv2.warpAffine(canvas,M,(outW,outH),flags=cv2.INTER_NEAREST)
    return np.clip(out,0,255).astype(np.uint8),up,sc
