# PapiroScan

**Escáner de documentos para Android, libre y gratuito.** Sin publicidad, sin suscripciones, sin
cuentas. Todo se procesa en tu teléfono: tus documentos no salen de él a menos que tú los compartas.

> Capturas de pantalla: próximamente en [`docs/capturas`](docs/capturas).

## Descargar e instalar

1. Entra a **[Releases](../../releases/latest)** y descarga `PapiroScan-X.Y.Z.apk` desde el teléfono.
2. Ábrela. Android te pedirá permitir «Instalar apps desconocidas» para tu navegador o tu gestor de
   archivos: acéptalo (solo esta vez).
3. Listo. **Las actualizaciones llegan solas:** cuando haya una versión nueva, la app te avisa y la
   instala con un toque, sin perder nada. (Se puede desactivar en Ajustes › Acerca de.)

Requiere Android 8.0 o más reciente, de 64 bits (casi todos los teléfonos desde 2017).

> `PapiroScan-X.Y.Z-debug.apk` es la versión de pruebas: se instala como una app aparte.

## iPhone: PapiroScan Web

Abre **https://frcprr-tech.github.io/PapiroScan/** en **Safari**, toca **Compartir** y luego
**«Agregar a pantalla de inicio»**. Queda como una app más: funciona sin internet, se actualiza sola
y no necesita cuenta de Apple.

Qué hace: escanear con detección automática de la hoja (y captura automática), Foto HD con la
cámara del iPhone, importar de la galería, ajustar esquinas con lupa, filtros (Mejorado, Sin
sombras, Grises, B/N nítido), girar, varias páginas, deshacer/rehacer y compartir como PDF,
PDF ligero o imágenes (WhatsApp, Correo, AirDrop, Archivos, Drive…).

Los documentos se guardan solo en el iPhone. Si se borra la app de la pantalla de inicio, se
borran también: compártelos antes. El código está en `web/` (JavaScript sin librerías externas).

**¿Venías de PrismaScan?** Es la misma app con nombre nuevo. En PrismaScan usa Ajustes › Respaldo ›
**Exportar**; luego, en PapiroScan, **Restaurar** con ese archivo. Después puedes desinstalar
PrismaScan.

## Qué hace

**Escanear**
- Bordes automáticos con red neuronal + ajuste fino clásico; captura automática al quedarse quieto.
- Modos: Documento, Cédula/ID (frente y reverso en una hoja), Libro (páginas curvas), Recibo,
  Pizarra, QR y códigos de barras. Lote continuo para muchas páginas seguidas.
- Consejos en vivo (acércate, reflejo, poca luz), linterna, cuadrícula, celular de lado.
- Fotos a la resolución máxima del sensor; la hoja se lee a resolución completa.

**Editar**
- Filtros a elección (color, blanco y negro, grises, recibo, pizarra…), Blanco real, quitar dedos
  y sombras, curva de libro, recortar, girar, borrar a mano y anotar; deshacer y rehacer en todo.
- Zoom en todas las pantallas de edición.

**Documentos y PDF**
- Exportar a PDF, PDF compacto, PDF buscable (OCR), PDF/A, PDF con contraseña, JPG, PNG, WEBP,
  Word, Excel, PowerPoint, RTF, TXT y CSV.
- Reducir el peso de cualquier PDF a un tamaño máximo; firmar y rellenar PDF; unir, dividir y girar.
- Unir capturas sin límite (como imagen o como PDF).
- OCR sin internet (PaddleOCR), traducción sin conexión, lectura en voz alta.
- Nombre automático (tipo, empresa, fecha), recordatorio de pago desde una factura, cédula a tamaño
  real para imprimir, ocultar datos sensibles de verdad.

**Privacidad y respaldo**
- Carpeta Segura cifrada con PIN, huella o rostro; bloqueo de la app.
- Respaldo cifrado con contraseña (manual o semanal automático) a una carpeta o a WebDAV.
- Modo sin conexión: la app no usa internet para nada.

## Compilar desde el código

Requisitos: JDK 17 o más reciente y el SDK de Android (plataforma 37).

```bash
./gradlew assembleDebug      # versión de pruebas, firmada con la clave de prueba
./gradlew assembleRelease    # versión final: necesita keystore.properties (ver FIRMA.md)
```

Las claves de firma **nunca** se suben a este repositorio (ver `.gitignore` y `FIRMA.md`).

## Publicar una versión nueva (para quien mantiene el proyecto)

1. Subir `versionCode` y `versionName` en `app/build.gradle.kts`.
2. Escribir las novedades al inicio de `CAMBIOS.md` (son las que verá la gente al actualizar).
3. Revisar `LISTA_DE_PRUEBAS.md`.
4. Subir el código a la rama `main`.

Al llegar a `main` una versión que aún no está publicada, GitHub Actions
(`.github/workflows/publicar.yml`) compila, firma con las claves guardadas como secretos del
repositorio y publica las APK en Releases. Las apps instaladas lo detectan solas.

## Licencia

PapiroScan se distribuye bajo la [licencia Apache 2.0](LICENSE).

Usa: OpenCV (Apache 2.0), PDFBox-Android (Apache 2.0), ONNX Runtime (MIT), modelos PaddleOCR
(Apache 2.0), DocCornerNet de scanic-ml (MIT), AndroidX, Jetpack Compose y Material Components
(Apache 2.0), kotlinx.serialization (Apache 2.0). También usa **Google ML Kit** (gratuito pero **no**
de código abierto) para QR, detección de idioma, traducción y OCR de respaldo; funciona dentro del
teléfono.
