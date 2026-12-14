# Agents

An AI agent building a regression test or fixing a bug needs what a person needs, in a form it can read without a
screen. Huella gives it the same format, the app's targets as text, and every result as text and JSON, through an MCP
server.

## The MCP server

`huella mcp` speaks the Model Context Protocol on standard input and output. It runs scripts against one app, the one
its command line names. Add it to the agent's MCP configuration:

```json
{
  "mcpServers": {
    "huella": {
      "command": "java",
      "args": ["-jar", "/path/to/huella-cli-0.1.0-all.jar", "mcp",
               "--app", "com.example.orders.OrdersApp", "--classpath", "/path/to/orders/classpath"]
    }
  }
}
```

The app options are those of [the command line](command-line.md): `--headless` to keep its windows off the screen,
`--jvm-arg`, `--java`. For an app already running with Huella's control open, its own or the [Java
agent](java-agent.md)'s, `--attach` takes the place of `--app` ([Included or attached](included-or-attached.md)).

## Tools

| Tool | Does |
|---|---|
| `guide` | the script format: [Writing scripts](scripts.md), word for word |
| `list_targets` | what a step can name in the app's windows now: name, role, stability and what it shows |
| `run_script` | plays a script, one step or many, in the app as it is; `fresh` starts the app anew first; `variables`, `by_robot`, `timeout_ms` |
| `check_script` | reads a script without running it: its steps and variables, or the line of an error |
| `start_app` / `stop_app` | a fresh app; the end of it |
| `start_recording` / `stop_recording` | records what a person does in the app's window, as steps; `hide_text` for a bug report |

The guide is also the resource `huella://guide`. The app starts on the first tool that needs it, and stays between
calls.

`run_script` answers with the report as text, the report as JSON, and, when a step failed, a picture of the window.
A failing script is a result, not an error. `isError` is set only when a script cannot be read or the app cannot
start.

## How an agent works with it

An agent builds a script one step at a time, and each step is checked against the real app before the next:

1. Read the guide.
2. `list_targets`: what is on the screen, and the names to use.
3. `run_script` with one step, say `set #name to "Ana"`. It plays in the app as it is now.
4. `list_targets` again, to see what changed, and the next step.
5. When the screen shows what it should, `run_script` the whole script with `fresh`, from a new app.
6. Save the text as a `.huella` file beside the tests.

To reproduce a bug, the agent writes the steps from the report, ends with an `expect` for what should happen, and keeps
the script once it fails for the reason in the report. After the fix, the same script passes.

## Rules it keeps

- **Only this machine.** The server reads standard input and writes standard output; nothing listens on the network.
- **Only the named app.** An agent can restart the app the command line names, never start another.
- **No secrets from recordings.** A password is never recorded; a run gets it as a variable.
- **A person approves.** Recording needs a person at the app's window. An agent starts the recording, the person works,
  and the agent gets the steps.

## Without MCP

Every tool has a command: `huella guide`, `huella targets --json`, `huella run --json`, `huella check`. An agent that
runs commands needs no server.
