package com.flynnxchh.scrcpygui.scrcpy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.AudioCodec;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.AudioSource;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.CameraFacing;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.CaptureOrientation;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.GamepadMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.KeyboardMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.MouseMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.RecordFormat;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.TextInputMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoCodec;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ScrcpyCommandBuilderTest {

    static final Path EXE = Path.of("C:/Users/me/project fork/Drop/scrcpy/scrcpy.exe");
    static final Device PHONE = Device.listed("R58N12ABCDE", DeviceState.DEVICE, Optional.of("Galaxy_A52"),
            Optional.empty(), Optional.empty());
    static final List<String> BASE = List.of(EXE.toString(), "--serial=R58N12ABCDE",
            "--window-title=Galaxy A52 (R58N12ABCDE)");

    /** The flags after the three always-sent arguments. */
    private static List<String> extra(UnaryOperator<ScrcpyOptions.Builder> change) {
        List<String> cmd = ScrcpyCommandBuilder.build(EXE, PHONE, change.apply(new ScrcpyOptions.Builder()).build());
        assertEquals(BASE, cmd.subList(0, 3));
        return cmd.subList(3, cmd.size());
    }

    @Test
    void defaults_recordMkv_becauseItSurvivesAForcedStop() {
        assertEquals(ScrcpyOptions.RecordFormat.MKV, ScrcpyOptions.defaults().recordFormat());
    }

    @Test
    void withBehaviourOf_copiesOnlyTheBehaviourSettings() {
        ScrcpyOptions saved = new ScrcpyOptions.Builder().maxSize(1280).build();
        ScrcpyOptions panel = new ScrcpyOptions.Builder().maxSize(720).control(false).stayAwake(true)
                .showTouches(true).turnScreenOff(true).powerOffOnClose(true).build();

        assertEquals(panel.toBuilder().maxSize(1280).build(), saved.withBehaviourOf(panel));
    }

    @Test
    void defaults_sendOnlyExeSerialAndTitle() {
        assertEquals(BASE, ScrcpyCommandBuilder.build(EXE, PHONE, ScrcpyOptions.defaults()));
    }

    @Test
    void explicitDefaultValues_areOmitted() {
        assertEquals(List.of(), extra(b -> b.maxSize(0).maxFps(0).videoBitRateM(8).videoCodec(VideoCodec.H264)
                .videoEncoder("  ").videoSource(VideoSource.DISPLAY).displayId(0)
                .orientation(CaptureOrientation.DEG_0, false).audioEnabled(true).audioSource(AudioSource.OUTPUT)
                .audioCodec(AudioCodec.OPUS).audioBitRateK(128).control(true).windowSize(0, 0)));
    }

    @Test
    void windowTitle_withoutModel_isJustTheSerial() {
        Device noModel = Device.listed("192.168.1.20:5555", DeviceState.DEVICE, Optional.empty(), Optional.empty(),
                Optional.empty());
        List<String> cmd = ScrcpyCommandBuilder.build(EXE, noModel, ScrcpyOptions.defaults());
        assertEquals("--window-title=192.168.1.20:5555", cmd.get(2));
    }

    @ParameterizedTest
    @CsvSource({"1920", "1600", "1280", "1024", "720"})
    void maxSize(int n) {
        assertEquals(List.of("--max-size=" + n), extra(b -> b.maxSize(n)));
    }

    @ParameterizedTest
    @CsvSource({"30", "60", "90", "120"})
    void maxFps(int n) {
        assertEquals(List.of("--max-fps=" + n), extra(b -> b.maxFps(n)));
    }

    @ParameterizedTest
    @CsvSource({"2", "4", "16", "32", "12"}) // presets plus a custom slider value
    void videoBitRate(int m) {
        assertEquals(List.of("--video-bit-rate=" + m + "M"), extra(b -> b.videoBitRateM(m)));
    }

    @Test
    void printFps() {
        assertEquals(List.of("--print-fps"), extra(b -> b.printFps(true)));
        assertTrue(extra(b -> b.printFps(true).record(Path.of("a.mkv"), RecordFormat.MKV, true)).stream()
                .noneMatch("--print-fps"::equals), "no window, no mirror fps");
    }

    @Test
    void videoCodecs() {
        assertEquals(List.of("--video-codec=h265"), extra(b -> b.videoCodec(VideoCodec.H265)));
        assertEquals(List.of("--video-codec=av1"), extra(b -> b.videoCodec(VideoCodec.AV1)));
    }

    @Test
    void videoEncoder() {
        assertEquals(List.of("--video-encoder=c2.exynos.h264.encoder"),
                extra(b -> b.videoEncoder("c2.exynos.h264.encoder")));
    }

    @Test
    void displayId() {
        assertEquals(List.of("--display-id=2"), extra(b -> b.displayId(2)));
    }

    @ParameterizedTest
    @CsvSource({"DEG_0,0", "DEG_90,90", "DEG_180,180", "DEG_270,270",
            "FLIP_0,flip0", "FLIP_90,flip90", "FLIP_180,flip180", "FLIP_270,flip270"})
    void orientation_withAndWithoutLock(CaptureOrientation o, String value) {
        List<String> unlocked = extra(b -> b.orientation(o, false));
        assertEquals(o == CaptureOrientation.DEG_0 ? List.of() : List.of("--capture-orientation=" + value), unlocked);
        assertEquals(List.of("--capture-orientation=@" + value), extra(b -> b.orientation(o, true)));
    }

    @Test
    void audioOff_suppressesAudioSubFlags() {
        assertEquals(List.of("--no-audio"), extra(b -> b.audioEnabled(false).audioSource(AudioSource.MIC)
                .audioCodec(AudioCodec.AAC).audioBitRateK(256)));
    }

    @Test
    void audioSourceCodecAndBitRate() {
        assertEquals(List.of("--audio-source=playback"), extra(b -> b.audioSource(AudioSource.PLAYBACK)));
        assertEquals(List.of("--audio-source=mic"), extra(b -> b.audioSource(AudioSource.MIC)));
        assertEquals(List.of("--audio-codec=aac"), extra(b -> b.audioCodec(AudioCodec.AAC)));
        assertEquals(List.of("--audio-codec=flac"), extra(b -> b.audioCodec(AudioCodec.FLAC)));
        assertEquals(List.of("--audio-codec=raw"), extra(b -> b.audioCodec(AudioCodec.RAW)));
        assertEquals(List.of("--audio-bit-rate=64K"), extra(b -> b.audioBitRateK(64)));
        assertEquals(List.of("--audio-bit-rate=192K"), extra(b -> b.audioBitRateK(192)));
        assertEquals(List.of("--audio-bit-rate=256K"), extra(b -> b.audioBitRateK(256)));
    }

    @Test
    void controlAndBehaviourToggles() {
        assertEquals(List.of("--no-control"), extra(b -> b.control(false)));
        assertEquals(List.of("--stay-awake"), extra(b -> b.stayAwake(true)));
        assertEquals(List.of("--show-touches"), extra(b -> b.showTouches(true)));
        assertEquals(List.of("--turn-screen-off"), extra(b -> b.turnScreenOff(true)));
        assertEquals(List.of("--power-off-on-close"), extra(b -> b.powerOffOnClose(true)));
    }

    @Test
    void inputModes_everyValue_automaticOmitted() {
        for (KeyboardMode k : KeyboardMode.values()) {
            assertEquals(k == KeyboardMode.AUTOMATIC ? List.of() : List.of("--keyboard=" + k.flag()),
                    extra(b -> b.keyboard(k)));
        }
        for (MouseMode m : MouseMode.values()) {
            assertEquals(m == MouseMode.AUTOMATIC ? List.of() : List.of("--mouse=" + m.flag()),
                    extra(b -> b.mouse(m)));
        }
        for (GamepadMode g : GamepadMode.values()) {
            assertEquals(g == GamepadMode.AUTOMATIC ? List.of() : List.of("--gamepad=" + g.flag()),
                    extra(b -> b.gamepad(g)));
        }
    }

    /** The help lists the accepted values per option, e.g. {@code "disabled", "uhid" and "aoa"}. */
    @Test
    void inputModeValues_areListedInPinnedHelp() throws Exception {
        String help = Files.readString(Path.of("docs/scrcpy-help-v5.0.1.txt"));
        Map<String, List<String>> sent = Map.of(
                "keyboard", Stream.of(KeyboardMode.values()).skip(1).map(KeyboardMode::flag).toList(),
                "mouse", Stream.of(MouseMode.values()).skip(1).map(MouseMode::flag).toList(),
                "gamepad", Stream.of(GamepadMode.values()).skip(1).map(GamepadMode::flag).toList());
        sent.forEach((option, values) -> {
            Matcher m = Pattern.compile("--" + option + "=mode\\R.*\\R\\s+Possible values are ([^.]+)\\.").matcher(help);
            assertTrue(m.find(), option);
            assertEquals(Set.copyOf(values), Pattern.compile("\"(\\w+)\"").matcher(m.group(1)).results()
                    .map(r -> r.group(1)).collect(Collectors.toSet()), option);
        });
    }

    @Test
    void textInputAndClipboard() {
        assertEquals(List.of("--prefer-text"), extra(b -> b.textInput(TextInputMode.PREFER_TEXT)));
        assertEquals(List.of("--raw-key-events"), extra(b -> b.textInput(TextInputMode.RAW_KEY_EVENTS)));
        assertEquals(List.of("--no-clipboard-autosync"), extra(b -> b.clipboardAutosync(false)));
        assertEquals(List.of("--legacy-paste"), extra(b -> b.legacyPaste(true)));
    }

    @Test
    void controlOff_suppressesEveryInputFlag() {
        assertEquals(List.of("--no-control"), extra(b -> b.control(false).keyboard(KeyboardMode.UHID).mouse(MouseMode.AOA)
                .gamepad(GamepadMode.DISABLED).textInput(TextInputMode.RAW_KEY_EVENTS).clipboardAutosync(false)
                .legacyPaste(true)));
    }

    @Test
    void windowToggles() {
        assertEquals(List.of("--always-on-top"), extra(b -> b.alwaysOnTop(true)));
        assertEquals(List.of("--fullscreen"), extra(b -> b.fullscreen(true)));
        assertEquals(List.of("--window-borderless"), extra(b -> b.borderless(true)));
    }

    @Test
    void windowPositionAndSize() {
        assertEquals(List.of("--window-x=-1200", "--window-y=0", "--window-width=540", "--window-height=1200"),
                extra(b -> b.windowPosition(OptionalInt.of(-1200), OptionalInt.of(0)).windowSize(540, 1200)));
        assertEquals(List.of(), extra(b -> b.windowSize(-5, 0)));
    }

    @Test
    void camera_allFlags_andMaxSizeDroppedWhenCameraSizeSet() {
        assertEquals(List.of("--video-source=camera", "--camera-facing=front", "--camera-size=1920x1080",
                        "--camera-fps=60"),
                extra(b -> b.videoSource(VideoSource.CAMERA).maxSize(1024).cameraFacing(CameraFacing.FRONT)
                        .cameraSize("1920x1080").cameraFps(60).displayId(3)));
    }

    @Test
    void camera_withoutCameraSize_keepsMaxSize() {
        assertEquals(List.of("--max-size=1024", "--video-source=camera", "--camera-facing=external"),
                extra(b -> b.videoSource(VideoSource.CAMERA).maxSize(1024).cameraFacing(CameraFacing.EXTERNAL)));
        assertEquals(List.of("--video-source=camera", "--camera-facing=back"),
                extra(b -> b.videoSource(VideoSource.CAMERA).cameraFacing(CameraFacing.BACK)));
    }

    @Test
    void cameraFields_ignoredInDisplayMode() {
        assertEquals(List.of("--max-size=1024"), extra(b -> b.maxSize(1024).cameraFacing(CameraFacing.FRONT)
                .cameraSize("1920x1080").cameraFps(60)));
    }

    @Test
    void record_matchingExtension_omitsFormat() {
        Path mp4 = Path.of("C:/Videos/My Phone/clip.mp4");
        Path mkv = Path.of("C:/Videos/clip.MKV");
        assertEquals(List.of("--record=" + mp4), extra(b -> b.record(mp4, RecordFormat.MP4, false)));
        assertEquals(List.of("--record=" + mkv), extra(b -> b.record(mkv, RecordFormat.MKV, false)));
    }

    @Test
    void record_otherExtension_addsFormat() {
        Path f = Path.of("C:/Videos/clip.mp4");
        assertEquals(List.of("--record=" + f, "--record-format=mkv"), extra(b -> b.record(f, RecordFormat.MKV, false)));
        Path none = Path.of("C:/Videos/clip");
        assertEquals(List.of("--record=" + none, "--record-format=mp4"),
                extra(b -> b.record(none, RecordFormat.MP4, false)));
    }

    @Test
    void recordWithoutWindow_onlyWhileRecording() {
        Path f = Path.of("C:/Videos/clip.mp4");
        assertEquals(List.of("--record=" + f, "--no-window", "--no-playback"),
                extra(b -> b.record(f, RecordFormat.MP4, true)));
        assertEquals(List.of(), extra(b -> b.record(null, RecordFormat.MP4, true)));
    }

    @Test
    void pathsWithSpaces_areNotQuotedInTheCommand() {
        Path f = Path.of("C:/My Videos/a b.mp4");
        List<String> cmd = ScrcpyCommandBuilder.build(EXE, PHONE,
                new ScrcpyOptions.Builder().record(f, RecordFormat.MP4, false).build());
        assertEquals(EXE.toString(), cmd.get(0));
        assertTrue(cmd.stream().noneMatch(s -> s.contains("\"")), cmd::toString);
    }

    @Test
    void preview_quotesOnlyArgumentsWithSpaces() {
        assertEquals("\"" + EXE + "\" --serial=R58N12ABCDE \"--window-title=Galaxy A52 (R58N12ABCDE)\"",
                ScrcpyCommandBuilder.preview(BASE));
    }

    @Test
    void toBuilder_copiesEveryField() {
        ScrcpyOptions o = new ScrcpyOptions.Builder().maxSize(720).maxFps(30).videoBitRateM(2)
                .videoCodec(VideoCodec.AV1).videoEncoder("enc").videoSource(VideoSource.CAMERA).displayId(1)
                .orientation(CaptureOrientation.FLIP_90, true).audioEnabled(false).audioSource(AudioSource.MIC)
                .audioCodec(AudioCodec.RAW).audioBitRateK(64).control(false).stayAwake(true).showTouches(true)
                .turnScreenOff(true).powerOffOnClose(true).alwaysOnTop(true).fullscreen(true).borderless(true)
                .windowPosition(OptionalInt.of(1), OptionalInt.of(2)).windowSize(3, 4)
                .cameraFacing(CameraFacing.BACK).cameraSize("640x480").cameraFps(15)
                .record(Path.of("x.mkv"), RecordFormat.MKV, true).keyboard(KeyboardMode.UHID).mouse(MouseMode.AOA)
                .gamepad(GamepadMode.DISABLED).textInput(TextInputMode.RAW_KEY_EVENTS).clipboardAutosync(false)
                .legacyPaste(true).printFps(true).build();
        assertEquals(o, o.toBuilder().build());
    }

    /** §5: every flag the builder can emit must exist in the pinned help text. */
    @Test
    void everyEmittedFlag_existsInPinnedHelp() throws Exception {
        String help = Files.readString(Path.of("docs/scrcpy-help-v5.0.1.txt"));
        String src = Files.readString(Path.of("src/main/java/com/flynnxchh/scrcpygui/scrcpy/ScrcpyCommandBuilder.java"));
        Matcher m = Pattern.compile("\"(--[a-z-]+)=?\"").matcher(src);
        int n = 0;
        while (m.find()) {
            n++;
            assertTrue(Pattern.compile("(?m)^\\s+(-\\w, )?" + Pattern.quote(m.group(1)) + "\\b").matcher(help).find(),
                    m.group(1) + " is not in docs/scrcpy-help-v5.0.1.txt");
        }
        assertTrue(n >= 30, "expected to find the flags in the builder source, found " + n);
    }
}
