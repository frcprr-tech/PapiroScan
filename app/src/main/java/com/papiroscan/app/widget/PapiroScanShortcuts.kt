package com.papiroscan.app.widget

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.papiroscan.app.MainActivity
import com.papiroscan.app.R
import com.papiroscan.app.features.camera.ScanMode

object PapiroScanShortcuts {

    const val ACTION_QUICK_SCAN = "com.papiroscan.app.action.QUICK_SCAN"
    const val ACTION_OPEN_VAULT = "com.papiroscan.app.action.OPEN_VAULT"
    const val EXTRA_SCAN_MODE = "extra_scan_mode"

    fun registerDynamicShortcuts(context: Context) {
        val shortcuts = listOf(
            buildScanShortcut(
                context = context,
                id = "shortcut_scan_doc",
                shortLabel = context.getString(R.string.shortcut_doc_short),
                longLabel = context.getString(R.string.shortcut_doc_long),
                mode = ScanMode.DOCUMENT
            ),
            buildScanShortcut(
                context = context,
                id = "shortcut_scan_id",
                shortLabel = context.getString(R.string.shortcut_id_short),
                longLabel = context.getString(R.string.shortcut_id_long),
                mode = ScanMode.ID_CARD
            ),
            buildScanShortcut(
                context = context,
                id = "shortcut_scan_book",
                shortLabel = context.getString(R.string.shortcut_book_short),
                longLabel = context.getString(R.string.shortcut_book_long),
                mode = ScanMode.BOOK_CURVED
            ),
            buildScanShortcut(
                context = context,
                id = "shortcut_scan_qr",
                shortLabel = context.getString(R.string.shortcut_qr_short),
                longLabel = context.getString(R.string.shortcut_qr_long),
                mode = ScanMode.QR_BARCODE
            )
        )

        runCatching {
            ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
        }
    }

    private fun buildScanShortcut(
        context: Context,
        id: String,
        shortLabel: String,
        longLabel: String,
        mode: ScanMode
    ): ShortcutInfoCompat {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_QUICK_SCAN
            putExtra(EXTRA_SCAN_MODE, mode.name)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(shortLabel)
            .setLongLabel(longLabel)
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(intent)
            .build()
    }
}
