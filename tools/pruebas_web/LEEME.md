# Pruebas de la app web (iPhone)

Todo con fotos **sintéticas** generadas aquí (nunca fotos reales).

1. `python3 mkphotos.py` — crea 4 fotos de una factura en perspectiva sobre madera, gris y mesa
   clara, con sombras suave, dura y mixta (`fotoN.raw` / `fotoN.jpg` y `casos.json` con las
   esquinas reales).
2. `node run.js ../../web/js/imgproc.js` — detección (error en píxeles frente a las esquinas reales),
   enderezado y filtros, con tiempos.
3. `node pdftest.js ../../web/js/pdfwriter.js` — PDF de prueba; revisar con `qpdf --check prueba.pdf`.
4. `ffmpeg -loop 1 -i foto0.jpg -vf "scale=960:1280,format=yuv420p" -t 6 -r 10 cam.y4m` y luego
   `python3 e2e.py` — recorre la app en Chrome sin pantalla con esa «cámara»: captura automática,
   filtros, deshacer, esquinas, compartir PDF e importar de la galería. Guarda capturas en `e2e/`.

Resultados de referencia (1.0.0): esquinas a 2-3 px de las reales en fotos de 3024×4032 (madera,
mesa clara); la sombra dura extrema sobre fondo gris (foto1) necesita ajuste manual.
