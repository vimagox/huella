package co.vimagox.huella.format;

import co.vimagox.huella.Script;
import co.vimagox.huella.Step;
import co.vimagox.huella.Target;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads and writes scripts as text, without loss: reading what {@link #write(Script)} wrote gives the same script.
 * The format is described in {@code design/format.md}.
 */
public final class ScriptFormat {

    /** Where the second column (the target) starts, counting from 0. */
    private static final int KEYWORD_WIDTH = 8;
    /** The widest target the third column is lined up after; a longer one just takes one space. */
    private static final int TARGET_WIDTH = 28;

    private ScriptFormat() {
    }

    /**
     * The guide to the format, in Markdown: the same text for people and agents, and what {@code huella guide} and the
     * MCP server give.
     */
    public static String guide() {
        try (java.io.InputStream in = ScriptFormat.class.getResourceAsStream("guide.md")) {
            if (in == null) {
                throw new IllegalStateException("guide.md is missing from Huella's jar");
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    // ---------------------------------------------------------------- reading

    /** The script in {@code text}. */
    public static Script read(String text) {
        Script.Builder script = Script.builder();
        String[] lines = text.split("\r?\n|\r", -1);
        boolean stepsBegun = false;
        boolean sawVersion = false;
        boolean sawLanguage = false;
        Set<String> abouts = new HashSet<>();
        for (int n = 0; n < lines.length; n++) {
            String line = n == 0 && lines[0].startsWith("﻿") ? lines[0].substring(1) : lines[n];
            int lineNo = n + 1;
            int start = 0;
            while (start < line.length() && (line.charAt(start) == ' ' || line.charAt(start) == '\t')) {
                start++;
            }
            if (line.trim().isEmpty()) {
                continue;
            }
            if (line.charAt(start) == '#') {
                String comment = line.substring(start + 1);
                script.step(Step.comment(comment.startsWith(" ") ? comment.substring(1) : comment));
                continue;
            }
            Cursor c = new Cursor(lineNo, lex(line, lineNo));
            Tok first = c.peek();
            if (first.type != Tok.WORD) {
                throw c.error(first, "expected a step's keyword (press, set, toggle...), found " + first.describe());
            }
            switch (first.text) {
                case "huella":
                case "language":
                case "about":
                case "var":
                    if (stepsBegun) {
                        throw c.error(first, "\"" + first.text + "\" belongs to the header, before the first step");
                    }
                    c.next();
                    break;
                default:
                    stepsBegun = true;
                    script.step(step(c));
                    continue;
            }
            switch (first.text) {
                case "huella": {
                    if (sawVersion) {
                        throw c.error(first, "the format version is given twice");
                    }
                    sawVersion = true;
                    Tok v = c.next("the format version");
                    int version = v.type == Tok.WORD && v.text.matches("\\d{1,9}") ? Integer.parseInt(v.text) : -1;
                    if (version < 1) {
                        throw c.error(v, "expected the format version, a whole number, found " + v.describe());
                    }
                    if (version > Script.FORMAT_VERSION) {
                        throw c.error(v, "written by a newer Huella (format " + version + "); this one reads up to "
                                + Script.FORMAT_VERSION);
                    }
                    script.version(version);
                    break;
                }
                case "language":
                    if (sawLanguage) {
                        throw c.error(first, "the language is given twice");
                    }
                    sawLanguage = true;
                    script.language(c.plainText("the language (quoted, as \"en\")"));
                    break;
                case "about": {
                    Tok name = c.next("the name of the fact");
                    if (name.type != Tok.WORD || !name.text.matches("[a-z][a-z0-9-]*")) {
                        throw c.error(name, "expected the name of the fact, a lower-case word, found "
                                + name.describe());
                    }
                    if (!abouts.add(name.text)) {
                        throw c.error(name, "about " + name.text + " is given twice");
                    }
                    script.about(name.text, c.plainText("the value of about " + name.text + " (quoted)"));
                    break;
                }
                default: {
                    Tok name = c.next("the variable's name");
                    if (name.type != Tok.WORD || !Templates.isName(name.text)) {
                        throw c.error(name, "expected the variable's name, found " + name.describe());
                    }
                    if (script.build().variables().containsKey(name.text)) {
                        throw c.error(name, "the variable " + name.text + " is declared twice");
                    }
                    c.word("=", "after the variable's name");
                    script.variable(name.text, c.plainText("the variable's default value (quoted)"));
                    break;
                }
            }
            c.end("after the " + first.text + " line");
        }
        return script.build();
    }

    /** The script {@code reader} holds; the reader is read to its end and not closed. */
    public static Script read(Reader reader) throws IOException {
        StringBuilder b = new StringBuilder();
        char[] buffer = new char[8192];
        for (int n; (n = reader.read(buffer)) > 0; ) {
            b.append(buffer, 0, n);
        }
        return read(b.toString());
    }

    /** The script in a UTF-8 file. */
    public static Script read(java.nio.file.Path file) throws IOException {
        return read(new String(java.nio.file.Files.readAllBytes(file), java.nio.charset.StandardCharsets.UTF_8));
    }

    /**
     * The script in a UTF-8 resource next to {@code owner}'s class, as {@link Class#getResource} finds it: a test's
     * scripts beside the test ({@code read(SaveTest.class, "save.huella")}).
     */
    public static Script read(Class<?> owner, String name) throws IOException {
        java.io.InputStream in = owner.getResourceAsStream(name);
        if (in == null) {
            throw new java.io.FileNotFoundException("no resource " + name + " next to " + owner.getName());
        }
        try (Reader reader = new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)) {
            return read(reader);
        }
    }

    /** Writes the script to a file, as UTF-8 text. */
    public static void write(Script script, java.nio.file.Path file) throws IOException {
        java.nio.file.Files.write(file, write(script).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** One step, from one line (a comment too). */
    public static Step readStep(String line) {
        Script s = read(line);
        if (s.steps().size() != 1) {
            throw new ScriptSyntaxException(1, 1, "expected one step");
        }
        return s.steps().get(0);
    }

    /** One target, as a step writes it. */
    public static Target readTarget(String text) {
        Cursor c = new Cursor(1, lex(text, 1));
        Target t = target(c, "a target");
        c.end("after the target");
        return t;
    }

    private static Step step(Cursor c) {
        Tok keyword = c.next();
        Step.Kind kind;
        try {
            kind = Step.Kind.valueOf(keyword.text.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            kind = null;
        }
        if (kind == null || kind == Step.Kind.COMMENT || !keyword.text.equals(kind.keyword())) {
            throw c.error(keyword, "not a step: \"" + keyword.text + "\"; a step is one of press, set, toggle, "
                    + "choose, slide, select, open, close, key, wait, expect");
        }
        String of = "the target of " + kind.keyword();
        Step step;
        switch (kind) {
            case PRESS:
                step = Step.press(target(c, of));
                break;
            case OPEN:
                step = Step.open(target(c, of));
                break;
            case CLOSE:
                step = Step.close(target(c, of));
                break;
            case SET: {
                Target t = target(c, of);
                c.word("to", "after " + of);
                step = Step.set(t, c.value("the value to set (quoted, or a variable)"));
                break;
            }
            case TOGGLE: {
                Target t = target(c, of);
                Tok w = c.next("on or off");
                if (w.type != Tok.WORD || !(w.text.equals("on") || w.text.equals("off"))) {
                    throw c.error(w, "expected on or off after " + of + ", found " + w.describe());
                }
                step = Step.toggle(t, w.text.equals("on"));
                break;
            }
            case CHOOSE: {
                Target t = target(c, of);
                if (c.atWord("path")) {
                    c.next();
                    // stored whole, as written: its parts are split when it is played
                    step = Step.choosePath(t, c.value("the path (quoted, its parts joined by \u203A)"));
                } else {
                    step = Step.choose(t, c.value("the item to choose (quoted, or a variable), or path"));
                }
                break;
            }
            case SLIDE: {
                Target t = target(c, of);
                c.word("to", "after " + of);
                step = Step.slide(t, c.number("the value to slide to (a number, or a variable)"));
                break;
            }
            case SELECT: {
                Target t = target(c, of);
                Tok w = c.next("rows or none");
                if (w.type == Tok.WORD && w.text.equals("none")) {
                    step = Step.select(t);
                } else if (w.type == Tok.WORD && w.text.equals("rows")) {
                    List<String> rows = new ArrayList<>();
                    rows.add(c.value("a row's key (quoted, or a variable)"));
                    while (c.has() && (c.peek().type == Tok.TEXT || c.peek().type == Tok.VAR)) {
                        rows.add(c.value("a row's key"));
                    }
                    step = Step.select(t, rows.toArray(new String[0]));
                } else {
                    throw c.error(w, "expected rows or none after " + of + ", found " + w.describe());
                }
                break;
            }
            case KEY: {
                String keys = c.value("the keys (quoted, as \"Ctrl+S\")");
                Target on = null;
                if (c.atWord("on")) {
                    c.next();
                    on = target(c, "the target of key");
                }
                step = Step.key(keys, on);
                break;
            }
            case WAIT: {
                Target t = target(c, of);
                Tok w = c.next("a state (" + String.join(", ", Step.WAIT_STATES) + ")");
                if (w.type != Tok.WORD || !Step.WAIT_STATES.contains(w.text)) {
                    throw c.error(w, "expected a state to wait for (" + String.join(", ", Step.WAIT_STATES)
                            + "), found " + w.describe());
                }
                step = Step.waitFor(t, w.text);
                break;
            }
            case EXPECT: {
                Target t = target(c, of);
                Tok w = c.next("shows or is");
                if (w.type == Tok.WORD && w.text.equals("shows")) {
                    step = Step.expectShows(t, c.value("the text expected (quoted, or a variable)"));
                } else if (w.type == Tok.WORD && w.text.equals("is")) {
                    Tok s = c.next("a state");
                    if (s.type != Tok.WORD || !Step.EXPECT_STATES.contains(s.text)) {
                        throw c.error(s, "expected a state (" + String.join(", ", Step.EXPECT_STATES) + "), found "
                                + s.describe());
                    }
                    step = Step.expectIs(t, s.text);
                } else {
                    throw c.error(w, "expected shows or is after " + of + ", found " + w.describe());
                }
                break;
            }
            default:
                throw new AssertionError(kind);
        }
        Set<String> names = new HashSet<>();
        while (c.has()) {
            Tok name = c.next();
            if (name.type != Tok.WORD || !name.text.matches("[a-z][a-z0-9-]*")) {
                throw c.error(name, "expected the end of the " + kind.keyword() + " step, or an option's name, found "
                        + name.describe());
            }
            if (!names.add(name.text)) {
                throw c.error(name, "the option " + name.text + " is given twice");
            }
            Tok value = c.next("a value for the option " + name.text);
            switch (value.type) {
                case Tok.WORD:
                case Tok.TEXT:
                case Tok.VAR:
                    step = step.with(name.text, value.type == Tok.WORD ? value.text : c.template(value));
                    break;
                default:
                    throw c.error(value, "expected a value for the option " + name.text + ", found "
                            + value.describe());
            }
        }
        return step;
    }

    private static Target target(Cursor c, String what) {
        Tok t = c.next(what);
        Target target;
        switch (t.type) {
            case Tok.ID: {
                List<String> ids = new ArrayList<>();
                ids.add(t.text);
                while (c.has() && c.peek().type == Tok.ID) {
                    ids.add(c.next().text);
                }
                target = Target.id(ids.toArray(new String[0]));
                break;
            }
            case Tok.TEXT:
            case Tok.VAR:
                target = Target.text(c.template(t));
                break;
            case Tok.WORD: {
                if (!t.text.matches("[a-z][a-z0-9-]*")) {
                    throw c.error(t, "expected " + what + " (an #id, a quoted text, or a role and a text), found "
                            + t.describe());
                }
                Tok after = c.next("the text or the index of the " + t.text);
                if (after.type == Tok.TEXT || after.type == Tok.VAR) {
                    target = Target.role(t.text, c.template(after));
                } else if (after.type == Tok.WORD && after.text.matches("[1-9]\\d{0,8}")) {
                    target = Target.index(t.text, Integer.parseInt(after.text));
                } else {
                    throw c.error(after, "expected the text (quoted) or the index (from 1) of the " + t.text
                            + ", found " + after.describe());
                }
                break;
            }
            default:
                throw c.error(t, "expected " + what + ", found " + t.describe());
        }
        if (c.atWord("in")) {
            c.next();
            target = target.in(c.value("the title of the window or tab (quoted)"));
        }
        return target;
    }

    /** A token of a line. */
    private static final class Tok {
        static final int WORD = 0;
        static final int ID = 1;
        static final int TEXT = 2;
        static final int VAR = 3;
        static final int END = 4;

        final int type;
        /** A word as written; an id without its #; quoted text unescaped; a variable as ${name}. */
        final String text;
        final int column;

        Tok(int type, String text, int column) {
            this.type = type;
            this.text = text;
            this.column = column;
        }

        String describe() {
            switch (type) {
                case WORD:
                    return "\"" + text + "\"";
                case ID:
                    return "the id #" + text;
                case TEXT:
                    return "the text \"" + text + "\"";
                case VAR:
                    return "the variable " + text;
                default:
                    return "the end of the line";
            }
        }
    }

    /** The tokens of a line, read from left to right, with errors that name the line. */
    private static final class Cursor {
        final int line;
        final List<Tok> toks;
        int i;

        Cursor(int line, List<Tok> toks) {
            this.line = line;
            this.toks = toks;
        }

        boolean has() {
            return toks.get(i).type != Tok.END;
        }

        Tok peek() {
            return toks.get(i);
        }

        Tok next() {
            Tok t = toks.get(i);
            if (t.type != Tok.END) {
                i++;
            }
            return t;
        }

        Tok next(String expected) {
            Tok t = next();
            if (t.type == Tok.END) {
                throw error(t, "expected " + expected + ", found the end of the line");
            }
            return t;
        }

        boolean atWord(String word) {
            Tok t = peek();
            return t.type == Tok.WORD && t.text.equals(word);
        }

        void word(String word, String where) {
            Tok t = next();
            if (t.type != Tok.WORD || !t.text.equals(word)) {
                throw error(t, "expected \"" + word + "\" " + where + ", found " + t.describe());
            }
        }

        String value(String what) {
            Tok t = next(what);
            if (t.type != Tok.TEXT && t.type != Tok.VAR) {
                throw error(t, "expected " + what + ", found " + t.describe());
            }
            return template(t);
        }

        // Quoted text that may hold variables: checked here, as the header's texts take none.
        String template(Tok t) {
            String[] problem = t.type == Tok.TEXT ? Templates.problem(t.text) : null;
            if (problem != null) {
                throw error(t, problem[1] + " in \"" + t.text + "\" (a literal ${ is written $${)");
            }
            return t.text;
        }

        // Quoted text that takes no variables (the header's): a $ is only itself.
        String plainText(String what) {
            Tok t = next(what);
            if (t.type != Tok.TEXT) {
                throw error(t, "expected " + what + ", found " + t.describe());
            }
            return t.text;
        }

        String number(String what) {
            Tok t = next(what);
            if (t.type == Tok.TEXT || t.type == Tok.VAR || t.type == Tok.WORD && isNumber(t.text)) {
                return t.type == Tok.WORD ? t.text : template(t);
            }
            throw error(t, "expected " + what + ", found " + t.describe());
        }

        void end(String where) {
            if (has()) {
                throw error(peek(), "expected the end of the line " + where + ", found " + peek().describe());
            }
        }

        ScriptSyntaxException error(Tok at, String reason) {
            return new ScriptSyntaxException(line, at.column, reason);
        }
    }

    private static List<Tok> lex(String line, int lineNo) {
        List<Tok> toks = new ArrayList<>();
        int i = 0;
        int n = line.length();
        while (true) {
            while (i < n && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) {
                i++;
            }
            if (i >= n) {
                toks.add(new Tok(Tok.END, "", n + 1));
                return toks;
            }
            int start = i;
            char ch = line.charAt(i);
            if (ch == '"') {
                int[] end = new int[1];
                String text = quoted(line, i, lineNo, end);
                toks.add(new Tok(Tok.TEXT, text, start + 1));
                i = end[0];
            } else if (ch == '#') {
                if (i + 1 < n && line.charAt(i + 1) == '"') {
                    int[] end = new int[1];
                    String id = quoted(line, i + 1, lineNo, end);
                    if (id.isEmpty()) {
                        throw new ScriptSyntaxException(lineNo, start + 1, "an empty id");
                    }
                    toks.add(new Tok(Tok.ID, id, start + 1));
                    i = end[0];
                } else {
                    i++;
                    while (i < n && !isSpace(line.charAt(i)) && line.charAt(i) != '"') {
                        i++;
                    }
                    if (i == start + 1) {
                        throw new ScriptSyntaxException(lineNo, start + 1, "expected an id after #");
                    }
                    toks.add(new Tok(Tok.ID, line.substring(start + 1, i), start + 1));
                }
            } else if (line.startsWith("${", i)) {
                int end = line.indexOf('}', i);
                String name = end < 0 ? null : line.substring(i + 2, end);
                if (name == null || !Templates.isName(name)) {
                    throw new ScriptSyntaxException(lineNo, start + 1,
                            end < 0 ? "a variable not closed with }" : "not a variable name: \"" + name + "\"");
                }
                toks.add(new Tok(Tok.VAR, "${" + name + "}", start + 1));
                i = end + 1;
            } else {
                while (i < n && !isSpace(line.charAt(i)) && line.charAt(i) != '"') {
                    if (line.charAt(i) == '$') {
                        throw new ScriptSyntaxException(lineNo, i + 1, "a $ outside quotes; quote the text");
                    }
                    i++;
                }
                toks.add(new Tok(Tok.WORD, line.substring(start, i), start + 1));
            }
        }
    }

    // Quoted text starting at the quote at {@code at}; end[0] is set past the closing quote.
    private static String quoted(String line, int at, int lineNo, int[] end) {
        StringBuilder b = new StringBuilder();
        int i = at + 1;
        while (i < line.length()) {
            char ch = line.charAt(i);
            if (ch == '"') {
                end[0] = i + 1;
                return b.toString();
            }
            if (ch == '\\') {
                if (i + 1 >= line.length()) {
                    break;
                }
                char e = line.charAt(i + 1);
                switch (e) {
                    case '"':
                        b.append('"');
                        break;
                    case '\\':
                        b.append('\\');
                        break;
                    case 'n':
                        b.append('\n');
                        break;
                    case 't':
                        b.append('\t');
                        break;
                    case 'r':
                        b.append('\r');
                        break;
                    default:
                        throw new ScriptSyntaxException(lineNo, i + 1,
                                "an unknown escape \\" + e + " (known: \\\" \\\\ \\n \\t \\r)");
                }
                i += 2;
            } else {
                b.append(ch);
                i++;
            }
        }
        throw new ScriptSyntaxException(lineNo, at + 1, "quoted text not closed with \"");
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t';
    }

    private static boolean isNumber(String s) {
        return s.matches("-?\\d+(\\.\\d+)?([eE][-+]?\\d+)?");
    }

    // ---------------------------------------------------------------- writing

    /** The script as text, its columns lined up, ending with a new line. */
    public static String write(Script script) {
        StringBuilder b = new StringBuilder();
        b.append("huella ").append(script.version()).append('\n');
        if (script.language() != null) {
            b.append("language ").append(quote(script.language())).append('\n');
        }
        for (Map.Entry<String, String> e : script.about().entrySet()) {
            b.append("about ").append(e.getKey()).append(' ').append(quote(e.getValue())).append('\n');
        }
        for (Map.Entry<String, String> e : script.variables().entrySet()) {
            b.append("var ").append(e.getKey()).append(" = ").append(quote(e.getValue())).append('\n');
        }
        if (script.steps().isEmpty()) {
            return b.toString();
        }
        b.append('\n');
        int width = 0;
        for (Step s : script.steps()) {
            if (s.kind() == Step.Kind.COMMENT) {
                continue;
            }
            String[] cols = columns(s);
            if (cols.length > 2 && cols[1].length() <= TARGET_WIDTH) {
                width = Math.max(width, cols[1].length());
            }
        }
        for (Step s : script.steps()) {
            b.append(line(s, KEYWORD_WIDTH, width + 2)).append('\n');
        }
        return b.toString();
    }

    /** One step on one line, without lining up. */
    public static String write(Step step) {
        return line(step, 0, 0);
    }

    /** A target as a step writes it. */
    public static String write(Target target) {
        StringBuilder b = new StringBuilder();
        if (!target.ids().isEmpty()) {
            for (String id : target.ids()) {
                if (b.length() > 0) {
                    b.append(' ');
                }
                b.append('#').append(id.matches("[^\\s\"]+") ? id : quote(id));
            }
        } else if (target.role() != null) {
            b.append(target.role()).append(' ')
                    .append(target.text() != null ? value(target.text()) : Integer.toString(target.index()));
        } else {
            b.append(value(target.text()));
        }
        if (target.within() != null) {
            b.append(" in ").append(value(target.within()));
        }
        return b.toString();
    }

    private static String line(Step s, int keywordWidth, int targetWidth) {
        if (s.kind() == Step.Kind.COMMENT) {
            return s.value().isEmpty() ? "#" : "# " + s.value();
        }
        String[] cols = columns(s);
        StringBuilder b = new StringBuilder(pad(cols[0], keywordWidth)).append(cols[1]);
        if (cols.length > 2) {
            b.append(cols[1].length() < targetWidth ? spaces(targetWidth - cols[1].length()) : " ").append(cols[2]);
        }
        return b.toString();
    }

    // The keyword, the target (or the keys of a key step), and the rest when there is any.
    private static String[] columns(Step s) {
        StringBuilder rest = new StringBuilder();
        String first = s.kind() == Step.Kind.KEY ? value(s.value()) : write(s.target());
        switch (s.kind()) {
            case SET:
                rest.append("to ").append(value(s.value()));
                break;
            case TOGGLE:
            case WAIT:
                rest.append(s.word());
                break;
            case CHOOSE:
                if ("path".equals(s.word())) {
                    rest.append("path ");
                }
                rest.append(value(s.value()));
                break;
            case SLIDE:
                rest.append("to ").append(isNumber(s.value()) ? s.value() : value(s.value()));
                break;
            case SELECT:
                if (s.values().isEmpty()) {
                    rest.append("none");
                } else {
                    rest.append("rows");
                    for (String row : s.values()) {
                        rest.append(' ').append(value(row));
                    }
                }
                break;
            case KEY:
                if (s.target() != null) {
                    rest.append("on ").append(write(s.target()));
                }
                break;
            case EXPECT:
                if ("shows".equals(s.word())) {
                    rest.append("shows ").append(value(s.value()));
                } else {
                    rest.append("is ").append(s.word());
                }
                break;
            default:
                break;
        }
        for (Map.Entry<String, String> o : s.options().entrySet()) {
            if (rest.length() > 0) {
                rest.append(' ');
            }
            String v = o.getValue();
            rest.append(o.getKey()).append(' ').append(v.matches("[A-Za-z0-9_.:+-]+") ? v : value(v));
        }
        String keyword = s.kind().keyword();
        if (rest.length() == 0) {
            return new String[]{keyword, first};
        }
        return new String[]{keyword, first, rest.toString()};
    }

    // A value that is only a variable is written bare; any other is quoted.
    private static String value(String text) {
        String name = Templates.onlyVariable(text);
        return name != null ? "${" + name + "}" : quote(text);
    }

    private static String quote(String text) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            switch (ch) {
                case '"':
                    b.append("\\\"");
                    break;
                case '\\':
                    b.append("\\\\");
                    break;
                case '\n':
                    b.append("\\n");
                    break;
                case '\t':
                    b.append("\\t");
                    break;
                case '\r':
                    b.append("\\r");
                    break;
                default:
                    b.append(ch);
            }
        }
        return b.append('"').toString();
    }

    private static String pad(String s, int width) {
        return s.length() < width ? s + spaces(width - s.length()) : s + " ";
    }

    private static String spaces(int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) {
            b.append(' ');
        }
        return b.toString();
    }
}
