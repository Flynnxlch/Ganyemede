    package com.flynnxchh.scrcpygui.scrcpy;

import com.flynnxchh.scrcpygui.util.LogSink;
import com.flynnxchh.scrcpygui.util.ProcessRunner;
import com.flynnxchh.scrcpygui.util.RunningProcess;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    /**
     * A state plus, once ended by itself with an error, the exit meaning and the last output lines.
     *
     * @param code the raw exit code behind {@code exit}; empty when scrcpy.exe couldn't be started at all
     */
    public record Status(State state, Optional<ScrcpyExitCode> exit, OptionalInt code, List<String> tail) {
        public static final Status IDLE = new Status(State.IDLE, Optional.empty(), OptionalInt.empty(), List.of());
    }

    /** An active recording: where it goes and when scrcpy started running (for the elapsed time). */
    public record Recording(Path file, Instant since) {
    }

    static final int TAIL_LINES = 15;
    /** {@code --print-fps} output, e.g. "INFO: 60 fps (+2 frames skipped)"; group 1 is empty for started/stopped. */
    private static final Pattern FPS_LINE = Pattern.compile(
            "(?:INFO: )?(?:(\\d+) fps(?: \\(\\+\\d+ frames skipped\\))?|FPS counter (?:started|stopped))");
    /** scrcpy prints one line per second; without one for this long (e.g. --no-window) there is no mirror FPS. */
    private static final Duration FPS_FRESH = Duration.ofSeconds(3);

    private record MirrorFps(int fps, Instant at) {
    }

    private final String serial;
    private final LogSink log;
    private final Consumer<Status> listener;
    private final Duration runningAfter;
    private final Duration stopTimeout;
    private final Optional<Path> recordFile;
    private final Deque<String> tail = new ArrayDeque<>();
    private final CompletableFuture<Status> ended = new CompletableFuture<>();

    private volatile Status status = Status.IDLE;
    private volatile boolean stopRequested;
    private volatile RunningProcess process;
    private volatile Thread reader;
    private volatile Instant runningSince;
    private volatile MirrorFps mirrorFps;
    private volatile Instant endedAt;

    /**
     * @param runningAfter how long scrcpy must stay alive before it counts as running
     * @param stopTimeout  how long {@link #stop()} waits after destroy() before forcing
     * @param recordFile   the {@code --record} file of this launch, if any
     */
    ScrcpySession(String serial, LogSink log, Consumer<Status> listener, Duration runningAfter,
                  Duration stopTimeout, Optional<Path> recordFile) {
        this.serial = serial;
        this.recordFile = recordFile;
        this.log = log;
        this.listener = listener;
        this.runningAfter = runningAfter;
        this.stopTimeout = stopTimeout;
    }

    /** Shows the session as starting before the launch itself, e.g. while a restart stops the old one. */
    void markStarting() {
        set(State.STARTING);
    }

    /**
     * Starts scrcpy and returns at once; call {@link #markStarting()} first. A failed start ends the session in
     * ERROR instead of throwing.
     */
    void launch(ProcessRunner runner, List<String> command, Path workingDir, Map<String, String> env) {
        if (stopRequested) { // stopped (e.g. app closing) before it even started
            end(withTail(State.STOPPED, null, OptionalInt.empty()));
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
            end(withTail(State.ERROR, ScrcpyExitCode.START_FAILURE, OptionalInt.empty()));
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
                    runningSince = Instant.now(); // before the listener runs, so the UI sees it with RUNNING
                    set(State.RUNNING);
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
                Matcher fps = FPS_LINE.matcher(line.strip());
                if (fps.matches()) { // one per second: would bury the log and push real errors out of the tail
                    if (fps.group(1) != null) {
                        mirrorFps = new MirrorFps(Integer.parseInt(fps.group(1)), Instant.now());
                    }
                    continue;
                }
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
        recordFile.ifPresent(this::reportRecording);
        if (stopRequested) {
            log.ok("[" + serial + "] Mirroring stopped.");
            end(withTail(State.STOPPED, null, OptionalInt.empty()));
        } else if (exit == ScrcpyExitCode.NORMAL) {
            log.info("[" + serial + "] " + exit.message());
            end(withTail(State.STOPPED, null, OptionalInt.empty()));
        } else {
            Status s = withTail(State.ERROR, exit, OptionalInt.of(code));
            List<String> last = s.tail().subList(Math.max(0, s.tail().size() - 3), s.tail().size());
            log.error("[" + serial + "] " + exit.message() + " (exit code " + code + ")"
                    + (last.isEmpty() ? "" : " Last output: " + String.join(" | ", last)));
            end(s);
        }
    }

    private void reportRecording(Path file) {
        long size;
        try {
            size = Files.exists(file) ? Files.size(file) : 0;
        } catch (IOException e) {
            size = 0;
        }
        if (size > 0) {
            log.ok("[" + serial + "] Saved recording: " + file);
        } else {
            log.warn("[" + serial + "] No recording was saved (" + file + " is missing or empty). "
                    + "See the scrcpy output above.");
        }
    }

    /** What the mirror window displays per second, from {@code --print-fps}; empty when nothing recent was printed. */
    OptionalInt mirrorFps() {
        MirrorFps m = mirrorFps;
        return m != null && status.state().active() && m.at().isAfter(Instant.now().minus(FPS_FRESH))
                ? OptionalInt.of(m.fps()) : OptionalInt.empty();
    }

    /** The recording in progress, while the session is running with {@code --record}. */
    public Optional<Recording> recording() {
        Instant since = runningSince;
        return recordFile.isPresent() && since != null && status.state() == State.RUNNING
                ? Optional.of(new Recording(recordFile.get(), since)) : Optional.empty();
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

    /** When the session ended; empty while it is active. */
    Optional<Instant> endedAt() {
        return Optional.ofNullable(endedAt);
    }

    private Status withTail(State state, ScrcpyExitCode exit, OptionalInt code) {
        synchronized (tail) {
            return new Status(state, Optional.ofNullable(exit), code, List.copyOf(tail));
        }
    }

    private synchronized void set(State state) {
        status = new Status(state, Optional.empty(), OptionalInt.empty(), List.of());
        listener.accept(status);
    }

    private synchronized void end(Status s) {
        endedAt = Instant.now(); // before status, so an ended session always has its end time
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
