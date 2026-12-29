# android-plugins

Gradle plugins shared by the RaxdenStudios Android projects (`android-commons`, `android-platform`, `android-components` and the apps). They are published to the [Gradle Plugin Portal](https://plugins.gradle.org/search?term=com.raxdenstudios).

## Plugins

| Plugin id | Applies with | What it does | Page |
| --- | --- | --- | --- |
| `com.raxdenstudios.android-versioning` | `com.android.application`, `com.android.dynamic-feature`, `com.android.library`, `org.jetbrains.kotlin.multiplatform`, `java-platform` | Reads the version from `version.properties`. Adds tasks to show and raise it. | [Versioning](docs/versioning.md) |
| `com.raxdenstudios.android-publish-library` | `com.android.library` or `org.jetbrains.kotlin.multiplatform` | Sets up `maven-publish` and `signing` for the `release` variant, or for the root and every target of a Kotlin Multiplatform module. | [Publishing](docs/publishing.md) |
| `com.raxdenstudios.android-publish-platform` | `java-platform` | Sets up `maven-publish` and `signing` for a BOM (bill of materials). | [Publishing](docs/publishing.md) |

## Apply a plugin

1. Allow Gradle to find plugins in `settings.gradle.kts`:

   ```kotlin
   pluginManagement {
       repositories {
           gradlePluginPortal()
           google()
           mavenCentral()
       }
   }
   ```

2. Apply the plugin in the module `build.gradle.kts`:

   ```kotlin
   plugins {
       id("com.android.library")
       id("com.raxdenstudios.android-versioning") version "<version>"
       id("com.raxdenstudios.android-publish-library") version "<version>"
   }
   ```

The plugins use the Android Gradle Plugin (AGP) 9.1 API. They do not add AGP to your classpath, so apply AGP yourself. The order of the plugins does not matter.

## Develop

```bash
./gradlew build validatePlugins   # compile, run TestKit tests, check the plugins
./gradlew publishPlugins          # publish to the Gradle Plugin Portal
```

- The tests build small Android projects. You need an Android SDK (`ANDROID_HOME` or `local.properties`).
- The plugin version is `pluginVersion` in `build.gradle.kts`.
- CI (`.github/workflows/ci.yml`) runs `./gradlew build validatePlugins` on every pull request and push to `master`, except when only `*.md` files or `docs/` change.
- The code needs JDK 17.

## See also

- [Versioning plugin](docs/versioning.md)
- [Publishing plugins](docs/publishing.md)
