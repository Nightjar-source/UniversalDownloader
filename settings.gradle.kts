pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "KarrarDownloadManager"
include(":app")
include(":karrar-downloader")
// Isolated yt-dlp Proof of Concept. Deliberately separate from :app until a live
// permitted sample is proven end-to-end on a device (see media-extraction-poc/README.md).
include(":media-extraction-poc")
