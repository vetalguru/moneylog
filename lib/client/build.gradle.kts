plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    `java-test-fixtures`
}

dependencies {
    api(project(":core"))
    implementation(libs.kotlinx.serialization.json)
    testFixturesImplementation(libs.junit)
    testImplementation(libs.junit)
    testImplementation(project(":jdbc"))
}
