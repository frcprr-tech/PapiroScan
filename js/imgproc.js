/*
 * PapiroScan Web — procesamiento de imagen en JavaScript puro (sin librerías externas).
 * Se usa dentro de un Web Worker (y en Node para las pruebas de tools/pruebas_web).
 *
 * Imagen RGBA: { w, h, data: Uint8ClampedArray(w*h*4) }.  Planos: Float32Array(w*h).
 */
(function (root) {
  'use strict';

  // ---------- utilidades básicas ----------
  function makeImage(w, h) { return { w: w, h: h, data: new Uint8ClampedArray(w * h * 4) }; }

  function grayPlane(img) {
    const n = img.w * img.h, d = img.data, g = new Float32Array(n);
    for (let i = 0, j = 0; i < n; i++, j += 4) g[i] = 0.299 * d[j] + 0.587 * d[j + 1] + 0.114 * d[j + 2];
    return g;
  }

  function splitRGB(img) {
    const n = img.w * img.h, d = img.data;
    const r = new Float32Array(n), g = new Float32Array(n), b = new Float32Array(n);
    for (let i = 0, j = 0; i < n; i++, j += 4) { r[i] = d[j]; g[i] = d[j + 1]; b[i] = d[j + 2]; }
    return [r, g, b];
  }

  /** Reduce (promedio por área) o amplía (bilineal) una imagen RGBA. */
  function resizeRGBA(img, nw, nh) {
    nw = Math.max(1, Math.round(nw)); nh = Math.max(1, Math.round(nh));
    const out = makeImage(nw, nh), s = img.data, o = out.data, w = img.w, h = img.h;
    const sx = w / nw, sy = h / nh;
    if (sx >= 1 && sy >= 1) {
      for (let y = 0; y < nh; y++) {
        const y0 = Math.floor(y * sy), y1 = Math.max(y0 + 1, Math.min(h, Math.floor((y + 1) * sy)));
        for (let x = 0; x < nw; x++) {
          const x0 = Math.floor(x * sx), x1 = Math.max(x0 + 1, Math.min(w, Math.floor((x + 1) * sx)));
          let r = 0, g = 0, b = 0, a = 0, c = 0;
          for (let yy = y0; yy < y1; yy++) {
            let p = (yy * w + x0) * 4;
            for (let xx = x0; xx < x1; xx++, p += 4) { r += s[p]; g += s[p + 1]; b += s[p + 2]; a += s[p + 3]; c++; }
          }
          const q = (y * nw + x) * 4;
          o[q] = r / c; o[q + 1] = g / c; o[q + 2] = b / c; o[q + 3] = a / c;
        }
      }
    } else {
      for (let y = 0; y < nh; y++) {
        const fy = Math.min(h - 1, Math.max(0, (y + 0.5) * sy - 0.5)), y0 = Math.floor(fy), y1 = Math.min(h - 1, y0 + 1), wy = fy - y0;
        for (let x = 0; x < nw; x++) {
          const fx = Math.min(w - 1, Math.max(0, (x + 0.5) * sx - 0.5)), x0 = Math.floor(fx), x1 = Math.min(w - 1, x0 + 1), wx = fx - x0;
          const p00 = (y0 * w + x0) * 4, p01 = (y0 * w + x1) * 4, p10 = (y1 * w + x0) * 4, p11 = (y1 * w + x1) * 4, q = (y * nw + x) * 4;
          for (let c = 0; c < 4; c++) {
            o[q + c] = (s[p00 + c] * (1 - wx) + s[p01 + c] * wx) * (1 - wy) + (s[p10 + c] * (1 - wx) + s[p11 + c] * wx) * wy;
          }
        }
      }
    }
    return out;
  }

  /** Reduce una imagen para que su lado mayor no pase de maxSide. */
  function fitRGBA(img, maxSide) {
    const s = Math.min(1, maxSide / Math.max(img.w, img.h));
    return s >= 1 ? img : resizeRGBA(img, img.w * s, img.h * s);
  }

  /** Desenfoque de caja (media) con imagen integral; bordes recortados. */
  function boxBlur(p, w, h, r) {
    if (r < 1) return Float32Array.from(p);
    const W = w + 1, I = new Float64Array(W * (h + 1));
    for (let y = 0; y < h; y++) {
      let row = 0;
      for (let x = 0; x < w; x++) { row += p[y * w + x]; I[(y + 1) * W + x + 1] = I[y * W + x + 1] + row; }
    }
    const out = new Float32Array(w * h);
    for (let y = 0; y < h; y++) {
      const ya = Math.max(0, y - r), yb = Math.min(h, y + r + 1);
      for (let x = 0; x < w; x++) {
        const xa = Math.max(0, x - r), xb = Math.min(w, x + r + 1);
        const s = I[yb * W + xb] - I[ya * W + xb] - I[yb * W + xa] + I[ya * W + xa];
        out[y * w + x] = s / ((yb - ya) * (xb - xa));
      }
    }
    return out;
  }

  /** Aproximación gaussiana con tres desenfoques de caja. */
  function gaussBlur(p, w, h, sigma) {
    const r = Math.max(1, Math.round((Math.sqrt(4 * sigma * sigma + 1) - 1) / 2));
    return boxBlur(boxBlur(boxBlur(p, w, h, r), w, h, r), w, h, r);
  }

  /** Filtro de máximo (o mínimo) cuadrado separable, ventana 2r+1. */
  function maxMinFilter(p, w, h, r, isMax) {
    if (r < 1) return Float32Array.from(p);
    const tmp = new Float32Array(w * h), out = new Float32Array(w * h);
    const better = isMax ? function (a, b) { return a > b ? a : b; } : function (a, b) { return a < b ? a : b; };
    for (let y = 0; y < h; y++) {
      const o = y * w;
      for (let x = 0; x < w; x++) {
        let v = p[o + x];
        const a = Math.max(0, x - r), b = Math.min(w - 1, x + r);
        for (let k = a; k <= b; k++) v = better(v, p[o + k]);
        tmp[o + x] = v;
      }
    }
    for (let x = 0; x < w; x++) {
      for (let y = 0; y < h; y++) {
        let v = tmp[y * w + x];
        const a = Math.max(0, y - r), b = Math.min(h - 1, y + r);
        for (let k = a; k <= b; k++) v = better(v, tmp[k * w + x]);
        out[y * w + x] = v;
      }
    }
    return out;
  }

  function percentile(p, q) {
    const hist = new Uint32Array(256);
    for (let i = 0; i < p.length; i++) { const v = p[i] < 0 ? 0 : p[i] > 255 ? 255 : p[i] | 0; hist[v]++; }
    const target = Math.floor(p.length * q); let acc = 0;
    for (let i = 0; i < 256; i++) { acc += hist[i]; if (acc >= target) return i; }
    return 255;
  }

  function otsu(p) {
    const hist = new Float64Array(256);
    for (let i = 0; i < p.length; i++) { const v = p[i] < 0 ? 0 : p[i] > 255 ? 255 : p[i] | 0; hist[v]++; }
    let sum = 0; for (let i = 0; i < 256; i++) sum += i * hist[i];
    let sumB = 0, wB = 0, best = 0, t = 128; const total = p.length;
    for (let i = 0; i < 256; i++) {
      wB += hist[i]; if (wB === 0) continue;
      const wF = total - wB; if (wF === 0) break;
      sumB += i * hist[i];
      const mB = sumB / wB, mF = (sum - sumB) / wF, between = wB * wF * (mB - mF) * (mB - mF);
      if (between > best) { best = between; t = i; }
    }
    return t;
  }

  // ---------- geometría ----------
  function cross(o, a, b) { return (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x); }

  function convexHull(pts) {
    if (pts.length < 3) return pts.slice();
    const p = pts.slice().sort(function (a, b) { return a.x - b.x || a.y - b.y; });
    const lower = [], upper = [];
    for (const q of p) { while (lower.length >= 2 && cross(lower[lower.length - 2], lower[lower.length - 1], q) <= 0) lower.pop(); lower.push(q); }
    for (let i = p.length - 1; i >= 0; i--) { const q = p[i]; while (upper.length >= 2 && cross(upper[upper.length - 2], upper[upper.length - 1], q) <= 0) upper.pop(); upper.push(q); }
    upper.pop(); lower.pop();
    return lower.concat(upper);
  }

  function polyArea(pts) {
    let a = 0;
    for (let i = 0; i < pts.length; i++) { const p = pts[i], q = pts[(i + 1) % pts.length]; a += p.x * q.y - q.x * p.y; }
    return Math.abs(a) / 2;
  }

  /** Quita vértices casi alineados del casco (deja las esquinas reales). */
  function simplifyHull(h, minTurnDeg) {
    let pts = h.slice(), changed = true;
    const lim = Math.sin(minTurnDeg * Math.PI / 180);
    while (changed && pts.length > 4) {
      changed = false;
      let worst = -1, worstVal = Infinity;
      for (let i = 0; i < pts.length; i++) {
        const a = pts[(i - 1 + pts.length) % pts.length], b = pts[i], c = pts[(i + 1) % pts.length];
        const ab = Math.hypot(b.x - a.x, b.y - a.y), bc = Math.hypot(c.x - b.x, c.y - b.y);
        if (ab < 1e-6 || bc < 1e-6) { worst = i; worstVal = -1; break; }
        const s = Math.abs(cross(a, b, c)) / (ab * bc);
        if (s < worstVal) { worstVal = s; worst = i; }
      }
      if (worst >= 0 && worstVal < lim) { pts.splice(worst, 1); changed = true; }
    }
    return pts;
  }

  /** Cuadrilátero de área máxima con vértices del casco convexo. */
  function maxAreaQuad(h) {
    const n = h.length;
    if (n < 4) return null;
    if (n === 4) return h.slice();
    let best = -1, bq = null;
    for (let i = 0; i < n; i++) for (let j = i + 1; j < n; j++) for (let k = j + 1; k < n; k++) for (let l = k + 1; l < n; l++) {
      const q = [h[i], h[j], h[k], h[l]], a = polyArea(q);
      if (a > best) { best = a; bq = q; }
    }
    return bq;
  }

  /** Ordena 4 puntos como arriba-izq, arriba-der, abajo-der, abajo-izq. */
  function orderQuad(q) {
    const c = { x: (q[0].x + q[1].x + q[2].x + q[3].x) / 4, y: (q[0].y + q[1].y + q[2].y + q[3].y) / 4 };
    const s = q.slice().sort(function (a, b) { return Math.atan2(a.y - c.y, a.x - c.x) - Math.atan2(b.y - c.y, b.x - c.x); });
    // s va en sentido horario empezando cerca de -180° (izquierda). Elegimos como TL el de menor x+y.
    let tl = 0; for (let i = 1; i < 4; i++) if (s[i].x + s[i].y < s[tl].x + s[tl].y) tl = i;
    return [s[tl], s[(tl + 1) % 4], s[(tl + 2) % 4], s[(tl + 3) % 4]];
  }

  function quadAngles(q) {
    const out = [];
    for (let i = 0; i < 4; i++) {
      const a = q[(i + 3) % 4], b = q[i], c = q[(i + 1) % 4];
      const v1x = a.x - b.x, v1y = a.y - b.y, v2x = c.x - b.x, v2y = c.y - b.y;
      const cos = (v1x * v2x + v1y * v2y) / (Math.hypot(v1x, v1y) * Math.hypot(v2x, v2y) + 1e-9);
      out.push(Math.acos(Math.max(-1, Math.min(1, cos))) * 180 / Math.PI);
    }
    return out;
  }

  // ---------- detección del documento ----------
  /** Componentes conexos de una máscara; devuelve el mayor con sus puntos de borde por fila/columna. */
  function largestComponent(mask, w, h) {
    const n = w * h, label = new Int32Array(n), stack = new Int32Array(n);
    let cur = 0, bestLabel = 0, bestArea = 0;
    for (let start = 0; start < n; start++) {
      if (!mask[start] || label[start]) continue;
      cur++; let sp = 0, area = 0; stack[sp++] = start; label[start] = cur;
      while (sp > 0) {
        const p = stack[--sp], x = p % w; area++;
        if (x > 0 && mask[p - 1] && !label[p - 1]) { label[p - 1] = cur; stack[sp++] = p - 1; }
        if (x < w - 1 && mask[p + 1] && !label[p + 1]) { label[p + 1] = cur; stack[sp++] = p + 1; }
        if (p >= w && mask[p - w] && !label[p - w]) { label[p - w] = cur; stack[sp++] = p - w; }
        if (p < n - w && mask[p + w] && !label[p + w]) { label[p + w] = cur; stack[sp++] = p + w; }
      }
      if (area > bestArea) { bestArea = area; bestLabel = cur; }
    }
    if (!bestLabel) return null;
    const pts = []; let touches = 0;
    for (let y = 0; y < h; y++) {
      let mn = -1, mx = -1;
      for (let x = 0; x < w; x++) if (label[y * w + x] === bestLabel) { if (mn < 0) mn = x; mx = x; if (x === 0 || y === 0 || x === w - 1 || y === h - 1) touches++; }
      if (mn >= 0) { pts.push({ x: mn, y: y }, { x: mx + 1, y: y }, { x: mn, y: y + 1 }, { x: mx + 1, y: y + 1 }); }
    }
    return { area: bestArea, points: pts, touches: touches };
  }

  function candidateFromMask(mask, w, h) {
    // apertura pequeña: corta puentes finos entre el papel y otras cosas claras
    let f = new Float32Array(w * h); for (let i = 0; i < f.length; i++) f[i] = mask[i] ? 1 : 0;
    f = maxMinFilter(maxMinFilter(f, w, h, 1, false), w, h, 1, true);
    const m = new Uint8Array(w * h); for (let i = 0; i < m.length; i++) m[i] = f[i] > 0.5 ? 1 : 0;
    const comp = largestComponent(m, w, h);
    if (!comp || comp.area < w * h * 0.08) return null;
    const hull = simplifyHull(convexHull(comp.points), 4);
    const raw = maxAreaQuad(hull.length > 40 ? simplifyHull(hull, 10) : hull);
    if (!raw) return null;
    const quad = orderQuad(raw), qa = polyArea(quad);
    if (qa < w * h * 0.1) return null;
    const fill = comp.area / qa, areaFrac = qa / (w * h);
    const ang = quadAngles(quad), angOk = ang.every(function (a) { return a > 50 && a < 130; });
    if (!angOk || fill < 0.82 || areaFrac > 0.995) return null;
    const touchPenalty = comp.touches > (w + h) * 0.6 ? 0.6 : 1;
    return { quad: quad, fill: fill, areaFrac: areaFrac, score: fill * fill * Math.sqrt(areaFrac) * touchPenalty };
  }

  // Bordes (Sobel) con supresión de no máximos: devuelve magnitud y dirección.
  function edges(g, w, h) {
    const n = w * h, mag = new Float32Array(n), gx = new Float32Array(n), gy = new Float32Array(n);
    for (let y = 1; y < h - 1; y++) for (let x = 1; x < w - 1; x++) {
      const i = y * w + x;
      const a = g[i - w - 1], b = g[i - w], c = g[i - w + 1], d = g[i - 1], f = g[i + 1], k = g[i + w - 1], l = g[i + w], m = g[i + w + 1];
      const sx = (c + 2 * f + m) - (a + 2 * d + k), sy = (k + 2 * l + m) - (a + 2 * b + c);
      gx[i] = sx; gy[i] = sy; mag[i] = Math.hypot(sx, sy);
    }
    const thin = new Float32Array(n);
    for (let y = 1; y < h - 1; y++) for (let x = 1; x < w - 1; x++) {
      const i = y * w + x, v = mag[i]; if (v < 1) continue;
      const ax = Math.abs(gx[i]), ay = Math.abs(gy[i]);
      let n1, n2;
      if (ax > 2.414 * ay) { n1 = mag[i - 1]; n2 = mag[i + 1]; }
      else if (ay > 2.414 * ax) { n1 = mag[i - w]; n2 = mag[i + w]; }
      else if (gx[i] * gy[i] > 0) { n1 = mag[i - w - 1]; n2 = mag[i + w + 1]; }
      else { n1 = mag[i - w + 1]; n2 = mag[i + w - 1]; }
      if (v >= n1 && v >= n2) thin[i] = v;
    }
    return { mag: mag, thin: thin, gx: gx, gy: gy };
  }

  // Transformada de Hough ponderada: líneas largas (bordes de la hoja).
  function houghLines(E, w, h, maxLines) {
    const thin = E.thin, n = w * h;
    // umbral bajo y fijo: el borde hoja/mesa puede ser mucho más suave que el de las letras
    const thr = 28;
    const T = 180, diag = Math.ceil(Math.hypot(w, h)), R = 2 * diag + 1;
    const cosT = new Float32Array(T), sinT = new Float32Array(T);
    for (let t = 0; t < T; t++) { cosT[t] = Math.cos(t * Math.PI / T); sinT[t] = Math.sin(t * Math.PI / T); }
    const acc = new Float32Array(T * R);
    for (let i = 0; i < n; i++) {
      const v = thin[i]; if (v < thr) continue;
      const x = i % w, y = (i / w) | 0;
      // solo ángulos compatibles con la dirección del borde (±12°): menos ruido de las letras
      let ang = Math.atan2(E.gy[i], E.gx[i]); if (ang < 0) ang += Math.PI;
      const tc = Math.round(ang * T / Math.PI) % T;
      for (let dt = -12; dt <= 12; dt++) {
        const t = (tc + dt + T) % T, r = Math.round(x * cosT[t] + y * sinT[t]) + diag;
        acc[t * R + r] += 1;
      }
    }
    const lines = [];
    const used = new Uint8Array(T * R);
    for (let k = 0; k < maxLines; k++) {
      let best = -1, bv = 0;
      for (let i = 0; i < acc.length; i++) if (!used[i] && acc[i] > bv) { bv = acc[i]; best = i; }
      if (best < 0 || bv < Math.min(w, h) * 0.18) break;
      const t = (best / R) | 0, r = best % R - diag;
      lines.push({ t: t, theta: t * Math.PI / T, rho: r, votes: bv });
      for (let dt = -6; dt <= 6; dt++) for (let dr = -8; dr <= 8; dr++) {
        let tt = t + dt, rr = r + dr;
        if (tt < 0) { tt += T; rr = -rr; } else if (tt >= T) { tt -= T; rr = -rr; }
        const ri = rr + diag; if (ri >= 0 && ri < R) used[tt * R + ri] = 1;
      }
    }
    return lines;
  }

  function intersect(l1, l2) {
    const a1 = Math.cos(l1.theta), b1 = Math.sin(l1.theta), a2 = Math.cos(l2.theta), b2 = Math.sin(l2.theta);
    const det = a1 * b2 - a2 * b1; if (Math.abs(det) < 1e-6) return null;
    return { x: (l1.rho * b2 - l2.rho * b1) / det, y: (a1 * l2.rho - a2 * l1.rho) / det };
  }

  /** Qué parte de cada lado del cuadrilátero tiene un borde real con la orientación correcta. */
  function edgeSupport(E, w, h, q) {
    let minFrac = 1, total = 0;
    for (let s = 0; s < 4; s++) {
      const a = q[s], b = q[(s + 1) % 4], len = Math.hypot(b.x - a.x, b.y - a.y);
      const nx = -(b.y - a.y) / len, ny = (b.x - a.x) / len;
      const steps = Math.max(8, Math.round(len / 2)); let hit = 0, cnt = 0;
      for (let k = 1; k < steps; k++) {
        const px = a.x + (b.x - a.x) * k / steps, py = a.y + (b.y - a.y) * k / steps;
        if (px < 1 || py < 1 || px >= w - 1 || py >= h - 1) continue;
        cnt++;
        let ok = false;
        for (let o = -2; o <= 2 && !ok; o++) {
          const xi = Math.round(px + nx * o), yi = Math.round(py + ny * o);
          if (xi < 1 || yi < 1 || xi >= w - 1 || yi >= h - 1) continue;
          const i = yi * w + xi, m = E.mag[i];
          if (m > 40 && Math.abs(E.gx[i] * nx + E.gy[i] * ny) > 0.85 * m) ok = true;
        }
        if (ok) hit++;
      }
      // un lado fuera de la imagen (hoja cortada) cuenta como medio apoyo
      const frac = cnt < steps * 0.3 ? 0.5 : hit / Math.max(1, cnt);
      minFrac = Math.min(minFrac, frac); total += frac;
    }
    return { min: minFrac, mean: total / 4 };
  }

  function scoreQuad(E, w, h, q) {
    const area = polyArea(q), frac = area / (w * h);
    if (frac < 0.08 || frac > 0.995) return -1;
    const ang = quadAngles(q); if (!ang.every(function (a) { return a > 45 && a < 135; })) return -1;
    for (const p of q) if (p.x < -w * 0.05 || p.y < -h * 0.05 || p.x > w * 1.05 || p.y > h * 1.05) return -1;
    const sup = edgeSupport(E, w, h, q);
    if (sup.min < 0.35) return -1;
    return (sup.min * 0.5 + sup.mean * 0.5) * Math.pow(frac, 0.6);
  }

  /** Ajuste fino: busca el borde real cerca de cada lado (imagen más grande) y vuelve a cortar las líneas. */
  function refineQuad(img, qn) {
    const work = fitRGBA(img, 1600), w = work.w, h = work.h;
    const g = gaussBlur(grayPlane(work), w, h, 1.0);
    const q = qn.map(function (p) { return { x: p.x * w, y: p.y * h }; });
    const lines = [];
    const reach = Math.max(4, Math.round(Math.max(w, h) * 0.012));
    for (let s = 0; s < 4; s++) {
      const a = q[s], b = q[(s + 1) % 4], len = Math.hypot(b.x - a.x, b.y - a.y);
      const tx = (b.x - a.x) / len, ty = (b.y - a.y) / len, nx = -ty, ny = tx;
      const pts = [];
      const steps = Math.round(len / 4);
      for (let k = 2; k < steps - 2; k++) {
        const px = a.x + tx * len * k / steps, py = a.y + ty * len * k / steps;
        let best = 0, bo = 0;
        for (let o = -reach; o <= reach; o++) {
          const x1 = Math.round(px + nx * (o - 1)), y1 = Math.round(py + ny * (o - 1)), x2 = Math.round(px + nx * (o + 1)), y2 = Math.round(py + ny * (o + 1));
          if (x1 < 0 || y1 < 0 || x2 < 0 || y2 < 0 || x1 >= w || x2 >= w || y1 >= h || y2 >= h) continue;
          const d = Math.abs(g[y2 * w + x2] - g[y1 * w + x1]);
          if (d > best) { best = d; bo = o; }
        }
        if (best > 10) pts.push({ x: px + nx * bo, y: py + ny * bo });
      }
      if (pts.length < 6) return qn;                    // poco borde: se deja como estaba
      // recta por mínimos cuadrados (forma normal), con una pasada para descartar puntos lejanos
      let fit = fitLine(pts);
      const near = pts.filter(function (p) { return Math.abs(p.x * fit.nx + p.y * fit.ny - fit.c) < 2.5; });
      if (near.length >= 6) fit = fitLine(near);
      lines.push(fit);
    }
    const out = [];
    for (let i = 0; i < 4; i++) {
      const l1 = lines[(i + 3) % 4], l2 = lines[i];
      const det = l1.nx * l2.ny - l2.nx * l1.ny; if (Math.abs(det) < 1e-6) return qn;
      const x = (l1.c * l2.ny - l2.c * l1.ny) / det, y = (l1.nx * l2.c - l2.nx * l1.c) / det;
      if (Math.hypot(x - q[i].x, y - q[i].y) > reach * 3) return qn;   // ajuste raro: no se aplica
      out.push({ x: Math.min(1, Math.max(0, x / w)), y: Math.min(1, Math.max(0, y / h)) });
    }
    return out;
  }

  function fitLine(pts) {
    let mx = 0, my = 0; for (const p of pts) { mx += p.x; my += p.y; } mx /= pts.length; my /= pts.length;
    let sxx = 0, syy = 0, sxy = 0; for (const p of pts) { const dx = p.x - mx, dy = p.y - my; sxx += dx * dx; syy += dy * dy; sxy += dx * dy; }
    const ang = 0.5 * Math.atan2(2 * sxy, sxx - syy);          // dirección de la recta
    const nx = -Math.sin(ang), ny = Math.cos(ang);
    return { nx: nx, ny: ny, c: mx * nx + my * ny };
  }

  /**
   * Busca la hoja en una imagen (conviene pasarla reducida, ~400-1000 px). Combina líneas rectas
   * (Hough sobre los bordes) y zonas claras; elige el cuadrilátero con más borde real en sus 4 lados.
   * Devuelve las esquinas normalizadas (0..1) en orden TL, TR, BR, BL y una confianza 0..1, o null.
   */
  function detectQuad(img) {
    let work = img;
    if (Math.max(img.w, img.h) > 520) work = fitRGBA(img, 520);
    const w = work.w, h = work.h, n = w * h;
    const g = gaussBlur(grayPlane(work), w, h, 1.4);
    const E = edges(g, w, h);
    const cands = [];
    // A) líneas largas: 2 casi horizontales + 2 casi verticales
    const lines = houghLines(E, w, h, 20);
    const hz = lines.filter(function (l) { const d = Math.abs(l.theta - Math.PI / 2); return d < Math.PI * 0.28; });
    const vt = lines.filter(function (l) { const d = Math.min(l.theta, Math.PI - l.theta); return d < Math.PI * 0.28; });
    for (let i = 0; i < hz.length; i++) for (let j = i + 1; j < hz.length; j++) for (let k = 0; k < vt.length; k++) for (let l = k + 1; l < vt.length; l++) {
      const pts = [intersect(hz[i], vt[k]), intersect(hz[i], vt[l]), intersect(hz[j], vt[l]), intersect(hz[j], vt[k])];
      if (pts.some(function (p) { return !p; })) continue;
      const q = orderQuad(pts), sc = scoreQuad(E, w, h, q);
      if (sc > 0) cands.push({ quad: q, score: sc });
    }
    // B) zona clara más grande (por si los bordes son suaves)
    const t = otsu(g); const mA = new Uint8Array(n);
    for (let i = 0; i < n; i++) mA[i] = g[i] > t ? 1 : 0;
    const cm = candidateFromMask(mA, w, h);
    if (cm) { const sc = scoreQuad(E, w, h, cm.quad); if (sc > 0) cands.push({ quad: cm.quad, score: sc * 0.95 }); }
    if (img.__debug) return { lines: lines, cands: cands };
    let best = null;
    for (const c of cands) if (!best || c.score > best.score) best = c;
    if (!best) return null;
    const sup = edgeSupport(E, w, h, best.quad);
    return {
      quad: best.quad.map(function (p) { return { x: Math.min(1, Math.max(0, p.x / w)), y: Math.min(1, Math.max(0, p.y / h)) }; }),
      confidence: Math.max(0, Math.min(1, (sup.mean - 0.35) / 0.5))
    };
  }

  // ---------- perspectiva ----------
  /** Homografía que lleva src[i] a dst[i] (4 puntos). */
  function homography(src, dst) {
    const A = [], b = [];
    for (let i = 0; i < 4; i++) {
      const x = src[i].x, y = src[i].y, u = dst[i].x, v = dst[i].y;
      A.push([x, y, 1, 0, 0, 0, -u * x, -u * y]); b.push(u);
      A.push([0, 0, 0, x, y, 1, -v * x, -v * y]); b.push(v);
    }
    for (let c = 0; c < 8; c++) {
      let piv = c; for (let r = c + 1; r < 8; r++) if (Math.abs(A[r][c]) > Math.abs(A[piv][c])) piv = r;
      let tmp = A[c]; A[c] = A[piv]; A[piv] = tmp; tmp = b[c]; b[c] = b[piv]; b[piv] = tmp;
      for (let r = 0; r < 8; r++) if (r !== c) {
        const f = A[r][c] / A[c][c];
        for (let k = c; k < 8; k++) A[r][k] -= f * A[c][k];
        b[r] -= f * b[c];
      }
    }
    const hv = b.map(function (v, i) { return v / A[i][i]; });
    return [hv[0], hv[1], hv[2], hv[3], hv[4], hv[5], hv[6], hv[7], 1];
  }

  /** Tamaño de salida natural del recorte (en píxeles de la foto), limitado a maxSide. */
  function outputSize(q, maxSide) {
    const d = function (a, b) { return Math.hypot(a.x - b.x, a.y - b.y); };
    let ow = (d(q[0], q[1]) + d(q[3], q[2])) / 2, oh = (d(q[0], q[3]) + d(q[1], q[2])) / 2;
    const s = Math.min(1, maxSide / Math.max(ow, oh));
    return { w: Math.max(8, Math.round(ow * s)), h: Math.max(8, Math.round(oh * s)) };
  }

  /** Endereza el documento: quad en píxeles de img (TL, TR, BR, BL). Interpolación bilineal. */
  function warp(img, q, ow, oh) {
    const H = homography([{ x: 0, y: 0 }, { x: ow, y: 0 }, { x: ow, y: oh }, { x: 0, y: oh }], q);
    const out = makeImage(ow, oh), o = out.data, s = img.data, w = img.w, h = img.h;
    for (let y = 0; y < oh; y++) {
      const v = y + 0.5;
      for (let x = 0; x < ow; x++) {
        const u = x + 0.5;
        const den = H[6] * u + H[7] * v + H[8];
        let sx = (H[0] * u + H[1] * v + H[2]) / den - 0.5, sy = (H[3] * u + H[4] * v + H[5]) / den - 0.5;
        if (sx < 0) sx = 0; else if (sx > w - 1.001) sx = w - 1.001;
        if (sy < 0) sy = 0; else if (sy > h - 1.001) sy = h - 1.001;
        const x0 = sx | 0, y0 = sy | 0, fx = sx - x0, fy = sy - y0;
        const p = (y0 * w + x0) * 4, p2 = p + w * 4, q2 = (y * ow + x) * 4;
        const w00 = (1 - fx) * (1 - fy), w01 = fx * (1 - fy), w10 = (1 - fx) * fy, w11 = fx * fy;
        o[q2] = s[p] * w00 + s[p + 4] * w01 + s[p2] * w10 + s[p2 + 4] * w11;
        o[q2 + 1] = s[p + 1] * w00 + s[p + 5] * w01 + s[p2 + 1] * w10 + s[p2 + 5] * w11;
        o[q2 + 2] = s[p + 2] * w00 + s[p + 6] * w01 + s[p2 + 2] * w10 + s[p2 + 6] * w11;
        o[q2 + 3] = 255;
      }
    }
    return out;
  }

  function rotate90(img, times) {
    times = ((times % 4) + 4) % 4;
    if (times === 0) return img;
    const w = img.w, h = img.h, s = img.data;
    const out = times === 2 ? makeImage(w, h) : makeImage(h, w), o = out.data, ow = out.w;
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
      let nx, ny;
      if (times === 1) { nx = h - 1 - y; ny = x; } else if (times === 2) { nx = w - 1 - x; ny = h - 1 - y; } else { nx = y; ny = w - 1 - x; }
      const p = (y * w + x) * 4, q = (ny * ow + nx) * 4;
      o[q] = s[p]; o[q + 1] = s[p + 1]; o[q + 2] = s[p + 2]; o[q + 3] = s[p + 3];
    }
    return out;
  }

  // ---------- quitar sombras (mismo método que ShadowRemover.kt de la app Android) ----------
  function guidedFilter(I, p, w, h, r, eps) {
    const mI = boxBlur(I, w, h, r), mp = boxBlur(p, w, h, r);
    const n = w * h, II = new Float32Array(n), Ip = new Float32Array(n);
    for (let i = 0; i < n; i++) { II[i] = I[i] * I[i]; Ip[i] = I[i] * p[i]; }
    const mII = boxBlur(II, w, h, r), mIp = boxBlur(Ip, w, h, r);
    const a = new Float32Array(n), b = new Float32Array(n);
    for (let i = 0; i < n; i++) { const v = mII[i] - mI[i] * mI[i]; a[i] = (mIp[i] - mI[i] * mp[i]) / (v + eps); b[i] = mp[i] - a[i] * mI[i]; }
    const ma = boxBlur(a, w, h, r), mb = boxBlur(b, w, h, r), q = new Float32Array(n);
    for (let i = 0; i < n; i++) q[i] = ma[i] * I[i] + mb[i];
    return q;
  }

  /** Estima la luz del papel (3 planos pequeños) para quitar sombras. */
  function estimateIllumination(img) {
    const small = fitRGBA(img, 640), sw = small.w, sh = small.h, n = sw * sh;
    const ch = splitRGB(small), gray = grayPlane(small);
    const b = Math.max(5, Math.round(Math.max(sw, sh) / 90)) | 1, rb = (b - 1) >> 1;
    const bg = ch.map(function (c) { return maxMinFilter(maxMinFilter(maxMinFilter(c, sw, sh, rb, true), sw, sh, rb, false), sw, sh, 1, true); });
    const lum = new Float32Array(n); for (let i = 0; i < n; i++) lum[i] = (bg[0][i] + bg[1][i] + bg[2][i]) / 3;
    const ref = bg.map(function (c) { return Math.max(40, percentile(c, 0.95)); }), refMean = Math.max(1, (ref[0] + ref[1] + ref[2]) / 3);
    const valid = new Float32Array(n);
    for (let i = 0; i < n; i++) {
      const L = Math.max(1, lum[i]);
      const chroma = Math.abs(bg[0][i] / L - ref[0] / refMean) + Math.abs(bg[1][i] / L - ref[1] / refMean) + Math.abs(bg[2][i] / L - ref[2] / refMean);
      valid[i] = lum[i] > 0.30 * refMean && chroma < 0.30 ? 1 : 0;
    }
    const filled = [new Float32Array(n), new Float32Array(n), new Float32Array(n)], have = new Uint8Array(n);
    const masked = bg.map(function (c) { const m = new Float32Array(n); for (let i = 0; i < n; i++) m[i] = c[i] * valid[i]; return m; });
    [2, 6, 16, 40].forEach(function (sig) {
      const den = gaussBlur(valid, sw, sh, sig), nums = masked.map(function (m) { return gaussBlur(m, sw, sh, sig); });
      for (let i = 0; i < n; i++) if (!have[i] && den[i] > 0.15) { for (let c = 0; c < 3; c++) filled[c][i] = nums[c][i] / den[i]; have[i] = 1; }
    });
    for (let i = 0; i < n; i++) {
      if (valid[i]) { for (let c = 0; c < 3; c++) filled[c][i] = bg[c][i]; }
      else if (!have[i]) { for (let c = 0; c < 3; c++) filled[c][i] = ref[c]; }
    }
    const r = Math.max(4, b), eps = (0.02 * 255) * (0.02 * 255);
    const illum = filled.map(function (f) { return gaussBlur(guidedFilter(gray, f, sw, sh, r, eps), sw, sh, 1.0); });
    return { planes: illum, w: sw, h: sh };
  }

  /** Quitar sombras: papel blanco y parejo; tinta, fotos y colores conservan su tono. */
  function removeShadows(img) {
    const il = estimateIllumination(img), w = img.w, h = img.h, sw = il.w, sh = il.h, P = il.planes;
    const out = makeImage(w, h), s = img.data, o = out.data, T = 248;
    const sx = sw / w, sy = sh / h;
    for (let y = 0; y < h; y++) {
      const fy = Math.min(sh - 1, Math.max(0, (y + 0.5) * sy - 0.5)), y0 = fy | 0, y1 = Math.min(sh - 1, y0 + 1), wy = fy - y0;
      for (let x = 0; x < w; x++) {
        const fx = Math.min(sw - 1, Math.max(0, (x + 0.5) * sx - 0.5)), x0 = fx | 0, x1 = Math.min(sw - 1, x0 + 1), wx = fx - x0;
        const i00 = y0 * sw + x0, i01 = y0 * sw + x1, i10 = y1 * sw + x0, i11 = y1 * sw + x1;
        const w00 = (1 - wx) * (1 - wy), w01 = wx * (1 - wy), w10 = (1 - wx) * wy, w11 = wx * wy;
        const p = (y * w + x) * 4;
        for (let c = 0; c < 3; c++) {
          const Pc = P[c];
          let L = Pc[i00] * w00 + Pc[i01] * w01 + Pc[i10] * w10 + Pc[i11] * w11;
          if (L < 12) L = 12;
          o[p + c] = s[p + c] * T / L;
        }
        o[p + 3] = 255;
      }
    }
    return out;
  }

  // ---------- filtros ----------
  /** Mejorado: sin sombras y tinta un poco más firme (curva suave). */
  function enhance(img) {
    const out = removeShadows(img), d = out.data, lut = new Uint8ClampedArray(256);
    for (let v = 0; v < 256; v++) lut[v] = 255 * Math.pow(v / 255, 1.18);
    for (let i = 0; i < d.length; i += 4) { d[i] = lut[d[i]]; d[i + 1] = lut[d[i + 1]]; d[i + 2] = lut[d[i + 2]]; }
    return out;
  }

  function grayscale(img) {
    const out = removeShadows(img), d = out.data;
    for (let i = 0; i < d.length; i += 4) { const g = 0.299 * d[i] + 0.587 * d[i + 1] + 0.114 * d[i + 2]; d[i] = d[i + 1] = d[i + 2] = g; }
    return out;
  }

  /** Blanco y negro nítido: umbral local sobre la imagen ya sin sombras, con borde suave. */
  function blackWhite(img) {
    const flat = removeShadows(img), w = flat.w, h = flat.h, g = grayPlane(flat);
    const r = Math.max(8, Math.round(Math.max(w, h) / 60)), mean = boxBlur(g, w, h, r);
    const out = makeImage(w, h), o = out.data;
    for (let i = 0, j = 0; i < g.length; i++, j += 4) {
      // el papel ya quedó parejo (~248): umbral casi fijo, con un poco de umbral local para letra tenue
      const t = Math.min(mean[i] * 0.90, 185);
      const v = Math.max(0, Math.min(255, (g[i] - t + 12) * 255 / 24));
      o[j] = o[j + 1] = o[j + 2] = v; o[j + 3] = 255;
    }
    return out;
  }

  function applyFilter(img, filter) {
    switch (filter) {
      case 'mejorado': return enhance(img);
      case 'sinsombras': return removeShadows(img);
      case 'grises': return grayscale(img);
      case 'bn': return blackWhite(img);
      default: return img;
    }
  }

  const api = {
    makeImage: makeImage, resizeRGBA: resizeRGBA, fitRGBA: fitRGBA, grayPlane: grayPlane,
    detectQuad: detectQuad, refineQuad: refineQuad, orderQuad: orderQuad, outputSize: outputSize, warp: warp, rotate90: rotate90,
    removeShadows: removeShadows, applyFilter: applyFilter, homography: homography, polyArea: polyArea,
    _debug: function (img) { img.__debug = true; const r = detectQuad(img); delete img.__debug; return r; }
  };
  if (typeof module !== 'undefined' && module.exports) module.exports = api; else root.ImgProc = api;
})(typeof self !== 'undefined' ? self : this);
