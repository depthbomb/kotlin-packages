# argparse

Declare flags and options once, then reuse the parser for each command line. The library runs on Java 11 and later.

```kotlin
dependencies {
    implementation("io.github.depthbomb:argparse:0.1.0")
}
```

## Parsing arguments

```kotlin
import io.github.depthbomb.argparse.argParser

val parser = argParser {
    flag("--verbose", "-v")
    option("--output", "-o")
}

val result = parser.parse(listOf("-vv", "-o", "first.txt", "--output=second.txt", "--", "-v"))
result.flagCount("--verbose")    // 2
result.optionValues("--output")  // [first.txt, second.txt]
result.positionals               // [-v]
```

Use the first spelling in each declaration to look up a result. Repeated flags add to the count, and options retain
their values in input order. A standalone `--` ends option parsing. Unknown options and missing values throw
`IllegalArgumentException`.
