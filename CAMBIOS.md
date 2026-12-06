# Cambios — versión 1.2.0 (6 dic 2026)

## Compartir, por fin a la vista
- **Botón Compartir** en cada documento (antes «Exportar»): PDF, **PDF ligero** (para WhatsApp y
  correo), imágenes JPG o **solo el texto**. Luego Android muestra todas tus apps: WhatsApp, Gmail,
  Outlook, Yahoo, Bluetooth, Quick Share, Drive, OneDrive, Telegram…
- **Guardar copia en el teléfono** pasa a un ícono de descarga arriba, separado de Compartir.
- **Biblioteca:** cada documento tiene su ícono de compartir. Con un **toque largo** seleccionas
  varios y los compartes juntos.

## Cámara más pro
- **Resolución completa del sensor:** muchos teléfonos de 50/64 MP entregaban fotos de 12 MP; ahora
  se pide la resolución real. Junto al zoom ves los megapíxeles de tus fotos. Si con poca luz notas
  grano, apágalo en Ajustes › «Resolución completa del sensor». Si el teléfono no la admite, la app
  usa sola la máxima normal (la cámara nunca queda en negro).
- **Zoom:** pellizca con dos dedos o toca 1× / 2× / 3×.
- **Brillo:** ícono ± con una barra para aclarar u oscurecer.
- Calidad JPEG de la foto original: 97 (antes 95).
- **Se quitó el modo ráfaga.** Escanear varias páginas seguidas sigue igual.

## Quitar sombras, rehecho
- Quita **sombras duras** (la del celular o la mano) sin dejar la franja oscura del borde.
- **No aclara fotos, logos ni bloques oscuros** impresos (antes los «lavaba»).
- Suaviza el grano donde la sombra era muy profunda.
- Probado con documentos sintéticos (`tools/pruebas_sombras`): en sombra dura, el error en el
  borde baja de 56,6 a 15,2 y la variación del papel de 21,4 a 5,6.

## Cambios de comportamiento (para que no te sorprendan)
- «Exportar» ahora se llama **Compartir**; guardar copia está en el ícono de descarga.
- Las fotos pueden pesar más y tardar un poco más en dispararse (resolución completa).
- El resultado de «Quitar sombras» cambia: el papel queda más parejo y las imágenes impresas
  conservan su oscuridad real.

---

# Cambios — versión 1.1.3 (30 nov 2026)

- Ícono: el destello ahora también es azul. Todo lo del escáner (haz, esquinas, borde y destello)
  queda en azul; el papiro conserva sus tonos pergamino.
- Sin otros cambios de funcionamiento.

---

# Cambios — versión 1.1.2 (30 nov 2026)

- Ícono: las esquinas de detección y el borde de la hoja ahora son azules, como el haz.
- Sin otros cambios de funcionamiento.

---

# Cambios — versión 1.1.1 (30 nov 2026)

- Ícono: el haz de escaneo ahora es azul (antes dorado).
- Sin otros cambios de funcionamiento.

---

# Cambios — versión 1.1.0 (30 nov 2026)

## PrismaScan ahora se llama PapiroScan
- **Nombre nuevo:** ya existían otros programas llamados «PrismaScan», así que la app tiene nombre
  propio: **PapiroScan**. Nuevo ícono: un papiro que, al pasar el haz, se vuelve hoja digital.
- **Identificador y firma nuevos** (`io.github.frcprrtech.papiroscan`). Android la trata como una app
  distinta: PapiroScan se instala **junto** a PrismaScan, no encima.
- **Cómo pasar tus documentos:** en PrismaScan, Ajustes › Respaldo › **Exportar**. Luego,
  en PapiroScan, Ajustes › Respaldo › **Restaurar** con ese archivo y su contraseña. Se recuperan
  documentos, páginas, firmas y anotaciones. Cuando verifiques que todo está, desinstala PrismaScan.
- Las actualizaciones llegan ahora desde github.com/frcprr-tech/PapiroScan.
- Los documentos de la Carpeta Segura también vuelven (protegidos). El PIN, la huella y los ajustes
  no viajan en el respaldo: configúralos de nuevo en PapiroScan.
- El código de recuperación ahora empieza por PAPIRO-.
- Sin otros cambios de funcionamiento respecto a la 1.0.7.

---

# Cambios — versión 1.0.7 (30 nov 2026)

- Primera versión publicada en GitHub (con el nombre anterior, PrismaScan).
- Desde esta versión la app avisa sola cuando hay una actualización (Ajustes › Acerca de).
- Sin otros cambios de funcionamiento respecto a la 1.0.6.

---

# Cambios — versión 1.0.6 (30 nov 2026)

## Lista para publicarse en GitHub
- **Actualizaciones automáticas:** la app revisa una vez al día si hay una versión nueva en la
  página del proyecto. Si la hay, muestra las novedades y un botón «Actualizar»: la descarga,
  comprueba que venga firmada con la misma clave que tu app y abre el instalador. No se pierde
  nada. Nunca se conecta en Modo sin conexión, y se puede apagar.
- **Acerca de** (Ajustes): versión instalada, historial de cambios, «Buscar actualizaciones»,
  licencia y créditos.
- **Novedades:** la primera vez que abres una versión nueva, la app te muestra qué cambió.
- **Botón en ajustes rápidos** («Escanear»), para abrir la cámara desde el panel de arriba.
- El proyecto incluye la licencia (Apache 2.0), la página de presentación (README) y la
  publicación automática: al subir una etiqueta de versión, GitHub compila, firma y publica.

---

# Cambios — versión 1.0.5 (30 nov 2026)

- Arreglado: la cámara ya no reconocía rectángulos que no son papel (baldosas, cuadros, pantallas).
  Desde 1.0.0, si la red neuronal no veía «documento», se exigía un rectángulo casi perfecto (umbral
  0.85) para no poner marcos en fotos sin documento. Eso quitó algo que antes funcionaba. Vuelve el
  umbral de siempre (0.42); la red sigue mejorando los bordes cuando sí ve un documento.
- Nombre automático: las opciones ahora se muestran como quedaría el nombre («Factura EPM
  2026-11-30») en vez de etiquetas entre llaves. Para armar uno propio está «Personalizado…», con
  botones Tipo, Empresa, Fecha, Mes, Año, Hora. Se quitó el guion bajo de «Tipo Mes».
- Nueva `LISTA_DE_PRUEBAS.md`: lo que debe seguir funcionando en cada versión.

---

# Cambios — versión 1.0.4 (30 nov 2026)

## Más nitidez: la hoja se lee a resolución completa
- Antes se reducía la foto entera a 4096 px y luego se enderezaba la hoja: si la hoja ocupaba un
  tercio de la foto, la página quedaba con un tercio de los píxeles que el sensor sí capturó.
- Ahora se lee de la foto SOLO la zona del documento, a resolución completa, por franjas (nunca la
  foto entera en memoria). Con una foto de 50 MP (pruebas sintéticas):
  - Hoja que ocupa un tercio de la foto: página de 1414×1667 → 2818×3322 px (4 veces más píxeles).
  - Plano que ocupa el 60 %: 2523×2684 → 3200×3889 px.
  - Hoja que llena la foto: mismo tamaño, algo más fiel.
- La proporción real de la hoja se sigue calculando sobre la foto completa: sale idéntica.
- Aplica al guardar y al anotar. La vista previa del editor sigue rápida (foto reducida).
- Si algo impide leer por zona (formato raro, foto espejada), se usa automáticamente el método anterior.
- Las pruebas quedaron en `tools/pruebas_region/` para repetirlas en cada versión.

---

# Cambios — versión 1.0.3 (30 nov 2026)

- Arreglado: en 1.0.2 los escaneos salían con menos detalle. Al limitar la cámara a 12 MP, en
  teléfonos cuyo sensor no ofrece justo 4000×3000 la app bajaba a la siguiente resolución menor
  (en algunos, 8 MP o menos). Ahora vuelve a usar la resolución máxima del sensor, como antes.
- La memoria sigue protegida: al procesar, una foto de 50 MP se abre ya reducida a la medida final
  desde el decodificador (unos 50 MB en vez de 200 MB). La calidad de la página es la misma de antes.
- Nuevo en Ajustes: «Fotos en máxima resolución» (activado). Si lo apagas, las fotos son de
  ~12 MP (la mayor del sensor que no pase de 13 MP, nunca una menor): más rápidas y livianas.

---

# Cambios — versión 1.0.2 (30 nov 2026)

## La versión firmada ahora es idéntica a la de pruebas
- Se quitó el optimizador de código (R8) de la versión firmada. Era el que solo en esa versión
  reescribía partes de librerías (así nació el cierre de la cámara). Ahora ambas llevan exactamente
  el mismo código. La APK pesa unos 30 MB más.

## Escaneos que se perdían (plano grande, al girar el teléfono)
- La cámara tomaba fotos de hasta 50 MP. Cada una ocupaba ~200 MB en memoria al procesarla, y con
  un plano grande el sistema cerraba la app (sin aviso). Ahora la foto es de ~12 MP: la página final
  se guarda a 4096 px como máximo, así que no se pierde nitidez, y se usa 4 veces menos memoria.
- Las imágenes se abren sin descomprimirlas más de lo necesario (antes, hasta el doble de lo pedido).
- Si la app se cierra sola, al volver a abrirla el escaneo se retoma en el editor, tal como estaba,
  en vez de mandarse a Borradores. Un aviso dice el motivo del cierre.
- Nuevo registro de cierres y errores dentro de «Informar un problema», para saber con certeza qué
  pasó en cada teléfono.

## Guardado
- Un error al guardar ya no cierra la app: el escaneo sigue abierto y se puede reintentar.
- La copia fuera de la app avisa siempre dónde quedó (Galería › PapiroScan, o Archivos ›
  Documentos › PapiroScan) o que no se pudo crear. Antes, si fallaba, no decía nada.
- Si la copia falla a mitad, ya no queda un archivo vacío escondido.
- «Guardar en Borradores» solo dice «Guardado» si las fotos de verdad se copiaron. Antes podía
  decirlo aunque fallara la copia, y el borrador quedaba vacío.
- Los nombres de las copias conservan tildes y espacios.

## Cámara al girar
- Al girar el teléfono, el marco ajustado a mano quedaba en la orientación anterior y se descuadraba.
  Ahora se reinicia y el documento se vuelve a detectar en la nueva posición.

---

# Cambios — versión 1.0.1 (29 nov 2026)

- Arreglado: en la versión firmada (no en la de pruebas) la cámara se cerraba al abrir. La
  optimización del instalador borraba una pieza del lector de códigos QR (ML Kit), y la cámara lo
  creaba al abrir aunque no se usara. Ahora esa pieza se conserva, el lector se crea solo en modo
  QR y, si alguna vez fallara, la cámara sigue funcionando. Lo mismo protege el OCR de respaldo y
  la traducción.
- Unir capturas: nuevo selector «Imagen» o «PDF». En PDF puedes poner cada captura en su propia
  página (desde 1 sola foto) o unirlas; ya no depende de superar el límite de la imagen.

---

# Cambios — versión 1.0.0 (final, 29 nov 2026) — según lo que reportaron familiares y amigos

## Celular de lado: herramientas a los costados en toda la app
- Cámara: herramientas a la izquierda; modos, disparador y «Listo» a la derecha. El documento se ve
  completo, sin barras que lo tapen.
- Editor, Recortar, Curva libro y Borrar a mano: riel de íconos a un lado y panel al otro, la
  página en el centro.

## Zoom en todas las pantallas donde se edita la imagen
- Borrar a mano, Recortar y Curva libro: pellizco con dos dedos o barra de zoom (hasta 600 %), con
  minimapa. En Borrar a mano el pincel se afina con el zoom, para no borrar de más.

## Arreglos
- «Aplicar a todas» no hacía nada (el botón no estaba conectado y aun así decía «Aplicado»).
  Ahora copia el filtro o los ajustes a todas las páginas, y se deshace con un toque.
- Botón PDF de la pantalla principal: ahora muestra solo PDF.
- Unir capturas: sin límite. Si son muchas, el resultado se reparte en varias páginas continuas,
  cortando solo entre capturas (nunca a mitad de un renglón). Muestra el progreso.

## Funciones nuevas
- Lote continuo en la cámara: dispara página tras página sin salir, con contador en el botón. La
  app recuerda si lo dejaste activo.
- Nombre automático: plantilla configurable ({tipo} {empresa} {fecha}…). Al guardar se lee el
  texto (sin internet) para proponer, por ejemplo, «Recibo Éxito 2026-11-29».
- Respaldo automático semanal: cifrado, a tu carpeta o WebDAV, solo cargando y con batería
  suficiente (no gasta batería). La contraseña queda protegida en el almacén seguro del teléfono.
  Respeta el Modo sin conexión.
- Blanco real: papel blanco de verdad sin tocar los colores impresos.

## Detección y dedos (calibrado con 59 fotos nuevas, ya borradas)
- La red neuronal mira dos veces: primero la foto entera y luego un recorte alrededor del
  documento, con más detalle. Corrige casos en que el marco incluía parte del fondo (hoja pequeña
  sobre cobija, libro sostenido en la mano).
- Quitar dedos detecta pulgares que antes se escapaban (mano detrás del dedo, dedo cortado por el
  borde) y ya no confunde el papel rosado o rojo con piel.

---

# Cambios — versión 5 (alpha8, 26 nov 2026) — calibrada con 136 fotos reales

## Detección de bordes: ahora con una red neuronal + ajuste fino
- Se midió con las fotos reales (Motorola Edge 50 Fusion, Samsung A26 y otros), marcando a mano las
  esquinas correctas de 68 documentos. En los 31 casos en que la versión anterior fallaba, ahora 20
  quedan bien o casi bien (antes 4). En fotos sin documento (personas, televisores, objetos), los
  marcos falsos bajaron de 31 a 14 de 36.
- Cómo funciona: una red neuronal pequeña (1,9 MB, licencia MIT) mira la foto entera y dice cuál
  objeto es el documento (no un recuadro impreso, una tabla, la mesa o la mano). Después el ajuste
  clásico de bordes pone la precisión de 1-2 px. En la foto final la red mira 4 versiones de la
  imagen (normal, espejos y girada) y se queda con la mediana: esquinas más estables.
- Arreglados: libros abiertos que se cortaban en una página o incluían el fondo, hojas sostenidas en
  la mano, tarjetas y recibos sobre madera, carteles sobre pared blanca, hojas dentro de bolsas.
- Sigue fallando a veces: libros muy curvos o con la hoja fuera del cuadro y algunos objetos
  (cajas, termos). Ahí "Ajustar esquinas" sigue disponible.

## Quitar dedos: probado con dedos reales
- La yema rosada, la uña y la sombra del dedo ya se borran completas (antes quedaba una mancha
  rosada o gris, el "fantasma").
- Uñas pintadas (oscuras, con brillo) pegadas al dedo también se quitan.
- Dentro del área del dedo el relleno es total; solo el borde se difumina.
- Se comprobó en 12 documentos sin dedos (fotos de personas, pinturas, dibujos animados, carteles):
  no borró nada.
- Aún no detecta manos que solo se ven en el borde de portadas muy coloridas ni dedos con uñas
  largas que tapan casi todo; para eso está "Borrar a mano".

## Filtros: sin tinte azulado ni amarillento
- Magia Color y Nítido Color ahora quitan el tinte de la luz (LED azulado, bombillo cálido) usando
  el papel como referencia, antes de realzar colores (antes el realce lo exageraba).
- Los papeles de color de verdad (recibos amarillos, verdes) conservan su color.
- "Original" sigue siendo la foto tal cual.

---

# Cambios — versión 4 (alpha7, 25 nov 2026)

## Nunca perder trabajo: deshacer y rehacer en todas partes
- Editor de página: flechas Deshacer/Rehacer arriba. Cubren filtros, ajustes, giro, espejo, quitar
  dedos y sombras, borrar a mano, recorte, curva de libro y anotaciones. El historial sigue vivo al ir
  a Recortar o Anotar y volver. Los movimientos seguidos de un deslizador cuentan como un solo paso.
- Esquinas: deshacer/rehacer de cada movimiento, giro, "Completo" y "Auto".
- Curva de libro: deshacer/rehacer de nodos, deslizadores, Auto y Reiniciar.
- Firma: además de deshacer trazo, ahora rehacer.
- Anotar: poner una firma ya no borra lo demás (el panel de firma se abre encima, sin salir). El Lazo
  IA ya no "aplana" la página: se guarda aparte y se puede deshacer. Cualquier elemento se selecciona
  tocándolo, con la herramienta que sea.
- La app no se reinicia al cambiar tema oscuro/claro, tamaño de letra o densidad.
- La pestaña y la página donde estabas se conservan al volver; el OCR por lotes sigue aunque salgas.
- Volver de elegir un archivo o de compartir ya no bloquea la app (30 s de gracia).

## Datos más seguros
- El índice de la biblioteca se escribe de forma atómica, con candado (dos guardados a la vez ya no se
  pisan) y con copia de respaldo. Si el archivo se daña, se recupera de la copia; si ambas fallan, NO
  se reemplaza por una biblioteca vacía.
- Editar o borrar una firma guardada ya no cambia ni borra la firma de los documentos ya firmados.
- Respaldo: se arma por partes en disco (sirve para bibliotecas de varios GB sin quedarse sin
  memoria), cifrado por bloques autenticados (si el archivo se corta o se altera, se detecta). Ahora
  incluye firmas usadas y borrados del Lazo. Los respaldos anteriores se siguen pudiendo restaurar.
- Restaurar SUMA en vez de reemplazar: lo tuyo se conserva, se agregan los documentos del respaldo y,
  si uno está en ambos lados, queda el más reciente. Solo se aceptan archivos de las carpetas propias
  del respaldo; se prepara todo aparte y solo se aplica si se leyó completo.

## Carpeta Segura
- Tras 5 intentos fallidos de PIN, código o respuesta: espera de 30 s que se duplica cada vez (máx. 1 h).
  Cerrar la app no reinicia el contador.
- Cambiar o quitar el PIN, generar otro código y sacar respaldos ahora exige PIN o huella (antes,
  cualquiera con el teléfono en la mano podía cambiar el PIN y abrir la carpeta).
- Con la carpeta abierta no se permiten capturas de pantalla ni vista previa en Recientes.

## Nuevas funciones
- Firmar o rellenar un PDF que te enviaron, SIN convertirlo en foto: el texto sigue siendo texto y el
  peso casi no cambia. Firma, texto, marcas, sellos y ocultar datos.
- Unir, dividir/reordenar y girar PDF de cualquier origen (también conservan el texto).
- Recibir desde otras apps: Compartir → PapiroScan en WhatsApp, Galería, Gmail o Archivos; y "Abrir
  con" para PDF. Con un PDF pregunta si quieres firmarlo o convertirlo en páginas.
- Ocultar datos (Anotar → Forma → "Ocultar dato"): negro sólido; al cambiarlo se descarta el texto
  OCR que había debajo, así nada oculto sale en el PDF buscable, Word, TXT, etc.
- Leer en voz alta (⋮), con la voz del teléfono, sin internet.
- Recordatorio de pago (⋮): encuentra en la factura la fecha de vencimiento, el valor y la empresa, y
  abre el calendario con el evento listo. Probado con formatos 28/11/2026, "15 de diciembre de 2026"
  y 2026-12-03.
- Cédula a tamaño real (⋮): 85,6 × 54 mm exactos, frente y reverso en la misma hoja, o "Ampliada
  150 %" como piden muchos trámites.
- Sugerir nombre (✨ en Guardar): lee la primera página y propone nombre, carpeta y etiquetas.
- Consejos en vivo en la cámara: "Acércate", "Aléjate un poco", "Ponte más de frente", "Hay un
  reflejo" y "Pon la hoja sobre un fondo que contraste".
- Consejo de una sola vez al abrir por primera vez cada pantalla principal.
- Ajustes → "Informar un problema": arma un reporte técnico (sin documentos ni contraseñas) para
  mandarlo por WhatsApp o correo.

## Manual
- Nueva "Ruta pro: el escaneo perfecto en el caso más común", paso a paso.
- Nueva tabla "Si te pasa esto, haz esto".
- Secciones nuevas: firmar PDF, unir/dividir/girar, recibir desde otras apps; y todo lo nuevo de
  documento, Carpeta Segura y respaldo.

## Tamaño del APK
- Solo 64 bits (todos los teléfonos desde ~2017), librerías nativas comprimidas dentro del APK y sin
  tablas de criptografía que la app no usa. PaddleOCR/ONNX se conserva completo.

---

# Cambios — versión 3 (alpha6, 25 nov 2026)

## Quitar dedos, rehecho y medido
- Nuevo banco de pruebas: un pulgar real puesto en los 4 bordes de dos páginas, con piel clara, media
  y oscura, sombra de la mano y 5 tipos de luz (120 casos). Antes acertaba en el 51 % (0 % en piel
  oscura); ahora en el 92 % (clara 88 %, media 95 %, oscura 92 %), sin borrar figuras impresas.
- Cambios: la tinta se distingue por trazos finos (no por oscuridad, que confundía la piel oscura con
  texto); el área del dedo crece hasta cubrir uña, brillos y su sombra, pero solo con píxeles del
  mismo color y sin cruzar bordes de recuadros impresos.
- Nuevo "Borrar a mano" en el editor: pintas con el dedo lo que quieras quitar y se rellena con el
  papel. Deshacer, tamaño de pincel, y se puede volver a editar. Es el respaldo seguro para cualquier
  caso que el automático no resuelva.

## Botones con íconos
- Recorte: Completo y Auto como íconos con etiqueta corta; "Siguiente" es un botón redondo ✓.
- Editor: Guardar = ícono de disquete. Anotar, Curva de libro: ✓. Firmas: Nueva e Importar como
  íconos. Unir: Limpiar como ícono. Todos con nombre para TalkBack.

## Filtro elegido por el usuario
- Ya no se aplica Magia Color automáticamente: por defecto es Original.
- Ajustes → "Filtro al escanear": eliges el filtro para Documento y Cédula. Libro, Recibo y Pizarra
  conservan su filtro especializado.

## Manual
- Reescrito con todas las funciones y el flujo de trabajo (15 secciones).
- Se muestra al abrir la app hasta que marques "No volver a mostrar". Al cerrarlo, el botón (?) late
  tres veces y un aviso indica dónde quedó.

## Ícono
- Arte interior al 84 % (opción B aprobada): no se corta en íconos redondos, squircle ni cuadrados.

---

# Cambios — versión 2 (24 nov 2026)

## Captura automática al mantener el encuadre
- Si el documento detectado se mantiene quieto 3 s (o 2 s), la foto se toma sola, con sonido de
  obturador. Un anillo verde alrededor del botón muestra la cuenta y el aviso dice "No te muevas… 2".
- Antes de disparar enfoca el centro. No repite la misma página: para la siguiente hay que cambiar
  de hoja o mover el encuadre.
- Botón de reloj arriba a la derecha: 3 s → 2 s → apagado (se recuerda). El botón de captura manual
  sigue funcionando siempre.

## Quitar dedos (corregido con tus fotos)
- Fallaba con sombra de la mano (la zona sombreada se veía "rosada" y se mezclaba con el dedo) y con
  dedos muy iluminados o con luz cálida/fría. Ahora:
  1. Balance de blancos y exposición tomando el papel como referencia.
  2. Se aplanan las sombras del papel antes de buscar la piel.
  3. Nunca se pinta sobre texto impreso, aunque la máscara lo toque.
- Probado con tus dos fotos y 8 condiciones de luz simuladas (poca luz, ruido, lámpara cálida, LED frío,
  desenfoque, alta resolución). Las figuras impresas de color se conservan.

## Poca luz
- Se lee el ISO y el tiempo de exposición reales del sensor (la cámara compensa y la imagen se ve clara
  aunque haya poca luz). Tras 1,5 s con poca luz aparece "Poca luz · Toca para encender la linterna".

## Nitidez y resolución
- Foto a la resolución MÁXIMA del sensor (antes la elegía la cámara) y JPEG 95.
- El procesado trabaja hasta 4096 px (antes 3000) y guarda en JPEG 95.
- Los PDF guardaban las páginas a 1800-2400 px: ahora ~300 ppp (3508 px) en JPEG 92.
- El "PDF Multipágina" usaba el generador de Android, que guarda las imágenes SIN compresión (archivos
  enormes) y además más pequeñas. Ahora usa PDFBox: más nítido y mucho más liviano.

## Reducir peso de PDF
- Herramientas → "Reducir peso de un PDF": cualquier PDF del teléfono (de la app o externo).
- Documento → menú ⋮ → "PDF con peso máximo…".
- Dos modos: escribir el peso máximo en MB (o 0,5 / 1 / 2 / 5 / 10 MB) y la app busca la MEJOR calidad
  que quepa; o una barra de calidad de 10 niveles (300 ppp … 75 ppp).
- El texto real del PDF no se toca (sigue nítido y buscable); solo se recomprimen las imágenes. Si ya
  pesa menos de lo pedido, se entrega idéntico. Compartir o guardar en Documentos/PapiroScan.

## Batería
- El análisis de la cámara usa 640×480 (antes podía usar la resolución de la vista previa) y baja a
  ~4 análisis/s cuando no hay documento a la vista (~7/s con documento).
- El widget ya no despierta el teléfono cada 30 min; se actualiza solo cuando cambia el número de
  documentos.
- Sin servicios en segundo plano, sin alarmas, sin wakelocks, sin animaciones infinitas (revisado).

## Qué probar
1. Tableta/celular: encuadra y no toques nada → foto a los 3 s. Cambia de hoja (modo lote) → otra foto.
2. Repite tus dos fotos con el pulgar (derecha e izquierda) → "Quitar dedos".
3. Habitación con poca luz → aparece la sugerencia de linterna.
4. Comparte un documento como PDF: compara nitidez y peso con la versión anterior.
5. Reducir peso: un PDF de 10 MB a 2 MB; un PDF de solo texto (no debe cambiar).

---

# Cambios de esta versión

## Detección de bordes (`core/cv/DocumentCornerDetector.kt`, reescrito)
- Genera candidatos con 5 métodos (papel claro, papel relativo a la luz local, documento de color,
  bordes y gradiente de color) y elige con una puntuación que exige bordes reales en los 4 lados,
  contraste dentro/fuera y prefiere la hoja exterior antes que recuadros impresos.
- Ajuste fino de cada lado: busca el borde con la polaridad correcta (papel vs. fondo), ignora la piel,
  ajusta rectas con RANSAC e interseca. En fotos se repite a ~1400 px: precisión de 1-2 px.
- Al tomar la foto ya no se usa el marco de la vista previa (baja resolución y, en Samsung, con un
  encuadre distinto al de la foto): se detecta de nuevo sobre la foto real.

## Quitar dedos y Quitar sombras (`core/cv/DocumentProcessor.kt`)
- "Quitar dedos" ya no usa un rango fijo de color piel (borraba dibujos de color y no veía dedos
  muy iluminados) ni cambia el brillo. Mide la piel respecto al tono del papel de esa foto y solo
  acepta regiones que entran desde el borde, redondeadas, con volumen y sin trazos impresos.
- "Quitar sombras" es un botón aparte en el editor: aplana la luz canal por canal y conserva colores.

## PDF importados (`core/data/DocumentRepository.kt`)
- Cada página de un PDF se toma completa (sin detectar bordes, filtro Original) y va directo al editor.

## Borradores (`PapiroScanApp.kt`, `DraftSessionStore.kt`, `CameraScreen.kt`)
- La pestaña Borradores existía pero no estaba conectada. Ahora:
  - Si la app se cierra con un escaneo sin guardar, al abrirla queda en Borradores (aviso incluido).
  - Al salir del editor sin guardar aparece "Guardar en Borradores / Descartar / Seguir".
  - Continuar un borrador y guardarlo como documento lo quita de Borradores.
- Capturas y sesión en curso pasan a `filesDir` (Android puede vaciar la caché).
- Limpieza al arrancar: capturas huérfanas, copias descifradas de la Carpeta Segura y exportaciones
  de más de un día.

## Girar en el recorte (`features/editor/CropScreen.kt`, `ImageUtils.kt`)
- Las esquinas se guardaban en coordenadas de la imagen girada pero se aplicaban a la foto sin girar:
  al girar y confirmar, el recorte salía descuadrado. Ahora se convierten correctamente.
- Se añaden las orientaciones EXIF TRANSPOSE/TRANSVERSE.

## Papelera (`DocumentRepository.kt`, `DocumentDetailScreen.kt`, `HomeScreen.kt`)
- El botón "Borrar" de la vista de documento borraba para siempre (y el documento entero si tenía una
  sola página). Ahora todo va a la Papelera; una página suelta va como documento aparte "· pág. N".
- Los documentos de la Carpeta Segura que se borran aparecen en la Papelera cuando está desbloqueada
  (antes desaparecían de todas las pestañas).

## Compilación
- Firma de la versión release con `keystore.properties` (ver `FIRMA.md`) y `.gitignore`.
- Reglas de ProGuard para ONNX Runtime y PDFBox.

## Qué probar en el teléfono
1. Factura sobre el sofá, hoja sobre mesa clara, cédula sobre mesa oscura: las esquinas deben quedar
   en su sitio sin ajustar.
2. Hoja sostenida con el pulgar → editor → "Quitar dedos": desaparece el dedo y los dibujos de color
   del borde siguen ahí.
3. Foto con sombra de la mano → "Quitar sombras".
4. Importar un PDF de varias páginas → todas completas en el editor.
5. Escanear, cerrar la app desde recientes, abrir → aviso y el escaneo en Borradores.
6. En el Samsung: Recortar → girar → Siguiente → el recorte coincide.
7. Borrar un documento de una página y una página de uno de varias → ambos en la Papelera y restaurables.
