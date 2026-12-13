# The script format

A script is plain UTF-8 text, one line per step, read and written without loss: what `ScriptFormat.read` gives back,
`ScriptFormat.write` writes again, and reading that gives the same `Script`. People, tools and agents all write it by
hand; this note is the whole format.

```
huella 1
language "en"
about app "Huella demo"
var weight = "12.5"

# Weigh pears and save them.
set     "Weight"            to ${weight}
choose  #food               "Pears"
toggle  checkbox "Fresh"    on
press   button "Save" in "Form"
wait    #status             visible within 5s
expect  #status             shows "Saved ${weight} kg"
```

## Lines

- A blank line means nothing. Spaces between words are any number of spaces or tabs: the writer lines the columns up,
  the reader does not care.
- A line whose first character (after spaces) is `#` is a **comment**. It is kept, in its place among the steps.
- Words are English keywords and lower case. Text a person sees in the app is always quoted, so a script reads the
  same in any language.

## The header

Before the first step, in any order:

| Line | Means |
|---|---|
| `huella 1` | the format's version. Optional when reading (1 is assumed); always written. A newer version than the reader knows is an error. |
| `language "es-MX"` | the app's language when the script was recorded |
| `about name "value"` | free facts for whoever reads it: the app, its version, who reported a bug, the window size |
| `var name = "value"` | a variable and its default value |

## Targets

What a step acts on, named by what is most stable (`design/direction.md`):

| Written | Names |
|---|---|
| `#weight` | the node whose id is `weight` |
| `#form #weight` | the node with id `weight` inside the one with id `form` (when an id is used twice) |
| `#"odd id"` | an id with spaces or quotes |
| `"Weight"` | the node whose field label, accessible text or prompt text is `Weight` |
| `button "Save"` | a node by its role and its text |
| `button 2` | the second button: an index, the last resort, fragile |
| `... in "Data"` | any of the above, inside the window or tab titled `Data` |

A role is a lower-case word (`button`, `field`, `checkbox`, `list`, `table`, `tree`, `menu`, `window`, `dialog`...).
Phase 2 decides which roles a name uses; the format takes any word.

## Steps

| Step | Example |
|---|---|
| `press T` | `press button "Save"` |
| `set T to V` | `set "Weight" to "12.5"` |
| `toggle T on` / `off` | `toggle "Fresh" on` |
| `choose T V` | `choose #food "Pears"` |
| `choose T path V` | `choose tree 1 path "Food › Fruit › Pears"` (parts joined by ` › `) |
| `slide T to N` | `slide "Amount" to 7.5` |
| `select T rows V V ...` / `select T none` | `select table 1 rows "Apples" "Pears"` |
| `open T` / `close T` | `close dialog "Delete"` |
| `key "K" [on T]` | `key "Ctrl+S"`, `key "Escape" on #name` |
| `wait T S` | `wait button "Save" enabled` |
| `expect T shows V` | `expect #status shows "Saved"` |
| `expect T is S` | `expect "Fresh" is checked` |

States for `wait`: `visible`, `hidden`, `enabled`, `disabled`, `focused`, `ready` (visible, enabled and not pending).
For `expect ... is`, also `checked`, `unchecked` and `empty`.

### Options

After a step, any number of `name value` pairs: `wait #status visible within 5s`, `press "Save" by robot`. A value is
a word, a number, a duration (`500ms`, `5s`, `2m`) or quoted text. Phase 1 keeps whatever options a line has; later
phases give `within` and `by` their meaning, and say which others they read.

## Values and variables

- Quoted text: `"..."`, with `\"`, `\\`, `\n`, `\t` and `\r` inside.
- `${name}` inside quoted text is a variable: `"Saved ${weight} kg"`. A value that is only a variable can be written
  bare: `to ${weight}`. A name is a letter or `_`, then letters, digits, `_`, `.` or `-`.
- `$${` stands for a literal `${`.
- Targets take variables too: `press button "${action}"`.
- A number (`slide ... to 7.5`) may be written bare.

## Errors

A line that cannot be read is an error naming its line and column and what was expected there:
`line 7, column 18: expected "to" after the target of set`. Nothing of a script with an error is returned.

## Not decided here

- Including one script in another (`run "login"`), and steps overridden by name: `PLAN.md`, Open.
- Timing: a script keeps order only. If paced replay needs real timing, an option (`after 1.2s`) carries it, without
  a change to the format.
