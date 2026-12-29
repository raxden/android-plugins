package com.raxdenstudios.publishing

import com.android.build.api.dsl.LibraryExtension
import com.raxdenstudios.publishing.configurer.ArtifactsConfigurer
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/**
 * Publishes a library module to Maven. `com.android.library` or
 * `org.jetbrains.kotlin.multiplatform` must be applied to the same project, otherwise evaluation
 * fails. Plugin order does not matter.
 *
 * - Android library: publishes the `release` variant, with sources and javadoc jars.
 * - Kotlin Multiplatform: configures the publications of the Kotlin plugin, the root one and one per
 *   target. The artifactId names the root artifact and each target adds its suffix (`my-library`,
 *   `my-library-android`, `my-library-iosarm64`). There is no javadoc jar.
 *
 * Configure the publication with the `publishLibrary` extension (see [PublishExtension]).
 *
 * ## Setup
 *
 * ```kotlin
 * // build.gradle.kts of the library module
 * plugins {
 *     id("com.android.library") // or id("org.jetbrains.kotlin.multiplatform")
 *     id("com.raxdenstudios.android-publish-library")
 * }
 * ```
 *
 * ## Usage
 *
 * ```kotlin
 * import com.raxdenstudios.publishing.model.Developer
 *
 * group = "com.raxdenstudios"
 * version = "1.0.0"
 *
 * publishLibrary {
 *     name = "My Library"
 *     description = "Short description of the library"
 *     url = "https://github.com/owner/repo"
 *     developer = Developer(id = "owner", name = "Owner", email = "owner@example.com")
 * }
 * ```
 *
 * `./gradlew publishToMavenLocal` works without signing keys. Publishing to a remote repository
 * requires signing keys (see [SigningDataConfigurer]).
 */
open class PublishLibraryPlugin : AbstractPublishPlugin() {

    companion object {
        const val EXTENSION_NAME = "publishLibrary"
        private const val PLUGIN_ID = "com.raxdenstudios.android-publish-library"
        private const val ANDROID_LIBRARY_PLUGIN_ID = "com.android.library"
        private const val PUBLICATION_NAME = "release"
        private const val RELEASE_COMPONENT_NAME = "release"
    }

    override val pluginId = PLUGIN_ID
    override val extensionName = EXTENSION_NAME
    override val requiredPluginId = ANDROID_LIBRARY_PLUGIN_ID
    override val componentName = RELEASE_COMPONENT_NAME
    override val publicationName = PUBLICATION_NAME
    override val supportsKotlinMultiplatform = true

    override fun Project.onRequiredPluginApplied() {
        extensions.configure<LibraryExtension> {
            ArtifactsConfigurer().configure(this)
        }
    }
}
