package io.github.depthbomb.argparse

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ArgParserTest {
    private val parser = ArgParser.Builder()
        .flag("--verbose", "-v", "--chatty")
        .flag("-a")
        .flag("-b")
        .flag("-c")
        .option("--output", "-o", "--out")
        .option("-I", "--include")
        .build()

    @Test
    fun countsGroupedRepeatedAndAliasedFlagsAroundPositionals() {
        val result = parser.parse(arrayOf("-v", "one", "-abc", "--verbose", "two", "-vvv", "--chatty"))
        assertEquals(listOf("one", "two"), result.positionals)
        assertEquals(mapOf("--verbose" to 6, "-a" to 1, "-b" to 1, "-c" to 1), result.flags)
        assertEquals(emptyMap(), result.options)
    }

    @Test
    fun collectsEveryValueInOrderAcrossSpellings() {
        val result = parser.parse(arrayOf(
            "--output", "first file", "-Ione", "input", "-osecond", "--out=three=3", "--include", "two",
            "-o=four", "-o", "five", "-abosix", "-vo=seven"
        ))
        assertEquals(listOf("input"), result.positionals)
        assertEquals(mapOf("-a" to 1, "-b" to 1, "--verbose" to 1), result.flags)
        assertEquals(mapOf(
            "--output" to listOf("first file", "second", "three=3", "four", "five", "six", "seven"),
            "-I" to listOf("one", "two")
        ), result.options)
    }

    @Test
    fun preservesEmptyValuesLeadingDashesAndAdditionalEqualsSigns() {
        val result = parser.parse(arrayOf(
            "--output=", "-o=", "-o", "", "-o", "-1", "--out", "--verbose",
            "--output=--", "-o==x", "-o-", "--output==", "-o", "-"
        ))
        assertEquals(listOf("", "", "", "-1", "--verbose", "--", "=x", "-", "=", "-"), result.options["--output"])
        assertEquals(emptyMap(), result.flags)
        assertEquals(emptyList(), result.positionals)
    }

    @Test
    fun keepsEverythingAfterTheFirstDelimiterVerbatim() {
        val result = parser.parse(arrayOf("", "-", "input", "-v", "--", "-abc", "--unknown", "--", "-oout", ""))
        assertEquals(listOf("", "-", "input", "-abc", "--unknown", "--", "-oout", ""), result.positionals)
        assertEquals(mapOf("--verbose" to 1), result.flags)
        assertEquals(emptyMap(), result.options)
    }

    @Test
    fun supportsEmptyCommandLinesAndPositionalsWithoutDeclarations() {
        val emptyParser = ArgParser.Builder().build()
        for (args in listOf(emptyArray<String>(), arrayOf("--"))) {
            val result = emptyParser.parse(args)
            assertEquals(emptyList(), result.positionals)
            assertEquals(emptyMap(), result.flags)
            assertEquals(emptyMap(), result.options)
        }
        assertEquals(listOf("a", "-", "-v"), emptyParser.parse(arrayOf("a", "-", "--", "-v")).positionals)
    }

    @Test
    fun reportsUnknownNamesMissingValuesAndValuesOnFlags() {
        val cases = listOf(
            arrayOf("--ver") to "--ver", arrayOf("-avz") to "-z",
            arrayOf("--output") to "--output", arrayOf("-ao") to "-o",
            arrayOf("--out", "--", "other") to "--out",
            arrayOf("--chatty=") to "--chatty", arrayOf("-av=yes") to "-v"
        )
        for ([args, spelling] in cases) {
            val failure = assertFailsWith<IllegalArgumentException> { parser.parse(args) }
            assertContains(failure.message.orEmpty(), "'$spelling'")
        }
    }

    @Test
    fun validatesEverySpellingBeforeChangingTheBuilder() {
        val builder = ArgParser.Builder().flag("-v")
        for (invalid in listOf("", "-", "--", "bare", "-ab", "--a=b", "--a b")) {
            assertFailsWith<IllegalArgumentException> { builder.option("--output", invalid) }
        }
        assertFailsWith<IllegalArgumentException> { builder.option("--output", "-o", "-o") }
        assertFailsWith<IllegalArgumentException> { builder.option("--output", "--out", "-o", "--out") }
        assertFailsWith<IllegalArgumentException> { builder.option("--output", "-o", "-v") }
        val parser = builder.option("--output", "-o").build()
        assertEquals(listOf("file"), parser.parse(arrayOf("-ofile")).options["--output"])
    }

    @Test
    fun isolatesBuiltParsersAndTheirResults() {
        val builder = ArgParser.Builder().option("-o")
        val first = builder.build()
        val second = builder.flag("-a").build()
        assertFailsWith<IllegalArgumentException> { first.parse(arrayOf("-a")) }

        val args = arrayOf("input", "-ovalue")
        val result = first.parse(args)
        args[0] = "replaced"
        assertEquals(mapOf("-a" to 1), second.parse(arrayOf("-a")).flags)
        assertEquals(emptyMap(), first.parse(emptyArray()).options)
        assertEquals(listOf("input"), result.positionals)
        assertEquals(mapOf("-o" to listOf("value")), result.options)
    }

    @Test
    fun rejectsMutationOfEveryResultCollection() {
        val result = parser.parse(arrayOf("input", "-v", "-ofile"))
        assertFailsWith<UnsupportedOperationException> { (result.positionals as MutableList)[0] = "changed" }
        assertFailsWith<UnsupportedOperationException> { (result.flags as MutableMap).entries.first().setValue(2) }
        assertFailsWith<UnsupportedOperationException> { (result.options as MutableMap).clear() }
        assertFailsWith<UnsupportedOperationException> { (result.options.getValue("--output") as MutableList).add("another") }
    }

    @Test
    fun reportsCountOverflowAcrossAliases() {
        // Sharing the large group keeps this boundary test small in memory.
        val group = "-" + "v".repeat(1 shl 20)
        val args = Array(2049) { group }
        args[2047] = group.dropLast(1)
        args[2048] = "--"
        assertEquals(Int.MAX_VALUE, parser.parse(args).flags["--verbose"])
        args[2048] = "--chatty"
        val failure = assertFailsWith<IllegalArgumentException> { parser.parse(args) }
        assertContains(failure.message.orEmpty(), "--verbose")
    }

    @Test
    fun repeatedRunsEndAtTheNextFlagOrOptionEvenAcrossBlockBoundaries() {
        for (length in listOf(1, 2, 63, 64, 65, 66, 127, 128, 129, 4095)) {
            val run = "v".repeat(length)
            val result = parser.parse(arrayOf("-${run}a${run}o=\u03bb", "-$run"))
            assertEquals(mapOf("--verbose" to 3 * length, "-a" to 1), result.flags)
            assertEquals(listOf("\u03bb"), result.options["--output"])
            assertFailsWith<IllegalArgumentException> { parser.parse(arrayOf("-$run=value")) }
        }
    }

    @Test
    fun allResultPathsOwnTheirInputAndKeepFirstOccurrenceOrder() {
        for (prefix in listOf(emptyList(), listOf("--"), listOf("-b", "--"))) {
            val args = (prefix + listOf("first", "second")).toTypedArray()
            val result = parser.parse(args)
            args.fill("overwritten")
            assertEquals(listOf("first", "second"), result.positionals)
        }

        val result = parser.parse(arrayOf("-cba", "-vvc", "-Ione", "-otwo", "--include=three"))
        assertEquals(listOf("-c", "-b", "-a", "--verbose"), result.flags.keys.toList())
        assertEquals(listOf("-I", "--output"), result.options.keys.toList())
        assertEquals(listOf("one", "three"), result.options["-I"])
    }

    @Test
    fun checksTheEntireShortNameAlphabetAndRejectsOutOfRangeCharacters() {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val builder = ArgParser.Builder()
        for (letter in alphabet) {
            builder.flag("-$letter")
        }
        val parser = builder.build()
        val result = parser.parse(arrayOf("-$alphabet"))
        assertEquals(alphabet.map { "-$it" }, result.flags.keys.toList())
        for (invalid in listOf("-!", "-\u007f", "-\u0080", "-\uffff", "-\ud83d\udc10")) {
            assertFailsWith<IllegalArgumentException> { builder.flag(invalid) }
            assertFailsWith<IllegalArgumentException> { parser.parse(arrayOf(invalid)) }
        }
    }

    @Test
    fun keepsLongNameValidationAndLookupCaseSensitive() {
        val builder = ArgParser.Builder().option("--9-A_b", "--Aa").flag("--BB")
        for (invalid in listOf("--_bad", "---bad", "--\u00e9", "--a\n", "--a/dir")) {
            assertFailsWith<IllegalArgumentException> { builder.flag(invalid) }
        }
        val parser = builder.build()
        val result = parser.parse(arrayOf("--BB", "--Aa=first", "--9-A_b=second"))
        assertEquals(listOf("first", "second"), result.options["--9-A_b"])
        assertEquals(mapOf("--BB" to 1), result.flags)
        assertFailsWith<IllegalArgumentException> { parser.parse(arrayOf("--9-a_b=wrong")) }
    }

    @Test
    fun laterDeclarationsAndFailedRegistrationsDoNotChangeSnapshots() {
        val builder = ArgParser.Builder()
        val empty = builder.build()
        builder.flag("--original", "-x")
        assertFailsWith<IllegalArgumentException> { empty.parse(arrayOf("--original")) }
        assertFailsWith<IllegalArgumentException> { empty.parse(arrayOf("-x")) }
        val original = builder.build()
        assertFailsWith<IllegalArgumentException> { builder.option("--other", "-o", "-x") }
        val extended = builder.option("--other", "-o").build()
        assertFailsWith<IllegalArgumentException> { original.parse(arrayOf("--other=value")) }
        assertFailsWith<IllegalArgumentException> { original.parse(arrayOf("-ovalue")) }
        assertEquals(mapOf("--other" to listOf("value")), extended.parse(arrayOf("-ovalue")).options)
        assertEquals(mapOf("--original" to 2), original.parse(arrayOf("-x", "--original")).flags)
    }

    @Test
    fun manyDistinctFlagsKeepCountsAndOrderAcrossAliases() {
        val builder = ArgParser.Builder()
        for (letter in 'a'..'j') {
            builder.flag("--flag-$letter", "-$letter")
        }
        val parser = builder.build()
        val result = parser.parse(arrayOf("-jjiihhg", "--flag-i", "-fae", "-dhbc", "--flag-a"))
        assertEquals("jihgfaedbc".map { "--flag-$it" }, result.flags.keys.toList())
        assertEquals(listOf(2, 3, 3, 1, 1, 2, 1, 1, 1, 1), result.flags.values.toList())
    }

    @Test
    fun distinguishesEqualLengthNamesWithTheSameSuffix() {
        val names = listOf("--aa1", "--ab1", "--ac1", "--a31")
        val builder = ArgParser.Builder()
        for (name in names) {
            builder.option(name)
        }
        val parser = builder.build()
        val args = Array(40) { "${names[it % names.size]}=$it" }
        val result = parser.parse(args)
        for ([index, name] in names.withIndex()) {
            assertEquals((index until args.size step names.size).map { it.toString() }, result.options[name])
        }
        args[args.lastIndex] = "--az1=unknown"
        assertFailsWith<IllegalArgumentException> { parser.parse(args) }
    }

    @Test
    fun immutableConstructorSnapshotsAllCallerOwnedCollections() {
        val positionals = mutableListOf("input")
        val flags = mutableMapOf("-v" to 1)
        val values = mutableListOf("value")
        val options = mutableMapOf("-o" to values)
        val result = ParsedArgs(positionals, flags, options)
        positionals.clear()
        flags.clear()
        values.clear()
        options.clear()
        assertEquals(listOf("input"), result.positionals)
        assertEquals(mapOf("-v" to 1), result.flags)
        assertEquals(mapOf("-o" to listOf("value")), result.options)
    }

    @Test
    fun roundTripsGeneratedCommandLinesWithAnIndependentExpectedResult() {
        val random = Random(48075)
        val values = listOf("", "one two", "=x=y", "-1", "-v", "--", "\u03bb")
        repeat(1000) {
            val argv = mutableListOf<String>()
            val positionals = mutableListOf<String>()
            val flags = linkedMapOf<String, Int>()
            val options = linkedMapOf<String, MutableList<String>>()
            repeat(random.nextInt(1, 24)) {
                when (random.nextInt(4)) {
                    0 -> {
                        val arg = listOf("", "-", "input").random(random)
                        argv.add(arg)
                        positionals.add(arg)
                    }
                    1 -> {
                        val group = buildString {
                            append('-')
                            repeat(random.nextInt(1, 12)) {
                                val letter = "abcv".random(random)
                                append(letter)
                                val key = if (letter == 'v') "--verbose" else "-$letter"
                                flags[key] = flags.getOrDefault(key, 0) + 1
                            }
                        }
                        argv.add(group)
                    }
                    else -> {
                        val output = random.nextBoolean()
                        val key = if (output) "--output" else "-I"
                        val name = if (output) listOf("--output", "--out", "-o").random(random) else listOf("-I", "--include").random(random)
                        val value = values.random(random)
                        when {
                            value != "--" && random.nextBoolean() -> argv.addAll(listOf(name, value))
                            name.length == 2 && value.isNotEmpty() && value[0] != '=' && random.nextBoolean() -> argv.add(name + value)
                            else -> argv.add("$name=$value")
                        }
                        options.getOrPut(key) { mutableListOf() }.add(value)
                    }
                }
            }
            argv.add("--")
            val tail = List(random.nextInt(5)) { values.random(random) }
            argv.addAll(tail)
            positionals.addAll(tail)

            val parsed = parser.parse(argv.toTypedArray())
            assertEquals(positionals, parsed.positionals)
            assertEquals(flags.toList(), parsed.flags.toList())
            assertEquals(options.toList(), parsed.options.toList())
        }
    }
}
