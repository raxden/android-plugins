package com.raxdenstudios.publishing

import com.raxdenstudios.GradleTestKit
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.nio.file.Path

/**
 * Builds throwaway multi-module projects (Android library + java-platform) for TestKit tests.
 * [host] is the operating system that the Kotlin plugin sees.
 */
internal class PublishingProjectFixture(
    private val root: Path,
    private val host: Host = Host.CURRENT,
) {

    /**
     * Host of the build. The Kotlin plugin finds it in system properties, so [LINUX] makes any machine
     * follow the path of a host that cannot build iOS natively. Only for configuration, POM and
     * metadata tasks: real tools of the simulated host cannot run.
     */
    enum class Host(val arguments: List<String>) {
        CURRENT(emptyList()),
        LINUX(listOf("-Dos.name=Linux", "-Dos.arch=amd64")),
    }

    val libDir: File get() = root.resolve("lib").toFile()
    val bomDir: File get() = root.resolve("bom").toFile()
    val localMavenDir: File get() = root.resolve("local-m2").toFile()
    val customRepoDir: File get() = root.resolve("custom-repo").toFile()

    /**
     * Writes settings and root files. With [includeLibrary] `false` only `:bom` is included and no
     * Android SDK is needed, which keeps the build fast.
     */
    fun writeSettings(includeLibrary: Boolean = true) {
        write(
            "settings.gradle.kts",
            """
            rootProject.name = "sample"
            dependencyResolutionManagement {
                repositories {
                    google()
                    mavenCentral()
                }
            }
            include(${if (includeLibrary) "\":lib\", " else ""}":bom")
            """.trimIndent()
        )
        write("build.gradle.kts", "")
        if (includeLibrary) {
            val sdkDir = androidSdkDir()
            assumeTrue(sdkDir != null, "Android SDK not found (set ANDROID_HOME or ANDROID_SDK_ROOT): skipping.")
            write("local.properties", "sdk.dir=$sdkDir")
            write("gradle.properties", "android.useAndroidX=true\n")
        }
    }

    fun moduleDir(module: String): File = root.resolve(module).toFile()

    /**
     * Writes settings and root files for the Kotlin Multiplatform [modules]. The Kotlin compiler runs
     * inside the build process, so no Kotlin daemon is left behind, and Kotlin/Native points to a
     * directory of the test project: tests must never compile for iOS, which downloads it.
     */
    fun writeKmpSettings(vararg modules: String = arrayOf("lib")) {
        val sdkDir = androidSdkDir()
        assumeTrue(sdkDir != null, "Android SDK not found (set ANDROID_HOME or ANDROID_SDK_ROOT): skipping.")
        write(
            "settings.gradle.kts",
            """
            rootProject.name = "sample"
            dependencyResolutionManagement {
                repositories {
                    google()
                    mavenCentral()
                }
            }
            ${modules.joinToString("\n") { module -> "include(\":$module\")" }}
            """.trimIndent()
        )
        write("build.gradle.kts", "")
        write("local.properties", "sdk.dir=$sdkDir")
        write(
            "gradle.properties",
            """
            android.useAndroidX=true
            kotlin.compiler.execution.strategy=in-process
            konan.data.dir=${root.resolve("konan")}
            """.trimIndent()
        )
    }

    /**
     * Writes a Kotlin Multiplatform [module] with an Android target and the [targets] declarations,
     * one source file in `commonMain` and a `printPublications` task.
     */
    fun writeKmpLibrary(
        module: String = "lib",
        pluginsBlock: String = KMP_LIBRARY_PLUGINS,
        publishBlock: String = DEFAULT_LIBRARY_PUBLISH,
        targets: String = KMP_TARGETS,
        projectConfig: String = "",
    ) {
        write(
            "$module/build.gradle.kts",
            """
            import com.raxdenstudios.publishing.model.*
            import com.raxdenstudios.publishing.model.Credentials
            import com.raxdenstudios.publishing.model.Repository

            plugins {
            $pluginsBlock
            }

            $projectConfig

            kotlin {
                android {
                    namespace = "com.example.$module"
                    compileSdk = 34
                    minSdk = 24
                }
                $targets
            }

            $publishBlock

            $PRINT_PUBLICATIONS_TASK
            """.trimIndent()
        )
        write("$module/src/commonMain/kotlin/${module.replaceFirstChar(Char::uppercase)}.kt", "class ${module.replaceFirstChar(Char::uppercase)}\n")
    }

    /** Writes [content] to [relativePath] below the project root. */
    fun writeFile(relativePath: String, content: String): File {
        write(relativePath, content)
        return root.resolve(relativePath).toFile()
    }

    fun writeLibrary(
        pluginsBlock: String = LIBRARY_PLUGINS,
        publishBlock: String = DEFAULT_LIBRARY_PUBLISH,
        projectConfig: String = "",
    ) {
        write(
            "lib/build.gradle.kts",
            """
            import com.raxdenstudios.publishing.model.*
            import com.raxdenstudios.publishing.model.Credentials
            import com.raxdenstudios.publishing.model.Repository

            plugins {
            $pluginsBlock
            }

            $projectConfig

            android {
                namespace = "com.example.lib"
                compileSdk = 34
                defaultConfig { minSdk = 24 }
            }

            $publishBlock
            """.trimIndent()
        )
        write("lib/src/main/AndroidManifest.xml", "<manifest />")
    }

    fun writePlatform(
        publishBlock: String = DEFAULT_PLATFORM_PUBLISH,
        projectConfig: String = "",
        extraPlugins: String = "",
    ) {
        write(
            "bom/build.gradle.kts",
            """
            import com.raxdenstudios.publishing.model.*
            import com.raxdenstudios.publishing.model.Credentials
            import com.raxdenstudios.publishing.model.Repository

            plugins {
                id("java-platform")
                id("com.raxdenstudios.android-publish-platform")
                $extraPlugins
            }

            $projectConfig

            $publishBlock
            """.trimIndent()
        )
    }

    fun runner(vararg arguments: String): GradleRunner = runner(configurationCache = false, *arguments)

    fun runnerWithConfigurationCache(vararg arguments: String): GradleRunner =
        runner(configurationCache = true, *arguments)

    private fun runner(configurationCache: Boolean, vararg arguments: String): GradleRunner {
        val environment = System.getenv().filterKeys { key -> key !in SECRET_KEYS && key !in ANDROID_HOME_KEYS } +
            ("ANDROID_USER_HOME" to androidUserHome().path)
        // The user's gradle.properties may define real keys: command line values win. A key the
        // test passes itself is not blanked, since an empty -P value would still count as present.
        val blanking = SECRET_KEYS
            .filter { key -> arguments.none { argument -> argument.startsWith("-P$key=") } }
            .map { key -> "-P$key=" }
        return GradleTestKit.runner(
            root,
            *arguments,
            *host.arguments.toTypedArray(),
            if (configurationCache) "--configuration-cache" else "--no-configuration-cache",
            "--stacktrace",
            *blanking.toTypedArray(),
        ).withEnvironment(environment)
    }

    private fun write(relativePath: String, content: String) {
        val file = root.resolve(relativePath).toFile()
        file.parentFile.mkdirs()
        file.writeText(content)
    }

    /**
     * Android preferences folder of the test project, so builds do not depend on the one of the machine.
     * AGP creates its `cache` folder during the first build, and the configuration cache tracks it: it
     * has to exist before, or the second build cannot reuse the entry.
     */
    private fun androidUserHome(): File =
        root.resolve("android-user-home").toFile().also { home -> home.resolve("cache").mkdirs() }

    private fun androidSdkDir(): String? = listOfNotNull(
        System.getenv("ANDROID_HOME"),
        System.getenv("ANDROID_SDK_ROOT"),
        System.getProperty("user.home") + "/Library/Android/sdk",
        System.getProperty("user.home") + "/Android/Sdk",
    ).firstOrNull { path -> File(path).isDirectory }

    companion object {
        private val SECRET_KEYS =
            listOf("SIGNING_KEY", "SIGNING_KEY_ID", "SIGNING_PASSWORD", "OSSRH_USERNAME", "OSSRH_PASSWORD")

        /** Every variable that sets the Android preferences folder: AGP fails if they do not agree. */
        private val ANDROID_HOME_KEYS = listOf("ANDROID_USER_HOME", "ANDROID_PREFS_ROOT", "ANDROID_SDK_HOME")

        const val LIBRARY_PLUGINS = """
    id("com.android.library")
    id("com.raxdenstudios.android-publish-library")
"""

        const val KMP_LIBRARY_PLUGINS = """
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("com.raxdenstudios.android-publish-library")
"""

        /** Targets declared next to Android. Only for configuration level checks of iOS. */
        const val KMP_TARGETS = """jvm()
                iosArm64("iosarm64")"""

        /** Targets that can be compiled on any host. */
        const val KMP_JVM_TARGETS = "jvm()"

        private val PRINT_PUBLICATIONS_TASK = """
            tasks.register("printPublications") {
                doLast {
                    project.extensions.getByType(org.gradle.api.publish.PublishingExtension::class.java)
                        .publications.withType(org.gradle.api.publish.maven.MavenPublication::class.java)
                        .forEach { println("PUB|${'$'}{project.path}|${'$'}{it.name}|${'$'}{it.groupId}:${'$'}{it.artifactId}:${'$'}{it.version}") }
                }
            }
        """.trimIndent()

        val DEFAULT_LIBRARY_PUBLISH = """
            group = "com.example"
            version = "1.2.3"

            publishLibrary {
                name = "Android"
                description = "Android Core"
                url = "https://github.com/raxden/android-commons"
                developer = Developer(id = "raxden", name = "Dev", email = "dev@example.com")
                coordinates = Coordinates.default.copy(artifactId = "commons-core")
            }
        """.trimIndent()

        val DEFAULT_PLATFORM_PUBLISH = """
            group = "com.example"
            version = "1.2.3"

            publishPlatform {
                name = "BOM"
                description = "Commons BOM"
                url = "https://github.com/raxden/android-commons"
                developer = Developer(id = "raxden", name = "Dev", email = "dev@example.com")
                coordinates = Coordinates.default.copy(artifactId = "commons-bom")
            }
        """.trimIndent()
    }
}
