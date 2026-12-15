# Diagnostics: what a step caused that a person does not see

Status: built for 0.2.0, on Java 8, 17, 21 and 25: the module, the core's hook, the command line, MCP, the agent's
option and the bar's bug report. Not released, and not on the site or in the README until it is.

`huella-diagnostics` is an optional module. While a script plays, it notes what the app did that no one sees: an
exception that went nowhere, the UI thread blocked, a window still in memory after it closed. Each note is attached to
the step that caused it, in the report's text and JSON, through the command line and the MCP server. A recording then
doubles as a regression test for exceptions, stalls and leaks, in CI or for an agent with no screen.

It is not a profiler. It says what happened and at which step; why is for VisualVM and Java Flight Recorder, and the
notes say so ("take a JFR recording here", "a heap dump shows what holds it").

## What the spike proved

`huella-diagnostics/src/test/.../SpikeTest.java`, on Java 8 (JavaFX 8), 17 and 21 (OpenJFX 21) and 25 (OpenJFX 25),
headless, and the leak check also on macOS's own platform with Java 8 and 17:

| Failure | Seen? | How |
|---|---|---|
| An exception in an event handler | yes, every version | the UI thread's uncaught-exception handler |
| An exception in `Platform.runLater`, a property listener, an animation | yes, every version | the same handler |
| An exception that ends a background thread | yes, every version | the default uncaught-exception handler |
| A `Task` or `Service` that fails | no: it keeps its exception, nothing global reports it | only a task given to `watch(worker)` |
| An exception the app catches and logs, or one an `ExecutorService` keeps in its `Future` | no | (not visible without changing the app) |
| The UI thread blocked 800 ms in a handler | yes, every version | a watchdog thread; a stack sample of the UI thread shows the handler's method |
| A closed window, its scene, a closed dialog | collected: 1 try on 21 and 25; 5 to 6 tries on macOS with 8 and 17 | a weak reference, forced collections with a pulse between |
| A closed window the app still holds | not collected, every version | the same |
| A closed window that listens to an app-wide property through a weak listener | collected, as a plain window: 1 try on 21 and 25, 6 on macOS with 8 and 17 | the same |

Headless Monocle before 21 (the one CI uses with Java 8 and 17) keeps every closed window itself, so there a released
window cannot be told from a kept one. The platforms do not: macOS's released them with Java 8 and 17 alike.

## The API, usable without a recording

```java
Diagnostics d = Diagnostics.start();            // or start(Diagnostics.options().stallMillis(500))
d.watch(task);                                  // a Task or Service whose failure would go unseen
d.watch(window);                                // a window to follow; on 9+ every window is followed by itself
List<Finding> found = d.findings();             // exceptions and stalls so far, in order
Release r = d.released(window);                 // RELEASED after n collections, or STILL_REACHABLE
d.close();                                      // the handlers it replaced are put back, its thread ends
```

So later, without a recording: Abanico can check each variant for leaks, and an app (Cimiento's) can add findings to
its bug report. Neither is built now.

- **Exceptions** are seen by handlers set in front of the ones the app had: the UI thread's own handler and the
  default one. Each passes the exception on to the handler that was there (a thread with none passes it to its
  group, which prints it as before). `close()` puts the old ones back; one the app set later is left alone.
- **Stalls**: one daemon thread asks the UI thread for a beat (`runLater`) every 50 ms, never two at once. When a beat
  is more than the threshold late (500 ms by default), it samples the UI thread's stack once, then reports the stall's
  length when the beat comes. Its cost is one tiny `runLater` per 50 ms. The sample names the stall's owner: the
  deepest frame outside the JDK, JavaFX and Huella is the app's; a stack of only JavaFX is layout, CSS or rendering,
  reported as such; a stack whose deepest frames are Huella's own is the player's, and is not reported as the app's.
- **Leaks**: `released(title)` checks a closed window by its title, so nothing of the caller's holds it; diagnostics
  hold the window and its last scene by weak references only. 10 quick collections (a round trip to the UI thread,
  `System.gc()`, 100 ms); if it stays, more, 200 ms apart, until 5 s are up (`releaseMillis`): only what stays pays
  for the wait. Never a verdict: "window "Settings" was released after 6 collections", or "window "Preferences" is
  still reachable after 32 collections over 5.0 s. Something longer-lived points at it, most often a
  listener or a binding on an app-wide property, or a handler on another window: take them off when it closes. A heap
  dump shows what holds it: jcmd PID GC.heap_dump preferences.hprof". It cannot name the holder: listener lists are not
  public API, and it does not walk the heap.
- **Not checked**: when a window stays, diagnostics show and close an unseen window of their own (opacity 0, marked as
  Huella's) and check it the same way. If that one stays too, the platform keeps closed windows (headless Monocle
  before 21 does): the step is not checked, says why, and does not fail the run; the report counts it apart.
- `watch(thing, name)` follows anything else (a controller, a model) for `released(name)`.

## In a replay

- The core gets one generic hook, not diagnostics: `Player.Options.observer(Player.Observer)`, called on the UI thread
  before and after each step, which may attach notes to the step's result. `Report.Result.notes()`; the report's text
  shows them under the step, its JSON as `notes` per step. Without an observer nothing changes and nothing is paid.
- `expect window "Settings" is released` is a step: the format (core) knows the word, and an observer answers it:
  holds, fails, or not checked (`Report.Status.NOT_CHECKED`, counted apart, not a failure). The core names no class of
  diagnostics: it finds an `Observer` that answers the state with `ServiceLoader`, only for a script that needs one.
  With none, the step fails, saying huella-diagnostics provides it.
- An exception thrown by the app's own handler while the player acts by meaning fails the step, with or without
  diagnostics, as in 0.1.0; it now also goes to the UI thread's uncaught-exception handler, as a person's click would
  send it, so the app and diagnostics see it. The reason gives its class and the app's frame, the message hidden
  (before, the message was the reason, and may hold typed text).
- With diagnostics, an exception no one caught fails the step it happened in, wherever it came from (`runLater`, a
  listener, a thread, a watched task); `exceptionsFail(false)` makes findings notes only, for exploring. Stalls are
  notes unless `maxStallMillis` is given. Leaks fail only through `is released`. By robot follows the same rules.
- A step's outcome is written one turn of the UI thread after it ends, so what it posted with `runLater` has run and
  is its own.
- Observers attach `Note`s: a sentence for people, the same as fields for tools (`findings` per step in the JSON:
  `{"kind":"exception","where","class","frame"}`, `{"kind":"stall","millis","owner","frame"}`,
  `{"kind":"leak","window","status","collections","millis"}`), and a note may fail its step.
- The player holds the last window it acted in weakly, so it is not what keeps a closed window.
- Diagnostics in a run: `Player.options().observer(diagnostics.observer())`; `huella run --diagnostics[=messages]`
  (a run that passed shows its findings too); MCP `run_script` with `diagnostics` and `show_messages`; a control play
  request with `diagnostics: true | "messages"`. The control depends on huella-diagnostics, and the command line's
  all-in-one jar and the agent's jar carry it: unused, it costs nothing.
- The agent's `diagnostics[=messages]` keeps them on for the app's life: every run through its control has them, and
  the recording bar's bug report gets the findings.
- The bar's bug report: `RecordingBar.observe(observer)` lets an observer see recordings as it sees replays (`before`
  as each step is recorded, 0 and no step when recording starts; `after` when the next comes or recording stops). Its
  notes are saved beside the script as `NAME.findings.txt`, each under the step it followed; the person chooses
  whether to send it, as with the values file.
- A run's notes per step: the exceptions and stalls that happened while it ran (a stall still going on when the step
  ends is reported then), and a step that adds 1000 nodes or more to the open windows. An exception's frames: the top
  one and the app's, each run of the JDK's and JavaFX's folded into one line.

## Privacy

An exception's message and an app's frames can carry what a person typed. Frames (class, method, line) are kept: they
are code. Messages are hidden by default, as typed text is: `(message hidden)`, with the person choosing to show them
(`messages(true)`, `--diagnostics=messages`), and kept apart from the steps. The values of secret variables are
replaced by their names in anything diagnostics writes, always. A stack sample holds frames only, never values. Nothing
is sent anywhere; the findings stay in the report, which the app or the person keeps.

## JavaFX 8, 17, 21, 25

- The same on all: both handlers, the watchdog and its stack sample, weak references and collections.
- JavaFX 8 has no public list of windows: only the replay's window and those given to `watch(window)` are followed,
  and the player does not see a window the app opens either; on 9 and later every window is.
- Frames are written as Java 8 writes them on every version (9 and later put a class loader before the class).
- Tests: exceptions and stalls are tested everywhere. A released window is tested where the headless platform lets go
  of it (21, 25); on 17 the tests see "not checked"; on 8 the window tests are skipped (no list of windows). Released
  and kept windows were checked by hand on macOS with 8 and 17.

## Start-up

Fresh launches of the demo on macOS's own platform, a script acting from the first window (three on Java 21, two on 8):
no stall at 500 ms in the first steps. The default stays 500 ms.

## When a window is still reachable (for the docs, at release)

The usual holders: a listener or binding on a longer-lived observable, a handler on an owner window or scene, a
running animation or timer, a thread or executor, a static collection. Take listeners off when the window closes.
A window that listens through a weak listener (`WeakChangeListener`) was released as a plain one on every version
tried; the javadoc does not say when a collected weak listener's wrapper leaves the observable's list. Newer JavaFX
has explicit ways, confirmed in the javadoc: `ObservableValue.map`, `flatMap`, `orElse` (19), `when(condition)` (20:
observe only while, say, the window shows), `javafx.util.Subscription` with `subscribe` (21: an object that takes the
listener off, combinable with `and` and `combine`). On 8 and 17, an app keeps its own list and removes it on close.

## Not now

- A failed `Task` the app does not hand over, exceptions swallowed by executors or the app's own catch.
- Why something leaks (the heap's paths), CPU profiles, allocation: VisualVM and JFR.
- Integration in Abanico and Cimiento.
