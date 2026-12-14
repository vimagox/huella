package co.vimagox.huella.control;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * How a running app with Huella's {@link Control} open is found: a file per app in a folder of the user's own
 * ({@code ~/.huella/attach} by default), readable by the user alone, with the app's process id, the local port it
 * listens on and the token a client sends first. The app removes its file when it ends.
 */
public final class Attachments {

    /** One running app that can be attached to. */
    public static final class Entry {
        public final String pid;
        public final int port;
        public final String token;
        public final String app;
        public final Path file;

        Entry(String pid, int port, String token, String app, Path file) {
            this.pid = pid;
            this.port = port;
            this.token = token;
            this.app = app;
            this.file = file;
        }
    }

    private Attachments() {
    }

    /** The folder: {@code ~/.huella/attach}. */
    public static Path defaultFolder() {
        return Paths.get(System.getProperty("user.home"), ".huella", "attach");
    }

    /** Writes the file for this process; the caller removes it when the app ends. */
    public static Path publish(Path folder, String pid, int port, String token, String app) throws IOException {
        Files.createDirectories(folder);
        ownerOnly(folder, "rwx------");
        Path file = folder.resolve(pid + ".properties");
        Path partial = folder.resolve(pid + ".properties.part");
        Files.deleteIfExists(partial);
        Files.createFile(partial);
        // owner-only before the token is written
        ownerOnly(partial, "rw-------");
        Properties p = new Properties();
        p.setProperty("pid", pid);
        p.setProperty("port", String.valueOf(port));
        p.setProperty("token", token);
        p.setProperty("app", app == null ? "" : app);
        try (Writer w = Files.newBufferedWriter(partial, StandardCharsets.UTF_8)) {
            p.store(w, "huella: how to reach this app; for its user only");
        }
        Files.move(partial, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        return file;
    }

    /** Every file in the folder, as written; some may be left by an app that ended without removing its own. */
    public static List<Entry> list(Path folder) throws IOException {
        List<Entry> entries = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return entries;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.properties")) {
            for (Path f : files) {
                Properties p = new Properties();
                try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                    p.load(r);
                    entries.add(new Entry(p.getProperty("pid"), Integer.parseInt(p.getProperty("port")),
                            p.getProperty("token"), p.getProperty("app"), f));
                } catch (IOException | RuntimeException e) {
                    // a file being written, or not one of ours
                }
            }
        }
        entries.sort((a, b) -> a.pid.compareTo(b.pid));
        return entries;
    }

    private static void ownerOnly(Path path, String permissions) {
        try {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(permissions));
        } catch (UnsupportedOperationException | IOException e) {
            // not a POSIX file system: the user's home folder is the protection there
        }
    }
}
