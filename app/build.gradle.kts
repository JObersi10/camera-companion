import java.time.Duration

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "app.jobersi10.cameracompanion"
    compileSdk { version = release(36) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "app.jobersi10.cameracompanion"
        minSdk = 29
        targetSdk = 36
        versionCode = 28
        versionName = "1.0.0"
        // Which state of the code this is, to tell whether a beta version is newer. A pull request is built from a merge that nobody else has.
        fun git(vararg arguments: String) = providers.exec { commandLine("git", *arguments); isIgnoreExitValue = true }.standardOutput.asText.map { it.trim() }.getOrElse("")
        val commit = providers.environmentVariable("BUILD_COMMIT").orNull ?: git("rev-parse", "HEAD")
        buildConfigField("String", "COMMIT", "\"${commit.takeIf { it.matches(Regex("[0-9a-f]{40}")) }.orEmpty()}\"")
        buildConfigField("long", "COMMIT_SECONDS", "${git("log", "-1", "--format=%ct").toLongOrNull() ?: 0}L")
        buildConfigField("boolean", "IS_TEST_BUILD", "${providers.environmentVariable("SIGNING_KEY_FILE").orNull == null}")
    }
    // Only the release workflow knows the private key. See docs/releasing.md.
    val keyFile = providers.environmentVariable("SIGNING_KEY_FILE").orNull
    if (keyFile != null) signingConfigs.create("private") {
        storeFile = file(keyFile)
        storePassword = providers.environmentVariable("SIGNING_PASSWORD").get()
        keyAlias = providers.environmentVariable("SIGNING_KEY_ALIAS").get()
        keyPassword = storePassword
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Without the private key, it becomes a test build.
            signingConfig = signingConfigs.findByName("private") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Only the processors that phones have. The hand recognition would add 9 MB for each of the others.
    defaultConfig { ndk { abiFilters += "arm64-v8a" } }
    // The network that follows subjects is large. Compressed, the download is about half the size.
    packaging { jniLibs { useLegacyPackaging = true } }
    buildFeatures { compose = true; buildConfig = true }
    // Each translation shows up in Android's settings by itself.
    androidResources { generateLocaleConfig = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // A test that waits for itself should fail instead of hanging.
                it.timeout.set(Duration.ofMinutes(5))
                // Lets a small disk keep Robolectric's Android images elsewhere.
                providers.gradleProperty("robolectric.repo").orNull?.let { path ->
                    it.systemProperty("maven.repo.local", path)
                }
            }
        }
    }
}
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
dependencies {
    implementation(project(":core-camera"))
    implementation(project(":camera-link"))
    implementation(project(":camera-sony"))
    implementation(project(":camera-gopro"))
    implementation(project(":camera-blackmagic"))
    implementation(project(":gimbal-dji"))
    implementation(project(":gestures"))
    implementation(project(":tracking"))
    implementation(project(":media"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.datastore)
    implementation(libs.coroutines.android)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.effect)
    // Talks to the app on a watch, through what every Android phone with a watch has anyway. Brings no statistics.
    implementation(libs.play.services.wearable)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    // Runs the neural networks on a computer.
    testImplementation(libs.onnxruntime.jvm)
    testImplementation(libs.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)
}
