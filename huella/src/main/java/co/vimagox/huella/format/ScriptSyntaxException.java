package co.vimagox.huella.format;

/** A script's text that cannot be read: where (line and column, from 1) and what was expected there. */
public final class ScriptSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private final int line;
    private final int column;
    private final String reason;

    public ScriptSyntaxException(int line, int column, String reason) {
        super("line " + line + ", column " + column + ": " + reason);
        this.line = line;
        this.column = column;
        this.reason = reason;
    }

    public int line() {
        return line;
    }

    public int column() {
        return column;
    }

    /** What went wrong, without the place. */
    public String reason() {
        return reason;
    }
}
