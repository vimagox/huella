# The command line and the MCP server

`huella-cli` runs scripts against an app from outside a test: for whoever gets a bug report, for CI, and for agents.
It has no dependency but Huella's core and the JavaFX the app brings.

```sh
java -jar huella-cli-all.jar run bug.huella --table bug.values.csv --classpath app.jar --app com.example.App
java -jar huella-cli-all.jar targets --classpath app.jar --app com.example.App --after login.huella
java -jar huella-cli-all.jar mcp --classpath app.jar --app com.example.App
```

`huella-cli-all.jar` (`./gradlew :huella-cli:allJar`) holds the command line and Huella's core. The plain jar needs the
core beside it.

## The app runs in a JVM of its own

The command line does not run the app itself. It starts a JVM with the app's classpath, Huella's and its own `Host`
class, and `Host` starts the app inside it:

- On JavaFX 9 and later, `--app` names any class with `main`, or an `Application`. `Host` finds the first window that
  shows through `Window.getWindows()`.
- On JavaFX 8, which has no list of windows, `--app` must name the `Application`. `Host` launches a small launcher of
  its own that creates the app, calls `init` and `start` with the first stage, and keeps that stage. The app's
  `getParameters()` is null there.

Then `Host` waits for the first window (`--start-timeout`, 30 s by default) and answers requests: one JSON object per
line on its standard input, one per line on its standard output. Each answer starts with `huella> `. Before the app
starts, `Host` sends the app's `System.out` to standard error, so nothing the app prints mixes with the answers. The
requests are `windows`, `targets`, `play` (a script's text, variables, by robot, timeout), `record`, `stop` and
`quit`. When its standard input closes, `Host` exits: the app never outlives the command that started it.

A fresh JVM for each run means a run never starts where another ended. A JavaFX application cannot be launched twice
in one JVM either. It costs the JVM's start each time: about a quarter of a second for a small app on a laptop.

`--headless` adds Monocle's settings, as Huella's own tests use them. Monocle must be on the app's classpath.
`--jvm-arg` passes anything else, and `--java` picks another JDK.

## Commands

| Command | Does |
|---|---|
| `run SCRIPT|FOLDER... APP` | plays each script (every `.huella` in a folder, in order) in a fresh app; with `--table`, once per row |
| `targets APP` | lists every target of the app's windows: name, role, stability, what it shows; `--after` plays a script first |
| `expand SCRIPT --table CSV` | one script per row, the row's values as the script's `var` defaults; to `--out` or standard output |
| `check SCRIPT...` | reads scripts without an app: their steps and variables, or the line of an error |
| `guide` | the format's guide |
| `mcp APP` | the MCP server below |
| `attached` | the apps running with the agent's control, which `--attach` reaches (`design/attach.md`) |

`run` prints `PASS` or `FAIL` with the script and its row, the report of each failure, and `2 of 3 runs passed`.
With `--json`, it prints one object instead: `passed`, and `runs` with each run's script, row, values and whole report
(`Report.toJson()`). `--pictures FOLDER` writes the window at each failure as a PNG. `--var NAME=VALUE` gives a value
to every run. Values given with `--var` show in the process list; a table file keeps a secret out of it.

Exit codes: 0 when every run passed, 1 when one failed or the app did not start, 2 when the command or a script was
wrong.

## The guide

`ScriptFormat.guide()` returns `guide.md`, a resource in Huella's core, packed from `docs/scripts.md`: the format,
the targets, the steps and their options, values, how a step runs and fails, and how to write a good script. People
and agents read the same text: `huella guide`, the MCP tool `guide`, the resource `huella://guide` and the site.
`design/format.md` stays the design note; the guide is what a writer of scripts needs.

## Targets with their roles and values

`Targets.Name` has `role()` and `shown()` (what `expect ... shows` reads). An agent can write
`expect #status shows "Saved"` from a listing without recording anything:

```
window "Form", the main one: 5 targets
  label "Name"      label       language  shows "Name"
  #name             field       stable    shows "Ana"
  checkbox "Fresh"  checkbox    language  shows "Fresh"
  button "Save"     button      language  shows "Save"
  #status           label       stable    shows "Saved Ana, fresh"
```

## The MCP server

`huella mcp APP` speaks the Model Context Protocol over standard input and output: JSON-RPC 2.0, one message per
line. It does not listen on the network, and it runs only the app its command line names. An agent can restart that
app but cannot name another. Logs and the app's output go to standard error.

| Tool | Does |
|---|---|
| `guide` | the guide |
| `list_targets` | the listing above |
| `run_script` | plays a script in the app as it is (`fresh` starts it anew first); the report as text and as JSON, and the window as a PNG image on a failure |
| `check_script` | reads a script without running it |
| `start_app` / `stop_app` | a fresh app; the end of it |
| `start_recording` / `stop_recording` | records what a person does, as steps; `hide_text` for a bug report |

The app starts on the first tool that needs it, and stays between calls. An agent can list the targets, run a step,
list them again, and so build a script one step at a time. Each step it adds is checked against the real app. The
guide is also the resource `huella://guide`. The server answers `initialize` with the client's protocol version when it
knows that version (2024-11-05 to 2025-11-25), and its newest otherwise. A failing script is a result, not an error
(`isError` false). `isError` is true when a script cannot be read or the app cannot start.

Recording is for a person at the app's window. An agent starts it, the person works, and the agent gets the steps, to
turn them into a test or a reproduction. Steps the agent runs by robot meanwhile are recorded too, as a person's
would be.

An app already running with Huella's control open, its own (`Control.start`) or the agent's
(`-javaagent:huella-attach.jar=control`), is reached with `--attach` in place of `--app` (`design/attach.md`). It
answers the same requests through `Session`, in `huella-control`, the part `Host` and the control share.

## Not yet

- Apps on the module path (`--module-path`, `-m`).
- Runs in parallel: one app at a time.
