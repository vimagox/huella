// What Huella knows of Ladrillo's components. Ladrillo is compileOnly: the app brings it.
plugins {
    id("huella-java-library")
}

description = "Huella for Ladrillo: steps for Ladrillo's composite components."

dependencies {
    api(project(":huella"))
    compileOnly(libs.ladrillo)
    testImplementation(libs.ladrillo)
}
