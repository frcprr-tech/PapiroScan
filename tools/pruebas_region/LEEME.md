# Pruebas de la lectura por zona (sin teléfono)

Comprueban con imágenes sintéticas (nunca fotos reales) la lógica de `RegionMath.kt` y de
`ImageUtils.loadDocumentRegion`.

- `python3 test.py` — el recorte en el archivo crudo, enderezado según EXIF (0/90/180/270), es
  exactamente la zona del documento; el cuadrilátero remapeado vuelve a sus coordenadas originales.
- `python3 test_strips.py` — simula el ciclo de Kotlin (franjas de 512 filas, solape, inSampleSize,
  escalado bilineal y giro con matriz) en fotos de 50 MP: sin costuras ni desplazamientos.
- `python3 quality.py` — compara la página final antes (foto completa a 4096 px) y ahora (zona a
  resolución completa): tamaño, proporción real de la hoja y fidelidad.
- `Check.kt` — se compila junto con `RegionMath.kt` con el compilador de Kotlin y debe imprimir los
  mismos rectángulos que `test.py`.

Requiere: python3, numpy, opencv-python.
