package com.papiroscan.app.core.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Registro pequeño y local de eventos importantes (errores al guardar, cierres de la app por el
 * sistema). Sirve para "Informar un problema": dice con certeza qué pasó en vez de adivinar.
 * No guarda textos escaneados, nombres de documentos ni contraseñas.
 */
object EventLog {
    private const val FILE = "event_log.txt"
    private const val MAX_LINES = 300
    private const val PREFS = "diagnostics"
    private const val KEY_LAST_EXIT_TS = "last_exit_ts"

    @Synchronized
    fun record(context: Context, message: String) {
        runCatching {
            val f = File(context.filesDir, FILE)
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val lines = (if (f.exists()) f.readLines() else emptyList()) + "$stamp  ${message.replace('\n', ' ').take(300)}"
            f.writeText(lines.takeLast(MAX_LINES).joinToString("\n") + "\n")
        }
    }

    fun read(context: Context): String =
        runCatching { File(context.filesDir, FILE).takeIf { it.exists() }?.readText() }.getOrNull().orEmpty()

    /**
     * Si la última vez la app no se cerró de forma normal (falta de memoria, fallo nativo, bloqueo),
     * devuelve una explicación corta para el usuario y lo anota en el registro. Solo informa una vez
     * por cada cierre. Android 11 o más reciente.
     */
    fun checkPreviousAbnormalExit(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val last = am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
                .firstOrNull { it.processName == context.packageName } ?: return null
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (last.timestamp <= prefs.getLong(KEY_LAST_EXIT_TS, 0L)) return null
            prefs.edit().putLong(KEY_LAST_EXIT_TS, last.timestamp).apply()
            val pssMb = last.pss / 1024
            val reason = when (last.reason) {
                ApplicationExitInfo.REASON_LOW_MEMORY -> "el sistema la cerró por falta de memoria"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "falló el procesamiento de imagen"
                ApplicationExitInfo.REASON_CRASH -> "ocurrió un error"
                ApplicationExitInfo.REASON_ANR -> "dejó de responder"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "usó demasiados recursos"
                ApplicationExitInfo.REASON_SIGNALED -> if (last.status == 9) "el sistema la cerró (memoria)" else null
                else -> null
            } ?: return null
            record(context, "Cierre anterior: reason=${last.reason} status=${last.status} pss=${pssMb}MB desc=${last.description}")
            reason
        }.getOrNull()
    }

    /** Lista técnica de los últimos cierres, para el reporte. */
    fun exitHistory(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return "(requiere Android 11)"
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            am.getHistoricalProcessExitReasons(context.packageName, 0, 8).joinToString("\n") {
                "${fmt.format(Date(it.timestamp))}  ${it.processName} reason=${it.reason} status=${it.status} pss=${it.pss / 1024}MB rss=${it.rss / 1024}MB ${it.description ?: ""}"
            }.ifBlank { "(sin registros)" }
        }.getOrElse { "(no disponible: ${it.message})" }
    }
}
