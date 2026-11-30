import numpy as np, cv2

# --- Misma lógica que irá en Kotlin ---
def upright_rect_to_raw(u0,v0,u1,v1, rw,rh, rot):
    """Rectángulo en coords de la imagen derecha (px) -> rectángulo en el archivo crudo (px).
    rot = grados horarios que hay que girar el crudo para dejarlo derecho (EXIF 0/90/180/270)."""
    if rot == 0:   return (u0, v0, u1, v1)
    if rot == 90:  return (v0, rh-u1, v1, rh-u0)
    if rot == 180: return (rw-u1, rh-v1, rw-u0, rh-v0)
    if rot == 270: return (rw-v1, u0, rw-v0, u1)
    raise ValueError

def plan(quad_norm, rw, rh, rot, max_dim, margin=0.02):
    """quad_norm: 4x2 normalizado en la imagen derecha. Devuelve recorte crudo, sample y quad remapeado."""
    uw, uh = (rh, rw) if rot in (90,270) else (rw, rh)
    xs = quad_norm[:,0].clip(0,1)*uw; ys = quad_norm[:,1].clip(0,1)*uh
    mx = margin*uw; my = margin*uh
    u0 = int(max(0, np.floor(xs.min()-mx))); u1 = int(min(uw, np.ceil(xs.max()+mx)))
    v0 = int(max(0, np.floor(ys.min()-my))); v1 = int(min(uh, np.ceil(ys.max()+my)))
    budget = float(max_dim)**2
    s = 1
    while (u1-u0)*(v1-v0)/(s*s) > budget: s *= 2
    raw_rect = upright_rect_to_raw(u0,v0,u1,v1, rw,rh, rot)
    # quad remapeado al recorte derecho
    q2 = np.stack([(xs-u0)/(u1-u0), (ys-v0)/(v1-v0)],1)
    return raw_rect, s, q2, (u0,v0,u1,v1), (uw,uh)

def orient(img, rot):  # gira en sentido horario
    return {0:img, 90:cv2.rotate(img,cv2.ROTATE_90_CLOCKWISE), 180:cv2.rotate(img,cv2.ROTATE_180), 270:cv2.rotate(img,cv2.ROTATE_90_COUNTERCLOCKWISE)}[rot]

def warp(img, qn, out=(800,1000)):
    h,w=img.shape[:2]; p=(qn*[w,h]).astype(np.float32)
    M=cv2.getPerspectiveTransform(p,np.float32([[0,0],[out[0],0],[out[0],out[1]],[0,out[1]]]))
    return cv2.warpPerspective(img,M,out,flags=cv2.INTER_LINEAR)
