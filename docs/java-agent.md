# The Java agent

`huella-attach` puts Huella in a JavaFX app that does not include it, with no change to its code: the JVM loads it
before the app starts. The recording bar's shortcut then works in each of the app's windows, and with one option the
command line can run scripts in the running app.

For your own app, including Huella is simpler, and works in its installed build as it is: [Included or
attached](included-or-attached.md) compares the two.

## Get it

```sh
curl -LO https://repo1.maven.org/maven2/co/vimagox/huella/huella-attach/0.1.0/huella-attach-0.1.0.jar
```

The jar holds Huella and its command line: the app needs nothing else. JavaFX 9 and later. JavaFX 8 has no list of its
windows to find them by; there, the agent says so and does nothing, and the app includes Huella instead.

## Start the app with it

```sh
java -javaagent:huella-attach-0.1.0.jar -jar orders.jar
```

The agent prints the shortcut on standard error, `Shortcut+Shift+R` by default. Press it in any of the app's windows to
show the recording bar, and again to close it. Recording works as in [Getting started](getting-started.md).

Options go after `=`, joined by commas:

```sh
java -javaagent:huella-attach-0.1.0.jar=shortcut=Ctrl+Alt+H,control -jar orders.jar
```

| Option | Means |
|---|---|
| `shortcut=KEYS` | the keys that show and close the bar; `Shortcut+Shift+R` by default |
| `bar=off` | no shortcut, no bar |
| `control` | let `huella --attach` reach the app; off by default |
| `folder=PATH` | where the control's file goes; `~/.huella/attach` by default |

A wrong option is named on standard error, and the agent does nothing.

## An installed app

An app installed from an installer usually has a launcher and a Java runtime of its own. Two things change:

- **Its runtime needs `java.instrument`.** A runtime made by `jlink` often leaves it out; then the JVM stops with
  "Could not find agent library instrument", and the agent cannot be used with that app.
- **The option goes in `JAVA_TOOL_OPTIONS`**, which the JVM reads whatever starts it, with the app started from a
  terminal:

```sh
JAVA_TOOL_OPTIONS="-javaagent:$HOME/huella-attach-0.1.0.jar=control" "/Applications/Orders.app/Contents/MacOS/Orders"
```

[Included or attached](included-or-attached.md#attached-an-app-you-cannot-change) has the commands for Windows and
Linux, and what to do when the runtime has no `java.instrument`.

## Run scripts in the running app

With `control`, the command line and the MCP server reach the app as it runs:

```sh
java -javaagent:huella-attach-0.1.0.jar=control -jar orders.jar &

huella attached                     # 4821  orders.jar
huella targets --attach
huella run save.huella --attach
```

An attached app is not started fresh: each script plays in it as the one before left it. The MCP server
(`huella mcp --attach`) cannot restart it either, and its `stop_app` ends only the connection.

## Who can reach it

`control`, like `Control.start` in an app that includes Huella, opens a connection that only this machine and this user
can use:

- It listens on the loopback address only, on a port the system picks.
- It writes a file, `~/.huella/attach/PID.properties`, readable by the user alone, with the port and a random token.
  A client sends the token first; any other client is closed at once.
- The file goes when the app ends, or the control is closed.
- Without `control` (or `Control.start`), nothing listens.

Huella sends nothing anywhere by itself. The connection answers what a local client of the same user asks.
