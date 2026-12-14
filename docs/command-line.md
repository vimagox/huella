# The command line

`huella` runs scripts against a JavaFX app from outside: in CI, by whoever got a bug report, or by an agent. It starts
the app in a JVM of its own, plays each script in it, and says what passed as text or JSON.

## Get it

One jar with Huella inside, from Maven Central:

```sh
curl -LO https://repo1.maven.org/maven2/co/vimagox/huella-cli/0.1.0/huella-cli-0.1.0-all.jar
alias huella='java -jar huella-cli-0.1.0-all.jar'
huella help
```

It runs on Java 8 and later. The examples below use the alias.

## Tell it how to start the app

Every command that needs the app takes these:

| Option | Means |
|---|---|
| `--app CLASS` | the app's main class: a `javafx.application.Application`, or on JavaFX 9 and later any class with `main` |
| `--classpath PATH` | the app's classes and libraries, JavaFX included on 11 and later (`-cp` for short) |
| `--jvm-arg ARG` | an argument for the app's JVM, as many as needed |
| `--java PATH` | the `java` to run the app with; the one running `huella` by default |
| `--headless` | no window on the screen, with Monocle, which must be on the app's classpath |
| `--start-timeout 30s` | how long to wait for the app's first window |
| `-- ARGS...` | the app's own arguments |

The app needs nothing of Huella's: `huella` adds itself to the app's JVM. To get a Gradle app's classpath, a small task
prints it:

```kotlin
tasks.register("printClasspath") {
    doLast { println(sourceSets["main"].runtimeClasspath.asPath) }
}
```

```sh
huella run scripts/ --classpath "$(./gradlew -q printClasspath)" --app com.example.orders.OrdersApp
```

## Run scripts

```sh
huella run save.huella --app com.example.orders.OrdersApp --classpath "$CP"
huella run scripts/ --table cases.csv --app com.example.orders.OrdersApp --classpath "$CP"
```

Each script, and each row of `--table`, runs in a fresh app, so no run begins where another ended. A folder means every
`.huella` file in it and below, in order. The output says which passed, and why each failure failed:

```
PASS  scripts/login.huella
FAIL  scripts/save.huella row 2 {name=Bea}
      ok     1  set     #name               to "Bea"
      FAIL   2  press   button "Sve"
      failed at step 2: nothing is named button "Sve"; close: button "Save", ...
      picture: build/huella/save-2.png
1 of 2 runs passed
```

| Option | Means |
|---|---|
| `--table CSV` | run once per row, the row's values as variables |
| `--var NAME=VALUE` | a value for every run (it shows in the process list; a table column does not) |
| `--timeout 5s` | how long each step waits for its target |
| `--robot` | play with the real pointer and keys (JavaFX 11 and later) |
| `--pictures FOLDER` | write the window at each failure as a PNG |
| `--json` | one JSON object instead of text: `passed`, and `runs` with each run's script, row, values and report |

The exit code is 0 when every run passed, 1 when one failed or the app did not start, and 2 when the command or a
script was wrong. That is what CI needs:

```yaml
- run: java -jar huella-cli-0.1.0-all.jar run src/test/huella --headless --app com.example.orders.OrdersApp
       --classpath "$(./gradlew -q printClasspath)" --pictures build/huella
```

## List the targets

```sh
huella targets --app com.example.orders.OrdersApp --classpath "$CP"
huella targets --after login.huella --app com.example.orders.OrdersApp --classpath "$CP" --json
```

Every target of the app's windows: the name a step uses, its role, how stable the name is, and what it shows.
`--after` plays a script first, to reach a later screen. [Targets](targets.md) shows the output.

## Without the app

```sh
huella check scripts/                                   # reads every script; an error names its line
huella expand weigh.huella --table cases.csv --out cases/  # one script per row
huella guide                                            # the format, as on this site
```

## An app that is already running

An app with Huella's control open is reached with `--attach` in place of `--app`: one that includes Huella and calls
`Control.start`, or one started with the [Java agent](java-agent.md) and its `control` option. [Included or
attached](included-or-attached.md) shows both.

```sh
huella attached                       # the apps --attach can reach: process id and main class
huella targets --attach
huella run save.huella --attach 4821
```

Without a process id, `--attach` takes the only app running. An attached app is not started fresh: each script plays in
it as the last one left it.

## For agents

`huella mcp` serves the same over the Model Context Protocol. [Agents](agents.md) explains it.
