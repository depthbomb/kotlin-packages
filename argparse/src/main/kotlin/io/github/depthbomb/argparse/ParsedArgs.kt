package io.github.depthbomb.argparse

import java.util.Collections
import java.util.List.copyOf
import java.util.Map.of as immutableMapOf
import java.util.Objects

/** An immutable snapshot of a command line. Only options and flags that occurred have entries. */
public class ParsedArgs private constructor(
    /** Counts keyed by the first spelling in each flag declaration, in order of first occurrence. */
    public val flags: Map<String, Int>,
    /** All values for each option, in encounter order, keyed by its first declared spelling. */
    public val options: Map<String, List<String>>,
    /** Positional arguments in command-line order, including everything after the delimiter. */
    public val positionals: List<String>
) {
    internal constructor(positionals: List<String>, flags: Map<String, Int>, options: Map<String, List<String>>) : this(
        Collections.unmodifiableMap(LinkedHashMap(flags)),
        Collections.unmodifiableMap(options.mapValues { copyOf(it.value) }),
        copyOf(positionals)
    )

    internal companion object {
        private val empty = ParsedArgs(immutableMapOf(), immutableMapOf(), listOf())

        @JvmSynthetic
        internal fun positionalOnly(args: Array<out String>, delimiter: Int): ParsedArgs {
            val size = if (delimiter == args.size) args.size else args.size - 1
            val first = if (delimiter == 0) 1 else 0
            when (size) {
                0 -> return empty
                1 -> return ParsedArgs(empty.flags, empty.options, listOf(args[first]))
                2 -> {
                    val second = if (delimiter <= 1) 2 else 1
                    return ParsedArgs(empty.flags, empty.options, listOf(args[first], args[second]))
                }
            }

            val copy = args.copyOfRange(first, first + size)
            if (delimiter in 1 until size) {
                System.arraycopy(args, delimiter + 1, copy, delimiter, size - delimiter)
            }

            // The parser has already inspected the prefix. Java callers can supply null in the tail.
            for (index in delimiter until size) {
                Objects.requireNonNull(copy[index])
            }

            return ParsedArgs(empty.flags, empty.options, Collections.unmodifiableList(copy.asList()))
        }

        /** Takes ownership of one parse's option map and lists. Flag counts are already frozen. */
        @JvmSynthetic
        internal fun finish(
            positionals: List<String>,
            flags: Map<String, Int>?,
            options: LinkedHashMap<String, List<String>>?
        ): ParsedArgs {
            options?.replaceAll { _, values ->
                if (values.size == 1) values else Collections.unmodifiableList(values)
            }
            val frozenOptions = if (options == null) empty.options else Collections.unmodifiableMap(options)
            val frozenPositionals = when (positionals.size) {
                0 -> empty.positionals
                1 -> listOf(positionals[0])
                2 -> listOf(positionals[0], positionals[1])
                else -> copyOf(positionals)
            }
            return ParsedArgs(flags ?: empty.flags, frozenOptions, frozenPositionals)
        }
    }

    /** Returns the count for a flag's first declared spelling, or zero if absent. */
    public fun flagCount(name: String): Int = flags[name] ?: 0

    /** Returns the ordered values for an option's first declared spelling, or an empty list if absent. */
    public fun optionValues(name: String): List<String> = options[name].orEmpty()
}
