// The command line and the MCP server: run scripts against an app started in a JVM of its own, or one with Huella's
// control open. No dependency but Huella's core and control, and JavaFX (which the app brings).
plugins {
    id("huella-java-library")
}

description = "Huella's command line and MCP server: run scripts against a JavaFX app, list its targets."

dependencies {
    implementation(project(":huella"))
    implementation(project(":huella-control"))
}

tasks.jar {
    manifest {
        attributes("Main-Class" to "co.vimagox.huella.cli.Main", "Implementation-Version" to project.version)
    }
}

// One jar with Huella's core and control inside:
//   java -jar huella-cli-all.jar run ... --classpath app.jar --app com.example.Main
val allJar = tasks.register<Jar>("allJar") {
    group = "build"
    description = "The command line with Huella's core and control in one jar."
    archiveClassifier.set("all")
    manifest.from(tasks.jar.get().manifest)
    from(sourceSets["main"].output)
    from(project(":huella").extensions.getByType<SourceSetContainer>()["main"].output)
    from(project(":huella-control").extensions.getByType<SourceSetContainer>()["main"].output)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
tasks.assemble { dependsOn(allJar) }

tasks.test {
    // The app's JVM gets the tests' classpath: Huella, JavaFX on 11+, Monocle, and the test apps.
    systemProperty("huella.test.classpath", sourceSets["test"].runtimeClasspath.asPath)
}
