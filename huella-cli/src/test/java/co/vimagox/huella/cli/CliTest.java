package co.vimagox.huella.cli;

import co.vimagox.huella.control.Json;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The command line, against {@link FormApp} started in a JVM of its own, headless. */
public class CliTest {

    static final String SAVE = "set #name to ${name}\npress button \"Save\"\nexpect #status shows \"Saved ${name}\"\n";

    /** What a command printed and returned. */
    static final class Ran {
        final int code;
        final String out;
        final String err;

        Ran(int code, String out, String err) {
            this.code = code;
            this.out = out;
            this.err = err;
        }

        @Override
        public String toString() {
            return "exit " + code + "\n" + out + "\n--- err\n" + err;
        }
    }

    static Ran huella(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = Main.run(args, new ByteArrayInputStream(new byte[0]), Main.utf8(out), Main.utf8(err));
        return new Ran(code, new String(out.toByteArray(), StandardCharsets.UTF_8),
                new String(err.toByteArray(), StandardCharsets.UTF_8));
    }

    /** The command with the options that start {@link FormApp} (or another class) headless. */
    static String[] withApp(String app, String... args) {
        List<String> all = new ArrayList<>(Arrays.asList(args));
        all.addAll(Arrays.asList("--app", app, "--headless",
                "--classpath", System.getProperty("huella.test.classpath")));
        return all.toArray(new String[0]);
    }

    static Path file(Path dir, String name, String text) throws Exception {
        Path f = dir.resolve(name);
        Files.write(f, text.getBytes(StandardCharsets.UTF_8));
        return f;
    }

    static boolean javafx8() {
        return System.getProperty("java.specification.version").startsWith("1.");
    }

    @Test
    public void guideIsTheFormat() {
        Ran r = huella("guide");
        assertEquals(r.toString(), 0, r.code);
        assertTrue(r.out.startsWith("# Writing Huella scripts"));
        assertTrue(r.out.contains("expect T shows V"));
    }

    @Test
    public void checkReadsWithoutRunning() throws Exception {
        Path dir = Files.createTempDirectory("huella-check");
        file(dir, "a.huella", SAVE);
        file(dir, "b.huella", "press button \"Save\"\nset #name \"x\"\n");
        Ran r = huella("check", dir.toString());
        assertEquals(r.toString(), 1, r.code);
        assertTrue(r.out, r.out.contains("a.huella: 3 steps; variables [name]"));
        assertTrue(r.out, r.out.contains("b.huella: line 2"));
    }

    @Test
    public void expandWritesAScriptPerRow() throws Exception {
        Path dir = Files.createTempDirectory("huella-expand");
        Path script = file(dir, "save.huella", SAVE);
        Path table = file(dir, "names.csv", "name\nAna\n\"B, C\"\n");
        Ran r = huella("expand", script.toString(), "--table", table.toString(),
                "--out", dir.resolve("out").toString());
        assertEquals(r.toString(), 0, r.code);
        String second = Main.read(dir.resolve("out/save-2.huella"));
        assertTrue(second, second.contains("var name = \"B, C\""));
        assertTrue(second, second.contains("press   button \"Save\""));
        assertTrue(Files.exists(dir.resolve("out/save-1.huella")));
    }

    @Test
    public void runPlaysAScriptInAFreshApp() throws Exception {
        Path dir = Files.createTempDirectory("huella-run");
        Path script = file(dir, "save.huella", SAVE);
        Ran r = huella(withApp(FormApp.class.getName(), "run", script.toString(), "--var", "name=Ana"));
        assertEquals(r.toString(), 0, r.code);
        assertTrue(r.out, r.out.contains("PASS  " + script));
        assertTrue(r.out, r.out.contains("1 of 1 run passed"));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void aFailureSaysWhyAsJsonWithAPicture() throws Exception {
        Path dir = Files.createTempDirectory("huella-fail");
        Path script = file(dir, "typo.huella", "set #name to \"Ana\"\npress button \"Sve\"\n");
        Path pictures = dir.resolve("pictures");
        Ran r = huella(withApp(FormApp.class.getName(), "run", script.toString(), "--json", "--timeout", "300ms",
                "--pictures", pictures.toString()));
        assertEquals(r.toString(), 1, r.code);
        Map<String, Object> json = (Map<String, Object>) Json.parse(r.out.trim());
        assertEquals(false, json.get("passed"));
        Map<String, Object> run = (Map<String, Object>) ((List<Object>) json.get("runs")).get(0);
        Map<String, Object> report = (Map<String, Object>) run.get("report");
        assertEquals(2L, report.get("failedAt"));
        assertTrue(String.valueOf(report.get("reason")),
                String.valueOf(report.get("reason")).contains("close: button \"Save\""));
        assertTrue(Files.size(pictures.resolve("typo.png")) > 0);
    }

    @Test
    public void aTableRunsTheScriptOncePerRowEachInAFreshApp() throws Exception {
        Path dir = Files.createTempDirectory("huella-table");
        // the second row fails if the first row's text were still there
        Path script = file(dir, "save.huella", "expect #name is empty\n" + SAVE);
        Path table = file(dir, "names.csv", "name\nAna\nBea\n");
        Ran r = huella(withApp(FormApp.class.getName(), "run", dir.toString(), "--table", table.toString()));
        assertEquals(r.toString(), 0, r.code);
        assertTrue(r.out, r.out.contains("PASS  " + script + " row 2 {name=Bea}"));
        assertTrue(r.out, r.out.contains("2 of 2 runs passed"));
    }

    @Test
    public void targetsListWhatAStepCanName() throws Exception {
        Path dir = Files.createTempDirectory("huella-targets");
        Path after = file(dir, "after.huella",
                "set #name to \"Ana\"\ntoggle checkbox \"Fresh\" on\npress button \"Save\"\n");
        Ran r = huella(withApp(FormApp.class.getName(), "targets", "--after", after.toString()));
        assertEquals(r.toString(), 0, r.code);
        assertTrue(r.out, r.out.startsWith("window \"Form\", the main one: "));
        assertTrue(r.out, r.out.matches("(?s).*\n  #name +field +stable +shows \"Ana\"\n.*"));
        assertTrue(r.out, r.out.matches("(?s).*\n  checkbox \"Fresh\" +checkbox +language +shows \"Fresh\"\n.*"));
        assertTrue(r.out, r.out.contains("shows \"Saved Ana, fresh\""));
    }

    @Test
    public void anAppWithAPlainMainOnJavaFX9AndLater() throws Exception {
        Path dir = Files.createTempDirectory("huella-plain");
        Path script = file(dir, "save.huella", SAVE);
        Ran r = huella(withApp(FormApp.Plain.class.getName(), "run", script.toString(), "--var", "name=Ana"));
        if (javafx8()) {
            assertEquals(r.toString(), 1, r.code);
            assertTrue(r.out, r.out.contains("must name the Application class"));
        } else {
            assertEquals(r.toString(), 0, r.code);
        }
    }

    @Test
    public void wrongCommandsSayWhat() {
        Ran r = huella("run", "--nope");
        assertEquals(2, r.code);
        assertTrue(r.err, r.err.contains("no option --nope"));
        r = huella("run", "missing.huella");
        assertEquals(2, r.code);
        assertTrue(r.err, r.err.contains("no such file: missing.huella"));
        r = huella();
        assertEquals(2, r.code);
        assertTrue(r.err.contains("huella run SCRIPT"));
        assertFalse(huella("help").out.isEmpty());
    }

    @Test
    public void anAppThatDoesNotStartSaysWhy() throws Exception {
        Path dir = Files.createTempDirectory("huella-nostart");
        Path script = file(dir, "save.huella", SAVE);
        Ran r = huella(withApp("com.example.Missing", "run", script.toString()));
        assertEquals(r.toString(), 1, r.code);
        assertTrue(r.out, r.out.contains("the app did not start: com.example.Missing"));
    }
}
