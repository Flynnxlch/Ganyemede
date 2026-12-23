package com.flynnxchh.scrcpygui.perf;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;

/**
 * Decides from frame times whether the phone runs smoothly. Pure, and every time is the phone's clock in
 * nanoseconds. Android only draws when something changes, so a long pause is idle, not lag. Not thread-safe.
 */
public final class FrameJudge {

    public enum Status { IDLE, MEASURING, LAGGY, UNSTABLE, SMOOTH }

    // Tune these after real games.
    static final int[] COMMON_RATES = {24, 30, 40, 45, 48, 60, 72, 90, 120, 144, 165};
    static final int MIN_ACTIVE_FPS = 10;
    static final int MIN_ACTIVE_SECONDS = 5;
    static final int TARGET_SECONDS = 60;
    static final double TARGET_PERCENTILE = 0.9;
    static final double STUTTER_FACTOR = 2.5;
    static final double LAGGY_BELOW = 0.7;
    static final double UNSTABLE_BELOW = 0.9;
    static final int LAGGY_STUTTERS = 3;
    static final int IDLE_BELOW_FPS = 4; // slower than this for the whole status window: only a clock or cursor moves
    static final int HISTORY_SECONDS = 60;

    private static final long MS = 1_000_000;
    private static final long SECOND = 1000 * MS;
    static final long MIN_STUTTER = 50 * MS;
    static final long LAGGY_GAP = 250 * MS;
    static final long IDLE_GAP = 2 * SECOND;
    static final long STATUS_WINDOW = 5 * SECOND;
    static final long STATUS_HOLD = 2 * SECOND;

    /**
     * @param status  what the last seconds look like right now
     * @param shown   {@code status} once it held for 2 seconds, for the UI
     * @param target  the app's own frame rate; empty until enough was seen
     * @param jank    stutters per frame in percent, last 60 s; empty without a target or exact frame times
     * @param average over the active seconds of {@code perSecond}, like {@code lowest}
     * @param perSecond frames in each of the last 60 seconds, oldest first; shorter at the start
     */
    public record Verdict(Status status, Status shown, int fps, OptionalInt target, OptionalDouble jank,
                          OptionalInt average, OptionalInt lowest, List<Integer> perSecond) {
    }

    private final Deque<Long> frames = new ArrayDeque<>(); // last 60 s
    private final Set<Long> unreliable = new HashSet<>(); // frames whose gap before them we didn't fully see
    private final TreeMap<Long, Integer> seconds = new TreeMap<>(); // clock second → frames; survives idle time
    private long firstNow;
    private long last;
    private boolean exact = true;
    private Status shown = Status.MEASURING;
    private Status candidate = Status.MEASURING;
    private long candidateSince;

    /** Another app is on screen: its target is unknown again. */
    public void reset() {
        frames.clear();
        unreliable.clear();
        seconds.clear();
        firstNow = 0;
        last = 0;
        exact = true;
    }

    /**
     * Adds one read of the phone's frame history; frames already known are skipped.
     *
     * @return false if this read shares no frame with the last one, so frames were missed: read faster
     */
    public boolean addHistory(long[] sorted) {
        boolean missed = last > 0 && sorted.length > 0 && sorted[0] > last;
        if (missed) {
            unreliable.add(sorted[0]);
        }
        add(sorted);
        return !missed;
    }

    /** Adds frames whose exact times aren't known, so jank can't be told. */
    public void addCounted(long[] sorted) {
        exact = false;
        add(sorted);
    }

    private void add(long[] sorted) {
        for (long t : sorted) {
            if (t > last) {
                frames.addLast(t);
                seconds.merge(t / SECOND, 1, Integer::sum);
                last = t;
            }
        }
    }

    /** @param now the phone's clock, the same one as the frame times */
    public Verdict judge(long now) {
        if (firstNow == 0) {
            firstNow = now;
        }
        while (!frames.isEmpty() && frames.peekFirst() <= now - HISTORY_SECONDS * SECOND) {
            unreliable.remove(frames.removeFirst());
        }
        OptionalInt target = target(now);
        long stutterGap = target.isEmpty() ? Long.MAX_VALUE
                : Math.max(MIN_STUTTER, (long) (STUTTER_FACTOR * SECOND / target.getAsInt()));

        int allStutters = 0;
        int recentStutters = 0;
        long recentTime = 0;
        int recentFrames = 0;
        boolean longGap = false;
        long before = 0;
        int inWindow = 0;
        int[] bins = new int[HISTORY_SECONDS];
        long[] times = frames.stream().mapToLong(Long::longValue).toArray();
        long[] movesUntil = new long[times.length]; // when the movement that frame belongs to ends
        for (int i = times.length - 1; i >= 0; i--) {
            boolean ends = i + 1 == times.length || times[i + 1] - times[i] >= LAGGY_GAP;
            movesUntil[i] = ends ? times[i] : movesUntil[i + 1];
        }
        for (int i = 0; i < times.length; i++) {
            long t = times[i];
            inWindow += t > now - STATUS_WINDOW ? 1 : 0;
            if (t <= now) {
                bins[(int) Math.min((now - t) / SECOND, HISTORY_SECONDS - 1)]++;
            }
            long gap = t - before;
            // After a freeze the movement goes on. A clock tick or a scrollbar fading out on a still screen is over at once.
            boolean blip = gap >= LAGGY_GAP && movesUntil[i] - t < LAGGY_GAP;
            if (before > 0 && gap < IDLE_GAP && !blip && !unreliable.contains(t)) {
                boolean stutter = gap >= MIN_STUTTER && gap > stutterGap;
                allStutters += stutter ? 1 : 0;
                if (before >= now - STATUS_WINDOW) {
                    recentStutters += stutter ? 1 : 0;
                    recentTime += gap;
                    recentFrames++;
                    longGap |= gap >= LAGGY_GAP;
                }
            }
            before = t;
        }

        Status status;
        if (last == 0 || now - last >= IDLE_GAP
                || now - firstNow >= STATUS_WINDOW && inWindow < IDLE_BELOW_FPS * (STATUS_WINDOW / SECOND)) {
            status = Status.IDLE;
        } else if (target.isEmpty()) {
            status = Status.MEASURING;
        } else {
            double share = recentTime == 0 ? 1 : (double) recentFrames * SECOND / recentTime / target.getAsInt();
            status = share < LAGGY_BELOW || recentStutters >= LAGGY_STUTTERS || longGap ? Status.LAGGY
                    : share < UNSTABLE_BELOW || recentStutters > 0 ? Status.UNSTABLE : Status.SMOOTH;
        }
        hold(status, now);

        int known = (int) Math.clamp((now - Math.min(firstNow, frames.isEmpty() ? now : frames.peekFirst())) / SECOND
                + 1, 1, HISTORY_SECONDS);
        List<Integer> perSecond = new ArrayList<>(known);
        for (int i = known - 1; i >= 0; i--) {
            perSecond.add(bins[i]);
        }
        var active = perSecond.stream().mapToInt(Integer::intValue).filter(n -> n >= MIN_ACTIVE_FPS).summaryStatistics();
        boolean any = active.getCount() > 0;
        return new Verdict(status, shown, bins[0], target,
                exact && target.isPresent() && !frames.isEmpty()
                        ? OptionalDouble.of(100.0 * allStutters / frames.size()) : OptionalDouble.empty(),
                any ? OptionalInt.of((int) Math.round(active.getAverage())) : OptionalInt.empty(),
                any ? OptionalInt.of(active.getMin()) : OptionalInt.empty(), List.copyOf(perSecond));
    }

    /** The 90th percentile of the active seconds, so a game locked at 30 fps isn't laggy. */
    private OptionalInt target(long now) {
        long current = now / SECOND;
        // The last second or two may still get late frames.
        seconds.headMap(current - 1).values().removeIf(n -> n < MIN_ACTIVE_FPS);
        while (seconds.size() > TARGET_SECONDS + 2) {
            seconds.pollFirstEntry();
        }
        List<Integer> active = seconds.headMap(current).values().stream().filter(n -> n >= MIN_ACTIVE_FPS)
                .sorted().toList();
        if (active.size() < MIN_ACTIVE_SECONDS) {
            return OptionalInt.empty();
        }
        int p90 = active.get((int) Math.ceil(active.size() * TARGET_PERCENTILE) - 1);
        int best = COMMON_RATES[0];
        for (int rate : COMMON_RATES) {
            if (Math.abs(rate - p90) < Math.abs(best - p90)) {
                best = rate;
            }
        }
        return OptionalInt.of(best);
    }

    private void hold(Status status, long now) {
        if (status != candidate) {
            candidate = status;
            candidateSince = now;
        }
        if (now - candidateSince >= STATUS_HOLD) {
            shown = candidate;
        }
    }
}
