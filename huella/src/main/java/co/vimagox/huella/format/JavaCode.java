package co.vimagox.huella.format;

import co.vimagox.huella.Script;
import co.vimagox.huella.Step;
import co.vimagox.huella.Target;

import java.util.List;
import java.util.Map;

/**
 * A script as test code: a JUnit 4 test class that builds the same script with Huella's API, step by step, and plays
 * it. The app's start is left to the person: the class has a {@code start()} to fill in. The code is text; Huella
 * depends on no test library.
 */
public final class JavaCode {

    private JavaCode() {
    }

    /**
     * A JUnit 4 test class named {@code className} in {@code packageName} (empty: no package), with
     * {@code static Script script()} building {@code script} and a test that plays it in the window {@code start()}
     * gives.
     */
    public static String junit4(Script script, String packageName, String className) {
        if (!className.matches("[A-Za-z_$][A-Za-z0-9_$]*")) {
            throw new IllegalArgumentException("not a class name: " + className);
        }
        StringBuilder b = new StringBuilder();
        if (packageName != null && !packageName.isEmpty()) {
            b.append("package ").append(packageName).append(";\n\n");
        }
        b.append("import co.vimagox.huella.Player;\n");
        b.append("import co.vimagox.huella.Script;\n");
        b.append("import co.vimagox.huella.Step;\n");
        b.append("import co.vimagox.huella.Target;\n");
        b.append("import javafx.stage.Window;\n");
        b.append("import org.junit.Test;\n\n");
        String about = script.about().get("name");
        b.append("/** ").append(about != null ? comment(about) : "A session recorded with Huella")
                .append(", played back. */\n");
        b.append("public class ").append(className).append(" {\n\n");
        b.append("    /** Shows the app and gives its window. Not on the UI thread. */\n");
        b.append("    private Window start() throws Exception {\n");
        b.append("        throw new UnsupportedOperationException(\"show the app and give its window\");\n");
        b.append("    }\n\n");
        b.append("    @Test\n");
        b.append("    public void playsBack() throws Exception {\n");
        b.append("        Player.play(script(), start(), Player.options()).assertPassed();\n");
        b.append("    }\n\n");
        b.append("    static Script script() {\n");
        b.append("        return Script.builder()\n");
        if (script.language() != null) {
            b.append("                .language(").append(string(script.language())).append(")\n");
        }
        for (Map.Entry<String, String> e : script.about().entrySet()) {
            b.append("                .about(").append(string(e.getKey())).append(", ").append(string(e.getValue()))
                    .append(")\n");
        }
        for (Map.Entry<String, String> e : script.variables().entrySet()) {
            b.append("                .variable(").append(string(e.getKey())).append(", ")
                    .append(e.getValue() == null ? "null" : string(e.getValue())).append(")\n");
        }
        for (Step s : script.steps()) {
            b.append("                .step(").append(step(s)).append(")\n");
        }
        b.append("                .build();\n");
        b.append("    }\n");
        b.append("}\n");
        return b.toString();
    }

    /** One step as the code that makes it. */
    public static String step(Step s) {
        String t = s.target() == null ? "null" : target(s.target());
        String code;
        switch (s.kind()) {
            case PRESS:
                code = "Step.press(" + t + ")";
                break;
            case SET:
                code = "Step.set(" + t + ", " + string(s.value()) + ")";
                break;
            case TOGGLE:
                code = "Step.toggle(" + t + ", " + "on".equals(s.word()) + ")";
                break;
            case CHOOSE:
                code = "path".equals(s.word()) ? "Step.choosePath(" + t + ", " + strings(s.path()) + ")"
                        : "Step.choose(" + t + ", " + string(s.value()) + ")";
                break;
            case SLIDE:
                code = "Step.slide(" + t + ", " + string(s.value()) + ")";
                break;
            case SELECT:
                code = "Step.select(" + t + (s.values().isEmpty() ? "" : ", " + strings(s.values())) + ")";
                break;
            case OPEN:
                code = "Step.open(" + t + ")";
                break;
            case CLOSE:
                code = "Step.close(" + t + ")";
                break;
            case KEY:
                code = "Step.key(" + string(s.value()) + ", " + t + ")";
                break;
            case WAIT:
                code = "Step.waitFor(" + t + ", " + string(s.word()) + ")";
                break;
            case EXPECT:
                code = "shows".equals(s.word()) ? "Step.expectShows(" + t + ", " + string(s.value()) + ")"
                        : "Step.expectIs(" + t + ", " + string(s.word()) + ")";
                break;
            case COMMENT:
                return "Step.comment(" + string(s.value()) + ")";
            default:
                throw new IllegalArgumentException("an unknown step: " + s.kind());
        }
        StringBuilder b = new StringBuilder(code);
        for (Map.Entry<String, String> o : s.options().entrySet()) {
            b.append(".with(").append(string(o.getKey())).append(", ").append(string(o.getValue())).append(")");
        }
        return b.toString();
    }

    /** A target as the code that makes it. */
    public static String target(Target t) {
        String code;
        if (!t.ids().isEmpty()) {
            code = "Target.id(" + strings(t.ids()) + ")";
        } else if (t.index() > 0) {
            code = "Target.index(" + string(t.role()) + ", " + t.index() + ")";
        } else if (t.role() != null) {
            code = "Target.role(" + string(t.role()) + ", " + string(t.text()) + ")";
        } else {
            code = "Target.text(" + string(t.text()) + ")";
        }
        return t.within() == null ? code : code + ".in(" + string(t.within()) + ")";
    }

    private static String strings(List<String> values) {
        StringBuilder b = new StringBuilder();
        for (String v : values) {
            b.append(b.length() == 0 ? "" : ", ").append(string(v));
        }
        return b.toString();
    }

    /** A Java string literal; anything outside printable ASCII as an escape, so the file's encoding never matters. */
    static String string(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    b.append("\\\"");
                    break;
                case '\\':
                    b.append("\\\\");
                    break;
                case '\n':
                    b.append("\\n");
                    break;
                case '\r':
                    b.append("\\r");
                    break;
                case '\t':
                    b.append("\\t");
                    break;
                default:
                    if (c < 0x20 || c > 0x7e) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
            }
        }
        return b.append('"').toString();
    }

    // Text inside a Javadoc comment: nothing that ends it, and printable ASCII.
    private static String comment(String s) {
        String safe = string(s.replace("*/", "* /"));
        return safe.substring(1, safe.length() - 1).replace("\\\"", "\"");
    }
}
