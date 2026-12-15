# Plan

Read `design/direction.md` first. Each phase ends with its tests passing on JavaFX 8 and OpenJFX 17, 21 and 25, and its
design note in `design/`.

## 0. Set up

- Gradle build as Ladrillo's: Java 8 by default, `-Phuella.java=17|21|25` with OpenJFX, the same CI matrix.
- Modules `huella` and `huella-ladrillo` (the second depends on Ladrillo as an included build from `../ladrillo`).
- A tiny demo app in tests: a form with a text field, a check box, a combo box, a slider, a list, a table, a tree, a
  menu, a dialog and a password field; ids on some targets, none on others.
- Before writing code: read the public docs (not the sources) of TestFX, Marathon and QF-Test, to state the difference
  in the README honestly.

## 1. Steps and the format

- `Step` (kind, target, value, options) and `Script` (steps, variables, the app's language, Huella's format version).
- The text format: write and read without loss; quoting; comments; `${name}` variables; a parse error names its line.
- Tests: every step kind written and read back.

## 2. Naming targets

- `Targets.name(node)`: id, label, accessible text, role and text, window or tab title, index; each name marked stable or
  fragile. `Targets.find(scene, name)`: back from a name to the node, and why it was not found.
- Tests on the demo app: each control named and found; two "Save" buttons told apart; a name surviving a resize and a
  change of theme; an id surviving a change of language.

## 3. Capture

- `Recorder.attach(window)` / `detach`: steps for the standard controls (the table in the direction), windows and
  dialogs opening and closing, shortcuts.
- Rules: a text step on commit, not per key; a slider on release; a selection once, not per row on the way.
- Privacy: password fields, `PASSWORD_FIELD`, `huella.sensitive` never recorded; hidden values for a bug report.
- Tests: a session on the demo app records exactly the expected script.

## 4. Replay

- `Player.play(script, window, options)`: find, wait (visible, enabled, not pending), act by meaning, check
  expectations; a report of the first failure with a picture of the window.
- Paced mode with the target highlighted.
- Tests: every script from phase 3 replays to the same state; a broken step fails with a clear reason.

## 5. Variables and many runs

- Variables from a map, a CSV or a table; a script run once per row; a report per row.

## 6. The Ladrillo adapter

- `huella-ladrillo`: steps for `LadTreePicker`, `LadColumnBrowser` (paths), `LadSegmentedControl` (its menu segment),
  `LadBreadcrumb`, `LadSidebar`, `LadViewStack`; any `LadField` set and committed through its own commit; waits on
  `:pending`; `ladrillo.sensitive` honoured.
- Tests on Ladrillo's components.

## 7. Bridges and the bar

- Run a script in a JUnit test (and in a TestFX test where one is used); export a script as test code.
- The recording bar (record, stop, play, save; the steps as they grow) and a shortcut, off by default.
- Replay by robot on JavaFX 11+ (found by reflection).

## 8. The command line and the MCP server

- `huella-cli`: run a script or a folder against an app started in a JVM of its own, once per row of a table; list a
  window's targets with their roles and values; expand a script over a table; check scripts; results as text or JSON.
- An MCP server over it on standard input and output, so agents read the guide, list targets, run and record scripts.
- The guide to the format as a resource in the core, the same for people and agents (`huella guide`).
- Tests: each command and each tool against a small app, headless, in a JVM of its own.

## 9. The agent

- `huella-attach`, a `-javaagent` with Huella inside: the recording bar's shortcut on each of an app's windows, with
  no change to its code. JavaFX 9 and later.
- With `control`, a connection on this machine only, found through a file for the user alone, so `huella run`,
  `targets` and `mcp` reach the running app with `--attach`.
- Tests: the agent in a test's JVM, and the jar in an app's JVM of its own.
- The control in a module of its own, `huella-control` (`Control.start`), for an app that includes Huella; no module
  but `java.base` for it, so an installed app's trimmed runtime needs only `java.instrument`, and only for the agent.

## 10. Diagnostics (0.2.0)

- `huella-diagnostics`, optional and off by default: exceptions no one sees, stalls of the UI thread, windows still in
  memory after they close, attached to the step that caused them (`design/diagnostics.md`).
- A spike first, on Java 8, 17, 21 and 25: what the public API catches and what it cannot. Done.
- The core's one hook (`Player.Observer`, notes on a step's result) and the step `expect window "X" is released`.
- An API that works without a recording (`Diagnostics.start`, `watch`, `findings`, `released`), for Abanico and apps.
- In reports' text and JSON, `huella run --diagnostics`, the MCP server and the agent's `diagnostics` option.
- The recording bar's bug report with what was found while recording.
- Not on the site or in the README until it is released.

## Later, maybe

- Steps for drag and drop, for a canvas, for custom controls through the SPI only.
- Assertions on a table's rows or a chart's data.
- A recording attached to an app's own bug report, with what the person chooses to share.
- Loading the agent into an app already running without it, by its process id.
- A window to keep, compare and run many scripts and their reports: in Huella's own tools, or as a panel in Abanico.

## Open

- Where a runner with a window lives: Huella's own small app, or a panel in Abanico.
- How a variation is written: only variables and rows (now a `Table` beside the script), or also a table inside the
  script, one script that includes another (`run "login"`), and steps overridden by name?
- A bug report as one file: the steps and a header in the text format, with the hidden values in a second section
  or a second file? (The bar writes two for now: `bug.huella` and `bug.values.csv`.)

- Should `expect` steps be added while recording (a menu on a target), or only by hand?
- Should a recording keep timing (for paced replay that feels real), or only order?
