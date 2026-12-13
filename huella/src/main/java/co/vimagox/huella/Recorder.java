package co.vimagox.huella;

import co.vimagox.huella.format.Templates;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.scene.AccessibleRole;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.control.Control;
import javafx.scene.control.DatePicker;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.PasswordField;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.SplitMenuButton;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Toggle;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.stage.PopupWindow;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Writes down what a person does in the windows it is attached to, as steps: actions on named targets, never raw
 * input. A text is recorded when it is committed, a slider when it is released, a selection once. A secret (a
 * password field, a node with the accessible role {@code PASSWORD_FIELD}, any node inside one whose property
 * {@value #SENSITIVE} is true) is never recorded: its step holds a variable ({@code ${secret1}}) instead. Only changes
 * the person made are recorded, not the ones the app makes in code: a change counts when its control has the focus or
 * has just had the person's input.
 *
 * <p>Use it on the UI thread. Windows the app opens later (dialogs) are followed on JavaFX 9 and later; on JavaFX 8
 * attach them too.
 */
public final class Recorder {

    /** The node property that marks a node, and all inside it, as never to be recorded. */
    public static final String SENSITIVE = "huella.sensitive";

    /**
     * The node property that, on a window's root, keeps the window out of recordings and replays: a tool's own window,
     * such as the recording bar.
     */
    public static final String IGNORED = "huella.ignored";

    /** How long input counts as the cause of a change that follows it, in nanoseconds. */
    private static final long INPUT_WINDOW = 500_000_000L;

    private final boolean hideText;
    private final ObservableList<Step> steps = FXCollections.observableArrayList();
    private final ObservableList<Step> readOnlySteps = FXCollections.unmodifiableObservableList(steps);
    private final Map<Window, Watch> watches = new LinkedHashMap<>();
    private final Map<String, String> hidden = new LinkedHashMap<>();
    private final Map<Target, String> secrets = new LinkedHashMap<>();
    private final Set<String> warnings = new LinkedHashSet<>();
    private final Map<Object, Boolean> installed = new IdentityHashMap<>();
    /** The nodes an adapter records: nothing in them is recorded here. */
    private final Map<Node, Boolean> adapted = new IdentityHashMap<>();
    private final Adapter.Recording recording = new AdapterRecording();
    private final List<Runnable> uninstall = new ArrayList<>();
    private Window main;
    private Object windowsListener;
    private long changes;
    private Node lastInput;
    private long lastInputTime;
    private TextInputControl editing;
    private String editingBaseline;

    private Recorder(boolean hideText) {
        this.hideText = hideText;
    }

    /** A recorder that keeps the text a person types in the steps. */
    public static Recorder create() {
        return new Recorder(false);
    }

    /**
     * A recorder for a bug report: each committed text is written as a variable ({@code ${text1}}), its value kept
     * apart in {@link #hiddenValues()}, so the person chooses what to share.
     */
    public static Recorder hidingText() {
        return new Recorder(true);
    }

    // ---------------------------------------------------------------- the API

    /** Records what happens in {@code window} from now on. The first window attached is the main one. */
    public Recorder attach(Window window) {
        Objects.requireNonNull(window, "window");
        if (watches.containsKey(window)) {
            return this;
        }
        if (main == null) {
            main = window;
            followNewWindows();
        }
        watches.put(window, new Watch(window));
        return this;
    }

    /** Stops recording {@code window}. */
    public Recorder detach(Window window) {
        commitText();
        Watch w = watches.remove(window);
        if (w != null) {
            w.remove();
        }
        return this;
    }

    /** Stops recording every window. The steps stay. */
    public void stop() {
        commitText();
        for (Watch w : new ArrayList<>(watches.values())) {
            w.remove();
        }
        watches.clear();
        for (Runnable r : uninstall) {
            r.run();
        }
        uninstall.clear();
        installed.clear();
        adapted.clear();
        unfollowNewWindows();
        main = null;
    }

    /** The steps so far, as they grow: what a recording bar shows. */
    public ObservableList<Step> steps() {
        return readOnlySteps;
    }

    /** Forgets the steps so far, and the values kept apart. */
    public void clear() {
        steps.clear();
        hidden.clear();
        secrets.clear();
        warnings.clear();
    }

    /** The script so far, without the hidden values: their variables have no default. */
    public Script script() {
        return script(Collections.<String>emptySet());
    }

    /** The script so far, with the hidden values of the variables in {@code shared} as their defaults. */
    public Script script(Set<String> shared) {
        commitText();
        Script.Builder b = Script.builder();
        String language = java.util.Locale.getDefault().toLanguageTag();
        if (!language.isEmpty() && !"und".equals(language)) {
            b.language(language);
        }
        for (Map.Entry<String, String> e : hidden.entrySet()) {
            if (shared.contains(e.getKey())) {
                b.variable(e.getKey(), e.getValue());
            }
        }
        return b.steps(steps).build();
    }

    /** The values of the texts written as variables when hiding text: name to value. Secrets are never here. */
    public Map<String, String> hiddenValues() {
        return Collections.unmodifiableMap(hidden);
    }

    /**
     * The names that are not stable, each once, with why: where an id would make a recording survive a new language
     * or a new layout.
     */
    public List<String> warnings() {
        return new ArrayList<>(warnings);
    }

    // ---------------------------------------------------------------- recording

    private void record(Step step, Node source) {
        if (source != null && !(step.kind() == Step.Kind.SET && source == editing)) {
            commitText();
        }
        Step last = steps.isEmpty() ? null : steps.get(steps.size() - 1);
        changes++;
        if (last != null && coalesces(last, step)) {
            steps.set(steps.size() - 1, step);
        } else {
            steps.add(step);
        }
    }

    // A value changed again on the same target, with nothing between: only the last one counts.
    private static boolean coalesces(Step last, Step step) {
        if (last.kind() != step.kind() || !Objects.equals(last.target(), step.target())) {
            return false;
        }
        switch (step.kind()) {
            case SET:
            case SLIDE:
            case CHOOSE:
            case SELECT:
                return true;
            default:
                return false;
        }
    }

    // The name of the target a node is or is inside, in its window; null when none (no scene).
    private Target name(Node node) {
        Scene scene = node.getScene();
        if (scene == null) {
            return null;
        }
        SceneIndex index = new SceneIndex(scene);
        Node n = node;
        while (n != null && !index.byNode.containsKey(n)) {
            n = n.getParent();
        }
        if (n == null) {
            return null;
        }
        Targets.Name name = Targets.name(n);
        if (name.stability() != Targets.Stability.STABLE) {
            warnings.add(name.target() + ": " + name.why());
        }
        Target t = name.target();
        Window w = scene.getWindow();
        if (w != main && t.within() == null && w instanceof Stage && ((Stage) w).getTitle() != null) {
            t = t.in(((Stage) w).getTitle());
        }
        return t;
    }

    private boolean isSecret(Node node) {
        if (node instanceof PasswordField || node.getAccessibleRole() == AccessibleRole.PASSWORD_FIELD) {
            return true;
        }
        for (Node n = node; n != null; n = n.getParent()) {
            Object mark = n.getProperties().get(SENSITIVE);
            if (Boolean.TRUE.equals(mark) || "true".equals(mark) || Adapters.isSecret(n)) {
                return true;
            }
        }
        return false;
    }

    // Whether an adapter records this node or one it is inside.
    private boolean isAdapted(Node node) {
        for (Node n = node; n != null; n = n.getParent()) {
            if (adapted.containsKey(n)) {
                return true;
            }
        }
        return false;
    }

    // What a value from this node is written as: a secret's variable, a hidden text's variable, or itself.
    private String value(Node node, Target target, String value, boolean freeText) {
        if (isSecret(node)) {
            String name = secrets.get(target);
            if (name == null) {
                name = "secret" + (secrets.size() + 1);
                secrets.put(target, name);
            }
            return Templates.variable(name);
        }
        String literal = value.replace("${", "$${");
        if (hideText && freeText && !value.isEmpty()) {
            String name = "text" + (hidden.size() + 1);
            hidden.put(name, value);
            return Templates.variable(name);
        }
        return literal;
    }

    // Whether the person caused a change on this control: it has the focus, or their input just went to it.
    private boolean byPerson(Node control) {
        if (control.isFocused()) {
            return true;
        }
        Node focused = control.getScene() == null ? null : control.getScene().getFocusOwner();
        for (Node n = focused; n != null; n = n.getParent()) {
            if (n == control) {
                return true;
            }
        }
        if (lastInput == null || System.nanoTime() - lastInputTime > INPUT_WINDOW) {
            return false;
        }
        for (Node n = lastInput; n != null; n = n.getParent()) {
            if (n == control) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- text

    private void startEditing(Node node) {
        if (node instanceof TextInputControl && isFreeText(node) && !isAdapted(node)) {
            editing = (TextInputControl) node;
            editingBaseline = editing.getText();
        } else {
            editing = null;
        }
    }

    // A text field or area of its own, not the editor inside a combo box, a spinner or a date picker.
    private static boolean isFreeText(Node node) {
        for (Node p = node.getParent(); p != null; p = p.getParent()) {
            if (p instanceof ComboBoxBase || p instanceof Spinner) {
                return false;
            }
        }
        return true;
    }

    private void commitText() {
        commitText(false);
    }

    // Enter commits even an unchanged text: the app's action ran, and replay must run it too.
    private void commitText(boolean enter) {
        TextInputControl field = editing;
        if (field == null) {
            return;
        }
        String text = field.getText() == null ? "" : field.getText();
        if (!enter && text.equals(editingBaseline == null ? "" : editingBaseline)) {
            return;
        }
        editingBaseline = text;
        Target t = name(field);
        if (t != null) {
            Step step = Step.set(t, value(field, t, text, true));
            record(enter ? step.with("commit", "enter") : step, field);
        }
    }

    // ---------------------------------------------------------------- actions

    private void onAction(ActionEvent e) {
        if (!(e.getTarget() instanceof Node)) {
            return;
        }
        Node node = (Node) e.getTarget();
        if (isAdapted(node)) {
            return;
        }
        if (node instanceof TextField && node == editing) {
            commitText(true);
        } else if (node instanceof CheckBox || node instanceof Toggle) {
            Target t = name(node);
            if (t != null) {
                boolean on = node instanceof CheckBox ? ((CheckBox) node).isSelected() : ((Toggle) node).isSelected();
                record(Step.toggle(t, on), node);
            }
        } else if (node instanceof MenuButton && !(node instanceof SplitMenuButton)) {
            return;
        } else if (node instanceof ButtonBase) {
            Target t = name(node);
            if (t != null) {
                record(Step.press(t), node);
            }
        } else if (node instanceof ComboBoxBase && byPerson(node)) {
            Target t = name(node);
            if (t == null) {
                return;
            }
            if (node instanceof ComboBox) {
                ComboBox<?> combo = (ComboBox<?>) node;
                String text = text(combo, combo.getValue());
                record(Step.choose(t, value(node, t, text, combo.isEditable())), node);
            } else if (node instanceof DatePicker) {
                DatePicker picker = (DatePicker) node;
                String text = picker.getValue() == null ? "" : picker.getConverter().toString(picker.getValue());
                record(Step.set(t, value(node, t, text, false)), node);
            } else if (node instanceof ColorPicker) {
                record(Step.set(t, value(node, t, web(((ColorPicker) node).getValue()), false)), node);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static String text(ComboBox<?> combo, Object value) {
        if (value == null) {
            return "";
        }
        javafx.util.StringConverter<Object> converter = (javafx.util.StringConverter<Object>) combo.getConverter();
        return converter != null ? converter.toString(value) : String.valueOf(value);
    }

    private static String web(Color c) {
        if (c == null) {
            return "";
        }
        return String.format(java.util.Locale.ROOT, "#%02x%02x%02x", Math.round(c.getRed() * 255),
                Math.round(c.getGreen() * 255), Math.round(c.getBlue() * 255));
    }

    private void onMenuAction(MenuItem item) {
        if (item instanceof Menu) {
            return;
        }
        List<String> path = new ArrayList<>();
        for (MenuItem m = item; m != null; m = m.getParentMenu()) {
            path.add(0, menuText(m));
            if (m.getParentMenu() == null && m.getParentPopup() != null
                    && m.getParentPopup().getOwnerNode() instanceof MenuButton) {
                path.add(0, menuText((MenuButton) m.getParentPopup().getOwnerNode()));
            }
        }
        StringBuilder b = new StringBuilder();
        for (String p : path) {
            b.append(b.length() == 0 ? "" : Step.PATH_SEPARATOR).append(p);
        }
        record(Step.press(Target.role("menu", b.toString().replace("${", "$${"))), lastInput);
    }

    private static String menuText(MenuItem item) {
        String text = item.getText() == null ? "" : item.getText();
        return item.isMnemonicParsing() ? text.replaceAll("_(.)", "$1") : text;
    }

    private static String menuText(Labeled labeled) {
        String text = labeled.getText() == null ? "" : labeled.getText();
        return labeled.isMnemonicParsing() ? text.replaceAll("_(.)", "$1") : text;
    }

    // ---------------------------------------------------------------- keys

    private void onKeyPressed(KeyEvent e) {
        final String keys = shortcut(e);
        if (keys == null) {
            return;
        }
        final Node owner = e.getTarget() instanceof Node ? (Node) e.getTarget() : null;
        final long before = changes;
        // After the key has done its work: recorded only if no control turned it into a step.
        Platform.runLater(() -> {
            if (changes != before) {
                return;
            }
            Target on = owner == null || owner.getScene() == null ? null : name(owner);
            if (on != null && owner == owner.getScene().getRoot()) {
                on = null;
            }
            record(Step.key(keys, on), owner);
        });
    }

    // A key that may be a shortcut, as KeyCombination writes it ("Shortcut+S"); null for typing and moving.
    private static String shortcut(KeyEvent e) {
        KeyCode code = e.getCode();
        if (code == null || code.isModifierKey() || code == KeyCode.UNDEFINED) {
            return null;
        }
        boolean modified = e.isShortcutDown() || e.isControlDown() || e.isAltDown() || e.isMetaDown();
        boolean inText = e.getTarget() instanceof TextInputControl;
        if (!modified) {
            if (code.isFunctionKey() || code == KeyCode.ESCAPE || code == KeyCode.DELETE && !inText) {
                return combination(e, code);
            }
            return null;
        }
        if (inText && e.isShortcutDown() && !e.isAltDown()) {
            switch (code) {
                case A: case C: case V: case X: case Z: case Y:
                case LEFT: case RIGHT: case UP: case DOWN: case HOME: case END: case BACK_SPACE: case DELETE:
                    return null;
                default:
                    break;
            }
        }
        return combination(e, code);
    }

    private static String combination(KeyEvent e, KeyCode code) {
        List<KeyCombination.Modifier> mods = new ArrayList<>();
        if (e.isShortcutDown()) {
            mods.add(KeyCombination.SHORTCUT_DOWN);
        }
        if (e.isControlDown() && !isShortcut(KeyCode.CONTROL)) {
            mods.add(KeyCombination.CONTROL_DOWN);
        }
        if (e.isMetaDown() && !isShortcut(KeyCode.META)) {
            mods.add(KeyCombination.META_DOWN);
        }
        if (e.isAltDown()) {
            mods.add(KeyCombination.ALT_DOWN);
        }
        if (e.isShiftDown()) {
            mods.add(KeyCombination.SHIFT_DOWN);
        }
        return new KeyCodeCombination(code, mods.toArray(new KeyCombination.Modifier[0])).getName();
    }

    // Whether this modifier is the platform's shortcut key (Meta on macOS, Control elsewhere).
    private static boolean isShortcut(KeyCode modifier) {
        boolean mac = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("mac");
        return mac ? modifier == KeyCode.META : modifier == KeyCode.CONTROL;
    }

    // ---------------------------------------------------------------- controls that change without an action

    // Listeners on a control, put on the first time the person's input reaches it; taken off by stop().
    // An adapter is asked first, from the top down: what it records, nothing inside is recorded here.
    private void install(Node input) {
        List<Node> chain = new ArrayList<>();
        for (Node n = input; n != null; n = n.getParent()) {
            chain.add(0, n);
        }
        boolean inAdapted = false;
        for (Node n : chain) {
            if (adapted.containsKey(n)) {
                inAdapted = true;
            }
            if (installed.containsKey(n)) {
                continue;
            }
            installed.put(n, Boolean.TRUE);
            if (inAdapted) {
                continue;
            }
            if (Adapters.record(n, recording)) {
                adapted.put(n, Boolean.TRUE);
                inAdapted = true;
            } else if (n instanceof Control) {
                installOn((Control) n);
            }
        }
    }

    /** What the adapters record through: this recorder's naming, values and steps. */
    private final class AdapterRecording implements Adapter.Recording {
        @Override
        public boolean byPerson(Node node) {
            return Recorder.this.byPerson(node);
        }

        @Override
        public Target target(Node node) {
            return name(node);
        }

        @Override
        public String value(Node node, Target target, String text, boolean freeText) {
            return Recorder.this.value(node, target, text, freeText);
        }

        @Override
        public void record(Step step, Node source) {
            Recorder.this.record(step, source);
        }

        @Override
        public void onStop(Runnable undo) {
            uninstall.add(undo);
        }
    }

    private <T> void listen(ObservableValue<T> value, ChangeListener<? super T> listener) {
        value.addListener(listener);
        uninstall.add(() -> value.removeListener(listener));
    }

    private <T> void listen(ObservableList<T> list, ListChangeListener<? super T> listener) {
        list.addListener(listener);
        uninstall.add(() -> list.removeListener(listener));
    }

    private void installOn(Control control) {
        if (control instanceof Slider) {
            Slider slider = (Slider) control;
            listen(slider.valueChangingProperty(), (o, was, now) -> {
                if (!now) {
                    slid(slider);
                }
            });
            listen(slider.valueProperty(), (o, was, now) -> {
                if (!slider.isValueChanging() && byPerson(slider)) {
                    slid(slider);
                }
            });
        } else if (control instanceof ChoiceBox) {
            ChoiceBox<?> choice = (ChoiceBox<?>) control;
            listen(choice.valueProperty(), (o, was, now) -> {
                if (byPerson(choice)) {
                    Target t = name(choice);
                    if (t != null) {
                        record(Step.choose(t, value(choice, t, choiceText(choice, now), false)), choice);
                    }
                }
            });
        } else if (control instanceof Spinner) {
            Spinner<?> spinner = (Spinner<?>) control;
            listen(spinner.valueProperty(), (o, was, now) -> {
                if (byPerson(spinner)) {
                    Target t = name(spinner);
                    if (t != null) {
                        record(Step.set(t, value(spinner, t, spinnerText(spinner, now), false)), spinner);
                    }
                }
            });
        } else if (control instanceof TabPane) {
            TabPane tabs = (TabPane) control;
            listen(tabs.getSelectionModel().selectedItemProperty(), (o, was, now) -> {
                if (now != null && byPerson(tabs)) {
                    Target t = name(tabs);
                    if (t != null) {
                        record(Step.choose(t, value(tabs, t, tabText(now), false)), tabs);
                    }
                }
            });
        } else if (control instanceof ListView) {
            ListView<?> list = (ListView<?>) control;
            listen(list.getSelectionModel().getSelectedItems(), (ListChangeListener<Object>) c -> {
                if (byPerson(list)) {
                    listSelected(list);
                }
            });
        } else if (control instanceof TableView) {
            TableView<?> table = (TableView<?>) control;
            listen(table.getSelectionModel().getSelectedItems(), (ListChangeListener<Object>) c -> {
                if (byPerson(table)) {
                    tableSelected(table);
                }
            });
        } else if (control instanceof TreeView) {
            TreeView<?> tree = (TreeView<?>) control;
            listen(tree.getSelectionModel().selectedItemProperty(), (o, was, now) -> {
                if (now != null && byPerson(tree)) {
                    treeSelected(tree, now);
                }
            });
        }
    }

    private void slid(Slider slider) {
        Target t = name(slider);
        if (t != null) {
            String v = BigDecimal.valueOf(slider.getValue()).setScale(2, BigDecimal.ROUND_HALF_UP)
                    .stripTrailingZeros().toPlainString();
            record(Step.slide(t, value(slider, t, v, false)), slider);
        }
    }

    @SuppressWarnings("unchecked")
    private static String choiceText(ChoiceBox<?> choice, Object value) {
        if (value == null) {
            return "";
        }
        javafx.util.StringConverter<Object> c = (javafx.util.StringConverter<Object>) choice.getConverter();
        return c != null ? c.toString(value) : String.valueOf(value);
    }

    @SuppressWarnings("unchecked")
    private static String spinnerText(Spinner<?> spinner, Object value) {
        if (spinner.getValueFactory() != null && spinner.getValueFactory().getConverter() != null) {
            return ((javafx.util.StringConverter<Object>) spinner.getValueFactory().getConverter()).toString(value);
        }
        return String.valueOf(value);
    }

    private static String tabText(Tab tab) {
        return tab.getText() == null ? "" : tab.getText();
    }

    private void listSelected(ListView<?> list) {
        Target t = name(list);
        if (t == null) {
            return;
        }
        List<?> items = list.getSelectionModel().getSelectedItems();
        if (list.getSelectionModel().getSelectionMode() == SelectionMode.SINGLE) {
            if (!items.isEmpty() && items.get(0) != null) {
                record(Step.choose(t, value(list, t, String.valueOf(items.get(0)), false)), list);
            }
            return;
        }
        record(Step.select(t, rows(list, t, items, null)), list);
    }

    private void tableSelected(TableView<?> table) {
        Target t = name(table);
        if (t != null) {
            TableColumn<?, ?> key = table.getVisibleLeafColumns().isEmpty() ? null
                    : table.getVisibleLeafColumns().get(0);
            record(Step.select(t, rows(table, t, table.getSelectionModel().getSelectedItems(), key)), table);
        }
    }

    // The keys of the selected rows: their first column's text, or the item itself.
    @SuppressWarnings("unchecked")
    private String[] rows(Node node, Target t, List<?> items, TableColumn<?, ?> key) {
        List<String> rows = new ArrayList<>();
        for (Object item : items) {
            if (item == null) {
                continue;
            }
            Object cell = key == null ? item : ((TableColumn<Object, ?>) key).getCellData(item);
            rows.add(value(node, t, String.valueOf(cell), false));
        }
        return rows.toArray(new String[0]);
    }

    private void treeSelected(TreeView<?> tree, TreeItem<?> item) {
        Target t = name(tree);
        if (t == null) {
            return;
        }
        List<String> path = new ArrayList<>();
        for (TreeItem<?> i = item; i != null; i = i.getParent()) {
            if (i.getParent() == null && !tree.isShowRoot()) {
                break;
            }
            path.add(0, value(tree, t, String.valueOf(i.getValue()), false));
        }
        record(Step.choosePath(t, path.toArray(new String[0])), tree);
    }

    // ---------------------------------------------------------------- menus

    private void installMenus(Node node) {
        if (node instanceof MenuBar) {
            MenuBar bar = (MenuBar) node;
            for (Menu m : bar.getMenus()) {
                installMenu(m);
            }
            listen(bar.getMenus(), (ListChangeListener<Menu>) c -> {
                for (Menu m : bar.getMenus()) {
                    installMenu(m);
                }
            });
        } else if (node instanceof MenuButton) {
            MenuButton button = (MenuButton) node;
            for (MenuItem m : button.getItems()) {
                installMenu(m);
            }
            listen(button.getItems(), (ListChangeListener<MenuItem>) c -> {
                for (MenuItem m : button.getItems()) {
                    installMenu(m);
                }
            });
        }
        for (Node child : SceneIndex.children(node)) {
            installMenus(child);
        }
    }

    private void installMenu(MenuItem item) {
        if (installed.containsKey(item)) {
            return;
        }
        installed.put(item, Boolean.TRUE);
        if (item instanceof Menu) {
            Menu menu = (Menu) item;
            for (MenuItem m : menu.getItems()) {
                installMenu(m);
            }
            listen(menu.getItems(), (ListChangeListener<MenuItem>) c -> {
                for (MenuItem m : menu.getItems()) {
                    installMenu(m);
                }
            });
        } else {
            EventHandler<ActionEvent> handler = e -> onMenuAction(item);
            item.addEventHandler(ActionEvent.ACTION, handler);
            uninstall.add(() -> item.removeEventHandler(ActionEvent.ACTION, handler));
        }
    }

    // ---------------------------------------------------------------- windows

    /** What is put on one window, and taken off again. */
    private final class Watch {
        final Window window;
        final List<Runnable> remove = new ArrayList<>();
        Scene scene;

        Watch(Window window) {
            this.window = window;
            ChangeListener<Scene> sceneChanged = (o, was, now) -> watch(now);
            window.sceneProperty().addListener(sceneChanged);
            remove.add(() -> window.sceneProperty().removeListener(sceneChanged));
            EventHandler<WindowEvent> hidden = e -> closed(window);
            window.addEventHandler(WindowEvent.WINDOW_HIDDEN, hidden);
            remove.add(() -> window.removeEventHandler(WindowEvent.WINDOW_HIDDEN, hidden));
            watch(window.getScene());
        }

        private final EventHandler<ActionEvent> action = Recorder.this::onAction;
        private final EventHandler<MouseEvent> mouse = e -> {
            if (e.getEventType() == MouseEvent.MOUSE_PRESSED && e.getTarget() instanceof Node) {
                input((Node) e.getTarget());
            }
        };
        private final EventHandler<KeyEvent> key = e -> {
            if (e.getTarget() instanceof Node) {
                input((Node) e.getTarget());
            }
            onKeyPressed(e);
        };
        private final ChangeListener<Node> focus = (o, was, now) -> {
            if (was != null && was == editing) {
                commitText();
                editing = null;
            }
            if (now != null) {
                install(now);
                startEditing(now);
            }
        };

        private void watch(Scene now) {
            if (scene != null) {
                scene.removeEventFilter(ActionEvent.ACTION, action);
                scene.removeEventFilter(MouseEvent.MOUSE_PRESSED, mouse);
                scene.removeEventFilter(KeyEvent.KEY_PRESSED, key);
                scene.focusOwnerProperty().removeListener(focus);
            }
            scene = now;
            if (now == null) {
                return;
            }
            now.addEventFilter(ActionEvent.ACTION, action);
            now.addEventFilter(MouseEvent.MOUSE_PRESSED, mouse);
            now.addEventFilter(KeyEvent.KEY_PRESSED, key);
            now.focusOwnerProperty().addListener(focus);
            if (now.getRoot() != null) {
                installMenus(now.getRoot());
            }
            if (now.getFocusOwner() != null) {
                install(now.getFocusOwner());
                startEditing(now.getFocusOwner());
            }
        }

        void remove() {
            watch(null);
            for (Runnable r : remove) {
                r.run();
            }
        }
    }

    private void input(Node target) {
        lastInput = target;
        lastInputTime = System.nanoTime();
        install(target);
    }

    // A window other than the main one closed: recorded unless a press inside it just closed it.
    private void closed(Window window) {
        if (window == main) {
            return;
        }
        Target t = windowTarget(window);
        Step last = steps.isEmpty() ? null : steps.get(steps.size() - 1);
        boolean byPress = last != null && last.kind() == Step.Kind.PRESS && last.target() != null
                && t != null && t.text().equals(last.target().within());
        if (t != null && !byPress) {
            record(Step.close(t), null);
        }
        detach(window);
    }

    private void opened(Window window) {
        if (!(window instanceof Stage) || watches.containsKey(window) || Windows.ignored(window)) {
            return;
        }
        Target t = windowTarget(window);
        if (t != null) {
            record(Step.open(t), null);
        }
        attach(window);
    }

    private static Target windowTarget(Window window) {
        if (!(window instanceof Stage) || ((Stage) window).getTitle() == null) {
            return null;
        }
        Stage stage = (Stage) window;
        boolean dialog = stage.getScene() != null && stage.getScene().getRoot() instanceof DialogPane
                || stage.getModality() != javafx.stage.Modality.NONE;
        return Target.role(dialog ? "dialog" : "window", stage.getTitle().replace("${", "$${"));
    }

    // On JavaFX 8 there is no list of windows: new ones must be attached.
    private void followNewWindows() {
        ObservableList<Window> windows = Windows.all();
        if (windows == null) {
            return;
        }
        ListChangeListener<Window> listener = c -> {
            while (c.next()) {
                for (Window w : c.getAddedSubList()) {
                    if (!(w instanceof PopupWindow)) {
                        opened(w);
                    }
                }
            }
        };
        windows.addListener(listener);
        windowsListener = new Object[]{windows, listener};
    }

    @SuppressWarnings("unchecked")
    private void unfollowNewWindows() {
        if (windowsListener != null) {
            Object[] pair = (Object[]) windowsListener;
            ((ObservableList<Window>) pair[0]).removeListener((ListChangeListener<Window>) pair[1]);
            windowsListener = null;
        }
    }

    /** Whether new windows are followed (JavaFX 9 and later). */
    public static boolean followsNewWindows() {
        return Windows.all() != null;
    }
}
