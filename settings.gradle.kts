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

rootProject.name = "ColabNative"

include(":app")
include(":core:designsystem")
include(":core:auth")
include(":core:colab-api")
include(":core:jupyter")
include(":core:storage")
include(":core:service")
include(":feature:notebook")
include(":feature:terminal")
include(":feature:runtime")
include(":feature:ai-secrets")
