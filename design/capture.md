# Capture

`Recorder` writes down what a person does in the windows it is attached to, as steps on named targets
(`design/targets.md`). It changes nothing in the app: event filters on a window's scene, listeners on the controls the
person touches, a handler on each menu item; all taken off by `stop()`.

```java
Recorder recorder = Recorder.create();   // or Recorder.hidingText() for a bug report
recorder.attach(stage);
// ... the person works ...
Script script = recorder.script();
recorder.stop();
```

## What is recorded, and when

| Control | Step | When |
|---|---|---|
| button, hyperlink, split menu button's main part | `press T` | it fires (`ActionEvent`) |
| check box, toggle button, radio button | `toggle T on/off` | it fires |
| text field, text area | `set T to "v"` | the edit is committed: the focus leaves it, or any other step is recorded first, only if the text changed; or Enter, always, written `commit enter` so replay runs the field's action too |
| combo box | `choose T "item"` | its value changes (its `ActionEvent`) |
| choice box, tab pane, list (one item) | `choose T "item"` | the selection changes |
| tree | `choose T path "a › b"` | the selection changes |
| table, list (several items) | `select T rows "k" ...` | the selection changes; a row's key is its first visible column's text |
| slider | `slide T to v` | released (`valueChanging` ends), or moved by a key or a click on the track |
| spinner, date picker, color picker | `set T to "v"` | its value changes |
| menu item | `press menu "File › Open…"` | it fires, from a click or its accelerator |
| a window or dialog | `open dialog "T"` / `close dialog "T"` | it is shown; it is hidden without a press inside it just before |
| a shortcut | `key "Shortcut+S" [on T]` | a key with Ctrl, Alt or Meta, a function key, Escape, or Delete outside a text, that no control turned into a step |

- **Once, not on the way.** A change that follows another on the same target with nothing between replaces it: arrow
  keys through a list give one `choose`; a slider dragged gives one `slide`.
- **The person's, not the app's.** A change is recorded only when its control has the focus, or the person's mouse or
  key went to it in the last half second. A value the app sets in code is not recorded (replaying the person's step
  makes the app set it again).
- **Shortcuts as `Shortcut`.** The platform's shortcut key (Meta on macOS, Ctrl elsewhere) is written `Shortcut`, so a
  script recorded on one replays on the other. The editing shortcuts of a text (select all, copy, undo...) are not steps.
- **Other windows' targets** carry the window's title: `press button "OK" in "Delete"`.

## Windows

The first window attached is the main one. On JavaFX 9 and later, `Window.getWindows()` (found by reflection) shows the
windows the app opens later; each `Stage` among them is followed (popups are part of their control). JavaFX 8 has no
public list of windows: there, an app attaches a dialog's window itself, or its steps are not recorded.

## Privacy

- A `PasswordField`, a node with the accessible role `PASSWORD_FIELD`, and any node inside one with the property
  `huella.sensitive` set to `true` (`Recorder.SENSITIVE`): every value from it is written as `${secret1}`, `${secret2}`...,
  one per target. The value itself is never kept, not even apart.
- `Recorder.hidingText()`: every committed free text (a text field or area, an editable combo box) is written as
  `${text1}`, `${text2}`..., its value kept apart in `hiddenValues()`. `script()` leaves them out; `script(shared)` puts
  the ones the person chose to share in as the variables' defaults.

## Warnings

`warnings()` lists each name that is not stable, once, with why (`"Weight": by its label; an id would make it
stable`), so an app knows where an id is worth adding.

## Not yet

- Context menus, and menus added after `attach`.
- Drag and drop, a canvas, custom controls through an SPI (`PLAN.md`, Later).
- Timing between steps (`PLAN.md`, Open).
