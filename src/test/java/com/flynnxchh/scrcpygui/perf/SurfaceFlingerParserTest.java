package com.flynnxchh.scrcpygui.perf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.perf.SurfaceFlingerParser.Latency;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SurfaceFlingerParserTest {

    private static final String PKG = "com.example.game";
    private static final String MAIN = "com.example.game/com.example.game.Main";

    static String sample(String name) throws IOException {
        return Files.readString(Path.of("src/test/resources/samples/perf", name));
    }

    @Test
    void foreground_skipsSystemPanels() throws Exception {
        assertEquals(Optional.of(PKG), SurfaceFlingerParser.foregroundPackage(sample("window-focus.txt")));
        assertEquals(Optional.of("com.a.b"), SurfaceFlingerParser.foregroundPackage(
                "    topResumedActivity=ActivityRecord{12ab u0 com.a.b/.Main t7}"));
        assertEquals(Optional.empty(), SurfaceFlingerParser.foregroundPackage("mCurrentFocus=null"));
    }

    @Test
    void layers_keepTheFullName_andPutTheGameSurfaceFirst() throws Exception {
        assertEquals(List.of("SurfaceView - " + MAIN + "#0", MAIN + "#0"),
                SurfaceFlingerParser.layers(sample("sf-list-android10.txt"), PKG));
        assertEquals(List.of("SurfaceView[" + MAIN + "](BLAST)#169", "SurfaceView[" + MAIN + "]#168",
                "3fd21aa " + MAIN + "#161", MAIN + "#167"),
                SurfaceFlingerParser.layers(sample("sf-list-android15.txt"), PKG));
        assertEquals("f5fea55 SurfaceView[" + MAIN + "](BLAST)#163",
                SurfaceFlingerParser.layers(sample("sf-list-android17.txt"), PKG).get(0));
    }

    @Test
    void realAndroid16_namesContainATime() throws Exception {
        assertEquals(Optional.of("com.android.settings"),
                SurfaceFlingerParser.foregroundPackage(sample("real-android16-focus.txt")));
        assertEquals(List.of("com.android.settings/com.android.settings.Settings$DevelopmentSettingsActivity "
                + "12-23 13:44:49.595#305114"),
                SurfaceFlingerParser.layers(sample("real-android16-sf-list.txt"), "com.android.settings"));
    }

    @Test
    void latency_usesTheSecondColumn_withoutPendingAndRepeatedRows() throws Exception {
        Latency l = SurfaceFlingerParser.latency(sample("sf-latency.txt"));
        assertEquals(16_666_666, l.periodNs());
        assertArrayEquals(new long[] {500016666666L, 500033333332L}, l.presents());
        assertEquals(5, l.rows());
        assertEquals(0, SurfaceFlingerParser.latency("16666666\n").presents().length, "wrong layer name");
        assertEquals(0, SurfaceFlingerParser.latency("Permission Denial: can't dump\n").rows());
    }

    /** Judged as if read right after the last frame, once the app has been watched for 6 s. */
    @ParameterizedTest
    @CsvSource({"game,MEASURING", "home,IDLE", "scroll-stop,MEASURING"})
    void realAndroid16_latency(String screen, FrameJudge.Status expected) throws Exception {
        long[] frames = SurfaceFlingerParser.latency(sample("real-android16-latency-" + screen + ".txt")).presents();
        assertTrue(frames.length > 10, "frames: " + frames.length);
        FrameJudge judge = new FrameJudge();
        judge.judge(frames[frames.length - 1] - 6_000_000_000L);
        judge.addHistory(frames);
        assertEquals(expected, judge.judge(frames[frames.length - 1]).status(), "two seconds are too few for a target");
    }

    @Test
    void interval_isHalfTheHistory_withinLimits() {
        assertEquals(250, new Latency(8_333_333, 60, new long[0]).intervalMs() + 1); // 249.99 rounds down
        assertEquals(500, new Latency(16_666_666, 127, new long[0]).intervalMs());
        assertEquals(150, new Latency(8_333_333, 10, new long[0]).intervalMs());
        assertEquals(200, new Latency(0, 0, new long[0]).intervalMs());
    }

    @Test
    void timestats_countsTheBusiestLayerOfTheApp() throws Exception {
        assertEquals(Optional.of(598L), SurfaceFlingerParser.timestatsFrames(sample("sf-timestats.txt"), PKG));
        assertEquals(Optional.empty(), SurfaceFlingerParser.timestatsFrames(sample("sf-timestats.txt"), "com.other"));
        assertArrayEquals(new long[] {150, 200}, SurfaceFlingerParser.spread(2, 100, 200));
    }
}
