package co.vimagox.huella;

import javafx.scene.Node;
import javafx.scene.Scene;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * From a node to its name, and from a name back to the node. A node is named by what is most stable: its id (with
 * its parents' ids when one id is used twice), then a text that labels it, then its role and text, then its index
 * among its role; each of the last three inside a tab or window title when that tells it apart. The parts of a
 * control's skin are not targets: only the app's own nodes are.
 */
public final class Targets {

    /** How well a name holds up. */
    public enum Stability {
        /** By id: survives a new layout, theme, window size and language. */
        STABLE,
        /** By words the app shows: survives a new layout, theme and window size, not another language. */
        LANGUAGE,
        /** By index: breaks when a node of the same role is added before it. */
        FRAGILE
    }

    /** A target with how stable it is and why. */
    public static final class Name {
        private final Target target;
        private final Stability stability;
        private final String why;
        private String role;
        private String shown;

        Name(Target target, Stability stability, String why) {
            this.target = target;
            this.stability = stability;
            this.why = why;
        }

        public Target target() {
            return target;
        }

        public Stability stability() {
            return stability;
        }

        /** In words: what the name is made of, and for one that is not stable, what would make it so. */
        public String why() {
            return why;
        }

        /** The node's role, as a target writes it: {@code button}, {@code field}, {@code checkbox}... */
        public String role() {
            return role;
        }

        /** What the node shows, as {@code expect ... shows} reads it: its text, value or selection; or null. */
        public String shown() {
            return shown;
        }

        @Override
        public String toString() {
            return target + " (" + stability.name().toLowerCase(java.util.Locale.ROOT) + ": " + why + ")";
        }
    }

    /** What a search found: the one node, or none and why, with the names that came close. */
    public static final class Found {
        private final Target target;
        private final List<Node> matches;
        private final List<Target> close;

        Found(Target target, List<Node> matches, List<Target> close) {
            this.target = target;
            this.matches = Collections.unmodifiableList(matches);
            this.close = Collections.unmodifiableList(close);
        }

        /** Whether exactly one node has the name. */
        public boolean found() {
            return matches.size() == 1;
        }

        /** The node, or null when none or several have the name. */
        public Node node() {
            return found() ? matches.get(0) : null;
        }

        /** Every node with the name: none, one, or several when the name does not tell them apart. */
        public List<Node> matches() {
            return matches;
        }

        /** When nothing has the name: the names in the scene that came closest, best first. */
        public List<Target> close() {
            return close;
        }

        /** Why the node was not found, in words; null when it was. */
        public String reason() {
            if (found()) {
                return null;
            }
            if (matches.isEmpty()) {
                StringBuilder b = new StringBuilder("nothing is named ").append(target);
                if (!close.isEmpty()) {
                    b.append("; close: ");
                    for (int i = 0; i < close.size(); i++) {
                        b.append(i == 0 ? "" : ", ").append(close.get(i));
                    }
                }
                return b.toString();
            }
            return matches.size() + " nodes are named " + target + "; a title (in \"...\") or an id tells them apart";
        }

        @Override
        public String toString() {
            return found() ? "found " + target : reason();
        }
    }

    private static final int CLOSE = 5;

    private Targets() {
    }

    /** The most stable name that finds {@code node} again, and only it, in its scene. */
    public static Name name(Node node) {
        Scene scene = Objects.requireNonNull(node.getScene(), "the node is not in a scene");
        return name(new SceneIndex(scene), node);
    }

    /** The node {@code target} names in {@code scene}, or why there is none. */
    public static Found find(Scene scene, Target target) {
        SceneIndex index = new SceneIndex(scene);
        List<Node> matches = matches(index, target);
        List<Target> close = matches.isEmpty() ? close(index, target) : Collections.<Target>emptyList();
        return new Found(target, matches, close);
    }

    /** Every target in {@code scene} with its name, in reading order: what an agent reads to write a step. */
    public static List<Name> all(Scene scene) {
        SceneIndex index = new SceneIndex(scene);
        List<Name> names = new ArrayList<>();
        for (SceneIndex.Entry e : index.entries) {
            names.add(name(index, e.node));
        }
        return names;
    }

    private static Name name(SceneIndex index, Node node) {
        SceneIndex.Entry e = index.byNode.get(node);
        if (e == null) {
            throw new IllegalArgumentException("not a target (a part of a control's skin?): " + node);
        }
        Name name = nameOf(index, e, node);
        name.role = e.role;
        name.shown = Player.shown(node);
        return name;
    }

    private static Name nameOf(SceneIndex index, SceneIndex.Entry e, Node node) {
        // 1. its id, with its parents' ids as long as that is not enough
        if (e.id() != null) {
            List<String> ids = new ArrayList<>();
            ids.add(e.id());
            for (SceneIndex.Entry p = e; ; ) {
                Target t = Target.id(ids.toArray(new String[0]));
                if (unique(index, t, node)) {
                    return new Name(t, Stability.STABLE, ids.size() == 1 ? "by its id"
                            : "by its id and its parents' ids: the id " + e.id() + " is used more than once");
                }
                p = nextWithId(p.parent);
                if (p == null) {
                    break;
                }
                ids.add(0, p.id());
            }
        }
        String noId = e.id() == null ? "an id would make it stable" : "its id " + e.id() + " is used more than once";
        // 2. a text that labels it
        for (String label : e.labels) {
            Name n = withTitle(index, Target.text(label), e, node, Stability.LANGUAGE, "by its label; " + noId);
            if (n != null) {
                return n;
            }
        }
        // 3. its role and its text
        if (e.text != null) {
            Name n = withTitle(index, Target.role(e.role, e.text), e, node, Stability.LANGUAGE,
                    "by its role and text; " + noId);
            if (n != null) {
                return n;
            }
        }
        // 4. its index among its role, inside its innermost tab when there is one (the window holds them all)
        for (int scope = 0; scope <= e.titles.size(); scope++) {
            String title = scope < e.titles.size() ? e.titles.get(scope) : null;
            if (title != null && scope == e.titles.size() - 1 && title.equals(index.windowTitle)) {
                continue;
            }
            int i = 0;
            for (SceneIndex.Entry other : index.entries) {
                if (other.role.equals(e.role) && (title == null || other.titles.contains(title))) {
                    i++;
                    if (other == e) {
                        break;
                    }
                }
            }
            Target t = Target.index(e.role, i);
            if (title != null) {
                t = t.in(title);
            }
            if (unique(index, t, node)) {
                return new Name(t, Stability.FRAGILE, "by its place among the " + e.role + "s; " + noId);
            }
        }
        throw new IllegalStateException("no name finds " + node);
    }

    private static SceneIndex.Entry nextWithId(SceneIndex.Entry e) {
        while (e != null && e.id() == null) {
            e = e.parent;
        }
        return e;
    }

    // The target alone if that is enough, else inside each of its titles, innermost first.
    private static Name withTitle(SceneIndex index, Target t, SceneIndex.Entry e, Node node, Stability s, String why) {
        if (unique(index, t, node)) {
            return new Name(t, s, why);
        }
        for (String title : e.titles) {
            Target in = t.in(title);
            if (unique(index, in, node)) {
                return new Name(in, s, why + "; its title tells it apart");
            }
        }
        return null;
    }

    private static boolean unique(SceneIndex index, Target t, Node node) {
        List<Node> m = matches(index, t);
        return m.size() == 1 && m.get(0) == node;
    }

    private static List<Node> matches(SceneIndex index, Target t) {
        List<Node> found = new ArrayList<>();
        int position = 0;
        for (SceneIndex.Entry e : index.entries) {
            if (t.within() != null && !e.titles.contains(t.within())) {
                continue;
            }
            if (!t.ids().isEmpty()) {
                if (hasIds(e, t.ids())) {
                    found.add(e.node);
                }
            } else if (t.index() > 0) {
                if (e.role.equals(t.role()) && ++position == t.index()) {
                    found.add(e.node);
                }
            } else if (t.role() != null) {
                if (e.role.equals(t.role()) && (t.text().equals(e.text) || e.labels.contains(t.text()))) {
                    found.add(e.node);
                }
            } else if (e.labels.contains(t.text()) || t.text().equals(e.text) && !isWords(e)) {
                found.add(e.node);
            }
        }
        return found;
    }

    // A label or a text shows words; its own text is what it says, not its name.
    private static boolean isWords(SceneIndex.Entry e) {
        return e.role.equals("label") || e.role.equals("text");
    }

    // The last id is the entry's, and the ones before it are its parents', outermost first, not necessarily adjacent.
    private static boolean hasIds(SceneIndex.Entry e, List<String> ids) {
        int i = ids.size() - 1;
        if (!ids.get(i).equals(e.id())) {
            return false;
        }
        i--;
        for (SceneIndex.Entry p = e.parent; p != null && i >= 0; p = p.parent) {
            if (ids.get(i).equals(p.id())) {
                i--;
            }
        }
        return i < 0;
    }

    // The names in the scene nearest to the target as written, by edit distance.
    private static List<Target> close(SceneIndex index, Target target) {
        final String wanted = target.toString();
        List<Target> names = new ArrayList<>();
        for (SceneIndex.Entry e : index.entries) {
            names.add(name(index, e.node).target());
        }
        final List<Integer> distance = new ArrayList<>();
        for (Target n : names) {
            distance.add(distance(wanted, n.toString()));
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            order.add(i);
        }
        Collections.sort(order, (a, b) -> distance.get(a) - distance.get(b));
        List<Target> close = new ArrayList<>();
        int limit = Math.max(3, wanted.length() / 2);
        for (int i : order) {
            if (close.size() == CLOSE || distance.get(i) > limit) {
                break;
            }
            close.add(names.get(i));
        }
        return close;
    }

    private static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = Character.toLowerCase(a.charAt(i - 1)) == Character.toLowerCase(b.charAt(j - 1)) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            int[] t = previous;
            previous = current;
            current = t;
        }
        return previous[b.length()];
    }
}
