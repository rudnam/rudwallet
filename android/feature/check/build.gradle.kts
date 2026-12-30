// Payments waiting for a check: the newest one on Home and Activity, and all of them as a stack of cards.
plugins {
    alias(libs.plugins.rudwallet.android.feature)
}

android { namespace = "com.rudnam.wallet.feature.check" }

dependencies {
    implementation(project(":core:common"))
    testImplementation(libs.robolectric)
}
