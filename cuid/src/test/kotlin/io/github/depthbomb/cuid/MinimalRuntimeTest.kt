package io.github.depthbomb.cuid

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MinimalRuntimeTest {
    @Test
    fun defaultGeneratorRunsWithOnlyJavaBase() {
        val classes = listOf(MinimalRuntimeProbe::class.java, Cuid2::class.java, Unit::class.java)
        val classpath = classes.joinToString(File.pathSeparator) { File(it.protectionDomain.codeSource.location.toURI()).path }
        val java = ProcessHandle.current().info().command().orElseThrow()
        val child = ProcessBuilder(java, "--limit-modules", "java.base", "-cp", classpath, classes.first().name, Cuid2.DEFAULT_LENGTH.toString())
            .redirectErrorStream(true).start()
        try {
            assertTrue(child.waitFor(30, TimeUnit.SECONDS), "Timed out generating a CUID2")
            assertEquals(0, child.exitValue(), child.inputStream.bufferedReader().readText())
        } finally {
            child.destroyForcibly()
        }
    }
}

internal object MinimalRuntimeProbe {
    @JvmStatic
    fun main(args: Array<String>) = checkId(Cuid2.createId(), args.single().toInt())

    // This consumer also checks the validator's Kotlin smart-cast contract at compile time.
    private fun checkId(id: String?, expectedLength: Int) {
        check(Cuid2.isCuid(id))
        check(id.length == expectedLength)
    }
}
