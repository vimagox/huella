package co.vimagox.huella.ladrillo;

import co.vimagox.huella.Adapter;
import co.vimagox.huella.Step;
import co.vimagox.huella.Target;
import co.vimagox.ladrillo.field.LadComboBox;
import co.vimagox.ladrillo.field.LadField;
import co.vimagox.ladrillo.field.LadPasswordField;
import co.vimagox.ladrillo.field.LadSegmentedControl;
import co.vimagox.ladrillo.field.LadSpinner;
import co.vimagox.ladrillo.field.LadTextField;
import co.vimagox.ladrillo.field.LadTreePicker;
import co.vimagox.ladrillo.field.Message;
import co.vimagox.ladrillo.nav.LadBreadcrumb;
import co.vimagox.ladrillo.nav.LadViewStack;
import co.vimagox.ladrillo.pane.LadSidebar;
import co.vimagox.ladrillo.pane.LadSidebarToggle;
import co.vimagox.ladrillo.tree.LadColumnBrowser;
import co.vimagox.ladrillo.tree.TreeSource;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.event.Event;
import javafx.event.EventHandler;
import javafx.event.EventType;
import javafx.scene.Node;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.stage.PopupWindow;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Huella's steps for Ladrillo's components. A composite component is one target, named by its id or its label, never
 * by its parts:
 *
 * <ul>
 *   <li>a tree picker ({@code picker}) and a column browser ({@code columns}): {@code choose T path "a › b › c"}; a
 *       browser's item chosen with Enter or a double click adds {@code commit enter};</li>
 *   <li>a segmented control ({@code segments}): {@code choose T "word"}, an item behind a menu segment included;</li>
 *   <li>a breadcrumb ({@code breadcrumb}): {@code choose T "step"}, a click on that step;</li>
 *   <li>a sidebar ({@code sidebar}): {@code open T} and {@code close T}, from its toggle;</li>
 *   <li>a spinner ({@code spinner}) and a password field ({@code password}): {@code set T to "..."};</li>
 *   <li>every field is set and committed through its own commit, so a commit handler (a submission) takes it, and a
 *       step waits while the field is pending; a step waits while a sidebar or a view stack moves;</li>
 *   <li>a node marked {@value LadPasswordField#SENSITIVE} is never recorded.</li>
 * </ul>
 */
public final class LadrilloAdapter implements Adapter {

    private static final Pattern PATH = Pattern.compile(Pattern.quote(Step.PATH_SEPARATOR));

    // ---------------------------------------------------------------- naming

    @Override
    public String role(Node node) {
        if (node instanceof LadTreePicker) {
            return "picker";
        }
        if (node instanceof LadColumnBrowser) {
            return "columns";
        }
        if (node instanceof LadSegmentedControl) {
            return "segments";
        }
        if (node instanceof LadBreadcrumb) {
            return "breadcrumb";
        }
        if (node instanceof LadSidebar) {
            return "sidebar";
        }
        if (node instanceof LadSpinner) {
            return "spinner";
        }
        if (node instanceof LadPasswordField) {
            return "password";
        }
        return null;
    }

    @Override
    public List<Node> children(Node node) {
        if (node instanceof LadSidebar) {
            Node content = ((LadSidebar) node).getContent();
            return content == null ? Collections.<Node>emptyList() : Collections.singletonList(content);
        }
        if (node instanceof LadViewStack) {
            Node view = ((LadViewStack) node).getView();
            return view == null ? Collections.<Node>emptyList() : Collections.singletonList(view);
        }
        return role(node) != null ? Collections.<Node>emptyList() : null;
    }

    @Override
    public boolean isSecret(Node node) {
        Object mark = node.getProperties().get(LadPasswordField.SENSITIVE);
        return Boolean.TRUE.equals(mark) || "true".equals(mark);
    }

    @Override
    public boolean isBusy(Node node) {
        if (node instanceof LadField) {
            return ((LadField<?>) node).isPending();
        }
        if (node instanceof LadSidebar) {
            return ((LadSidebar) node).isMoving();
        }
        if (node instanceof LadViewStack) {
            return ((LadViewStack) node).isMoving();
        }
        return false;
    }

    @Override
    public String shown(Node node) {
        if (node instanceof LadColumnBrowser) {
            return join(labels(sourceOf((LadColumnBrowser<?>) node), ((LadColumnBrowser<?>) node).getPath()));
        }
        if (node instanceof LadSegmentedControl) {
            return chosenWord((LadSegmentedControl<?>) node);
        }
        if (node instanceof LadBreadcrumb) {
            return ((LadBreadcrumb<?>) node).pathText();
        }
        if (node instanceof LadSpinner) {
            return ((LadSpinner<?>) node).getEditor().getText();
        }
        if (node instanceof LadPasswordField) {
            return "";
        }
        return null;
    }

    // ---------------------------------------------------------------- recording

    @Override
    public boolean record(Node node, Recording rec) {
        if (node instanceof LadTreePicker) {
            recordPicker((LadTreePicker<?>) node, rec);
        } else if (node instanceof LadColumnBrowser) {
            recordBrowser((LadColumnBrowser<?>) node, rec);
        } else if (node instanceof LadSegmentedControl) {
            LadSegmentedControl<?> segments = (LadSegmentedControl<?>) node;
            on(segments, ActionEvent.ACTION, e -> {
                Target t = rec.target(segments);
                String word = chosenWord(segments);
                if (t != null && word != null && rec.byPerson(segments)) {
                    rec.record(Step.choose(t, rec.value(segments, t, word, false)), segments);
                }
            }, false, rec);
        } else if (node instanceof LadBreadcrumb) {
            LadBreadcrumb<?> crumbs = (LadBreadcrumb<?>) node;
            on(crumbs, ActionEvent.ACTION, e -> {
                if (e.getTarget() instanceof Hyperlink
                        && ((Hyperlink) e.getTarget()).getStyleClass().contains("lad-breadcrumb-step")) {
                    Target t = rec.target(crumbs);
                    if (t != null) {
                        String word = ((Hyperlink) e.getTarget()).getText();
                        rec.record(Step.choose(t, rec.value(crumbs, t, word, false)), crumbs);
                    }
                }
            }, true, rec);
        } else if (node instanceof LadSidebarToggle) {
            LadSidebarToggle toggle = (LadSidebarToggle) node;
            on(toggle, ActionEvent.ACTION, e -> sidebarToggled(toggle, rec), false, rec);
        } else if (node instanceof LadSpinner) {
            LadSpinner<?> spinner = (LadSpinner<?>) node;
            listen(spinner.valueProperty(), (o, was, now) -> {
                Target t = rec.target(spinner);
                if (t != null && rec.byPerson(spinner)) {
                    String text = convert(spinner.getConverter(), now);
                    rec.record(Step.set(t, rec.value(spinner, t, text, false)), spinner);
                }
            }, rec);
        } else if (node instanceof LadPasswordField) {
            LadPasswordField password = (LadPasswordField) node;
            listen(password.textProperty(), (o, was, now) -> {
                Target t = rec.target(password);
                if (t != null && rec.byPerson(password)) {
                    rec.record(Step.set(t, rec.value(password, t, now, false)), password);
                }
            }, rec);
            on(password, ActionEvent.ACTION, e -> {
                Target t = rec.target(password);
                if (t != null) {
                    rec.record(Step.set(t, rec.value(password, t, password.getText(), false))
                            .with("commit", "enter"), password);
                }
            }, true, rec);
        } else if (node instanceof LadComboBox) {
            LadComboBox<?> combo = (LadComboBox<?>) node;
            listen(combo.getSelectionModel().selectedItemProperty(), (o, was, now) -> {
                Target t = rec.target(combo);
                if (t != null && now != null && rec.byPerson(combo)) {
                    String text = convert(combo.getConverter(), now);
                    rec.record(Step.choose(t, rec.value(combo, t, text, false)), combo);
                }
            }, rec);
        } else {
            return false;
        }
        return true;
    }

    // A pick is the person's: the app sets a value, it does not pick. Each pick puts its leaf first in the recent ones.
    private void recordPicker(LadTreePicker<?> picker, Recording rec) {
        ListChangeListener<Object> picked = c -> {
            while (c.next()) {
                if (c.wasAdded() && !c.getAddedSubList().isEmpty()) {
                    Target t = rec.target(picker);
                    List<String> path = labels(sourceOf(picker), pathTo(sourceOf(picker), c.getAddedSubList().get(0)));
                    if (t != null && !path.isEmpty()) {
                        rec.record(Step.choosePath(t, values(picker, t, path, rec)), picker);
                    }
                    return;
                }
            }
        };
        @SuppressWarnings("unchecked")
        ObservableList<Object> recent = (ObservableList<Object>) picker.getRecent();
        recent.addListener(picked);
        rec.onStop(() -> recent.removeListener(picked));
    }

    private void recordBrowser(LadColumnBrowser<?> browser, Recording rec) {
        @SuppressWarnings("unchecked")
        ObservableList<Object> path = (ObservableList<Object>) browser.getPath();
        ListChangeListener<Object> moved = c -> {
            if (!path.isEmpty() && rec.byPerson(browser)) {
                recordPath(browser, rec, false);
            }
        };
        path.addListener(moved);
        rec.onStop(() -> path.removeListener(moved));
        // choosing: Enter or a double click on the item at the end of the path, seen once the browser has acted
        Runnable chosen = () -> Platform.runLater(() -> {
            if (!path.isEmpty() && Objects.equals(browser.getValue(), path.get(path.size() - 1))) {
                recordPath(browser, rec, true);
            }
        });
        on(browser, KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER) {
                chosen.run();
            }
        }, true, rec);
        on(browser, MouseEvent.MOUSE_CLICKED, e -> {
            if (e.getClickCount() == 2) {
                chosen.run();
            }
        }, true, rec);
    }

    private void recordPath(LadColumnBrowser<?> browser, Recording rec, boolean chosen) {
        Target t = rec.target(browser);
        List<String> labels = labels(sourceOf(browser), browser.getPath());
        if (t == null || labels.isEmpty()) {
            return;
        }
        Step step = Step.choosePath(t, values(browser, t, labels, rec));
        rec.record(chosen ? step.with("commit", "enter") : step, browser);
    }

    // The sidebar a toggle opened or shut: the one in its window now in the toggle's state; with two, the toggle.
    private void sidebarToggled(LadSidebarToggle toggle, Recording rec) {
        if (toggle.getScene() == null) {
            return;
        }
        List<LadSidebar> candidates = new ArrayList<>();
        for (Node n : toggle.getScene().getRoot().lookupAll(".lad-sidebar")) {
            if (n instanceof LadSidebar && ((LadSidebar) n).isOpen() == toggle.isSelected()) {
                candidates.add((LadSidebar) n);
            }
        }
        if (candidates.size() == 1) {
            Target t = rec.target(candidates.get(0));
            if (t != null) {
                rec.record(toggle.isSelected() ? Step.open(t) : Step.close(t), toggle);
                return;
            }
        }
        Target t = rec.target(toggle);
        if (t != null) {
            rec.record(Step.toggle(t, toggle.isSelected()), toggle);
        }
    }

    private static String[] values(Node node, Target t, List<String> texts, Recording rec) {
        String[] out = new String[texts.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = rec.value(node, t, texts.get(i), false);
        }
        return out;
    }

    private static <T extends Event> void on(Node node, EventType<T> type, EventHandler<? super T> handler,
                                             boolean filter, Recording rec) {
        if (filter) {
            node.addEventFilter(type, handler);
            rec.onStop(() -> node.removeEventFilter(type, handler));
        } else {
            node.addEventHandler(type, handler);
            rec.onStop(() -> node.removeEventHandler(type, handler));
        }
    }

    private static <T> void listen(javafx.beans.value.ObservableValue<T> value, ChangeListener<? super T> listener,
                                   Recording rec) {
        value.addListener(listener);
        rec.onStop(() -> value.removeListener(listener));
    }

    // ---------------------------------------------------------------- replay

    @Override
    public boolean act(Step step, Node node) {
        switch (step.kind()) {
            case CHOOSE:
                if (node instanceof LadTreePicker) {
                    pick((LadTreePicker<?>) node, step);
                } else if (node instanceof LadColumnBrowser) {
                    browse((LadColumnBrowser<?>) node, step);
                } else if (node instanceof LadSegmentedControl) {
                    segment((LadSegmentedControl<?>) node, step);
                } else if (node instanceof LadBreadcrumb) {
                    crumb((LadBreadcrumb<?>) node, step);
                } else if (node instanceof LadComboBox) {
                    choose((LadComboBox<?>) node, step);
                } else {
                    return false;
                }
                return true;
            case SET:
                if (node instanceof LadSpinner) {
                    LadSpinner<?> spinner = (LadSpinner<?>) node;
                    spinner.getEditor().setText(step.value());
                    commit(spinner, step, true);
                } else if (node instanceof LadPasswordField) {
                    LadPasswordField password = (LadPasswordField) node;
                    password.setText(step.value());
                    commit(password, step, "enter".equals(step.options().get("commit")));
                } else if (node instanceof LadTextField) {
                    LadTextField<?> field = (LadTextField<?>) node;
                    field.setText(step.value());
                    field.positionCaret(step.value().length());
                    if ("enter".equals(step.options().get("commit"))) {
                        commit(field, step, true);
                        Event.fireEvent(field, new ActionEvent(field, field));
                    }
                } else {
                    return false;
                }
                return true;
            case OPEN:
            case CLOSE:
                if (node instanceof LadSidebar) {
                    ((LadSidebar) node).setOpen(step.kind() == Step.Kind.OPEN);
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    // A field's own commit; an edit no check lets through is a failed step, with what the checks say.
    private static void commit(LadField<?> field, Step step, boolean now) {
        if (!now || field.commit() || field.validProperty().get()) {
            return;
        }
        List<String> said = new ArrayList<>();
        for (Message m : field.getMessages()) {
            if (m.isError()) {
                said.add(m.getText());
            }
        }
        throw new IllegalArgumentException("\"" + step.value() + "\" is not a value of " + step.target()
                + (said.isEmpty() ? "" : ": " + String.join("; ", said)));
    }

    @SuppressWarnings("unchecked")
    private static void pick(LadTreePicker<?> node, Step step) {
        LadTreePicker<Object> picker = (LadTreePicker<Object>) node;
        Object leaf = find(sourceOf(picker), parts(step), step);
        if (!picker.select(leaf)) {
            throw new IllegalArgumentException("\"" + step.value() + "\" in " + step.target()
                    + " is not a leaf that can be picked");
        }
    }

    @SuppressWarnings("unchecked")
    private static void browse(LadColumnBrowser<?> node, Step step) {
        LadColumnBrowser<Object> browser = (LadColumnBrowser<Object>) node;
        TreeSource<Object> source = sourceOf(browser);
        List<Object> path = new ArrayList<>();
        Object at = source.getRoot();
        for (String part : parts(step)) {
            at = child(source, at, part, step);
            path.add(at);
        }
        browser.reveal(path);
        if (!browser.getPath().equals(path)) {
            throw new IllegalArgumentException(step.target() + " could not open \"" + step.value() + "\"");
        }
        if ("enter".equals(step.options().get("commit"))) {
            List<ListView<Object>> columns = browser.getColumns();
            ListView<Object> last = columns.get(Math.min(path.size(), columns.size()) - 1);
            last.requestFocus();
            Event.fireEvent(last, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER,
                    false, false, false, false));
        }
    }

    @SuppressWarnings("unchecked")
    private static void segment(LadSegmentedControl<?> node, Step step) {
        LadSegmentedControl<Object> control = (LadSegmentedControl<Object>) node;
        List<String> parts = parts(step);
        String word = parts.get(parts.size() - 1);
        List<ToggleButton> segments = segments(control);
        List<ToggleButton> plain = new ArrayList<>();
        List<ToggleButton> menus = new ArrayList<>();
        for (ToggleButton b : segments) {
            (b.getStyleClass().contains("menu-segment") ? menus : plain).add(b);
        }
        if (parts.size() == 1) {
            for (ToggleButton b : plain) {
                if (word.equals(b.getText())) {
                    b.fire();
                    return;
                }
            }
        }
        List<LadSegmentedControl.SegmentMenu<Object>> all = control.getMenus();
        for (int m = 0; m < all.size() && m < menus.size(); m++) {
            LadSegmentedControl.SegmentMenu<Object> menu = all.get(m);
            if (parts.size() == 2 && !parts.get(0).equals(menu.getWord())) {
                continue;
            }
            for (Object item : menu.getItems()) {
                if (word.equals(convert(control.getConverter(), item))) {
                    chooseInMenu(control, menus.get(m), item, word, step);
                    return;
                }
            }
        }
        List<String> words = new ArrayList<>();
        for (ToggleButton b : plain) {
            words.add(b.getText());
        }
        for (LadSegmentedControl.SegmentMenu<Object> menu : all) {
            for (Object item : menu.getItems()) {
                words.add(menu.getWord() + Step.PATH_SEPARATOR + convert(control.getConverter(), item));
            }
        }
        throw new IllegalArgumentException("no segment \"" + step.value() + "\" in " + step.target() + "; segments: "
                + words);
    }

    // A menu segment opens its menu; the item is pressed there, as the person would. Without a list of windows
    // (JavaFX 8) the menu cannot be found: the value is set as a press would set it, when no commit handler waits.
    private static void chooseInMenu(LadSegmentedControl<Object> control, ToggleButton segment, Object item,
                                     String word, Step step) {
        if (Objects.equals(item, control.getValue())) {
            return;
        }
        if (windows() == null) {
            if (control.getCommitHandler() != null) {
                throw new IllegalArgumentException("an item behind a menu segment of " + step.target()
                        + " with a commit handler is chosen on JavaFX 9 and later only");
            }
            control.setValue(item);
            control.fireEvent(new ActionEvent());
            return;
        }
        segment.fire();
        for (Window w : windows()) {
            if (w instanceof ContextMenu && ((PopupWindow) w).getOwnerNode() == segment && w.isShowing()) {
                for (MenuItem m : ((ContextMenu) w).getItems()) {
                    if (word.equals(m.getText())) {
                        m.fire();
                        ((ContextMenu) w).hide();
                        return;
                    }
                }
                ((ContextMenu) w).hide();
            }
        }
        throw new IllegalArgumentException("the menu of " + step.target() + " has no \"" + word + "\"");
    }

    @SuppressWarnings("unchecked")
    private static void crumb(LadBreadcrumb<?> node, Step step) {
        LadBreadcrumb<Object> crumbs = (LadBreadcrumb<Object>) node;
        List<Object> path = crumbs.getPath();
        List<String> words = new ArrayList<>();
        for (int i = 0; i < path.size(); i++) {
            String word = crumbText(crumbs, path.get(i));
            words.add(word);
            if (word.equals(step.value())) {
                if (!clickable(crumbs, i)) {
                    throw new IllegalArgumentException("the step \"" + word + "\" of " + step.target()
                            + " cannot be clicked");
                }
                if (crumbs.getOnStep() != null) {
                    crumbs.getOnStep().accept(path.get(i));
                }
                return;
            }
        }
        throw new IllegalArgumentException("no step \"" + step.value() + "\" in " + step.target() + "; steps: "
                + words);
    }

    private static boolean clickable(LadBreadcrumb<?> crumbs, int i) {
        int last = crumbs.getPath().size() - 1;
        switch (crumbs.getClickable()) {
            case ALL:
                return true;
            case LAST_ONLY:
                return i == last;
            case NONE:
                return false;
            default:
                return i < last;
        }
    }

    // A pick in the list, which a commit handler takes; setting the value would not be a pick.
    @SuppressWarnings("unchecked")
    private static void choose(LadComboBox<?> node, Step step) {
        LadComboBox<Object> combo = (LadComboBox<Object>) node;
        List<String> words = new ArrayList<>();
        for (int i = 0; i < combo.getItems().size(); i++) {
            String word = convert(combo.getConverter(), combo.getItems().get(i));
            if (word.equals(step.value())) {
                combo.getSelectionModel().select(i);
                return;
            }
            words.add(word);
        }
        throw new IllegalArgumentException("no item \"" + step.value() + "\" in " + step.target() + "; items: "
                + words);
    }

    // ---------------------------------------------------------------- trees and words

    @SuppressWarnings("unchecked")
    private static TreeSource<Object> sourceOf(Node node) {
        TreeSource<?> source = node instanceof LadTreePicker ? ((LadTreePicker<?>) node).getSource()
                : ((LadColumnBrowser<?>) node).getSource();
        if (source == null) {
            throw new IllegalArgumentException("it has no tree");
        }
        return (TreeSource<Object>) source;
    }

    private static List<String> parts(Step step) {
        return Arrays.asList(PATH.split(step.value(), -1));
    }

    // The item at the end of the path of labels, from the root's children down.
    private static Object find(TreeSource<Object> source, List<String> parts, Step step) {
        Object at = source.getRoot();
        for (String part : parts) {
            at = child(source, at, part, step);
        }
        return at;
    }

    private static Object child(TreeSource<Object> source, Object parent, String label, Step step) {
        List<String> there = new ArrayList<>();
        for (Object c : source.children(parent)) {
            if (label.equals(source.label(c))) {
                return c;
            }
            there.add(source.label(c));
        }
        throw new IllegalArgumentException("no \"" + label + "\" on the path \"" + step.value() + "\" in "
                + step.target() + "; there: " + there);
    }

    // The path from the root's children down to item, or empty.
    private static List<Object> pathTo(TreeSource<Object> source, Object item) {
        List<Object> path = new ArrayList<>();
        return search(source, source.getRoot(), item, path, 0) ? path : Collections.emptyList();
    }

    private static boolean search(TreeSource<Object> source, Object at, Object item, List<Object> path, int depth) {
        if (depth > 64) {
            return false;
        }
        for (Object c : source.children(at)) {
            path.add(c);
            if (Objects.equals(c, item) || !source.isLeaf(c) && search(source, c, item, path, depth + 1)) {
                return true;
            }
            path.remove(path.size() - 1);
        }
        return false;
    }

    private static List<String> labels(TreeSource<Object> source, List<?> items) {
        List<String> labels = new ArrayList<>();
        for (Object item : items) {
            labels.add(source.label(item));
        }
        return labels;
    }

    private static String join(List<String> parts) {
        return String.join(Step.PATH_SEPARATOR, parts);
    }

    private static List<ToggleButton> segments(LadSegmentedControl<?> control) {
        List<ToggleButton> segments = new ArrayList<>();
        for (Node n : control.lookupAll(".segment")) {
            if (n instanceof ToggleButton) {
                segments.add((ToggleButton) n);
            }
        }
        return segments;
    }

    // The word of the chosen segment: an item's, or the item a menu segment shows.
    @SuppressWarnings("unchecked")
    private static String chosenWord(LadSegmentedControl<?> control) {
        for (ToggleButton b : segments(control)) {
            if (b.isSelected()) {
                return b.getText();
            }
        }
        Object v = control.getValue();
        return v == null ? null : convert((StringConverter<Object>) (StringConverter<?>) control.getConverter(), v);
    }

    @SuppressWarnings("unchecked")
    private static String crumbText(LadBreadcrumb<Object> crumbs, Object item) {
        java.util.function.Function<? super Object, String> label = crumbs.labelProperty().get();
        String s = label == null ? String.valueOf(item) : label.apply(item);
        return s == null ? "" : s;
    }

    @SuppressWarnings("unchecked")
    private static String convert(StringConverter<?> converter, Object value) {
        if (value == null) {
            return "";
        }
        return converter != null ? ((StringConverter<Object>) converter).toString(value) : String.valueOf(value);
    }

    // Every window JavaFX shows; JavaFX 9 and later, null on 8.
    @SuppressWarnings("unchecked")
    private static List<Window> windows() {
        try {
            return new ArrayList<>((List<Window>) Window.class.getMethod("getWindows").invoke(null));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }
}
