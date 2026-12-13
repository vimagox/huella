package co.vimagox.huella;

import javafx.scene.Node;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.ServiceLoader;

/** The adapters on the class path, loaded once, asked in order. */
final class Adapters {

    private static volatile List<Adapter> all;

    private Adapters() {
    }

    static List<Adapter> all() {
        List<Adapter> a = all;
        if (a == null) {
            List<Adapter> found = new ArrayList<>();
            ClassLoader loader = Thread.currentThread().getContextClassLoader();
            for (Adapter adapter : ServiceLoader.load(Adapter.class, loader != null ? loader
                    : Adapter.class.getClassLoader())) {
                found.add(adapter);
            }
            a = Collections.unmodifiableList(found);
            all = a;
        }
        return a;
    }

    static String role(Node node) {
        for (Adapter a : all()) {
            String role = a.role(node);
            if (role != null) {
                return role;
            }
        }
        return null;
    }

    /** The adapter that gives {@code node} a role, or null. */
    static Adapter owner(Node node) {
        for (Adapter a : all()) {
            if (a.role(node) != null) {
                return a;
            }
        }
        return null;
    }

    static List<Node> children(Node node) {
        for (Adapter a : all()) {
            List<Node> children = a.children(node);
            if (children != null) {
                return children;
            }
        }
        return null;
    }

    static boolean isSecret(Node node) {
        for (Adapter a : all()) {
            if (a.isSecret(node)) {
                return true;
            }
        }
        return false;
    }

    static boolean isBusy(Node node) {
        for (Adapter a : all()) {
            if (a.isBusy(node)) {
                return true;
            }
        }
        return false;
    }

    static boolean record(Node node, Adapter.Recording recording) {
        for (Adapter a : all()) {
            if (a.record(node, recording)) {
                return true;
            }
        }
        return false;
    }

    static boolean act(Step step, Node node) {
        for (Adapter a : all()) {
            if (a.act(step, node)) {
                return true;
            }
        }
        return false;
    }

    static String shown(Node node) {
        for (Adapter a : all()) {
            String shown = a.shown(node);
            if (shown != null) {
                return shown;
            }
        }
        return null;
    }
}
