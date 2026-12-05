pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "live-meeting-transcriber-android"
include(":app", ":core:protocol", ":core:session")
