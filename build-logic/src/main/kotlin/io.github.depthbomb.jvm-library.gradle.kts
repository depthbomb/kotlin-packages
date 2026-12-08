import org.jetbrains.dokka.gradle.DokkaExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
    `java-library`
    id("org.jetbrains.kotlin.jvm")
    `maven-publish`
    id("org.jetbrains.dokka")
    signing
}

group = "io.github.depthbomb"

extensions.configure<KotlinJvmProjectExtension> {
    jvmToolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
        vendor.set(JvmVendorSpec.AMAZON)
    }
    explicitApi()
}

tasks.withType<Jar>().configureEach {
    from(rootProject.file("LICENSE")) {
        into("META-INF")
    }
}

extensions.configure<JavaPluginExtension> {
    withSourcesJar()
}

val htmlDocs = extensions.getByType<DokkaExtension>().dokkaPublications.named("html")
val apiDocsJar = tasks.register<Jar>("apiDocsJar") {
    description = "Packages the generated API documentation in the Javadoc JAR."
    archiveClassifier.set("javadoc")
    dependsOn(tasks.named("dokkaGeneratePublicationHtml"))
    from(htmlDocs.flatMap { it.outputDirectory })
}

val repositoryUrl = providers.gradleProperty("projectUrl").orElse("https://github.com/depthbomb/kotlin-packages")
val publishing = extensions.getByType<PublishingExtension>()
val library = publishing.publications.create<MavenPublication>("library") {
    from(components["java"])
    artifact(apiDocsJar)
    pom {
        name.set(project.name)
        description.set(provider { project.description })
        url.set(repositoryUrl)
        licenses {
            license {
                name.set("MIT License")
                url.set(repositoryUrl.map { "$it/blob/master/LICENSE" })
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("depthbomb")
                name.set("depthbomb")
                url.set("https://github.com/depthbomb")
            }
        }
        scm {
            url.set(repositoryUrl)
            connection.set(repositoryUrl.map { "scm:git:$it.git" })
            developerConnection.set(repositoryUrl.map {
                "scm:git:${it.replaceFirst("https://github.com/", "ssh://git@github.com/")}.git"
            })
        }
    }
}

// Keep release signing and staging separate from ordinary builds and local development.
if (providers.gradleProperty("centralRelease").isPresent) {
    extensions.configure<SigningExtension> {
        useGpgCmd()
        sign(library)
    }

    val staging = layout.buildDirectory.dir("central-staging")
    publishing.repositories.maven {
        name = "CentralStaging"
        url = uri(staging)
    }
    val clearStaging = tasks.register<Delete>("clearCentralStaging") {
        description = "Clears the local Central staging repository before publishing."
        delete(staging)
    }
    tasks.withType<PublishToMavenRepository>().configureEach {
        if (name == "publishLibraryPublicationToCentralStagingRepository") {
            dependsOn(clearStaging)
        }
    }

    tasks.register<Zip>("centralBundle") {
        group = "publishing"
        description = "Builds a signed ZIP for a manual Central Portal upload."
        dependsOn("publishLibraryPublicationToCentralStagingRepository")
        val coordinatePath = "${library.groupId.replace('.', '/')}/${library.artifactId}/${library.version}"
        from(staging) {
            include("$coordinatePath/**")
            exclude("**/*.asc.*", "**/maven-metadata*")
        }
        archiveFileName.set("${library.artifactId}-${library.version}-central.zip")
        destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    }
}
