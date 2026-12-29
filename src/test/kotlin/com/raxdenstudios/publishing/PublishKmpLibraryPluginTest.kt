package com.raxdenstudios.publishing

import com.raxdenstudios.publishing.PublishingProjectFixture.Companion.DEFAULT_LIBRARY_PUBLISH
import com.raxdenstudios.publishing.PublishingProjectFixture.Companion.KMP_JVM_TARGETS
import com.raxdenstudios.publishing.PublishingProjectFixture.Host
import groovy.json.JsonSlurper
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.io.File
import java.nio.file.Path
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * TestKit tests of the publish plugin on Kotlin Multiplatform modules. iOS is only checked at
 * configuration and publication level: nothing is compiled with Kotlin/Native. The tests with an iOS
 * target also run as if the host was Linux, where Kotlin creates the iOS publication later.
 */
internal class PublishKmpLibraryPluginTest {

    @TempDir
    lateinit var projectDir: Path

    private var host = Host.CURRENT

    private val fixture by lazy { PublishingProjectFixture(projectDir, host) }

    private val key by lazy { PgpTestKey.generate() }

    private val configurationCacheProblem = Regex("problems? (was|were) found (storing|reusing)")

    private val publications = listOf("kotlinMultiplatform", "jvm", "android", "iosarm64")

    private val kotlinFirst = """
        id("org.jetbrains.kotlin.multiplatform")
        id("com.android.kotlin.multiplatform.library")
        id("com.raxdenstudios.android-publish-library")
    """.trimIndent()

    private val publishFirst = """
        id("com.raxdenstudios.android-publish-library")
        id("org.jetbrains.kotlin.multiplatform")
        id("com.android.kotlin.multiplatform.library")
    """.trimIndent()

    private val defaultArtifactPublish =
        DEFAULT_LIBRARY_PUBLISH.replace("""coordinates = Coordinates.default.copy(artifactId = "commons-core")""", "")

    /** Call it before the first use of [fixture]. */
    private fun useHost(host: Host) {
        this.host = host
    }

    /** Coordinates of the publications of [module], by publication name. */
    private fun BuildResult.coordinatesOf(module: String): Map<String, String> =
        output.lines()
            .filter { line -> line.startsWith("PUB|:$module|") }
            .associate { line -> line.split("|").let { parts -> parts[2] to parts[3] } }

    private fun expectedCoordinates(artifactId: String, iosTarget: String = "iosarm64") = mapOf(
        "kotlinMultiplatform" to "com.example:$artifactId:1.2.3",
        "jvm" to "com.example:$artifactId-jvm:1.2.3",
        "android" to "com.example:$artifactId-android:1.2.3",
        iosTarget to "com.example:$artifactId-iosarm64:1.2.3",
    )

    private fun pomTask(publication: String, module: String = "lib") =
        ":$module:generatePomFileFor${publication.replaceFirstChar(Char::uppercase)}Publication"

    private fun moduleTask(publication: String, module: String = "lib") =
        ":$module:generateMetadataFileFor${publication.replaceFirstChar(Char::uppercase)}Publication"

    private fun pomOf(publication: String, module: String = "lib"): String =
        File(fixture.moduleDir(module), "build/publications/$publication/pom-default.xml").readText()

    private fun moduleMetadataOf(publication: String, module: String = "lib"): Map<*, *> =
        JsonSlurper().parse(File(fixture.moduleDir(module), "build/publications/$publication/module.json")) as Map<*, *>

    private fun Map<*, *>.variants(): List<Map<*, *>> = (this["variants"] as List<*>).map { it as Map<*, *> }

    private fun publishedArtifacts(dir: File): List<File> =
        dir.walkTopDown()
            .filter { it.isFile }
            .filterNot { it.name.startsWith("maven-metadata") }
            .filterNot { it.extension in setOf("asc", "md5", "sha1", "sha256", "sha512") }
            .toList()

    private fun withCustomRepository(publishBlock: String = DEFAULT_LIBRARY_PUBLISH): String =
        publishBlock.replace(
            "publishLibrary {",
            """
            publishLibrary {
                repository = Repository(name = "custom", url = "${fixture.customRepoDir.toURI()}", credentials = Credentials.default)
            """.trimIndent()
        )

    private fun signingArguments() = arrayOf(
        "-PSIGNING_KEY=${key.armoredSecretKey}",
        "-PSIGNING_PASSWORD=${key.password}",
    )

    private val mavenLocalArgument get() = "-Dmaven.repo.local=${fixture.localMavenDir.absolutePath}"

    @ParameterizedTest
    @EnumSource
    fun `Given both plugin orders, with and without artifactId When configuring Then each target keeps its suffix`(host: Host) {
        useHost(host)
        fixture.writeKmpSettings("lib", "core", "ui", "net")
        fixture.writeKmpLibrary("lib", pluginsBlock = kotlinFirst)
        fixture.writeKmpLibrary("core", pluginsBlock = publishFirst)
        fixture.writeKmpLibrary("ui", pluginsBlock = kotlinFirst, publishBlock = defaultArtifactPublish)
        // Kotlin default target name: the publication is `iosArm64`, its artifact suffix is lowercase.
        fixture.writeKmpLibrary(
            "net",
            pluginsBlock = publishFirst,
            publishBlock = defaultArtifactPublish,
            targets = "jvm()\niosArm64()",
        )

        val result = fixture.runner("printPublications", "tasks", "--all").build()

        assertEquals(expectedCoordinates("commons-core"), result.coordinatesOf("lib"), result.output)
        assertEquals(expectedCoordinates("commons-core"), result.coordinatesOf("core"), result.output)
        assertEquals(expectedCoordinates("ui"), result.coordinatesOf("ui"), result.output)
        assertEquals(expectedCoordinates("net", iosTarget = "iosArm64"), result.coordinatesOf("net"), result.output)
        assertContains(result.output, "publishKotlinMultiplatformPublicationToMavenLocal")
        assertFalse(result.output.contains("ReleasePublication"), result.output)
    }

    @ParameterizedTest
    @EnumSource
    fun `Given a configured KMP library When generating the poms Then every publication has the full data`(host: Host) {
        useHost(host)
        fixture.writeKmpSettings()
        fixture.writeKmpLibrary()

        fixture.runner(*publications.map { pomTask(it) }.toTypedArray()).build()

        publications.forEach { publication ->
            val pom = pomOf(publication)
            val suffix = if (publication == "kotlinMultiplatform") "" else "-$publication"
            listOf(
                "<groupId>com.example</groupId>",
                "<artifactId>commons-core$suffix</artifactId>",
                "<version>1.2.3</version>",
                "<name>Android</name>",
                "<description>Android Core</description>",
                "<url>https://github.com/raxden/android-commons</url>",
                "<id>raxden</id>",
                "<name>Dev</name>",
                "<email>dev@example.com</email>",
                "<name>The Apache License, Version 2.0</name>",
                "<connection>scm:git:https://github.com/raxden/android-commons.git</connection>",
                "<developerConnection>scm:git:ssh://git@github.com/raxden/android-commons.git</developerConnection>",
            ).forEach { expected -> assertContains(pom, expected, message = "$publication pom") }
            listOf("<license>", "<developer>", "<scm>").forEach { block ->
                assertEquals(1, pom.split(block).size - 1, "$block in the $publication pom")
            }
        }
    }

    @ParameterizedTest
    @EnumSource
    fun `Given a dependency between KMP modules When generating the metadata Then links use the final names`(host: Host) {
        useHost(host)
        fixture.writeKmpSettings("lib", "ui")
        fixture.writeKmpLibrary()
        fixture.writeKmpLibrary(
            module = "ui",
            publishBlock = DEFAULT_LIBRARY_PUBLISH.replace("commons-core\")", "commons-ui\")"),
            targets = """
                jvm()
                iosArm64("iosarm64")
                sourceSets.getByName("commonMain").dependencies { api(project(":lib")) }
            """.trimIndent(),
        )

        fixture.runner(
            moduleTask("kotlinMultiplatform", "ui"),
            moduleTask("jvm", "ui"),
            moduleTask("android", "ui"),
            *publications.map { pomTask(it, "ui") }.toTypedArray(),
        ).build()

        val links = moduleMetadataOf("kotlinMultiplatform", "ui").variants()
            .mapNotNull { variant -> variant["available-at"] as Map<*, *>? }
        assertEquals(
            setOf("commons-ui-jvm", "commons-ui-android", "commons-ui-iosarm64"),
            links.map { link -> link["module"] }.toSet(),
        )
        links.forEach { link ->
            val name = link["module"]
            assertEquals("com.example", link["group"])
            assertEquals("1.2.3", link["version"])
            assertEquals("../../$name/1.2.3/$name-1.2.3.module", link["url"])
        }
        listOf("jvm", "android", "iosarm64").forEach { publication ->
            val dependency = "<artifactId>commons-core-$publication</artifactId>"
            assertContains(pomOf(publication, "ui"), dependency, message = "$publication pom")
        }
        assertContains(pomOf("kotlinMultiplatform", "ui"), "<artifactId>commons-core</artifactId>")
        listOf("kotlinMultiplatform", "jvm", "android").forEach { publication ->
            val dependencies = moduleMetadataOf(publication, "ui").variants()
                .flatMap { variant -> (variant["dependencies"] as List<*>?).orEmpty() }
                .map { dependency -> dependency as Map<*, *> }
                .filter { dependency -> dependency["group"] == "com.example" }
            assertTrue(dependencies.isNotEmpty(), "$publication module has no dependency on :lib")
            dependencies.forEach { dependency ->
                assertEquals("commons-core", dependency["module"], "$publication module")
                assertEquals("1.2.3", assertNotNull(dependency["version"] as Map<*, *>?)["requires"])
            }
        }
    }

    @ParameterizedTest
    @EnumSource
    fun `Given no url When generating the poms Then every publication fails`(host: Host) {
        useHost(host)
        assertEveryPomFails(
            publishBlock = DEFAULT_LIBRARY_PUBLISH.replace("""url = "https://github.com/raxden/android-commons"""", ""),
            problem = "'url' is required",
        )
    }

    @ParameterizedTest
    @EnumSource
    fun `Given no developer When generating the poms Then every publication fails`(host: Host) {
        useHost(host)
        assertEveryPomFails(
            publishBlock = DEFAULT_LIBRARY_PUBLISH.replace(
                """developer = Developer(id = "raxden", name = "Dev", email = "dev@example.com")""",
                ""
            ),
            problem = "at least one developer",
        )
    }

    private fun assertEveryPomFails(
        publishBlock: String,
        problem: String,
    ) {
        fixture.writeKmpSettings()
        fixture.writeKmpLibrary(publishBlock = publishBlock)

        val result = fixture.runner(*publications.map { pomTask(it) }.toTypedArray(), "--continue").buildAndFail()

        publications.forEach { publication ->
            assertEquals(TaskOutcome.FAILED, result.task(pomTask(publication))?.outcome, "$publication\n${result.output}")
        }
        assertContains(result.output, "Cannot publish project ':lib'")
        assertContains(result.output, problem)
    }

    @Test
    fun `Given no url and no developer When assembling Then it succeeds`() {
        fixture.writeKmpSettings()
        fixture.writeKmpLibrary(
            publishBlock = """
                group = "com.example"
                version = "1.0"
            """.trimIndent(),
            targets = KMP_JVM_TARGETS,
        )

        val result = fixture.runner(":lib:assemble").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":lib:assemble")?.outcome, result.output)
    }

    @Test
    fun `Given signing keys When publishing to a repository Then every published artifact is signed`() {
        fixture.writeKmpSettings()
        fixture.writeKmpLibrary(publishBlock = withCustomRepository(), targets = KMP_JVM_TARGETS)

        fixture.runner(":lib:publishAllPublicationsToCustomRepository", *signingArguments()).build()

        val artifacts = publishedArtifacts(fixture.customRepoDir)
        listOf("commons-core", "commons-core-jvm", "commons-core-android").forEach { artifactId ->
            assertTrue(artifacts.any { it.name == "$artifactId-1.2.3.pom" }, artifacts.toString())
            assertTrue(artifacts.any { it.name == "$artifactId-1.2.3.module" }, artifacts.toString())
            assertTrue(artifacts.any { it.name == "$artifactId-1.2.3-sources.jar" }, artifacts.toString())
        }
        artifacts.forEach { artifact ->
            assertTrue(File("${artifact.path}.asc").isFile, "Missing signature of ${artifact.name}")
        }
    }

    @ParameterizedTest
    @EnumSource
    fun `Given an iOS target and signing keys When planning the publish Then its publication is signed too`(host: Host) {
        useHost(host)
        fixture.writeKmpSettings()
        fixture.writeKmpLibrary(publishBlock = withCustomRepository())

        val result = fixture.runner(
            ":lib:publishAllPublicationsToCustomRepository",
            "--dry-run",
            *signingArguments(),
        ).build()

        publications.forEach { publication ->
            val name = publication.replaceFirstChar(Char::uppercase)
            assertContains(result.output, ":lib:sign${name}Publication ")
            assertContains(result.output, ":lib:publish${name}PublicationToCustomRepository ")
        }
    }

    @Test
    fun `Given no signing keys When publishing Then maven local works and a repository fails`() {
        fixture.writeKmpSettings()
        fixture.writeKmpLibrary(publishBlock = withCustomRepository(), targets = KMP_JVM_TARGETS)

        fixture.runner(":lib:publishToMavenLocal", mavenLocalArgument).build()
        val remote = fixture.runner(":lib:publishAllPublicationsToCustomRepository").buildAndFail()

        val published = fixture.localMavenDir.walkTopDown().filter { it.isFile }.toList()
        listOf("commons-core", "commons-core-jvm", "commons-core-android").forEach { artifactId ->
            assertTrue(published.any { it.name == "$artifactId-1.2.3.pom" }, published.toString())
        }
        assertTrue(published.none { it.extension == "asc" }, published.toString())
        assertContains(remote.output, "Signing is required to publish project ':lib'")
        assertTrue(publishedArtifacts(fixture.customRepoDir).isEmpty())
    }

    @Test
    fun `Given the configuration cache When the version file changes Then the entry is reused only before`() {
        fixture.writeKmpSettings()
        fixture.writeKmpLibrary(
            pluginsBlock = kotlinFirst + "\nid(\"com.raxdenstudios.android-versioning\")",
            publishBlock = DEFAULT_LIBRARY_PUBLISH.replace("""version = "1.2.3"""", ""),
        )
        fixture.writeFile("lib/version.properties", "MAJOR=2\nMINOR=0\nPATCH=7\nDEV=0\n")
        val arguments = arrayOf(
            ":lib:publishKotlinMultiplatformPublicationToMavenLocal",
            ":lib:publishJvmPublicationToMavenLocal",
            ":lib:publishAndroidPublicationToMavenLocal",
            pomTask("iosarm64"),
            mavenLocalArgument,
        )

        val first = fixture.runnerWithConfigurationCache(*arguments).build()
        val second = fixture.runnerWithConfigurationCache(*arguments).build()
        fixture.writeFile("lib/version.properties", "MAJOR=2\nMINOR=1\nPATCH=0\nDEV=0\n")
        val third = fixture.runnerWithConfigurationCache(*arguments).build()

        assertContains(first.output, "Configuration cache entry stored")
        assertContains(second.output, "Reusing configuration cache")
        assertFalse(third.output.contains("Reusing configuration cache"), third.output)
        listOf(first, second, third).forEach { result ->
            assertFalse(configurationCacheProblem.containsMatchIn(result.output), result.output)
        }
        assertContains(pomOf("iosarm64"), "<version>2.1.0</version>")
        listOf("commons-core", "commons-core-jvm", "commons-core-android").forEach { artifactId ->
            assertTrue(File(fixture.localMavenDir, "com/example/$artifactId/2.1.0/$artifactId-2.1.0.pom").isFile)
        }
    }

    @Test
    fun `Given publish library without a supported plugin When configuring Then the error names both ids`() {
        fixture.writeKmpSettings()
        fixture.writeFile("lib/build.gradle.kts", """plugins { id("com.raxdenstudios.android-publish-library") }""")

        val result = fixture.runner(":lib:tasks").buildAndFail()

        assertContains(
            result.output,
            "Plugin 'com.raxdenstudios.android-publish-library' requires plugin 'com.android.library' or " +
                "'org.jetbrains.kotlin.multiplatform' to be applied to project ':lib'."
        )
    }
}
