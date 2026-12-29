// The moments the app asks something: payday, to share the pay out, and the end of a month, to look back on it.
plugins {
    alias(libs.plugins.rudwallet.android.feature)
}

android { namespace = "com.rudnam.wallet.feature.moments" }

dependencies {
    implementation(project(":core:common"))
    testImplementation(libs.robolectric)
}
