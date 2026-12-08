package io.github.depthbomb.argparse

/**
 * Parses command lines using the case-sensitive flag and option names declared by [Builder]. The declarations
 * are immutable after construction and the parser can be shared across threads.
 */
public class ArgParser private constructor(
    private val longNames: Map<String, Definition>,
    private val shortNames: Array<Definition?>
) {
    private class Definition(val name: String, val takesValue: Boolean)

    private companion object {
        private val noShortNames = emptyArray<Definition?>()
        private val emptyParser = ArgParser(emptyMap(), noShortNames)
    }

    /**
     * Declares flags and options for one or more parser snapshots. Short names consist of a dash and an ASCII
     * letter or digit. Long names start with two dashes and an ASCII letter or digit, followed by ASCII
     * letters, digits, hyphens or underscores.
     * @constructor Creates an empty set of flag and option declarations.
     */
    public class Builder {
        private var longNames = HashMap<String, Definition>()
        private var shortNames = noShortNames
        private var snapshot: ArgParser? = null

        /**
         * Registers a flag under [name] and its [aliases], returning this builder. Each occurrence increments
         * the count under [name] in [ParsedArgs.flags], including occurrences inside short-flag clusters.
         *
         * @throws IllegalArgumentException if a spelling is invalid, repeated or already registered.
         */
        public fun flag(name: String, vararg aliases: String): Builder = register(name, aliases, takesValue = false)

        /**
         * Registers an option under [name] and its [aliases], returning this builder. Each occurrence consumes
         * one value. Values accumulate under [name] in [ParsedArgs.options] in encounter order.
         *
         * @throws IllegalArgumentException if a spelling is invalid, repeated or already registered.
         */
        public fun option(name: String, vararg aliases: String): Builder = register(name, aliases, takesValue = true)

        /**
         * Returns a parser for the current declarations. Later additions to this builder affect only
         * subsequent snapshots.
         */
        public fun build(): ArgParser {
            if (shortNames.isEmpty() && longNames.isEmpty()) {
                return emptyParser
            }

            return snapshot ?: ArgParser(longNames, shortNames).also { snapshot = it }
        }

        private fun register(name: String, aliases: Array<out String>, takesValue: Boolean): Builder {
            validate(name)
            val seen = if (aliases.size > 2) HashSet<String>() else null
            var previous: String? = null
            for (alias in aliases) {
                validate(alias)
                val unique = seen?.add(alias) ?: (previous != alias)
                require(alias != name && unique) { "Duplicate option name '$alias'" }
                previous = alias
            }

            if (snapshot != null) {
                longNames = HashMap(longNames)
                shortNames = shortNames.copyOf()
                snapshot = null
            }

            val definition = Definition(name, takesValue)
            put(name, definition)
            for (alias in aliases) {
                put(alias, definition)
            }

            return this
        }

        private fun validate(name: String) {
            require(isValidName(name)) { "Invalid option name '$name'" }
            val present = if (name.length == 2) shortNames.getOrNull(name[1].code) != null else name in longNames
            require(!present) { "Duplicate option name '$name'" }
        }

        private fun put(name: String, definition: Definition) {
            if (name.length == 2) {
                if (shortNames.isEmpty()) {
                    shortNames = arrayOfNulls(128)
                }
                shortNames[name[1].code] = definition
            } else {
                longNames[name] = definition
            }
        }

        private fun isValidName(name: String): Boolean {
            if (name.length < 2 || name[0] != '-') {
                return false
            }

            if (name.length == 2) {
                return isLetterOrDigit(name[1])
            }

            if (name[1] != '-' || !isLetterOrDigit(name[2])) {
                return false
            }

            for (index in 3 until name.length) {
                val char = name[index]
                if (!isLetterOrDigit(char) && char != '-' && char != '_') {
                    return false
                }
            }

            return true
        }

        private fun isLetterOrDigit(char: Char): Boolean = char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9'
    }

    /**
     * Parses [args] in order into flag counts, option values and positionals. A lone dash is positional. A
     * standalone double dash ends option parsing. Short flags can be clustered. An option consumes the
     * remainder of its cluster or the next token. Long options also accept `--name=value`. An attached value
     * may be empty or contain a literal double dash. A separate value may start with a dash, but the delimiter
     * cannot supply it.
     *
     * @throws IllegalArgumentException for an unknown spelling, a missing value, a value attached to a flag,
     *   or more than [Int.MAX_VALUE] occurrences of a flag.
     */
    public fun parse(args: Array<out String>): ParsedArgs {
        var index = 0
        while (index < args.size) {
            val token = args[index]
            if (token.length >= 2 && token[0] == '-') {
                break
            }
            index++
        }

        if (index == args.size || args[index] == "--") {
            return ParsedArgs.positionalOnly(args, index)
        }

        return CommandLine(args, index).parse()
    }

    private inner class CommandLine(private val args: Array<out String>, private var index: Int) {
        private val positionals = ArrayList<String>(index)
        private var flags: FlagCounts? = null
        private var options: LinkedHashMap<String, List<String>>? = null
        private var firstAttachedName: String? = null
        private var attachedNames: Array<String?>? = null

        fun parse(): ParsedArgs {
            for (prefix in 0 until index) {
                positionals.add(args[prefix])
            }

            while (index < args.size) {
                val token = args[index++]
                when {
                    token.length < 2 || token[0] != '-' -> positionals.add(token)
                    token == "--" -> {
                        positionals.ensureCapacity(positionals.size + (args.size - index))
                        while (index < args.size) {
                            positionals.add(args[index++])
                        }
                    }

                    token[1] == '-' -> readLong(token)
                    else -> readShort(token)
                }
            }

            return ParsedArgs.finish(positionals, flags?.freeze(), options)
        }

        private fun readLong(token: String) {
            val equalsAt = token.indexOf('=')
            val spelling = if (equalsAt < 0) token else attachedName(token, equalsAt)
            val definition = longNames[spelling] ?: throw IllegalArgumentException("Unknown option '$spelling'")
            if (definition.takesValue) {
                val value = if (equalsAt < 0) separateValue { spelling } else token.substring(equalsAt + 1)
                addValue(definition.name, value)
            } else {
                require(equalsAt < 0) { "Flag '$spelling' does not take a value" }
                count(definition.name, 1)
            }
        }

        private fun attachedName(token: String, end: Int): String {
            val first = firstAttachedName ?: return token.substring(0, end).also { firstAttachedName = it }
            if (first.length == end && token.startsWith(first)) {
                return first
            }

            // Repeated --name=value options can reuse their spelling. A collision falls back to the full name.
            val cache = attachedNames ?: arrayOfNulls<String>(8).also { attachedNames = it }
            val slot = (end + token[end - 1].code) and cache.lastIndex
            val name = cache[slot]
            if (name != null && name.length == end && token.startsWith(name)) {
                return name
            }

            return token.substring(0, end).also { cache[slot] = it }
        }

        private fun readShort(token: String) {
            var offset = 1
            while (offset < token.length) {
                val start = offset
                val letter = token[offset++]
                val definition =
                    shortNames.getOrNull(letter.code) ?: throw IllegalArgumentException("Unknown option '-$letter'")
                if (definition.takesValue) {
                    val value = when {
                        offset == token.length -> separateValue { "-$letter" }
                        token[offset] == '=' -> token.substring(offset + 1)
                        else -> token.substring(offset)
                    }
                    addValue(definition.name, value)
                    return
                }

                if (offset < token.length && token[offset] == letter) {
                    offset = endOfRepeatedFlag(token, offset, letter)
                }
                require(offset == token.length || token[offset] != '=') { "Flag '-$letter' does not take a value" }
                count(definition.name, offset - start)
            }
        }

        private fun endOfRepeatedFlag(token: String, from: Int, letter: Char): Int {
            var offset = from
            // Two overlapping ranges one character apart match only when every character is equal.
            val remaining = token.length - offset
            if (remaining >= 64 && token.regionMatches(offset - 1, token, offset, remaining)) {
                return token.length
            }

            while (token.length - offset >= 64 && token.regionMatches(offset - 1, token, offset, 64)) {
                offset += 64
            }

            while (offset < token.length && token[offset] == letter) {
                offset++
            }

            return offset
        }

        private inline fun separateValue(spelling: () -> String): String {
            val value = args.getOrNull(index++)
            require(value != null && value != "--") { "Missing value for '${spelling()}'" }
            return value
        }

        private fun addValue(name: String, value: String) {
            val values = options ?: LinkedHashMap<String, List<String>>(4).also { options = it }
            when (val previous = values[name]) {
                null -> values[name] = listOf(value)
                is ArrayList<String> -> previous.add(value)
                else -> {
                    val repeated = ArrayList<String>(4)
                    repeated.add(previous[0])
                    repeated.add(value)
                    values[name] = repeated
                }
            }
        }

        private fun count(name: String, occurrences: Int) {
            val counts = flags ?: FlagCounts().also { flags = it }
            counts.add(name, occurrences)
        }
    }

    /**
     * Reads [args] once in iteration order and returns the same immutable result as the array overload.
     *
     * @throws IllegalArgumentException for invalid option syntax, an unknown option, a missing option value or
     *   a flag count overflow.
     */
    @JvmSynthetic
    public fun parse(args: Iterable<String>): ParsedArgs {
        val tokens = args as? Collection<String> ?: args.toList()
        return parse(tokens.toTypedArray())
    }
}
