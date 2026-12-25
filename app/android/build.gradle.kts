plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

val appVersion = rootProject.extra["appVersion"] as String

android {
    namespace = "org.vetalguru.moneylog"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "org.vetalguru.moneylog"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        // 1.2.3 is 10203: grows with every version.
        versionCode = appVersion.split('.').fold(0) { code, part -> code * 100 + part.toInt() }
        versionName = appVersion
    }

    // The key comes from the environment (GitHub secrets), never from the
    // repository. Without it the release build stays unsigned.
    val keystore = providers.environmentVariable("MONEYLOG_KEYSTORE_PATH").orNull
    signingConfigs {
        if (!keystore.isNullOrEmpty()) {
            create("release") {
                storeFile = file(keystore)
                storePassword = providers.environmentVariable("MONEYLOG_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("MONEYLOG_KEY_ALIAS").get()
                keyPassword = storePassword
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            // Lives beside the released app and never touches its records.
            applicationIdSuffix = ".debug"
        }
    }

    buildFeatures { compose = true }
    // Bouncy Castle, which SMB needs, has it twice.
    packaging.resources.excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
    testOptions { unitTests.isIncludeAndroidResources = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

base.archivesName.set("moneylog-$appVersion-android")

dependencies {
    implementation(project(":ui"))
    implementation(libs.androidx.activity.compose)
    implementation("org.vetalguru.offlinesync:android")

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}

tasks.withType<Test>().configureEach {
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        events("failed")
    }
}
