/* PapiroScan Web — almacenamiento local (IndexedDB). Los documentos nunca salen del teléfono. */
(function (root) {
  'use strict';
  const DB = 'papiroscan', VER = 1;
  let dbp = null;
  function db() {
    if (dbp) return dbp;
    dbp = new Promise(function (res, rej) {
      const r = indexedDB.open(DB, VER);
      r.onupgradeneeded = function () {
        const d = r.result;
        if (!d.objectStoreNames.contains('docs')) d.createObjectStore('docs', { keyPath: 'id' });
        if (!d.objectStoreNames.contains('blobs')) d.createObjectStore('blobs');
      };
      r.onsuccess = function () { res(r.result); };
      r.onerror = function () { rej(r.error); };
    });
    return dbp;
  }
  function tx(store, mode, fn) {
    return db().then(function (d) {
      return new Promise(function (res, rej) {
        const t = d.transaction(store, mode), s = t.objectStore(store);
        let out; const r = fn(s); if (r) r.onsuccess = function () { out = r.result; };
        t.oncomplete = function () { res(out); };
        t.onerror = function () { rej(t.error); }; t.onabort = function () { rej(t.error); };
      });
    });
  }
  const Store = {
    allDocs: function () { return tx('docs', 'readonly', function (s) { return s.getAll(); }).then(function (l) { return (l || []).sort(function (a, b) { return b.updated - a.updated; }); }); },
    getDoc: function (id) { return tx('docs', 'readonly', function (s) { return s.get(id); }); },
    putDoc: function (doc) { doc.updated = Date.now(); return tx('docs', 'readwrite', function (s) { return s.put(doc); }); },
    deleteDoc: function (doc) {
      const keys = [];
      (doc.pages || []).forEach(function (p) { keys.push(p.original, p.rendered); });
      return tx('docs', 'readwrite', function (s) { return s.delete(doc.id); }).then(function () {
        return tx('blobs', 'readwrite', function (s) { keys.forEach(function (k) { if (k) s.delete(k); }); });
      });
    },
    putBlob: function (key, blob) { return tx('blobs', 'readwrite', function (s) { return s.put(blob, key); }); },
    getBlob: function (key) { return tx('blobs', 'readonly', function (s) { return s.get(key); }); },
    deleteBlobs: function (keys) { return tx('blobs', 'readwrite', function (s) { keys.forEach(function (k) { if (k) s.delete(k); }); }); },
    persist: function () { try { if (navigator.storage && navigator.storage.persist) navigator.storage.persist(); } catch (e) {} }
  };
  root.Store = Store;
})(self);
