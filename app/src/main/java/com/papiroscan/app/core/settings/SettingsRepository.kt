package com.papiroscan.app.core.settings

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.papiroscan.app.core.security.VaultCryptoManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.SecureRandom

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class IconPreviewShape {
    CIRCLE,
    ROUNDED_SQUARE,
    TEARDROP
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val offlineOnlyMode: Boolean = true,
    val previewShape: IconPreviewShape = IconPreviewShape.CIRCLE,
    val appLockEnabled: Boolean = false,
    val vaultBiometricEnabled: Boolean = true,
    val autoLockOnBackground: Boolean = true,
    val vaultPinHash: String = "",
    val vaultPinSalt: String = "",
    val recoveryCodeHash: String = "",
    val recoveryCodeSalt: String = "",
    val securityQuestion: String = "",
    val securityAnswerHash: String = "",
    val securityAnswerSalt: String = "",
    val autoSaveToPublicFolder: Boolean = false,
    val webdavUrl: String = "",
    val webdavUsername: String = "",
    val webdavPassword: String = "",
    val safSyncTreeUri: String = "",
    val syncWifiOnly: Boolean = true,
    val lastSyncAt: Long = 0L,
    val highContrastMode: Boolean = false,
    val largeTouchTargets: Boolean = false,
    /** Filtro que se aplica al escanear en modo Documento (por defecto, Original: sin filtro). */
    val defaultFilter: String = "ORIGINAL",
    /** El manual ya se mostró (o el usuario marcó "No volver a mostrar"). */
    val manualDismissed: Boolean = false,
    /** Plantilla de nombre automático (ver NameTemplate). */
    val nameTemplate: String = com.papiroscan.app.core.ai.NameTemplate.DEFAULT,
    /** Leer el texto de la primera página para completar {tipo} y {empresa}. */
    val autoNameFromText: Boolean = true,
    /** Respaldo automático semanal a la carpeta o al WebDAV configurado. */
    val autoBackupEnabled: Boolean = false,
    /** Contraseña del respaldo automático, cifrada con una llave del Android Keystore (nunca en claro). */
    val autoBackupPasswordEnc: String = "",
    /** Blanco real activado por defecto en "Original". */
    val trueWhiteDefault: Boolean = false
) {
    val hasVaultPin: Boolean
        get() = vaultPinHash.isNotBlank() && vaultPinSalt.isNotBlank()

    val hasRecoveryCode: Boolean
        get() = recoveryCodeHash.isNotBlank() && recoveryCodeSalt.isNotBlank()

    val hasSecurityQuestion: Boolean
        get() = securityQuestion.isNotBlank() &&
            securityAnswerHash.isNotBlank() &&
            securityAnswerSalt.isNotBlank()

    val hasWebdavConfig: Boolean
        get() = webdavUrl.isNotBlank() && webdavUsername.isNotBlank()
}

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "papiroscan_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val DEFAULT_FILTER = stringPreferencesKey("default_filter")
        val MANUAL_DISMISSED = booleanPreferencesKey("manual_dismissed")
        val NAME_TEMPLATE = stringPreferencesKey("name_template")
        val AUTO_NAME_TEXT = booleanPreferencesKey("auto_name_from_text")
        val AUTO_BACKUP = booleanPreferencesKey("auto_backup_enabled")
        val AUTO_BACKUP_PASS = stringPreferencesKey("auto_backup_pass_enc")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val OFFLINE_ONLY = booleanPreferencesKey("offline_only_mode")
        val ICON_SHAPE = stringPreferencesKey("icon_preview_shape")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val VAULT_BIOMETRIC_ENABLED = booleanPreferencesKey("vault_biometric_enabled")
        val AUTO_LOCK_ON_BG = booleanPreferencesKey("auto_lock_on_background")
        val VAULT_PIN_HASH = stringPreferencesKey("vault_pin_hash")
        val VAULT_PIN_SALT = stringPreferencesKey("vault_pin_salt")
        val RECOVERY_CODE_HASH = stringPreferencesKey("recovery_code_hash")
        val RECOVERY_CODE_SALT = stringPreferencesKey("recovery_code_salt")
        val SECURITY_QUESTION = stringPreferencesKey("security_question")
        val SECURITY_ANSWER_HASH = stringPreferencesKey("security_answer_hash")
        val SECURITY_ANSWER_SALT = stringPreferencesKey("security_answer_salt")
        val AUTO_SAVE_PUBLIC = booleanPreferencesKey("auto_save_to_public_folder")
        val WEBDAV_URL = stringPreferencesKey("webdav_url")
        val WEBDAV_USER = stringPreferencesKey("webdav_user")
        val WEBDAV_PASS_ENC = stringPreferencesKey("webdav_pass_enc")
        val SAF_SYNC_TREE_URI = stringPreferencesKey("saf_sync_tree_uri")
        val SYNC_WIFI_ONLY = booleanPreferencesKey("sync_wifi_only")
        val LAST_SYNC_AT = longPreferencesKey("last_sync_at")
        val HIGH_CONTRAST_MODE = booleanPreferencesKey("high_contrast_mode")
        val LARGE_TOUCH_TARGETS = booleanPreferencesKey("large_touch_targets")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val mode = prefs[Keys.THEME_MODE]?.let {
            runCatching { ThemeMode.valueOf(it) }.getOrNull()
        } ?: ThemeMode.SYSTEM

        val shape = prefs[Keys.ICON_SHAPE]?.let {
            runCatching { IconPreviewShape.valueOf(it) }.getOrNull()
        } ?: IconPreviewShape.CIRCLE

        val decryptedPass = prefs[Keys.WEBDAV_PASS_ENC]?.let(::decryptSecret).orEmpty()

        AppSettings(
            themeMode = mode,
            offlineOnlyMode = prefs[Keys.OFFLINE_ONLY] ?: true,
            previewShape = shape,
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            vaultBiometricEnabled = prefs[Keys.VAULT_BIOMETRIC_ENABLED] ?: true,
            autoLockOnBackground = prefs[Keys.AUTO_LOCK_ON_BG] ?: true,
            vaultPinHash = prefs[Keys.VAULT_PIN_HASH] ?: "",
            vaultPinSalt = prefs[Keys.VAULT_PIN_SALT] ?: "",
            recoveryCodeHash = prefs[Keys.RECOVERY_CODE_HASH] ?: "",
            recoveryCodeSalt = prefs[Keys.RECOVERY_CODE_SALT] ?: "",
            securityQuestion = prefs[Keys.SECURITY_QUESTION] ?: "",
            securityAnswerHash = prefs[Keys.SECURITY_ANSWER_HASH] ?: "",
            securityAnswerSalt = prefs[Keys.SECURITY_ANSWER_SALT] ?: "",
            autoSaveToPublicFolder = prefs[Keys.AUTO_SAVE_PUBLIC] ?: false,
            webdavUrl = prefs[Keys.WEBDAV_URL] ?: "",
            webdavUsername = prefs[Keys.WEBDAV_USER] ?: "",
            webdavPassword = decryptedPass,
            safSyncTreeUri = prefs[Keys.SAF_SYNC_TREE_URI] ?: "",
            syncWifiOnly = prefs[Keys.SYNC_WIFI_ONLY] ?: true,
            lastSyncAt = prefs[Keys.LAST_SYNC_AT] ?: 0L,
            highContrastMode = prefs[Keys.HIGH_CONTRAST_MODE] ?: false,
            largeTouchTargets = prefs[Keys.LARGE_TOUCH_TARGETS] ?: false,
            defaultFilter = prefs[Keys.DEFAULT_FILTER] ?: "ORIGINAL",
            manualDismissed = prefs[Keys.MANUAL_DISMISSED] ?: false,
            nameTemplate = prefs[Keys.NAME_TEMPLATE] ?: com.papiroscan.app.core.ai.NameTemplate.DEFAULT,
            autoNameFromText = prefs[Keys.AUTO_NAME_TEXT] ?: true,
            autoBackupEnabled = prefs[Keys.AUTO_BACKUP] ?: false,
            autoBackupPasswordEnc = prefs[Keys.AUTO_BACKUP_PASS] ?: ""
        )
    }

    suspend fun setNameTemplate(template: String) {
        context.settingsDataStore.edit { it[Keys.NAME_TEMPLATE] = template.take(80) }
    }

    suspend fun setAutoNameFromText(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_NAME_TEXT] = enabled }
    }

    /** Activa/desactiva el respaldo automático. La contraseña se guarda cifrada con el Keystore. */
    suspend fun setAutoBackup(enabled: Boolean, password: String?) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_BACKUP] = enabled
            if (enabled && password != null) prefs[Keys.AUTO_BACKUP_PASS] = com.papiroscan.app.core.security.KeystoreSecret.encrypt(password)
            if (!enabled) prefs.remove(Keys.AUTO_BACKUP_PASS)
        }
    }

    suspend fun setDefaultFilter(presetName: String) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.DEFAULT_FILTER] = presetName }
    }

    suspend fun setManualDismissed(dismissed: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.MANUAL_DISMISSED] = dismissed }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setOfflineOnly(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.OFFLINE_ONLY] = enabled
        }
    }

    suspend fun setPreviewShape(shape: IconPreviewShape) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ICON_SHAPE] = shape.name
        }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.APP_LOCK_ENABLED] = enabled
        }
    }

    suspend fun setVaultBiometricEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.VAULT_BIOMETRIC_ENABLED] = enabled
        }
    }

    suspend fun setAutoLockOnBackground(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_LOCK_ON_BG] = enabled
        }
    }

    suspend fun setAutoSaveToPublicFolder(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_SAVE_PUBLIC] = enabled
        }
    }

    suspend fun setVaultPin(pin: String) {
        setVaultPinWithRecovery(pin = pin, question = null, answer = null)
    }

    suspend fun setVaultPinWithRecovery(
        pin: String,
        question: String? = null,
        answer: String? = null
    ): String {
        val pinCreds = VaultCryptoManager.createPinHash(pin)
        val recoveryCode = generateRecoveryCodeString()
        val recCreds = VaultCryptoManager.createPinHash(normalizeRecoveryCode(recoveryCode))
        val cleanQ = question?.trim().orEmpty()
        val cleanA = answer?.trim()?.lowercase().orEmpty()
        val ansCreds = if (cleanQ.isNotEmpty() && cleanA.isNotEmpty()) {
            VaultCryptoManager.createPinHash(cleanA)
        } else {
            null
        }

        context.settingsDataStore.edit { prefs ->
            prefs[Keys.VAULT_PIN_HASH] = pinCreds.hashBase64
            prefs[Keys.VAULT_PIN_SALT] = pinCreds.saltBase64
            prefs[Keys.RECOVERY_CODE_HASH] = recCreds.hashBase64
            prefs[Keys.RECOVERY_CODE_SALT] = recCreds.saltBase64
            if (ansCreds != null) {
                prefs[Keys.SECURITY_QUESTION] = cleanQ
                prefs[Keys.SECURITY_ANSWER_HASH] = ansCreds.hashBase64
                prefs[Keys.SECURITY_ANSWER_SALT] = ansCreds.saltBase64
            }
        }
        return recoveryCode
    }

    suspend fun regenerateRecoveryCode(): String {
        val recoveryCode = generateRecoveryCodeString()
        val recCreds = VaultCryptoManager.createPinHash(normalizeRecoveryCode(recoveryCode))
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.RECOVERY_CODE_HASH] = recCreds.hashBase64
            prefs[Keys.RECOVERY_CODE_SALT] = recCreds.saltBase64
        }
        return recoveryCode
    }

    suspend fun setSecurityQuestion(question: String, answer: String) {
        val cleanQ = question.trim()
        val cleanA = answer.trim().lowercase()
        if (cleanQ.isEmpty() || cleanA.isEmpty()) return
        val ansCreds = VaultCryptoManager.createPinHash(cleanA)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SECURITY_QUESTION] = cleanQ
            prefs[Keys.SECURITY_ANSWER_HASH] = ansCreds.hashBase64
            prefs[Keys.SECURITY_ANSWER_SALT] = ansCreds.saltBase64
        }
    }

    fun verifyRecoveryCode(inputCode: String, settings: AppSettings): Boolean {
        if (!settings.hasRecoveryCode) return false
        return VaultCryptoManager.verifyPin(
            pin = normalizeRecoveryCode(inputCode),
            storedHashBase64 = settings.recoveryCodeHash,
            storedSaltBase64 = settings.recoveryCodeSalt
        )
    }

    fun verifySecurityAnswer(inputAnswer: String, settings: AppSettings): Boolean {
        if (!settings.hasSecurityQuestion) return false
        return VaultCryptoManager.verifyPin(
            pin = inputAnswer.trim().lowercase(),
            storedHashBase64 = settings.securityAnswerHash,
            storedSaltBase64 = settings.securityAnswerSalt
        )
    }

    suspend fun clearVaultPin() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.VAULT_PIN_HASH)
            prefs.remove(Keys.VAULT_PIN_SALT)
            prefs.remove(Keys.RECOVERY_CODE_HASH)
            prefs.remove(Keys.RECOVERY_CODE_SALT)
            prefs.remove(Keys.SECURITY_QUESTION)
            prefs.remove(Keys.SECURITY_ANSWER_HASH)
            prefs.remove(Keys.SECURITY_ANSWER_SALT)
        }
    }

    suspend fun setWebdavConfig(url: String, username: String, password: String) {
        val cleanUrl = url.trim().trimEnd('/')
        val cleanUser = username.trim()
        val encPass = if (password.isNotEmpty()) encryptSecret(password) else ""
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.WEBDAV_URL] = cleanUrl
            prefs[Keys.WEBDAV_USER] = cleanUser
            if (encPass.isNotEmpty()) {
                prefs[Keys.WEBDAV_PASS_ENC] = encPass
            } else {
                prefs.remove(Keys.WEBDAV_PASS_ENC)
            }
        }
    }

    suspend fun clearWebdavConfig() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.WEBDAV_URL)
            prefs.remove(Keys.WEBDAV_USER)
            prefs.remove(Keys.WEBDAV_PASS_ENC)
        }
    }

    suspend fun setSafSyncTreeUri(uriString: String) {
        context.settingsDataStore.edit { prefs ->
            if (uriString.isBlank()) {
                prefs.remove(Keys.SAF_SYNC_TREE_URI)
            } else {
                prefs[Keys.SAF_SYNC_TREE_URI] = uriString
            }
        }
    }

    suspend fun setSyncWifiOnly(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_WIFI_ONLY] = enabled
        }
    }

    suspend fun setLastSyncAt(timestamp: Long) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_AT] = timestamp
        }
    }

    suspend fun setHighContrastMode(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.HIGH_CONTRAST_MODE] = enabled
        }
    }

    suspend fun setLargeTouchTargets(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.LARGE_TOUCH_TARGETS] = enabled
        }
    }

    private fun generateRecoveryCodeString(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rng = SecureRandom()
        fun block(len: Int): String = buildString(len) {
            repeat(len) { append(alphabet[rng.nextInt(alphabet.length)]) }
        }
        return "PAPIRO-${block(4)}-${block(4)}"
    }

    private fun normalizeRecoveryCode(raw: String): String =
        raw.trim().uppercase().replace(" ", "").replace("-", "")

    private fun encryptSecret(plain: String): String = runCatching {
        val cipherBytes = VaultCryptoManager.encryptBytes(plain.toByteArray(Charsets.UTF_8))
        Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
    }.getOrDefault("")

    private fun decryptSecret(encoded: String): String = runCatching {
        if (encoded.isBlank()) return ""
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        VaultCryptoManager.decryptBytes(bytes).toString(Charsets.UTF_8)
    }.getOrDefault("")
}
