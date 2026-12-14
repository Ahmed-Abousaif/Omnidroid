plugins {
    id("com.android.library")
    id("kotlin-android")
}

// Format-neutral archive plumbing shared by the native archive backends
// (omnidroid-7z today). Holds no native code of its own.
android {
    namespace = "com.omnidroid.archive"
}

dependencies {
    implementation(deps.libs.kotlinxCoroutinesAndroid)
}
