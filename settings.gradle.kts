pluginManagement {
    repositories {
        google()
        maven { url = uri("https://repo1.maven.org/maven2") }
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // repo1 e' lo stesso Maven Central: la rete locale non risolve l'alias repo.maven.apache.org.
        maven { url = uri("https://repo1.maven.org/maven2") }
    }
}

rootProject.name = "ShiftRecorder"

include(":app")
include(":engine:audio")
include(":engine:transcription")
include(":service:shift")
include(":data:vault")
include(":bridge-api")
include(":bridge")
