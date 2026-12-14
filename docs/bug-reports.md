# Bug reports

A bug report that replays is a recording of the steps that lead to the bug. Whoever fixes it plays the steps and sees
the same thing, then keeps the recording as a test that fails until the bug is fixed.

## Record the bug

The person who hits the bug opens the recording bar (the app's shortcut, see [Getting started](getting-started.md)),
presses **Record**, does what leads to the bug, presses **Stop**, and saves with **Save…**.

Leave **Hide typed text** on, as it is by default. Every text the person typed is then written as a variable, and its
value goes to a second file. `bug.huella`:

```
set     "Customer"          to ${text1}
set     "Notes"             to ${text2}
press   button "Save"
```

`bug.values.csv`, a table with one row:

```
text1,text2
Ana Ruiz,"Call after 5, not before"
```

The person reads `bug.values.csv` and chooses: send both files, send the script alone, or change a value first (a real
customer's name for a made-up one). Without the second file, whoever replays gives their own values.

When nothing was typed, only the `.huella` file is written.

## What is never recorded

- **Passwords.** A `PasswordField`, any node a screen reader calls a password field, and anything inside a node whose
  property `huella.sensitive` is `true`. Their step names a variable, `${secret1}`, and the value is not kept anywhere,
  not even in the second file. Whoever replays gives it.
- **Huella's own windows**, and any window the app marks with `Recorder.IGNORED`.
- **Pixels.** No screenshot and no coordinates are part of a recording.

Huella sends nothing anywhere. The files are where the person saved them, and the app decides whether it attaches them
to its own bug report.

```java
// a field the app considers private, and everything inside it
notesPane.getProperties().put(Recorder.SENSITIVE, true);
```

## Say what the bug is

A recording ends where the person stopped. Before sending it, add what they expected as an `expect` step, and what they
saw as a comment:

```
press   button "Save"
# The total shows 0 kg after saving.
expect  #total              shows "12.5 kg"
```

The report then fails at that step while the bug is there, and passes once it is fixed. Facts about the app go in the
header, before the first step:

```
about app "Orders"
about version "4.2.1"
about reported-by "Support"
```

## Replay a report

With the app's classes on hand, from the command line, each row of the values file is one run:

```sh
java -jar huella-cli-0.1.0-all.jar run bug.huella --table bug.values.csv \
     --classpath orders.jar --app com.example.orders.OrdersApp
```

A password is given with `--var secret1=...`, or as one more column of the values file, which keeps it out of the
process list. [The command line](command-line.md) has the options, including `--pictures` for a picture of the window
at the failure.

In a test, the same files:

```java
Script script = ScriptFormat.read(Paths.get("bug.huella"));
Table values = Table.csv(Files.newBufferedReader(Paths.get("bug.values.csv")));
TableReport report = Player.playEach(script, values, () -> showOrders(), Player.options());
```

The bar's own **Play** uses the values it kept, so a report replays where it was recorded. A step on a password fails
there and says so, as the password was never kept.

## When the app does not include Huella

Start it with [the Java agent](java-agent.md): `java -javaagent:huella-attach.jar -jar orders.jar`. The bar's shortcut
works in every window, and the recording is the same.
