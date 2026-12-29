// Goals: the years ahead, what the user is saving for, and each goal's own page.
plugins {
    alias(libs.plugins.rudwallet.android.feature)
}

android { namespace = "com.rudnam.wallet.feature.goals" }

dependencies {
    implementation(project(":core:common"))
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.navigation.testing)
}
