package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.perf.FrameJudge;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Battery;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Metric;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Network;
import java.time.Duration;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/** Performance values as text, the same on the dashboard card and the details page. */
final class PerfText {

    static final String NOT_AVAILABLE = "Not available on this phone";
    static final String UNKNOWN = "—";

    private PerfText() {
    }

    static void showStatus(StatusText view, String serial, PerfSnapshot s) {
        FrameJudge.Status status = s.frames().map(FrameJudge.Verdict::shown).orElse(FrameJudge.Status.MEASURING);
        switch (status) {
            case SMOOTH -> view.show(serial, StatusText.Tone.READY, "Smooth");
            case UNSTABLE -> view.show(serial, StatusText.Tone.BUSY, "Unstable");
            case LAGGY -> view.show(serial, StatusText.Tone.ERROR, "Laggy");
            case IDLE -> view.show(serial, StatusText.Tone.MUTED, "Idle");
            case MEASURING -> view.show(serial, StatusText.Tone.MUTED,
                    s.unavailable().contains(Metric.FRAMES) ? "Not available" : "Measuring");
        }
    }

    /** The package on screen. */
    static String app(PerfSnapshot s) {
        return s.app().isEmpty() ? UNKNOWN : s.app();
    }

    /** For a value that is missing: still being read, or blocked by the phone. */
    static String missing(PerfSnapshot s, Metric m) {
        return s.unavailable().contains(m) ? NOT_AVAILABLE : "Measuring…";
    }

    static String percent(double v) {
        return Math.round(v) + "%";
    }

    static String fps(OptionalInt v) {
        return v.isPresent() ? v.getAsInt() + " fps" : UNKNOWN;
    }

    static String jank(OptionalDouble v) {
        return v.isPresent() ? String.format(Locale.ROOT, "%.1f%%", v.getAsDouble()) : UNKNOWN;
    }

    /** B/s below 1 KB/s, so a quiet connection doesn't look unread, and MB/s from 1024 KB/s. */
    static String rate(double bytesPerSecond) {
        double kb = bytesPerSecond / 1024;
        if (bytesPerSecond >= 0.5 && kb < 1) {
            return Math.round(bytesPerSecond) + " B/s";
        }
        return kb < 1024 ? Math.round(kb) + " KB/s" : String.format(Locale.ROOT, "%.1f MB/s", kb / 1024);
    }

    static String total(Network n) {
        return rate(n.down() + n.up());
    }

    static String timeLeft(Battery b) {
        if (b.charging()) {
            return "Charging";
        }
        return b.left().map(PerfText::about).orElse("Estimating…");
    }

    private static String about(Duration d) {
        return d.toHours() > 0 ? "~" + d.toHours() + " h " + d.toMinutesPart() + " min" : "~" + d.toMinutes() + " min";
    }
}
