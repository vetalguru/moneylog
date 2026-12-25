plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    api(project(":client"))
    implementation("org.vetalguru.offlinesync:webdav")
    implementation("org.vetalguru.offlinesync:smb")
    testImplementation(libs.junit)
    testImplementation("org.vetalguru.offlinesync:jdbc")
    testImplementation(testFixtures(project(":client")))
}
