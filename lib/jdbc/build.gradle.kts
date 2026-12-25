plugins { alias(libs.plugins.kotlin.jvm) }

dependencies {
    api(project(":client"))
    api("org.vetalguru.offlinesync:jdbc")
}
