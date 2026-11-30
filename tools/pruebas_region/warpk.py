import numpy as np, cv2, math
def est_aspect(tl,tr,br,bl,W,H):
    u0=W*.5; v0=H*.5; f=max(W,H)*1.15
    m1=np.subtract(tl,(u0,v0)); m2=np.subtract(tr,(u0,v0)); m3=np.subtract(bl,(u0,v0)); m4=np.subtract(br,(u0,v0))
    detA=(m2[0]-m4[0])*(m3[1]-m4[1])-(m2[1]-m4[1])*(m3[0]-m4[0])
    if abs(detA)<1e-3: return None
    n2=(m1[0]-m2[0]+m4[0]-m3[0])*(m3[1]-m4[1])-(m1[1]-m2[1]+m4[1]-m3[1])*(m3[0]-m4[0])
    n3=(m2[0]-m4[0])*(m1[1]-m2[1]+m4[1]-m3[1])-(m2[1]-m4[1])*(m1[0]-m2[0]+m4[0]-m3[0])
    l2=n2/detA+1; l3=n3/detA+1
    if l2<=.15 or l3<=.15: return None
    k2=l2-1; k3=l3-1
    if abs(k2)<.03 and abs(k3)<.03: return None
    v1=np.array([l2*m2[0]-m1[0],l2*m2[1]-m1[1],k2*f]); v2=np.array([l3*m3[0]-m1[0],l3*m3[1]-m1[1],k3*f])
    r=np.linalg.norm(v1)/np.linalg.norm(v2); return r if r>0.1 else None
def warp_doc(src,q,frame=None):
    """frame=(offx,offy,W,H) en px de src: geometría de la foto completa para estimar la proporción."""
    h,w=src.shape[:2]; P=[np.array([x*w,y*h]) for x,y in q]; tl,tr,br,bl=P
    maxW=max(np.linalg.norm(tr-tl),np.linalg.norm(br-bl),32); maxH=max(np.linalg.norm(bl-tl),np.linalg.norm(br-tr),32)
    meas=maxW/maxH
    if frame: ox,oy,FW,FH=frame; o=np.array([ox,oy]); a3=est_aspect(tl+o,tr+o,br+o,bl+o,FW,FH)
    else: a3=est_aspect(tl,tr,br,bl,w,h)
    asp=(a3 if a3 is not None and meas*.82<=a3<=meas*1.18 else meas); asp=min(max(asp,.2),5)
    if asp>=1: dW=int(round(min(max(maxW,280),3200))); dH=int(round(min(max(dW/asp,200),4200)))
    else: dH=int(round(min(max(maxH,280),4200))); dW=int(round(min(max(dH*asp,200),3200)))
    M=cv2.getPerspectiveTransform(np.float32(P),np.float32([[0,0],[dW-1,0],[dW-1,dH-1],[0,dH-1]]))
    return cv2.warpPerspective(src,M,(dW,dH),flags=cv2.INTER_CUBIC), asp
