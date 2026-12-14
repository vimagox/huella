# The agent: Huella in an app that does not include it

`huella-attach` is a Java agent: a jar the JVM loads before the app's `main`. It puts Huella in any JavaFX app with no
change to the app's code. It works the same way inside the app as a dependency would.

```sh
java -javaagent:huella-attach.jar -jar app.jar                          # the bar's shortcut on each window
java -javaagent:huella-attach.jar=control -jar app.jar                  # and huella --attach can reach it
java -javaagent:huella-attach.jar=shortcut=Ctrl+Alt+H,bar=off,control -jar app.jar
```

Its jar holds Huella's core and command line, so the app needs nothing else on its classpath.

## Options

Joined by commas after `=`:

| Option | Means |
|---|---|
| `shortcut=KEYS` | the keys that show and close the recording bar; `Shortcut+Shift+R` by default |
| `bar=off` | no shortcut and no bar |
| `control` | the control below; off by default |
| `folder=PATH` | where the control's file goes; `~/.huella/attach` by default |

A wrong option is named on standard error, and the agent does nothing.

## Finding the windows

The agent runs before the app has started JavaFX. A thread of its own retries `Platform.runLater` every 100 ms; it
fails until the toolkit is up. Then, on the UI thread, it listens to `Window.getWindows()`. Each stage that shows,
has no owner and is not marked `Recorder.IGNORED` gets `RecordingBar.installShortcut` once. Owned windows (dialogs,
the bar itself) get none. The bar closes on the same keys from its own window.

JavaFX 8 has no public list of windows, and Huella uses no JavaFX internals. On 8 the agent says so on standard error
and does nothing. An app on 8 includes Huella and calls `RecordingBar.installShortcut` itself.

## The control

The control is `co.vimagox.huella.control.Control`, in a module of its own, `huella-control`, with `Session` (the
requests it answers), `Json` and `Attachments` (its files). An app that includes Huella opens it with
`Control.start(stage)`, behind a setting of its own; the agent opens it with `control`; the command line is its client.
An app that depends only on `huella` carries no code that listens, and one that offers the control does not carry the
command line. In an app, the stage given is
where scripts play first, and on JavaFX 8 (no list of windows) the only window a client sees.

With `control`, the agent opens a server socket on the loopback address, on a port the system picks. It writes a file
for this user alone, `~/.huella/attach/PID.properties` (POSIX permissions `rw-------`, in a folder `rwx------`), with
the process id, the port, the app's main class and a token of 24 random bytes. The file is written under another name
and moved into place, so a reader never sees half of it. The file goes when the app ends (a shutdown hook) or the agent
stops.

A client sends the token as its first line. A client that sends anything else gets
`{"ready":false,"error":"not the token of this app"}` and is closed. Then each line is a request of `Session`, the same
requests the command line's own `Host` answers (`design/cli.md`). `quit` from a client ends the connection, not the
app.

Who can use it:
- Only processes on this machine: the socket accepts on the loopback address only.
- Only this user, or someone who can read the user's files: the token is in that file.
- Only when the app's command line asks for it: nothing listens without `control`.

Huella still sends nothing anywhere by itself. The control answers what a local client asks.

## From the command line

`--attach [PID]` takes the place of `--app` in `run`, `targets` and `mcp`. Without a PID it reaches the only app
running with the control; with several, it names them. `huella attached` lists them. `--attach-folder` reads another
folder.

An attached app is not started fresh. `run` plays each script and each row in the app as the one before left it. The
MCP server refuses `start_app` and `run_script` with `fresh`, and its `stop_app` ends the connection only.

## Not yet

- Loading the agent into a JVM already running without it (the JDK's attach API, `agentmain`). `Agent` has an
  `agentmain`; what is missing is a command that loads the jar into a process by its id.
- The agent's control on JavaFX 8 (an app on 8 that includes Huella opens it with its main stage).

## In an installed app

An app made by `jpackage` has a launcher and a runtime of its own, linked by `jlink` with only the modules it names.

- The agent needs `java.instrument` in that runtime; without it the JVM stops before `main` ("Could not find agent
  library instrument"). Nothing from outside can add it. An app that includes Huella needs no module but JavaFX's.
- The control needs nothing more: the process id comes from `ProcessHandle` (in `java.base`), by reflection, with the
  JVM's name from `java.management` only on Java 8.
- The launcher takes no `-javaagent`, but the JVM reads `JAVA_TOOL_OPTIONS` whatever starts it. Tried on macOS with a
  `jpackage` app image of a runtime with `javafx.controls` and `java.instrument` only: the agent loaded, and
  `huella attached`, `targets` and `run --attach` reached the app.
- `java.instrument` lets code in as the user who starts the app, not anyone else; but in a signed macOS app, that code
  shares what the person granted the app. A runtime adds it only for builds meant for the agent, with
  `-XX:-EnableDynamicAgentLoading` (21 and later) so nothing loads into the app once it runs.
