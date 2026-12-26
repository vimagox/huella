# Getting started

Huella records what a person does in a JavaFX app as steps anyone can read, and plays them back. This page adds it to
an app, records a session with the recording bar, and plays the session back in a test.

## Add Huella

Huella is one jar with no dependency but JavaFX, which your app already brings. It runs on Java 8 with JavaFX, and on
OpenJFX 17, 21 and 25.

Gradle:

```kotlin
dependencies {
    implementation("co.vimagox.huella:huella:0.1.0")
}
```

Maven:

```xml
<dependency>
    <groupId>co.vimagox.huella</groupId>
    <artifactId>huella</artifactId>
    <version>0.1.0</version>
</dependency>
```

An app you cannot change can get Huella from [the Java agent](java-agent.md) instead. [Included or
attached](included-or-attached.md) compares the two, for an installed app too.

## Put the recording bar behind a shortcut

The recording bar is a small window beside the app: Record, Play, Save, and the steps as they are recorded. It is off
until the app turns it on. One line, where the app shows its main window:

```java
import co.vimagox.huella.ui.RecordingBar;
import javafx.scene.input.KeyCombination;

stage.show();
RecordingBar.installShortcut(stage, KeyCombination.keyCombination("Shortcut+Shift+R"));
```

`Shortcut` is Command on macOS and Ctrl elsewhere. The same keys close the bar again. `installShortcut` returns a
`Runnable` that takes the shortcut away; `RecordingBar.show(stage)` opens the bar without one.

Huella never records the bar itself, and a replay never acts on it.

## Record a session

Start the app, press the shortcut, and press **Record**. Then use the app as a person would. Each action shows in the
bar as a step:

```
set     #name               to "Ana"
toggle  checkbox "Fresh"    on
press   button "Save"
```

Press **Stop**, then **Play**: Huella plays the steps back in the same window, and the bar says whether every step
passed or which one failed and why. Save the script with **Save…**: a `.huella` file, plain text, that you can read
and edit.

**Hide typed text** is on by default: text the person typed is written as a variable (`${text1}`) and saved apart in a
second file, so a recording can be shared without it. [Bug reports](bug-reports.md) explains the two files.

## Read what was recorded

Each line is a step: a keyword, a target, and a value. A target is named by what is most stable in the app:

- `#name`: the node's id. It survives a new layout, a new theme and another language.
- `"Weight"`: the text of the label that names a field.
- `button "Save"`: its role and its text.

A name without an id is weaker: it breaks when the words change. [Targets](targets.md) explains how names are chosen
and how to find where an id is worth adding, and [Writing scripts](scripts.md) is the whole format.

## Add a check

A recording says what the person did; a test also says what should come of it. Add an `expect` step at the end:

```
set     #name               to "Ana"
toggle  checkbox "Fresh"    on
press   button "Save"
expect  #status             shows "Saved Ana"
```

## Play it in a test

Put the script beside the test as a resource (`src/test/resources/com/example/save.huella`) and play it in the window
the test shows. This one uses TestFX's `ApplicationTest` to start JavaFX; any way of starting it works. For this one, add:

```kotlin
testImplementation("junit:junit:4.13.2")
testImplementation("org.testfx:testfx-core:4.0.18")
testImplementation("org.testfx:testfx-junit:4.0.18")
```

```java
import co.vimagox.huella.Player;
import co.vimagox.huella.format.ScriptFormat;
import javafx.stage.Stage;
import org.junit.Test;
import org.testfx.framework.junit.ApplicationTest;

public class SaveTest extends ApplicationTest {

    private Stage stage;

    @Override
    public void start(Stage stage) {
        new OrdersApp().start(stage);
        this.stage = stage;
    }

    @Test
    public void savesAName() throws Exception {
        Player.play(ScriptFormat.read(SaveTest.class, "save.huella"), stage).assertPassed();
    }
}
```

`Player.play` waits for the replay, so it runs on the test's thread, not the UI thread. When a step fails,
`assertPassed()` throws an `AssertionError` that says which step and why:

```
ok     1  set #name to "Ana"
ok     2  toggle checkbox "Fresh" on
FAIL   3  press button "Sve"
--     4  expect #status shows "Saved Ana"
failed at step 3: nothing is named button "Sve"; close: button "Save"
```

## Next

- [Included or attached](included-or-attached.md): Huella in your app, in an installed app, in someone else's.
- [Bug reports](bug-reports.md): record a bug, send it, replay it.
- [Scripts in tests](tests.md): reports, tables, test code, replay by robot.
- [The command line](command-line.md): run scripts against an app from outside, in CI or by hand.
- [Agents](agents.md): let an AI agent list targets, run steps and write regression tests.
