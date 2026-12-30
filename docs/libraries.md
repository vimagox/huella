# Component libraries

Huella knows every standard JavaFX control. A library's composite controls (a tree picker, a breadcrumb, a segmented
control) are made of standard parts, and recording those parts would say the wrong thing: a click on a cell, not a
pick. An adapter tells Huella what such a control is, how a person's action on it is written, and how to play it back.

## Ladrillo

[Ladrillo](https://vimagox.dev/ladrillo/)'s components come with an adapter of their own:

```kotlin
dependencies {
    implementation("co.vimagox.ladrillo:ladrillo:0.1.0")
    implementation("co.vimagox.huella:huella:0.1.0")
    implementation("co.vimagox.huella:huella-ladrillo:0.1.0")
}
```

On the class path, it is found by itself:

| Component | Role | Steps |
|---|---|---|
| `LadTreePicker` | `picker` | `choose T path "Fruit › Pears"` |
| `LadColumnBrowser` | `columns` | `choose T path "a › b"`, with `commit enter` when the person chose the item |
| `LadSegmentedControl` | `segments` | `choose T "kg"`; an item behind a menu segment as `"More › oz"` |
| `LadBreadcrumb` | `breadcrumb` | `choose T "Food"` |
| `LadSidebar` | `sidebar` | `open T`, `close T` |
| `LadSpinner` | `spinner` | `set T to "7"` |
| `LadPasswordField` | `password` | `set T to ${secret1}`: never recorded |
| `LadComboBox`, `LadTextField` | as the standard ones | `choose`, `set`, through the field's own commit |

Ladrillo's fields take a value through their own commit, so a replay is a real pick that the field's checks see. A
field while pending, a sidebar while it moves: a step waits. A node whose property `ladrillo.sensitive` is true is
never recorded.

## Write an adapter

An adapter implements `co.vimagox.huella.Adapter`, and is found with `ServiceLoader`: a file
`META-INF/services/co.vimagox.huella.Adapter` that names the class. Every method has a default meaning "not mine", so
an adapter answers only for its own controls.

```java
public final class RatingAdapter implements Adapter {

    @Override
    public String role(Node node) {
        return node instanceof Rating ? "rating" : null;
    }

    @Override
    public List<Node> children(Node node) {
        // one target: its stars are never named on their own
        return node instanceof Rating ? Collections.<Node>emptyList() : null;
    }

    @Override
    public boolean record(Node node, Recording recording) {
        if (!(node instanceof Rating)) {
            return false;
        }
        Rating rating = (Rating) node;
        ChangeListener<Number> listener = (o, was, now) -> {
            Target target = recording.target(rating);
            if (target != null && recording.byPerson(rating)) {
                recording.record(Step.set(target, String.valueOf(now.intValue())), rating);
            }
        };
        rating.valueProperty().addListener(listener);
        recording.onStop(() -> rating.valueProperty().removeListener(listener));
        return true;
    }

    @Override
    public boolean act(Step step, Node node) {
        if (!(node instanceof Rating) || step.kind() != Step.Kind.SET) {
            return false;
        }
        ((Rating) node).setValue(Integer.parseInt(step.value()));
        return true;
    }

    @Override
    public String shown(Node node) {
        return node instanceof Rating ? String.valueOf(((Rating) node).getValue()) : null;
    }
}
```

| Method | For |
|---|---|
| `role(node)` | the role word a target is named by; a node with a role is a target |
| `text(node)` | the text that goes with the role, as `"Save"` in `button "Save"` |
| `children(node)` | the app's own nodes inside; empty when the control is one target |
| `isSecret(node)` | never recorded |
| `isBusy(node)` | replay waits, as for `:pending` |
| `record(node, recording)` | records what the person does on the node, through `recording` |
| `act(step, node)` | plays a step as the person would; throws `IllegalArgumentException` with the reason when it cannot |
| `shown(node)` | what `expect ... shows` compares |

`record` is asked once per node, the first time the person reaches it, and the recorder records nothing of its own
inside a node an adapter records. `Recording.byPerson` tells the person's changes from the app's, and
`Recording.value` writes a secret or a hidden text as a variable. `act` runs after the target was found, waited for
and focused; returning false lets the standard way act.

The adapter belongs to its library, or to a module beside it, as `huella-ladrillo` does. Huella's core knows only
JavaFX, and no component library depends on Huella.
