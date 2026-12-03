/*
 * Attribution: FlagKit Android drawable resources adapted from Komikku (:flagkit),
 * originally derived from murgupluoglu/flagkit-android (Apache-2.0 / MIT compatible).
 */
plugins {
    alias(mihonx.plugins.android.library)
    alias(mihonx.plugins.spotless)
}

android {
    namespace = "com.murgupluoglu.flagkit"
}

dependencies {
    implementation(projects.core.common)
}
