# What Huella is

## The aim

A person uses an app; Huella writes down what they meant, step by step, in words; later the steps are played back,
edited, given variables, and turned into tests. Three uses, one format:

1. **A bug report that replays.** A person (a tester, a user, a developer) records, hits the bug, saves; whoever fixes it
   plays the steps and sees the same thing.
2. **A test from a session.** The steps become a test, with expectations added, run in CI.
3. **A scenario over many cases.** The same steps with variables (`${weight}`), run once per row of a table.

## What Huella is not

- **Not a robot test framework.** TestFX drives an app from test code with a robot and matchers; Huella records real use
  inside the running app and replays steps. The two meet in tests: a Huella script runs inside a TestFX (or plain JUnit)
  test, and a script can be exported as test code. Huella does not compete with TestFX and does not wrap it in the core.
- **Not an external tool.** QF-Test (commercial) and Marathon (open source) record and replay Java UIs from outside the
  app, as testing tools. Huella is a library inside the app, so a person can record a bug where it happens, and the
  steps are text a person reads and edits. (What they do today, from their public docs, is in the
  README.)
- **Not a screen recorder or a logger of pixels.** No coordinates, no screenshots in the steps (a failure report may
  carry one).
- **Not analytics.** Nothing is sent anywhere; the app decides where a recording goes.

## Record meaning, not input

Raw input (a press at x, y; key codes) breaks with a new layout, font, theme, window size or language, and nobody can
read it. Huella records actions on named targets:

| Step | Recorded when |
|---|---|
| `press T` | a button, a menu item, a hyperlink fires |
| `set T to "v"` | a text field's edit is committed (Enter, leaving it); a spinner's value |
| `toggle T on/off` | a check box, a toggle button |
| `choose T "item"` / `path "a › b"` | a combo box, a list, a choice box, a tab, a radio group; a tree's item |
| `slide T to v` | a slider, when released (not every value on the way) |
| `select T rows ...` | a table's selection |
| `open T` / `close T` | a window, a dialog, a menu |
| `key "Ctrl+S" on T` | a shortcut no control turned into an action |
| `wait T enabled/visible/...` | written by hand, or added on replay where a step had to wait |
| `expect T shows/is ...` | written by hand, or added from a menu while recording |

Words in the steps are English keywords; values are quoted text, so a script reads the same everywhere.

## Naming a target

The hard part. A target is named by what is most stable, in order:

1. the node's **id** (`#weight`), with the ids of its parents when one id is used twice;
2. its **field label** (a `Label` whose `labelFor` is the node), its accessible text, or its prompt text;
3. its **role and text** (`button "Save"`), with the title of its window or tab when the same text is used twice;
4. an **index** among its kind, last, and marked as fragile.

The recorder warns about names that are not stable (an index; a text that is translated), so an app knows where to add
ids. Ids beat visible words: a script recorded in English replays in Spanish when the targets have ids. A recording
notes the app's language.

The accessibility API (`Node.queryAccessibleAttribute`: role, text, value) is public from JavaFX 8u40 and is what screen
readers use; Huella reads it to name targets and to describe values, so a control a screen reader understands is mostly
understood by Huella too.

## Replay

- **On the UI thread, step by step.** Each step finds its target and waits until it is visible, enabled and not busy (a
  `:pending` pseudo-class, a busy cursor), within a timeout, instead of sleeping.
- **By meaning** (the default): a step acts as the control would (fire, set the text and commit, select). Fast, and
  steady in tests.
- **By robot** (optional, JavaFX 11+): a step moves the real pointer and types real keys, for bugs in key and mouse
  handling that acting by meaning would skip.
- **Paced**, for a demo or a bug report: the target is highlighted before each step.
- On the first step that fails: which step, why (not found, never enabled, an expectation not met), and a picture of the
  window; the rest is not run.

## Privacy

- A `PasswordField`, a node with the accessible role `PASSWORD_FIELD`, and any node (or its parents) with the node
  property `huella.sensitive` set to `true` are never recorded: the step is written with a placeholder (`${secret}`).
- Free text can be hidden by default in a bug report (`set "Notes" to ${text1}`), with the values kept apart, so a
  person chooses what to share.
- Recording is off until the app turns it on; the app chooses where recordings go.

## Who uses it

Three needs shape everything beyond the core:

1. **Many scripts from one, with small differences**, for real work or for tests. Variables and a table of rows cover
   most of it (one script, one run per row). Copying a script with a few steps changed must also be easy: the format
   is plain text, so a copy is a file, and a variation is a diff a person can read.
2. **A bug report anyone can pass on.** One self-contained file: the steps, the app's name, version and language, the
   format version, and the hidden values kept apart so the reporter chooses what to share. Whoever gets it opens it
   in the app (the bar) or runs it from the command line, and sees the bug.
3. **Agents as first-class users.** An AI agent building a regression test or fixing a bug needs what a person needs,
   in a form it can read without a screen:
   - the format, described in one guide that ships with Huella, so an agent writes scripts by hand;
   - the targets of a window as text (each name, its role, its value, stable or fragile), so an agent can write a
     step without recording one;
   - results as text and as JSON: which step failed, why, the names that came close;
   - a command line, and an MCP server over it, to run a script against an app, list targets and record, off by
     default and only on the local machine.

Huella's own tools serve these, not Abanico's workbench: Abanico is about a component's variants, Huella about a
session in a whole app. (Where a runner's window lives in the end is still open; see `PLAN.md`.)

## Layers

1. **Capture**: event filters and listeners on a window's scene: actions, commits, selection, windows opening and
   closing. No change to the app's nodes.
2. **Steps**: the model: a step kind, a target name, a value, a time; a script is a list of steps with variables.
3. **Format**: plain text, one step per line, as above; read and written without loss. (JSON only if a need shows.)
4. **Adapters**: for each kind of control, how to read an action and how to replay it. Built in for every standard
   JavaFX control; a public SPI (`ServiceLoader`) for libraries; `huella-ladrillo` for Ladrillo's composite components
   (a tree picker's path, a column browser's path, a segmented control's menu, a submission's pending state, the
   property `ladrillo.sensitive`).
5. **Player**: finds, waits, acts, checks; by meaning or by robot.
6. **A small bar** (optional): record, stop, play, save, with the step list as it grows; and a keyboard shortcut.
7. **Bridges**: run a script in a JUnit or TestFX test; export a script as test code; a table of variables for many runs.

## Names

- Packages `co.vimagox.huella` (the API: `Huella`, `Recorder`, `Player`, `Script`, `Step`), `.capture`, `.adapter`,
  `.format`, `.ui`; the Ladrillo adapter in `co.vimagox.huella.ladrillo`.
- Modules: `huella` (core), `huella-ladrillo`, later `huella-junit` if the bridge needs its own dependency.
