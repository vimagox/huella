package co.vimagox.huella.diagnostics;

import javafx.application.Platform;

/**
 * Asks the UI thread for a beat every {@value #BEAT} ms, never two at once. A beat later than the threshold means the
 * UI thread was blocked: its stack is sampled once, while it is, and the stall is reported when the beat comes, or
 * when the step that blocked it ends, whichever is first. Its cost: one tiny {@code runLater} per beat.
 */
final class Watchdog implements Runnable {

    static final long BEAT = 50;

    private final Diagnostics diagnostics;
    private final Thread ui;
    private final long threshold;
    private final Thread thread;
    private volatile boolean running = true;

    // one beat at a time; guarded by this
    private boolean pending;
    private long postedAt;
    private int postedStep;
    private StackTraceElement[] sample;
    private boolean reported;

    Watchdog(Diagnostics diagnostics, Thread ui, long threshold) {
        this.diagnostics = diagnostics;
        this.ui = ui;
        this.threshold = threshold;
        this.thread = new Thread(this, "huella-diagnostics-watchdog");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void run() {
        while (running) {
            synchronized (this) {
                long now = System.nanoTime();
                if (!pending) {
                    pending = true;
                    postedAt = now;
                    postedStep = diagnostics.step();
                    sample = null;
                    reported = false;
                    Platform.runLater(this::beat);
                } else if (sample == null && millis(now - postedAt) > threshold) {
                    sample = ui.getStackTrace();
                }
            }
            try {
                Thread.sleep(BEAT);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    // On the UI thread.
    private synchronized void beat() {
        long late = millis(System.nanoTime() - postedAt);
        if (late > threshold && !reported) {
            report(late);
        }
        pending = false;
    }

    /** On the UI thread, as a step ends: a stall still going on is this step's; reported now, with its length so far. */
    synchronized void stepEnds() {
        long late = millis(System.nanoTime() - postedAt);
        if (pending && late > threshold && !reported) {
            report(late);
        }
    }

    private void report(long late) {
        reported = true;
        if (sample != null && Frames.huellasOwn(sample)) {
            // the player's own work on the UI thread, not the app's
            return;
        }
        diagnostics.add(Finding.stall(postedStep, late, sample));
    }

    void stop() {
        running = false;
        thread.interrupt();
    }

    private static long millis(long nanos) {
        return nanos / 1_000_000L;
    }
}
