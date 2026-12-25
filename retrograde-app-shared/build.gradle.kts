import javax.inject.Inject

plugins {
    id("com.android.library")
    id("kotlin-android")
    id("com.google.devtools.ksp")
    id("kotlinx-serialization")
}

abstract class PackageBundledFirmware : DefaultTask() {
    @get:InputFiles
    abstract val archives: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    abstract val fileSystem: FileSystemOperations

    @TaskAction
    fun packageFirmware() {
        fileSystem.sync {
            from(archives)
            into(outputDirectory)
        }
    }
}

val bundledFirmware =
    tasks.register<PackageBundledFirmware>("packageBundledFirmware") {
        archives.from(
            rootProject.file("omnidroid-cores/assets/pc-engine-cd.zip"),
            rootProject.file("omnidroid-cores/assets/neo-geo.zip"),
        )
        outputDirectory.set(layout.buildDirectory.dir("generated/assets/bundledFirmware"))
    }

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(bundledFirmware, PackageBundledFirmware::outputDirectory)
}

dependencies {
    implementation(project(":retrograde-util"))
    implementation(project(":omnidroid-chd"))
    implementation(project(":omnidroid-7z"))
    implementation(project(":omnidroid-rar"))
    implementation(project(":omnidroid-touchinput"))

    api(deps.libs.androidx.lifecycle.commonJava8)

    implementation(deps.libs.arch.work.runtime)
    implementation(deps.libs.arch.work.runtimeKtx)
    implementation(deps.libs.androidx.appcompat.appcompat)
    implementation(deps.libs.androidx.leanback.leanbackPreference)
    implementation(deps.libs.androidx.ktx.collection)
    implementation(deps.libs.androidx.ktx.core)
    implementation(deps.libs.androidx.ktx.coreKtx)
    implementation(deps.libs.androidx.fragment.fragment)
    implementation(deps.libs.androidx.fragment.ktx)
    implementation(deps.libs.androidx.activity.activity)
    implementation(deps.libs.androidx.activity.activityKtx)
    implementation(deps.libs.androidx.paging.common)
    implementation(deps.libs.androidx.paging.runtime)
    implementation(deps.libs.androidx.room.common)
    implementation(deps.libs.androidx.room.runtime)
    implementation(deps.libs.androidx.room.ktx)
    implementation(deps.libs.androidx.room.paging)
    implementation(deps.libs.androidx.documentfile)
    implementation(deps.libs.hilt.android)
    implementation(deps.libs.okHttp3)
    implementation(deps.libs.okio)
    implementation(deps.libs.retrofit)
    implementation(deps.libs.kotlin.serialization)
    implementation(deps.libs.kotlin.serializationJson)
    implementation(deps.libs.harmony)
    implementation(deps.libs.material)
    implementation(deps.libs.kotlinxCoroutinesAndroid)
    implementation(deps.libs.flowPreferences)

    ksp(deps.libs.androidx.room.compiler)

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}

ksp {
    // Exported schemas let migration tests open the database at older versions.
    arg("room.schemaLocation", "$projectDir/schemas")
}

android {
    defaultConfig {
        javaCompileOptions {
            annotationProcessorOptions {
                argument("room.schemaLocation", "$projectDir/schemas")
            }
        }
    }
    namespace = "com.omnidroid.lib"
}
