package com.flynnxchh.scrcpygui.perf;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the frames a phone really displayed from {@code dumpsys SurfaceFlinger}. Pure: text in, values out. */
final class SurfaceFlingerParser {

    static final int MAX_CANDIDATES = 4;
    static final int START_INTERVAL_MS = 200;
    static final int MIN_INTERVAL_MS = 150;
    static final int MAX_INTERVAL_MS = 500;

    private static final long PENDING = Long.MAX_VALUE;
    /** In this order: the focused window can be a system panel, which has no {@code pkg/activity}. */
    private static final List<Pattern> FOREGROUND = List.of(
            Pattern.compile("mFocusedApp=.*?\\bu\\d+ ([\\w.]+)/"),
            Pattern.compile("mCurrentFocus=.*?\\bu\\d+ ([\\w.]+)/"),
            Pattern.compile("ResumedActivity[=:].*?\\bu\\d+ ([\\w.]+)/"));
    private static final String WRAPPER = "RequestedLayerState{";
    private static final Pattern WRAPPER_END = Pattern.compile("( parentId=\\d+)?( z=-?\\d+)?}$");
    /** Containers and helpers that never hold the app's own frames. */
    private static final Pattern NOT_FRAMES = Pattern.compile(
            "ActivityRecord\\{|ActivityRecordInputSink|Window:\\w+ type=|Task[=#]|Background for|Bounds for|Splash Screen|animation-leash|Input Consumer|Dim");

    private SurfaceFlingerParser() {
    }

    /**
     * One {@code --latency} answer.
     *
     * @param rows     lines of history the phone returned, including empty ones
     * @param presents when each frame was shown (ns, phone clock), sorted, without repeats
     */
    record Latency(long periodNs, int rows, long[] presents) {
        /** Half of the phone's history, so two reads always overlap. */
        int intervalMs() {
            return rows == 0 ? START_INTERVAL_MS
                    : (int) Math.clamp(rows * periodNs / 2 / 1_000_000, MIN_INTERVAL_MS, MAX_INTERVAL_MS);
        }

        long newest() {
            return presents.length == 0 ? 0 : presents[presents.length - 1];
        }
    }

    /** The package on screen, from {@code dumpsys window} or {@code dumpsys activity activities}. */
    static Optional<String> foregroundPackage(String dump) {
        return FOREGROUND.stream().map(p -> p.matcher(dump)).filter(Matcher::find).map(m -> m.group(1)).findFirst();
    }

    /** Up to four layer names of {@code pkg} from {@code --list}, the likeliest first, exactly as the phone knows them. */
    static List<String> layers(String list, String pkg) {
        Pattern wholePackage = Pattern.compile("(?<![\\w.])" + Pattern.quote(pkg) + "(?![\\w.])");
        return list.lines().map(SurfaceFlingerParser::layerName)
                .filter(n -> wholePackage.matcher(n).find() && !NOT_FRAMES.matcher(n).find())
                .distinct().sorted(Comparator.comparingInt(SurfaceFlingerParser::rank)).limit(MAX_CANDIDATES).toList();
    }

    /** Strips Android 14+'s wrapper but keeps hash, time and {@code #id}: a partial name returns no frames. */
    private static String layerName(String line) {
        String s = line.strip();
        if (!s.startsWith(WRAPPER)) {
            return s;
        }
        return WRAPPER_END.matcher(s.substring(WRAPPER.length())).replaceFirst("");
    }

    private static int rank(String name) {
        return !name.contains("SurfaceView") ? 2 : name.contains("(BLAST)") ? 0 : 1;
    }

    /** Skips frames not shown yet and anything that isn't a row, e.g. an error message. */
    static Latency latency(String out) {
        long period = 0;
        int rows = 0;
        List<Long> presents = new ArrayList<>();
        for (String line : out.split("\\R")) {
            String[] v = line.strip().split("\\s+");
            try {
                if (v.length == 1 && period == 0) {
                    period = Long.parseLong(v[0]);
                } else if (v.length == 3) {
                    long shown = Long.parseLong(v[1]);
                    rows++;
                    if (shown > 0 && shown != PENDING) {
                        presents.add(shown);
                    }
                }
            } catch (NumberFormatException e) {
                // not a number: no frame in this line
            }
        }
        return new Latency(period, rows, presents.stream().mapToLong(Long::longValue).sorted().distinct().toArray());
    }

    /** Frames counted so far per layer, from {@code --timestats -dump}. */
    static Map<String, Long> timestats(String dump) {
        Map<String, Long> frames = new LinkedHashMap<>();
        String layer = null; // the global section before the first layer has a totalFrames too
        for (String line : dump.split("\\R")) {
            String[] kv = line.strip().split("\\s*=\\s*", 2);
            if (kv.length < 2) {
                continue;
            }
            if (kv[0].equals("layerName")) {
                layer = kv[1];
            } else if (kv[0].equals("totalFrames") && layer != null && kv[1].matches("\\d{1,18}")) {
                frames.merge(layer, Long.parseLong(kv[1]), Long::sum);
                layer = null;
            }
        }
        return frames;
    }

    /** The busiest frame layer of {@code pkg} in {@link #timestats}; empty if it has shown nothing yet. */
    static Optional<Long> timestatsFrames(String dump, String pkg) {
        Map<String, Long> all = timestats(dump);
        return layers(String.join("\n", all.keySet()), pkg).stream().map(all::get).max(Long::compare);
    }

    /** {@code count} evenly spaced times in (from, to]: timestats only counts frames, it has no times. */
    static long[] spread(long count, long from, long to) {
        long[] t = new long[(int) Math.min(count, 1000)];
        Arrays.setAll(t, i -> from + (to - from) * (i + 1) / t.length);
        return t;
    }
}
