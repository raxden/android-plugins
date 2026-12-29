# Versioning plugin

Plugin id: `com.raxdenstudios.android-versioning`. It reads the version of a module from a `version.properties` file. It sets the version on the module and adds tasks to read and raise it.

## Apply

```kotlin
plugins {
    id("com.android.application") // or com.android.library, org.jetbrains.kotlin.multiplatform, java-platform
    id("com.raxdenstudios.android-versioning") version "<version>"
}

versioning {
    filePath = "version.properties" // relative to the module. This is the default.
}
```

The plugin works with these plugins. If none is applied, it only prints a warning, and no tasks are added.

| Module plugin | What the plugin does |
| --- | --- |
| `com.android.application` | Sets `versionName` and `versionCode` on every variant output. |
| `com.android.dynamic-feature` | Adds the tasks only. The version comes from the base app. |
| `com.android.library` | Sets `project.version` to the version name. |
| `org.jetbrains.kotlin.multiplatform` | Sets `project.version` to the version name. Every target uses it. |
| `java-platform` | Sets `project.version` to the version name. |

## The version file

```properties
MAJOR=1
MINOR=3
PATCH=4
DEV=2
```

- Version name: `MAJOR.MINOR.PATCH`, here `1.3.4`.
- Version code: `MAJOR * 1_000_000 + MINOR * 10_000 + PATCH * 100 + DEV`, here `1030402`.
- A missing key counts as `0`.
- `MINOR`, `PATCH` and `DEV` must be from 0 to 99. `MAJOR` must not be negative.
- The version code must not be more than 2,100,000,000 (the Google Play limit).
- A wrong file fails the build. The message names the file.

Libraries and platforms use `project.version` as the default version when they publish. See [Publishing plugins](publishing.md).

## Tasks

All tasks are in the group `versioning`.

| Task | What it does |
| --- | --- |
| `getVersion` | Prints only the version name. Use `./gradlew -q :app:getVersion` in scripts. |
| `showVersionInfo` | Prints the file path and the version. Apps also print the version code. |
| `increaseMajorVersion` | `MAJOR` + 1. Sets `MINOR`, `PATCH` and `DEV` to 0. |
| `increaseMinorVersion` | `MINOR` + 1. Sets `PATCH` and `DEV` to 0. |
| `increasePatchVersion` | `PATCH` + 1. Sets `DEV` to 0. |
| `increaseDevVersion` | `DEV` + 1. |

An `increase` task fails if the new version is not valid, for example when `PATCH` would pass 99.

## Good to know

- The file is written in a fixed order (`MAJOR`, `MINOR`, `PATCH`, `DEV`), without a timestamp. Other keys stay at the end.
- If several modules use the same file, each `increase` task changes it once per build. You can run `./gradlew increasePatchVersion` without a module path.
- You can run different `increase` tasks together. They run in this order: major, minor, patch, dev. For example, `increaseMinorVersion increasePatchVersion` gives `1.4.1`.
- The tasks work with the configuration cache. If `version.properties` changes, the cache is not used.
- The version is read once per build. Run `increase` tasks and publish tasks in separate Gradle calls. Otherwise the publish uses the old version.

## See also

- [Publishing plugins](publishing.md)
- [README](../README.md)
