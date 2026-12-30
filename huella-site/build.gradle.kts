// Huella's web site (vimagox.dev/huella): the landing page and the docs, rendered from site/ and docs/. Not published:
// ./gradlew :huella-site:site writes it to huella-site/build/site.
plugins {
    id("huella-java-library")
}

description = "Huella's web site: the landing page and the docs."

dependencies {
    implementation(libs.commonmark)
    implementation(libs.commonmark.tables)
    implementation(libs.commonmark.anchors)
}

tasks.register<JavaExec>("site") {
    group = "documentation"
    description = "Writes Huella's web site to build/site: the landing page and the docs."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("co.vimagox.huella.site.SiteBuilder")
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
    val root = rootProject.layout.projectDirectory
    val out = layout.buildDirectory.dir("site")
    inputs.dir(root.dir("site"))
    inputs.dir(root.dir("docs"))
    inputs.dir(root.dir("brand"))
    outputs.dir(out)
    argumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "--site", root.dir("site").asFile.path,
            "--docs", root.dir("docs").asFile.path,
            "--brand", root.dir("brand").asFile.path,
            "--out", out.get().asFile.path,
        )
    })
}
