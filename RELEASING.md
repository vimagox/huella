# Releasing to Maven Central

`./gradlew publishToCentral -Pversion=x.y.z` stages every published artifact, checks the bundle and uploads it to the
Central Portal, where a person looks at it and presses Publish. What it publishes, all in the group `co.vimagox.huella`:

| Artifact | What it is |
|---|---|
| `huella` | the core: recording, replay, the format, the recording bar |
| `huella-control` | the control an app opens so local tools reach it (`Control.start`) |
| `huella-cli` | the command line and the MCP server; `huella-cli-x.y.z-all.jar` beside it has the core and control inside |
| `huella-attach` | the Java agent: one jar with everything inside, so its POM names no dependency |
| `huella-ladrillo` | the adapter for Ladrillo's components; Ladrillo is the app's own (compileOnly) |

Each with sources and javadoc jars, a POM Central accepts (name, description, URL, MIT licence, developer, source
control), Gradle module metadata, checksums and a signature. JavaFX is in no POM: an app brings its own. The bytecode
is Java 8 whichever JDK builds it. `huella-site` is not published.

## Once: what a person does

The account on the Central Portal, the namespace `co.vimagox` (which covers `co.vimagox.huella`), the user token and
the signing key are the same as Abanico's; its `RELEASING.md` says how each is made. Gradle reads them from
`~/.gradle/gradle.properties` or the environment, never from this repository:

```properties
centralUsername=<token user name>
centralPassword=<token password>
signing.gnupg.executable=gpg
signing.gnupg.keyName=<key id>
signing.gnupg.passphrase=<its passphrase>
```

or `signingInMemoryKey` and `signingInMemoryKeyPassword` (`ORG_GRADLE_PROJECT_...` in CI) for an exported key.

## Each release

1. `main` is green on every Java version in CI.
2. **Ladrillo first.** `huella-ladrillo` is built against the Ladrillo of `gradle/libs.versions.toml`; set it to the
   released version, which must be on Central (or, to rehearse, in Maven local).
3. **Rehearse it, as a user would.** The candidate goes to Maven local under the version it will have, unsigned:

   ```sh
   ./gradlew publishLocal -Pversion=0.1.0
   ```

   In a project made by following the docs, give every Gradle command the init script, which adds Maven local for
   Huella's group only; the project names Central alone, as the docs do, so a wrong snippet fails here:

   ```sh
   ./gradlew build --init-script <huella>/gradle/try-local.init.gradle.kts
   ```

   The command line and the agent are jars in `~/.m2/repository/co/vimagox/huella/huella-cli/0.1.0/` and
   `.../huella-attach/0.1.0/`. Go through Getting started, a bug report, `huella run`, `huella mcp` with an agent, the
   agent in an app that does not include Huella. When done, take the local copy away (publishLocal prints the command).
4. Look at what would go, without uploading:

   ```sh
   ./gradlew stageForCentral -Pversion=0.1.0
   ```

   It writes `build/central/huella-0.1.0.zip` and says "The bundle is complete: signed, with checksums, sources and
   javadoc", or what is missing. `-Pcentral.sign=false` stages it unsigned, to look at without a key.
5. Upload it:

   ```sh
   ./gradlew publishToCentral -Pversion=0.1.0
   ```

   It refuses a `-SNAPSHOT` version, an unsigned bundle or missing credentials. The deployment waits in the portal
   (<https://central.sonatype.com/publishing/deployments>): look at its files, then press **Publish**, or **Drop** to
   leave nothing behind. It reaches Maven Central in about half an hour.
6. Once Central shows it, say so in the README, tag it (`git tag v0.1.0 && git push origin v0.1.0`) and set `version`
   in `gradle.properties` to the next `-SNAPSHOT`.

A version on Central can never be changed or taken back: a mistake is fixed by the next version.
