package com.papiroscan.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.papiroscan.app.MainActivity
import com.papiroscan.app.R
import com.papiroscan.app.core.data.VaultIndex
import com.papiroscan.app.features.camera.ScanMode
import kotlinx.serialization.json.Json
import java.io.File

class PapiroScanWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun refreshAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, PapiroScanWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                for (id in ids) {
                    updateAppWidget(context, manager, id)
                }
            }
        }

        private fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_papiroscan)
            val docCount = readActiveDocumentCount(context)
            val subtitle = if (docCount > 0) {
                "100% local • $docCount doc(s)"
            } else {
                "Escáner 100% en tu dispositivo"
            }
            views.setTextViewText(R.id.widget_subtitle, subtitle)

            views.setOnClickPendingIntent(
                R.id.widget_header,
                createLaunchPendingIntent(context, requestCode = 100, action = Intent.ACTION_MAIN)
            )
            views.setOnClickPendingIntent(
                R.id.btn_widget_doc,
                createScanPendingIntent(context, requestCode = 101, mode = ScanMode.DOCUMENT)
            )
            views.setOnClickPendingIntent(
                R.id.btn_widget_id,
                createScanPendingIntent(context, requestCode = 102, mode = ScanMode.ID_CARD)
            )
            views.setOnClickPendingIntent(
                R.id.btn_widget_qr,
                createScanPendingIntent(context, requestCode = 103, mode = ScanMode.QR_BARCODE)
            )
            views.setOnClickPendingIntent(
                R.id.btn_widget_vault,
                createLaunchPendingIntent(
                    context = context,
                    requestCode = 104,
                    action = PapiroScanShortcuts.ACTION_OPEN_VAULT
                )
            )

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun createScanPendingIntent(
            context: Context,
            requestCode: Int,
            mode: ScanMode
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = PapiroScanShortcuts.ACTION_QUICK_SCAN
                putExtra(PapiroScanShortcuts.EXTRA_SCAN_MODE, mode.name)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun createLaunchPendingIntent(
            context: Context,
            requestCode: Int,
            action: String
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                this.action = action
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun readActiveDocumentCount(context: Context): Int {
            val indexFile = File(context.filesDir, "vault/index.json")
            if (!indexFile.exists()) return 0
            return runCatching {
                val parsed = json.decodeFromString<VaultIndex>(indexFile.readText())
                parsed.documents.count { !it.isTrashed }
            }.getOrDefault(0)
        }
    }
}
