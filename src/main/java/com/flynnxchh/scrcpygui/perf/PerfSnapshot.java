package com.flynnxchh.scrcpygui.perf;

import java.time.Duration;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Everything known about one phone's performance at one moment. An empty value isn't known yet, or the phone doesn't
 * let us read it if its metric is in {@code unavailable}; it never means 0.
 *
 * @param app the package on screen; empty until known
 * @param connection what the phone is online with, e.g. "Wi-Fi" or "Mobile data (LTE)"
 */
public record PerfSnapshot(String app, Optional<FrameJudge.Verdict> frames, OptionalInt mirrorFps, Optional<Cpu> cpu,
                           Optional<Memory> memory, Optional<String> connection, Optional<Network> network,
                           Optional<Battery> battery, Set<Metric> unavailable) {

    public enum Metric { FRAMES, CPU, APP_CPU, MEMORY, NETWORK, BATTERY }

    /** Shares of the whole CPU (all cores = 100 %). {@code total} includes the app. */
    public record Cpu(double total, OptionalDouble app) {
    }

    /** Percent of RAM. {@code app} is empty if unknown; then {@code other} includes it. Always adds up to 100. */
    public record Memory(OptionalDouble app, double other, double available) {
    }

    /** Bytes per second of the whole phone, all apps together. */
    public record Network(double down, double up) {
    }

    /** @param left estimated from this session's drain; empty while charging or before it dropped 2 % */
    public record Battery(int level, boolean charging, OptionalDouble celsius, Optional<Duration> left) {
    }
}
