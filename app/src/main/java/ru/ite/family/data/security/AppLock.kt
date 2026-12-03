package ru.ite.family.data.security

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Локальная защита приложения (BR-005 R10–R13): PIN 4 цифры и биометрия.
 *
 * PIN никогда не хранится: в prefs лежат только соль и PBKDF2-хэш. Сервер о защите
 * не знает — на нём этих данных нет.
 */
class AppLock(context: Context) {
    private val prefs = context.getSharedPreferences("family_security", Context.MODE_PRIVATE)

    val isEnabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, false)

    val biometricEnabled: Boolean get() = prefs.getBoolean(KEY_BIOMETRIC, false)

    /** Метка времени, до которой ввод PIN заблокирован после 5 неудач. */
    val lockUntil: Long get() = prefs.getLong(KEY_LOCK_UNTIL, 0L)

    val attemptsLeft: Int
        get() = (MAX_ATTEMPTS - prefs.getInt(KEY_ATTEMPTS, 0)).coerceIn(0, MAX_ATTEMPTS)

    fun setPin(pin: String) {
        val salt = ByteArray(SALT_SIZE).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString(KEY_SALT, salt.toHex())
            .putString(KEY_HASH, hash(pin, salt).toHex())
            .putBoolean(KEY_ENABLED, true)
            .putInt(KEY_ATTEMPTS, 0)
            .putLong(KEY_LOCK_UNTIL, 0L)
            .apply()
    }

    /** Проверяет PIN и ведёт счётчик попыток; при 5 неудачах — пауза на минуту. */
    fun verifyPin(pin: String): Boolean {
        val salt = prefs.getString(KEY_SALT, null)?.hexToBytes() ?: return false
        val expected = prefs.getString(KEY_HASH, null)?.hexToBytes() ?: return false
        val actual = hash(pin, salt)
        val ok = MessageDigest.isEqual(expected, actual)
        if (ok) {
            prefs.edit().putInt(KEY_ATTEMPTS, 0).putLong(KEY_LOCK_UNTIL, 0L).apply()
        } else {
            val attempts = prefs.getInt(KEY_ATTEMPTS, 0) + 1
            if (attempts >= MAX_ATTEMPTS) {
                prefs.edit()
                    .putInt(KEY_ATTEMPTS, 0)
                    .putLong(KEY_LOCK_UNTIL, System.currentTimeMillis() + LOCK_MS)
                    .apply()
            } else {
                prefs.edit().putInt(KEY_ATTEMPTS, attempts).apply()
            }
        }
        return ok
    }

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC, enabled && isEnabled).apply()
    }

    /** Выключает защиту и стирает PIN/биометрию (вызывать после успешной проверки). */
    fun disable() {
        prefs.edit().clear().apply()
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec)
            .encoded
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray =
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private companion object {
        const val KEY_ENABLED = "lock_enabled"
        const val KEY_SALT = "pin_salt"
        const val KEY_HASH = "pin_hash"
        const val KEY_BIOMETRIC = "biometric_enabled"
        const val KEY_ATTEMPTS = "pin_attempts"
        const val KEY_LOCK_UNTIL = "pin_lock_until"

        const val SALT_SIZE = 16
        const val ITERATIONS = 120_000
        const val KEY_BITS = 256
        const val MAX_ATTEMPTS = 5
        const val LOCK_MS = 60_000L
    }
}
