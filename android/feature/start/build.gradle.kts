// The first screens: what someone is saving for, what they have, and which apps they pay with.
plugins {
    alias(libs.plugins.rudwallet.android.feature)
}

android { namespace = "com.rudnam.wallet.feature.start" }

dependencies {
    implementation(project(":core:common"))
    testImplementation(libs.androidx.navigation.testing)
    testImplementation(libs.robolectric)
}
