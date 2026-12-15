// Huella's diagnostics: what a replay's steps caused in the app that a person does not see. Optional, off by default.
plugins { id("huella-java-library") }

description = "Huella's diagnostics: hidden exceptions, UI thread stalls and windows not released, per step."

evaluationDependsOn(":huella")

dependencies {
    api(project(":huella"))
    // the demo app the core's tests drive
    testImplementation(rootProject.project(":huella").the<SourceSetContainer>()["test"].output)
}
