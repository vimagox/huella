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
./gradlew build                     # Java 8 (a JDK 8 that bundles JavaFX), tests headless (Monocle)
./gradlew build -Phuella.java=17    # or 21, 25: OpenJFX from Maven Central; add -Pladrillo.java and -Pabanico.java
./gradlew :huella:demo              # the demo app the tests drive, in a window
./gradlew :huella-cli:allJar        # the command line and MCP server, with the core, in one jar
./gradlew :huella-attach:jar        # the -javaagent, with the core and the command line inside
```

`huella-ladrillo` takes Ladrillo from `../ladrillo` (an included build, which itself includes `../abanico`).

`site/` is vimagox.co/huella, published by CI from `main` with the favicon and logos from `brand/`.
