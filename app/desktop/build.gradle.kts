import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

val appVersion = rootProject.extra["appVersion"] as String

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":ui"))
    implementation("org.vetalguru.offlinesync:jdbc")
    implementation(compose.desktop.currentOs)
    testImplementation(libs.junit)
}

val versionResource = tasks.register("versionResource") {
    val out = layout.buildDirectory.dir("generated/version")
    val version = appVersion
    inputs.property("version", version)
    outputs.dir(out)
    doLast { out.get().file("moneylog-version.txt").asFile.apply { parentFile.mkdirs() }.writeText(version) }
}
sourceSets.main {
    resources.srcDir(versionResource)
    // The window's icon.
    resources.srcDir("icons")
}

compose.desktop {
    application {
        mainClass = "org.vetalguru.moneylog.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Deb)
            packageName = "moneylog"
            packageVersion = appVersion
            description = "Personal finance manager"
            vendor = "vetalguru"
            copyright = "MIT"
            licenseFile.set(rootDir.resolve("../LICENSE"))
            modules("java.sql", "java.naming", "jdk.crypto.ec", "java.instrument", "jdk.unsupported", "java.security.jgss")
            windows {
                iconFile.set(project.file("icons/moneylog.ico"))
                menu = true
                menuGroup = "moneylog"
                shortcut = true
                dirChooser = true
                // Installs without administrator rights.
                perUserInstall = true
                // Fixed: a newer MSI replaces the installed version.
                upgradeUuid = "0b1c5a52-6a0e-4a0d-9d39-6a7f7c1c2e10"
            }
            linux {
                iconFile.set(project.file("icons/moneylog.png"))
                menuGroup = "Office;Finance;"
                appCategory = "office"
                shortcut = true
            }
        }
    }
}
