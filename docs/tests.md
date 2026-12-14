# Scripts in tests

A recording with an `expect` step is a regression test. This page plays scripts in JUnit or TestFX tests, reads their
reports, exports a script as test code, and plays steps with the real pointer and keys.

## Play a script

```java
Report report = Player.play(script, stage);                       // waits for the replay
Report report = Player.play(script, stage, Player.options().timeout(2000));
```

`Player.play` waits until the replay ends, so it runs on the test's thread, never on the UI thread. On the UI thread,
`Player.start(script, window, options)` returns a `CompletableFuture<Report>` instead.

A script comes from text, a file, or a resource beside the test class:

```java
Script a = ScriptFormat.read("press button \"Save\"\nexpect #status shows \"Saved\"\n");
Script b = ScriptFormat.read(Paths.get("scripts/save.huella"));
Script c = ScriptFormat.read(SaveTest.class, "save.huella");    // src/test/resources/<package>/save.huella
```

A script with an error does not load: the exception names the line and column and what was expected there.

## How a step plays

Each step runs on the UI thread:

1. **Find** its target in the main window, then in the app's other windows.
2. **Wait** until it is visible, enabled and not busy, up to the timeout (5 s by default, `Options.timeout`, or the
   step's own `within 2s`). Busy is a `:pending` pseudo-class on it or a parent (`Player.PENDING`), or a wait cursor.
   The app keeps running while a step waits; nothing sleeps.
3. **Act** as the control itself would, after giving it the focus: a button fires, a text is set (and its action runs
   with `commit enter`), an item is selected.
4. **Check**, for `expect`: what the target shows, up to the timeout.

The first step that fails stops the replay; the rest are not run.

## Reports

```java
report.passed();        // every step passed
report.failure();       // the step that failed: its index, step and time
report.reason();        // why, in words
report.toString();      // one line per step, then why it stopped
report.toJson();        // the same for tools
report.writePicture(Paths.get("build/failure.png"));    // the window when the step failed
report.assertPassed();  // this report, or an AssertionError with it as text
```

`assertPassed()` throws a plain `AssertionError`, so JUnit 4, JUnit 5 and TestNG all show the report as the failure.
The reasons say what was meant and what is there:

```
nothing is named button "Sve"; close: button "Save", ...
#delete is not enabled
expected #status to show "Saved", it shows "Ready"
no item "Kiwis" in #food; items: [Apples, Pears]
```

## Starting the app in a test

Huella plays in a window the test shows; how JavaFX starts is the test's choice. With TestFX:

```java
public class SaveTest extends ApplicationTest {
    private Stage stage;

    @Override
    public void start(Stage stage) {
        new OrdersApp().start(stage);
        this.stage = stage;
    }

    @Test
    public void saves() throws Exception {
        Player.play(ScriptFormat.read(SaveTest.class, "save.huella"), stage).assertPassed();
    }
}
```

On JavaFX 9 and later, Huella finds the windows the app opens by itself. JavaFX 8 has no list of windows, so a dialog
the script acts in is given with `Player.options().window(dialog)`.

For CI without a screen, TestFX's headless mode (Monocle) works with Huella as it is.

## Export as test code

A script can become a JUnit 4 test class that builds the same steps in Java:

```java
String code = JavaCode.junit4(script, "com.example.orders", "SaveTest");
```

```java
public class SaveTest {

    /** Shows the app and gives its window. Not on the UI thread. */
    private Window start() throws Exception {
        throw new UnsupportedOperationException("show the app and give its window");
    }

    @Test
    public void playsBack() throws Exception {
        Player.play(script(), start(), Player.options()).assertPassed();
    }

    static Script script() {
        return Script.builder()
                .step(Step.set(Target.id("name"), "Ana"))
                .step(Step.press(Target.role("button", "Save")))
                .build();
    }
}
```

Fill in `start()`. Keeping the `.huella` file and loading it is usually simpler; the export is for teams that want
tests in code only.

## By robot

By default a step acts on the control directly. That is fast and steady, and skips the app's own key and mouse
handling. To test that too, play with the system's robot, which moves the real pointer and types real keys (JavaFX
11 and later):

```java
Player.play(script, stage, Player.options().byRobot());
```

Or for one step: `press button "Save" by robot`. `by meaning` on a step keeps it direct in a run by robot.

The robot clicks for `press` and `toggle`, types for `set` on a text, and holds the modifiers for `key`. It types
letters, digits, space and `. , -`. A step marked `by robot` with other characters fails and says so. In a run by
robot, such a text is set directly instead. `Player.robotAvailable()` says whether the robot is there; on JavaFX 8,
every step acts directly.

## Paced, for people

`Player.options().paced(800)` shows each target with a frame for that long before acting on it: for a demo, or to
watch a bug report replay.
