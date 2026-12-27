pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "FrogTick"
include(":core", ":app")

// The library shared with HopMap, checked out next to this folder (or next to a parent of it).
// -PpondKitDir=... builds against another copy of it.
includeBuild(
    providers.gradleProperty("pondKitDir").orNull?.let { File(it) } ?: generateSequence(rootDir.parentFile) { it.parentFile }.map { File(it, "pond-kit") }.firstOrNull { it.isDirectory }
        ?: error("pond-kit not found next to FrogTick"),
)
