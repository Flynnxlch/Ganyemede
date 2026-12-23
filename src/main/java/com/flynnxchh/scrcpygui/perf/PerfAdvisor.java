package com.flynnxchh.scrcpygui.perf;

import com.flynnxchh.scrcpygui.perf.FrameJudge.Status;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoSource;
import com.flynnxchh.scrcpygui.settings.Preset;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Suggests at most one setting change at a time, once its reason has lasted 10 seconds. Pure: it never applies
 * anything. One per monitored session, so a dismissed suggestion stays away until the next one.
 */
public final class PerfAdvisor {

    static final long SUSTAINED_MS = 10_000;
    static final double MIRROR_LOW = 0.8;
    static final double CPU_HIGH = 85;
    static final int BATTERY_LOW = 20;
    static final double MEMORY_LOW = 10;

    private static final int[] SIZES = {1920, 1600, 1280, 1024, 720};
    /** From Native there is no "one step": 1920 is often as large as the screen itself. */
    private static final int SIZE_AFTER_NATIVE = 1280;
    private static final int[] BIT_RATES = {32, 16, 8, 4, 2};

    /** In order of priority. */
    public enum Suggestion {
        MIRROR_SLOW_WIFI("The phone runs well, but the mirror is slow. Use a USB cable, or lower the bitrate."),
        MIRROR_SLOW_USB("The phone runs well, but the mirror is slow. Lower the resolution or bitrate."),
        PHONE_BUSY("The phone is struggling. A lower mirror resolution and frame rate may help."),
        BATTERY("The battery is low. Use the Low bandwidth preset and turn the phone's screen off."),
        MEMORY("The phone is low on memory. Close other apps.");

        private final String text;

        Suggestion(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }

        /** {@code o} with this suggestion applied; equal to {@code o} if there is nothing to change. */
        public ScrcpyOptions applyTo(ScrcpyOptions o) {
            int size = o.maxSize() == 0 ? SIZE_AFTER_NATIVE : below(SIZES, o.maxSize());
            int bitRate = below(BIT_RATES, o.videoBitRateM());
            return switch (this) {
                case MIRROR_SLOW_WIFI -> o.toBuilder().videoBitRateM(bitRate).build();
                case MIRROR_SLOW_USB -> size != o.maxSize() ? o.toBuilder().maxSize(size).build()
                        : o.toBuilder().videoBitRateM(bitRate).build();
                case PHONE_BUSY -> o.toBuilder().maxSize(size)
                        .maxFps(o.maxFps() == 0 || o.maxFps() > 60 ? 60 : Math.min(o.maxFps(), 30)).build();
                // scrcpy can't turn the screen off without control.
                case BATTERY -> Preset.LOW_BANDWIDTH.applyTo(o).toBuilder()
                        .turnScreenOff(o.turnScreenOff() || o.control()).build();
                case MEMORY -> o;
            };
        }

        /** Still worth showing when it changes no setting: the user can do something else about it. */
        private boolean usefulWithoutApply() {
            return this == MIRROR_SLOW_WIFI || this == MEMORY;
        }
    }

    private final Map<Suggestion, Long> since = new EnumMap<>(Suggestion.class);
    private final Set<Suggestion> dismissed = EnumSet.noneOf(Suggestion.class);
    private Suggestion shown;

    /**
     * @param o     the options the mirror runs with
     * @param nowMs any clock that only moves forward
     */
    public Optional<Suggestion> advise(PerfSnapshot s, ScrcpyOptions o, boolean wifi, long nowMs) {
        Suggestion first = null;
        boolean keep = false;
        for (Suggestion x : Suggestion.values()) {
            if (!applies(x, s, o, wifi)) {
                since.remove(x);
                continue;
            }
            boolean lasting = nowMs - since.computeIfAbsent(x, k -> nowMs) >= SUSTAINED_MS;
            if (lasting && !dismissed.contains(x) && (x.usefulWithoutApply() || !x.applyTo(o).equals(o))) {
                first = first == null ? x : first;
                keep |= x == shown;
            }
        }
        shown = keep ? shown : first; // don't swap a suggestion while the user reads it
        return Optional.ofNullable(shown);
    }

    /** Not again in this session. */
    public void dismiss(Suggestion s) {
        dismissed.add(s);
    }

    /** Settings changed: every reason has to last again before the next suggestion. */
    public void restart() {
        since.clear();
        shown = null;
    }

    private static boolean applies(Suggestion x, PerfSnapshot s, ScrcpyOptions o, boolean wifi) {
        return switch (x) {
            case MIRROR_SLOW_WIFI -> wifi && mirrorSlow(s, o);
            case MIRROR_SLOW_USB -> !wifi && mirrorSlow(s, o);
            case PHONE_BUSY -> s.frames().filter(f -> f.status() == Status.LAGGY).isPresent()
                    && s.cpu().filter(c -> c.total() > CPU_HIGH).isPresent();
            case BATTERY -> s.battery().filter(b -> b.level() < BATTERY_LOW && !b.charging()).isPresent();
            case MEMORY -> s.memory().filter(m -> m.available() < MEMORY_LOW).isPresent();
        };
    }

    private static boolean mirrorSlow(PerfSnapshot s, ScrcpyOptions o) {
        if (o.videoSource() == VideoSource.CAMERA || s.mirrorFps().isEmpty()) {
            return false; // the mirror doesn't show the phone's screen, so the two can't be compared
        }
        return s.frames().filter(f -> f.status() == Status.SMOOTH && s.mirrorFps().getAsInt()
                < MIRROR_LOW * (o.maxFps() == 0 ? f.fps() : Math.min(f.fps(), o.maxFps()))).isPresent();
    }

    /** The next lower choice, or {@code value} if there is none. */
    private static int below(int[] descending, int value) {
        for (int v : descending) {
            if (v < value) {
                return v;
            }
        }
        return value;
    }
}
