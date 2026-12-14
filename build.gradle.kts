import java.net.HttpURLConnection
import java.net.URI
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// ----- Maven Central -----
//
// ./gradlew publishToCentral -Pversion=0.1.0 stages every published module (buildSrc's huella-published), checks the
// bundle and uploads it to the Central Portal, where a person looks at it and presses Publish (or
// -Pcentral.publish=automatic). stageForCentral does all but the upload, to look at what would go. Credentials (a
// Central Portal user token) and the signing key come from Gradle properties or the environment: centralUsername,
// centralPassword, signingInMemoryKey... (RELEASING.md).

val published = listOf(":huella", ":huella-control", ":huella-cli", ":huella-attach", ":huella-ladrillo")
val centralDir = layout.buildDirectory.dir("central")
val releaseVersion = providers.gradleProperty("version").getOrElse("unspecified")

val stageForCentral = tasks.register("stageForCentral") {
    group = "publishing"
    description = "Stages Huella's modules for Maven Central in build/central, and bundles them; uploads nothing."
    for (p in published) dependsOn("$p:publishAllPublicationsToStagingRepository")
    val root = centralDir
    val version = releaseVersion
    doLast {
        val repo = root.get().dir("repository").asFile
        val bundle = root.get().file("huella-$version.zip").asFile
        // this version's files only: earlier versions staged in the same folder stay out
        val files = repo.walkTopDown()
            .filter { it.isFile && it.parentFile.name == version && !it.name.startsWith("maven-metadata") }.toList()
        if (files.isEmpty()) throw GradleException("Nothing staged for version $version in $repo")
        val problems = mutableListOf<String>()
        for (f in files.filter { it.extension in listOf("jar", "pom", "module") }) {
            for (sum in listOf("md5", "sha1")) if (!File(f.path + "." + sum).exists()) problems.add("${f.name}: no .$sum")
            if (!File(f.path + ".asc").exists()) problems.add("${f.name}: not signed")
        }
        for (pom in files.filter { it.extension == "pom" }) {
            val base = pom.path.removeSuffix(".pom")
            for (kind in listOf("sources", "javadoc")) {
                if (!File("$base-$kind.jar").exists()) problems.add("${pom.name}: no $kind jar")
            }
        }
        bundle.parentFile.mkdirs()
        ZipOutputStream(bundle.outputStream()).use { zip ->
            for (f in files) {
                zip.putNextEntry(ZipEntry(f.relativeTo(repo).invariantSeparatorsPath))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        val modules = files.map { it.parentFile.parentFile.name }.toSortedSet()
        logger.lifecycle("Staged ${files.size} files of ${modules.size} artifacts ($modules), version $version, in $bundle")
        if (problems.isEmpty()) logger.lifecycle("The bundle is complete: signed, with checksums, sources and javadoc.")
        else logger.lifecycle("Not ready for Central yet:\n  " + problems.joinToString("\n  "))
        extra["problems"] = problems
        extra["bundle"] = bundle
    }
}

// ./gradlew publishLocal -Pversion=0.1.0: the candidate in Maven local (~/.m2), unsigned, under the version it will
// have, to go through the docs as they are before a release: a project of yours reads it with the init script
// gradle/try-local.init.gradle.kts, so nothing in it differs from the docs.
tasks.register("publishLocal") {
    group = "publishing"
    description = "Publishes Huella's modules to Maven local, unsigned, to try a version before a release."
    for (p in published) dependsOn("$p:publishToMavenLocal")
    val version = releaseVersion
    val initScript = rootProject.file("gradle/try-local.init.gradle.kts").path
    doLast {
        val local = File(System.getProperty("user.home"), ".m2/repository/co/vimagox/huella")
        logger.lifecycle("Published Huella $version to $local, unsigned.")
        logger.lifecycle("Try it: in a project that follows the docs, ./gradlew <tasks> --init-script $initScript")
        logger.lifecycle("Then take it away, so the release comes from Central: rm -rf $local/*/$version")
    }
}

tasks.register("publishToCentral") {
    group = "publishing"
    description = "Stages Huella for Maven Central and uploads the bundle to the Central Portal (-Pversion=x.y.z, " +
        "credentials and key given)."
    dependsOn(stageForCentral)
    val version = releaseVersion
    val user = providers.gradleProperty("centralUsername").orElse(providers.environmentVariable("CENTRAL_USERNAME"))
    val password = providers.gradleProperty("centralPassword").orElse(providers.environmentVariable("CENTRAL_PASSWORD"))
    val publishing = providers.gradleProperty("central.publish").getOrElse("user_managed").uppercase()
    doLast {
        if (version.endsWith("SNAPSHOT") || version == "unspecified") {
            throw GradleException("Central takes releases only: give the version, -Pversion=0.1.0 (this is $version)")
        }
        @Suppress("UNCHECKED_CAST")
        val problems = stageForCentral.get().extra["problems"] as List<String>
        if (problems.isNotEmpty()) {
            throw GradleException("The bundle is not ready for Central:\n  " + problems.joinToString("\n  "))
        }
        if (!user.isPresent || !password.isPresent) {
            throw GradleException("Give the Central Portal user token: centralUsername and centralPassword " +
                "(Gradle properties or ORG_GRADLE_PROJECT_...)")
        }
        if (publishing !in listOf("USER_MANAGED", "AUTOMATIC")) {
            throw GradleException("-Pcentral.publish is user_managed or automatic")
        }
        val bundle = stageForCentral.get().extra["bundle"] as File
        val boundary = "----huella" + System.nanoTime()
        val url = URI("https://central.sonatype.com/api/v1/publisher/upload?name=huella-$version" +
            "&publishingType=$publishing").toURL()
        val c = url.openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        val token = Base64.getEncoder().encodeToString("${user.get()}:${password.get()}".toByteArray())
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        c.outputStream.use { out ->
            out.write(("--$boundary\r\nContent-Disposition: form-data; name=\"bundle\"; filename=\"${bundle.name}\"" +
                "\r\nContent-Type: application/octet-stream\r\n\r\n").toByteArray())
            bundle.inputStream().use { it.copyTo(out) }
            out.write("\r\n--$boundary--\r\n".toByteArray())
        }
        val code = c.responseCode
        val answer = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        if (code !in 200..299) throw GradleException("The Central Portal refused the bundle ($code): $answer")
        logger.lifecycle("Uploaded ${bundle.name}: deployment $answer. " + if (publishing == "USER_MANAGED")
            "Look at it on https://central.sonatype.com/publishing/deployments and press Publish."
        else "It publishes once validated.")
    }
}
