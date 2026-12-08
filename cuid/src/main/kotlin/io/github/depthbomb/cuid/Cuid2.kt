package io.github.depthbomb.cuid

import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

/**
 * Generates CUID2 strings and checks their ASCII syntax. Use [Cuid2Generator] for a custom length or
 * fingerprint.
 */
public object Cuid2 {
    /** Shortest length accepted by the generator and validator, including the leading letter. */
    public const val MIN_LENGTH: Int = 2

    /** Length of IDs returned by [createId] and the default for [Cuid2Generator]. */
    public const val DEFAULT_LENGTH: Int = 24

    /** Maximum generator length and default upper bound for [isCuid]. */
    public const val MAX_LENGTH: Int = 32

    private val defaultGenerator by lazy { Cuid2Generator() }
    private val bodyAlphabet = BooleanArray(128) { it.toChar() in DIGITS }

    /** Returns a fresh lowercase, 24-character identifier from the shared thread-safe generator. */
    @JvmStatic
    public fun createId(): String = defaultGenerator.createId()

    /**
     * Checks that [id] starts with an ASCII lowercase letter and contains only ASCII lowercase letters or
     * digits thereafter. Length must be at least two and within [minLength] through [maxLength], inclusive.
     * Null and empty ranges return false. Supply equal bounds to require an exact length. A successful check
     * establishes syntax only.
     */
    @JvmStatic
    @JvmOverloads
    @OptIn(ExperimentalContracts::class)
    public fun isCuid(id: String?, minLength: Int = MIN_LENGTH, maxLength: Int = MAX_LENGTH): Boolean {
        contract { returns(true) implies (id != null) }

        if (id == null || id.length < MIN_LENGTH || id.length !in minLength..maxLength) {
            return false
        }

        if (id[0] !in 'a'..'z') {
            return false
        }

        for (index in 1..<id.length) {
            val code = id[index].code
            if (code >= bodyAlphabet.size || !bodyAlphabet[code]) {
                return false
            }
        }

        return true
    }
}
