plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "io.github.jobersi10.cameracompanion.wear"
    compileSdk { version = release(36) { minorApiLevel = 1 } }
    defaultConfig {
        // The same as on the phone, and signed with the same key. Otherwise Android lets the two not talk to each other.
        applicationId = "io.github.jobersi10.cameracompanion"
        minSdk = 30
        targetSdk = 35
        versionCode = 1027
        versionName = "0.20.0"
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
}
