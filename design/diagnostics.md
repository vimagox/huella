# Diagnostics: what a step caused that a person does not see

Status: designed, spiked on Java 8, 17, 21 and 25. Not released, and not on the site or in the README until it is.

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
- **Leaks**: `released(window)` holds the window, its scene and its root by weak references only. Up to 10 times: wait
  for a pulse, `System.gc()`, 100 ms. Never a verdict: "window "Settings" is still reachable after 10 collections over
  1.5 s; a heap dump shows what holds it: jcmd PID GC.heap_dump settings.hprof", or "released after 6 collections".
  It says nothing about why without walking the heap, which it does not do.

## In a replay

- The core gets one generic hook, not diagnostics: `Player.Options.observer(Player.Observer)`, called on the UI thread
  before and after each step, which may attach notes to the step's result. `Report.Result.notes()`; the report's text
  shows them under the step, its JSON as `notes` per step. Without an observer nothing changes and nothing is paid.
- `expect window "Settings" is released` is a step: the format (core) knows the word, and an observer answers it.
  Without diagnostics the step fails with "is released needs huella-diagnostics".
- Diagnostics in a run: `Player.options().observer(Diagnostics.start().observer())`; `huella run --diagnostics`;
  MCP `run_script` with `diagnostics: true`; the agent's option `diagnostics`.
- A run's notes per step: the exceptions and stalls that happened while it ran, and the number of nodes in the app's
  windows after it (for a bug report: a step that adds thousands of nodes is a lead).

## Privacy

An exception's message and an app's frames can carry what a person typed. Frames (class, method, line) are kept: they
are code. Messages are hidden by default, as typed text is: `(message hidden)`, with the person choosing to show them
(`messages(true)`, `--diagnostics=messages`), and kept apart from the steps. The values of secret variables are
replaced by their names in anything diagnostics writes, always. A stack sample holds frames only, never values. Nothing
is sent anywhere; the findings stay in the report, which the app or the person keeps.

## JavaFX 8, 17, 21, 25

- The same on all: both handlers, the watchdog and its stack sample, weak references and collections.
- JavaFX 8 has no public list of windows: only windows given to `watch(window)`, and those a replay reaches, are
  followed; on 9 and later every window is.
- Tests: exceptions and stalls are tested everywhere. A released window is tested where the headless platform lets go
  of it (21, 25); on 8 and 17 the tests check a kept window's wording, and a released one is checked on a real platform.

## Not now

- A failed `Task` the app does not hand over, exceptions swallowed by executors or the app's own catch.
- Why something leaks (the heap's paths), CPU profiles, allocation: VisualVM and JFR.
- Integration in Abanico and Cimiento; the recording bar's bug report with findings.
