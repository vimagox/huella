// A module published to Maven Central: sources and javadoc jars, the POM Central asks for, a signature when a key is
// given, and the staging repository (build/central at the repository's root) that the root build's stageForCentral
// bundles and publishToCentral uploads (RELEASING.md).
//
// The signing key comes from Gradle properties or the environment, never from the repository:
//   signingInMemoryKey, signingInMemoryKeyPassword (ORG_GRADLE_PROJECT_signingInMemoryKey...): an ASCII-armoured key;
//   or signing.gnupg.keyName (and gpg on the PATH): the local gpg's key.
plugins {
    id("huella-java-library")
    `maven-publish`
    signing
}

java {
    withJavadocJar()
}

// the version in the jar, for an app's diagnostics and the MCP server's serverInfo
tasks.named<Jar>("jar") {
    manifest {
        attributes("Implementation-Title" to project.name, "Implementation-Version" to project.version.toString())
    }
}

val stagingDir = rootProject.layout.buildDirectory.dir("central/repository")

publishing {
    repositories {
        maven {
            name = "staging"
            url = uri(stagingDir)
        }
    }
    publications.create<MavenPublication>("maven") {
        from(components["java"])
        pom {
            name.set(project.name)
            description.set(provider { project.description })
            url.set("https://vimagox.dev/huella/")
            inceptionYear.set("2026")
            licenses {
                license {
                    name.set("MIT License")
                    url.set("https://opensource.org/licenses/MIT")
                    distribution.set("repo")
                }
            }
            developers {
                developer {
                    id.set("vimagox")
                    name.set("vimagox")
                    url.set("https://github.com/vimagox")
                }
            }
            scm {
                url.set("https://github.com/vimagox/huella")
                connection.set("scm:git:https://github.com/vimagox/huella.git")
                developerConnection.set("scm:git:ssh://git@github.com/vimagox/huella.git")
            }
            issueManagement {
                system.set("GitHub")
                url.set("https://github.com/vimagox/huella/issues")
            }
        }
    }
}

// this version's earlier staged files go first: a jar built again beside an old signature would pass the bundle's
// check (a .asc beside every file) and fail at Central, where the signature no longer matches
tasks.withType<PublishToMavenRepository>().configureEach {
    val dir = stagingDir
    doFirst {
        if (repository.name == "staging") {
            val p = publication
            project.delete(dir.get().dir("${p.groupId.replace('.', '/')}/${p.artifactId}/${p.version}"))
        }
    }
}

// publishLocal never signs: what it publishes stays on this machine
val localOnly = gradle.startParameter.taskNames.any { it == "publishLocal" || it == ":publishLocal" }

signing {
    val key = findProperty("signingInMemoryKey") as String?
    when {
        // -Pcentral.sign=false: nothing signed, to look at the bundle without a key
        localOnly || findProperty("central.sign") == "false" -> {}
        key != null -> {
            useInMemoryPgpKeys(findProperty("signingInMemoryKeyId") as String?, key,
                findProperty("signingInMemoryKeyPassword") as String?)
            sign(publishing.publications)
        }
        findProperty("signing.gnupg.keyName") != null -> {
            useGpgCmd()
            sign(publishing.publications)
        }
        // no key: staged unsigned, to look at; publishToCentral refuses it
    }
}
