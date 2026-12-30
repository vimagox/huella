<picture>
  <source media="(prefers-color-scheme: dark)" srcset="brand/huella-logo-reversed.svg">
  <img src="brand/huella-logo.svg" alt="Huella" width="280">
</picture>

**The replay button for your JavaFX app.**<br>
**Every interaction, step by step.**

Huella records what a person does in a JavaFX app as steps anyone can read, and plays them back: to reproduce a bug from
a report, to turn a session into a test, and to run one scenario over many cases with variables.

```
set     "Weight"            to "12.5"
choose  "Food"              path "Fruit › Pears"
press   "Save"
wait    "Save"              enabled
expect  "Total"             shows "12 kg"
```

It lives inside the app: a few lines turn it on, and an app that never turns it on pays nothing. It records the
meaning of each action, not the pixels: steps survive a new layout, a new theme, another window size or another
language. A password is never recorded, and Huella sends nothing anywhere: the app decides where a recording goes.

*Huella* is Spanish for "footprint": a recording is the trail a person left, followed back step by step.

## Quick start

Add it to your app, from Maven Central, with one line where the app shows its main window. There is nothing to clone or build:

```kotlin
// build.gradle.kts
implementation("co.vimagox.huella:huella:0.1.0")
```

```java
import co.vimagox.huella.ui.RecordingBar;
import javafx.scene.input.KeyCombination;

RecordingBar.installShortcut(stage, KeyCombination.keyCombination("Shortcut+Shift+R"));
```

Start the app, press Command+Shift+R (Ctrl+Shift+R elsewhere), then **Record**. Use the app, press **Stop**, then **Play**: the steps
run again, and the bar says whether every step passed. [Getting started](docs/getting-started.md) goes on to a test.

An app you cannot change gets the same bar from Huella's Java agent (JavaFX 9 and later):

```sh
curl -LO https://repo1.maven.org/maven2/co/vimagox/huella/huella-attach/0.1.0/huella-attach-0.1.0.jar
java -javaagent:huella-attach-0.1.0.jar -jar your-app.jar
```

With an agent, in your app's folder:

```text
Add Huella to this app, following https://vimagox.dev/huella/docs/getting-started.html: the dependency, the recording bar behind
Shortcut+Shift+R, and a test that plays a script, save.huella, in the main window: it fills in a form, saves it, and expects what the
app shows then. https://vimagox.dev/huella/docs/scripts.html has the format. Run the test, and tell me which steps passed and which
controls need an id.
```

Starting an app? [Cimiento](https://vimagox.dev/cimiento/) makes one with Huella already in it. No app at hand? Try the demo.

## Try the demo

You need git, curl and a JDK 17 or later; nothing else, no build. The commands are for a Mac with Apple silicon:
elsewhere, change `mac-aarch64` to `mac` (Intel), `linux`, `linux-aarch64` or `win` (in Git Bash).

```sh
git clone https://github.com/vimagox/huella.git && cd huella
curl -LO https://repo1.maven.org/maven2/co/vimagox/huella/huella-attach/0.1.0/huella-attach-0.1.0.jar
for m in base graphics controls; do curl -L --create-dirs -o fx/$m.jar https://repo1.maven.org/maven2/org/openjfx/javafx-$m/21.0.13/javafx-$m-21.0.13-mac-aarch64.jar; done
javac -p fx --add-modules javafx.controls -d demo huella/src/test/java/co/vimagox/huella/demo/DemoApp.java
java -p fx --add-modules javafx.controls -cp demo -javaagent:huella-attach-0.1.0.jar=control co.vimagox.huella.demo.DemoApp
```

The demo app the tests drive opens, with Huella put in by its Java agent, and the terminal names the keys that show the
recording bar. In the window, press Command+Shift+R (Ctrl+Shift+R elsewhere), then **Record**. Type a name, tick
**Fresh** and press **Save**. Press **Stop**, empty the name, then **Play**: the steps run again, and the bar says
whether every step passed.

To play a script from the command line, in a second terminal in the same folder:

```sh
curl -LO https://repo1.maven.org/maven2/co/vimagox/huella/huella-cli/0.1.0/huella-cli-0.1.0-all.jar
printf 'set #name to "Ana"\npress button "Save" in "Form"\nexpect #status shows "Saved Ana"\n' > try.huella
java -jar huella-cli-0.1.0-all.jar run try.huella --attach
```

With an agent:

```
Huella's demo app is running from this folder, with its Java agent's control on. Following docs/agents.md and
docs/command-line.md, get the command line, read `huella guide`, list the demo's targets with `--attach`, and write a
short script, form.huella, that fills in the demo's form, presses its Save and expects the status line to show what
was saved. Play it in the running app with `huella run form.huella --attach` and tell me which steps passed.
```

From the clone, `./gradlew :huella:demo -Phuella.java=21` builds Huella from its sources and opens the same demo with
the recording bar on the same keys, as an app that includes Huella puts it.

## Beside other tools

As their public documentation reads in December 2026:

- **TestFX** drives a JavaFX app from test code, with a robot and node queries. It does not record. Huella records,
  and its scripts run inside a TestFX or JUnit test; the two work together.
- **Marathon** recorded Swing and JavaFX apps from outside, as JRuby scripts with CSV data, and has seen little work
  since about 2021. Huella is a library inside the app, and its steps are plain text, not code.
- **QF-Test** is a mature commercial tool that does much of what Huella aims at: recording, robust recognition of
  components, data drivers, and since 2026 an MCP server for agents. It runs as a tool of its own that starts the app.
  Huella is free, a small dependency inside the app with nothing else to install, so an end user can record a bug
  where it happens; and a password is left out of a recording by default, not encrypted by hand. Huella does not try
  to match QF-Test feature for feature.

## Using it

Huella is a library, `co.vimagox.huella:huella:0.1.0` on Maven Central, for Java 8 and later, on JavaFX 8 and OpenJFX
17, 21 and 25. Its only dependency is JavaFX.
The other modules are on Maven Central too, in the same group: `huella-ladrillo` teaches Huella the components of
Ladrillo, `huella-control` lets tools in to an app that includes Huella, `huella-cli` is the command line and MCP
server, and `huella-attach` is the Java agent.

A recording bar, off until the app turns it on; a person records, plays back and saves a script, and the text they
typed goes to a file of its own:

```java
RecordingBar.installShortcut(stage, KeyCombination.keyCombination("Shortcut+Shift+R"));
```

Or record from code:

```java
Recorder recorder = Recorder.create().attach(stage);
// ... the person works ...
recorder.stop();
ScriptFormat.write(recorder.script(), Paths.get("save.huella"));
```

Play a script back in a test, from any thread but the UI thread; a failure says which step and why:

```java
Player.play(ScriptFormat.read(SaveTest.class, "save.huella"), stage).assertPassed();
```

Run it once per row of a table, with each row's values in the script's `${variables}`:

```java
Player.playEach(script, Table.csv(reader), () -> freshStage(), Player.options());
```

From outside, `huella-cli` starts the app in a JVM of its own and runs scripts in it, lists the targets a step can
name, and serves the same to agents over MCP:

```sh
java -jar huella-cli-0.1.0-all.jar run scripts/ --table cases.csv --classpath app.jar --app com.example.App
java -jar huella-cli-0.1.0-all.jar targets --classpath app.jar --app com.example.App
java -jar huella-cli-0.1.0-all.jar mcp --classpath app.jar --app com.example.App
```

An app that does not include Huella gets it from the agent, with no change to its code:
`java -javaagent:huella-attach-0.1.0.jar=control -jar app.jar` puts the recording bar's shortcut on its windows, and
`huella run --attach` runs scripts in it as it runs (JavaFX 9 and later). An app that includes Huella lets the same
tools in with `huella-control`'s `Control.start`, behind a setting of its own. Both jars are on Maven Central under
`co.vimagox.huella`; [docs/command-line.md](docs/command-line.md) and [docs/java-agent.md](docs/java-agent.md) say where
to download them.

Steps act on what a control means by default; `Player.options().byRobot()`, or `by robot` on a step, clicks and
types with the system's robot instead (JavaFX 11 and later). `JavaCode.junit4(script, "com.example", "SaveTest")`
writes a script as a JUnit 4 test, and `huella-ladrillo` teaches Huella the components of
[Ladrillo](https://github.com/vimagox/ladrillo); other libraries can do the same through the `Adapter` interface.

The docs are in [docs/](docs), and on [the site](https://vimagox.dev/huella/docs/getting-started.html); the guide to
writing scripts is [`docs/scripts.md`](docs/scripts.md) (also `huella guide`). [`PLAN.md`](PLAN.md) says what came
when and what may come later; [`design/direction.md`](design/direction.md) says what Huella is and is not.

Huella is the sibling of [Ladrillo](https://github.com/vimagox/ladrillo), a library of JavaFX components, and of
[Abanico](https://github.com/vimagox/abanico), the workbench that shows and checks them, and of
[Cimiento](https://vimagox.dev/cimiento/), the starting point for JavaFX apps; the apps it makes include Huella. Huella
works with any JavaFX app, Ladrillo or not.

MIT licensed.
