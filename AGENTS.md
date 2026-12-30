# AGENTS.md

Huella records and replays what a person does in a JavaFX app, as readable steps. Read `design/direction.md` (what it is,
the layers, the names) and `PLAN.md` (what comes when) before writing code.

## Rules

- Java 8 bytecode that runs on JavaFX 8 and on OpenJFX 17, 21 and 25. No JavaFX internals (`com.sun.*`), and no runtime
  dependency but JavaFX. Features only newer JavaFX has (`javafx.scene.robot.Robot`, `Platform.isKeyLocked`) are found by
  reflection and degrade on 8.
- Fresh code only: designed and written new from `PLAN.md`. Never copy, port or open the sources of another recording or
  testing tool (TestFX, Marathon, Jubula, QF-Test or any other) while writing Huella; their public documentation may be
  read to learn what exists.
- Generic only: names and words are UI words, never one application's.
- Privacy first: a secret is never written to a recording, and a recording is never sent anywhere by Huella itself.
- The core (`huella`) knows only JavaFX. What it knows of a component library is in an adapter module of its own
  (`huella-ladrillo`); no component library depends on Huella.
- Tests drive real JavaFX scenes (TestFX in tests only is fine). Each step kind is recorded and replayed in a test, on
  every JavaFX version in CI.
- Commits: one line with the general idea, no trailers, the GitHub no-reply email in this repository's git config.

## Build

```sh
./gradlew build                     # Java 8: a JDK 8 that bundles JavaFX must be installed (one downloaded has none)
./gradlew build -Phuella.java=17    # or 21, 25: OpenJFX from Maven Central
./gradlew :huella:demo -Phuella.java=21   # the demo app the tests drive, with the recording bar on Shortcut+Shift+R
./gradlew :huella-diagnostics:demo -Phuella.java=21   # the same with diagnostics on, for the bar's bug report
./gradlew :huella-cli:demo -Phuella.java=21 --args="run demo --diagnostics"   # the command line on the demo's scripts
./gradlew :huella-cli:allJar        # the command line and MCP server, with the core, in one jar
./gradlew :huella-attach:jar        # the -javaagent, with the core, the control and the command line inside
./gradlew publishLocal -Pversion=0.1.0      # a release candidate in Maven local, unsigned (RELEASING.md)
./gradlew stageForCentral -Pversion=0.1.0   # the bundle for Maven Central, checked, in build/central; uploads nothing
```

`huella-ladrillo` takes Ladrillo (`gradle/libs.versions.toml`) from Maven Central; a candidate in Maven local, with
`--init-script ../ladrillo/gradle/try-local.init.gradle.kts`.

`site/` (the landing page, the template, the order of the docs) and `docs/` are vimagox.dev/huella, built by
`./gradlew :huella-site:site` and published by CI from `main`. `docs/scripts.md` is also the guide the core ships
(`huella guide`, the MCP server): keep it free of links, as it is read as plain text there too.
