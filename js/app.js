/* PapiroScan Web — interfaz. Todo ocurre en el teléfono: no se sube nada a ningún servidor. */
(function () {
  'use strict';
  const VERSION = '1.0.0';
  const $ = function (id) { return document.getElementById(id); };
  const MESES = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic'];
  const FILTERS = [
    { id: 'original', name: 'Original' }, { id: 'mejorado', name: 'Mejorado' }, { id: 'sinsombras', name: 'Sin sombras' },
    { id: 'grises', name: 'Grises' }, { id: 'bn', name: 'B/N nítido' }
  ];
  const DEFAULT_FILTER = 'mejorado';
  const ORIGINAL_MAX = 4032, RENDER_MAX = 3000, CANVAS_MAX_PIXELS = 16000000;

  // ---------- trabajador (procesamiento pesado) ----------
  const worker = new Worker('js/worker.js');
  let reqId = 0; const pending = new Map();
  worker.onmessage = function (e) {
    const p = pending.get(e.data.id); if (!p) return; pending.delete(e.data.id);
    if (e.data.ok) p.res(e.data); else p.rej(new Error(e.data.error));
  };
  function work(msg, transfer) {
    return new Promise(function (res, rej) { const id = ++reqId; msg.id = id; pending.set(id, { res: res, rej: rej }); worker.postMessage(msg, transfer || []); });
  }

  // ---------- utilidades ----------
  function uid() { return Date.now().toString(36) + Math.random().toString(36).slice(2, 8); }
  function storageGet(k) { try { return localStorage.getItem(k); } catch (e) { return null; } }
  function storageSet(k, v) { try { localStorage.setItem(k, v); } catch (e) { /* modo privado */ } }
  function defaultTitle() { const d = new Date(); return 'Escaneo ' + d.getDate() + ' ' + MESES[d.getMonth()] + ' ' + d.getFullYear() + ' ' + String(d.getHours()).padStart(2, '0') + ':' + String(d.getMinutes()).padStart(2, '0'); }
  function fmtDate(t) { const d = new Date(t); return d.getDate() + ' ' + MESES[d.getMonth()] + ' ' + d.getFullYear(); }
  function safeName(t) { return (t || 'PapiroScan').replace(/:/g, '.').replace(/[\\/*?"<>|]+/g, ' ').trim().slice(0, 80) || 'PapiroScan'; }
  function fmtSize(b) { return b > 1048576 ? (b / 1048576).toFixed(1).replace('.', ',') + ' MB' : Math.max(1, Math.round(b / 1024)) + ' KB'; }

  let toastTimer = null;
  function toast(msg, ms) {
    const t = $('toast'); t.textContent = msg; t.classList.remove('hidden');
    clearTimeout(toastTimer); toastTimer = setTimeout(function () { t.classList.add('hidden'); }, ms || 2600);
  }
  function busy(on, text) { $('busyText').textContent = text || 'Procesando…'; $('busy').classList.toggle('hidden', !on); }

  function closeSheet() { $('sheet').classList.add('hidden'); }
  function openSheet(html) { $('sheetBody').innerHTML = html; $('sheet').classList.remove('hidden'); }
  $('sheet').addEventListener('click', function (e) { if (e.target === $('sheet')) closeSheet(); });
  function closeDialog() { $('dialog').classList.add('hidden'); }
  function openDialog(html) { $('dialogBody').innerHTML = html; $('dialog').classList.remove('hidden'); }
  $('dialog').addEventListener('click', function (e) { if (e.target === $('dialog')) closeDialog(); });
  function confirmDialog(title, text, okLabel, danger) {
    return new Promise(function (res) {
      openDialog('<h3>' + title + '</h3><p>' + text + '</p><div class="actions"><button class="btn plain" id="dNo">Cancelar</button><button class="btn ' + (danger ? 'danger' : 'primary') + '" id="dYes">' + okLabel + '</button></div>');
      $('dNo').onclick = function () { closeDialog(); res(false); };
      $('dYes').onclick = function () { closeDialog(); res(true); };
    });
  }
  function esc(s) { return String(s).replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); }

  /** Decodifica una imagen (respeta la orientación de la foto) limitándola a maxSide y al máximo de iOS. */
  function loadImageElement(blob) {
    return new Promise(function (res, rej) {
      const url = URL.createObjectURL(blob), img = new Image();
      img.onload = function () { URL.revokeObjectURL(url); res(img); };
      img.onerror = function () { URL.revokeObjectURL(url); rej(new Error('No se pudo abrir la imagen')); };
      img.src = url;
    });
  }
  async function decode(blob, maxSide) {
    let src;
    try { src = await createImageBitmap(blob, { imageOrientation: 'from-image' }); } catch (e) { src = await loadImageElement(blob); }
    const w = src.width || src.naturalWidth, h = src.height || src.naturalHeight;
    const s = Math.min(1, maxSide / Math.max(w, h), Math.sqrt(CANVAS_MAX_PIXELS / (w * h)));
    const c = document.createElement('canvas'); c.width = Math.max(1, Math.round(w * s)); c.height = Math.max(1, Math.round(h * s));
    const ctx = c.getContext('2d'); ctx.drawImage(src, 0, 0, c.width, c.height);
    if (src.close) src.close();
    return c;
  }
  function canvasToBlob(c, q) { return new Promise(function (res) { c.toBlob(function (b) { res(b); }, 'image/jpeg', q || 0.9); }); }
  function releaseCanvas(c) { c.width = 1; c.height = 1; }
  function imageDataOf(c) { return c.getContext('2d').getImageData(0, 0, c.width, c.height); }
  function shrinkCanvas(c, maxSide) {
    const s = Math.min(1, maxSide / Math.max(c.width, c.height)); if (s >= 1) return c;
    const o = document.createElement('canvas'); o.width = Math.round(c.width * s); o.height = Math.round(c.height * s);
    const ctx = o.getContext('2d'); ctx.imageSmoothingQuality = 'high'; ctx.drawImage(c, 0, 0, o.width, o.height); return o;
  }
  function fullQuad() { return [{ x: 0.02, y: 0.02 }, { x: 0.98, y: 0.02 }, { x: 0.98, y: 0.98 }, { x: 0.02, y: 0.98 }]; }

  async function detectRefine(canvas) {
    const small = shrinkCanvas(canvas, 1600), id = imageDataOf(small);
    if (small !== canvas) releaseCanvas(small);
    const r = await work({ type: 'detectRefine', w: id.width, h: id.height, buffer: id.data.buffer }, [id.data.buffer]);
    return r.det;
  }

  // ---------- estado ----------
  let docs = [], doc = null, pageIdx = 0, undoStack = [], redoStack = [];
  let renderChain = Promise.resolve();
  const objectUrls = new Map();

  async function saveDoc() {
    if (!doc || !doc.pages.length) return;
    const clean = Object.assign({}, doc, { pages: doc.pages.map(function (p) { const c = Object.assign({}, p); delete c.rendering; return c; }) });
    await Store.putDoc(clean); doc.updated = clean.updated;
  }
  function snapshot() { return { title: doc.title, pages: doc.pages.map(function (p) { return Object.assign({}, p); }) }; }
  function pushUndo() { undoStack.push(snapshot()); if (undoStack.length > 40) undoStack.shift(); redoStack = []; updateUndoButtons(); }
  function updateUndoButtons() { $('tUndo').disabled = !undoStack.length; $('tRedo').disabled = !redoStack.length; }

  // ---------- render de páginas ----------
  async function renderPage(page) {
    const blob = await Store.getBlob(page.original); if (!blob) throw new Error('Falta la foto original');
    const c = await decode(blob, ORIGINAL_MAX), id = imageDataOf(c); releaseCanvas(c);
    const r = await work({ type: 'render', w: id.width, h: id.height, buffer: id.data.buffer, quad: page.quad, rot: page.rot, filter: page.filter, maxSide: RENDER_MAX }, [id.data.buffer]);
    const out = document.createElement('canvas'); out.width = r.w; out.height = r.h;
    out.getContext('2d').putImageData(new ImageData(new Uint8ClampedArray(r.buffer), r.w, r.h), 0, 0);
    const jpg = await canvasToBlob(out, 0.9);
    const th = shrinkCanvas(out, 180); page.thumb = th.toDataURL('image/jpeg', 0.7); if (th !== out) releaseCanvas(th);
    releaseCanvas(out);
    const key = 'r-' + uid(); await Store.putBlob(key, jpg);
    page.rendered = key; page.w = r.w; page.h = r.h;
    return page;
  }
  /** Encola el render (uno a la vez: menos memoria) y refresca la vista cuando termina. */
  function queueRender(page) {
    page.rendering = true;
    renderChain = renderChain.then(function () { return renderPage(page); }).then(function () {
      page.rendering = false; return saveDoc();
    }).catch(function (e) { page.rendering = false; toast('No se pudo procesar una página: ' + e.message, 4000); })
      .then(function () { if (current === 'doc') refreshDoc(); if (current === 'camera') updateCamCounter(); });
    return renderChain;
  }
  /** Crea una página desde una foto: guarda el original, busca la hoja y la procesa. */
  async function addPageFromCanvas(canvas, liveQuad) {
    const orig = await canvasToBlob(canvas, 0.92), key = 'o-' + uid();
    await Store.putBlob(key, orig);
    let quad = null;
    try { const det = await detectRefine(canvas); if (det && det.quad) quad = det.quad; } catch (e) { /* se usa el marco en vivo */ }
    const page = { id: uid(), original: key, rendered: null, quad: quad || liveQuad || fullQuad(), rot: 0, filter: DEFAULT_FILTER, thumb: null };
    doc.pages.push(page);
    if (!doc.created) doc.created = Date.now();
    queueRender(page);
    return page;
  }

  // ---------- navegación ----------
  let current = 'home';
  function show(view) {
    ['home', 'camera', 'doc', 'corners'].forEach(function (v) { $('view-' + v).classList.toggle('hidden', v !== view); });
    current = view;
  }

  // ---------- biblioteca ----------
  async function refreshHome() {
    docs = await Store.allDocs();
    const q = $('search').value.trim().toLowerCase();
    const list = docs.filter(function (d) { return !q || d.title.toLowerCase().indexOf(q) >= 0; });
    $('emptyState').classList.toggle('hidden', docs.length > 0);
    $('docList').innerHTML = list.map(function (d) {
      const th = d.pages[0] && d.pages[0].thumb;
      return '<div class="doc-card" data-id="' + d.id + '"><img src="' + (th || 'icons/icon-192.png') + '" alt=""><div class="meta"><b>' + esc(d.title) + '</b><small>' + d.pages.length + (d.pages.length === 1 ? ' página' : ' páginas') + ' · ' + fmtDate(d.updated) + '</small></div>' +
        '<button class="icon-btn" data-share="' + d.id + '" aria-label="Compartir"><svg class="ic"><use href="#i-share"/></svg></button></div>';
    }).join('');
  }
  $('search').addEventListener('input', refreshHome);
  $('docList').addEventListener('click', async function (e) {
    const sh = e.target.closest('[data-share]');
    if (sh) { e.stopPropagation(); const d = docs.find(function (x) { return x.id === sh.dataset.share; }); if (d) shareSheet(d); return; }
    const card = e.target.closest('.doc-card'); if (!card) return;
    const d = await Store.getDoc(card.dataset.id); if (!d) return;
    // páginas que quedaron a medio procesar (app cerrada a mitad): se vuelven a procesar
    d.pages.forEach(function (p) { if (p.rendering || !p.rendered) { p.rendering = false; queueRender(p); } });
    openDoc(d, 0);
  });
  $('btnScan').onclick = function () { doc = { id: uid(), title: defaultTitle(), created: 0, pages: [] }; startCamera(); };
  $('btnImport').onclick = function () { $('fileImport').click(); };
  $('fileImport').onchange = async function () {
    const files = Array.from(this.files || []); this.value = '';
    if (!files.length) return;
    doc = { id: uid(), title: defaultTitle(), created: 0, pages: [] };
    await importFiles(files); openDoc(doc, 0);
  };
  async function importFiles(files) {
    for (let i = 0; i < files.length; i++) {
      busy(true, files.length > 1 ? 'Preparando foto ' + (i + 1) + ' de ' + files.length + '…' : 'Preparando la foto…');
      try { const c = await decode(files[i], ORIGINAL_MAX); await addPageFromCanvas(c, null); releaseCanvas(c); }
      catch (e) { toast('No se pudo abrir una foto: ' + e.message, 4000); }
    }
    busy(false); await saveDoc();
  }

  // ---------- cámara ----------
  let stream = null, detectTimer = null, detecting = false, liveQuad = null, stableSince = 0, lastQuad = null, capturing = false, capturedQuad = null;
  let autoCapture = storageGet('auto') !== '0';
  const video = $('video'), overlay = $('overlay');
  function updateAutoButton() { $('btnAuto').classList.toggle('off', !autoCapture); $('autoBadge').textContent = autoCapture ? 'A' : '–'; }
  updateAutoButton();
  $('btnAuto').onclick = function () { autoCapture = !autoCapture; storageSet('auto', autoCapture ? '1' : '0'); updateAutoButton(); toast(autoCapture ? 'Captura automática: mantén quieto el celular' : 'Captura automática apagada'); };

  async function startCamera() {
    show('camera'); updateCamCounter(); liveQuad = null; lastQuad = null; stableSince = 0; capturedQuad = null;
    $('camHint').textContent = 'Abriendo la cámara…';
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: false, video: { facingMode: { ideal: 'environment' }, width: { ideal: 3840 }, height: { ideal: 2160 } } });
      video.srcObject = stream; await video.play();
      $('camHint').textContent = 'Apunta a la hoja';
      detectTimer = setInterval(detectTick, 220);
    } catch (e) {
      $('camHint').textContent = 'Sin acceso a la cámara';
      openDialog('<h3>Permite la cámara</h3><p>Para escanear en vivo, PapiroScan necesita la cámara. En el iPhone: <b>Ajustes › Safari › Cámara › Permitir</b> (o toca «aA» en la barra de Safari › Ajustes del sitio).</p><p>Mientras tanto puedes usar <b>Foto HD</b>: abre la cámara del iPhone y luego la app recorta la hoja sola.</p><div class="actions"><button class="btn plain" id="dClose">Cerrar</button><button class="btn primary" id="dHd">Foto HD</button></div>');
      $('dClose').onclick = closeDialog; $('dHd').onclick = function () { closeDialog(); $('fileHd').click(); };
    }
  }
  function stopCamera() {
    clearInterval(detectTimer); detectTimer = null;
    if (stream) { stream.getTracks().forEach(function (t) { t.stop(); }); stream = null; }
    video.srcObject = null; const ctx = overlay.getContext('2d'); ctx.clearRect(0, 0, overlay.width, overlay.height);
  }
  document.addEventListener('visibilitychange', function () {
    if (document.hidden && current === 'camera') stopCamera();
    else if (!document.hidden && current === 'camera' && !stream) startCamera();
  });

  /** Relación entre el video y la pantalla (object-fit: cover). */
  function videoBox() {
    const cw = overlay.clientWidth, ch = overlay.clientHeight, vw = video.videoWidth || 1, vh = video.videoHeight || 1;
    const s = Math.max(cw / vw, ch / vh); return { s: s, ox: (cw - vw * s) / 2, oy: (ch - vh * s) / 2, vw: vw, vh: vh, cw: cw, ch: ch };
  }
  function quadDistance(a, b) { let d = 0; for (let i = 0; i < 4; i++) d += Math.hypot(a[i].x - b[i].x, a[i].y - b[i].y); return d / 4; }

  async function detectTick() {
    if (detecting || capturing || !stream || !video.videoWidth) return;
    detecting = true;
    try {
      const vw = video.videoWidth, vh = video.videoHeight, s = 480 / Math.max(vw, vh);
      const c = detectTick.c || (detectTick.c = document.createElement('canvas'));
      c.width = Math.round(vw * s); c.height = Math.round(vh * s);
      const ctx = c.getContext('2d', { willReadFrequently: true }); ctx.drawImage(video, 0, 0, c.width, c.height);
      const id = ctx.getImageData(0, 0, c.width, c.height);
      const r = await work({ type: 'detect', w: id.width, h: id.height, buffer: id.data.buffer }, [id.data.buffer]);
      const det = r.det && r.det.confidence > 0.25 ? r.det : null;
      const now = Date.now();
      if (det) {
        if (lastQuad && quadDistance(lastQuad, det.quad) < 0.018) { if (!stableSince) stableSince = now; } else stableSince = 0;
        // suavizado: el marco no tiembla
        liveQuad = lastQuad ? det.quad.map(function (p, i) { return { x: lastQuad[i].x * 0.5 + p.x * 0.5, y: lastQuad[i].y * 0.5 + p.y * 0.5 }; }) : det.quad;
        lastQuad = det.quad;
      } else { liveQuad = null; lastQuad = null; stableSince = 0; capturedQuad = null; }
      // misma hoja que la última foto: no se repite hasta que cambies de hoja o muevas el encuadre
      if (capturedQuad && det && quadDistance(capturedQuad, det.quad) > 0.06) capturedQuad = null;
      const samePage = !!capturedQuad;
      const held = stableSince ? now - stableSince : 0, need = 1300;
      drawOverlay(held / need);
      $('btnShutter').classList.toggle('ready', !!liveQuad && held > 400);
      if (!liveQuad) $('camHint').textContent = 'Apunta a la hoja · mejor sobre fondo oscuro';
      else if (autoCapture) $('camHint').textContent = held > 0 ? 'No te muevas…' : 'Hoja encontrada';
      else $('camHint').textContent = 'Hoja encontrada · toca el botón';
      if (samePage && autoCapture) $('camHint').textContent = 'Lista. Pon la siguiente hoja';
      if (autoCapture && liveQuad && held >= need && !samePage) { stableSince = 0; await capture(); }
    } catch (e) { /* un fotograma fallido no importa */ }
    detecting = false;
  }
  function drawOverlay(progress) {
    const dpr = window.devicePixelRatio || 1, b = videoBox();
    if (overlay.width !== Math.round(b.cw * dpr)) { overlay.width = Math.round(b.cw * dpr); overlay.height = Math.round(b.ch * dpr); }
    const ctx = overlay.getContext('2d'); ctx.setTransform(dpr, 0, 0, dpr, 0, 0); ctx.clearRect(0, 0, b.cw, b.ch);
    if (!liveQuad) return;
    const pts = liveQuad.map(function (p) { return { x: b.ox + p.x * b.vw * b.s, y: b.oy + p.y * b.vh * b.s }; });
    ctx.beginPath(); pts.forEach(function (p, i) { if (i) ctx.lineTo(p.x, p.y); else ctx.moveTo(p.x, p.y); }); ctx.closePath();
    const ready = progress > 0.3;
    ctx.fillStyle = ready ? 'rgba(16,185,129,.22)' : 'rgba(56,189,248,.18)'; ctx.fill();
    ctx.lineWidth = 3; ctx.strokeStyle = ready ? '#34D399' : '#38BDF8'; ctx.stroke();
    pts.forEach(function (p) { ctx.beginPath(); ctx.arc(p.x, p.y, 7, 0, Math.PI * 2); ctx.fillStyle = '#fff'; ctx.fill(); });
    const ring = $('holdRing');
    ring.style.borderColor = autoCapture && progress > 0 ? 'rgba(52,211,153,' + Math.min(1, progress).toFixed(2) + ')' : 'transparent';
  }
  async function capture() {
    if (capturing || !stream || !video.videoWidth) return;
    capturing = true;
    const fl = $('flash'); fl.classList.add('on'); setTimeout(function () { fl.classList.remove('on'); }, 60);
    try {
      const vw = video.videoWidth, vh = video.videoHeight, s = Math.min(1, Math.sqrt(CANVAS_MAX_PIXELS / (vw * vh)));
      const c = document.createElement('canvas'); c.width = Math.round(vw * s); c.height = Math.round(vh * s);
      c.getContext('2d').drawImage(video, 0, 0, c.width, c.height);
      const th = shrinkCanvas(c, 160); $('lastThumb').src = th.toDataURL('image/jpeg', 0.6);
      await addPageFromCanvas(c, liveQuad); releaseCanvas(c);
      await saveDoc(); updateCamCounter();
      toast('Página ' + doc.pages.length + ' lista', 1200);
    } catch (e) { toast('No se pudo tomar la foto: ' + e.message, 4000); }
    capturedQuad = liveQuad || lastQuad; liveQuad = null; lastQuad = null; stableSince = 0;
    setTimeout(function () { capturing = false; }, 900);   // pausa para cambiar de hoja
  }
  function updateCamCounter() { $('pageCount').textContent = doc ? doc.pages.length : 0; $('btnCamDone').style.visibility = doc && doc.pages.length ? 'visible' : 'hidden'; if (doc && doc.pages.length && doc.pages[doc.pages.length - 1].thumb) $('lastThumb').src = doc.pages[doc.pages.length - 1].thumb; }
  $('btnShutter').onclick = capture;
  $('btnCamClose').onclick = function () { stopCamera(); if (doc && doc.pages.length) openDoc(doc, Math.max(0, doc.pages.length - 1)); else { show('home'); refreshHome(); } };
  $('btnCamDone').onclick = function () { stopCamera(); openDoc(doc, Math.max(0, doc.pages.length - 1)); };
  $('btnHd').onclick = function () { $('fileHd').click(); };
  $('btnCamGallery').onclick = function () { $('fileCamImport').click(); };
  async function camFiles(input) {
    const files = Array.from(input.files || []); input.value = '';
    if (!files.length) return;
    stopCamera(); await importFiles(files); openDoc(doc, Math.max(0, doc.pages.length - 1));
  }
  $('fileHd').onchange = function () { camFiles(this); };
  $('fileCamImport').onchange = function () { camFiles(this); };

  // ---------- documento ----------
  function openDoc(d, idx) {
    doc = d; pageIdx = Math.max(0, Math.min(idx || 0, d.pages.length - 1)); undoStack = []; redoStack = [];
    show('doc'); $('filterBar').classList.add('hidden'); refreshDoc(); updateUndoButtons();
  }
  function urlFor(key, blob) {
    if (objectUrls.has(key)) return objectUrls.get(key);
    const u = URL.createObjectURL(blob); objectUrls.set(key, u); return u;
  }
  async function refreshDoc() {
    if (!doc) return;
    if (!doc.pages.length) { show('home'); refreshHome(); return; }
    pageIdx = Math.min(pageIdx, doc.pages.length - 1);
    const p = doc.pages[pageIdx];
    $('docTitle').textContent = doc.title;
    $('pageIndicator').textContent = (pageIdx + 1) + ' / ' + doc.pages.length;
    $('btnPrev').disabled = pageIdx === 0; $('btnNext').disabled = pageIdx >= doc.pages.length - 1;
    $('pageSpinner').classList.toggle('hidden', !p.rendering && !!p.rendered);
    const img = $('pageImg');
    if (p.rendered && !p.rendering) {
      const blob = await Store.getBlob(p.rendered);
      if (blob && doc.pages[pageIdx] === p) img.src = urlFor(p.rendered, blob);
    } else if (p.thumb) img.src = p.thumb; else img.removeAttribute('src');
    $('thumbs').innerHTML = doc.pages.map(function (pg, i) { return '<img data-i="' + i + '" class="' + (i === pageIdx ? 'sel' : '') + '" src="' + (pg.thumb || 'icons/icon-192.png') + '" alt="Página ' + (i + 1) + '">'; }).join('');
    $('filterBar').innerHTML = FILTERS.map(function (f) { return '<button class="chip' + (f.id === p.filter ? ' sel' : '') + '" data-f="' + f.id + '">' + f.name + '</button>'; }).join('');
    const sel = $('thumbs').querySelector('.sel'); if (sel && sel.scrollIntoView) sel.scrollIntoView({ block: 'nearest', inline: 'center' });
  }
  $('thumbs').onclick = function (e) { const t = e.target.closest('img[data-i]'); if (t) { pageIdx = +t.dataset.i; refreshDoc(); } };
  $('btnPrev').onclick = function () { if (pageIdx > 0) { pageIdx--; refreshDoc(); } };
  $('btnNext').onclick = function () { if (pageIdx < doc.pages.length - 1) { pageIdx++; refreshDoc(); } };
  (function swipe() {
    let x0 = null; const st = document.querySelector('.page-stage');
    st.addEventListener('touchstart', function (e) { x0 = e.touches[0].clientX; }, { passive: true });
    st.addEventListener('touchend', function (e) {
      if (x0 === null) return; const dx = e.changedTouches[0].clientX - x0; x0 = null;
      if (dx < -50) $('btnNext').click(); else if (dx > 50) $('btnPrev').click();
    }, { passive: true });
  })();
  $('btnDocBack').onclick = function () { cleanupHistory(); show('home'); refreshHome(); };
  $('tFilter').onclick = function () { $('filterBar').classList.toggle('hidden'); };
  $('filterBar').onclick = function (e) {
    const b = e.target.closest('[data-f]'); if (!b) return;
    const p = doc.pages[pageIdx]; if (p.filter === b.dataset.f) return;
    pushUndo(); p.filter = b.dataset.f; queueRender(p); refreshDoc();
  };
  $('tRotate').onclick = function () { const p = doc.pages[pageIdx]; pushUndo(); p.rot = (p.rot + 1) % 4; queueRender(p); refreshDoc(); };
  $('tCrop').onclick = function () { openCorners(doc.pages[pageIdx]); };
  $('tAdd').onclick = function () { startCamera(); };
  $('tDelete').onclick = async function () {
    if (doc.pages.length === 1) {
      if (await confirmDialog('Borrar documento', 'Es la única página: se borrará «' + esc(doc.title) + '».', 'Borrar', true)) { await Store.deleteDoc(doc); doc = null; show('home'); refreshHome(); }
      return;
    }
    pushUndo(); doc.pages.splice(pageIdx, 1); await saveDoc(); refreshDoc(); toast('Página borrada · puedes deshacer');
  };
  async function applySnapshot(s) {
    doc.title = s.title; doc.pages = s.pages.map(function (p) { return Object.assign({}, p, { rendering: false }); });
    await saveDoc(); refreshDoc(); updateUndoButtons();
  }
  $('tUndo').onclick = function () { if (!undoStack.length) return; redoStack.push(snapshot()); applySnapshot(undoStack.pop()); };
  $('tRedo').onclick = function () { if (!redoStack.length) return; undoStack.push(snapshot()); applySnapshot(redoStack.pop()); };
  /** Al salir del documento: borra las versiones viejas que solo servían para deshacer. */
  function cleanupHistory() {
    if (!doc) return;
    const keep = new Set(); doc.pages.forEach(function (p) { keep.add(p.original); keep.add(p.rendered); });
    const drop = new Set();
    undoStack.concat(redoStack).forEach(function (s) { s.pages.forEach(function (p) { [p.original, p.rendered].forEach(function (k) { if (k && !keep.has(k)) drop.add(k); }); }); });
    if (drop.size) Store.deleteBlobs(Array.from(drop));
    drop.forEach(function (k) { if (objectUrls.has(k)) { URL.revokeObjectURL(objectUrls.get(k)); objectUrls.delete(k); } });
    undoStack = []; redoStack = [];
  }
  $('btnRename').onclick = function () {
    openDialog('<h3>Nombre del documento</h3><input id="dName" value="' + esc(doc.title) + '" maxlength="80"><div class="actions"><button class="btn plain" id="dNo">Cancelar</button><button class="btn primary" id="dOk">Guardar</button></div>');
    const inp = $('dName'); setTimeout(function () { inp.focus(); inp.select(); }, 50);
    $('dNo').onclick = closeDialog;
    $('dOk').onclick = async function () { const v = inp.value.trim(); closeDialog(); if (!v || v === doc.title) return; pushUndo(); doc.title = v; await saveDoc(); refreshDoc(); };
  };
  $('btnDocMore').onclick = function () {
    openSheet('<h3>' + esc(doc.title) + '</h3><p class="sub">' + doc.pages.length + ' página(s)</p>' +
      '<button class="opt" id="mRename"><svg class="ic"><use href="#i-edit"/></svg><div><b>Cambiar nombre</b></div></button>' +
      '<button class="opt danger" id="mDelete"><svg class="ic"><use href="#i-delete"/></svg><div><b>Borrar documento</b><small>No se puede deshacer</small></div></button>');
    $('mRename').onclick = function () { closeSheet(); $('btnRename').click(); };
    $('mDelete').onclick = async function () {
      closeSheet();
      if (await confirmDialog('Borrar documento', '«' + esc(doc.title) + '» se borrará de este teléfono.', 'Borrar', true)) { await Store.deleteDoc(doc); doc = null; show('home'); refreshHome(); }
    };
  };

  // ---------- compartir ----------
  $('btnShare').onclick = function () { shareSheet(doc); };
  async function shareSheet(d) {
    await renderChain;          // espera páginas que aún se estén procesando
    openSheet('<h3>Compartir</h3><p class="sub">Luego eliges WhatsApp, Correo, AirDrop, Archivos, Drive…</p>' +
      '<button class="opt" data-k="pdf"><svg class="ic"><use href="#i-pdf"/></svg><div><b>PDF</b><small>Calidad original · ' + d.pages.length + ' página(s)</small></div></button>' +
      '<button class="opt" data-k="light"><svg class="ic"><use href="#i-light"/></svg><div><b>PDF ligero</b><small>Pesa mucho menos: ideal para WhatsApp y correo</small></div></button>' +
      '<button class="opt" data-k="jpg"><svg class="ic"><use href="#i-image"/></svg><div><b>Imágenes JPG</b><small>Una imagen por página</small></div></button>');
    $('sheetBody').querySelectorAll('[data-k]').forEach(function (b) { b.onclick = function () { closeSheet(); prepareShare(d, b.dataset.k); }; });
  }
  async function lightJpeg(blob) {
    const c = await decode(blob, 1700), b = await canvasToBlob(c, 0.62); releaseCanvas(c); return b;
  }
  async function prepareShare(d, kind) {
    try {
      busy(true, kind === 'jpg' ? 'Preparando imágenes…' : 'Creando el PDF…');
      const name = safeName(d.title), files = [];
      if (kind === 'jpg') {
        for (let i = 0; i < d.pages.length; i++) {
          const b = await Store.getBlob(d.pages[i].rendered); if (!b) continue;
          files.push(new File([b], name + (d.pages.length > 1 ? ' - ' + (i + 1) : '') + '.jpg', { type: 'image/jpeg' }));
        }
      } else {
        const jpegs = [];
        for (const p of d.pages) {
          let b = await Store.getBlob(p.rendered); if (!b) continue;
          if (kind === 'light') b = await lightJpeg(b);
          jpegs.push(new Uint8Array(await b.arrayBuffer()));
        }
        const pdf = PdfWriter.build(jpegs, d.title);
        files.push(new File([pdf], name + '.pdf', { type: 'application/pdf' }));
      }
      busy(false);
      if (!files.length) { toast('No hay páginas listas para compartir'); return; }
      const total = files.reduce(function (a, f) { return a + f.size; }, 0);
      // iOS pide que «Compartir» se toque justo antes: por eso este último paso
      openDialog('<h3>Listo</h3><p>' + (files.length === 1 ? esc(files[0].name) : files.length + ' imágenes') + ' · ' + fmtSize(total) + '</p><div class="actions"><button class="btn plain" id="dSave">Guardar</button><button class="btn primary" id="dShare">Compartir</button></div>');
      $('dShare').onclick = async function () {
        closeDialog();
        try {
          if (navigator.canShare && navigator.canShare({ files: files })) await navigator.share({ files: files, title: d.title });
          else downloadFiles(files);
        } catch (e) { if (e.name !== 'AbortError') downloadFiles(files); }
      };
      $('dSave').onclick = function () { closeDialog(); downloadFiles(files); };
    } catch (e) { busy(false); toast('No se pudo preparar: ' + e.message, 4000); }
  }
  function downloadFiles(files) {
    files.forEach(function (f, i) {
      setTimeout(function () {
        const a = document.createElement('a'), u = URL.createObjectURL(f);
        a.href = u; a.download = f.name; document.body.appendChild(a); a.click(); a.remove();
        setTimeout(function () { URL.revokeObjectURL(u); }, 60000);
      }, i * 400);
    });
  }

  // ---------- esquinas ----------
  let cPage = null, cImg = null, cQuad = null, cUndo = [], cRedo = [], cDrag = -1, cBox = null;
  async function openCorners(page) {
    busy(true, 'Abriendo la foto…');
    try {
      const blob = await Store.getBlob(page.original); cImg = await decode(blob, 2048);
    } catch (e) { busy(false); toast('No se pudo abrir la foto original'); return; }
    busy(false);
    cPage = page; cQuad = page.quad.map(function (p) { return { x: p.x, y: p.y }; }); cUndo = []; cRedo = [];
    show('corners'); requestAnimationFrame(drawCorners); updateCornerUndo();
  }
  function updateCornerUndo() { $('cUndo').disabled = !cUndo.length; $('cRedo').disabled = !cRedo.length; $('cUndo').style.opacity = cUndo.length ? 1 : 0.35; $('cRedo').style.opacity = cRedo.length ? 1 : 0.35; }
  function drawCorners() {
    if (!cImg) return;
    const st = $('cornerStage'), cv = $('cornerCanvas'), dpr = window.devicePixelRatio || 1;
    const W = st.clientWidth, H = st.clientHeight; cv.width = Math.round(W * dpr); cv.height = Math.round(H * dpr);
    const pad = 22, s = Math.min((W - 2 * pad) / cImg.width, (H - 2 * pad) / cImg.height);
    cBox = { s: s, ox: (W - cImg.width * s) / 2, oy: (H - cImg.height * s) / 2, w: cImg.width * s, h: cImg.height * s };
    const ctx = cv.getContext('2d'); ctx.setTransform(dpr, 0, 0, dpr, 0, 0); ctx.clearRect(0, 0, W, H);
    ctx.drawImage(cImg, cBox.ox, cBox.oy, cBox.w, cBox.h);
    const pts = cQuad.map(function (p) { return { x: cBox.ox + p.x * cBox.w, y: cBox.oy + p.y * cBox.h }; });
    ctx.save(); ctx.beginPath(); ctx.rect(0, 0, W, H); pts.forEach(function (p, i) { if (i) ctx.lineTo(p.x, p.y); else ctx.moveTo(p.x, p.y); }); ctx.closePath();
    ctx.fillStyle = 'rgba(0,0,0,.5)'; ctx.fill('evenodd'); ctx.restore();
    ctx.beginPath(); pts.forEach(function (p, i) { if (i) ctx.lineTo(p.x, p.y); else ctx.moveTo(p.x, p.y); }); ctx.closePath();
    ctx.lineWidth = 2.5; ctx.strokeStyle = '#38BDF8'; ctx.stroke();
    pts.forEach(function (p, i) { ctx.beginPath(); ctx.arc(p.x, p.y, i === cDrag ? 16 : 13, 0, Math.PI * 2); ctx.fillStyle = 'rgba(56,189,248,.35)'; ctx.fill(); ctx.lineWidth = 3; ctx.strokeStyle = '#fff'; ctx.stroke(); });
  }
  function drawLoupe(px, py) {
    const lp = $('loupe'), ctx = lp.getContext('2d'), z = 2.2, R = 66;
    const ix = (px - cBox.ox) / cBox.s, iy = (py - cBox.oy) / cBox.s, srcR = R / (cBox.s * z);
    ctx.clearRect(0, 0, 132, 132); ctx.save(); ctx.beginPath(); ctx.arc(R, R, R, 0, Math.PI * 2); ctx.clip();
    ctx.fillStyle = '#000'; ctx.fillRect(0, 0, 132, 132);
    ctx.drawImage(cImg, ix - srcR, iy - srcR, srcR * 2, srcR * 2, 0, 0, 132, 132); ctx.restore();
    ctx.strokeStyle = '#38BDF8'; ctx.lineWidth = 1.5; ctx.beginPath(); ctx.moveTo(R - 12, R); ctx.lineTo(R + 12, R); ctx.moveTo(R, R - 12); ctx.lineTo(R, R + 12); ctx.stroke();
    const st = $('cornerStage'); const left = px < st.clientWidth / 2;
    lp.style.left = (left ? st.clientWidth - 146 : 14) + 'px'; lp.style.top = '14px'; lp.classList.remove('hidden');
  }
  (function cornerTouch() {
    const cv = $('cornerCanvas'); let before = null;
    function pos(e) { const r = cv.getBoundingClientRect(); return { x: e.clientX - r.left, y: e.clientY - r.top }; }
    cv.addEventListener('pointerdown', function (e) {
      if (!cBox) return; const p = pos(e); let best = -1, bd = 44;
      cQuad.forEach(function (q, i) { const d = Math.hypot(cBox.ox + q.x * cBox.w - p.x, cBox.oy + q.y * cBox.h - p.y); if (d < bd) { bd = d; best = i; } });
      if (best < 0) return;
      cDrag = best; before = cQuad.map(function (q) { return { x: q.x, y: q.y }; }); cv.setPointerCapture(e.pointerId); drawCorners(); drawLoupe(p.x, p.y);
    });
    cv.addEventListener('pointermove', function (e) {
      if (cDrag < 0) return; const p = pos(e);
      cQuad[cDrag] = { x: Math.min(1, Math.max(0, (p.x - cBox.ox) / cBox.w)), y: Math.min(1, Math.max(0, (p.y - cBox.oy) / cBox.h)) };
      drawCorners(); drawLoupe(cBox.ox + cQuad[cDrag].x * cBox.w, cBox.oy + cQuad[cDrag].y * cBox.h);
    });
    function end() { if (cDrag < 0) return; cDrag = -1; $('loupe').classList.add('hidden'); if (before) { cUndo.push(before); cRedo = []; before = null; updateCornerUndo(); } drawCorners(); }
    cv.addEventListener('pointerup', end); cv.addEventListener('pointercancel', end);
  })();
  window.addEventListener('resize', function () { if (current === 'corners') drawCorners(); });
  function setCornerQuad(q) { cUndo.push(cQuad.map(function (p) { return { x: p.x, y: p.y }; })); cRedo = []; cQuad = q; updateCornerUndo(); drawCorners(); }
  $('cUndo').onclick = function () { if (!cUndo.length) return; cRedo.push(cQuad); cQuad = cUndo.pop(); updateCornerUndo(); drawCorners(); };
  $('cRedo').onclick = function () { if (!cRedo.length) return; cUndo.push(cQuad); cQuad = cRedo.pop(); updateCornerUndo(); drawCorners(); };
  $('cFull').onclick = function () { setCornerQuad([{ x: 0, y: 0 }, { x: 1, y: 0 }, { x: 1, y: 1 }, { x: 0, y: 1 }]); };
  $('cAuto').onclick = async function () {
    busy(true, 'Buscando la hoja…');
    try { const det = await detectRefine(cImg); busy(false); if (det && det.quad) setCornerQuad(det.quad); else toast('No encontré la hoja: ajusta las esquinas a mano'); }
    catch (e) { busy(false); toast('No se pudo detectar'); }
  };
  function closeCorners() { if (cImg) releaseCanvas(cImg); cImg = null; cPage = null; show('doc'); refreshDoc(); }
  $('cCancel').onclick = closeCorners;
  $('cApply').onclick = function () { const p = cPage; if (p) { pushUndo(); p.quad = cQuad; queueRender(p); } closeCorners(); };

  // ---------- ayuda, acerca de, instalación y actualizaciones ----------
  $('btnHelp').onclick = function () {
    openDialog('<h3>Cómo usar PapiroScan</h3><ul>' +
      '<li><b>Escanear:</b> apunta a la hoja; cuando el marco se pone verde y no te mueves, la foto se toma sola (botón ⏱ para apagarlo). Puedes seguir con más páginas y tocar la miniatura al terminar.</li>' +
      '<li><b>Foto HD:</b> usa la cámara del iPhone a máxima resolución; luego la app recorta la hoja sola.</li>' +
      '<li><b>Recortar:</b> arrastra las esquinas (aparece una lupa). <b>Auto</b> las vuelve a buscar; <b>Completa</b> usa toda la foto.</li>' +
      '<li><b>Filtros:</b> Mejorado (recomendado), Sin sombras, Grises, B/N nítido u Original.</li>' +
      '<li><b>Compartir:</b> PDF, PDF ligero (WhatsApp y correo) o imágenes; luego eliges WhatsApp, Correo, AirDrop, Archivos, Drive…</li>' +
      '<li><b>Deshacer / Rehacer</b> en el documento y en las esquinas.</li>' +
      '<li><b>Consejo:</b> hoja sobre una mesa oscura, buena luz y el celular paralelo a la hoja.</li></ul>' +
      '<p><b>Importante:</b> tus documentos se guardan solo en este iPhone. Si borras PapiroScan de la pantalla de inicio, se borran también: compártelos antes.</p>' +
      '<div class="actions"><button class="btn primary" id="dOk">Entendido</button></div>');
    $('dOk').onclick = closeDialog;
  };
  $('btnAbout').onclick = function () {
    openDialog('<h3>PapiroScan Web ' + VERSION + '</h3><p>Escáner de documentos gratuito y de código abierto. Funciona sin internet y <b>nada sale de tu teléfono</b>: no hay cuentas, servidores ni anuncios.</p>' +
      '<p>¿Tienes Android? La app completa (OCR, firmas, Carpeta Segura y más) está en <a href="https://github.com/frcprr-tech/PapiroScan/releases" target="_blank" rel="noopener">github.com/frcprr-tech/PapiroScan</a>.</p>' +
      '<div class="actions"><button class="btn primary" id="dOk">Cerrar</button></div>');
    $('dOk').onclick = closeDialog;
  };
  const isIOS = /iphone|ipad|ipod/i.test(navigator.userAgent) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
  const standalone = window.navigator.standalone === true || window.matchMedia('(display-mode: standalone)').matches;
  if (isIOS && !standalone && storageGet('installHint') !== '0') $('installHint').classList.remove('hidden');
  $('btnHideInstall').onclick = function () { storageSet('installHint', '0'); $('installHint').classList.add('hidden'); };

  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('sw.js').then(function (reg) {
      function offer(w) { $('updateBanner').classList.remove('hidden'); $('btnUpdate').onclick = function () { w.postMessage('skipWaiting'); }; }
      if (reg.waiting && navigator.serviceWorker.controller) offer(reg.waiting);
      reg.addEventListener('updatefound', function () {
        const w = reg.installing; if (!w) return;
        w.addEventListener('statechange', function () { if (w.state === 'installed' && navigator.serviceWorker.controller) offer(w); });
      });
      setInterval(function () { reg.update().catch(function () {}); }, 6 * 3600 * 1000);
    }).catch(function () {});
    let reloading = false;
    navigator.serviceWorker.addEventListener('controllerchange', function () { if (!reloading) { reloading = true; location.reload(); } });
  }

  Store.persist();
  refreshHome();
})();
