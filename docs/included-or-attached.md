# Included or attached

Huella works from inside the app it records. There are two ways to put it there: the app includes it, or a Java agent
attaches it when the app starts. Which one depends on whose app it is.

| | Included | Attached |
|---|---|---|
| For | your own app | an app you cannot change |
| How | a dependency, and a few lines in the app | `-javaagent:huella-attach.jar`, when the app starts |
| JavaFX | 8, 17, 21 and 25 | 9 and later |
| An installed app | works as installed: nothing to add to its runtime | its runtime needs the `java.instrument` module, and it is started in a way of its own |
| The recording bar | where the app puts it: a shortcut, a menu, a setting | on a shortcut in every window |
| Outside tools (`huella --attach`, an agent over MCP) | when the app opens the control, behind a setting of its own | with the agent's `control` option |
| Who decides | the app's makers, and the person, through the app's settings | whoever starts the app |

## Included: your own app

An app that includes Huella has it in every build, the installed one too, with nothing more to do when it is
packaged. The recording bar and the outside tools are off until the app turns them on, and it decides where: a
shortcut, a Help menu item, a setting.

```kotlin
dependencies {
    implementation("co.vimagox.huella:huella:0.1.0")          // recording, replay, the recording bar
    implementation("co.vimagox.huella:huella-control:0.1.0")  // only for the control below
}
```

The recording bar is one line, in [Getting started](getting-started.md):

```java
RecordingBar.installShortcut(stage, KeyCombination.keyCombination("Shortcut+Shift+R"));
```

### Let local tools reach it

The control lets [the command line](command-line.md) and an [agent over MCP](agents.md) run scripts in the running
app, from this machine and this user only. It is a module of its own, so an app that does not offer it carries no code
that listens. The app opens it when the person allows it, and closes it when they stop
allowing it:

```java
Control control = Control.start(stage);   // co.vimagox.huella.control.Control
// ...
control.close();
```

```sh
huella attached                 # 4821  com.example.orders.Main
huella run save.huella --attach
```

`stage` is the window scripts play in first. On JavaFX 8, which lists no windows, it is the only one a client sees;
on 9 and later, every window of the app's own. [Who can reach it](java-agent.md#who-can-reach-it) is the same as with
the agent.

### Apps made with Cimiento

[Cimiento](https://vimagox.dev/cimiento/), the starting point for JavaFX apps, includes Huella in the apps it makes: the
recording bar on `Shortcut+Shift+R`, and the control that lets tools on this computer reach the app, each behind a
setting that is off until the person turns it on. Recordings stay on the person's machine, where they save them. Such
an app needs nothing on this page but to use it.

## Attached: an app you cannot change

A vendor's app, an older build, an app whose makers did not include Huella: [the Java agent](java-agent.md) puts Huella
in it when it starts, with no change to its code.

```sh
java -javaagent:huella-attach-0.1.0.jar=control -jar orders.jar
```

That needs two things the app may not have.

- **JavaFX 9 or later.** On 8, the agent says so and does nothing.
- **The `java.instrument` module.** An app run with a full JDK or JRE has it. An installed app often carries a runtime
  of its own, made by `jlink` with only the modules it uses; without `java.instrument`, the JVM stops at once with
  "Could not find agent library instrument". Nothing outside the app can add it.

An installed app is also not started with `java`, but with a launcher of its own. The JVM reads its options from the
`JAVA_TOOL_OPTIONS` environment variable, whatever starts it, so the app is started from a terminal with that set:

```sh
# macOS
JAVA_TOOL_OPTIONS="-javaagent:$HOME/huella-attach-0.1.0.jar=control" "/Applications/Orders.app/Contents/MacOS/Orders"

# Linux
JAVA_TOOL_OPTIONS="-javaagent:$HOME/huella-attach-0.1.0.jar=control" /opt/orders/bin/Orders
```

```bat
rem Windows
set JAVA_TOOL_OPTIONS=-javaagent:%USERPROFILE%\huella-attach-0.1.0.jar=control
"C:\Program Files\Orders\Orders.exe"
```

The JVM prints "Picked up JAVA_TOOL_OPTIONS" first, and the agent the shortcut. An app started from the Dock, the
Start menu or a file does not get the variable. Changing the app's own files (its `.cfg` with the launcher's options)
is not needed, and on macOS it breaks a signed app's signature.

If the app's runtime has no `java.instrument`, its jars can still run on a full JDK with the agent: they are in the
installed app's `lib/app` (`Contents/app` on macOS), with the options its launcher uses in the `.cfg` there. That is
enough to reproduce a bug, though it is no longer the app as installed.

## For an app's makers: java.instrument

`java.instrument` lets an agent run code inside the app. Adding it to an installed app's runtime costs little (about
130 KB) and gives no one rights they did not have: an agent runs as the user who started the app, and only someone who
can start the app as that user, or set its environment, can add one. What it does give is a way into an app the user
has trusted: on macOS, code in the app shares the permissions the person granted the app.

An app that includes Huella needs none of this, so its runtime can leave `java.instrument` out. If a build is meant
for testing with the agent (a QA build, a support build), add it there, and add the JVM option
`-XX:-EnableDynamicAgentLoading` (Java 21 and later): an agent named when the app starts still works, and none can be
loaded into the app once it runs.
