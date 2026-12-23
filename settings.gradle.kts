pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "sony-creators"
include(":app", ":media", ":core-camera", ":camera-link", ":camera-sony", ":camera-gopro", ":camera-blackmagic", ":gimbal-dji", ":gestures", ":tracking")
