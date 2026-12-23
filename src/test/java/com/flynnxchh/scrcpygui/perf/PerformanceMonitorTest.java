package com.flynnxchh.scrcpygui.perf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Metric;
import com.flynnxchh.scrcpygui.util.FakeShell;
import java.io.IOException;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The real loops against a scripted phone whose game runs at 60 fps. */
class PerformanceMonitorTest {

    private static final long FRAME = 16_666_667;
    private static final String GAME = "com.example.game";

    private final List<FakeShell> shells = new CopyOnWriteArrayList<>();
    private final List<PerfSnapshot> seen = new CopyOnWriteArrayList<>();
    private final List<String> warnings = new CopyOnWriteArrayList<>();
    private volatile boolean latencyWorks = true;
    private volatile boolean blocked;
    private final PerformanceMonitor monitor = new PerformanceMonitor(() -> {
        FakeShell s = new FakeShell(this::answer);
        shells.add(s);
        return s;
    }, () -> OptionalInt.of(58), seen::add, warnings::add);

    @AfterEach
    void close() {
        monitor.close();
    }

    /** Runs each line of the command like the phone would. */
    private String answer(String command) {
        StringBuilder out = new StringBuilder();
        long now = System.nanoTime();
        for (String line : command.split("\n")) {
            if (line.startsWith("echo @")) {
                out.append(line.substring(5)).append('\n');
            } else if (line.equals("cat /proc/uptime")) {
                out.append(now / 1e9).append(" 1.0\n");
            } else if (line.contains("mFocusedApp")) {
                out.append("  mFocusedApp=ActivityRecord{1 u0 " + GAME + "/.Main t1}\n");
            } else if (line.endsWith("--list")) {
                out.append("SurfaceView[" + GAME + "/.Main](BLAST)#7\n" + GAME + "/.Main#6\n");
            } else if (line.contains("--latency 'SurfaceView") && latencyWorks) {
                out.append(FRAME).append('\n');
                for (long f = now / FRAME - 60; f <= now / FRAME; f++) {
                    out.append("1\t").append(f * FRAME).append("\t1\n");
                }
            } else if (line.contains("--latency")) {
                out.append(FRAME).append('\n');
            } else if (line.contains("--timestats -dump")) {
                out.append("layerName = " + GAME + "/.Main#6\ntotalFrames = ").append(now / FRAME).append('\n');
            } else if (blocked) {
                out.append("Permission denied\n");
            } else if (line.contains("/proc/stat")) {
                long ticks = now / 10_000_000;
                out.append("cpu  ").append(ticks).append(" 0 0 ").append(3 * ticks).append(" 0 0 0 0 0 0\n");
            } else if (line.equals("cat /proc/meminfo")) {
                out.append("MemTotal: 1000 kB\nMemAvailable: 400 kB\n");
            } else if (line.equals("cat /proc/net/dev")) {
                out.append("wlan0: ").append(now / 1000).append(" 0 0 0 0 0 0 0 5 0 0 0 0 0 0 0\n");
            } else if (line.startsWith("dumpsys connectivity")) {
                out.append("Active default network: 100\n  NetworkAgentInfo{network{100}  ni{WIFI CONNECTED extra: }\n");
            } else if (line.equals("dumpsys battery")) {
                out.append("  USB powered: true\n  level: 84\n  temperature: 365\n");
            }
        }
        return out.toString();
    }

    private PerfSnapshot await(Predicate<PerfSnapshot> wanted) throws InterruptedException {
        long end = System.nanoTime() + 20_000_000_000L;
        while (System.nanoTime() < end) {
            if (!seen.isEmpty() && wanted.test(seen.getLast())) {
                return seen.getLast();
            }
            Thread.sleep(20);
        }
        throw new AssertionError("last: " + (seen.isEmpty() ? null : seen.getLast()) + " " + warnings);
    }

    private long sent(String part) {
        return shells.stream().flatMap(s -> s.commands.stream()).filter(c -> c.contains(part)).count();
    }

    @Test
    void readsEverything_withTwoShells_andClosesThem() throws Exception {
        monitor.start();
        PerfSnapshot s = await(p -> p.frames().isPresent() && p.frames().get().fps() > 55 && p.cpu().isPresent()
                && p.network().isPresent() && p.memory().isPresent() && p.battery().isPresent() && p.connection().isPresent());
        assertEquals("Wi-Fi", s.connection().get());
        assertEquals(GAME, s.app());
        assertEquals(58, s.mirrorFps().orElseThrow());
        assertEquals(25, s.cpu().get().total(), 3);
        assertEquals(60, s.memory().get().other());
        assertTrue(s.network().get().down() > 500_000);
        assertTrue(s.battery().get().charging());
        assertFalse(s.unavailable().contains(Metric.MEMORY));
        assertEquals(2, shells.size());

        monitor.close();
        assertTrue(shells.stream().noneMatch(FakeShell::isAlive));
        assertEquals(0, sent("--timestats"), "never touched when --latency works");
        Thread.sleep(700); // a step already under way may still report
        int count = seen.size();
        Thread.sleep(700);
        assertEquals(count, seen.size(), "stopped");
        assertEquals(List.of(), warnings);
    }

    @Test
    void withoutFrameTimes_countsFrames_andTurnsCountingOffAgain() throws Exception {
        latencyWorks = false;
        monitor.start();
        PerfSnapshot s = await(p -> p.frames().isPresent() && p.frames().get().fps() > 50);
        assertTrue(s.frames().get().jank().isEmpty());
        monitor.close();
        assertTrue(shells.getLast().commands.contains("dumpsys SurfaceFlinger --timestats -disable"));
        assertTrue(shells.stream().noneMatch(FakeShell::isAlive));
    }

    @Test
    void blockedMetrics_areUnavailable_framesStillWork() throws Exception {
        blocked = true;
        monitor.start();
        Set<Metric> expected = Set.of(Metric.CPU, Metric.MEMORY, Metric.NETWORK, Metric.BATTERY);
        PerfSnapshot s = await(p -> p.unavailable().containsAll(expected) && p.frames().isPresent());
        assertTrue(s.cpu().isEmpty() && s.memory().isEmpty() && s.network().isEmpty() && s.battery().isEmpty());
        assertEquals(List.of(), warnings);
    }

    @Test
    void noShell_reportsNothingKnown() throws Exception {
        try (PerformanceMonitor m = new PerformanceMonitor(() -> {
            throw new IOException("adb is gone");
        }, OptionalInt::empty, seen::add, warnings::add)) {
            m.start();
            PerfSnapshot s = await(p -> true);
            assertTrue(s.frames().isEmpty() && s.cpu().isEmpty() && s.mirrorFps().isEmpty());
        }
    }
}
