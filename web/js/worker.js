/* PapiroScan Web — trabajo pesado fuera de la pantalla (detección, enderezado y filtros). */
importScripts('imgproc.js');

function asImage(m) { return { w: m.w, h: m.h, data: new Uint8ClampedArray(m.buffer) }; }

self.onmessage = function (e) {
  const m = e.data;
  try {
    if (m.type === 'detect') {
      const det = ImgProc.detectQuad(asImage(m));
      self.postMessage({ id: m.id, ok: true, det: det });
    } else if (m.type === 'detectRefine') {
      const img = asImage(m);
      const det = ImgProc.detectQuad(img);
      const quad = det ? ImgProc.refineQuad(img, det.quad) : null;
      self.postMessage({ id: m.id, ok: true, det: det ? { quad: quad, confidence: det.confidence } : null });
    } else if (m.type === 'render') {
      const img = asImage(m);
      const q = m.quad.map(function (p) { return { x: p.x * img.w, y: p.y * img.h }; });
      const size = ImgProc.outputSize(q, m.maxSide || 3000);
      let out = ImgProc.warp(img, q, size.w, size.h);
      out = ImgProc.applyFilter(out, m.filter || 'original');
      out = ImgProc.rotate90(out, m.rot || 0);
      self.postMessage({ id: m.id, ok: true, w: out.w, h: out.h, buffer: out.data.buffer }, [out.data.buffer]);
    }
  } catch (err) {
    self.postMessage({ id: m.id, ok: false, error: String(err && err.message || err) });
  }
};
