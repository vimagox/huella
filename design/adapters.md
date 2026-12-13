# Adapters

What Huella knows of controls beyond the standard ones. The core knows only JavaFX; a component library's knowledge
lives in an adapter module of its own. `huella-ladrillo` is the first.

## The SPI

`co.vimagox.huella.Adapter`, found with `ServiceLoader` (`META-INF/services/co.vimagox.huella.Adapter`). Every method
has a default that means "not mine", so an adapter answers only for its own nodes, and the next adapter, or the
standard way, answers for the rest. Adapters are asked in class path order; the first that answers wins.

| Method | Used by | For |
|---|---|---|
| `role(node)` | naming | the role word (`picker`); a node with a role is a target |
| `text(node)` | naming | the text that goes with the role; a field's value is not a name |
| `children(node)` | naming | the app's own nodes inside; empty: one target, its parts never named |
| `isSecret(node)` | recording | never recorded; asked for the node and each parent |
| `isBusy(node)` | replay | waits, as for `:pending`; asked for the target and each parent |
| `record(node, recording)` | recording | the adapter records this node and all inside it; the recorder nothing there |
| `act(step, node)` | replay | acts as the person would; the step's values are plain text |
| `shown(node)` | `expect ... shows` | what the node shows |

`record` is asked once per node, from the top of the scene down, the first time the person's input or the focus
reaches it. A node an adapter records is closed to the recorder: no press, no text, no selection of its parts. The
adapter writes steps through `Adapter.Recording`, which gives it the recorder's naming (`target`), its rule for the
person's changes (`byPerson`: their input, or the focus, is in the node), its values (secrets and hidden text become
variables) and its steps (a change again on the same target replaces the last one).

`act` runs after the target was found, waited for and focused. It returns false for anything it does not know, and the
standard way acts. It throws `IllegalArgumentException` with the reason, which the report shows.

`open` and `close` on a target that is not a window (`open #panel`) go to the adapters. A window stays named by its
title: `dialog "T"`, `window "T"`, or the title alone.

## Ladrillo

| Component | Role | Steps |
|---|---|---|
| `LadTreePicker` | `picker` | `choose T path "Fruit › Pears"`, recorded on each pick; replayed with `select(leaf)` |
| `LadColumnBrowser` | `columns` | `choose T path "a › b"` as the path moves; Enter or a double click on the item chosen adds `commit enter`; replayed with `reveal`, then Enter in the last column |
| `LadSegmentedControl` | `segments` | `choose T "kg"`; an item behind a menu segment by its word (`"oz"`) or its menu and word (`"More › oz"`); replayed with a press on the segment, or on the item in its menu |
| `LadBreadcrumb` | `breadcrumb` | `choose T "Food"`: a click on that step; replay checks the step is clickable, then runs `onStep` |
| `LadSidebar` | `sidebar` | `open T`, `close T` from its toggle; replay sets `open` |
| `LadSpinner` | `spinner` | `set T to "7"`; replay types it and commits |
| `LadPasswordField` | `password` | `set T to ${secret1}`, with `commit enter` after Enter; replay sets the text and commits only on `commit enter`, as Tab does not commit a password |
| `LadComboBox` | from its accessible role | `choose T "Pears"`; replayed as a pick in the list, which a commit handler takes |
| `LadTextField` | from its accessible role | `set`; with `commit enter`, the field's own `commit()` and then its action |
| `LadViewStack` | none | only the view shown is walked, not the one leaving |

- **Commits.** Ladrillo's fields take a value through their own commit, so a commit handler (a submission) gets it.
  Replay never sets a value behind a field's back: a value set by code is not a pick. A commit that no check lets
  through fails the step with what the checks say: `"twelve" is not a value of #count: ...`.
- **Waits.** A field while `pending`, a sidebar or a view stack while it moves: the step waits.
- **Secrets.** A node whose property `ladrillo.sensitive` is true, and everything inside it, is never recorded, as with
  `huella.sensitive`.
- **The sidebar's toggle** writes `open`/`close` of the one sidebar in its window whose state it now has. With two such,
  the toggle's own step is written; an id on each sidebar keeps the names stable.

## Limits

- On JavaFX 8 there is no list of windows, so the menu of a menu segment cannot be found: replay sets the value and
  fires the action, as a press would. With a commit handler, that step fails on 8 and says why.
- A breadcrumb step chosen from its overflow menu (the "…" when the path does not fit) is not recorded: the menu is the
  breadcrumb's own. Replay of `choose T "step"` works for every step, shown or not.
- A tree picker's picks are taken as the person's. The app sets a value; it does not pick, and `select` is "as the
  person would".
- `LadInlineEdit`, `LadSearchField`'s results and the overlays have no steps of their own yet.
