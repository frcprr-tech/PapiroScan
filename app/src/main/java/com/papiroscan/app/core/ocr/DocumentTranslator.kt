package com.papiroscan.app.core.ocr

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class SupportedTranslationLanguage(
    val code: String,
    val displayName: String
)

data class TranslationResult(
    val translatedText: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val usedLocalModelsOnly: Boolean
)

class DocumentTranslator(private val context: Context) {

    private val modelManager: RemoteModelManager by lazy { RemoteModelManager.getInstance() }

    companion object {
        val supportedLanguages: List<SupportedTranslationLanguage> = listOf(
            SupportedTranslationLanguage(TranslateLanguage.SPANISH, "Español"),
            SupportedTranslationLanguage(TranslateLanguage.ENGLISH, "Inglés"),
            SupportedTranslationLanguage(TranslateLanguage.FRENCH, "Francés"),
            SupportedTranslationLanguage(TranslateLanguage.PORTUGUESE, "Portugués"),
            SupportedTranslationLanguage(TranslateLanguage.GERMAN, "Alemán"),
            SupportedTranslationLanguage(TranslateLanguage.ITALIAN, "Italiano"),
            SupportedTranslationLanguage(TranslateLanguage.DUTCH, "Neerlandés"),
            SupportedTranslationLanguage(TranslateLanguage.POLISH, "Polaco"),
            SupportedTranslationLanguage(TranslateLanguage.RUSSIAN, "Ruso"),
            SupportedTranslationLanguage(TranslateLanguage.JAPANESE, "Japonés"),
            SupportedTranslationLanguage(TranslateLanguage.KOREAN, "Coreano"),
            SupportedTranslationLanguage(TranslateLanguage.CHINESE, "Chino")
        )

        fun normalizeLanguageCode(rawCode: String?): String? {
            if (rawCode.isNullOrBlank() || rawCode == "und" || rawCode == "auto") return null
            return runCatching { TranslateLanguage.fromLanguageTag(rawCode) }.getOrNull()
        }

        fun languageDisplayName(code: String): String {
            val normalized = normalizeLanguageCode(code) ?: return "Desconocido"
            return supportedLanguages.firstOrNull { it.code == normalized }?.displayName
                ?: normalized.uppercase()
        }
    }

    suspend fun detectLanguage(text: String): String = withContext(Dispatchers.IO) {
        val sample = text.trim().take(1200)
        if (sample.isEmpty()) return@withContext "und"
        val identifier = LanguageIdentification.getClient()
        try {
            val raw = identifier.identifyLanguage(sample).awaitTask()
            normalizeLanguageCode(raw) ?: "und"
        } catch (_: Exception) {
            "und"
        } finally {
            runCatching { identifier.close() }
        }
    }

    suspend fun getDownloadedLanguageCodes(): Set<String> = withContext(Dispatchers.IO) {
        runCatching {
            modelManager.getDownloadedModels(TranslateRemoteModel::class.java)
                .awaitTask()
                .map { it.language }
                .toSet()
        }.getOrDefault(emptySet())
    }

    suspend fun isModelDownloaded(languageCode: String): Boolean = withContext(Dispatchers.IO) {
        val normalized = normalizeLanguageCode(languageCode) ?: return@withContext false
        val model = TranslateRemoteModel.Builder(normalized).build()
        runCatching { modelManager.isModelDownloaded(model).awaitTask() }.getOrDefault(false)
    }

    suspend fun downloadLanguageModel(
        languageCode: String,
        offlineOnlyMode: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = normalizeLanguageCode(languageCode)
                ?: error("Idioma no compatible con el traductor offline: $languageCode")

            if (isModelDownloaded(normalized)) return@runCatching

            if (offlineOnlyMode) {
                error(
                    "Modo 100% offline activo: el paquete de ${languageDisplayName(normalized)} " +
                        "no está descargado en este dispositivo."
                )
            }
            if (!hasInternetPermission()) {
                error(
                    "La app está compilada sin permiso de red (INTERNET); no es posible " +
                        "descargar el paquete de ${languageDisplayName(normalized)}."
                )
            }

            val model = TranslateRemoteModel.Builder(normalized).build()
            val conditions = DownloadConditions.Builder().build()
            modelManager.download(model, conditions).awaitTask()
            Unit
        }
    }

    suspend fun deleteLanguageModel(languageCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = normalizeLanguageCode(languageCode)
                ?: error("Código de idioma inválido: $languageCode")
            val model = TranslateRemoteModel.Builder(normalized).build()
            modelManager.deleteDownloadedModel(model).awaitTask()
            Unit
        }
    }

    suspend fun translateDocumentText(
        text: String,
        targetLanguage: String,
        sourceLanguage: String? = null,
        offlineOnlyMode: Boolean = true
    ): TranslationResult = withContext(Dispatchers.IO) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            val tgt = normalizeLanguageCode(targetLanguage) ?: TranslateLanguage.SPANISH
            return@withContext TranslationResult(
                translatedText = "",
                sourceLanguage = sourceLanguage ?: "und",
                targetLanguage = tgt,
                usedLocalModelsOnly = true
            )
        }

        val resolvedTarget = normalizeLanguageCode(targetLanguage)
            ?: error("Idioma destino no soportado: $targetLanguage")

        val resolvedSource = normalizeLanguageCode(sourceLanguage)
            ?: normalizeLanguageCode(detectLanguage(trimmed))
            ?: TranslateLanguage.ENGLISH

        if (resolvedSource == resolvedTarget) {
            return@withContext TranslationResult(
                translatedText = text,
                sourceLanguage = resolvedSource,
                targetLanguage = resolvedTarget,
                usedLocalModelsOnly = true
            )
        }

        val sourceReady = isModelDownloaded(resolvedSource)
        val targetReady = isModelDownloaded(resolvedTarget)
        val alreadyLocal = sourceReady && targetReady

        if (!alreadyLocal) {
            if (offlineOnlyMode) {
                val missing = buildList {
                    if (!sourceReady) add(languageDisplayName(resolvedSource))
                    if (!targetReady) add(languageDisplayName(resolvedTarget))
                }.joinToString(" y ")
                error(
                    "Modo 100% offline activo: faltan los modelos locales de traducción ($missing). " +
                        "Desactiva el modo offline en Ajustes para descargarlos una sola vez."
                )
            }
            if (!hasInternetPermission()) {
                error(
                    "Sin permiso INTERNET en el manifiesto para descargar paquetes de traducción. " +
                        "Agrega el permiso o instala previamente los modelos locales."
                )
            }
        }

        val options = TranslatorOptions.Builder()
            .setSourceLanguage(resolvedSource)
            .setTargetLanguage(resolvedTarget)
            .build()
        val translator = Translation.getClient(options)

        try {
            if (!alreadyLocal) {
                val conditions = DownloadConditions.Builder().build()
                translator.downloadModelIfNeeded(conditions).awaitTask()
            }

            // Traduce preservando saltos de línea y párrafos en documentos extensos
            val lines = text.split('\n')
            val translatedLines = ArrayList<String>(lines.size)
            for (line in lines) {
                val clean = line.trim()
                if (clean.isEmpty()) {
                    translatedLines += ""
                } else {
                    translatedLines += translator.translate(clean).awaitTask()
                }
            }

            TranslationResult(
                translatedText = translatedLines.joinToString("\n"),
                sourceLanguage = resolvedSource,
                targetLanguage = resolvedTarget,
                usedLocalModelsOnly = alreadyLocal
            )
        } finally {
            runCatching { translator.close() }
        }
    }

    private fun hasInternetPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.INTERNET
        ) == PackageManager.PERMISSION_GRANTED
    }
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { ex ->
        if (cont.isActive) cont.resumeWithException(ex)
    }
    addOnCanceledListener {
        if (cont.isActive) cont.cancel()
    }
}
