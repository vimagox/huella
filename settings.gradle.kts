pluginManagement {
    // Ladrillo's build uses Abanico's Gradle plugin, from Abanico's sources beside this repository
    includeBuild("../abanico/gradle-plugin")
}

plugins {
    // Downloads the JDK of -Phuella.java when no installed one matches.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "huella"

// Ladrillo, for the adapter only: the core never depends on it.
includeBuild("../ladrillo") {
    // Its root project has the same coordinates as its library: name the library.
    dependencySubstitution {
        substitute(module("co.vimagox:ladrillo")).using(project(":ladrillo"))
    }
}

include("huella", "huella-ladrillo", "huella-control", "huella-cli", "huella-attach", "huella-site")
