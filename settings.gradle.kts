plugins {
    // Downloads the JDK of -Phuella.java when no installed one matches.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "huella"

include("huella", "huella-ladrillo", "huella-control", "huella-diagnostics", "huella-cli", "huella-attach", "huella-site")
