# cuid

A small Kotlin library for generating and checking CUID2 IDs on Java 11+.

```kotlin
dependencies {
    implementation("io.github.depthbomb:cuid:0.1.0")
}
```

## Generate an ID

```kotlin
import io.github.depthbomb.cuid.Cuid2
import io.github.depthbomb.cuid.Cuid2Generator

val id = Cuid2.createId()
val valid = Cuid2.isCuid(id) // true

val generator = Cuid2Generator(length = 16)
val shortId = generator.createId()
```

You can reuse the same generator across threads. Pick a length from 2 to 32 characters. Shorter IDs are more likely to
collide.