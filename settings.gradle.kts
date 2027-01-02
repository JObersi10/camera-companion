pluginManagement {
    repositories {
        google()
        // Maven Central refuses computers of GitHub now and then, because so many others ask from the same address.
        if (System.getenv("CI") != null) maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Maven Central refuses computers of GitHub now and then, because so many others ask from the same address.
        if (System.getenv("CI") != null) maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "camera-companion"
include(":app", ":media", ":core-camera", ":camera-link", ":camera-sony", ":camera-gopro", ":camera-blackmagic", ":gimbal-dji", ":gestures", ":tracking", ":wear")
