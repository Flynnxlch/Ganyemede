package com.flynnxchh.scrcpygui.perf;

import static com.flynnxchh.scrcpygui.perf.SurfaceFlingerParserTest.sample;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Battery;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Cpu;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Memory;
import com.flynnxchh.scrcpygui.perf.SystemMetricsParser.CpuTimes;
import com.flynnxchh.scrcpygui.perf.SystemMetricsParser.NetTotals;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class SystemMetricsParserTest {

    private static final String DENIED = "cat: /proc/x: Permission denied\n";

    private static Map<String, String> metrics() throws Exception {
        return SystemMetricsParser.sections(sample("metrics.txt"));
    }

    @Test
    void uptime() throws Exception {
        assertEquals(12_345_670_000_000L, SystemMetricsParser.uptime(metrics().get("up")).orElseThrow());
        assertTrue(SystemMetricsParser.uptime(DENIED).isEmpty());
    }

    @Test
    void cpu_isAShareOfTheWholeCpu() throws Exception {
        CpuTimes before = SystemMetricsParser.cpuTimes(metrics().get("cpu")).orElseThrow();
        assertEquals(new CpuTimes(96_500, 80_800), before);
        OptionalLong ticks = SystemMetricsParser.processTicks(metrics().get("app"));
        assertEquals(2000, ticks.orElseThrow(), "the process name contains spaces and brackets");

        CpuTimes now = new CpuTimes(before.total() + 800, before.idle() + 600);
        Cpu cpu = SystemMetricsParser.cpu(before, now, ticks, OptionalLong.of(2120)).orElseThrow();
        assertEquals(25, cpu.total());
        assertEquals(15, cpu.app().orElseThrow());
        assertTrue(SystemMetricsParser.cpu(before, now, OptionalLong.empty(), ticks).orElseThrow().app().isEmpty());
        assertTrue(SystemMetricsParser.cpu(before, before, ticks, ticks).isEmpty());
    }

    @Test
    void top_isTheFallback() throws Exception {
        Cpu cpu = SystemMetricsParser.top(sample("top.txt"), List.of("4321", "4400")).orElseThrow();
        assertEquals(32.5, cpu.total());
        assertEquals(20, cpu.app().orElseThrow());
        assertTrue(SystemMetricsParser.top(sample("top.txt"), List.of("9")).orElseThrow().app().isEmpty());
    }

    @Test
    void memory_addsUpTo100() throws Exception {
        OptionalLong pss = SystemMetricsParser.pss(sample("meminfo-app.txt"));
        assertEquals(1_600_000, pss.orElseThrow());
        Memory m = SystemMetricsParser.memory(metrics().get("mem"), pss).orElseThrow();
        assertEquals(20, m.app().orElseThrow());
        assertEquals(55, m.other());
        assertEquals(25, m.available());
        assertEquals(75, SystemMetricsParser.memory(metrics().get("mem"), OptionalLong.empty()).orElseThrow().other());
        assertTrue(SystemMetricsParser.pss("No process found for: com.x").isEmpty());
    }

    @Test
    void network_countsRealInterfacesOnce() throws Exception {
        assertEquals(Optional.of(new NetTotals(5_000_024, 1_000_076)),
                SystemMetricsParser.network(metrics().get("net")));
        assertEquals(Optional.of(new NetTotals(10, 20)), SystemMetricsParser.network("lo|5|5\nwlan0|10|20\neth0||\n"));
    }

    @Test
    void connection_isTheActiveOne() throws Exception {
        assertEquals(Optional.of("Mobile data (LTE)"),
                SystemMetricsParser.connection(sample("real-android16-connectivity.txt")));
        String two = "  NetworkAgentInfo{ ni{[type: MOBILE[NR], state: CONNECTED/CONNECTED]}  network{101}  x}\n"
                + "  NetworkAgentInfo{ ni{[type: WIFI[], state: CONNECTED/CONNECTED]}  network{102}  x}\n";
        assertEquals(Optional.of("Wi-Fi"), SystemMetricsParser.connection("Active default network: 102\n" + two));
        assertEquals(Optional.of("Mobile data (5G)"),
                SystemMetricsParser.connection("Active default network: 101\n" + two));
        assertEquals(Optional.of("Not connected"), SystemMetricsParser.connection("Active default network: none\n"));
        assertEquals(Optional.empty(), SystemMetricsParser.connection(DENIED));
    }

    @Test
    void battery() throws Exception {
        Battery b = SystemMetricsParser.battery(sample("battery.txt")).orElseThrow();
        assertEquals(84, b.level());
        assertTrue(b.charging());
        assertEquals(36.5, b.celsius().orElseThrow());
        assertFalse(SystemMetricsParser.battery("  AC powered: false\n  level: 50\n").orElseThrow().charging());
        assertEquals(Optional.empty(), SystemMetricsParser.timeLeft(80, 79, Duration.ofMinutes(5)));
        assertEquals(Optional.of(Duration.ofMinutes(390)), SystemMetricsParser.timeLeft(80, 78, Duration.ofMinutes(10)));
    }

    @Test
    void realAndroid16() throws Exception {
        Map<String, String> real = SystemMetricsParser.sections(sample("real-android16-metrics.txt"));
        assertTrue(SystemMetricsParser.cpuTimes(real.get("cpu")).isPresent());
        assertEquals(21_270, SystemMetricsParser.processTicks(real.get("app")).orElseThrow());
        assertEquals(37, SystemMetricsParser.memory(real.get("mem"), OptionalLong.empty()).orElseThrow().available(), 0.1);
        assertEquals(71, SystemMetricsParser.battery(real.get("battery")).orElseThrow().level());
    }

    @Test
    void blocked_isEmpty_neverZero() {
        assertTrue(SystemMetricsParser.cpuTimes(DENIED).isEmpty());
        assertTrue(SystemMetricsParser.processTicks(DENIED).isEmpty());
        assertTrue(SystemMetricsParser.memory(DENIED, OptionalLong.empty()).isEmpty());
        assertTrue(SystemMetricsParser.network(DENIED).isEmpty());
        assertTrue(SystemMetricsParser.battery("Can't find service: battery").isEmpty());
        assertTrue(SystemMetricsParser.top(DENIED, List.of()).isEmpty());
    }
}
