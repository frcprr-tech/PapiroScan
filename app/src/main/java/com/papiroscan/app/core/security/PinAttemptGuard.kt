package com.papiroscan.app.core.security

import android.content.Context

/**
 * Límite de intentos para PIN, código de recuperación y respuesta de seguridad (comparten contador).
 * Tras 5 fallos seguidos bloquea 30 s; cada bloqueo siguiente dura el doble (máx. 1 hora).
 * El contador sobrevive a cerrar la app, así que no se puede "reiniciar" probando de nuevo.
 */
object PinAttemptGuard {
    private const val PREFS = "pin_guard"
    private const val FREE_ATTEMPTS = 5
    private const val BASE_LOCK_MS = 30_000L
    private const val MAX_LOCK_MS = 3_600_000L

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Milisegundos que faltan de bloqueo (0 si se puede intentar). */
    fun remainingLockMs(context: Context): Long {
        val until = prefs(context).getLong("until", 0L)
        val now = System.currentTimeMillis()
        // Si alguien atrasa el reloj del teléfono, el bloqueo no se acorta: se limita a su duración máxima
        return (until - now).coerceIn(0L, MAX_LOCK_MS)
    }

    fun recordFailure(context: Context) {
        val p = prefs(context)
        val failures = p.getInt("failures", 0) + 1
        val edit = p.edit().putInt("failures", failures)
        if (failures >= FREE_ATTEMPTS) {
            val lockouts = p.getInt("lockouts", 0)
            val lockMs = (BASE_LOCK_MS shl lockouts.coerceAtMost(7)).coerceAtMost(MAX_LOCK_MS)
            edit.putLong("until", System.currentTimeMillis() + lockMs)
                .putInt("lockouts", lockouts + 1)
                .putInt("failures", 0)
        }
        edit.apply()
    }

    fun recordSuccess(context: Context) {
        prefs(context).edit().clear().apply()
    }

    /** Ejecuta la verificación respetando el bloqueo. Devuelve null si está bloqueado. */
    inline fun guarded(context: Context, verify: () -> Boolean): Boolean? {
        if (remainingLockMs(context) > 0) return null
        val ok = verify()
        if (ok) recordSuccess(context) else recordFailure(context)
        return ok
    }

    fun lockMessage(context: Context): String {
        val s = ((remainingLockMs(context) + 999) / 1000).coerceAtLeast(1)
        return if (s >= 120) "Demasiados intentos. Espera ${(s + 59) / 60} min." else "Demasiados intentos. Espera $s s."
    }
}
