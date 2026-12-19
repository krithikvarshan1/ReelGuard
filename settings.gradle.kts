pluginManagement {
    repositories {
        google { content { includeGroupByRegex("com[.]android.*"); includeGroupByRegex("androidx.*"); includeGroupByRegex("com[.]google.*") } }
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
rootProject.name = "ReelGuard"
include(":app")
if (providers.gradleProperty("performanceTests").isPresent) include(":fixture")
