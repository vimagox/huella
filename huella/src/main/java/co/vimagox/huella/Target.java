package co.vimagox.huella;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The name of what a step acts on: ids, or a text (with a role or not), or a role and an index; and, for any of them,
 * the title of the window or tab it is in. A target is only a name: finding the node is {@code Targets.find}'s job.
 * Texts may hold variables ({@code ${name}}).
 */
public final class Target {

    private final List<String> ids;
    private final String role;
    private final String text;
    private final int index;
    private final String within;

    private Target(List<String> ids, String role, String text, int index, String within) {
        this.ids = ids;
        this.role = role;
        this.text = text;
        this.index = index;
        this.within = within;
    }

    /** The node with the last id, inside the nodes with the ones before it, outermost first. */
    public static Target id(String... ids) {
        if (ids.length == 0) {
            throw new IllegalArgumentException("an id target needs at least one id");
        }
        for (String id : ids) {
            if (id == null || id.isEmpty()) {
                throw new IllegalArgumentException("an empty id");
            }
        }
        return new Target(Collections.unmodifiableList(new ArrayList<>(Arrays.asList(ids))), null, null, 0, null);
    }

    /** The node whose field label, accessible text or prompt text is {@code text}. */
    public static Target text(String text) {
        return new Target(Collections.<String>emptyList(), null, requireText(text), 0, null);
    }

    /** A node by its role ({@code button}, {@code checkbox}...) and its text. */
    public static Target role(String role, String text) {
        return new Target(Collections.<String>emptyList(), requireRole(role), requireText(text), 0, null);
    }

    /** The {@code index}th node (from 1) of a role: the last resort, fragile. */
    public static Target index(String role, int index) {
        if (index < 1) {
            throw new IllegalArgumentException("an index counts from 1: " + index);
        }
        return new Target(Collections.<String>emptyList(), requireRole(role), null, index, null);
    }

    /** This target, inside the window or tab titled {@code title}. */
    public Target in(String title) {
        return new Target(ids, role, text, index, requireText(title));
    }

    private static String requireText(String text) {
        if (text == null) {
            throw new IllegalArgumentException("a target's text is null");
        }
        return text;
    }

    private static String requireRole(String role) {
        if (role == null || !role.matches("[a-z][a-z0-9-]*")) {
            throw new IllegalArgumentException("a role is a lower-case word: " + role);
        }
        return role;
    }

    /** The ids, outermost first; empty when the target is not named by id. */
    public List<String> ids() {
        return ids;
    }

    /** The role, or null. */
    public String role() {
        return role;
    }

    /** The text, or null. */
    public String text() {
        return text;
    }

    /** The index among the role's nodes, from 1; 0 when the target is not named by index. */
    public int index() {
        return index;
    }

    /** The title of the window or tab the target is in, or null. */
    public String within() {
        return within;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Target)) {
            return false;
        }
        Target t = (Target) o;
        return ids.equals(t.ids) && Objects.equals(role, t.role) && Objects.equals(text, t.text)
                && index == t.index && Objects.equals(within, t.within);
    }

    @Override
    public int hashCode() {
        return Objects.hash(ids, role, text, index, within);
    }

    /** The target as a script writes it. */
    @Override
    public String toString() {
        return co.vimagox.huella.format.ScriptFormat.write(this);
    }
}
