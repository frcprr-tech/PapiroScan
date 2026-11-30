package com.papiroscan.app.core.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.StatFs
import androidx.core.content.FileProvider
import com.papiroscan.app.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "Informar un problema": arma un archivo con los datos del teléfono y el registro reciente de la app
 * para enviarlo por WhatsApp, correo, etc. NO incluye documentos, textos escaneados, PIN ni contraseñas.
 */
object ProblemReport {

    fun share(context: Context, userDescription: String, documentCount: Int) {
        val file = File(context.cacheDir, "reporte_papiroscan.txt")
        file.writeText(build(context, userDescription, documentCount))
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val summary = "Problema en PapiroScan ${BuildConfig.VERSION_NAME} (${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE})"
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, summary)
            .putExtra(Intent.EXTRA_TEXT, "$summary\n\n${userDescription.ifBlank { "(sin descripción)" }}\n\nVa adjunto el reporte técnico.")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Enviar reporte").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun build(context: Context, description: String, documentCount: Int): String = buildString {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        appendLine("=== Reporte de PapiroScan ===")
        appendLine("Fecha: ${fmt.format(Date())}")
        appendLine("Qué pasó: ${description.ifBlank { "(sin descripción)" }}")
        appendLine()
        appendLine("App: ${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${if (BuildConfig.DEBUG) "debug" else "release"}")
        appendLine("Teléfono: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Procesador: ${Build.SUPPORTED_ABIS.joinToString()}")
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        appendLine("RAM: ${mi.totalMem / 1_048_576} MB total, ${mi.availMem / 1_048_576} MB libre; heap app ${am.largeMemoryClass} MB")
        val st = StatFs(context.filesDir.absolutePath)
        appendLine("Almacenamiento libre: ${st.availableBytes / 1_048_576} MB")
        appendLine("Documentos: $documentCount")
        val metrics = context.resources.displayMetrics
        appendLine("Pantalla: ${metrics.widthPixels}x${metrics.heightPixels} @${metrics.densityDpi}dpi, fuente x${context.resources.configuration.fontScale}")
        appendLine()
        File(context.filesDir, "last_crash.txt").takeIf { it.exists() }?.let {
            appendLine("=== Último cierre inesperado ===")
            appendLine(it.readText().take(20_000))
            appendLine()
        }
        appendLine("=== Cierres de la app (Android) ===")
        appendLine(com.papiroscan.app.core.diagnostics.EventLog.exitHistory(context))
        appendLine()
        appendLine("=== Eventos de PapiroScan ===")
        appendLine(com.papiroscan.app.core.diagnostics.EventLog.read(context).takeLast(15_000).ifBlank { "(ninguno)" })
        appendLine()
        appendLine("=== Registro reciente (solo de PapiroScan) ===")
        append(readOwnLog())
    }

    private fun readOwnLog(): String = runCatching {
        val p = ProcessBuilder("logcat", "-d", "-t", "600", "--pid=${android.os.Process.myPid()}", "-v", "time")
            .redirectErrorStream(true).start()
        val text = p.inputStream.bufferedReader().use { it.readText() }
        p.waitFor()
        // Se quitan rutas de archivos y cualquier cosa que parezca texto escaneado largo
        text.lines()
            .map { it.replace(Regex("/data/user/0/[^\\s]+|/storage/emulated/[^\\s]+"), "<ruta>") }
            .filter { it.length < 400 }
            .joinToString("\n")
    }.getOrElse { "(no se pudo leer el registro: ${it.message})" }
}
