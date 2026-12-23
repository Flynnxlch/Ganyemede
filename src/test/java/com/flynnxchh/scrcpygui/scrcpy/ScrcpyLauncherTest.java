package com.flynnxchh.scrcpygui.scrcpy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession.State;
import com.flynnxchh.scrcpygui.util.BinaryProcessResult;
import com.flynnxchh.scrcpygui.util.FakeProcess;
import com.flynnxchh.scrcpygui.util.FakeProcessRunner;
import com.flynnxchh.scrcpygui.util.LogSink;
import com.flynnxchh.scrcpygui.util.ProcessResult;
import com.flynnxchh.scrcpygui.util.ProcessRunner;
import com.flynnxchh.scrcpygui.util.RunningProcess;
import com.flynnxchh.scrcpygui.util.ToolPaths;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** No real processes and no JavaFX: a fake runner, zero "running" delay and a short stop timeout. */
class ScrcpyLauncherTest {

    static final Path DIR = Path.of("C:/Users/me/project fork/Drop/scrcpy-win64-v5.0.1").toAbsolutePath();
    static final Device A = phone("SERIAL_A");
    static final Device B = phone("SERIAL_B");

    /** Thread-safe: session output arrives on virtual threads. */
    static final class RecordingLog implements LogSink {
        final List<String> lines = new CopyOnWriteArrayList<>();
        public void info(String l) { lines.add("INFO " + l); }
        public void ok(String l) { lines.add("OK " + l); }
        public void warn(String l) { lines.add("WARN " + l); }
        public void error(String l) { lines.add("ERROR " + l); }
    }

    private final FakeProcessRunner fake = new FakeProcessRunner();
    private final RecordingLog log = new RecordingLog();
    private final List<String> events = new CopyOnWriteArrayList<>(); // "serial STATE"
    private final ScrcpyLauncher launcher = new ScrcpyLauncher(fake, new ToolPaths.Resolved(DIR.resolve("scrcpy.exe"), DIR.resolve("adb.exe"), List.of()),
            DIR.resolve("adb.exe"), log, Runnable::run, (s, st) -> events.add(s + " " + st.state()),
            Duration.ZERO, Duration.ofMillis(100));

    private static Device phone(String serial) {
        return Device.listed(serial, DeviceState.DEVICE, Optional.of("Pixel_7"), Optional.empty(), Optional.empty());
    }

    /** Polls because state changes come from background threads. */
    private void await(String serial, State want) throws InterruptedException {
        long end = System.nanoTime() + Duration.ofSeconds(3).toNanos();
        while (launcher.status(serial).state() != want) {
            if (System.nanoTime() > end) {
                throw new AssertionError(serial + " is " + launcher.status(serial).state() + ", wanted " + want
                        + "; events " + events + "; log " + log.lines);
            }
            Thread.sleep(5);
        }
    }

    @Test
    void launchesInScrcpyDirWithAbsoluteAdbEnv() throws Exception {
        fake.nextStart(new FakeProcess(""));
        launcher.start(A, ScrcpyOptions.defaults());

        FakeProcessRunner.Started s = fake.started.get(0);
        assertEquals(DIR, s.workingDir());
        assertEquals(Map.of("ADB", DIR.resolve("adb.exe").toString()), s.env());
        assertEquals(launcher.command(A, ScrcpyOptions.defaults()), s.command());
        assertEquals(DIR.resolve("scrcpy.exe").toString(), s.command().get(0));
        await("SERIAL_A", State.RUNNING);
        assertTrue(launcher.isRunning("SERIAL_A"));
        assertEquals("SERIAL_A STARTING", events.get(0));
    }

    @Test
    void streamsOutputWithSerialPrefix() throws Exception {
        FakeProcess p = new FakeProcess("INFO: Renderer: direct3d\r\nINFO: Texture: 1080x2400\n");
        fake.nextStart(p);
        launcher.start(A, ScrcpyOptions.defaults());
        await("SERIAL_A", State.RUNNING);
        p.exit(0);
        await("SERIAL_A", State.STOPPED);

        assertTrue(log.lines.contains("INFO [SERIAL_A] INFO: Renderer: direct3d"), log.lines::toString);
        assertTrue(log.lines.contains("INFO [SERIAL_A] INFO: Texture: 1080x2400"), log.lines::toString);
    }

    @Test
    void fpsLines_giveMirrorFps_andStayOutOfLogAndTail() throws Exception {
        FakeProcess p = new FakeProcess("INFO: FPS counter started\nINFO: 58 fps\nINFO: 57 fps (+3 frames skipped)\n"
                + "ERROR: lost at 57 fps\n");
        fake.nextStart(p);
        assertTrue(launcher.mirrorFps("SERIAL_A").isEmpty());
        launcher.start(A, ScrcpyOptions.defaults());
        await("SERIAL_A", State.RUNNING);
        long end = System.nanoTime() + Duration.ofSeconds(3).toNanos();
        while (log.lines.stream().noneMatch(l -> l.contains("lost at")) && System.nanoTime() < end) {
            Thread.sleep(5);
        }
        assertEquals(57, launcher.mirrorFps("SERIAL_A").orElseThrow());
        p.exit(1);
        await("SERIAL_A", State.ERROR);

        assertTrue(launcher.mirrorFps("SERIAL_A").isEmpty());
        assertEquals(List.of("ERROR: lost at 57 fps"), launcher.status("SERIAL_A").tail());
        assertTrue(log.lines.stream().noneMatch(l -> l.contains("FPS counter") || l.contains("58 fps")), log.lines::toString);
    }

    @Test
    void naturalExit0_isStopped_withoutError() throws Exception {
        FakeProcess p = new FakeProcess("");
        fake.nextStart(p);
        launcher.start(A, ScrcpyOptions.defaults());
        p.exit(0);
        await("SERIAL_A", State.STOPPED);

        assertTrue(launcher.status("SERIAL_A").exit().isEmpty());
        assertTrue(log.lines.stream().noneMatch(l -> l.startsWith("ERROR")), log.lines::toString);
    }

    @Test
    void naturalExit1_isStartFailure_withTail() throws Exception {
        FakeProcess p = new FakeProcess("INFO: scrcpy 5.0.1\nERROR: Could not open video stream\n");
        fake.nextStart(p);
        launcher.start(A, ScrcpyOptions.defaults());
        p.exit(1);
        await("SERIAL_A", State.ERROR);

        ScrcpySession.Status st = launcher.status("SERIAL_A");
        assertEquals(Optional.of(ScrcpyExitCode.START_FAILURE), st.exit());
        assertEquals(List.of("INFO: scrcpy 5.0.1", "ERROR: Could not open video stream"), st.tail());
        assertTrue(log.lines.stream().anyMatch(l -> l.startsWith("ERROR [SERIAL_A]")
                && l.contains("exit code 1") && l.contains("Could not open video stream")), log.lines::toString);
    }

    @Test
    void naturalExit2_isDeviceDisconnected() throws Exception {
        FakeProcess p = new FakeProcess("");
        fake.nextStart(p);
        launcher.start(A, ScrcpyOptions.defaults());
        await("SERIAL_A", State.RUNNING);
        p.exit(2);
        await("SERIAL_A", State.ERROR);
        assertEquals(Optional.of(ScrcpyExitCode.DEVICE_DISCONNECTED), launcher.status("SERIAL_A").exit());
    }

    @Test
    void stop_destroys_andEndsStoppedDespiteKillExitCode() throws Exception {
        FakeProcess p = new FakeProcess("");
        fake.nextStart(p);
        launcher.start(A, ScrcpyOptions.defaults());
        await("SERIAL_A", State.RUNNING);

        launcher.stop("SERIAL_A");

        assertTrue(p.destroyCalled);
        assertFalse(p.destroyForciblyCalled);
        assertEquals(State.STOPPED, launcher.status("SERIAL_A").state());
        assertTrue(log.lines.stream().noneMatch(l -> l.startsWith("ERROR")), log.lines::toString);
    }

    @Test
    void stop_forcesProcessThatIgnoresDestroy() throws Exception {
        FakeProcess p = new FakeProcess("");
        p.ignoresDestroy = true;
        fake.nextStart(p);
        launcher.start(A, ScrcpyOptions.defaults());

        launcher.stop("SERIAL_A");

        assertTrue(p.destroyCalled);
        assertTrue(p.destroyForciblyCalled);
        assertEquals(State.STOPPED, launcher.status("SERIAL_A").state());
        assertTrue(log.lines.stream().anyMatch(l -> l.startsWith("WARN") && l.contains("forcing")), log.lines::toString);
    }

    @Test
    void startFailure_endsInError() {
        fake.nextStartFails(new IOException("Cannot run program \"scrcpy.exe\": error=2"));
        launcher.start(A, ScrcpyOptions.defaults());

        ScrcpySession.Status st = launcher.status("SERIAL_A");
        assertEquals(State.ERROR, st.state());
        assertEquals(Optional.of(ScrcpyExitCode.START_FAILURE), st.exit());
        assertEquals(List.of("SERIAL_A STARTING", "SERIAL_A ERROR"), events);
    }

    @Test
    void twoDevices_independent_andStopAllStopsEveryone() throws Exception {
        FakeProcess pa = new FakeProcess("");
        FakeProcess pb = new FakeProcess("");
        fake.nextStart(pa).nextStart(pb);
        launcher.start(A, ScrcpyOptions.defaults());
        launcher.start(B, ScrcpyOptions.defaults());
        await("SERIAL_A", State.RUNNING);
        await("SERIAL_B", State.RUNNING);

        launcher.stop("SERIAL_A");
        assertEquals(State.STOPPED, launcher.status("SERIAL_A").state());
        assertTrue(launcher.isRunning("SERIAL_B"));
        assertFalse(pb.destroyCalled);

        FakeProcess pa2 = new FakeProcess("");
        fake.nextStart(pa2);
        launcher.start(A, ScrcpyOptions.defaults());
        await("SERIAL_A", State.RUNNING);

        launcher.stopAll();
        assertEquals(State.STOPPED, launcher.status("SERIAL_A").state());
        assertEquals(State.STOPPED, launcher.status("SERIAL_B").state());
        assertTrue(pa2.destroyCalled && pb.destroyCalled);
    }

    @Test
    void startWhileRunning_restarts_andNeverLooksStoppedMeanwhile() throws Exception {
        FakeProcess first = new FakeProcess("");
        FakeProcess second = new FakeProcess("");
        fake.nextStart(first).nextStart(second);
        List<State> seenByUi = new CopyOnWriteArrayList<>(); // what the UI reads on each event (drives Start)
        ScrcpyLauncher l = new ScrcpyLauncher(fake, new ToolPaths.Resolved(DIR.resolve("scrcpy.exe"), DIR.resolve("adb.exe"), List.of()), DIR.resolve("adb.exe"),
                log, Runnable::run, (s, st) -> seenByUi.add(this.restartLauncher.get().status(s).state()),
                Duration.ZERO, Duration.ofMillis(100));
        restartLauncher.set(l);
        l.start(A, ScrcpyOptions.defaults());
        while (l.status("SERIAL_A").state() != State.RUNNING) {
            Thread.sleep(5);
        }
        seenByUi.clear();

        l.start(A, ScrcpyOptions.defaults());

        assertTrue(first.destroyCalled);
        assertEquals(2, fake.started.size());
        assertFalse(seenByUi.contains(State.STOPPED), seenByUi::toString); // old session's STOPPED is hidden
        l.stopAll();
    }

    private final AtomicReference<ScrcpyLauncher> restartLauncher = new AtomicReference<>();

    @Test
    void stopWhileRunnerIsStarting_killsTheProcess() {
        FakeProcess p = new FakeProcess("");
        AtomicReference<ScrcpyLauncher> self = new AtomicReference<>();
        ProcessRunner slowStart = new ProcessRunner() {
            public com.flynnxchh.scrcpygui.util.InteractiveProcess startInteractive(List<String> c, Path d,
                    Map<String, String> e) throws IOException { return fake.startInteractive(c, d, e); }
            public ProcessResult run(List<String> c, Path d, Map<String, String> e, Duration t) {
                throw new UnsupportedOperationException();
            }

            public BinaryProcessResult runBinary(List<String> c, Path d, Map<String, String> e, Duration t) {
                throw new UnsupportedOperationException();
            }

            public RunningProcess start(List<String> c, Path d, Map<String, String> e) {
                self.get().stop("SERIAL_A"); // Stop clicked while scrcpy.exe is still being created
                return p;
            }
        };
        ScrcpyLauncher l = new ScrcpyLauncher(slowStart, new ToolPaths.Resolved(DIR.resolve("scrcpy.exe"), DIR.resolve("adb.exe"), List.of()),
                DIR.resolve("adb.exe"), log, Runnable::run, (s, st) -> { }, Duration.ZERO, Duration.ofMillis(100));
        self.set(l);

        l.start(A, ScrcpyOptions.defaults());

        assertTrue(p.destroyCalled);
        assertEquals(State.STOPPED, l.status("SERIAL_A").state());
    }

    @Test
    void afterStopAll_startDoesNothing() {
        launcher.stopAll();
        launcher.start(A, ScrcpyOptions.defaults());
        assertTrue(fake.started.isEmpty());
        assertEquals(State.IDLE, launcher.status("SERIAL_A").state());
    }

    @Test
    void unknownSerial_isIdle() {
        assertEquals(State.IDLE, launcher.status("nope").state());
        launcher.stop("nope"); // no-op
        launcher.stopAll();
    }

    @TempDir Path tmp;

    @Test
    void recording_createsFolder_tracksStart_andLogsSavedFile() throws Exception {
        Path file = tmp.resolve("Videos/ScrcpyGUI/Pixel_7_20261209_070503.mp4");
        FakeProcess p = new FakeProcess("");
        fake.nextStart(p);
        ScrcpyOptions o = ScrcpyOptions.defaults().toBuilder()
                .record(file, ScrcpyOptions.RecordFormat.MP4, false).build();

        launcher.start(A, o);

        assertTrue(Files.isDirectory(file.getParent()), "folder exists before scrcpy runs");
        assertTrue(fake.started.get(0).command().contains("--record=" + file));
        await("SERIAL_A", State.RUNNING);
        assertEquals(file, launcher.recording("SERIAL_A").orElseThrow().file());
        assertTrue(launcher.recording("SERIAL_B").isEmpty());

        Files.write(file, new byte[] {1, 2, 3}); // what scrcpy would have written
        p.exit(0);
        await("SERIAL_A", State.STOPPED);
        assertTrue(launcher.recording("SERIAL_A").isEmpty(), "no timer once stopped");
        assertTrue(log.lines.contains("OK [SERIAL_A] Saved recording: " + file), log.lines::toString);
    }

    @Test
    void recording_emptyFile_warns() throws Exception {
        Path file = tmp.resolve("x.mkv");
        FakeProcess p = new FakeProcess("");
        fake.nextStart(p);
        launcher.start(A, ScrcpyOptions.defaults().toBuilder()
                .record(file, ScrcpyOptions.RecordFormat.MKV, true).build());
        await("SERIAL_A", State.RUNNING);
        p.exit(1);
        await("SERIAL_A", State.ERROR);
        assertTrue(log.lines.stream().anyMatch(l -> l.startsWith("WARN [SERIAL_A] No recording was saved")),
                log.lines::toString);
    }

    @Test
    void noRecording_noRecordingInfo() throws Exception {
        fake.nextStart(new FakeProcess(""));
        launcher.start(A, ScrcpyOptions.defaults());
        await("SERIAL_A", State.RUNNING);
        assertTrue(launcher.recording("SERIAL_A").isEmpty());
    }

    @Test
    void history_newestFirst_withEndAndRawExitCode() throws Exception {
        FakeProcess pa = new FakeProcess("");
        fake.nextStart(pa).nextStart(new FakeProcess(""));
        launcher.start(A, ScrcpyOptions.defaults());
        launcher.start(B, ScrcpyOptions.defaults());
        await("SERIAL_B", State.RUNNING);
        pa.exit(-1073741515);
        await("SERIAL_A", State.ERROR);

        List<ScrcpyLauncher.HistoryEntry> h = launcher.history();

        assertEquals(List.of("SERIAL_B", "SERIAL_A"), h.stream().map(ScrcpyLauncher.HistoryEntry::serial).toList());
        assertEquals("Pixel 7", h.get(1).deviceName());
        assertEquals(-1073741515, h.get(1).status().code().orElseThrow());
        assertTrue(h.get(1).command().contains("--serial=SERIAL_A"));
        assertEquals(h.get(1).duration(h.get(1).startedAt()), h.get(1).duration(h.get(1).startedAt().plusSeconds(99)),
                "an ended session's duration is fixed");
        assertTrue(h.get(0).endedAt().isEmpty());
        assertEquals(Duration.ofSeconds(99), h.get(0).duration(h.get(0).startedAt().plusSeconds(99)));
    }

    @Test
    void history_isCapped_butNeverDropsARunningSession() throws Exception {
        fake.nextStart(new FakeProcess(""));
        launcher.start(A, ScrcpyOptions.defaults());
        await("SERIAL_A", State.RUNNING);
        for (int i = 0; i < ScrcpyLauncher.HISTORY_SIZE + 5; i++) {
            fake.nextStartFails(new IOException("no"));
            launcher.start(B, ScrcpyOptions.defaults());
        }

        List<ScrcpyLauncher.HistoryEntry> h = launcher.history();

        assertEquals(ScrcpyLauncher.HISTORY_SIZE, h.size());
        assertEquals("SERIAL_A", h.get(h.size() - 1).serial());
    }
}
