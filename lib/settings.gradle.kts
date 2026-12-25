rootProject.name = "moneylog-lib"

// The part with no pixels: the accounting rules, the local store with sync,
// and what every screen holds and does. A build of its own, so it needs neither the Android SDK nor Compose.
// The app takes it in with includeBuild (app/settings.gradle.kts).

pluginManagement {
    repositories {
        // Google's mirror of Maven Central first: parallel CI jobs on a cold
        // cache get HTTP 429 from repo.maven.apache.org.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
    }
    versionCatalogs {
        create("libs") { from(files("../gradle/libs.versions.toml")) }
    }
}

includeBuild("../offline-sync")

include(":core", ":client", ":jdbc", ":screens")
