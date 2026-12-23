package com.flynnxchh.scrcpygui.perf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.perf.FrameJudge.Status;
import com.flynnxchh.scrcpygui.perf.PerfAdvisor.Suggestion;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Battery;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Cpu;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Memory;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PerfAdvisorTest {

    private static final ScrcpyOptions DEFAULTS = ScrcpyOptions.defaults();

    private final PerfAdvisor advisor = new PerfAdvisor();

    /** Healthy unless a parameter says otherwise. */
    private static PerfSnapshot phone(Status status, int mirror, double cpu, int battery,
                                      double memoryLeft) {
        return new PerfSnapshot("com.example.game", Optional.of(new FrameJudge.Verdict(status, status, 60,
                OptionalInt.of(60), OptionalDouble.of(0), OptionalInt.of(60), OptionalInt.of(60), List.of())),
                OptionalInt.of(mirror), Optional.of(new Cpu(cpu, OptionalDouble.empty())),
                Optional.of(new Memory(OptionalDouble.empty(), 100 - memoryLeft, memoryLeft)), Optional.empty(), Optional.empty(),
                Optional.of(new Battery(battery, false, OptionalDouble.empty(), Optional.empty())), Set.of());
    }

    private static PerfSnapshot mirror(int fps) {
        return phone(Status.SMOOTH, fps, 40, 80, 40);
    }

    /** What is suggested once {@code s} lasted 10 s. */
    private static Optional<Suggestion> after10s(PerfSnapshot s, ScrcpyOptions o, boolean wifi) {
        PerfAdvisor a = new PerfAdvisor();
        assertEquals(Optional.empty(), a.advise(s, o, wifi, 0));
        assertEquals(Optional.empty(), a.advise(s, o, wifi, 9_999));
        return a.advise(s, o, wifi, 10_000);
    }

    @Test
    void eachRule() {
        assertEquals(Optional.empty(), after10s(mirror(58), DEFAULTS, true));
        assertEquals(Optional.of(Suggestion.MIRROR_SLOW_WIFI), after10s(mirror(30), DEFAULTS, true));
        assertEquals(Optional.of(Suggestion.MIRROR_SLOW_USB), after10s(mirror(30), DEFAULTS, false));
        assertEquals(Optional.of(Suggestion.PHONE_BUSY), after10s(phone(Status.LAGGY, 30, 90, 80, 40), DEFAULTS, true));
        assertEquals(Optional.empty(), after10s(phone(Status.LAGGY, 30, 40, 80, 40), DEFAULTS, true));
        assertEquals(Optional.of(Suggestion.BATTERY), after10s(phone(Status.SMOOTH, 60, 40, 19, 40), DEFAULTS, true));
        assertEquals(Optional.of(Suggestion.MEMORY), after10s(phone(Status.SMOOTH, 60, 40, 80, 9), DEFAULTS, true));
    }

    @Test
    void mirrorIsComparedWithItsOwnLimit() {
        assertEquals(Optional.empty(), after10s(mirror(30), DEFAULTS.toBuilder().maxFps(30).build(), false));
        assertEquals(Optional.empty(), after10s(mirror(5),
                DEFAULTS.toBuilder().videoSource(ScrcpyOptions.VideoSource.CAMERA).build(), false));
    }

    @Test
    void interruptedReason_startsOver() {
        advisor.advise(mirror(30), DEFAULTS, true, 0);
        advisor.advise(mirror(60), DEFAULTS, true, 9_000);
        assertEquals(Optional.empty(), advisor.advise(mirror(30), DEFAULTS, true, 11_000));
        assertTrue(advisor.advise(mirror(30), DEFAULTS, true, 21_000).isPresent());
    }

    @Test
    void oneAtATime_andDismissedStaysAway() {
        PerfSnapshot both = phone(Status.SMOOTH, 30, 40, 19, 40);
        advisor.advise(phone(Status.SMOOTH, 60, 40, 19, 40), DEFAULTS, true, 0);
        assertEquals(Optional.of(Suggestion.BATTERY), advisor.advise(both, DEFAULTS, true, 10_000));
        assertEquals(Optional.of(Suggestion.BATTERY), advisor.advise(both, DEFAULTS, true, 30_000), "not swapped");
        advisor.dismiss(Suggestion.BATTERY);
        assertEquals(Optional.of(Suggestion.MIRROR_SLOW_WIFI), advisor.advise(both, DEFAULTS, true, 31_000));
        advisor.dismiss(Suggestion.MIRROR_SLOW_WIFI);
        assertEquals(Optional.empty(), advisor.advise(both, DEFAULTS, true, 90_000));
    }

    @Test
    void apply_goesOneStepDown() {
        assertEquals(4, Suggestion.MIRROR_SLOW_WIFI.applyTo(DEFAULTS).videoBitRateM());
        assertEquals(1280, Suggestion.MIRROR_SLOW_USB.applyTo(DEFAULTS).maxSize());
        ScrcpyOptions lowest = DEFAULTS.toBuilder().maxSize(720).maxFps(30).videoBitRateM(2).build();
        assertEquals(2, Suggestion.MIRROR_SLOW_USB.applyTo(lowest).videoBitRateM());
        assertEquals(60, Suggestion.PHONE_BUSY.applyTo(DEFAULTS).maxFps());
        assertEquals(30, Suggestion.PHONE_BUSY.applyTo(DEFAULTS.toBuilder().maxFps(60).build()).maxFps());
        assertEquals(DEFAULTS, Suggestion.MEMORY.applyTo(DEFAULTS));

        ScrcpyOptions battery = Suggestion.BATTERY.applyTo(DEFAULTS);
        assertEquals(1024, battery.maxSize());
        assertTrue(battery.turnScreenOff());
        assertFalse(Suggestion.BATTERY.applyTo(DEFAULTS.toBuilder().control(false).build()).turnScreenOff());
    }

    @Test
    void nothingLeftToChange_isNotSuggested() {
        ScrcpyOptions lowest = DEFAULTS.toBuilder().maxSize(720).maxFps(30).videoBitRateM(2).build();
        assertEquals(Optional.empty(), after10s(mirror(10), lowest, false));
        assertEquals(Optional.of(Suggestion.MIRROR_SLOW_WIFI), after10s(mirror(10), lowest, true), "USB still helps");
    }
}
