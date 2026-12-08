package io.github.depthbomb.argparse

import java.util.Collections
import java.util.Map.of as immutableMapOf

/** Command lines with few distinct flags can count directly in encounter order without boxing each increment. */
internal class FlagCounts {
    private val names = arrayOfNulls<String>(4)
    private val counts = IntArray(names.size)
    private var size = 0
    private var many: LinkedHashMap<String, Int>? = null

    internal fun add(name: String, amount: Int) {
        val existing = many
        if (existing != null) {
            existing[name] = checkedSum(name, existing.getOrDefault(name, 0), amount)
            return
        }

        for (index in 0 until size) {
            // Every alias resolves to the same canonical name object.
            if (names[index] == name) {
                counts[index] = checkedSum(name, counts[index], amount)
                return
            }
        }

        if (size < names.size) {
            names[size] = name
            counts[size] = amount
            size++
        } else {
            val expanded = toMap()
            expanded[name] = amount
            many = expanded
        }
    }

    /** Called once after the last token. */
    internal fun freeze(): Map<String, Int> {
        if (size == 1) {
            return immutableMapOf(names[0]!!, counts[0])
        }

        return Collections.unmodifiableMap(many ?: toMap())
    }

    private fun toMap(): LinkedHashMap<String, Int> {
        val result = LinkedHashMap<String, Int>(8)
        for (index in 0 until size) {
            result[names[index]!!] = counts[index]
        }

        return result
    }

    private fun checkedSum(name: String, previous: Int, amount: Int): Int {
        require(previous <= Int.MAX_VALUE - amount) { "Too many occurrences of flag '$name'" }
        return previous + amount
    }
}
