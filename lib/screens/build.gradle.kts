plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    api(project(":client"))
    testImplementation(libs.junit)
    testImplementation("org.vetalguru.offlinesync:jdbc")
    testImplementation(testFixtures(project(":client")))
}
