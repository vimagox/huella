// Huella from Maven local (./gradlew publishLocal), for a project that is set up as the docs say: Central only. Give it
// to that project's Gradle, which then also looks in Maven local, for Huella's group alone:
//
//     ./gradlew build --init-script <huella>/gradle/try-local.init.gradle.kts
//
// The project itself never names Maven local, so a docs snippet that is wrong fails here too.
fun RepositoryHandler.huellaLocal() = mavenLocal { content { includeGroup("co.vimagox.huella") } }

settingsEvaluated {
    // where the settings list repositories, there (a project may not add its own); else in every project
    val shared = dependencyResolutionManagement.repositories
    if (shared.isNotEmpty()) shared.huellaLocal()
    else gradle.allprojects { repositories.huellaLocal() }
}
