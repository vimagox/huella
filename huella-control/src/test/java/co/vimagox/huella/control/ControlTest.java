package co.vimagox.huella.control;

import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.Writer;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The control an app opens itself: its file, its token, its answers and its end, on every JavaFX. */
public class ControlTest {

    private Stage stage;
    private Control control;

    @Before
    public void showTheApp() throws Exception {
        FxToolkit.registerPrimaryStage();
        stage = WaitForAsyncUtils.asyncFx(() -> {
            TextField name = new TextField();
            name.setId("name");
            Label status = new Label("Ready");
            status.setId("status");
            Stage s = new Stage();
            s.setTitle("Form");
            s.setScene(new Scene(new VBox(8, name, status), 240, 120));
            s.show();
            return s;
        }).get(30, TimeUnit.SECONDS);
    }

    @After
    public void closeTheApp() throws Exception {
        if (control != null) {
            control.close();
        }
        WaitForAsyncUtils.asyncFx(() -> stage.close()).get(30, TimeUnit.SECONDS);
    }

    @Test
    public void itAnswersOnlyTheClientWithTheToken() throws Exception {
        Path folder = Files.createTempDirectory("huella-control");
        ByteArrayOutputStream log = new ByteArrayOutputStream();
        control = Control.start(stage, folder, new PrintStream(log, true, "UTF-8"));

        List<Attachments.Entry> entries = Attachments.list(folder);
        assertEquals(1, entries.size());
        Attachments.Entry entry = entries.get(0);
        assertEquals(Control.pid(), entry.pid);
        assertTrue(entry.pid, entry.pid.matches("\\d+"));
        assertEquals(control.file(), entry.file);
        assertTrue(new String(log.toByteArray(), StandardCharsets.UTF_8).contains("huella --attach " + entry.pid));

        try (Socket s = new Socket(InetAddress.getLoopbackAddress(), entry.port)) {
            Writer w = new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8);
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            w.write(entry.token + "\n");
            w.flush();
            assertTrue(r.readLine().contains("\"ready\":true"));
            w.write("{\"op\":\"targets\"}\n");
            w.flush();
            String targets = r.readLine();
            assertTrue(targets, targets.contains("#name") && targets.contains("Form"));
            w.write("{\"op\":\"quit\"}\n");
            w.flush();
            assertEquals("{\"bye\":true}", r.readLine());
        }
        assertTrue("a client leaving does not end the app", stage.isShowing());

        try (Socket s = new Socket(InetAddress.getLoopbackAddress(), entry.port)) {
            Writer w = new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8);
            w.write("not the token\n{\"op\":\"targets\"}\n");
            w.flush();
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            assertEquals("{\"ready\":false,\"error\":\"not the token of this app\"}", r.readLine());
            assertNull(r.readLine());
        }

        control.close();
        assertFalse("closing removes the file", Files.exists(entry.file));
        control = null;
    }
}
