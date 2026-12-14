package com.flynnxchh.scrcpygui.adb;

import static com.flynnxchh.scrcpygui.util.FakeProcessRunner.ok;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.util.FakeProcessRunner;
import com.flynnxchh.scrcpygui.util.LogSink;
import com.flynnxchh.scrcpygui.util.ProcessResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DeviceWatcherTest {

    /** Records log lines as "LEVEL message". */
    static final class RecordingLog implements LogSink {
        final List<String> lines = new ArrayList<>();
        public void info(String l) { lines.add("INFO " + l); }
        public void ok(String l) { lines.add("OK " + l); }
        public void warn(String l) { lines.add("WARN " + l); }
        public void error(String l) { lines.add("ERROR " + l); }
    }

    private static final List<String> DEVICES = List.of("devices", "-l");
    private static final String HEADER = "List of devices attached\r\n";
    private static final String PHONE = "R58N12ABCDE    device usb:1-4 product:a52qnsxx model:SM_A525F device:a52q\r\n";

    private final FakeProcessRunner fake = new FakeProcessRunner();
    private final RecordingLog log = new RecordingLog();
    private final List<List<Device>> published = new ArrayList<>();
    private final DeviceWatcher watcher = new DeviceWatcher(
            new AdbService(fake, AdbServiceTest.ADB, AdbServiceTest.DIR), log, Runnable::run, published::add);

    private long getpropCalls() {
        return fake.calls.stream().filter(c -> c.command().contains("shell")).count();
    }

    @Test
    void emptyStart_publishesOnceAndStaysQuiet() {
        fake.whenArgs(DEVICES, ok(HEADER + "\r\n"));

        for (int i = 0; i < 5; i++) {
            watcher.pollOnce();
        }

        assertEquals(List.of(List.of()), published);
        assertTrue(log.lines.isEmpty(), log.lines::toString);
    }

    @Test
    void publishesOnlyOnChange_andCachesGetprop() {
        fake.whenArgs(DEVICES, ok(HEADER + PHONE))
                .when(a -> a.contains("shell"), ok("samsung\nGalaxy A52\n14\n34\n"));

        watcher.pollOnce();
        watcher.pollOnce();
        watcher.pollOnce();

        assertEquals(1, published.size());
        assertEquals("Galaxy A52", published.get(0).get(0).displayName());
        assertEquals(1, getpropCalls(), "getprop only once per connection");
        assertEquals(List.of("OK Device found: Galaxy A52 (R58N12ABCDE, USB) is Connected."), log.lines);
    }

    @Test
    void disconnectEvictsCache_reconnectFetchesAgain() {
        fake.whenArgs(DEVICES, ok(HEADER + PHONE)).when(a -> a.contains("shell"), ok("samsung\nGalaxy A52\n14\n34\n"));
        watcher.pollOnce();
        fake.whenArgs(DEVICES, ok(HEADER));
        watcher.pollOnce();
        fake.whenArgs(DEVICES, ok(HEADER + PHONE));
        watcher.pollOnce();

        assertEquals(3, published.size());
        assertEquals(List.of(), published.get(1));
        assertEquals(2, getpropCalls());
        assertEquals("INFO Device disconnected: Galaxy A52 (R58N12ABCDE).", log.lines.get(1));
    }

    @Test
    void unauthorizedThenAuthorized_logsHintThenOk() {
        fake.whenArgs(DEVICES, ok(HEADER + "R58N12ABCDE    unauthorized usb:1-4 transport_id:3\r\n"));
        watcher.pollOnce();
        assertEquals(0, getpropCalls(), "no getprop for unauthorized devices");

        fake.whenArgs(DEVICES, ok(HEADER + PHONE)).when(a -> a.contains("shell"), ok("samsung\nGalaxy A52\n14\n34\n"));
        watcher.pollOnce();

        assertTrue(log.lines.get(0).startsWith("WARN Device found: R58N12ABCDE")
                && log.lines.get(0).endsWith("Unlock your phone and allow USB debugging."), log.lines::toString);
        assertEquals("OK Device changed: Galaxy A52 (R58N12ABCDE, USB) is Connected.", log.lines.get(1));
    }

    @Test
    void getpropFailure_notCached_retriedNextPoll() {
        fake.whenArgs(DEVICES, ok(HEADER + PHONE)).when(a -> a.contains("shell"), new ProcessResult(1, "", "error: closed", false));
        watcher.pollOnce();
        fake.when(a -> a.contains("shell"), ok("samsung\nGalaxy A52\n14\n34\n"));
        watcher.pollOnce();

        assertEquals(2, published.size());
        assertEquals(Optional.of("Galaxy A52"), published.get(1).get(0).model());
    }

    @Test
    void identicalErrors_loggedOnce_thenRecovery() {
        fake.whenArgs(DEVICES, new ProcessResult(-1, "", "", true));
        for (int i = 0; i < 4; i++) {
            watcher.pollOnce();
        }
        fake.whenArgs(DEVICES, ok(HEADER));
        watcher.pollOnce();

        assertEquals(List.of("ERROR List devices timed out after 6 s.", "OK adb is responding again."), log.lines);
        assertEquals(1, published.size());
    }

    @Test
    void newError_isAlsoReported_once() {
        List<String> errors = new ArrayList<>();
        DeviceWatcher w = new DeviceWatcher(new AdbService(fake, AdbServiceTest.ADB, AdbServiceTest.DIR), log,
                Runnable::run, published::add, errors::add);
        fake.whenArgs(DEVICES, new ProcessResult(-1, "", "", true));
        w.pollOnce();
        w.pollOnce();
        assertEquals(List.of("List devices timed out after 6 s."), errors);
    }

    @Test
    void stopped_publishesNothing() {
        fake.whenArgs(DEVICES, ok(HEADER + PHONE));
        watcher.stop();
        watcher.pollOnce();
        watcher.refreshNow(); // must not throw after stop

        assertTrue(published.isEmpty());
    }
}
