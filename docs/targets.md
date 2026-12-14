# Targets

A step acts on a target: a node of the app, named in words. Huella records the meaning of an action on a named
target, not a position on the screen, so a script survives a new layout, a new theme and another window size. With ids,
it survives another language too.

## How a target is named

Huella names each node by the first of these that finds it, and only it:

| Name | Example | Stability |
|---|---|---|
| Its id | `#weight` | **stable**: survives a new layout, theme and language |
| Its id inside a parent's, when the id is used twice | `#left #amount` | **stable** |
| The text that labels it | `"Weight"` | **language**: breaks when the words change |
| Its role and its own text | `button "Save"` | **language** |
| Its place among its role | `button 2` | **fragile**: breaks when one is added before it |

The text that labels a node is the text of a `Label` whose `labelFor` is the node, its accessible text, or its prompt
text. A role is a lower-case word for what the node is: `button`, `field`, `checkbox`, `combo`, `list`, `table`, `tree`,
`slider`, `label`. When a name finds more than one node, the title of the tab or window it is in tells them apart:
`button "Save" in "Customer"`.

Only the app's own nodes are targets, not the parts a control is drawn with: a table is a target, its cells and scroll
bars are not.

## Make names stable

An id is the one name that survives a translation. Where a script names something by its words, give the node an id:

```java
weight.setId("weight");
```

Ids are worth it where scripts act or check: fields, buttons, the label that shows a result. A label for a field helps
people and screen readers as well as Huella:

```java
Label label = new Label("Weight");
label.setLabelFor(weight);
```

After a recording, `Recorder.warnings()` lists each name that is not stable, once, with why:

```
"Weight": by its label; an id would make it stable
button 2 in "Orders": by its place among the buttons; an id would make it stable
```

## See every target

To write a step by hand, list the targets the app shows now, with the name a script uses, the role, the stability and
what each shows:

```sh
java -jar huella-cli-0.1.0-all.jar targets --classpath orders.jar --app com.example.orders.OrdersApp
```

```
window "Orders", the main one: 5 targets
  label "Name"      label       language  shows "Name"
  #name             field       stable    shows ""
  checkbox "Fresh"  checkbox    language  shows "Fresh"
  button "Save"     button      language  shows "Save"
  #status           label       stable    shows "Ready"
```

`--after login.huella` plays a script first, to list the targets of a later screen. In code, `Targets.all(scene)` gives
the same list, `Targets.name(node)` one node's name, and `Targets.find(scene, target)` the node a name finds.

## When a name finds nothing

A step whose target is not there waits for it, up to its timeout, then fails with the names that came closest:

```
nothing is named button "Sve"; close: button "Save", button "Clear", ...
```

And when a name finds several nodes:

```
2 nodes are named button "Save"; a title (in "...") or an id tells them apart
```

## Menus and windows

- A menu item is named by its path from the menu bar: `press menu "File › Open…"`.
- A window or dialog is named by its title: `open dialog "Delete"`, `close window "Settings"`.
- A target in another window than the main one carries that window's title: `press button "OK" in "Delete"`.
