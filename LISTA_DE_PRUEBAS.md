# Lista de pruebas antes de cada versión

Cosas que ya funcionaron y no pueden dejar de funcionar. Las marcadas (auto) se comprueban aquí,
sin teléfono; las demás las prueba una persona en el teléfono.

## Cámara y bordes
- [ ] Hoja sobre mesa: marco sobre la hoja, captura automática.
- [ ] Piso de baldosas / cuadro / pantalla: aparece un marco sobre un rectángulo.
- [ ] Recibo largo, cédula, libro abierto: marco correcto.
- [ ] Girar el teléfono con la cámara abierta: el marco se vuelve a detectar (no queda descuadrado).
- [ ] Modo QR: lee un código. Modo lote: varias páginas seguidas.

## Editor y guardado
- [ ] Filtros, «Aplicar a todas», Blanco real, deshacer/rehacer.
- [ ] Girar el teléfono en el editor, Recortar, Borrar a mano y Anotar: no se pierde nada.
- [ ] Guardar con copia fuera de la app: aviso con el lugar exacto; el archivo aparece ahí.
- [ ] Guardar en Borradores y volver a abrirlo.
- [ ] Letra pequeña nítida (comparar con la versión anterior).

## Lógica comprobada sin teléfono (auto)
- [ ] `tools/pruebas_region/`: test.py, test_strips.py, quality.py y Check.kt.
- [ ] Compilan la versión de pruebas y la firmada (mismo código, sin R8).
- [ ] Revisión del orden de arranque y de botones sin conectar.
