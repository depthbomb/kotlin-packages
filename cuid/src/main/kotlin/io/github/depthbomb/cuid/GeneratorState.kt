package io.github.depthbomb.cuid

import java.security.MessageDigest
import java.security.SecureRandom

private const val INITIAL_COUNT_BOUND = 476_782_367
private const val MAX_LONG_DIGITS = 14 // 13 base-36 digits and an optional minus sign

private val randomLetters = randomAlphabet("abcdefghijklmnopqrstuvwxyz")
private val randomDigits = randomAlphabet(DIGITS)

private val processIdentity: ByteArray by lazy {
    try {
        val process = ProcessHandle.current()
        "${process.pid()}:${process.info().startInstant().orElse(null)}".encodeToByteArray()
    } catch (_: SecurityException) {
        // A restricted JVM can still derive its fingerprint from the fresh random salt.
        byteArrayOf()
    } catch (_: UnsupportedOperationException) {
        byteArrayOf()
    }
}

private fun randomAlphabet(symbols: String): ByteArray {
    // Reject the incomplete final group so every symbol has the same number of input bytes.
    val limit = 256 - 256 % symbols.length
    return ByteArray(256) { index ->
        if (index < limit) {
            symbols[index % symbols.length].code.toByte()
        } else {
            -1
        }
    }
}

/** Mutable hashing and entropy buffers. The owner holds the slot lock during use. */
internal class GeneratorState internal constructor(private val random: SecureRandom = SecureRandom()) {
    private val sha3 = MessageDigest.getInstance("SHA3-512")
    private val randomBytes = ByteArray(256)
    private var randomOffset = randomBytes.size
    private val input = ByteArray(2 * MAX_LONG_DIGITS + Cuid2.MAX_LENGTH)
    private val digest = ByteArray(64)
    private val encoder = DigestEncoder()

    internal fun initialCount(): Long = random.nextInt(INITIAL_COUNT_BOUND).toLong()

    internal fun newFingerprint(): ByteArray {
        while (true) {
            fillSalt(0, Cuid2.MAX_LENGTH)
            sha3.update(processIdentity)
            sha3.update(input, 0, Cuid2.MAX_LENGTH)
            sha3.digest(digest, 0, digest.size)
            val fingerprint = encoder.prefix(digest, Cuid2.MAX_LENGTH)
            if (fingerprint != null) {
                return fingerprint.encodeToByteArray()
            }
        }
    }

    internal fun createId(length: Int, fingerprint: ByteArray, time: Long, count: Long): String {
        val countStart = writeLong(count, input.size)
        val saltStart = countStart - length
        val timeStart = writeLong(time, saltStart)

        while (true) {
            val letter = nextSymbol(randomLetters)
            fillSalt(saltStart, countStart)
            sha3.update(input, timeStart, input.size - timeStart)
            sha3.update(fingerprint)
            sha3.digest(digest, 0, digest.size)

            val id = encoder.prefix(digest, length, letter)
            if (id != null) {
                return id
            }
        }
    }

    private fun writeLong(number: Long, end: Int): Int {
        // Accumulating in the negative range also handles Long.MIN_VALUE.
        var value = number
        if (value > 0) {
            value = -value
        }

        var index = end
        do {
            input[--index] = DIGITS[-(value % 36).toInt()].code.toByte()
            value /= 36
        } while (value != 0L)

        if (number < 0) {
            input[--index] = '-'.code.toByte()
        }

        return index
    }

    private fun fillSalt(start: Int, end: Int) {
        for (index in start..<end) {
            input[index] = nextSymbol(randomDigits)
        }
    }

    private fun nextSymbol(alphabet: ByteArray): Byte {
        while (true) {
            if (randomOffset == randomBytes.size) {
                random.nextBytes(randomBytes)
                randomOffset = 0
            }

            val symbol = alphabet[randomBytes[randomOffset++].toInt() and 0xff]
            if (symbol >= 0) {
                return symbol
            }
        }
    }
}
