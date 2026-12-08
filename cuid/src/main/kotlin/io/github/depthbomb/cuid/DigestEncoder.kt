package io.github.depthbomb.cuid

import java.math.BigInteger

private const val CHUNK_DIGITS = 8
private const val CHUNK_RADIX = 2_821_109_907_456L // 36^8
private const val WORDS = 32
private const val MAX_CARRY = WORDS * 0xffffL
internal const val DIGITS: String = "0123456789abcdefghijklmnopqrstuvwxyz"

// Column k contains digit k of each binary word's place value, expressed in base 36^8.
private val columns = Array((100 + CHUNK_DIGITS - 1) / CHUNK_DIGITS) { column ->
    val radix = BigInteger.valueOf(CHUNK_RADIX)
    val divisor = radix.pow(column)
    val weights = LongArray(WORDS) { word ->
        BigInteger.ONE.shiftLeft(16 * (WORDS - 1 - word)).divide(divisor).mod(radix).toLong()
    }
    weights.copyOf(weights.indexOfLast { it != 0L } + 1)
}

/** Converts a 512-bit unsigned digest to the leading digits of its unpadded base-36 representation. */
internal class DigestEncoder internal constructor() {
    // A SHA3-512 digest fits in 100 base-36 digits.
    private val chunks = LongArray(columns.size)
    private val digits = ByteArray(Cuid2.MAX_LENGTH + 2 * CHUNK_DIGITS)

    /** Skips the leading digit. For IDs, [letter] replaces the next digit. */
    internal fun prefix(digest: ByteArray, length: Int, letter: Byte? = null): String? {
        val firstByte = digest.indexOfFirst { it != 0.toByte() }
        if (firstByte < 0) {
            return null
        }

        // 36^8 < 2^42. Each full 42 bits below the first set bit guarantees eight base-36 digits.
        val fullChunks = (digest.lastIndex - firstByte) * 8 / 42
        val neededChunks = (length + CHUNK_DIGITS - 1) / CHUNK_DIGITS
        val firstChunk = (fullChunks - neededChunks).coerceAtLeast(0)
        var chunk = convert(digest, firstChunk)
        writeChunk(chunks[chunk], 0)

        var firstDigit = 0
        while (firstDigit < CHUNK_DIGITS - 1 && digits[firstDigit] == '0'.code.toByte()) {
            firstDigit++
        }

        val start = firstDigit + 1
        var end = CHUNK_DIGITS
        while (end < start + length) {
            if (--chunk < firstChunk) {
                return null
            }

            writeChunk(chunks[chunk], end)
            end += CHUNK_DIGITS
        }

        if (letter != null) {
            digits[start] = letter
        }

        return String(digits, start, length, Charsets.ISO_8859_1)
    }

    private fun convert(digest: ByteArray, firstChunk: Int): Int {
        var carry = carryInto(digest, firstChunk)
        var highest = firstChunk
        for (column in firstChunk..<columns.size) {
            val value = columnSum(digest, column) + carry
            carry = value / CHUNK_RADIX
            chunks[column] = value - carry * CHUNK_RADIX
            if (chunks[column] != 0L) {
                highest = column
            }
        }

        return highest
    }

    private fun carryInto(digest: ByteArray, column: Int): Long {
        if (column == 0) {
            return 0
        }

        // An incoming carry is at most the sum of 32 unsigned words. Visit the next lower
        // column only if that carry could change the quotient.
        val sum = columnSum(digest, column - 1)
        if (sum % CHUNK_RADIX < CHUNK_RADIX - MAX_CARRY) {
            return sum / CHUNK_RADIX
        }

        return (sum + carryInto(digest, column - 1)) / CHUNK_RADIX
    }

    private fun columnSum(digest: ByteArray, column: Int): Long {
        // The sum plus its incoming carry is at most 32 * 65535 * 36^8, which fits in a Long.
        val weights = columns[column]
        var sum = 0L
        for (word in weights.indices) {
            val offset = word * 2
            val value = ((digest[offset].toInt() and 0xff) shl 8) or (digest[offset + 1].toInt() and 0xff)
            sum += value * weights[word]
        }

        return sum
    }

    private fun writeChunk(chunk: Long, offset: Int) {
        var value = chunk
        for (index in offset + CHUNK_DIGITS - 1 downTo offset) {
            digits[index] = DIGITS[(value % 36).toInt()].code.toByte()
            value /= 36
        }
    }
}
