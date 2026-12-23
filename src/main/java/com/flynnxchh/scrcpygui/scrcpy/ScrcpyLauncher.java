package com.flynnxchh.scrcpygui.scrcpy;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.util.LogSink;
import com.flynnxchh.scrcpygui.util.ProcessRunner;
import com.flynnxchh.scrcpygui.util.ToolPaths;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

/**
 * Starts and stops scrcpy, one {@link ScrcpySession} per device serial (CLAUDE.md §8). Several devices can mirror at
 * once. A USB phone also connected over Wi-Fi has two serials, so it gets two independent sessions.
 */
public final class ScrcpyLauncher {

    static final Duration RUNNING_AFTER = Duration.ofMillis(1500);
    static final Duration STOP_TIMEOUT = Duration.ofSeconds(3);
    static final int HISTORY_SIZE = 25;

    /**
     * One launch, active or over, for the session lists. A restart is a new entry.
     *
     * @param command the launched command as shown in the preview
     */
    public record HistoryEntry(String deviceName, String serial, Instant startedAt, Optional<Instant> endedAt,
                               ScrcpySession.Status status, String command) {
        /** How long it ran, up to {@code now} while it is still active. */
        public Duration duration(Instant now) {
            return Duration.between(startedAt, endedAt.orElse(now));
        }
    }

    private record Launch(String deviceName, String serial, Instant startedAt, String command,
                          ScrcpySession session) {
    }

    private final ProcessRunner runner;
    private final ToolPaths.Resolved tools;
    private final Path adb;
    private final Map<String, String> env;
    private final LogSink log;
    private final Executor uiExecutor;
    private final BiConsumer<String, ScrcpySession.Status> listener;
    private final Duration runningAfter;
    private final Duration stopTimeout;
    private final Map<String, ScrcpySession> sessions = new ConcurrentHashMap<>();
    private final List<Launch> history = new ArrayList<>(); // oldest first; guarded by itself
    private volatile boolean closed; // set by stopAll(): no new launches after the app starts closing

    /**
     * @param adb        the bundled adb; passed as the absolute {@code ADB} env var so PATH never matters (§3)
     * @param uiExecutor where {@code listener} runs ({@code Platform::runLater} in the app)
     */
    public ScrcpyLauncher(ProcessRunner runner, ToolPaths.Resolved tools, Path adb, LogSink log,
                          Executor uiExecutor, BiConsumer<String, ScrcpySession.Status> listener) {
        this(runner, tools, adb, log, uiExecutor, listener, RUNNING_AFTER, STOP_TIMEOUT);
    }

    /** Tests pass short delays so they don't wait seconds. */
    ScrcpyLauncher(ProcessRunner runner, ToolPaths.Resolved tools, Path adb, LogSink log, Executor uiExecutor,
                   BiConsumer<String, ScrcpySession.Status> listener, Duration runningAfter, Duration stopTimeout) {
        this.runner = runner;
        this.tools = tools;
        this.adb = adb.toAbsolutePath();
        this.env = Map.of("ADB", this.adb.toString());
        this.log = log;
        this.uiExecutor = uiExecutor;
        this.listener = listener;
        this.runningAfter = runningAfter;
        this.stopTimeout = stopTimeout;
    }

    public Path scrcpyDir() {
        return tools.scrcpyDir();
    }

    /** Absolute path of the adb handed to scrcpy. */
    public Path adb() {
        return adb;
    }

    /** The exact command {@link #start} would run; for the command preview. */
    public List<String> command(Device device, ScrcpyOptions options) {
        return ScrcpyCommandBuilder.build(tools.scrcpyExe(), device, options);
    }

    /**
     * Starts mirroring {@code device}. If it's already running, stops it first (restart, §8).
     * May block up to the stop timeout: never call on the FX thread.
     */
    public synchronized void start(Device device, ScrcpyOptions options) {
        if (closed) {
            return;
        }
        String serial = device.serial();
        ScrcpySession old = sessions.get(serial);
        options.recordFile().map(Path::getParent).ifPresent(dir -> {
            try {
                Files.createDirectories(dir); // scrcpy fails on a missing folder
            } catch (IOException e) {
                log.warn("[" + serial + "] Could not create the recordings folder " + dir + ": " + e.getMessage());
            }
        });
        ScrcpySession s = new ScrcpySession(serial, log,
                st -> uiExecutor.execute(() -> listener.accept(serial, st)), runningAfter, stopTimeout,
                options.recordFile());
        // The new session is shown as starting before the old one stops, so Start stays disabled during a restart.
        List<String> command = command(device, options);
        remember(new Launch(device.displayName(), serial, Instant.now(), ScrcpyCommandBuilder.preview(command), s));
        s.markStarting();
        sessions.put(serial, s);
        if (old != null && old.status().state().active()) {
            old.stop();
        }
        s.launch(runner, command, tools.scrcpyDir(), env);
    }

    private void remember(Launch l) {
        synchronized (history) {
            history.add(l);
            if (history.size() > HISTORY_SIZE) {
                // The oldest ended one: a mirror that is still running must stay listed, however old.
                history.stream().filter(h -> h.session().endedAt().isPresent()).findFirst().ifPresent(history::remove);
            }
        }
    }

    /** The last {@value #HISTORY_SIZE} launches, newest first. In memory only. */
    public List<HistoryEntry> history() {
        synchronized (history) {
            return history.reversed().stream().map(l -> {
                ScrcpySession.Status st = l.session().status(); // before endedAt, so an ended status has its end time
                return new HistoryEntry(l.deviceName(), l.serial(), l.startedAt(), l.session().endedAt(), st,
                        l.command());
            }).toList();
        }
    }

    /** Stops the session for {@code serial}, if any. Blocking: never call on the FX thread. */
    public void stop(String serial) {
        ScrcpySession s = sessions.get(serial);
        if (s != null) {
            s.stop();
        }
    }

    public ScrcpySession.Status status(String serial) {
        ScrcpySession s = sessions.get(serial);
        return s == null ? ScrcpySession.Status.IDLE : s.status();
    }

    /** The recording in progress for {@code serial}, if it's running with {@code --record}. */
    public Optional<ScrcpySession.Recording> recording(String serial) {
        ScrcpySession s = sessions.get(serial);
        return s == null ? Optional.empty() : s.recording();
    }

    /** The mirror's displayed frame rate, if scrcpy is printing it. */
    public OptionalInt mirrorFps(String serial) {
        ScrcpySession s = sessions.get(serial);
        return s == null ? OptionalInt.empty() : s.mirrorFps();
    }

    public boolean isRunning(String serial) {
        return status(serial).state().active();
    }

    /**
     * Stops every running scrcpy at once and waits for them; afterwards {@link #start} does nothing.
     * Leaves the adb server alone (§8).
     */
    public void stopAll() {
        closed = true;
        List<Thread> stoppers = sessions.values().stream()
                .filter(s -> s.status().state().active())
                .map(s -> Thread.ofVirtual().start(s::stop))
                .toList();
        for (Thread t : stoppers) {
            try {
                t.join(stopTimeout.toMillis() + 3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
