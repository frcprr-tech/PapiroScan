package com.papiroscan.app.core.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.papiroscan.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Actualizaciones desde GitHub Releases, sin Google Play.
 *
 * - Pregunta una vez al día (y cuando el usuario toca «Buscar actualizaciones») por la última
 *   versión publicada en github.com/[BuildConfig.GITHUB_REPO]/releases.
 * - Si es más nueva, la app muestra las novedades y un botón «Actualizar»: descarga la APK, verifica
 *   que esté firmada con la MISMA clave que la app instalada y abre el instalador de Android.
 * - Nunca se conecta en Modo sin conexión ni si el usuario lo desactiva.
 */
object UpdateChecker {

    data class Release(
        val versionName: String,
        val notes: String,
        val pageUrl: String,
        val apkUrl: String,
        val apkSize: Long
    )

    private const val PREFS = "updates"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST_CHECK = "last_check"
    private const val KEY_SKIPPED = "skipped_version"
    private const val KEY_LAST_SEEN_CODE = "last_seen_version_code"
    private const val CHECK_EVERY_MS = 20L * 60 * 60 * 1000

    val isConfigured: Boolean get() = BuildConfig.GITHUB_REPO.contains('/')
    val repoUrl: String get() = "https://github.com/${BuildConfig.GITHUB_REPO}"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun isEnabled(c: Context) = prefs(c).getBoolean(KEY_ENABLED, true)
    fun setEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_ENABLED, on).apply()
    fun skip(c: Context, version: String) = prefs(c).edit().putString(KEY_SKIPPED, version).apply()

    /**
     * La primera vez que se abre una versión nueva devuelve true (para mostrar «Novedades»).
     * En una instalación nueva no muestra nada.
     */
    fun consumeJustUpdated(c: Context): Boolean {
        val p = prefs(c)
        val last = p.getInt(KEY_LAST_SEEN_CODE, 0)
        p.edit().putInt(KEY_LAST_SEEN_CODE, BuildConfig.VERSION_CODE).apply()
        return last in 1 until BuildConfig.VERSION_CODE
    }

    /** Revisión automática: respeta el intervalo, la opción del usuario y la versión omitida. */
    suspend fun checkIfDue(c: Context, offlineOnly: Boolean): Release? {
        if (!isConfigured || offlineOnly || !isEnabled(c)) return null
        val p = prefs(c)
        if (System.currentTimeMillis() - p.getLong(KEY_LAST_CHECK, 0L) < CHECK_EVERY_MS) return null
        val r = runCatching { fetchLatest() }.getOrNull()
        p.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
        return r?.takeIf { it.versionName != p.getString(KEY_SKIPPED, null) }
    }

    /** Revisión manual. Lanza una excepción con un mensaje entendible si no se pudo. */
    suspend fun checkNow(c: Context, offlineOnly: Boolean): Release? {
        if (!isConfigured) error("Esta copia de la app no tiene un repositorio de publicación configurado.")
        if (offlineOnly) error("Estás en Modo sin conexión: desactívalo para buscar actualizaciones.")
        val r = fetchLatest()
        prefs(c).edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
        return r
    }

    private suspend fun fetchLatest(): Release? = withContext(Dispatchers.IO) {
        val conn = (URL("https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "PapiroScan/${BuildConfig.VERSION_NAME}")
        }
        try {
            when (conn.responseCode) {
                200 -> Unit
                404 -> return@withContext null // aún no hay versiones publicadas
                else -> error("GitHub respondió ${conn.responseCode}")
            }
            val json = Json.parseToJsonElement(conn.inputStream.bufferedReader().use { it.readText() }).jsonObject
            parseRelease(json)
        } finally { conn.disconnect() }
    }

    internal fun parseRelease(json: JsonObject): Release? {
        val tag = json["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
        val version = tag.trimStart('v', 'V')
        if (compareVersions(version, BuildConfig.VERSION_NAME) <= 0) return null
        val wantDebug = BuildConfig.DEBUG
        val assets = json["assets"]?.jsonArray.orEmpty().map { it.jsonObject }
        val apk = assets.firstOrNull {
            val n = it["name"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
            n.endsWith(".apk") && (n.contains("debug") == wantDebug)
        } ?: return null
        return Release(
            versionName = version,
            notes = json["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
            pageUrl = json["html_url"]?.jsonPrimitive?.contentOrNull ?: repoUrl,
            apkUrl = apk["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return null,
            apkSize = apk["size"]?.jsonPrimitive?.longOrNull ?: 0L
        )
    }

    /** "1.0.10" > "1.0.9"; ignora sufijos como "-beta". */
    fun compareVersions(a: String, b: String): Int {
        fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val pa = parts(a); val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }

    /** Descarga la APK a la caché, informando el avance (0..1). */
    suspend fun download(c: Context, release: Release, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(c.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "PapiroScan-${release.versionName}.apk")
        var url = URL(release.apkUrl)
        var conn: HttpURLConnection
        var hops = 0
        while (true) { // GitHub redirige a su servidor de descargas
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = false
                setRequestProperty("User-Agent", "PapiroScan/${BuildConfig.VERSION_NAME}")
            }
            if (conn.responseCode in 300..399 && hops++ < 5) {
                val loc = conn.getHeaderField("Location"); conn.disconnect()
                url = URL(url, loc); continue
            }
            break
        }
        try {
            if (conn.responseCode != 200) error("La descarga respondió ${conn.responseCode}")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
            conn.inputStream.use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024); var done = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        o.write(buf, 0, n); done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        } finally { conn.disconnect() }
        if (release.apkSize > 0 && out.length() != release.apkSize) { out.delete(); error("La descarga quedó incompleta. Intenta de nuevo.") }
        if (!sameSigner(c, out)) { out.delete(); error("La APK descargada no está firmada con la misma clave que tu app. Por seguridad no se instala.") }
        out
    }

    /** ¿La APK está firmada con la misma clave que la app instalada? (evita APK falsas) */
    fun sameSigner(c: Context, apk: File): Boolean = runCatching {
        val pm = c.packageManager
        fun certs(info: android.content.pm.PackageInfo?): Set<String> {
            val sigs = if (Build.VERSION.SDK_INT >= 28) info?.signingInfo?.apkContentsSigners else @Suppress("DEPRECATION") info?.signatures
            return sigs.orEmpty().map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }.toSet()
        }
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return false
        if (archive.packageName != c.packageName) return false
        val mine = certs(pm.getPackageInfo(c.packageName, flags))
        val theirs = certs(archive)
        mine.isNotEmpty() && mine == theirs
    }.getOrDefault(false)

    /** ¿Android ya permite que PapiroScan instale actualizaciones? */
    fun canInstall(c: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || c.packageManager.canRequestPackageInstalls()

    /** Abre el permiso «Instalar apps desconocidas» para PapiroScan. */
    fun installPermissionIntent(c: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:${c.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun installIntent(c: Context, apk: File): Intent {
        val uri = FileProvider.getUriForFile(c, "${c.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
