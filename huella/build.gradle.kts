// The core: what apps depend on. Java 8 bytecode, no dependency but JavaFX (which the app brings).
plugins {
    id("huella-java-library")
}

description = "Huella: records and replays what a person does in a JavaFX app, as readable steps."

// The demo app of the tests, in a window: ./gradlew :huella:demo
tasks.register<JavaExec>("demo") {
    group = "application"
    description = "Shows the demo app the tests drive."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("co.vimagox.huella.demo.DemoApp")
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
}
