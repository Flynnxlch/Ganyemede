package com.flynnxchh.scrcpygui.perf;

import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Battery;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Cpu;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Memory;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** CPU, memory, network and battery from {@code /proc}, {@code /sys} and {@code dumpsys}. Blocked = empty, never 0. */
final class SystemMetricsParser {

    static final int MIN_DRAIN = 2;

    private static final Pattern CPU_LINE = Pattern.compile("(?m)^cpu\\s+(\\d+(?:\\s+\\d+){3,})");
    private static final Pattern TOP_HEADER = Pattern.compile("(\\d+)%cpu\\b.*?(\\d+)%idle");
    private static final Pattern NET_LINE = Pattern.compile(
            "(?m)^\\s*([\\w.-]+):\\s*(\\d+)(?:\\s+\\d+){7}\\s+(\\d+)");
    private static final Pattern SYS_NET_LINE = Pattern.compile("(?m)^([\\w.-]+)\\|(\\d+)\\|(\\d+)$");
    /** Traffic over these is already counted on the real interface, or never leaves the phone. */
    private static final Pattern VIRTUAL_NET = Pattern.compile("lo|(?:dummy|tun|ifb|rmnet_ipa|v4-).*");
    private static final Pattern ACTIVE_NETWORK = Pattern.compile("(?m)^\\s*Active default network: (\\w+)");
    /** {@code ni{MOBILE[LTE] CONNECTED}, or {@code ni{[type: MOBILE[LTE], state: …} on older versions. */
    private static final Pattern NETWORK_TYPE = Pattern.compile("\\bni\\{(?:\\[type: )?(\\w+)(?:\\[([^\\]]*)])?");
    private static final Pattern PSS = Pattern.compile("(?m)TOTAL PSS:\\s+(\\d+)|^\\s*TOTAL\\s+(\\d+)");

    private SystemMetricsParser() {
    }

    /** CPU time since boot, in ticks. */
    record CpuTimes(long total, long idle) {
    }

    /** Bytes since boot. */
    record NetTotals(long down, long up) {
    }

    /** Splits one answer into its parts, each started by a line {@code @name}. */
    static Map<String, String> sections(String out) {
        Map<String, String> parts = new HashMap<>();
        String name = "";
        for (String line : out.split("\\R")) {
            if (line.startsWith("@")) {
                name = line.substring(1).strip();
                parts.putIfAbsent(name, "");
            } else {
                parts.merge(name, line + "\n", String::concat);
            }
        }
        return parts;
    }

    /** {@code /proc/uptime} in nanoseconds. */
    static OptionalLong uptime(String s) {
        try {
            return OptionalLong.of(Math.round(Double.parseDouble(s.strip().split("\\s+")[0]) * 1e9));
        } catch (NumberFormatException e) {
            return OptionalLong.empty();
        }
    }

    static Optional<CpuTimes> cpuTimes(String procStat) {
        Matcher m = CPU_LINE.matcher(procStat);
        if (!m.find()) {
            return Optional.empty();
        }
        String[] v = m.group(1).split("\\s+");
        long total = 0;
        for (int i = 0; i < Math.min(8, v.length); i++) { // guest time is already inside user time
            total += Long.parseLong(v[i]);
        }
        return Optional.of(new CpuTimes(total, Long.parseLong(v[3]) + (v.length > 4 ? Long.parseLong(v[4]) : 0)));
    }

    /** User + system ticks of every process in {@code /proc/<pid>/stat} lines; empty if none could be read. */
    static OptionalLong processTicks(String stats) {
        long sum = 0;
        boolean any = false;
        for (String line : stats.split("\\R")) {
            String[] v = line.substring(line.lastIndexOf(')') + 1).strip().split("\\s+"); // the name may contain spaces
            if (line.contains(")") && v.length > 12 && v[11].matches("\\d+") && v[12].matches("\\d+")) {
                sum += Long.parseLong(v[11]) + Long.parseLong(v[12]);
                any = true;
            }
        }
        return any ? OptionalLong.of(sum) : OptionalLong.empty();
    }

    static Optional<Cpu> cpu(CpuTimes before, CpuTimes now, OptionalLong appBefore, OptionalLong appNow) {
        long total = now.total() - before.total();
        if (total <= 0) {
            return Optional.empty();
        }
        double busy = percent(total - (now.idle() - before.idle()), total);
        return Optional.of(new Cpu(busy, appBefore.isPresent() && appNow.isPresent()
                ? OptionalDouble.of(Math.min(busy, percent(appNow.getAsLong() - appBefore.getAsLong(), total)))
                : OptionalDouble.empty()));
    }

    /** Fallback: {@code top -b -n 1 -o PID,%CPU -p <pids>}, whose header counts every core as 100 %. */
    static Optional<Cpu> top(String out, List<String> pids) {
        Matcher m = TOP_HEADER.matcher(out);
        if (!m.find() || Long.parseLong(m.group(1)) == 0) {
            return Optional.empty();
        }
        double all = Double.parseDouble(m.group(1));
        double app = 0;
        boolean any = false;
        for (String line : out.split("\\R")) {
            String[] v = line.strip().split("\\s+");
            if (v.length == 2 && pids.contains(v[0]) && v[1].matches("\\d+(\\.\\d+)?")) {
                app += Double.parseDouble(v[1]);
                any = true;
            }
        }
        double busy = percent(all - Double.parseDouble(m.group(2)), all);
        return Optional.of(new Cpu(busy, any ? OptionalDouble.of(Math.min(busy, percent(app, all)))
                : OptionalDouble.empty()));
    }

    /** @param appKb the app's PSS, if known */
    static Optional<Memory> memory(String meminfo, OptionalLong appKb) {
        OptionalLong total = number(meminfo, "MemTotal");
        OptionalLong available = number(meminfo, "MemAvailable");
        if (total.isEmpty() || available.isEmpty() || total.getAsLong() == 0) {
            return Optional.empty();
        }
        double free = percent(available.getAsLong(), total.getAsLong());
        double used = 100 - free;
        OptionalDouble app = appKb.isEmpty() ? OptionalDouble.empty()
                : OptionalDouble.of(Math.min(used, percent(appKb.getAsLong(), total.getAsLong())));
        return Optional.of(new Memory(app, used - app.orElse(0), free));
    }

    /** The app's memory in kB from {@code dumpsys meminfo <pkg>}. */
    static OptionalLong pss(String out) {
        Matcher m = PSS.matcher(out);
        return m.find() ? OptionalLong.of(Long.parseLong(m.group(1) != null ? m.group(1) : m.group(2)))
                : OptionalLong.empty();
    }

    /** From {@code /proc/net/dev}, or from {@code name|received|sent} lines built from {@code /sys/class/net}. */
    static Optional<NetTotals> network(String out) {
        long down = 0;
        long up = 0;
        boolean any = false;
        for (Pattern p : List.of(NET_LINE, SYS_NET_LINE)) {
            Matcher m = p.matcher(out);
            while (m.find()) {
                if (!VIRTUAL_NET.matcher(m.group(1)).matches()) {
                    down += Long.parseLong(m.group(2));
                    up += Long.parseLong(m.group(3));
                    any = true;
                }
            }
        }
        return any ? Optional.of(new NetTotals(down, up)) : Optional.empty();
    }

    /** The connection the phone is online with, from {@code dumpsys connectivity}. */
    static Optional<String> connection(String out) {
        Matcher active = ACTIVE_NETWORK.matcher(out);
        if (!active.find()) {
            return Optional.empty();
        }
        if (active.group(1).equals("none")) {
            return Optional.of("Not connected");
        }
        return out.lines().filter(l -> l.contains("network{" + active.group(1) + "}")).map(NETWORK_TYPE::matcher)
                .filter(Matcher::find).findFirst().map(m -> switch (m.group(1)) {
                    case "WIFI" -> "Wi-Fi";
                    case "MOBILE" -> "Mobile data" + (m.group(2) == null || m.group(2).isEmpty() ? ""
                            : m.group(2).equals("NR") ? " (5G)" : " (" + m.group(2) + ")");
                    case "ETHERNET" -> "Ethernet";
                    case "BLUETOOTH" -> "Bluetooth";
                    default -> m.group(1);
                });
    }

    /** {@code dumpsys battery}, without the time left. */
    static Optional<Battery> battery(String out) {
        OptionalLong level = number(out, "level");
        if (level.isEmpty()) {
            return Optional.empty();
        }
        long scale = Math.max(1, number(out, "scale").orElse(100));
        OptionalLong tenths = number(out, "temperature");
        return Optional.of(new Battery((int) (level.getAsLong() * 100 / scale),
                Pattern.compile("(?m)^\\s*\\w+ powered: true").matcher(out).find(),
                tenths.isPresent() ? OptionalDouble.of(tenths.getAsLong() / 10.0) : OptionalDouble.empty(),
                Optional.empty()));
    }

    /** How long {@code level} lasts at the pace since {@code startLevel}; empty before a drop of 2 %. */
    static Optional<Duration> timeLeft(int startLevel, int level, Duration elapsed) {
        int drop = startLevel - level;
        return drop < MIN_DRAIN ? Optional.empty() : Optional.of(elapsed.multipliedBy(level).dividedBy(drop));
    }


    private static OptionalLong number(String s, String key) {
        Matcher m = Pattern.compile("(?m)^\\s*" + key + ":\\s*(\\d{1,18})").matcher(s);
        return m.find() ? OptionalLong.of(Long.parseLong(m.group(1))) : OptionalLong.empty();
    }

    private static double percent(double part, double whole) {
        return Math.clamp(100 * part / whole, 0, 100);
    }
}
