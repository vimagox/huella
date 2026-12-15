// Huella's diagnostics: what a replay's steps caused in the app that a person does not see. Optional, off by default.
plugins { id("huella-java-library") }

description = "Huella's diagnostics: hidden exceptions, UI thread stalls and windows not released, per step."

evaluationDependsOn(":huella")

dependencies {
    api(project(":huella"))
    // the demo app the core's tests drive
    testImplementation(rootProject.project(":huella").the<SourceSetContainer>()["test"].output)
}

// The demo app in a window with the recording bar on Shortcut+Shift+R and diagnostics on: ./gradlew :huella-diagnostics:demo
tasks.register<JavaExec>("demo") {
    group = "application"
    description = "Shows the demo app with the recording bar and diagnostics on."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("co.vimagox.huella.diagnostics.demo.DemoWithDiagnostics")
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
    // JavaFX loads its native code; Java 24 and later warn unless it is allowed
    if ((findProperty("huella.java") as String? ?: "8").toInt() >= 24) jvmArgs("--enable-native-access=ALL-UNNAMED")
}
