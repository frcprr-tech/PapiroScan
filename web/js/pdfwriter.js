/*
 * PapiroScan Web — PDF mínimo con imágenes JPEG (una por página), sin librerías.
 * Cada página mide 595,28 pt de ancho (A4) y la altura que pida la imagen.
 */
(function (root) {
  'use strict';
  function jpegSize(bytes) {
    let i = 2;
    while (i < bytes.length) {
      if (bytes[i] !== 0xFF) { i++; continue; }
      const marker = bytes[i + 1];
      if (marker >= 0xC0 && marker <= 0xCF && marker !== 0xC4 && marker !== 0xC8 && marker !== 0xCC) {
        return { h: (bytes[i + 5] << 8) | bytes[i + 6], w: (bytes[i + 7] << 8) | bytes[i + 8] };
      }
      i += 2 + ((bytes[i + 2] << 8) | bytes[i + 3]);
    }
    throw new Error('JPEG sin tamaño');
  }
  /** jpegs: lista de Uint8Array. Devuelve Uint8Array con el PDF. */
  function build(jpegs, title) {
    const enc = new TextEncoder(), parts = [], offsets = [];
    let len = 0;
    function add(x) { const b = typeof x === 'string' ? enc.encode(x) : x; parts.push(b); len += b.length; }
    function obj(n, body) { offsets[n] = len; add(n + ' 0 obj\n'); body(); add('\nendobj\n'); }
    add('%PDF-1.4\n');
    add(new Uint8Array([0x25, 0xE2, 0xE3, 0xCF, 0xD3, 0x0A]));
    const n = jpegs.length, pageIds = [];
    for (let i = 0; i < n; i++) pageIds.push(3 + i * 3);
    obj(1, function () { add('<< /Type /Catalog /Pages 2 0 R >>'); });
    obj(2, function () { add('<< /Type /Pages /Count ' + n + ' /Kids [' + pageIds.map(function (id) { return id + ' 0 R'; }).join(' ') + '] >>'); });
    for (let i = 0; i < n; i++) {
      const j = jpegs[i], sz = jpegSize(j), pid = pageIds[i], cid = pid + 1, iid = pid + 2;
      const W = 595.28, H = +(W * sz.h / sz.w).toFixed(2);
      const content = 'q ' + W + ' 0 0 ' + H + ' 0 0 cm /Im0 Do Q';
      obj(pid, function () { add('<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ' + W + ' ' + H + '] /Resources << /XObject << /Im0 ' + iid + ' 0 R >> >> /Contents ' + cid + ' 0 R >>'); });
      obj(cid, function () { add('<< /Length ' + content.length + ' >>\nstream\n' + content + '\nendstream'); });
      obj(iid, function () {
        add('<< /Type /XObject /Subtype /Image /Width ' + sz.w + ' /Height ' + sz.h + ' /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ' + j.length + ' >>\nstream\n');
        add(j); add('\nendstream');
      });
    }
    const infoId = 3 + n * 3;
    const safe = String(title || 'PapiroScan').replace(/[()\\]/g, ' ').replace(/[^\x20-\x7E]/g, function (c) { return ({ 'á': 'a', 'é': 'e', 'í': 'i', 'ó': 'o', 'ú': 'u', 'ñ': 'n', 'Á': 'A', 'É': 'E', 'Í': 'I', 'Ó': 'O', 'Ú': 'U', 'Ñ': 'N' })[c] || ' '; });
    obj(infoId, function () { add('<< /Title (' + safe + ') /Producer (PapiroScan Web) >>'); });
    const xref = len, total = infoId + 1;
    let x = 'xref\n0 ' + total + '\n0000000000 65535 f \n';
    for (let k = 1; k < total; k++) x += String(offsets[k]).padStart(10, '0') + ' 00000 n \n';
    add(x + 'trailer\n<< /Size ' + total + ' /Root 1 0 R /Info ' + infoId + ' 0 R >>\nstartxref\n' + xref + '\n%%EOF\n');
    const out = new Uint8Array(len); let o = 0;
    for (const p of parts) { out.set(p, o); o += p.length; }
    return out;
  }
  const api = { build: build, jpegSize: jpegSize };
  if (typeof module !== 'undefined' && module.exports) module.exports = api; else root.PdfWriter = api;
})(typeof self !== 'undefined' ? self : this);
