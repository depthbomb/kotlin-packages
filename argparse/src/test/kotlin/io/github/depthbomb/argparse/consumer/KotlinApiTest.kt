package io.github.depthbomb.argparse.consumer

import io.github.depthbomb.argparse.argParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class KotlinApiTest {
    private val parser = argParser {
        flag("--verbose", "-v")
        option("--output", "-o")
    }

    @Test
    fun readsCountsAndOrderedValuesByCanonicalName() {
        val result = parser.parse(arrayOf("input", "-vvofirst", "--output=second", "--", "-v"))
        assertEquals(listOf("input", "-v"), result.positionals)
        assertEquals(2, result.flagCount("--verbose"))
        assertEquals(listOf("first", "second"), result.optionValues("--output"))
        assertSame(result.options.getValue("--output"), result.optionValues("--output"))

        val empty = parser.parse(emptyList())
        assertEquals(0, empty.flagCount("--verbose"))
        assertEquals(emptyList(), empty.optionValues("--output"))
    }

    @Test
    fun consumesOneShotIterablesOnceAndKeepsAnIndependentResult() {
        val tokens = mutableListOf("-v", "-o", "file", "--", "-v")
        var iterations = 0
        val once = Iterable {
            check(++iterations == 1)
            tokens.iterator()
        }
        val fromList = parser.parse(tokens)
        val fromIterable = parser.parse(once)
        tokens.clear()

        assertEquals(1, iterations)
        assertEquals(fromList.flags, fromIterable.flags)
        assertEquals(mapOf("--output" to listOf("file")), fromIterable.options)
        assertEquals(listOf("-v"), fromIterable.positionals)
        assertEquals(fromList.positionals, fromIterable.positionals)
    }

    @Test
    fun usesTheSameValidationForDeclarationsAndInput() {
        assertFailsWith<IllegalArgumentException> {
            argParser {
                flag("-v")
                option("--value", "-v")
            }
        }
        val input = listOf("-vo", "--")
        val arrayError = assertFailsWith<IllegalArgumentException> { parser.parse(input.toTypedArray()) }
        val listError = assertFailsWith<IllegalArgumentException> { parser.parse(input) }
        assertEquals(arrayError.message, listError.message)
    }
}
