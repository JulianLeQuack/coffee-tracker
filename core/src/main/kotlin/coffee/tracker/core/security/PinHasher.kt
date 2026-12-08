package coffee.tracker.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Hashes PINs as `pbkdf2$<iterations>$<saltB64>$<hashB64>` (PBKDF2WithHmacSHA256, random salt).
 *
 * The iteration count is deliberately low: every login checks up to ~50 users and the app is for private use.
 */
class PinHasher(
    private val random: SecureRandom = SecureRandom(),
    private val iterations: Int = DEFAULT_ITERATIONS,
) {
    /** Returns a salted hash of [pin]; two calls with the same PIN yield different strings. */
    fun hash(pin: String): String {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val hash = derive(pin, salt, iterations)
        val b64 = Base64.getEncoder()
        return "$PREFIX$SEP$iterations$SEP${b64.encodeToString(salt)}$SEP${b64.encodeToString(hash)}"
    }

    /** Checks [pin] against [storedHash] in constant time. Malformed hashes never match. */
    fun verify(pin: String, storedHash: String): Boolean {
        val parts = storedHash.split(SEP)
        if (parts.size != 4 || parts[0] != PREFIX) return false
        val iter = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: return false
        return try {
            val dec = Base64.getDecoder()
            val salt = dec.decode(parts[2])
            val expected = dec.decode(parts[3])
            MessageDigest.isEqual(expected, derive(pin, salt, iter))
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun derive(pin: String, salt: ByteArray, iter: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iter, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        const val DEFAULT_ITERATIONS = 10_000
        private const val PREFIX = "pbkdf2"
        private const val SEP = "$"
        private const val ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val SALT_BYTES = 16
        private const val KEY_BITS = 256
    }
}
