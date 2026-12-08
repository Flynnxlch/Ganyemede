package com.flynnxchh.scrcpygui.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyCommandBuilder;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoCodec;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PresetTest {

    private static final Device DEVICE =
            Device.listed("ABC", DeviceState.DEVICE, Optional.empty(), Optional.empty(), Optional.empty());

    private static List<String> args(Preset p) {
        return ScrcpyCommandBuilder.build(Path.of("scrcpy.exe"), DEVICE, p.applyTo(ScrcpyOptions.defaults()));
    }

    @Test
    void valuesMatchClaudeMd() {
        assertEquals(List.of(1280, 60, 4), List.of(Preset.SMOOTH.maxSize(), Preset.SMOOTH.maxFps(),
                Preset.SMOOTH.videoBitRateM()));
        assertEquals(List.of(1920, 60, 8), List.of(Preset.BALANCED.maxSize(), Preset.BALANCED.maxFps(),
                Preset.BALANCED.videoBitRateM()));
        assertEquals(List.of(0, 60, 16), List.of(Preset.BEST_QUALITY.maxSize(), Preset.BEST_QUALITY.maxFps(),
                Preset.BEST_QUALITY.videoBitRateM()));
        assertEquals(List.of(1024, 30, 2), List.of(Preset.LOW_BANDWIDTH.maxSize(), Preset.LOW_BANDWIDTH.maxFps(),
                Preset.LOW_BANDWIDTH.videoBitRateM()));
        assertEquals("Low bandwidth (Wi-Fi)", Preset.LOW_BANDWIDTH.toString());
    }

    @Test
    void applyTo_keepsOtherSettings() {
        ScrcpyOptions before = ScrcpyOptions.defaults().toBuilder()
                .videoCodec(VideoCodec.H265).audioEnabled(false).stayAwake(true).build();

        ScrcpyOptions after = Preset.SMOOTH.applyTo(before);

        assertEquals(before.toBuilder().maxSize(1280).maxFps(60).videoBitRateM(4).build(), after);
        assertSame(before, Preset.CUSTOM.applyTo(before));
    }

    @Test
    void balanced_omitsDefaultBitrate_bestQuality_omitsMaxSize() {
        List<String> balanced = args(Preset.BALANCED);
        assertTrue(balanced.contains("--max-size=1920"));
        assertTrue(balanced.contains("--max-fps=60"));
        assertFalse(balanced.stream().anyMatch(a -> a.startsWith("--video-bit-rate")));

        List<String> best = args(Preset.BEST_QUALITY);
        assertFalse(best.stream().anyMatch(a -> a.startsWith("--max-size")));
        assertTrue(best.contains("--video-bit-rate=16M"));
    }
}
