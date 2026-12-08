    package com.flynnxchh.scrcpygui.scrcpy;

import com.flynnxchh.scrcpygui.util.LogSink;
import com.flynnxchh.scrcpygui.util.ProcessRunner;
import com.flynnxchh.scrcpygui.util.RunningProcess;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/** One scrcpy process for one device serial: output to the log, state changes to a listener, stop with fallback. */
public final class ScrcpySession {

    public enum State {
        IDLE("Idle"), STARTING("Starting…"), RUNNING("Running"), STOPPED("Stopped"), ERROR("Error");

        private final String label;

        State(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public boolean active() {
            return this == STARTING || this == RUNNING;
        }
    }

    /** A state plus, once ended by itself with an error, the exit meaning and the last output lines. */
    public record Status(State state, Optional<ScrcpyExitCode> exit, List<String> tail) {
        public static final Status IDLE = new Status(State.IDLE, Optional.empty(), List.of());
    }

    static final int TAIL_LINES = 15;

    private final String serial;
    private final LogSink log;
    private final Consumer<Status> listener;
    private final Duration runningAfter;
    private final Duration stopTimeout;
    private final Deque<String> tail = new ArrayDeque<>();
    private final CompletableFuture<Status> ended = new CompletableFuture<>();

    private volatile Status status = Status.IDLE;
    private volatile boolean stopRequested;
    private volatile RunningProcess process;
    private volatile Thread reader;

    /**
     * @param runningAfter how long scrcpy must stay alive before it counts as running
     * @param stopTimeout  how long {@link #stop()} waits after destroy() before forcing
     */
    ScrcpySession(String serial, LogSink log, Consumer<Status> listener, Duration runningAfter,
                  Duration stopTimeout) {
        this.serial = serial;
        this.log = log;
        this.listener = listener;
        this.runningAfter = runningAfter;
        this.stopTimeout = stopTimeout;
    }

    /** Shows the session as starting before the launch itself, e.g. while a restart stops the old one. */
    void markStarting() {
        set(State.STARTING, Optional.empty());
    }

    /**
     * Starts scrcpy and returns at once; call {@link #markStarting()} first. A failed start ends the session in
     * ERROR instead of throwing.
     */
    void launch(ProcessRunner runner, List<String> command, Path workingDir, Map<String, String> env) {
        if (stopRequested) { // stopped (e.g. app closing) before it even started
            end(withTail(State.STOPPED, null));
            return;
        }
        log.info("[" + serial + "] Starting: " + ScrcpyCommandBuilder.preview(command));
        RunningProcess p;
        try {
            p = runner.start(command, workingDir, env);
        } catch (IOException e) {
            synchronized (tail) {
                tail.add(String.valueOf(e.getMessage()));
            }
            log.error("[" + serial + "] Could not start scrcpy: " + e.getMessage());
            end(withTail(State.ERROR, ScrcpyExitCode.START_FAILURE));
            return;
        }
        process = p;
        if (stopRequested) {
            // stop() ran while runner.start() was busy and saw no process yet; kill it here so it can't be orphaned.
            p.destroy();
        }
        reader = Thread.ofVirtual().name("scrcpy-out-" + serial).start(() -> readOutput(p));
        Thread.ofVirtual().start(() -> {
            sleep(runningAfter);
            synchronized (this) {
                if (status.state() == State.STARTING && p.isAlive()) {
                    set(State.RUNNING, Optional.empty());
                }
            }
        });
        // Driven by the exit, not by end-of-output: a child adb server can inherit the pipe and keep it open.
        p.onExit().thenAccept(this::finish);
    }

    private void readOutput(RunningProcess p) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.output(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                synchronized (tail) {
                    tail.addLast(line);
                    if (tail.size() > TAIL_LINES) {
                        tail.removeFirst();
                    }
                }
                log.info("[" + serial + "] " + line);
            }
        } catch (IOException e) {
            // the pipe closes when the process is killed; nothing to report
        }
    }

    private void finish(int code) {
        Thread r = reader;
        if (r != null) {
            try {
                r.join(1000); // let the last lines (usually the error) reach the tail first
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        ScrcpyExitCode exit = ScrcpyExitCode.fromCode(code);
        if (stopRequested) {
            log.ok("[" + serial + "] Mirroring stopped.");
            end(withTail(State.STOPPED, null));
        } else if (exit == ScrcpyExitCode.NORMAL) {
            log.info("[" + serial + "] " + exit.message());
            end(withTail(State.STOPPED, null));
        } else {
            Status s = withTail(State.ERROR, exit);
            List<String> last = s.tail().subList(Math.max(0, s.tail().size() - 3), s.tail().size());
            log.error("[" + serial + "] " + exit.message() + " (exit code " + code + ")"
                    + (last.isEmpty() ? "" : " Last output: " + String.join(" | ", last)));
            end(s);
        }
    }

    /**
     * Asks scrcpy to close, then forces it after the stop timeout. Blocking: never call on the FX thread.
     * Ends in STOPPED whatever exit code the kill produces.
     */
    public void stop() {
        stopRequested = true;
        RunningProcess p = process;
        if (p == null || !p.isAlive()) {
            return;
        }
        log.info("[" + serial + "] Stopping…");
        p.destroy();
        try {
            p.onExit().get(stopTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            log.warn("[" + serial + "] scrcpy didn't close within " + stopTimeout.toSeconds() + " s, forcing it.");
            p.destroyForcibly();
        } catch (Exception e) {
            p.destroyForcibly();
        }
        try {
            ended.get(stopTimeout.toMillis() + 2000, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            log.warn("[" + serial + "] scrcpy may still be running: " + e);
        }
    }

    public Status status() {
        return status;
    }

    private Status withTail(State state, ScrcpyExitCode exit) {
        synchronized (tail) {
            return new Status(state, Optional.ofNullable(exit), List.copyOf(tail));
        }
    }

    private synchronized void set(State state, Optional<ScrcpyExitCode> exit) {
        status = new Status(state, exit, List.of());
        listener.accept(status);
    }

    private synchronized void end(Status s) {
        status = s;
        listener.accept(s);
        ended.complete(s);
    }

    private static void sleep(Duration d) {
        try {
            Thread.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
