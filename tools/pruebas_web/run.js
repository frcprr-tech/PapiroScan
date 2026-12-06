// Prueba de imgproc.js con fotos sintéticas: detección, enderezado y filtros.
const fs = require('fs'), path = require('path');
const P = require(process.argv[2]);
const casos = JSON.parse(fs.readFileSync('casos.json'));
function load(name) { const b = fs.readFileSync(name + '.raw'); const w = b.readUInt32LE(0), h = b.readUInt32LE(4); return { w, h, data: new Uint8ClampedArray(b.buffer, b.byteOffset + 8, w * h * 4) }; }
function save(name, img) { const hd = Buffer.alloc(8); hd.writeUInt32LE(img.w, 0); hd.writeUInt32LE(img.h, 4); fs.writeFileSync(name, Buffer.concat([hd, Buffer.from(img.data.buffer, img.data.byteOffset, img.data.length)])); }
const res = [];
for (const c of casos) {
  const img = load(c.name); const r = { name: c.name };
  for (const side of [400, 1000]) {
    const t0 = Date.now(); const small = P.fitRGBA(img, side); const det = P.detectQuad(small); const ms = Date.now() - t0;
    if (!det) { r['det' + side] = null; continue; }
    const qq = side === 1000 ? P.refineQuad(img, det.quad) : det.quad; const q = qq.map(p => ({ x: p.x * img.w, y: p.y * img.h }));
    const err = Math.max(...q.map((p, i) => Math.hypot(p.x - c.corners[i][0], p.y - c.corners[i][1])));
    r['det' + side] = { errMaxPx: Math.round(err), conf: +det.confidence.toFixed(2), ms };
    if (side === 1000) r.quad = q;
  }
  if (r.quad) {
    let t0 = Date.now(); const sz = P.outputSize(r.quad, 3000); const flat = P.warp(img, r.quad, sz.w, sz.h); r.warpMs = Date.now() - t0; r.size = [sz.w, sz.h];
    save(c.name + '_warp.raw', flat);
    for (const f of ['mejorado', 'bn']) { t0 = Date.now(); const o = P.applyFilter(flat, f); r[f + 'Ms'] = Date.now() - t0; save(c.name + '_' + f + '.raw', o); }
  }
  res.push(r); console.log(JSON.stringify(r, (k, v) => k === 'quad' ? undefined : v));
}
