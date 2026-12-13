# Replay

`Player` plays a script back in a window and gives a `Report`.

```java
Report report = Player.play(script, stage, Player.options().variable("secret1", password));   // not on the UI thread
CompletableFuture<Report> later = Player.start(script, stage, options);                       // from any thread
```

## A step

Every step runs on the UI thread. Between attempts it polls every 25 ms with a `PauseTransition`; it never sleeps, so
the app keeps running while a step waits.

1. **Variables.** The script's defaults are taken first, then the player's values on top of them. A variable with no
   value fails the step. For a secret, the reason says it was never recorded and has to be given to the player.
2. **Find.** The target is looked for with `Targets.find` (`design/targets.md`), in these windows:
   - If the target's title (`in "..."`) is the title of a window other than the main one, only that window is searched.
   - Otherwise the main window comes first. The other windows are searched only when the main one has no match.

   The windows are the main one, every window JavaFX lists on 9 and later, and any window given with
   `Options.window`. JavaFX 8 has no list of windows, so a window the app opens has to be given there.

   `menu "File › Open…"` is looked for as a path through the menu bars, and a menu button's items when the first
   part is the button's text. `open`/`close dialog "T"` look for a showing window with that title.
3. **Wait.** The target must be visible (its window is showing and it and every parent are visible), enabled, not
   `:pending` (`Player.PENDING`, on it or a parent), and not under a busy cursor (`Cursor.WAIT` on the scene). The
   wait lasts up to the timeout: 5 s by default, `Options.timeout`, or the step's own `within 2s`.
   An adapter can say a node is busy too (`design/adapters.md`).
4. **Act by meaning.** The target gets the focus, as it would from a person, so the app's focus listeners run, and then
   it acts as the control itself would. An adapter acts first, for the controls it knows:

| Step | Does |
|---|---|
| `press` | `ButtonBase.fire()`; a menu item's `fire()` |
| `toggle` | `fire()` if it is not already in that state |
| `set` | a text's `setText`; with `commit enter`, the field's own `ActionEvent` (the app's action runs; the default button does not, as the recorder writes the press it caused as a step of its own). Without it, the next step's focus commits the text. Spinner, date picker and color picker: their value from the text. |
| `choose` | the item whose text (through the control's converter) is the value: combo box, choice box, tab pane, list |
| `choose ... path` | walks the tree from the top, expands what is above, selects and scrolls to it |
| `slide` | `valueChanging` on, the value, `valueChanging` off, as a drag would |
| `select` | the rows whose key (first visible column) is each value; `none` clears |
| `key` | `KEY_PRESSED` and `KEY_RELEASED` through the scene, so accelerators and mnemonics see it; `Shortcut` is Meta on macOS and Ctrl elsewhere |
| `open` | waits until the window is showing |
| `close` | a close request, as the window's own button sends one; hides it unless the app consumed the request. Passes if it is already closed. |
| `wait` | waits for the state |
| `expect ... shows` / `is` | waits for it to hold, up to the timeout; then fails with what it shows instead |

"Shows" is a text's text, a labelled's text, a combo or choice box's value, a spinner's value, a slider's value
(rounded to two places), a list's or tree's selected item, or a tab pane's selected tab.

## The report

- Each step is `PASSED`, `FAILED` or `NOT_RUN`, with how long it took. Comments are left out.
- The first failure stops the replay. The report says why, with the target as the script wrote it:
  - `nothing is named button "Sve" in "Form"; close: button "Save" in "Form", ...`
  - `#delete is not enabled`
  - `expected #status to show "Saved", it shows "Ready"`
  - `no item "Kiwis" in #food; items: [...]`
- It has a picture of the window the step was in, and `writePicture(path)` writes it as a PNG with a small writer of
  Huella's own (no `javafx.swing` and no ImageIO).
- `toString()` is one line per step for people. `toJson()` is the same for tools and agents: `passed`, `failedAt`,
  `step`, `reason`, and `steps` with each step's status and time.

## Paced

`Options.paced(ms)` shows each target with an orange frame for that long before acting on it. The frame is a `Popup`
over the window, so the app's nodes are not changed, and it is taken away after the step. The time it is shown does not
count against the timeout.

## Not yet

- Replay by robot on JavaFX 11 and later (`PLAN.md`, phase 7). Options a step does not know, such as `by robot`, are
  ignored for now.
- A context menu's items.
