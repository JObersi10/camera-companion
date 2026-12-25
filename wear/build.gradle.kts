plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "app.jobersi10.cameracompanion.wear"
    compileSdk { version = release(36) { minorApiLevel = 1 } }
    defaultConfig {
        // The same as on the phone, and signed with the same key. Otherwise Android lets the two not talk to each other.
        applicationId = "app.jobersi10.cameracompanion"
        minSdk = 30
        targetSdk = 35
        versionCode = 1028
        versionName = "1.0.0"
    }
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
            signingConfig = signingConfigs.findByName("private") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test -> providers.gradleProperty("robolectric.repo").orNull?.let { test.systemProperty("maven.repo.local", it) } }
        }
    }
}
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
dependencies {
    implementation(project(":core-camera"))
    implementation(platform(libs.compose.bom))
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.coroutines.android)
    implementation(libs.play.services.wearable)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui.test.manifest)
}
