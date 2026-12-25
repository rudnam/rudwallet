// Pieces of screen that know the app's models: money and dates, category tiles, the record list.
plugins {
    alias(libs.plugins.rudwallet.android.library.compose)
}

android { namespace = "com.rudnam.wallet.core.ui" }

dependencies {
    api(project(":core:model"))
    api(project(":core:designsystem"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    testImplementation(project(":core:testing"))
}

// ServerTextTest reads the website's table, so a change to it must run the test again.
tasks.withType<Test>().configureEach {
    inputs.file(rootProject.file("../web/src/locales/ja.ts")).withPathSensitivity(PathSensitivity.NONE)
}
