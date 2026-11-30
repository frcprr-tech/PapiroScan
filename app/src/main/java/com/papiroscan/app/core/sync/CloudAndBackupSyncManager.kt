package com.papiroscan.app.core.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import com.papiroscan.app.core.data.VaultIndex
import com.papiroscan.app.core.security.VaultCryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import com.papiroscan.app.core.data.AnnotationElement
import java.io.InputStream
import java.io.DataInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class BackupSummary(
    val documentCount: Int,
    val signatureCount: Int,
    val byteSize: Long,
    val destinationLabel: String
)

class CloudAndBackupSyncManager(private val context: Context) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private val vaultDir: File get() = File(context.filesDir, "vault")
    private val signaturesDir: File get() = File(context.filesDir, "signatures")

    companion object {
        private val BACKUP_MAGIC = byteArrayOf(0x50, 0x53, 0x42, 0x31) // "PSB1"
        private const val PBKDF2_ITERATIONS = 100_000
        private const val PBKDF2_BITS = 256
        private const val GCM_TAG_BITS = 128
        private const val WEBDAV_FOLDER = "PapiroScan"
        private const val WEBDAV_FILE = "papiroscan_vault.pscanbackup"
        private const val SAF_FILE = "papiroscan_sync.pscanbackup"
    }

    // -------------------------------------------------------------------------
    // Respaldo portátil cifrado (.pscanbackup) vía SAF (Exportar / Restaurar)
    // -------------------------------------------------------------------------

    suspend fun exportEncryptedBackup(
        outUri: Uri,
        backupPassword: String
    ): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            require(backupPassword.length >= 4) {
                "La contraseña de respaldo debe tener al menos 4 caracteres"
            }
            val (tmp, summary) = writeEncryptedBackupToTemp(backupPassword, "Archivo local")
            try {
                context.contentResolver.openOutputStream(outUri, "wt")?.use { out ->
                    tmp.inputStream().use { it.copyTo(out, 1 shl 16) }
                } ?: error("No se pudo abrir el destino para guardar el respaldo")
            } finally { tmp.delete() }
            summary
        }
    }

    suspend fun restoreEncryptedBackup(
        inUri: Uri,
        backupPassword: String
    ): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            require(backupPassword.isNotBlank()) { "Ingresa la contraseña del respaldo" }
            val tmp = copyToTemp(context.contentResolver.openInputStream(inUri)
                ?: error("No se pudo leer el archivo de respaldo"))
            restoreFromEncryptedFile(tmp, backupPassword, "Archivo local")
        }
    }

    // -------------------------------------------------------------------------
    // Carpeta Compartida SAF (Drive / Syncthing / Nextcloud local / SD)
    // -------------------------------------------------------------------------

    suspend fun syncToSafFolder(
        treeUriString: String,
        backupPassword: String
    ): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            require(treeUriString.isNotBlank()) { "Selecciona primero una carpeta de respaldo" }
            require(backupPassword.length >= 4) {
                "La contraseña de respaldo debe tener al menos 4 caracteres"
            }
            val treeUri = Uri.parse(treeUriString)
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)

            val (tmp, summary) = writeEncryptedBackupToTemp(backupPassword, "Carpeta SAF")
            val existingChildUri = findSafChildUri(treeUri, parentDocId, SAF_FILE)
            val targetUri = existingChildUri ?: DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                "application/octet-stream",
                SAF_FILE
            ) ?: error("No se pudo crear el archivo en la carpeta seleccionada")

            try {
                context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                    tmp.inputStream().use { it.copyTo(out, 1 shl 16) }
                } ?: error("No se pudo escribir en la carpeta SAF")
            } finally { tmp.delete() }
            summary
        }
    }

    suspend fun restoreFromSafFolder(
        treeUriString: String,
        backupPassword: String
    ): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            require(treeUriString.isNotBlank()) { "Selecciona primero una carpeta de respaldo" }
            require(backupPassword.isNotBlank()) { "Ingresa la contraseña del respaldo" }
            val treeUri = Uri.parse(treeUriString)
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val targetUri = findSafChildUri(treeUri, parentDocId, SAF_FILE)
                ?: error("No se encontró '$SAF_FILE' dentro de la carpeta seleccionada")

            val tmp = copyToTemp(context.contentResolver.openInputStream(targetUri)
                ?: error("No se pudo leer el respaldo en la carpeta SAF"))
            restoreFromEncryptedFile(tmp, backupPassword, "Carpeta SAF")
        }
    }

    private fun findSafChildUri(treeUri: Uri, parentDocId: String, fileName: String): Uri? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                if (name == fileName && idIdx >= 0) {
                    val docId = cursor.getString(idIdx)
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                }
            }
        }
        return null
    }

    // -------------------------------------------------------------------------
    // Sincronización WebDAV / Nextcloud / OwnCloud (cuando offlineOnlyMode == false)
    // -------------------------------------------------------------------------

    suspend fun testWebdavConnection(
        serverUrl: String,
        username: String,
        password: String,
        offlineOnlyMode: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            requireNetworkAllowed(offlineOnlyMode, wifiOnly = false)
            val base = normalizeWebdavUrl(serverUrl)
            val conn = (URL(base).openConnection() as HttpURLConnection).apply {
                requestMethod = "OPTIONS"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Authorization", basicAuthHeader(username, password))
            }
            try {
                val code = conn.responseCode
                if (code in 200..299 || code == 207) {
                    "Conexión WebDAV verificada (HTTP $code)"
                } else {
                    error("El servidor respondió HTTP $code (${conn.responseMessage})")
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun uploadBackupToWebdav(
        serverUrl: String,
        username: String,
        password: String,
        backupPassword: String,
        offlineOnlyMode: Boolean,
        wifiOnly: Boolean
    ): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            requireNetworkAllowed(offlineOnlyMode, wifiOnly)
            require(backupPassword.length >= 4) {
                "La contraseña de respaldo debe tener al menos 4 caracteres"
            }

            val base = normalizeWebdavUrl(serverUrl)
            val folderUrl = "$base/$WEBDAV_FOLDER"
            ensureWebdavDirectory(folderUrl, username, password)

            val (tmp, summary) = writeEncryptedBackupToTemp(backupPassword, "WebDAV")
            val fileUrl = "$folderUrl/$WEBDAV_FILE"
            val conn = (URL(fileUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setFixedLengthStreamingMode(tmp.length())
                setRequestProperty("Authorization", basicAuthHeader(username, password))
                setRequestProperty("Content-Type", "application/octet-stream")
            }
            try {
                conn.outputStream.use { out -> tmp.inputStream().use { it.copyTo(out, 1 shl 16) } }
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Error al subir a WebDAV (HTTP $code: ${conn.responseMessage})")
                }
                summary
            } finally {
                conn.disconnect()
                tmp.delete()
            }
        }
    }

    suspend fun downloadBackupFromWebdav(
        serverUrl: String,
        username: String,
        password: String,
        backupPassword: String,
        offlineOnlyMode: Boolean,
        wifiOnly: Boolean
    ): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            requireNetworkAllowed(offlineOnlyMode, wifiOnly)
            require(backupPassword.isNotBlank()) { "Ingresa la contraseña del respaldo" }

            val base = normalizeWebdavUrl(serverUrl)
            val fileUrl = "$base/$WEBDAV_FOLDER/$WEBDAV_FILE"
            val conn = (URL(fileUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Authorization", basicAuthHeader(username, password))
            }
            val tmp = try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("No se encontró respaldo en WebDAV (HTTP $code)")
                }
                copyToTemp(conn.inputStream)
            } finally {
                conn.disconnect()
            }
            restoreFromEncryptedFile(tmp, backupPassword, "WebDAV")
        }
    }

    private fun ensureWebdavDirectory(folderUrl: String, username: String, password: String) {
        val conn = (URL(folderUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "MKCOL"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Authorization", basicAuthHeader(username, password))
        }
        try {
            val code = conn.responseCode
            // 201 Created, 200 OK, 405 Method Not Allowed (ya existe), 301/302
            if (code !in setOf(200, 201, 204, 301, 302, 405)) {
                error("No se pudo preparar la carpeta remota (HTTP $code)")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun normalizeWebdavUrl(raw: String): String {
        val clean = raw.trim().trimEnd('/')
        require(clean.startsWith("https://") || clean.startsWith("http://")) {
            "La URL WebDAV debe iniciar con https:// o http://"
        }
        return clean
    }

    private fun basicAuthHeader(user: String, pass: String): String {
        val token = Base64.encodeToString("$user:$pass".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return "Basic $token"
    }

    private fun requireNetworkAllowed(offlineOnlyMode: Boolean, wifiOnly: Boolean) {
        if (offlineOnlyMode) {
            error("Modo 100% en el dispositivo activo: desactívalo en Ajustes para usar sincronización en red.")
        }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: error("Sin conexión de red disponible")
        val caps = cm.getNetworkCapabilities(network) ?: error("No se pudo verificar la red activa")
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            error("La red actual no tiene salida a internet")
        }
        if (wifiOnly && !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            error("Sincronización configurada solo por Wi-Fi")
        }
    }

    // -------------------------------------------------------------------------
    // Empaquetado ZIP + Cifrado AES-256-GCM portátil (PBKDF2)
    // -------------------------------------------------------------------------

    /**
     * Escribe el respaldo cifrado en un archivo temporal, por partes (no carga la biblioteca en memoria).
     * Incluye: índice, imágenes de cada página (las de Carpeta Segura van descifradas dentro del
     * respaldo, que a su vez va cifrado con tu contraseña), firmas guardadas, firmas usadas en
     * documentos y máscaras de borrado.
     */
    private fun writeEncryptedBackupToTemp(password: String, label: String): Pair<File, BackupSummary> {
        val indexFile = File(vaultDir, "index.json")
        val index = if (indexFile.exists()) {
            runCatching { json.decodeFromString<VaultIndex>(indexFile.readText()) }
                .getOrElse { error("El índice de documentos está dañado; no se crea un respaldo vacío") }
        } else VaultIndex()

        val out = File(context.cacheDir, "backup_out.tmp").apply { delete() }
        val written = HashSet<String>()
        BackupCrypto.EncryptingOutputStream(java.io.BufferedOutputStream(FileOutputStream(out), 1 shl 16), password).use { enc ->
            ZipOutputStream(enc).use { zip ->
                zip.putNextEntry(ZipEntry("vault/index.json"))
                zip.write(json.encodeToString(index).toByteArray(Charsets.UTF_8))
                zip.closeEntry()

                for (doc in index.documents) {
                    for (page in doc.pages) {
                        listOf(page.rawImagePath, page.processedImagePath).distinct().forEach { path ->
                            val f = File(path)
                            val name = "vault/${doc.id}/${f.name}"
                            if (f.isFile && written.add(name)) {
                                zip.putNextEntry(ZipEntry(name))
                                if (doc.isVaultLocked || VaultCryptoManager.isEncryptedFile(f)) {
                                    val bytes = VaultCryptoManager.decryptFileToBytes(f)
                                    zip.write(bytes); bytes.fill(0)
                                } else {
                                    f.inputStream().use { it.copyTo(zip, 1 shl 16) }
                                }
                                zip.closeEntry()
                            }
                        }
                        page.adjustments.eraseMasks.forEach { addPlainFile(zip, it, "erase_masks", written) }
                        page.annotations.filterIsInstance<AnnotationElement.SignatureAnnotation>()
                            .forEach { addPlainFile(zip, it.imagePath, "signatures", written) }
                    }
                }
                for (sig in index.signatures) addPlainFile(zip, sig.imagePath, "signatures", written)
            }
        }
        return out to BackupSummary(
            documentCount = index.documents.size,
            signatureCount = index.signatures.size,
            byteSize = out.length(),
            destinationLabel = label
        )
    }

    private fun addPlainFile(zip: ZipOutputStream, path: String, folder: String, written: MutableSet<String>) {
        val f = File(path)
        val name = "$folder/${f.name}"
        if (!f.isFile || !written.add(name)) return
        zip.putNextEntry(ZipEntry(name))
        f.inputStream().use { it.copyTo(zip, 1 shl 16) }
        zip.closeEntry()
    }

    /** Copia un flujo a un archivo temporal (para restaurar sin cargarlo todo en memoria). */
    private fun copyToTemp(input: InputStream): File {
        val f = File(context.cacheDir, "backup_in.tmp").apply { delete() }
        input.use { src -> FileOutputStream(f).use { src.copyTo(it, 1 shl 16) } }
        return f
    }

    /** Nombres permitidos dentro de un respaldo: nada fuera de estas carpetas ni con rutas raras. */
    private val allowedEntry = Regex("""^(vault/index\.json|vault/[A-Za-z0-9_\-]+/[A-Za-z0-9_.\-]+|signatures/[A-Za-z0-9_.\-]+|erase_masks/[A-Za-z0-9_.\-]+)$""")

    /**
     * Restaura FUSIONANDO: lo que ya tienes se conserva. Si un documento está en ambos lados se queda
     * la versión más reciente. Los archivos se extraen primero a una carpeta de preparación y solo se
     * mueven a su sitio si todo el respaldo se pudo leer y verificar.
     */
    private fun restoreFromEncryptedFile(file: File, password: String, label: String): BackupSummary {
        val staging = File(context.filesDir, "restore_staging").apply { deleteRecursively(); mkdirs() }
        try {
            val magic = ByteArray(4)
            file.inputStream().use { DataInputStream(it).readFully(magic) }
            if (magic.contentEquals(BackupCrypto.MAGIC_V2)) {
                file.inputStream().use { raw ->
                    raw.skip(4)
                    val dec = BackupCrypto.DecryptingInputStream(java.io.BufferedInputStream(raw, 1 shl 16), password)
                    extractZip(ZipInputStream(dec), staging)
                    require(dec.reachedAuthenticatedEnd()) { "Respaldo incompleto o dañado" }
                }
            } else {
                // Respaldos antiguos (PSB1): formato de un solo bloque
                val plain = decryptWithPassword(file.readBytes(), password)
                extractZip(ZipInputStream(ByteArrayInputStream(plain)), staging)
                plain.fill(0)
            }

            val stagedIndex = File(staging, "vault/index.json")
            require(stagedIndex.isFile) { "El respaldo no contiene el índice de documentos" }
            val incoming = json.decodeFromString<VaultIndex>(stagedIndex.readText())
            val masksDir = File(context.filesDir, "erase_masks").apply { mkdirs() }
            if (!vaultDir.exists()) vaultDir.mkdirs()
            if (!signaturesDir.exists()) signaturesDir.mkdirs()

            fun moveStaged(rel: String, target: File) {
                val src = File(staging, rel)
                if (!src.isFile) return
                target.parentFile?.mkdirs()
                if (!src.renameTo(target)) { src.copyTo(target, overwrite = true); src.delete() }
            }

            // Firmas y máscaras: se mueven sin pisar archivos existentes con otro contenido
            File(staging, "signatures").listFiles()?.forEach { moveStaged("signatures/${it.name}", File(signaturesDir, it.name)) }
            File(staging, "erase_masks").listFiles()?.forEach { moveStaged("erase_masks/${it.name}", File(masksDir, it.name)) }

            val current = File(vaultDir, "index.json").let { f ->
                if (f.exists()) json.decodeFromString<VaultIndex>(f.readText()) else VaultIndex()
            }
            val currentById = current.documents.associateBy { it.id }

            var added = 0; var updated = 0
            val resultDocs = current.documents.toMutableList()
            for (doc in incoming.documents) {
                val existing = currentById[doc.id]
                if (existing != null && existing.updatedAt >= doc.updatedAt) continue // lo tuyo es igual o más nuevo
                val docDir = File(vaultDir, doc.id).apply { mkdirs() }
                val remappedPages = doc.pages.map { page ->
                    val rawFile = File(docDir, File(page.rawImagePath).name)
                    val procFile = File(docDir, File(page.processedImagePath).name)
                    moveStaged("vault/${doc.id}/${rawFile.name}", rawFile)
                    moveStaged("vault/${doc.id}/${procFile.name}", procFile)
                    if (doc.isVaultLocked) {
                        VaultCryptoManager.encryptFileInPlace(rawFile)
                        if (procFile != rawFile) VaultCryptoManager.encryptFileInPlace(procFile)
                    }
                    page.copy(
                        rawImagePath = rawFile.absolutePath,
                        processedImagePath = procFile.absolutePath,
                        adjustments = page.adjustments.copy(
                            eraseMasks = page.adjustments.eraseMasks.map { File(masksDir, File(it).name).absolutePath }
                        ),
                        annotations = page.annotations.map { a ->
                            if (a is AnnotationElement.SignatureAnnotation) a.copy(imagePath = File(signaturesDir, File(a.imagePath).name).absolutePath) else a
                        }
                    )
                }
                val restored = doc.copy(pages = remappedPages)
                if (existing != null) { resultDocs.replaceAll { if (it.id == doc.id) restored else it }; updated++ }
                else { resultDocs += restored; added++ }
            }
            val sigIds = current.signatures.map { it.id }.toHashSet()
            val newSigs = incoming.signatures.filter { it.id !in sigIds }
                .map { it.copy(imagePath = File(signaturesDir, File(it.imagePath).name).absolutePath) }

            val finalIndex = VaultIndex(documents = resultDocs, signatures = current.signatures + newSigs)
            val indexFile = File(vaultDir, "index.json")
            if (indexFile.exists()) runCatching { indexFile.copyTo(File(vaultDir, "index.before_restore.json"), overwrite = true) }
            val tmp = File(vaultDir, "index.json.tmp")
            FileOutputStream(tmp).use { it.write(json.encodeToString(finalIndex).toByteArray(Charsets.UTF_8)); it.fd.sync() }
            if (!tmp.renameTo(indexFile)) { tmp.copyTo(indexFile, overwrite = true); tmp.delete() }

            return BackupSummary(
                documentCount = added + updated,
                signatureCount = newSigs.size,
                byteSize = file.length(),
                destinationLabel = "$label ($added nuevos, $updated actualizados; lo que ya tenías se conservó)"
            )
        } finally {
            staging.deleteRecursively()
            file.delete()
        }
    }

    private fun extractZip(zis: ZipInputStream, staging: File) {
        val root = staging.canonicalFile
        zis.use {
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    require(allowedEntry.matches(entry.name)) { "Contenido no permitido dentro del respaldo: ${entry.name}" }
                    val target = File(root, entry.name).canonicalFile
                    require(target.path.startsWith(root.path + File.separator)) { "Ruta inválida dentro del respaldo" }
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { out -> zis.copyTo(out, 1 shl 16) }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun decryptWithPassword(payload: ByteArray, password: String): ByteArray {
        val headerSize = BACKUP_MAGIC.size + 16 + 12
        require(payload.size > headerSize + 16) { "Archivo de respaldo inválido o incompleto" }
        for (i in BACKUP_MAGIC.indices) {
            require(payload[i] == BACKUP_MAGIC[i]) { "Formato de respaldo no reconocido" }
        }
        var pos = BACKUP_MAGIC.size
        val salt = payload.copyOfRange(pos, pos + 16)
        pos += 16
        val iv = payload.copyOfRange(pos, pos + 12)
        pos += 12
        val ciphertext = payload.copyOfRange(pos, payload.size)

        val key = deriveAesKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return runCatching { cipher.doFinal(ciphertext) }.getOrElse {
            error("Contraseña incorrecta o archivo de respaldo dañado")
        }
    }

    private fun deriveAesKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_BITS)
        return try {
            val encoded = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
            SecretKeySpec(encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
