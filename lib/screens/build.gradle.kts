plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    api(project(":client"))
    testImplementation(libs.junit)
    testImplementation(project(":jdbc"))
    testImplementation(testFixtures(project(":client")))
}
