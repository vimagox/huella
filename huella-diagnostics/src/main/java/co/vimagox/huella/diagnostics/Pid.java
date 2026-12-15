package co.vimagox.huella.diagnostics;

/** This process's id, for the jcmd lines a finding points to; "PID" when it cannot be known. */
final class Pid {

    private static volatile String text;

    private Pid() {
    }

    static String text() {
        if (text == null) {
            text = find();
        }
        return text;
    }

    private static String find() {
        try {
            // ProcessHandle is Java 9 and later
            Class<?> handle = Class.forName("java.lang.ProcessHandle");
            Object current = handle.getMethod("current").invoke(null);
            return String.valueOf(handle.getMethod("pid").invoke(current));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // Java 8: "pid@host" from java.management, when the runtime has it
        }
        try {
            Class<?> factory = Class.forName("java.lang.management.ManagementFactory");
            Object runtime = factory.getMethod("getRuntimeMXBean").invoke(null);
            // through the public interface: the class behind it is not public
            String name = (String) Class.forName("java.lang.management.RuntimeMXBean").getMethod("getName")
                    .invoke(runtime);
            int at = name.indexOf('@');
            return at > 0 ? name.substring(0, at) : "PID";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return "PID";
        }
    }
}
