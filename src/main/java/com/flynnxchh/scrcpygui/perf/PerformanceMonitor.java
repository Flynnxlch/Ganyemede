package com.flynnxchh.scrcpygui.perf;

import static com.flynnxchh.scrcpygui.perf.AdbShellSession.quote;

import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Battery;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Cpu;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Memory;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Metric;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Network;
import com.flynnxchh.scrcpygui.perf.SurfaceFlingerParser.Latency;
import com.flynnxchh.scrcpygui.perf.SystemMetricsParser.CpuTimes;
import com.flynnxchh.scrcpygui.perf.SystemMetricsParser.NetTotals;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Reads one phone's performance while it is mirrored. Two adb shells: a fast one for frames and {@code /proc}, and a
 * slow one for the {@code dumpsys} calls that can take long, so those never delay the frames. It only reads; scrcpy
 * doesn't know about it, and any failure here just leaves values empty.
 */
public final class PerformanceMonitor implements AutoCloseable {

    private static final Duration FAST_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration SLOW_TIMEOUT = Duration.ofSeconds(5);
    private static final long MS = 1_000_000;
    /** Slightly under 500 ms, so a read every 500 ms isn't sometimes skipped. */
    private static final long PUBLISH = 480 * MS;
    private static final long METRICS = 1000 * MS;
    private static final long FOREGROUND = 2000 * MS;
    private static final long NO_FRAMES = 2000 * MS;
    private static final long SLOW_METRICS = 10_000 * MS;
    private static final long BUSY_METRICS = 300 * MS;
    private static final int MAX_THROTTLE = 8;
    /** This many bad frame reads or fruitless layer searches in a row, then frames are only counted. */
    private static final int GIVE_UP_AFTER = 3;
    private static final int COUNT_INTERVAL_MS = 1000;

    private static final String UPTIME = "echo @up\ncat /proc/uptime\n";
    private static final String DISABLE_COUNTING = "dumpsys SurfaceFlinger --timestats -disable";
    // Shell built-ins only, so it doesn't start a dozen processes on the phone every two seconds.
    private static final String SYS_NET = """
            for i in /sys/class/net/*; do
            a=; b=
            read a < $i/statistics/rx_bytes
            read b < $i/statistics/tx_bytes
            echo "${i##*/}|$a|$b"
            done
            """;

    private record Layers(String app, List<String> names) {
    }

    private final AdbShellSession.Opener opener;
    private final AdbShellSession fast;
    private final AdbShellSession slow;
    private final Supplier<OptionalInt> mirrorFps;
    private final Consumer<PerfSnapshot> listener;
    private final Consumer<String> warn;
    private volatile boolean closed;

    // Written by the slow loop, read by the fast one.
    private volatile String app = "";
    private volatile List<String> pids = List.of();
    private volatile Layers layers;
    private volatile OptionalLong appKb = OptionalLong.empty();
    private volatile Battery battery;
    private volatile String connection;
    private volatile Cpu topCpu;
    private final Set<Metric> unavailable = ConcurrentHashMap.newKeySet();

    // Written by the fast loop, read by the slow one.
    private volatile boolean wantLayers = true;
    private volatile boolean useTop;
    private volatile boolean counting; // --timestats is on; also read by close()

    // Fast loop only.
    private final FrameJudge judge = new FrameJudge();
    private PhoneClock clock = new PhoneClock();
    private FrameJudge.Verdict verdict;
    private String judgedApp = "";
    private Layers probed;
    private String layer;
    private boolean sawFrames;
    private int intervalMs = SurfaceFlingerParser.START_INTERVAL_MS;
    private int failures;
    private long newestFrame;
    private long newestFrameAt;
    private long counted;
    private long countedAt;
    private int throttle = 1;
    private long metricsAt;
    private long metricsRuns;
    private boolean sysNet;
    private CpuTimes cpuBefore;
    private List<String> pidsBefore = List.of();
    private OptionalLong ticksBefore = OptionalLong.empty();
    private NetTotals netBefore;
    private long netBeforeAt;
    private Cpu cpu;
    private Memory memory;
    private Network network;
    private long publishedAt;

    // Slow loop only.
    private long slowMetricsAt;
    private int drainLevel = -1;
    private long drainSince;

    /**
     * @param listener called on a background thread, at most twice a second
     * @param warn     gets a problem worth a log line
     */
    public PerformanceMonitor(AdbShellSession.Opener opener, Supplier<OptionalInt> mirrorFps,
                              Consumer<PerfSnapshot> listener, Consumer<String> warn) {
        this.opener = opener;
        fast = new AdbShellSession(opener);
        slow = new AdbShellSession(opener);
        this.mirrorFps = mirrorFps;
        this.listener = listener;
        this.warn = warn;
    }

    /** Starts reading and returns at once. */
    public void start() {
        Thread.ofVirtual().name("perf-fast").start(() -> loop(this::fastStep));
        Thread.ofVirtual().name("perf-slow").start(() -> loop(this::slowStep));
    }

    /** One step returns how many ms to wait before the next. */
    private void loop(Supplier<Integer> step) {
        boolean warned = false;
        while (!closed) {
            int pause;
            try {
                pause = step.get();
            } catch (RuntimeException e) { // unexpected phone output must not end monitoring
                if (!warned) {
                    warn.accept("Performance monitor: " + e);
                    warned = true;
                }
                pause = 1000;
            }
            try {
                Thread.sleep(Math.max(20, pause));
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    // ---- fast loop: frames first, then CPU, memory and network ----

    private int fastStep() {
        long start = System.nanoTime();
        readFrames();
        if (start - metricsAt >= METRICS * throttle || metricsAt == 0) {
            metricsAt = start;
            readMetrics();
            // A slow phone or connection: read these less often and leave the time to the frames.
            throttle = System.nanoTime() - start > BUSY_METRICS + intervalMs * MS ? Math.min(MAX_THROTTLE, throttle * 2)
                    : Math.max(1, throttle / 2);
        }
        if (!closed && System.nanoTime() - publishedAt >= PUBLISH) {
            publishedAt = System.nanoTime();
            listener.accept(snapshot());
        }
        return (int) (intervalMs - (System.nanoTime() - start) / MS);
    }

    private PerfSnapshot snapshot() {
        return new PerfSnapshot(app, sawFrames ? Optional.ofNullable(verdict) : Optional.empty(), mirrorFps.get(),
                Optional.ofNullable(cpu), Optional.ofNullable(memory), Optional.ofNullable(connection),
                Optional.ofNullable(network), Optional.ofNullable(battery), Set.copyOf(unavailable));
    }

    private void readFrames() {
        String now = app;
        if (!now.equals(judgedApp)) {
            judgedApp = now;
            judge.reset();
            verdict = null;
            layer = null;
            sawFrames = false;
            failures = 0;
            unavailable.remove(Metric.FRAMES);
            wantLayers = true;
            intervalMs = SurfaceFlingerParser.START_INTERVAL_MS;
            if (counting && fast.run(DISABLE_COUNTING, FAST_TIMEOUT).isPresent()) {
                counting = false;
                clock = new PhoneClock();
            }
        }
        if (now.isEmpty()) {
            return;
        }
        if (counting) {
            countFrames();
            return;
        }
        Layers found = layers;
        if (found != null && found != probed && found.app().equals(now)) {
            probed = found;
            probe(found.names());
        } else if (layer != null) {
            readLayer();
        }
        if (failures >= GIVE_UP_AFTER) {
            startCounting();
        }
    }

    /** Reads every candidate once and keeps the one that showed a frame last. */
    private void probe(List<String> names) {
        StringBuilder command = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            command.append("echo @").append(i).append("\ndumpsys SurfaceFlinger --latency ")
                    .append(quote(names.get(i))).append('\n');
        }
        Map<String, String> parts = SystemMetricsParser.sections(
                fast.run(command + UPTIME, FAST_TIMEOUT).orElse(""));
        Latency best = null;
        String bestLayer = null;
        for (int i = 0; i < names.size(); i++) {
            Latency l = SurfaceFlingerParser.latency(parts.getOrDefault("" + i, ""));
            if (l.newest() > (best == null ? 0 : best.newest())) {
                best = l;
                bestLayer = names.get(i);
            }
        }
        if (best == null) {
            wantLayers = true;
            failures += layer == null ? 1 : 0; // a layer that worked before is just idle
            return;
        }
        failures = 0;
        layer = bestLayer;
        accept(best, parts);
    }

    private void readLayer() {
        long start = System.nanoTime();
        Optional<String> out = fast.run("echo @f\ndumpsys SurfaceFlinger --latency " + quote(layer) + "\n" + UPTIME,
                FAST_TIMEOUT);
        failures = out.isEmpty() || System.nanoTime() - start > intervalMs * MS ? failures + 1 : 0;
        out.map(SystemMetricsParser::sections)
                .ifPresent(p -> accept(SurfaceFlingerParser.latency(p.getOrDefault("f", "")), p));
    }

    private void accept(Latency l, Map<String, String> parts) {
        OptionalLong uptime = SystemMetricsParser.uptime(parts.getOrDefault("up", ""));
        if (uptime.isEmpty()) {
            return;
        }
        long t = System.nanoTime();
        if (l.newest() > newestFrame) {
            newestFrame = l.newest();
            newestFrameAt = t;
        } else if (t - newestFrameAt >= NO_FRAMES) {
            wantLayers = true; // idle, or the app now draws on another layer
        }
        boolean overlap = judge.addHistory(l.presents());
        intervalMs = overlap ? l.intervalMs() : Math.max(SurfaceFlingerParser.MIN_INTERVAL_MS, intervalMs / 2);
        sawFrames |= l.newest() > 0;
        verdict = judge.judge(clock.now(uptime.getAsLong(), l.newest()));
    }

    /** Fallback when frame times can't be read: Android counts the frames, we read the counter once a second. */
    private void startCounting() {
        counting = true; // before the command, so close() turns it off even if we never see the answer
        // The trap also turns it off if this app crashes or the cable is pulled.
        Optional<String> out = fast.run("trap '" + DISABLE_COUNTING + " >/dev/null 2>&1' EXIT HUP TERM\n"
                + "dumpsys SurfaceFlinger --timestats -clear -enable\n" + UPTIME, FAST_TIMEOUT);
        OptionalLong uptime = SystemMetricsParser.uptime(
                SystemMetricsParser.sections(out.orElse("")).getOrDefault("up", ""));
        intervalMs = COUNT_INTERVAL_MS;
        judge.reset();
        verdict = null;
        counted = 0;
        countedAt = uptime.orElse(0);
    }

    private void countFrames() {
        if (countedAt == 0) { // the shell was restarted: its trap turned counting off
            startCounting();
            return;
        }
        Optional<String> out = fast.run("dumpsys SurfaceFlinger --timestats -dump\n" + UPTIME, FAST_TIMEOUT);
        Map<String, String> parts = SystemMetricsParser.sections(out.orElse(""));
        OptionalLong uptime = SystemMetricsParser.uptime(parts.getOrDefault("up", ""));
        if (uptime.isEmpty()) {
            countedAt = 0;
            return;
        }
        long total = SurfaceFlingerParser.timestatsFrames(parts.getOrDefault("", ""), judgedApp).orElse(counted);
        judge.addCounted(SurfaceFlingerParser.spread(Math.max(0, total - counted), countedAt, uptime.getAsLong()));
        sawFrames |= total > 0;
        counted = total;
        countedAt = uptime.getAsLong();
        verdict = judge.judge(countedAt);
        available(Metric.FRAMES, sawFrames);
    }

    private void readMetrics() {
        boolean second = metricsRuns++ % 2 == 0;
        List<String> p = pids;
        StringBuilder command = new StringBuilder(UPTIME).append("echo @cpu\nhead -n 1 /proc/stat\n");
        if (!p.isEmpty()) {
            command.append("echo @app\ncat");
            p.forEach(pid -> command.append(" /proc/").append(pid).append("/stat"));
            command.append('\n');
        }
        command.append("echo @net\n").append(sysNet ? SYS_NET : "cat /proc/net/dev\n");
        if (second) {
            command.append("echo @mem\ncat /proc/meminfo\n");
        }
        Optional<String> out = fast.run(command.toString(), FAST_TIMEOUT);
        if (out.isEmpty()) {
            return;
        }
        Map<String, String> parts = SystemMetricsParser.sections(out.get());
        readCpu(parts, p);
        readNetwork(parts);
        if (second) {
            memory = SystemMetricsParser.memory(parts.getOrDefault("mem", ""), appKb).orElse(null);
            available(Metric.MEMORY, memory != null);
        }
    }

    private void readCpu(Map<String, String> parts, List<String> p) {
        CpuTimes times = SystemMetricsParser.cpuTimes(parts.getOrDefault("cpu", "")).orElse(null);
        OptionalLong ticks = SystemMetricsParser.processTicks(parts.getOrDefault("app", ""));
        useTop = times == null || !p.isEmpty() && ticks.isEmpty();
        if (times != null && cpuBefore != null) {
            // Another app or a restarted one: its ticks can't be compared with the ones before.
            cpu = SystemMetricsParser.cpu(cpuBefore, times, p.equals(pidsBefore) ? ticksBefore : OptionalLong.empty(),
                    ticks).orElse(cpu);
        }
        Cpu top = topCpu;
        if (useTop && top != null) {
            cpu = times == null || cpu == null ? top : new Cpu(cpu.total(), top.app());
        }
        if (times != null) {
            available(Metric.CPU, true);
        }
        if (ticks.isPresent()) {
            available(Metric.APP_CPU, true);
        }
        cpuBefore = times;
        ticksBefore = ticks;
        pidsBefore = p;
    }

    private void readNetwork(Map<String, String> parts) {
        NetTotals now = SystemMetricsParser.network(parts.getOrDefault("net", "")).orElse(null);
        long at = SystemMetricsParser.uptime(parts.getOrDefault("up", "")).orElse(0);
        if (now == null) {
            network = null;
            available(Metric.NETWORK, !sysNet); // the fallback gets its chance first
            sysNet = true;
        } else {
            available(Metric.NETWORK, true);
            if (netBefore != null && at > netBeforeAt) {
                double seconds = (at - netBeforeAt) / 1e9;
                network = new Network(Math.max(0, now.down() - netBefore.down()) / seconds,
                        Math.max(0, now.up() - netBefore.up()) / seconds);
            }
        }
        netBefore = now;
        netBeforeAt = at;
    }

    private void available(Metric m, boolean ok) {
        if (ok) {
            unavailable.remove(m);
        } else {
            unavailable.add(m);
        }
    }

    // ---- slow loop: which app, which layer, its memory, the battery ----

    private int slowStep() {
        long start = System.nanoTime();
        findForeground();
        String now = app;
        if (!now.isEmpty() && wantLayers) {
            slow.run("dumpsys SurfaceFlinger --list", SLOW_TIMEOUT).ifPresent(list -> {
                wantLayers = false;
                layers = new Layers(now, SurfaceFlingerParser.layers(list, now));
            });
        }
        if (useTop) {
            readTop();
        }
        if (slowMetricsAt == 0 || start - slowMetricsAt >= SLOW_METRICS) {
            slowMetricsAt = start;
            slow.run("dumpsys battery", SLOW_TIMEOUT).ifPresent(this::readBattery);
            slow.run("dumpsys connectivity | grep -E 'Active default network|NetworkAgentInfo'", SLOW_TIMEOUT)
                    .ifPresent(out -> connection = SystemMetricsParser.connection(out).orElse(null));
            readAppMemory(now);
        }
        return (int) ((FOREGROUND - (System.nanoTime() - start)) / MS);
    }

    private void findForeground() {
        Optional<String> out = slow.run("dumpsys window displays | grep -E 'mCurrentFocus=|mFocusedApp='",
                SLOW_TIMEOUT);
        Optional<String> found = out.flatMap(SurfaceFlingerParser::foregroundPackage);
        if (out.isPresent() && found.isEmpty()) {
            found = slow.run("dumpsys activity activities | grep ResumedActivity", SLOW_TIMEOUT)
                    .flatMap(SurfaceFlingerParser::foregroundPackage);
        }
        if (found.isEmpty()) {
            return; // locked, or between two apps: keep the last one
        }
        String pkg = found.get();
        boolean changed = !pkg.equals(app);
        if (changed) {
            appKb = OptionalLong.empty();
            pids = List.of();
            topCpu = null;
            app = pkg;
        }
        if (changed) {
            readAppMemory(pkg);
        }
    }

    private void readPids(String pkg) {
        slow.run("pidof " + quote(pkg), SLOW_TIMEOUT).ifPresent(out ->
                pids = List.of(out.strip().split("\\s+")).stream().filter(s -> s.matches("\\d+")).toList());
    }

    private void readAppMemory(String pkg) {
        if (!pkg.isEmpty()) {
            readPids(pkg); // it may have restarted
            slow.run("dumpsys meminfo " + quote(pkg), SLOW_TIMEOUT)
                    .ifPresent(out -> appKb = SystemMetricsParser.pss(out));
        }
    }

    private void readTop() {
        List<String> p = pids;
        slow.run("top -b -n 1 -o PID,%CPU" + (p.isEmpty() ? "" : " -p " + String.join(",", p)), SLOW_TIMEOUT)
                .ifPresent(out -> {
                    Optional<Cpu> read = SystemMetricsParser.top(out, p);
                    topCpu = read.orElse(null);
                    available(Metric.CPU, read.isPresent());
                    available(Metric.APP_CPU, p.isEmpty() || read.filter(c -> c.app().isPresent()).isPresent());
                });
    }

    private void readBattery(String out) {
        Optional<Battery> read = SystemMetricsParser.battery(out);
        available(Metric.BATTERY, read.isPresent());
        read.ifPresent(b -> {
            long t = System.nanoTime();
            if (b.charging() || drainLevel < 0 || b.level() > drainLevel) {
                drainLevel = b.charging() ? -1 : b.level();
                drainSince = t;
            }
            battery = new Battery(b.level(), b.charging(), b.celsius(), b.charging() ? Optional.empty()
                    : SystemMetricsParser.timeLeft(drainLevel, b.level(), Duration.ofNanos(t - drainSince)));
        });
    }

    /** Ends both shells and turns frame counting off if it was on. Blocks up to a few seconds: not on the FX thread. */
    @Override
    public void close() {
        closed = true;
        fast.close();
        slow.close();
        if (counting) { // the trap should have done it; a new shell makes sure
            try (AdbShellSession last = new AdbShellSession(opener)) {
                last.run(DISABLE_COUNTING, FAST_TIMEOUT);
            }
        }
    }
}
