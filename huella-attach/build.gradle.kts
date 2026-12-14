// A -javaagent that puts Huella in an app that does not include it: the recording bar's shortcut on its windows,
// and with the control option, scripts from huella --attach. Its jar holds Huella's core, control and command line.
plugins {
    id("huella-published")
}

description = "Huella's agent: the recording bar and huella --attach in a JavaFX app that does not include Huella, " +
    "with no change to its code."

// compileOnly: the jar holds them, so its POM names no dependency and a build that adds it gets no second copy
dependencies {
    for (p in listOf(":huella", ":huella-control", ":huella-cli")) {
        compileOnly(project(p))
        testImplementation(project(p))
    }
}

fun outputOf(path: String) = project(path).extensions.getByType<SourceSetContainer>()["main"].output

// The jar the JVM loads: java -javaagent:huella-attach.jar=control -jar app.jar
tasks.jar {
    manifest {
        attributes(
            "Premain-Class" to "co.vimagox.huella.attach.Agent",
            "Agent-Class" to "co.vimagox.huella.attach.Agent",
            "Implementation-Version" to project.version,
        )
    }
    from(outputOf(":huella"))
    from(outputOf(":huella-control"))
    from(outputOf(":huella-cli"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.test {
    dependsOn(tasks.jar)
    // The tests start an app with the agent in a JVM of its own.
    systemProperty("huella.test.agent", tasks.jar.get().archiveFile.get().asFile.absolutePath)
    systemProperty("huella.test.classpath", sourceSets["test"].runtimeClasspath.asPath)
}
