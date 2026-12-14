package co.vimagox.huella.format;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Text with variables: <code>${name}</code> is a variable, <code>$${</code> a literal <code>${</code>. Used by
 * steps' values, targets' texts and options.
 */
public final class Templates {

    private Templates() {
    }

    /** Whether {@code name} can name a variable: a letter or {@code _}, then letters, digits, {@code _ . -}. */
    public static boolean isName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        char c = name.charAt(0);
        if (!(Character.isLetter(c) || c == '_')) {
            return false;
        }
        for (int i = 1; i < name.length(); i++) {
            c = name.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == '_' || c == '.' || c == '-')) {
                return false;
            }
        }
        return true;
    }

    /** The variables {@code text} uses, in order, each once. */
    public static Set<String> names(String text) {
        Set<String> names = new LinkedHashSet<>();
        for (Part p : parts(text)) {
            if (p.variable) {
                names.add(p.text);
            }
        }
        return names;
    }

    /**
     * The text with each variable replaced by its value. A variable missing from {@code values} is an error naming
     * it.
     */
    public static String resolve(String text, Map<String, String> values) {
        StringBuilder b = new StringBuilder();
        for (Part p : parts(text)) {
            if (p.variable) {
                String v = values.get(p.text);
                if (v == null) {
                    throw new IllegalArgumentException("no value for the variable " + p.text);
                }
                b.append(v);
            } else {
                b.append(p.text);
            }
        }
        return b.toString();
    }

    /** {@code ${name}}, the text of a value that is only the variable {@code name}. */
    public static String variable(String name) {
        if (!isName(name)) {
            throw new IllegalArgumentException("not a variable name: " + name);
        }
        return "${" + name + "}";
    }

    /** The name of the variable {@code text} is only made of, or null. */
    static String onlyVariable(String text) {
        List<Part> parts = parts(text);
        return parts.size() == 1 && parts.get(0).variable ? parts.get(0).text : null;
    }

    /**
     * Where {@code text} is not a well-formed template: the offset of the {@code ${} at fault and why, or null when
     * it is.
     */
    static String[] problem(String text) {
        try {
            parts(text);
            return null;
        } catch (Malformed m) {
            return new String[]{Integer.toString(m.at), m.getMessage()};
        }
    }

    private static final class Part {
        final String text;
        final boolean variable;

        Part(String text, boolean variable) {
            this.text = text;
            this.variable = variable;
        }
    }

    private static final class Malformed extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        final int at;

        Malformed(int at, String message) {
            super(message);
            this.at = at;
        }
    }

    private static List<Part> parts(String text) {
        if (text.indexOf('$') < 0) {
            return text.isEmpty() ? Collections.<Part>emptyList()
                    : Collections.singletonList(new Part(text, false));
        }
        List<Part> parts = new ArrayList<>();
        StringBuilder literal = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            if (text.startsWith("$${", i)) {
                literal.append("${");
                i += 3;
            } else if (text.startsWith("${", i)) {
                int end = text.indexOf('}', i + 2);
                if (end < 0) {
                    throw new Malformed(i, "a variable not closed with }");
                }
                String name = text.substring(i + 2, end);
                if (!isName(name)) {
                    throw new Malformed(i, "not a variable name: \"" + name + "\"");
                }
                if (literal.length() > 0) {
                    parts.add(new Part(literal.toString(), false));
                    literal.setLength(0);
                }
                parts.add(new Part(name, true));
                i = end + 1;
            } else {
                literal.append(text.charAt(i++));
            }
        }
        if (literal.length() > 0) {
            parts.add(new Part(literal.toString(), false));
        }
        return parts;
    }
}
