// The core: what apps depend on. Java 8 bytecode, no dependency but JavaFX (which the app brings).
plugins {
    id("huella-published")
}

description = "Huella: records and replays what a person does in a JavaFX app, as readable steps."

// The demo app of the tests, in a window, with the recording bar on Shortcut+Shift+R: ./gradlew :huella:demo
tasks.register<JavaExec>("demo") {
    group = "application"
    description = "Shows the demo app the tests drive, with Huella's recording bar on Shortcut+Shift+R."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("co.vimagox.huella.demo.Demo")
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
}

// The guide to the format is docs/scripts.md, the same text on the site, from huella guide and from the MCP server.
tasks.processResources {
    from(rootProject.file("docs/scripts.md")) {
        into("co/vimagox/huella/format")
        rename { "guide.md" }
    }
}
