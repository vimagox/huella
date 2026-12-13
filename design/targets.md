# Naming targets

`Targets.name(node)` gives the most stable name that finds the node again, and only it. `Targets.find(scene, target)`
goes back from a name to the node, or says why it cannot. `Targets.all(scene)` lists every target of a scene with its
name: what an agent reads to write a step without recording one.

## What is a target

The app's own nodes, not the parts a control's skin is made of:

- a control, a node with an id, or a node with an accessible role other than `NODE` and `PARENT`;
- reached through the app's tree: a standard container's items (`TabPane` tabs, `ScrollPane`, `SplitPane`,
  `TitledPane`, `Accordion`, `ToolBar`, `ButtonBar`), a plain parent's children, and a custom control's children
  (one made directly from `Control`); never the inside of a standard control (its text, cells, scroll bars, thumb).

So a tab that is not shown still has targets: its content is reached through `Tab.getContent()`, not the skin.

## The name, in order

1. **Its id**: `#weight`. When the id is used more than once, the ids of its parents are added, nearest first, until
   one node is left: `#left #amount`. *Stable.*
2. **A text that labels it**: its field label (a `Label` whose `labelFor` is the node), its accessible text, its
   prompt text: `"Weight"`. *Language.*
3. **Its role and its text**: `button "Save"`, `checkbox "Fresh"`. *Language.*
4. **Its index among its role**, inside its innermost tab if it has one: `list 1 in "Data"`. *Fragile.*

For 2 and 3, when the name alone finds several nodes, the titles the node is inside are tried, innermost first:
`button "Save" in "Data"`. A title is a tab's text or the window's title.

Each name carries its stability (`STABLE`, `LANGUAGE`, `FRAGILE`) and why, in words: `by its role and text; an id
would make it stable`. The recorder shows these, so an app knows where an id is worth adding.

## Matching

| Target | Matches a node when |
|---|---|
| `#a #b` | its id is `b`, and a node above it in the app's tree has the id `a` (not necessarily its parent) |
| `"T"` | `T` is its field label, accessible text or prompt text, or its own text unless it is a label or a text (whose text is what it says, not its name) |
| `role "T"` | its role is `role`, and `T` is its own text or labels it |
| `role N` | it is the Nth node of `role`, in reading order |
| `... in "T"` | it is inside a tab or a window titled `T` (and the index counts only there) |

A role is the node's accessible role as a word (`button`, `checkbox`, `field`, `combo`, `list`, `table`...); a `Label`
is `label`. Words for roles are in `SceneIndex.ROLES`.

## When nothing is found

`Found.reason()` says which of the two it is: nothing has the name (with up to five names in the scene that came
closest by edit distance: `close: button "Save" in "Form"`), or several nodes do (and a title or an id would tell them
apart). Both are for people and agents alike: a failing step can say what it meant and what is there.

## Not yet

- Menu items, which are not nodes: phase 3 names them by their path (`menu "File › Open…"`).
- Windows beyond one scene: the player keeps the windows it has seen (phase 4).
- Adapters (`ServiceLoader`) for a library's composite controls: phase 6.
