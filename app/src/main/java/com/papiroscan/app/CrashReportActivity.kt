package com.papiroscan.app

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Pantalla mínima (sin Compose ni base de datos, en su propio proceso) que aparece si la app se cierra
 * por un error. Permite enviar el detalle exacto del error por WhatsApp o correo.
 */
class CrashReportActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trace = intent.getStringExtra(EXTRA_TRACE).orEmpty()
        val report = "PapiroScan ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
            "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n\n$trace"
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad * 2, pad, pad) }
        root.addView(TextView(this).apply {
            text = "PapiroScan se cerró por un error"
            textSize = 20f; setTypeface(typeface, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Tus documentos están a salvo. Envía este reporte para que lo arreglemos (no incluye documentos ni contraseñas)."
            setPadding(0, pad / 2, 0, pad / 2)
        })
        root.addView(Button(this).apply {
            text = "Enviar reporte"
            setOnClickListener {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Error en PapiroScan ${BuildConfig.VERSION_NAME}")
                    .putExtra(Intent.EXTRA_TEXT, report)
                startActivity(Intent.createChooser(send, "Enviar reporte"))
            }
        })
        root.addView(Button(this).apply {
            text = "Volver a abrir PapiroScan"
            setOnClickListener {
                startActivity(Intent(this@CrashReportActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                finish()
            }
        })
        root.addView(ScrollView(this).apply {
            addView(TextView(this@CrashReportActivity).apply {
                text = report; textSize = 11f; typeface = Typeface.MONOSPACE; gravity = Gravity.START
                setTextIsSelectable(true); setPadding(0, pad, 0, 0)
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    companion object { const val EXTRA_TRACE = "trace" }
}
