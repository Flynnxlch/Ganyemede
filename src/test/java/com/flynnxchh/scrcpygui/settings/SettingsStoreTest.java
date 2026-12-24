package com.flynnxchh.scrcpygui.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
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
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsStoreTest {

    @TempDir
    Path tmp;

    @Test
    void missingFile_givesDefaults() {
        assertEquals(SettingsStore.Saved.DEFAULTS, new SettingsStore(tmp).load("ABC"));
    }

    @Test
    void roundTrip_everyFieldChanged_recordFileNotSaved() {
        ScrcpyOptions o = new ScrcpyOptions.Builder()
                .maxSize(1024).maxFps(90).videoBitRateM(23).videoCodec(VideoCodec.AV1)
                .videoEncoder("c2.android.av1.encoder").videoSource(VideoSource.CAMERA).displayId(2)
                .orientation(CaptureOrientation.FLIP_270, true)
                .audioEnabled(false).audioSource(AudioSource.MIC).audioCodec(AudioCodec.FLAC).audioBitRateK(256)
                .control(false).stayAwake(true).showTouches(true).turnScreenOff(true).powerOffOnClose(true)
                .alwaysOnTop(true).fullscreen(true).borderless(true)
                .windowPosition(OptionalInt.of(-50), OptionalInt.of(0)).windowSize(800, 600)
                .cameraFacing(CameraFacing.FRONT).cameraSize("1920x1080").cameraFps(60)
                .record(Path.of("x.mkv"), RecordFormat.MKV, true)
                .keyboard(KeyboardMode.UHID).mouse(MouseMode.AOA)
                .gamepad(GamepadMode.DISABLED).textInput(TextInputMode.RAW_KEY_EVENTS).clipboardAutosync(false)
                .legacyPaste(true)
                .build();
        SettingsStore s = new SettingsStore(tmp);

        s.save("ABC", o, Preset.LOW_BANDWIDTH);
        SettingsStore.Saved back = s.load("ABC");

        assertEquals(o.withSharedOf(ScrcpyOptions.defaults()).toBuilder().record(null, ScrcpyOptions.defaults().recordFormat(),
                false).build(), back.options(), "Input and Recording aren't per device");
        assertEquals(Preset.LOW_BANDWIDTH, back.preset());
    }

    @Test
    void sharedSettings_areInTheAppConfig() throws IOException {
        ScrcpyOptions o = new ScrcpyOptions.Builder()
                .record(Path.of("x.mkv"), RecordFormat.MKV, true)
                .keyboard(KeyboardMode.UHID).mouse(MouseMode.AOA)
                .gamepad(GamepadMode.DISABLED).textInput(TextInputMode.RAW_KEY_EVENTS).clipboardAutosync(false)
                .legacyPaste(true).build();
        AppConfig c = new AppConfig(tmp);
        c.shared(o);
        c.save();
        assertEquals(o.toBuilder().record(null, RecordFormat.MKV, true).build(), new AppConfig(tmp).load().shared());

        Files.writeString(c.file(), "keyboard=otg\ngamepad=SDK\ntextInput=\nmouse=UHID\n", StandardCharsets.UTF_8);
        assertEquals(ScrcpyOptions.defaults().toBuilder().mouse(MouseMode.UHID).build(),
                new AppConfig(tmp).load().shared(), "a bad value falls back by itself");
    }

    @Test
    void wifiAndMdnsSerials_getSafeDistinctFiles() {
        List<String> serials = List.of("192.168.1.25:5555", "[fe80::1]:5555",
                "adb-R58M12ABCDE-AbCdEf._adb-tls-connect._tcp", "abc", "ABC");
        SettingsStore s = new SettingsStore(tmp);
        for (String serial : serials) {
            s.save(serial, ScrcpyOptions.defaults().toBuilder().maxFps(serial.length()).build(), Preset.CUSTOM);
        }

        Set<String> names = serials.stream().map(SettingsStore::fileName)
                .map(n -> n.toLowerCase(Locale.ROOT)).collect(Collectors.toSet()); // Windows ignores case
        assertEquals(serials.size(), names.size());
        assertTrue(names.stream().allMatch(n -> n.matches("[0-9a-f]+\\.properties")));
        for (String serial : serials) {
            assertEquals(serial.length(), s.load(serial).options().maxFps());
        }
    }

    @Test
    void corruptOrPartialFile_fallsBackPerField() throws IOException {
        SettingsStore s = new SettingsStore(tmp);
        Files.createDirectories(s.file("A").getParent());
        Files.writeString(s.file("A"), "maxFps=abc\nvideoCodec=VP9\nmaxSize=720\npreset=NOPE\nkeyboard=UHID\n",
                StandardCharsets.UTF_8);
        Files.writeString(s.file("B"), "bad=\\u00zz\n", StandardCharsets.UTF_8); // malformed escape

        SettingsStore.Saved a = s.load("A");
        assertEquals(ScrcpyOptions.defaults().toBuilder().maxSize(720).build(), a.options());
        assertEquals(Preset.CUSTOM, a.preset());
        assertEquals(SettingsStore.Saved.DEFAULTS, s.load("B"));
        assertNotEquals(s.file("A"), s.file("B"));
    }
}
