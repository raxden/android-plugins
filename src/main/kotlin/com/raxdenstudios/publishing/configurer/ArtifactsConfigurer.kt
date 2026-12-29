package com.raxdenstudios.publishing.configurer

import com.android.build.api.dsl.LibraryExtension

/** Publishes the `release` variant of an Android library with a sources jar and no javadoc jar. */
class ArtifactsConfigurer {

    companion object {
        private const val RELEASE = "release"
    }

    /** Declares the `release` variant as a single publishing variant, with a sources jar. */
    fun configure(data: LibraryExtension) = data.run {
        publishing {
            singleVariant(RELEASE) {
                withSourcesJar()
            }
        }
    }
}
