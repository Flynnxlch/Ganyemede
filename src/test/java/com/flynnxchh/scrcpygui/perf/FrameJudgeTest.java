package com.flynnxchh.scrcpygui.perf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.perf.FrameJudge.Status;
import com.flynnxchh.scrcpygui.perf.FrameJudge.Verdict;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Plays generated frame times through the judge in 200 ms steps, like the live reader does. */
class FrameJudgeTest {

    private static final long MS = 1_000_000;
    private static final long START = 1000_000 * MS;

    private final FrameJudge judge = new FrameJudge();
    private final List<Long> frames = new ArrayList<>(List.of(START));
    private int fed;
    private long now = START;
    private Verdict verdict;

    /** Adds frames at {@code fps} and returns every status seen while they play. */
    private Set<Status> play(int fps, double seconds) {
        long base = frames.getLast();
        for (int i = 1; i <= Math.round(fps * seconds); i++) {
            frames.add(base + i * 1000 * MS / fps);
        }
        return watch(frames.getLast());
    }

    private void gap(long ms) {
        frames.add(frames.getLast() + ms * MS);
    }

    private Set<Status> watch(long until) {
        Set<Status> seen = EnumSet.noneOf(Status.class);
        while (now < until) {
            now = Math.min(now + 200 * MS, until);
            int end = fed;
            while (end < frames.size() && frames.get(end) <= now) {
                end++;
            }
            int from = Math.max(0, fed - 5); // reads overlap
            judge.addHistory(frames.subList(from, end).stream().mapToLong(Long::longValue).toArray());
            fed = end;
            verdict = judge.judge(now);
            seen.add(verdict.status());
        }
        return seen;
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 60, 120})
    void steady_isSmooth(int fps) {
        play(fps, 7);
        assertEquals(Set.of(Status.SMOOTH), play(fps, 20));
        assertEquals(fps, verdict.target().orElseThrow());
        assertEquals(fps, verdict.fps(), 1);
        assertEquals(0, verdict.jank().orElseThrow());
    }

    @Test
    void firstSeconds_areMeasuring() {
        assertEquals(Set.of(Status.MEASURING), play(60, 4));
        assertTrue(verdict.jank().isEmpty());
    }

    @Test
    void dropTo35_isLaggy_thenSmoothAgain() {
        play(60, 20);
        play(35, 6);
        assertEquals(Status.LAGGY, verdict.status());
        play(60, 6);
        assertEquals(Status.SMOOTH, verdict.status());
    }

    @Test
    void dropTo50_isUnstable() {
        play(60, 20);
        play(50, 6);
        assertEquals(Status.UNSTABLE, verdict.status());
    }

    @Test
    void one180msGap_isUnstable_thenSmooth() {
        play(60, 20);
        gap(180);
        assertFalse(play(60, 4).contains(Status.LAGGY));
        assertEquals(Status.UNSTABLE, verdict.status());
        play(60, 3);
        assertEquals(Status.SMOOTH, verdict.status());
        assertTrue(verdict.jank().orElseThrow() > 0);
    }

    @Test
    void four120msGapsInFourSeconds_isLaggy() {
        play(60, 20);
        for (int i = 0; i < 4; i++) {
            gap(120);
            play(60, 0.88);
        }
        assertEquals(Status.LAGGY, verdict.status());
    }

    @Test
    void freezeOf1200ms_isLaggy() {
        play(60, 20);
        gap(1200);
        play(60, 1);
        assertEquals(Status.LAGGY, verdict.status());
    }

    /** Seen on a real home screen: its clock redraws it once a second. */
    @Test
    void oneFrameASecond_isIdle_neverLaggy() {
        play(60, 20);
        Set<Status> seen = play(1, 10);
        assertEquals(Set.of(Status.SMOOTH, Status.IDLE), seen);
        assertEquals(Status.IDLE, verdict.shown());
    }

    /** Seen on a real phone: 1.1 s after scrolling stops, the scrollbar fades out. */
    @Test
    void scrollbarFadingOut_isIdle_neverLaggy() {
        play(60, 20);
        gap(1100);
        play(60, 0.2);
        Set<Status> seen = watch(frames.getLast() + 4000 * MS);
        assertEquals(Set.of(Status.SMOOTH, Status.IDLE), seen);
    }

    @Test
    void pauseOf8s_isIdle_neverLaggy() {
        play(60, 20);
        Set<Status> pause = watch(frames.getLast() + 8000 * MS);
        gap(8000);
        Set<Status> after = play(60, 6);
        assertEquals(Set.of(Status.SMOOTH, Status.IDLE), pause);
        assertFalse(after.contains(Status.LAGGY));
        assertEquals(Status.SMOOTH, verdict.status());
        assertEquals(60, verdict.average().orElseThrow(), 2, "idle seconds don't count");
    }

    @Test
    void repeatedAndEmptyReads_changeNothing() {
        play(60, 10);
        int fps = verdict.fps();
        assertTrue(judge.addHistory(new long[0]));
        assertTrue(judge.addHistory(new long[] {frames.get(frames.size() - 2), frames.getLast()}));
        assertEquals(fps, judge.judge(now).fps());
        assertEquals(Status.IDLE, new FrameJudge().judge(START).status(), "no frame at all");
    }

    @Test
    void missedFrames_areReported_notCountedAsLag() {
        play(60, 20);
        long t = frames.getLast() + 600 * MS; // the phone's history moved on before we read it
        frames.add(t);
        fed = frames.size() - 1;
        assertFalse(judge.addHistory(new long[] {t}));
        fed++;
        now = t;
        assertFalse(play(60, 3).contains(Status.LAGGY));
    }

    @Test
    void shownStatus_changesOnlyAfterTwoSeconds() {
        play(60, 20);
        gap(1200);
        play(60, 1);
        assertEquals(Status.LAGGY, verdict.status());
        assertEquals(Status.SMOOTH, verdict.shown());
        play(60, 2);
        assertEquals(Status.LAGGY, verdict.shown());
    }

    @Test
    void countedFrames_giveNoJank() {
        for (int s = 0; s < 8; s++) {
            judge.addCounted(SurfaceFlingerParser.spread(60, START + s * 1000 * MS, START + (s + 1) * 1000 * MS));
        }
        Verdict v = judge.judge(START + 8000 * MS);
        assertEquals(Status.SMOOTH, v.status());
        assertTrue(v.jank().isEmpty());
        judge.reset();
        assertTrue(judge.judge(START + 8000 * MS).target().isEmpty());
    }

    @Test
    void phoneClock_followsTheFreshestFrame() {
        PhoneClock c = new PhoneClock();
        long sleep = 5_000_000 * MS; // uptime counts it, frame times don't
        assertEquals(START, c.now(START + sleep, START), "first read");
        assertEquals(START + 3000 * MS, c.now(START + sleep + 3000 * MS, START), "no new frame: time passes");
        c.now(START + sleep + 3200 * MS, START + 3250 * MS);
        assertEquals(START + 3450 * MS, c.now(START + sleep + 3400 * MS, START + 3250 * MS), "a fresher frame corrects");
        long later = START + sleep * 2; // slept again
        assertEquals(START + 4000 * MS, c.now(later, START + 4000 * MS));
    }
}
