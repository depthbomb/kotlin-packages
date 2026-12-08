package io.github.depthbomb.cuid

import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.atomic.AtomicLong

/**
 * A reusable, thread-safe generator of lowercase CUID2 strings. Shorter identifiers have a higher collision
 * probability.
 *
 * @constructor Creates an independent generator with the requested length and fingerprint.
 * @param length Total number of characters, including the initial letter.
 * @param fingerprint Host or application identity to mix into each ID. Null derives a process fingerprint
 *   using fresh entropy.
 * @throws IllegalArgumentException if [length] is outside 2 through 32.
 */
public class Cuid2Generator @JvmOverloads public constructor(
    /** Number of ASCII characters produced by each call to [createId]. */
    public val length: Int = Cuid2.DEFAULT_LENGTH,
    fingerprint: String? = null,
) {
    init {
        require(length in Cuid2.MIN_LENGTH..Cuid2.MAX_LENGTH) { "Length must be between 2 and 32. Received $length" }
    }

    private val counter = AtomicLong(withState { initialCount() })
    private val fingerprintBytes = fingerprint?.let(::encodeFingerprint) ?: withState { newFingerprint() }

    /**
     * Returns a new identifier of [length] characters using fresh entropy, current time, the generator's
     * fingerprint and its advancing counter.
     */
    public fun createId(): String = withState {
        createId(length, fingerprintBytes, System.currentTimeMillis(), counter.getAndIncrement())
    }
}

// The library owns the buffers. Long-lived callers can unload it, and short-lived threads reuse the buffers.
private val states = Array(2 * Integer.highestOneBit(Runtime.getRuntime().availableProcessors())) {
    lazy(LazyThreadSafetyMode.NONE) { GeneratorState() }
}

private inline fun <T> withState(block: GeneratorState.() -> T): T {
    val slot = states[System.identityHashCode(Thread.currentThread()) and states.lastIndex]
    return synchronized(slot) { block(slot.value) }
}

internal fun encodeFingerprint(value: String): ByteArray {
    if (value.none(Char::isSurrogate)) {
        return value.encodeToByteArray()
    }

    // JavaScript's TextEncoder replaces each unpaired surrogate with U+FFFD.
    val encoder = Charsets.UTF_8.newEncoder().replaceWith("\uFFFD".toByteArray(Charsets.UTF_8))
    encoder.onMalformedInput(CodingErrorAction.REPLACE)
    val bytes = encoder.encode(CharBuffer.wrap(value))
    return ByteArray(bytes.remaining()).also { bytes.get(it) }
}
