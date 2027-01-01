plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    api(libs.kotlinx.serialization.json)
    implementation(libs.tink.android)
    api(libs.jsoup)

    testImplementation(libs.junit)
}
