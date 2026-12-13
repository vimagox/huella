# Bridges, the bar and the robot

## A script in a test

Huella depends on no test library. A test loads a script, plays it in its window and checks the report:

```java
Script script = ScriptFormat.read(SaveTest.class, "save.huella");   // a resource beside the test
Player.play(script, stage).assertPassed();                           // AssertionError with the report as text
```

`assertPassed()` throws a plain `AssertionError`, which JUnit 4 and 5, TestNG and TestFX tests all report as a
failure. In a TestFX test the stage TestFX shows is the window to play in. `ScriptFormat.read(Path)` and
`write(Script, Path)` read and write files, as UTF-8.

## A script as test code

`JavaCode.junit4(script, "com.example", "SaveTest")` writes a JUnit 4 test class:

- `static Script script()` builds the same script with Huella's API, one `.step(...)` per step, with options as
  `.with(...)`;
- `start()` is left for the person to fill in: it shows the app and gives its window;
- a test plays `script()` in `start()`'s window and calls `assertPassed()`.

Strings are Java literals with anything outside printable ASCII escaped, so the file's encoding never matters. A test
compiles the exported class and checks that `script()` gives back the script it came from.

## The recording bar

`ui.RecordingBar` is a small window beside the app's window: Record and Stop, Play, Save…, Clear, "Hide typed text",
the steps as they grow, and a status line.

- **Off by default.** Nothing shows until the app calls `RecordingBar.show(window)` or installs a shortcut with
  `installShortcut(window, keys)`, say in a build for testers. The shortcut shows the bar, and closes it from either
  window.
- **Never itself a target.** Its root carries `Recorder.IGNORED`: a window marked that way is not followed by a
  recorder and not searched by a replay. An app can mark its own tool windows the same way.
- **Typed text is hidden by default**, as for a bug report. Save writes the script, and when texts were hidden, their
  values to a second file beside it: `bug.values.csv`, a table with one row. The person chooses whether to send it.
  Whoever gets both plays them with `Player.playEach(script, Table.csv(values), ...)`. Secrets are never saved.
- **Play** plays the steps so far in the app's window, with the hidden values, and the status line says how it went.

## Replay by robot

`Player.options().byRobot()` acts with the real pointer and keys, through `javafx.scene.robot.Robot` (JavaFX 11 and
later, found by reflection), for bugs in input handling that acting by meaning skips. A step's own option wins:
`press #save by robot` asks for one step, `set #notes to "..." by meaning` keeps one step out.

| Step | By robot |
|---|---|
| `press` | a click in the middle of the button |
| `toggle` | a click, when the state differs |
| `set` on a text | a click, the text selected (by the field, as a select-all key may also type a letter), each letter typed, Enter for `commit enter` |
| `key` | the modifiers held while the key is typed; Shortcut is the key JavaFX matches as Shortcut |
| any other | by meaning |

- The robot types letters, digits, space and `. , -`, which every keyboard has in one place. Another character fails a
  step that asked for `by robot`; with `byRobot()` for the whole script, that text is set by meaning instead.
- After a step by robot, the next one waits 60 ms, so the app takes the input first.
- On JavaFX 8 there is no robot: every step acts by meaning. `Player.robotAvailable()` says which.
- The headless platform the tests use (Monocle) does not carry Meta to the next key, so `Shortcut` by robot is not
  tested on macOS hosts; a test uses Ctrl and Shift.
