package co.vimagox.huella;

import javafx.scene.AccessibleRole;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Accordion;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToolBar;
import javafx.stage.Stage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The targets of a scene, in the order a person reads them, with what names them: the app's own nodes, not the parts
 * a control's skin is made of. Built once per question; a scene changes between steps.
 */
final class SceneIndex {

    /** One target and what names it. */
    static final class Entry {
        final Node node;
        /** The enclosing entry in the app's own tree (not the skin's), or null at the top. */
        final Entry parent;
        final String role;
        /** A labelled node's own text: a button's, a check box's; null when it has none. */
        final String text;
        /** The texts that name it from outside or for a screen reader: its field label, accessible text, prompt. */
        final List<String> labels;
        /** The titles it is inside: tabs, innermost first, then the window. */
        final List<String> titles;

        Entry(Node node, Entry parent, String role, String text, List<String> labels, List<String> titles) {
            this.node = node;
            this.parent = parent;
            this.role = role;
            this.text = text;
            this.labels = labels;
            this.titles = titles;
        }

        String id() {
            String id = node.getId();
            return id == null || id.isEmpty() ? null : id;
        }
    }

    final List<Entry> entries = new ArrayList<>();
    /** The title of the scene's window, or null: every entry is inside it. */
    final String windowTitle;
    final Map<Node, Entry> byNode = new IdentityHashMap<>();
    private final Map<Node, List<String>> fieldLabels = new IdentityHashMap<>();

    SceneIndex(Scene scene) {
        windowTitle = scene.getWindow() instanceof Stage ? ((Stage) scene.getWindow()).getTitle() : null;
        if (scene.getRoot() == null) {
            return;
        }
        collectFieldLabels(scene.getRoot());
        List<String> titles = new ArrayList<>();
        if (windowTitle != null) {
            titles.add(windowTitle);
        }
        walk(scene.getRoot(), null, titles);
    }

    private void collectFieldLabels(Node node) {
        if (node instanceof Label && ((Label) node).getLabelFor() != null && ((Label) node).getText() != null) {
            Node field = ((Label) node).getLabelFor();
            List<String> texts = fieldLabels.get(field);
            if (texts == null) {
                texts = new ArrayList<>();
                fieldLabels.put(field, texts);
            }
            texts.add(stripMnemonic((Label) node));
        }
        for (Node child : children(node)) {
            collectFieldLabels(child);
        }
    }

    private void walk(Node node, Entry parent, List<String> titles) {
        Entry entry = parent;
        if (isTarget(node)) {
            entry = new Entry(node, parent, role(node), text(node), labels(node), titles);
            entries.add(entry);
            byNode.put(node, entry);
        }
        if (node instanceof TabPane) {
            for (Tab tab : ((TabPane) node).getTabs()) {
                if (tab.getContent() != null) {
                    List<String> inner = new ArrayList<>();
                    if (tab.getText() != null) {
                        inner.add(tab.getText());
                    }
                    inner.addAll(titles);
                    walk(tab.getContent(), entry, Collections.unmodifiableList(inner));
                }
            }
            return;
        }
        for (Node child : children(node)) {
            walk(child, entry, titles);
        }
    }

    /**
     * The app's own children of a node: for a standard container its items (not its skin); for a standard control
     * none; for any other parent, a custom control included, the children it shows.
     */
    static List<Node> children(Node node) {
        List<Node> adapted = Adapters.children(node);
        if (adapted != null) {
            return adapted;
        }
        if (node instanceof TabPane) {
            List<Node> contents = new ArrayList<>();
            for (Tab tab : ((TabPane) node).getTabs()) {
                if (tab.getContent() != null) {
                    contents.add(tab.getContent());
                }
            }
            return contents;
        }
        if (node instanceof ScrollPane) {
            Node content = ((ScrollPane) node).getContent();
            return content == null ? Collections.<Node>emptyList() : Collections.singletonList(content);
        }
        if (node instanceof SplitPane) {
            return ((SplitPane) node).getItems();
        }
        if (node instanceof TitledPane) {
            Node content = ((TitledPane) node).getContent();
            return content == null ? Collections.<Node>emptyList() : Collections.singletonList(content);
        }
        if (node instanceof Accordion) {
            return new ArrayList<Node>(((Accordion) node).getPanes());
        }
        if (node instanceof ToolBar) {
            return ((ToolBar) node).getItems();
        }
        if (node instanceof ButtonBar) {
            return ((ButtonBar) node).getButtons();
        }
        if (node instanceof Control && isStandard(node.getClass())) {
            return Collections.emptyList();
        }
        return node instanceof Parent ? ((Parent) node).getChildrenUnmodifiable() : Collections.<Node>emptyList();
    }

    // Whether the nearest JavaFX class a control is made from is a standard control, not Control itself.
    private static boolean isStandard(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            if (c.getName().startsWith("javafx.")) {
                return c != Control.class;
            }
        }
        return false;
    }

    // A control, a node with an id, or a node a screen reader knows as something.
    private static boolean isTarget(Node node) {
        if (node instanceof Control || Adapters.role(node) != null || node.getId() != null && !node.getId().isEmpty()) {
            return true;
        }
        AccessibleRole role = node.getAccessibleRole();
        return role != null && role != AccessibleRole.NODE && role != AccessibleRole.PARENT;
    }

    /** The role word of a node, as a target names it. */
    static String role(Node node) {
        String adapted = Adapters.role(node);
        if (adapted != null) {
            return adapted;
        }
        if (node instanceof Label) {
            return "label";
        }
        AccessibleRole role = node.getAccessibleRole();
        String name = role == null ? "NODE" : role.name();
        String word = ROLES.get(name);
        return word != null ? word : name.toLowerCase(java.util.Locale.ROOT).replace("_", "");
    }

    private static final Map<String, String> ROLES = new HashMap<>();

    static {
        String[] pairs = {
                "BUTTON", "button", "TOGGLE_BUTTON", "toggle", "CHECK_BOX", "checkbox", "RADIO_BUTTON", "radio",
                "HYPERLINK", "link", "TEXT_FIELD", "field", "PASSWORD_FIELD", "password", "TEXT_AREA", "textarea",
                "COMBO_BOX", "combo", "SPINNER", "spinner", "SLIDER", "slider", "LIST_VIEW", "list",
                "TABLE_VIEW", "table", "TREE_VIEW", "tree", "TREE_TABLE_VIEW", "treetable", "TAB_PANE", "tabs",
                "MENU_BAR", "menubar", "MENU_BUTTON", "menubutton", "SPLIT_MENU_BUTTON", "splitbutton",
                "DATE_PICKER", "date", "COLOR_PICKER", "color", "PROGRESS_INDICATOR", "progress",
                "SCROLL_PANE", "scrollpane", "TITLED_PANE", "section", "TOOL_BAR", "toolbar", "IMAGE_VIEW", "image",
                "TEXT", "text", "NODE", "node", "PARENT", "node"};
        for (int i = 0; i < pairs.length; i += 2) {
            ROLES.put(pairs[i], pairs[i + 1]);
        }
    }

    private static String text(Node node) {
        Adapter owner = Adapters.owner(node);
        if (owner != null) {
            String text = owner.text(node);
            return text == null || text.isEmpty() ? null : text;
        }
        if (node instanceof Labeled) {
            String text = stripMnemonic((Labeled) node);
            return text == null || text.isEmpty() ? null : text;
        }
        return null;
    }

    private List<String> labels(Node node) {
        List<String> labels = new ArrayList<>();
        List<String> field = fieldLabels.get(node);
        if (field != null) {
            labels.addAll(field);
        }
        String accessible = node.getAccessibleText();
        if (accessible != null && !accessible.isEmpty()) {
            labels.add(accessible);
        }
        if (node instanceof TextInputControl) {
            String prompt = ((TextInputControl) node).getPromptText();
            if (prompt != null && !prompt.isEmpty()) {
                labels.add(prompt);
            }
        }
        return labels;
    }

    // A labelled's text as a person reads it: "_Save" with mnemonic parsing on reads "Save".
    private static String stripMnemonic(Labeled labeled) {
        String text = labeled.getText();
        if (text == null || !labeled.isMnemonicParsing()) {
            return text;
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '_' && i + 1 < text.length()) {
                c = text.charAt(++i);
            }
            b.append(c);
        }
        return b.toString();
    }
}
