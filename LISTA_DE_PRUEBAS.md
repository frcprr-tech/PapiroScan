# Lista de pruebas antes de cada versión

Cosas que ya funcionaron y no pueden dejar de funcionar. Las marcadas (auto) se comprueban aquí,
sin teléfono; las demás las prueba una persona en el teléfono.

## Cámara y bordes
- [ ] Hoja sobre mesa: marco sobre la hoja, captura automática.
- [ ] Piso de baldosas / cuadro / pantalla: aparece un marco sobre un rectángulo.
- [ ] Recibo largo, cédula, libro abierto: marco correcto.
- [ ] Girar el teléfono con la cámara abierta: el marco se vuelve a detectar (no queda descuadrado).
- [ ] Modo QR: lee un código. Varias páginas seguidas sin salir de la cámara.
- [ ] Zoom: pellizcar y botones 1×/2×/3×; el marco sigue sobre el documento con zoom.
- [ ] Brillo (±): la barra aclara/oscurece; tocar el número vuelve a 0.
- [ ] Megapíxeles junto al zoom: con «Resolución completa» encendida, igual o mayor que antes; la cámara nunca queda en negro.

## Editor y guardado
- [ ] Filtros, «Aplicar a todas», Blanco real, deshacer/rehacer.
- [ ] Girar el teléfono en el editor, Recortar, Borrar a mano y Anotar: no se pierde nada.
- [ ] Guardar con copia fuera de la app: aviso con el lugar exacto; el archivo aparece ahí.
- [ ] Guardar en Borradores y volver a abrirlo.
- [ ] Letra pequeña nítida (comparar con la versión anterior).
- [ ] Quitar sombras con sombra del celular: sin franja en el borde; fotos y logos impresos no se aclaran.

## Compartir
- [ ] Documento › Compartir: PDF, PDF ligero, JPG, solo texto y otros formatos abren el menú de Android (WhatsApp, correo, Bluetooth, Drive).
- [ ] Ícono de descarga (arriba): guarda copia en Galería / Documents.
- [ ] Biblioteca: ícono de compartir en cada documento; toque largo para varios y «Compartir».

## Lógica comprobada sin teléfono (auto)
- [ ] `tools/pruebas_region/`: test.py, test_strips.py, quality.py y Check.kt.
- [ ] `tools/pruebas_sombras/`: eval.py y tune.py (el nuevo método mejora al anterior en las tres sombras).
- [ ] Compilan la versión de pruebas y la firmada (mismo código, sin R8).
- [ ] Revisión del orden de arranque y de botones sin conectar.
