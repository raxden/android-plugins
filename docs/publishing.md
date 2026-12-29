# Publishing plugins

Two plugins set up `maven-publish` and `signing` for you.

| Plugin id | Needs | Publication | Extension |
| --- | --- | --- | --- |
| `com.raxdenstudios.android-publish-library` | `com.android.library` | `release` (with a sources jar) | `publishLibrary` |
| `com.raxdenstudios.android-publish-library` | `org.jetbrains.kotlin.multiplatform` | `kotlinMultiplatform` and one per target (with sources jars) | `publishLibrary` |
| `com.raxdenstudios.android-publish-platform` | `java-platform` | `platform` | `publishPlatform` |

If the needed plugin is missing, the build fails when it is evaluated. The order of the plugins does not matter.

## Apply

```kotlin
import com.raxdenstudios.publishing.model.Coordinates
import com.raxdenstudios.publishing.model.Developer

plugins {
    id("com.android.library")
    id("com.raxdenstudios.android-versioning") version "<version>"
    id("com.raxdenstudios.android-publish-library") version "<version>"
}

publishLibrary { // use publishPlatform { ... } for a BOM
    name = "Android"
    description = "Android Core"
    url = "https://github.com/raxden/android-commons"
    developer = Developer(id = "jdoe", name = "Jane Doe", email = "jane@example.com")
    coordinates = Coordinates.default.copy(artifactId = "commons-core")
}
```

The `versioning` plugin is optional. It gives the default version. Without it, set `version` in the project or in `coordinates`.

## Kotlin Multiplatform modules

Use the same plugin and the same `publishLibrary` block. Only the module plugins change:

```kotlin
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("com.raxdenstudios.android-versioning") version "<version>"
    id("com.raxdenstudios.android-publish-library") version "<version>"
}
```

The Kotlin plugin creates the publications: one for the root module (`kotlinMultiplatform`) and one for each target. This plugin sets the coordinates, the POM and the signing of all of them. It does not add the `release` publication.

- `artifactId` is the name of the root artifact. Each target adds the suffix from the Kotlin plugin. For `commons-core` you get `commons-core`, `commons-core-android`, `commons-core-iosarm64` and so on.
- `groupId`, `version` and the POM options are the same for all of them.
- Do not change the `artifactId` of the publications by hand. The plugin builds it from the names that Kotlin sets.
- Apps depend on the root artifact. Gradle finds the right target.
- iOS targets can be published from macOS or Linux. On Linux, Kotlin compiles them with cross-compilation. This does not work for a target with cinterop, or with `kotlin.native.enableKlibsCrossCompilation=false`: Kotlin then leaves that target out, so publish from macOS.
- The sources jars are the ones from the Kotlin plugin.
- No module type publishes a javadoc jar, not only Kotlin Multiplatform. Our own Maven repository does not need it. Maven Central would.

## Options

Both extensions have the same options. Blank values use the default.

| Option | Default |
| --- | --- |
| `name` | The project name. |
| `description` | The project description, or `Publication for <group>:<name>`. |
| `url` | None. **Required.** It must start with `http://` or `https://`. |
| `developer` | None. **Required**, unless `pom.developers` has one. The `name` must not be blank. |
| `coordinates` | `groupId` is the project group. `artifactId` is the project name. `version` is the project version. |
| `pom` | The Apache 2.0 license. The SCM block comes from `url`. |
| `repository` | None. A repository is added only if its `url` is set. |
| `signing` | Read from `SIGNING_KEY`, `SIGNING_PASSWORD` and `SIGNING_KEY_ID`. |

- A missing group or version fails the build.
- Values in `pom` win over the options above. The options win over project data.
- If something required is missing, the POM task fails (`generatePomFileFor<Publication>Publication`). In a Kotlin Multiplatform module this is true for every publication. The message lists what to fix. Builds that do not publish are not affected.
- Values are final after the plugin reads them. Set them in the extension block.

### SCM block

The SCM block comes from `url`. For `https://github.com/owner/repo` it is:

- `connection`: `scm:git:https://github.com/owner/repo.git`
- `developerConnection`: `scm:git:ssh://git@github.com/owner/repo.git`
- `url`: `https://github.com/owner/repo`

For a URL that is not `http(s)`, set the `Scm` values yourself in `pom`.

## Signing

The plugin finds the key in this order:

1. The `signing` option.
2. The Gradle properties `SIGNING_KEY`, `SIGNING_PASSWORD` and `SIGNING_KEY_ID` (optional).
3. The environment variables with the same names.

The key is an ASCII-armored PGP key, kept in memory.

- `publishToMavenLocal` works without a key. The files are not signed.
- Any task that publishes to a Maven repository fails at once if no key is set.

## Repositories

By default no repository is added. Tools that read the publications, such as [NMCP](https://github.com/GradleUp/nmcp), need none.

The RaxdenStudios libraries add their own local `staging` repository in the root build. The `publish_maven_r2` action in `android-github-actions` uploads it to the Maven repo on Cloudflare R2.

For another Maven repository, set `repository`. Import the model classes by name. A plain `Credentials` means the Gradle class.

```kotlin
import com.raxdenstudios.publishing.model.Credentials
import com.raxdenstudios.publishing.model.Repository

publishLibrary {
    repository = Repository(
        name = "internal",
        url = "https://maven.example.com/releases",
        credentials = Credentials.default, // uses OSSRH_USERNAME and OSSRH_PASSWORD
    )
}
```

- Blank credentials use the properties `OSSRH_USERNAME` and `OSSRH_PASSWORD`, then the environment variables with the same names.
- `Repository.sonatype` is deprecated. The OSSRH host stopped accepting uploads in June 2025.

## See also

- [Versioning plugin](versioning.md)
- [README](../README.md)
