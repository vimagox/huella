# Writing Huella scripts

A Huella script is plain UTF-8 text, one step per line, that a person or an agent reads and writes by hand. It says
what to do in a JavaFX app in words (press, set, choose...) on targets named the way the app names them, not by
position on the screen. This guide is the whole format, and is the same for people and agents.

```
huella 1
about app "Orders"
var weight = "12.5"

# Weigh pears and save them.
set     "Weight"            to ${weight} commit enter
choose  #food               "Pears"
toggle  checkbox "Fresh"    on
press   button "Save" in "Form"
wait    #status             visible within 5s
expect  #status             shows "Saved ${weight} kg"
```

## Lines

- A blank line means nothing. Words are separated by any number of spaces or tabs.
- A line that starts with `#` (after spaces) is a comment, kept in its place.
- Keywords are English and lower case. Text the app shows is always quoted.

The header comes before the first step, in any order:

| Line | Means |
|---|---|
| `huella 1` | the format's version (optional; 1 is assumed) |
| `language "es-MX"` | the app's language when the script was written |
| `about name "value"` | free facts: the app, its version, who reported a bug |
| `var name = "value"` | a variable and its default value |

## Targets

A target names the node a step acts on. Prefer the first form that the app allows:

| Written | Names |
|---|---|
| `#weight` | the node whose id is `weight` (stable: survives a new layout, theme and language) |
| `#form #weight` | the node with id `weight` inside the one with id `form`, when an id is used twice |
| `#"odd id"` | an id with spaces or quotes |
| `"Weight"` | the node whose field label (a `Label` with `labelFor`), accessible text or prompt text is `Weight` |
| `button "Save"` | a node by its role and its own text |
| `button 2` | the second button in reading order: the last resort, it breaks when a button is added before it |
| `... in "Data"` | any of the above, inside the window or tab titled `Data` |

Roles are lower-case words: `button`, `toggle`, `checkbox`, `radio`, `link`, `field`, `password`, `textarea`,
`combo` (a combo or choice box), `spinner`, `slider`, `list`, `table`, `tree`, `treetable`, `tabs`, `menubutton`,
`date`, `color`, `label`, `menu`, `window`, `dialog`. Component libraries add their own through adapters.

To see every target of a running app with its name, role and what it shows, list them (`huella targets`, or the MCP
tool `list_targets`) instead of guessing.

## Steps

| Step | Example | Does |
|---|---|---|
| `press T` | `press button "Save"` | fires a button, menu item or hyperlink |
| `set T to V` | `set "Weight" to "12.5"` | sets a text field's text, a spinner's, date or color picker's value |
| `toggle T on` / `off` | `toggle "Fresh" on` | a check box, toggle button or radio button |
| `choose T V` | `choose #food "Pears"` | an item of a combo box, choice box, list, or a tab |
| `choose T path V` | `choose tree 1 path "Food › Fruit › Pears"` | a tree's item; parts joined by ` › ` |
| `slide T to N` | `slide "Amount" to 7.5` | a slider's value |
| `select T rows V V ...` | `select table 1 rows "Apples" "Pears"` | table rows by their first visible column |
| `select T none` | `select #orders none` | clears a table's selection |
| `open T` / `close T` | `close dialog "Delete"` | waits for a window to show; asks one to close |
| `key "K"` / `key "K" on T` | `key "Shortcut+S"`, `key "Esc" on #name` | a key, as the scene gets it |
| `wait T S` | `wait button "Save" enabled` | waits for a state |
| `expect T shows V` | `expect #status shows "Saved"` | checks what the target shows |
| `expect T is S` | `expect "Fresh" is checked` | checks a state |

- A menu item is pressed by its path: `press menu "File › Open…"`.
- States for `wait`: `visible`, `hidden`, `enabled`, `disabled`, `focused`, `ready` (visible, enabled, not busy).
  `expect ... is` also takes `checked`, `unchecked` and `empty`.
- "Shows" is a text's text, a label's or button's text, a combo or choice box's value, a spinner's value, a slider's
  value (two decimals), a list's or tree's selected item, or a tab pane's selected tab.
- Keys: `Ctrl`, `Shift`, `Alt`, `Meta` and `Shortcut` (Meta on macOS, Ctrl elsewhere), joined by `+` to a key name
  such as `S`, `Enter`, `Esc`, `Tab`, `F5`, `Delete`, `Up`.

### Options

After a step, any number of `name value` pairs:

| Option | Means |
|---|---|
| `within 5s` | waits this long for the target (default 5 s); `500ms`, `5s`, `2m` |
| `commit enter` | after `set`, presses Enter in the field, so its action runs |
| `by robot` | acts with the real pointer and keys (JavaFX 11+): for bugs in key and mouse handling |
| `by meaning` | acts on the control directly, even when the whole run is by robot |

## Values and variables

- Quoted text: `"..."`, with `\"`, `\\`, `\n`, `\t` and `\r` inside. A number may be written bare: `to 7.5`.
- `${name}` inside quoted text is a variable: `"Saved ${weight} kg"`. A value that is only a variable can be written
  bare: `to ${weight}`. Targets take variables too: `press button "${action}"`. `$${` is a literal `${`.
- A value comes from, weakest first: the script's `var`, the values given to the run, a row of a table (one run per
  row).
- A password is never recorded: it is written as `${secret1}`, and its value is given to the run.

## How a step runs

Each step finds its target, waits until it is visible, enabled and not busy (up to its timeout), then acts as the
control itself would. The first step that fails stops the run, and the report says which step and why:

- `nothing is named button "Sve" in "Form"; close: button "Save" in "Form"` (a name that is not there; the close
  names are the ones to try)
- `2 nodes are named button "Save"; a title (in "...") or an id tells them apart`
- `#delete is not enabled`
- `expected #status to show "Saved", it shows "Ready"`
- `no item "Kiwis" in #food; items: [Apples, Pears]`

## Writing a good script

- Name targets by id where the app has ids; otherwise by label; add `in "Title"` only when a name is used twice.
- After an action that takes time, `wait` for its result or `expect` it; never add pauses.
- End with an `expect` that shows the outcome, so a passing run means the behaviour is right.
- Keep one scenario per script. Put what changes between cases in variables and run the script over a table.
