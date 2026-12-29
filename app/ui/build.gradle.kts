plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(17)

    android {
        namespace = "org.vetalguru.moneylog.ui"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
    }
    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            api("org.vetalguru.moneylog:screens")
            api(libs.compose.runtime)
            api(libs.compose.foundation)
            api(libs.compose.ui)
            api(libs.compose.material3)
        }
        getByName("desktopTest") {
            dependencies {
                implementation(libs.junit)
                implementation(libs.compose.ui.test)
                implementation(compose.desktop.currentOs)
                implementation("org.vetalguru.offlinesync:jdbc")
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        events("failed")
    }
    // Pictures of the screens, for a look at them: CI keeps them.
    val pictures = layout.buildDirectory.dir("screenshots")
    systemProperty("moneylog.screenshots", pictures.get().asFile.path)
    // So a run that Gradle takes from its cache has them too.
    outputs.dir(pictures).withPropertyName("pictures")
}
