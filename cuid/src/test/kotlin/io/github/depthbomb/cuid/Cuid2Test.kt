package io.github.depthbomb.cuid

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class Cuid2Test {
    @Test
    fun generatesEverySupportedLength() {
        val defaultId = Cuid2.createId()
        assertEquals(24, defaultId.length)
        assertTrue(Cuid2.isCuid(defaultId))

        for (length in 2..32) {
            val generator = Cuid2Generator(length, "my-host")
            repeat(40) {
                val id = generator.createId()
                assertEquals(length, id.length)
                assertTrue(id.matches(Regex("[a-z][0-9a-z]+")))
                assertTrue(Cuid2.isCuid(id, length, length))
            }
        }

        for (length in listOf(Int.MIN_VALUE, -1, 0, 1, 33, Int.MAX_VALUE)) {
            assertFailsWith<IllegalArgumentException> { Cuid2Generator(length) }
        }
    }

    @Test
    fun validatesAsciiAndLengthBounds() {
        for (invalid in listOf(null, "", "a", "0a", "aaA", "a_", "ab\n", "a ", "é0", "a０", "a".repeat(33))) {
            assertFalse(Cuid2.isCuid(invalid), invalid)
        }

        assertTrue(Cuid2.isCuid("z0"))
        assertTrue(Cuid2.isCuid("a9z", 2, 3))
        assertTrue(Cuid2.isCuid("z".repeat(32)))
        assertTrue(Cuid2.isCuid("a".repeat(40), 2, 40))
        assertFalse(Cuid2.isCuid("a", 1, 32))
        assertFalse(Cuid2.isCuid("z0", 3, 32))
        assertFalse(Cuid2.isCuid("a9z", 2, 2))
        assertFalse(Cuid2.isCuid("a9z", 3, 2))
    }

    @Test
    fun onlyAcceptsAsciiLettersAndDigits() {
        for (char in Char.MIN_VALUE..Char.MAX_VALUE) {
            assertEquals(char in 'a'..'z', Cuid2.isCuid("${char}0"))
            assertEquals(char in 'a'..'z' || char in '0'..'9', Cuid2.isCuid("a$char"))
        }
    }

    @Test
    fun generatorsCanBeSharedAcrossThreads() {
        val pool = Executors.newFixedThreadPool(8)
        val generator = Cuid2Generator(32, "shared")
        try {
            val work = List(8) {
                Callable {
                    List(2048) { index ->
                        if (index % 2 == 0) generator.createId() else Cuid2.createId()
                    }
                }
            }
            val ids = pool.invokeAll(work).flatMap { it.get() }
            assertEquals(ids.size, ids.toSet().size)
            assertTrue(ids.all { Cuid2.isCuid(it) })
        } finally {
            pool.shutdownNow()
        }
    }
}
