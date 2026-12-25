plugins { alias(libs.plugins.kotlin.jvm) }

dependencies {
    api(project(":client"))
    implementation(libs.sqlite.jdbc)
}
