package com.example.data.security

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Profile PIN (4–12 numeric digits), one-time 10-digit numeric recovery code,
 * and silent constant-time SHA-256 master recovery verification.
 *
 * Plaintext PINs, recovery codes, and the master code are NEVER persisted or logged.
 */
object ProfileSecurityManager {
    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 12
    const val RESET_CODE_LENGTH = 10
    /** Unlock & recovery fields silently accept up to 14 digits without exposing any hint. */
    const val MAX_UNLOCK_INPUT_LENGTH = 14

    private const val HASH_PREFIX = "v2:"
    private const val MASTER_RECOVERY_SHA256 =
        "14f324556fa5b63545a882bf66fa5477d4c2a35c0df9d937091496a9e77f0d2f"

    private val secureRandom = SecureRandom()

    data class PinSetupArtifacts(
        val pinHash: String,
        val recoveryCodeHash: String,
        val oneTimeRecoveryCodePlain: String
    )

    fun isValidNewPin(rawPin: String): Boolean {
        val trimmed = rawPin.trim()
        return trimmed.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && trimmed.all { it in '0'..'9' }
    }

    fun pinValidationError(pin: String, confirmPin: String? = null): String? {
        val trimmed = pin.trim()
        if (trimmed.isEmpty()) return "Lütfen 4 ile 12 hane arasında sayısal şifre girin."
        if (!trimmed.all { it in '0'..'9' }) return "Profil şifresi yalnızca rakamlardan (0-9) oluşmalıdır."
        if (trimmed.length < MIN_PIN_LENGTH || trimmed.length > MAX_PIN_LENGTH) {
            return "Profil şifresi 4 ile 12 hane arasında olmalıdır."
        }
        if (confirmPin != null && trimmed != confirmPin.trim()) {
            return "Girilen şifreler eşleşmiyor."
        }
        return null
    }

    /** Generates a cryptographically secure 10-digit numeric reset code. */
    fun generateOneTimeResetCode(): String {
        val sb = StringBuilder(RESET_CODE_LENGTH)
        repeat(RESET_CODE_LENGTH) {
            sb.append(secureRandom.nextInt(10))
        }
        return sb.toString()
    }

    /** Formats a 10-digit code as "XXXXX - XXXXX" for clear note-taking readability. */
    fun formatResetCodeDisplay(code: String): String {
        val digits = normalizeDigits(code)
        return if (digits.length == RESET_CODE_LENGTH) {
            "${digits.substring(0, 5)} - ${digits.substring(5)}"
        } else {
            digits
        }
    }

    /**
     * Validates a new 4–12 digit PIN, generates a fresh 10-digit recovery code,
     * and returns salted SHA-256 hashes alongside the one-time plaintext code to show once.
     */
    fun createPinSetup(newPin: String): PinSetupArtifacts {
        require(isValidNewPin(newPin)) { "Profil şifresi 4 ile 12 haneli sayı olmalıdır." }
        val cleanPin = newPin.trim()
        val resetCode = generateOneTimeResetCode()
        return PinSetupArtifacts(
            pinHash = hashSalted(cleanPin),
            recoveryCodeHash = hashSalted(resetCode),
            oneTimeRecoveryCodePlain = resetCode
        )
    }

    /**
     * Verifies a profile unlock input against the profile's stored PIN hash
     * (both salted v2 and legacy unsalted SHA-256) or the silent master digest.
     */
    fun verifyProfilePin(input: String, storedPinHash: String): Boolean {
        val digits = normalizeDigits(input)
        if (digits.isEmpty()) return false
        if (storedPinHash.isBlank()) return true
        if (matchesMasterDigest(digits)) return true
        return verifySaltedOrLegacy(digits, storedPinHash)
    }

    /**
     * Verifies a 10-digit recovery code (ignoring spaces/hyphens) against the
     * profile's stored recoveryCodeHash or the silent master digest.
     */
    fun verifyRecoveryCode(input: String, storedRecoveryCodeHash: String): Boolean {
        val digits = normalizeDigits(input)
        if (digits.isEmpty()) return false
        if (matchesMasterDigest(digits)) return true
        if (storedRecoveryCodeHash.isBlank()) return false
        return verifySaltedOrLegacy(digits, storedRecoveryCodeHash)
    }

    fun normalizeDigits(raw: String): String = raw.filter { it in '0'..'9' }

    fun hashSalted(secret: String): String {
        val saltBytes = ByteArray(16)
        secureRandom.nextBytes(saltBytes)
        val saltHex = saltBytes.joinToString("") { "%02x".format(it) }
        val digest = sha256Hex("$saltHex:$secret")
        return "$HASH_PREFIX$saltHex:$digest"
    }

    private fun verifySaltedOrLegacy(secret: String, storedHash: String): Boolean {
        val trimmed = storedHash.trim()
        if (trimmed.startsWith(HASH_PREFIX)) {
            val rest = trimmed.removePrefix(HASH_PREFIX)
            val sep = rest.indexOf(':')
            if (sep <= 0) return false
            val salt = rest.substring(0, sep)
            val expectedHex = rest.substring(sep + 1)
            val actualHex = sha256Hex("$salt:$secret")
            return constantTimeEquals(actualHex, expectedHex)
        }
        return constantTimeEquals(sha256Hex(secret), trimmed)
    }

    private fun matchesMasterDigest(digits: String): Boolean {
        if (digits.length != MAX_UNLOCK_INPUT_LENGTH) return false
        return constantTimeEquals(sha256Hex(digits), MASTER_RECOVERY_SHA256)
    }

    private fun sha256Hex(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        val ab = a.lowercase().toByteArray(Charsets.UTF_8)
        val bb = b.lowercase().toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(ab, bb)
    }
}
