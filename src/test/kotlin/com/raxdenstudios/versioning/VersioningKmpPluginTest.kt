package com.raxdenstudios.versioning

import com.raxdenstudios.publishing.PublishingProjectFixture
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** TestKit tests of the versioning plugin on Kotlin Multiplatform modules. */
internal class VersioningKmpPluginTest {

    @TempDir
    lateinit var projectDir: Path

    private val fixture by lazy { PublishingProjectFixture(projectDir) }

    private val kotlin = """
        id("org.jetbrains.kotlin.multiplatform")
        id("com.android.kotlin.multiplatform.library")
    """.trimIndent()

    private val versioning = """id("com.raxdenstudios.android-versioning")"""

    private val publish = """id("com.raxdenstudios.android-publish-library")"""

    private fun writeModule(
        module: String,
        vararg plugins: String,
    ) {
        fixture.writeKmpLibrary(
            module = module,
            pluginsBlock = plugins.joinToString("\n"),
            publishBlock = """group = "com.example"""",
        )
        fixture.writeFile("$module/version.properties", "MAJOR=1\nMINOR=3\nPATCH=4\nDEV=2\n")
    }

    @Test
    fun `Given KMP modules with and without publishing in both orders When configuring Then they are versioned`() {
        val modules = listOf("first", "last", "plainfirst", "plainlast")
        fixture.writeKmpSettings(*modules.toTypedArray())
        writeModule("first", versioning, publish, kotlin)
        writeModule("last", kotlin, publish, versioning)
        writeModule("plainfirst", versioning, kotlin, """id("maven-publish")""")
        writeModule("plainlast", kotlin, """id("maven-publish")""", versioning)

        val result = fixture.runner("printPublications", "tasks", "--all").build()

        val published = result.output.lines().filter { it.startsWith("PUB|") }.map { it.split("|") }
        modules.forEach { module ->
            val versions = published.filter { it[1] == ":$module" }
                .associate { it[2] to it[3].substringAfterLast(":") }
            assertEquals(
                setOf("kotlinMultiplatform", "jvm", "android", "iosarm64").associateWith { "1.3.4" },
                versions,
                module,
            )
            listOf(
                "showVersionInfo",
                "getVersion",
                "increaseMajorVersion",
                "increaseMinorVersion",
                "increasePatchVersion",
                "increaseDevVersion",
            ).forEach { task ->
                assertTrue(result.output.lines().any { it.startsWith("$module:$task") }, "$module:$task")
            }
        }
        assertFalse(result.output.contains("versioning tasks are not registered"), result.output)
    }

    @Test
    fun `Given a KMP module When getVersion and increasePatchVersion run Then they use the file`() {
        fixture.writeKmpSettings()
        writeModule("lib", kotlin, versioning)

        val version = fixture.runner("-q", ":lib:getVersion").build()
        fixture.runner(":lib:increasePatchVersion").build()

        assertContains(version.output.lines(), "1.3.4")
        assertEquals(
            listOf("MAJOR=1", "MINOR=3", "PATCH=5", "DEV=0"),
            fixture.moduleDir("lib").resolve("version.properties").readLines(),
        )
    }
}
