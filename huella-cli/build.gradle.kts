// The command line and the MCP server: run scripts against an app started in a JVM of its own, or one with Huella's
// control open. No dependency but Huella's core and control, and JavaFX (which the app brings).
plugins {
    id("huella-published")
}

description = "Huella's command line and MCP server: run scripts against a JavaFX app, list its targets."

// allJar takes the core's and the control's classes, and the publication makes it early: set them up first
evaluationDependsOn(":huella")
evaluationDependsOn(":huella-control")
evaluationDependsOn(":huella-diagnostics")

dependencies {
    implementation(project(":huella"))
    implementation(project(":huella-control"))
    implementation(project(":huella-diagnostics"))
    // the demo app the core's tests drive, with mistakes for diagnostics to find
    testImplementation(rootProject.project(":huella").the<SourceSetContainer>()["test"].output)
}

tasks.jar {
    manifest {
        attributes("Main-Class" to "co.vimagox.huella.cli.Main", "Implementation-Version" to project.version)
    }
}

// One jar with Huella's core, control and diagnostics inside:
//   java -jar huella-cli-all.jar run ... --classpath app.jar --app com.example.Main
val allJar = tasks.register<Jar>("allJar") {
    group = "build"
    description = "The command line with Huella's core, control and diagnostics in one jar."
    archiveClassifier.set("all")
    manifest.from(tasks.jar.get().manifest)
    from(sourceSets["main"].output)
    from(project(":huella").extensions.getByType<SourceSetContainer>()["main"].output)
    from(project(":huella-control").extensions.getByType<SourceSetContainer>()["main"].output)
    from(project(":huella-diagnostics").extensions.getByType<SourceSetContainer>()["main"].output)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
tasks.assemble { dependsOn(allJar) }

// Central has it beside the jar: huella-cli-VERSION-all.jar, to run with java -jar and nothing else
publishing.publications.named<MavenPublication>("maven") {
    artifact(allJar)
}

tasks.test {
    // The app's JVM gets the tests' classpath: Huella, JavaFX on 11+, Monocle, and the test apps.
    systemProperty("huella.test.classpath", sourceSets["test"].runtimeClasspath.asPath)
}
