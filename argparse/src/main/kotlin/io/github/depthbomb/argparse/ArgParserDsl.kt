package io.github.depthbomb.argparse

/**
 * Runs [configure] on a fresh builder and returns a reusable snapshot of its declarations. Invalid or
 * duplicate flag and option spellings cause [IllegalArgumentException].
 */
@JvmSynthetic
public inline fun argParser(configure: ArgParser.Builder.() -> Unit): ArgParser =
    ArgParser.Builder().apply(configure).build()
