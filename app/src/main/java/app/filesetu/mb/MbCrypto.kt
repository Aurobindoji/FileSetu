package app.filesetu.mb

import java.security.MessageDigest
import java.util.Locale

/**
 * Cryptographic helpers kept 100% byte-for-byte compatible with v0.3.x–v0.5.7
 * so all existing person PIN hashes and receipt codes remain valid after upgrade.
 */
object MbCrypto {
    fun norm(s: String): String = s.trim().lowercase(Locale.ROOT)

    fun hashPin(saltKey: String, pin: String): String {
        val payload = "filesetu_mb_pin_v1|${norm(saltKey)}|${pin.trim()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(profile: PersonProfile, pin: String): Boolean {
        if (!profile.hasPin) return false
        val saltKey = profile.pinSalt.ifBlank { profile.name }
        return hashPin(saltKey, pin) == profile.pinHash
    }

    fun receiptCode(id: String, mbNumber: String, personName: String, timestamp: Long): String {
        val payload = "$id|${norm(mbNumber)}|${norm(personName)}|$timestamp"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        val hex = digest.take(3).joinToString("") { "%02X".format(it) }
        return "MB-$hex"
    }

    /**
     * Converts any ASCII or Unicode decimal digits (e.g. Devanagari ०-९) to ASCII '0'-'9',
     * returning null if any non-digit character is present or length exceeds 4.
     */
    fun filterPinInput(raw: String): String? {
        if (raw.length > 4) return null
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val d = Character.getNumericValue(ch)
            if (!ch.isDigit() || d !in 0..9) return null
            sb.append(('0'.code + d).toChar())
        }
        return sb.toString()
    }
}
