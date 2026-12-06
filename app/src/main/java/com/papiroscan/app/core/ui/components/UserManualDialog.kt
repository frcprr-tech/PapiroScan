package com.papiroscan.app.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.clickable
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private data class ManualSection(val title: String, val body: String)

private val ManualSections = listOf(
    ManualSection(
        title = "Bienvenido a PapiroScan",
        body = "PapiroScan convierte la cámara de tu teléfono o tableta en un escáner profesional. Todas las funciones están incluidas: sin suscripciones, sin anuncios y sin cuentas. Todo se procesa en tu dispositivo; nada sale de él salvo que tú lo compartas o sincronices.\n" +
            "Este manual se puede abrir cuando quieras desde el ícono (?) arriba en la pantalla principal o en Ajustes."
    ),
    ManualSection(
        title = "1. Flujo de trabajo en 4 pasos",
        body = "① Escanear: toca el botón de cámara, apunta al documento y deja que la app encuentre los bordes (marco verde).\n" +
            "② Ajustar: revisa las esquinas y aplica, si quieres, filtros, Quitar dedos, Quitar sombras, Rotar, etc.\n" +
            "③ Guardar: ponle nombre, carpeta y etiquetas. Queda en tu Biblioteca.\n" +
            "④ Compartir: botón Compartir → PDF, PDF ligero, imágenes o solo el texto, y luego eliges WhatsApp, correo, Bluetooth, Drive, etc. Para guardar una copia en el teléfono, usa el ícono de descarga (arriba).\n" +
            "Si sales sin guardar, el escaneo no se pierde: queda en la pestaña Borradores."
    ),
    ManualSection(
        title = "★ Ruta pro: el escaneo perfecto en el caso más común",
        body = "Para una hoja impresa (factura, contrato, formulario) con luz normal de casa u oficina:\n" +
            "1. Pon la hoja sobre una mesa oscura o de madera (no sobre una sábana blanca). Aléjala de lámparas que reflejen.\n" +
            "2. Abre la cámara en modo Documento. Sostén el teléfono paralelo a la hoja, a unos 30-40 cm, sin tapar la luz con tu cuerpo.\n" +
            "3. Sigue los consejos que aparecen arriba («Acércate», «Ponte más de frente», «Hay un reflejo») hasta que el marco esté verde.\n" +
            "4. Quédate quieto: se dispara solo. No sostengas la hoja con la mano; si tienes que hacerlo, sujétala por el borde.\n" +
            "5. En Esquinas, revisa que los 4 puntos estén justo en las puntas del papel (usa la lupa). Toca ✓.\n" +
            "6. En el editor, prueba Nítido Color (con color) o Nítido B/N (solo texto). Si quedó un dedo: Quitar dedos; si queda algo: Borrar a mano. Si hay sombra: Quitar sombras.\n" +
            "7. Guarda con un nombre claro. Para enviarlo: Compartir → PDF (o PDF ligero para WhatsApp y correo). Si la plataforma pone un límite exacto: ⋮ → PDF con peso máximo.\n" +
            "8. Si necesitas que se pueda buscar o copiar el texto: Compartir → Otros formatos → PDF buscable."
    ),
    ManualSection(
        title = "2. Escanear con la cámara",
        body = "• Modos (barra inferior): Documento, Cédula/ID (frente y reverso en una sola hoja), Libro (páginas curvas), Recibo, Pizarra y QR/Barras.\n" +
            "• Marco automático: la app busca los bordes del documento. Cuando el marco se pone verde, la foto saldrá bien recortada.\n" +
            "• Captura automática: si mantienes el documento quieto, la foto se toma sola. Un anillo verde alrededor del botón muestra la cuenta regresiva («No te muevas… 2»). Con el ícono de reloj (arriba) eliges 3 s, 2 s o apagado. Ideal para tabletas grandes o para usar una sola mano. El botón de captura manual funciona siempre.\n" +
            "• Varias páginas: captura una tras otra sin salir de la cámara; el contador azul muestra cuántas llevas. Tócalo (o «Listo») para revisarlas.\n" +
            "• Celular de lado: los botones pasan a los costados (a la izquierda las herramientas, a la derecha los modos y el disparador) para que el documento se vea completo.\n" +
            "• Poca luz: si falta luz, aparece «Toca para encender la linterna». También puedes usar el botón de linterna.\n" +
            "• Consejos en vivo: arriba aparece qué corregir: «Acércate», «Aléjate un poco», «Ponte más de frente», «Hay un reflejo» o «Pon la hoja sobre un fondo que contraste».\n" +
            "• Enfocar: toca la pantalla donde quieras enfocar. La cuadrícula ayuda a alinear.\n" +
            "• Zoom: pellizca con dos dedos o toca 1× / 2× / 3× (encima de los modos). Sirve para documentos pequeños o lejanos sin acercar el celular; la detección del marco sigue funcionando.\n" +
            "• Brillo: el ícono ± abre una barra para aclarar u oscurecer la foto (útil con papel muy blanco o con poca luz). Toca el número para volver a 0.\n" +
            "• Resolución: junto al zoom ves los megapíxeles reales de la foto. En Ajustes puedes usar la resolución completa del sensor (50 MP o más en los teléfonos que la tienen).\n" +
            "• Marco manual: dibuja el marco con el dedo si no detecta bien el documento; toca «Toca para Auto» para volver.\n" +
            "• Importar: desde la galería o un PDF (el botón PDF de la pantalla principal muestra solo los PDF del teléfono). Cada página de un PDF se toma completa, sin recortes."
    ),
    ManualSection(
        title = "3. Ajustar esquinas",
        body = "• Arrastra los puntos azules hasta las esquinas del papel; aparece una lupa para mayor precisión.\n" +
            "• Auto (varita): vuelve a detectar los bordes.\n" +
            "• Completo (marco): usa la imagen entera, sin recorte.\n" +
            "• Girar: rota la página 90°; las esquinas se conservan.\n" +
            "• Deshacer / Rehacer (arriba): cada movimiento de esquina o giro se puede deshacer.\n" +
            "• Siguiente (botón redondo ✓): continúa al editor.\n" +
            "• Zoom: pellizca con dos dedos o usa la barra de zoom (ícono de lupa) para acercarte; un dedo sigue moviendo las esquinas."
    ),
    ManualSection(
        title = "4. Editor: revisar el escaneo",
        body = "Filtros (elige tú; por defecto se usa Original, sin cambios):\n" +
            "• Original: tal cual la foto.  • Magia Color: colores vivos y fondo blanco.  • Nítido Color: texto más definido conservando el color.  • Nítido B/N: blanco y negro limpio para texto.  • Blanco/Negro: máximo contraste.  • Grises HD.  • Recibo: para papel térmico desvanecido.  • Pizarra HD: elimina reflejos y fondo.  • Restaurar: documentos viejos o amarillentos.\n" +
            "Herramientas:\n" +
            "• Recortar: vuelve a ajustar las esquinas.  • Rotar y Espejo.  • Enderezar: corrige la inclinación del texto.\n" +
            "• Curva libro: aplana las páginas curvas de un libro.\n" +
            "• Quitar dedos: detecta y borra los dedos que sostienen la hoja, sin tocar el texto ni los dibujos impresos.\n" +
            "• Quitar sombras: deja el papel blanco y parejo, conservando los colores. Quita también sombras duras (la del celular o la mano) sin dejar franjas, y no aclara fotos, logos ni bloques oscuros impresos.\n" +
            "• Borrar a mano: pinta con el dedo cualquier cosa que quieras quitar (un dedo, una mancha, una grapa) y se rellena con el papel. Puedes deshacer, cambiar el tamaño del pincel y volver a editarlo después.\n" +
            "• Anotar: lápiz, resaltador, borrador, Lazo IA (rodea un objeto para borrarlo o extraerlo), texto con 5 tipografías, flechas, formas, sellos, firmas y marca de agua.\n" +
            "• Blanco real: deja el papel blanco de verdad (quita el tinte amarillo o azul de la luz) sin tocar los colores de lo impreso. Se activa y desactiva con el mismo botón.\n" +
            "• Ajustes: brillo, contraste, saturación y nitidez; «Restablecer» vuelve a los valores originales.\n" +
            "• Aplicar a todas: copia el filtro, o los ajustes (brillo, contraste, saturación, nitidez, dedos, sombras y Blanco real), a todas las páginas del escaneo. No copia giros ni borrados, que son de cada página. Se deshace con un solo toque.\n" +
            "• Zoom: en Borrar a mano, Recortar y Curva libro puedes acercarte pellizcando con dos dedos o con la barra de zoom. Con zoom el pincel se vuelve más fino, para borrar con precisión.\n" +
            "• Celular de lado: las herramientas pasan a los costados y la página queda en el centro.\n" +
            "• (+) agrega más páginas; la papelera descarta la página actual.\n" +
            "• Guardar (ícono de disquete, arriba a la derecha): nombre, carpeta y etiquetas; como Documento o como Imagen. El nombre se propone solo según tu plantilla (por ejemplo «Recibo Éxito 2026-11-29»), leyendo el texto del documento; puedes cambiarlo.\n" +
            "• Acerca de: versión instalada, novedades, licencia y créditos. Si la app se publicó en GitHub, avisa de las versiones nuevas una vez al día (nunca en Modo sin conexión) y se actualiza con un toque, sin perder nada. Antes de instalar, la app comprueba que la actualización venga firmada con la misma clave; la primera vez Android pide permitir que PapiroScan instale apps.\n" +
            "• Botón en ajustes rápidos: desliza dos veces desde arriba, toca el lápiz (editar) y arrastra «Escanear» al panel. Abre la cámara al instante.\n" +
            "• Fotos en máxima resolución (Ajustes, activado): la cámara usa todo el sensor para que la letra pequeña y los planos salgan nítidos. Apágalo si prefieres fotos más livianas (~12 MP).\n" +
            "• Copia fuera de la app: si la marcas, se guarda una copia visible. Las imágenes quedan en la Galería, álbum «PapiroScan» (carpeta Pictures/PapiroScan); los PDF y documentos en Archivos › Documentos › PapiroScan (carpeta Documents/PapiroScan). Al terminar, un aviso dice dónde quedó o si no se pudo.\n" +
            "• Deshacer y Rehacer (flechas arriba): deshacen cualquier cambio de la página (filtros, ajustes, giros, dedos, sombras, borrados, recorte, curva y anotaciones), aunque hayas ido a otra pantalla y vuelto.\n" +
            "• Íconos: los botones de las barras muestran solo el ícono para que no se deformen en ninguna pantalla. Todos tienen nombre para el lector de pantalla (TalkBack), y este manual explica cada uno."
    ),
    ManualSection(
        title = "5. Biblioteca",
        body = "• Pestañas: Todos, Favoritos, Borradores, Segura (Carpeta Segura) y Papelera.\n" +
            "• Buscar: por nombre, carpeta, etiqueta o por el texto reconocido (OCR) dentro de los documentos.\n" +
            "• Borradores: escaneos sin guardar; tócalo para continuar donde lo dejaste.\n" +
            "• Papelera: todo lo que borras va aquí (también páginas sueltas). Desde allí puedes restaurar o eliminar definitivamente.\n" +
            "• Compartir rápido: cada documento tiene su ícono de compartir (envía el PDF).\n" +
            "• Varios a la vez: mantén presionado un documento para seleccionarlo, toca otros para sumarlos y usa «Compartir» o «PDF ligero» abajo. Atrás o ✕ cancela la selección."
    ),
    ManualSection(
        title = "6. Dentro de un documento",
        body = "• Desliza para ver las páginas; edita o anota cualquier página y agrega más.\n" +
            "• Compartir (botón de la barra inferior): PDF en calidad original, PDF ligero (ideal para WhatsApp y correo), imágenes JPG o solo el texto reconocido. Después Android te muestra dónde enviarlo: WhatsApp, Gmail, Outlook, Yahoo, Bluetooth, Quick Share, Drive, OneDrive, Telegram… cualquier app que tengas instalada. En «Otros formatos»: PDF buscable (con texto OCR), PDF con contraseña, PDF/A, Word, Excel, PowerPoint, TXT, RTF, CSV, PNG y WEBP.\n" +
            "• Guardar copia en el teléfono (ícono de descarga, arriba): las imágenes van a la Galería (Pictures/PapiroScan) y los documentos al Explorador (Documents/PapiroScan).\n" +
            "• PDF con peso máximo: genera el PDF y abre «Reducir peso» (ver sección 7).\n" +
            "• OCR: extrae el texto de una página o del documento completo; puedes editarlo, copiarlo, buscar, exportarlo a CSV y traducirlo sin conexión.\n" +
            "• Menú ⋮: renombrar y etiquetas, auto-organizar con IA, marca de agua, extraer páginas a un documento nuevo, imprimir, Carpeta Segura y mover a la papelera.\n" +
            "• Leer en voz alta: lee el texto del documento con la voz del teléfono (sin internet). Toca otra vez para detener.\n" +
            "• Recordatorio de pago: busca en una factura la fecha de vencimiento y el valor, y abre tu calendario con el recordatorio listo para guardar.\n" +
            "• Cédula a tamaño real: imprime la cédula o tarjeta a su medida exacta (85,6 × 54 mm), frente y reverso en la misma hoja, o «Ampliada 150 %» como piden muchos trámites. En la impresora elige escala 100 % («Tamaño real»).\n" +
            "• Ocultar datos: en Anotar → Forma → «Ocultar dato» tapas en negro un número de cuenta, de cédula, etc. Al compartir o exportar no queda nada debajo: ni la imagen ni el texto OCR."
    ),
    ManualSection(
        title = "7. Reducir peso de un PDF",
        body = "Muchas plataformas limitan el tamaño de los archivos. Abre Herramientas → «Reducir peso de un PDF» (sirve para cualquier PDF del teléfono) o, desde un documento, ⋮ → «PDF con peso máximo».\n" +
            "• Peso máximo: escribe los MB (o toca 0,5 / 1 / 2 / 5 / 10 MB). La app busca automáticamente la MEJOR calidad que quepa.\n" +
            "• Calidad: una barra de 10 niveles, de 300 ppp (máxima calidad) a 75 ppp (mínimo peso).\n" +
            "• El texto real del PDF no se toca: sigue nítido y se puede buscar. Solo se recomprimen las imágenes. En los primeros niveles la diferencia no se nota a simple vista.\n" +
            "• Si el PDF ya pesa menos de lo pedido, se entrega idéntico. Al final puedes Compartir o Guardar en Documentos/PapiroScan."
    ),
    ManualSection(
        title = "Firmar o rellenar un PDF que te enviaron",
        body = "Herramientas → «Firmar o rellenar un PDF», o comparte el PDF a PapiroScan desde WhatsApp, Gmail o Archivos y elige «Firmar / rellenar».\n" +
            "• Toca la página, pon tu firma (o dibújala ahí mismo), escribe en los campos, marca casillas con ✓ u oculta datos.\n" +
            "• Toca el botón de firma de arriba para crear el PDF y luego Compartir o Guardar.\n" +
            "• El PDF NO se convierte en foto: su texto sigue siendo texto (se puede seleccionar y buscar) y pesa casi lo mismo.\n" +
            "• Si eliges «Convertir en páginas», el PDF entra a tu biblioteca como un escaneo para usar filtros, OCR, etc."
    ),
    ManualSection(
        title = "Unir, dividir y girar PDF",
        body = "Herramientas → «Unir, dividir y girar PDF». Funciona con cualquier PDF del teléfono y conserva su texto.\n" +
            "• Unir: elige varios PDF, ordénalos con las flechas y únelos.\n" +
            "• Páginas: escribe cuáles quieres (por ejemplo «1-3, 5» o «8-» para de la 8 al final). En el orden que escribas: «3,1,2» también reordena.\n" +
            "• Girar: todas las páginas o solo las que escribas, 90° o 180°."
    ),
    ManualSection(
        title = "Recibir desde otras apps",
        body = "En WhatsApp, Galería, Gmail o Archivos toca Compartir → PapiroScan (o «Abrir con» para un PDF). Las fotos van a Esquinas y luego al editor; varias fotos o un PDF van directo al editor. Si tenías un escaneo a medias, se guarda en Borradores antes."
    ),
    ManualSection(
        title = "8. Herramientas",
        body = "• IA y duplicados: resumen de tu biblioteca, documentos repetidos y sugerencias de carpeta y etiquetas.\n" +
            "• OCR por lotes: reconoce el texto de todos los documentos pendientes de una vez.\n" +
            "• Combinar documentos: une varios documentos en uno.\n" +
            "• Unir capturas (sin límite). Arriba eliges el resultado: «Imagen» une las capturas (vertical, horizontal, cuadrícula de 2-4 columnas o continuo, que detecta las partes repetidas entre fotos); si son muchas se reparte en páginas sin partir renglones. «PDF» arma un PDF desde 1 captura: «Una por página» pone cada foto completa en su página, «Unidas» las junta como en Imagen. Al guardar puedes cambiar el formato."
    ),
    ManualSection(
        title = "9. Carpeta Segura y bloqueo",
        body = "• Crea un PIN (4 a 12 dígitos) en Ajustes. Puedes usar huella o rostro.\n" +
            "• Se genera un Código de Recuperación (PAPIRO-XXXX-XXXX): anótalo en un lugar seguro. También puedes guardar una pregunta de seguridad.\n" +
            "• Los documentos de la Carpeta Segura se guardan cifrados y solo se ven con la carpeta desbloqueada; se vuelve a bloquear al salir de la app (configurable).\n" +
            "• Bloqueo de la app: pide el PIN al abrir PapiroScan.\n" +
            "• ¿Olvidaste el PIN? Toca «¿Olvidaste tu PIN?» y usa la huella, el código de recuperación o la pregunta.\n" +
            "• Tras 5 intentos fallidos (de PIN, código o respuesta) hay que esperar 30 s, y cada vez más (hasta 1 hora).\n" +
            "• Para cambiar o quitar el PIN, generar otro código o sacar un respaldo, la app primero te pide demostrar que eres tú.\n" +
            "• Con la Carpeta Segura abierta no se pueden tomar capturas de pantalla y no se ve su contenido en Recientes."
    ),
    ManualSection(
        title = "10. Respaldo y sincronización",
        body = "• Respaldo cifrado: Ajustes → Exportar crea un archivo protegido con contraseña con toda tu biblioteca (también firmas y borrados). Funciona con bibliotecas grandes sin llenar la memoria.\n" +
            "• Restaurar SUMA: lo que tienes en el teléfono se conserva y se agregan los documentos del respaldo. Si un documento está en ambos, queda la versión más reciente. Antes se guarda una copia del índice por si acaso.\n" +
            "• Sincronizar con tu nube: WebDAV (Nextcloud, ownCloud y similares) o una carpeta del teléfono que ya se sincronice (Drive, Dropbox, etc.). Tú eliges el servidor; PapiroScan no tiene nube propia.\n" +
            "• «Solo Wi-Fi» evita gastar datos móviles.\n" +
            "• Respaldo automático semanal: en Ajustes actívalo y elige una contraseña. Una vez por semana, solo mientras el teléfono carga y con batería suficiente, se guarda un respaldo cifrado en tu carpeta o tu WebDAV (por WebDAV solo con Wi-Fi). En Modo sin conexión nunca sube nada a internet. Guarda esa contraseña: sin ella el respaldo no se puede abrir."
    ),
    ManualSection(
        title = "11. Ajustes",
        body = "• Tema: claro, oscuro o del sistema.\n" +
            "• Filtro al escanear: el filtro que se aplica automáticamente en modo Documento y Cédula (Original por defecto). Libro, Recibo y Pizarra usan su filtro especializado.\n" +
            "• Nombre automático: elige una plantilla o escribe la tuya con {tipo}, {empresa}, {fecha}, {mes}, {año} y {hora}. Con «Leer el texto para el nombre» la app detecta el tipo de documento y la empresa (sin internet).\n" +
            "• Modo sin conexión, guardar copia en Galería/Documentos, alto contraste y botones grandes para mejor accesibilidad.\n" +
            "• Informar un problema: escribe qué pasó y se prepara un reporte técnico (teléfono, versión y registro de la app, sin tus documentos ni contraseñas) para enviarlo por WhatsApp o correo."
    ),
    ManualSection(
        title = "12. ¿Dónde quedan mis archivos?",
        body = "• Dentro de la app: en la Biblioteca (y cifrados si están en la Carpeta Segura).\n" +
            "• Imágenes exportadas: Galería → álbum PapiroScan (Imágenes/PapiroScan).\n" +
            "• PDF y documentos: Archivos → Documentos/PapiroScan."
    ),
    ManualSection(
        title = "13. Consejos para escaneos perfectos",
        body = "• Pon el documento sobre un fondo que contraste (oscuro para papel blanco).\n" +
            "• Usa buena luz; evita reflejos directos. Si hay poca luz, enciende la linterna.\n" +
            "• Mantén el teléfono paralelo al papel y deja que la captura automática dispare.\n" +
            "• Si un dedo queda en la foto: «Quitar dedos»; si queda algo, «Borrar a mano»."
    ),
    ManualSection(
        title = "Si te pasa esto, haz esto",
        body = "• No encuentra los bordes → fondo que contraste con la hoja; o dibuja el marco con el dedo en la cámara; o ajusta en Esquinas.\n" +
            "• Bordes un poco corridos → en Esquinas toca Auto, o mueve el punto con la lupa.\n" +
            "• Sale oscura o con grano → toca «encender la linterna» o acércate a una ventana.\n" +
            "• Mancha blanca brillante → reflejo: inclina un poco el teléfono o aleja la lámpara.\n" +
            "• Página torcida o en trapecio → «Ponte más de frente»; luego Enderezar en el editor.\n" +
            "• Página de libro curva → modo Libro o Curva libro en el editor.\n" +
            "• Un dedo quedó en la foto → Quitar dedos; lo que quede, Borrar a mano.\n" +
            "• Sombra del teléfono o de la mano → Quitar sombras.\n" +
            "• Colores raros o tono azulado → filtro Original o Nítido Color; ajusta brillo/contraste.\n" +
            "• El PDF pesa mucho para enviarlo → ⋮ → PDF con peso máximo.\n" +
            "• Me equivoqué editando → Deshacer (flecha arriba).\n" +
            "• Cerré sin guardar → pestaña Borradores.\n" +
            "• Borré algo sin querer → pestaña Papelera → Restaurar.\n" +
            "• ¿Qué versión tengo? Ajustes → «Acerca de»: la versión, el historial de cambios y «Buscar actualizaciones».\n" +
            "• La app se cerró sola mientras escaneabas → al abrirla de nuevo, tu escaneo se retoma donde estaba. El reporte (Informar un problema) incluye el motivo del cierre.\n" +
            "• Algo no funciona como debería → Ajustes → Informar un problema."
    ),
    ManualSection(
        title = "14. Batería y privacidad",
        body = "• La cámara analiza la imagen solo mientras está abierta, a baja resolución y con menos imágenes por segundo cuando no hay documento a la vista.\n" +
            "• No hay procesos en segundo plano, alarmas ni anuncios. El widget solo se actualiza cuando cambia tu biblioteca.\n" +
            "• PapiroScan es de código abierto: cualquiera puede revisar cómo funciona."
    )
)

@Composable
fun UserManualDialog(
    onDismiss: () -> Unit,
    /** Primera vez: muestra la casilla «No volver a mostrar». */
    showDontShowAgainOption: Boolean = false,
    onClosedWithChoice: (dontShowAgain: Boolean) -> Unit = {}
) {
    var dontShowAgain by remember { mutableStateOf(false) }
    val close = {
        if (showDontShowAgainOption) onClosedWithChoice(dontShowAgain)
        onDismiss()
    }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Barra superior fija
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Manual de uso de PapiroScan",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = close) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cerrar manual"
                        )
                    }
                }

                HorizontalDivider()

                // Contenido desplazable a pantalla completa con letra amplia y legible
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ManualSections.forEach { sec ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = sec.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = sec.body,
                                    fontSize = 16.sp,
                                    lineHeight = 23.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Barra inferior fija con botón Entendido siempre visible
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.fillMaxWidth()) {
                    if (showDontShowAgainOption) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { dontShowAgain = !dontShowAgain }
                                .padding(start = 8.dp, end = 16.dp, top = 6.dp)
                        ) {
                            Checkbox(checked = dontShowAgain, onCheckedChange = { dontShowAgain = it })
                            Text("No volver a mostrar al abrir la app", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Button(
                        onClick = close,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .height(50.dp)
                    ) {
                        Text(
                            text = "Entendido",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    }
                }
            }
        }
    }
}
