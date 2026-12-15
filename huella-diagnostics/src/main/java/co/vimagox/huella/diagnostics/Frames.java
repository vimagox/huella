package co.vimagox.huella.diagnostics;

import java.util.Arrays;
import java.util.List;

/** Whose a stack frame is: the JDK's or JavaFX's, Huella's own, or the app's. */
final class Frames {

    private static final String[] PLATFORM = {"java.", "javax.", "jdk.", "sun.", "com.sun.", "javafx.", "org.junit.",
        "org.testfx.", "org.gradle."};
    private static final String HUELLA = "co.vimagox.huella.";
    private static final List<String> HUELLA_PACKAGES = Arrays.asList("", "format", "ui", "control", "cli", "attach",
            "diagnostics", "ladrillo");

    private Frames() {
    }

    /** A frame as Java 8 writes it, on every version: no class loader or module before the class. */
    static String text(StackTraceElement f) {
        String where = f.isNativeMethod() ? "Native Method" : f.getFileName() == null ? "Unknown Source"
                : f.getLineNumber() >= 0 ? f.getFileName() + ":" + f.getLineNumber() : f.getFileName();
        return f.getClassName() + "." + f.getMethodName() + "(" + where + ")";
    }

    static boolean platform(StackTraceElement f) {
        for (String p : PLATFORM) {
            if (f.getClassName().startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    static boolean huella(StackTraceElement f) {
        String c = f.getClassName();
        if (!c.startsWith(HUELLA)) {
            return false;
        }
        String rest = c.substring(HUELLA.length());
        int dot = rest.indexOf('.');
        return HUELLA_PACKAGES.contains(dot < 0 ? "" : rest.substring(0, dot));
    }

    /** The topmost frame that is the app's, or null: none, or Huella's own work comes before any of the app's. */
    static StackTraceElement owner(List<StackTraceElement> frames) {
        for (StackTraceElement f : frames) {
            if (huella(f)) {
                return null;
            }
            if (!platform(f)) {
                return f;
            }
        }
        return null;
    }

    /** Whether Huella's own frames come before any of the app's: the player's work, not the app's. */
    static boolean huellasOwn(StackTraceElement[] frames) {
        for (StackTraceElement f : frames) {
            if (huella(f)) {
                return true;
            }
            if (!platform(f)) {
                return false;
            }
        }
        return false;
    }
}
