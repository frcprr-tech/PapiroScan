package com.papiroscan.app

import android.app.Application
import android.util.Log
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import org.opencv.android.OpenCVLoader

class PapiroScanApplication : Application() {

    companion object {
        private const val TAG = "PapiroScanApp"

        @Volatile
        var isOpenCvReady: Boolean = false
            private set

        @Volatile
        var isPdfBoxReady: Boolean = false
            private set

        @Volatile
        private var coldStartPending = true

        /**
         * true solo la primera vez que se pregunta tras arrancar el proceso. Distingue "la app se
         * cerró y se volvió a abrir" de "la pantalla se recreó" (girar, cambiar tema, etc.).
         */
        @Synchronized
        fun consumeColdStart(): Boolean {
            val v = coldStartPending
            coldStartPending = false
            return v
        }
    }

    override fun onCreate() {
        super.onCreate()
        installCrashScreen()
        isOpenCvReady = try {
            val loaded = OpenCVLoader.initLocal()
            Log.i(TAG, "OpenCV 4.14.0 initLocal() = $loaded")
            loaded
        } catch (t: Throwable) {
            Log.e(TAG, "Error inicializando OpenCV", t)
            false
        }

        // Red de esquinas (1,9 MB): se carga en segundo plano para no demorar el arranque
        Thread({ com.papiroscan.app.core.cv.DocCornerModel.init(applicationContext) }, "doc-corner-init").start()

        isPdfBoxReady = try {
            PDFBoxResourceLoader.init(applicationContext)
            Log.i(TAG, "PDFBox-Android inicializado")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Error inicializando PDFBox-Android", t)
            false
        }
    }

    /** Si la app se cae, muestra una pantalla con el error para enviarlo (en vez de cerrarse sin más). */
    private fun installCrashScreen() {
        val processName = if (android.os.Build.VERSION.SDK_INT >= 28) android.app.Application.getProcessName()
            else runCatching { java.io.File("/proc/self/cmdline").readText().trim('\u0000', ' ') }.getOrDefault("")
        if (processName.endsWith(":crash")) return
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val sw = java.io.StringWriter()
                error.printStackTrace(java.io.PrintWriter(sw))
                val trace = sw.toString().take(60_000)
                runCatching { java.io.File(filesDir, "last_crash.txt").writeText(trace) }
                val i = android.content.Intent(this, CrashReportActivity::class.java)
                    .putExtra(CrashReportActivity.EXTRA_TRACE, trace)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
                startActivity(i)
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            } catch (_: Throwable) {
                previous?.uncaughtException(thread, error)
            }
        }
    }
}
