// The iPhone and iPad app. It compiles the Android app's own sources (../app/src), see README.md.
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "arvio-ios"
include(":compat", ":core", ":shell")
