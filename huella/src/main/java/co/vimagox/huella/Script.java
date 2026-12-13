package co.vimagox.huella;

import co.vimagox.huella.format.Templates;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Steps in order, with the variables they use and their defaults, the app's language when they were recorded, free
 * facts about them ({@code about}), and the format version. Immutable: {@link #builder()} and {@link #toBuilder()}
 * make new ones.
 */
public final class Script {

    /** The newest format version this Huella reads and the one it writes. */
    public static final int FORMAT_VERSION = 1;

    private final int version;
    private final String language;
    private final Map<String, String> about;
    private final Map<String, String> variables;
    private final List<Step> steps;

    private Script(Builder b) {
        this.version = b.version;
        this.language = b.language;
        this.about = Collections.unmodifiableMap(new LinkedHashMap<>(b.about));
        this.variables = Collections.unmodifiableMap(new LinkedHashMap<>(b.variables));
        this.steps = Collections.unmodifiableList(new ArrayList<>(b.steps));
    }

    public static Builder builder() {
        return new Builder();
    }

    /** A builder holding this script, to change it. */
    public Builder toBuilder() {
        Builder b = new Builder().version(version).language(language);
        b.about.putAll(about);
        b.variables.putAll(variables);
        b.steps.addAll(steps);
        return b;
    }

    /** The format version the script was written in. */
    public int version() {
        return version;
    }

    /** The app's language (a BCP 47 tag) when the script was recorded, or null. */
    public String language() {
        return language;
    }

    /** Free facts: the app, its version, who reported a bug... in the order they were written. */
    public Map<String, String> about() {
        return about;
    }

    /** The variables declared with their defaults, in the order they were written. */
    public Map<String, String> variables() {
        return variables;
    }

    /** The steps, comments included. */
    public List<Step> steps() {
        return steps;
    }

    /** The names of the variables the steps use, declared or not, in the order they first appear. */
    public Set<String> variablesUsed() {
        Set<String> names = new LinkedHashSet<>();
        for (Step s : steps) {
            if (s.kind() == Step.Kind.COMMENT) {
                continue;
            }
            Target t = s.target();
            if (t != null) {
                if (t.text() != null) {
                    names.addAll(Templates.names(t.text()));
                }
                if (t.within() != null) {
                    names.addAll(Templates.names(t.within()));
                }
            }
            for (String v : s.values()) {
                names.addAll(Templates.names(v));
            }
            for (String v : s.options().values()) {
                names.addAll(Templates.names(v));
            }
        }
        return names;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Script)) {
            return false;
        }
        Script s = (Script) o;
        return version == s.version && Objects.equals(language, s.language) && about.equals(s.about)
                && variables.equals(s.variables) && steps.equals(s.steps);
    }

    @Override
    public int hashCode() {
        return Objects.hash(version, language, about, variables, steps);
    }

    /** The script as its text. */
    @Override
    public String toString() {
        return co.vimagox.huella.format.ScriptFormat.write(this);
    }

    /** Makes a {@link Script}. */
    public static final class Builder {
        private int version = FORMAT_VERSION;
        private String language;
        private final Map<String, String> about = new LinkedHashMap<>();
        private final Map<String, String> variables = new LinkedHashMap<>();
        private final List<Step> steps = new ArrayList<>();

        private Builder() {
        }

        public Builder version(int version) {
            if (version < 1 || version > FORMAT_VERSION) {
                throw new IllegalArgumentException("format version " + version + "; this Huella knows 1 to "
                        + FORMAT_VERSION);
            }
            this.version = version;
            return this;
        }

        public Builder language(String language) {
            this.language = language;
            return this;
        }

        public Builder about(String name, String value) {
            about.put(word(name, "an about's name"), Objects.requireNonNull(value));
            return this;
        }

        public Builder variable(String name, String defaultValue) {
            if (!Templates.isName(name)) {
                throw new IllegalArgumentException("not a variable name: " + name);
            }
            variables.put(name, Objects.requireNonNull(defaultValue));
            return this;
        }

        public Builder step(Step step) {
            steps.add(Objects.requireNonNull(step));
            return this;
        }

        public Builder steps(List<Step> more) {
            for (Step s : more) {
                step(s);
            }
            return this;
        }

        /** The builder's steps, to change in place (insert, remove, replace). */
        public List<Step> steps() {
            return steps;
        }

        public Script build() {
            return new Script(this);
        }

        private static String word(String name, String what) {
            if (name == null || !name.matches("[a-z][a-z0-9-]*")) {
                throw new IllegalArgumentException(what + " is a lower-case word: " + name);
            }
            return name;
        }
    }
}
