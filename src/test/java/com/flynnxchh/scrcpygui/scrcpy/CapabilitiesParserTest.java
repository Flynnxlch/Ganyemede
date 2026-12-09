package com.flynnxchh.scrcpygui.scrcpy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.scrcpy.DeviceCapabilities.Camera;
import com.flynnxchh.scrcpygui.scrcpy.DeviceCapabilities.Display;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoCodec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CapabilitiesParserTest {

    static String sample(String name) throws IOException {
        return Files.readString(Path.of("src/test/resources/samples", name));
    }

    @Test
    void encoders_videoOnly_quotesStripped_unsupportedCodecsSkipped() throws IOException {
        var caps = new DeviceCapabilities(CapabilitiesService.parseEncoders(sample("scrcpy-list-encoders.txt")),
                List.of(), List.of(), Map.of());

        assertEquals(List.of("c2.exynos.h264.encoder", "OMX.google.h264.encoder"),
                caps.encoderNames(VideoCodec.H264));
        assertEquals(List.of("c2.exynos.hevc.encoder"), caps.encoderNames(VideoCodec.H265));
        assertEquals(List.of("c2.android.av1.encoder"), caps.encoderNames(VideoCodec.AV1));
        assertEquals(4, caps.encoders().size()); // vp8 and audio encoders left out
    }

    @Test
    void displays_withSizeLabel() throws IOException {
        List<Display> d = CapabilitiesService.parseDisplays(sample("scrcpy-list-displays.txt"));

        assertEquals(List.of(new Display(0, Optional.of("1080x2400")), new Display(2, Optional.of("1920x1080"))), d);
        assertEquals("2 (1920x1080)", d.get(1).toString());
    }

    @Test
    void cameras() throws IOException {
        assertEquals(List.of(new Camera("0", "back", "4032x3024"), new Camera("1", "front", "3264x2448")),
                CapabilitiesService.parseCameras(sample("scrcpy-list-cameras.txt")));
    }

    @Test
    void cameraSizes_perCamera_highSpeedSkipped() throws IOException {
        Map<String, List<String>> s = CapabilitiesService.parseCameraSizes(sample("scrcpy-list-camera-sizes.txt"));

        assertEquals(List.of("4032x3024", "3840x2160", "1920x1080", "1280x720"), s.get("0"));
        assertEquals(List.of("3264x2448", "1920x1080", "640x480"), s.get("1"));
    }

    @Test
    void emptyOrGarbage_givesEmptyLists() {
        String junk = "ERROR: Could not find any ADB device\n";
        assertTrue(CapabilitiesService.parseEncoders(junk).isEmpty());
        assertTrue(CapabilitiesService.parseDisplays("").isEmpty());
        assertTrue(CapabilitiesService.parseCameras(junk).isEmpty());
        assertTrue(CapabilitiesService.parseCameraSizes(junk).isEmpty());
    }

    @Test
    void cameraSizes_filteredByFacing_distinct() throws IOException {
        DeviceCapabilities c = new DeviceCapabilities(java.util.List.of(), java.util.List.of(),
                CapabilitiesService.parseCameras(sample("scrcpy-list-cameras.txt")),
                CapabilitiesService.parseCameraSizes(sample("scrcpy-list-camera-sizes.txt")));
        var back = java.util.Optional.of(ScrcpyOptions.CameraFacing.BACK);
        var front = java.util.Optional.of(ScrcpyOptions.CameraFacing.FRONT);
        var external = java.util.Optional.of(ScrcpyOptions.CameraFacing.EXTERNAL);

        assertEquals(java.util.List.of("4032x3024", "3840x2160", "1920x1080", "1280x720"), c.cameraSizes(back));
        assertEquals(java.util.List.of("3264x2448", "1920x1080", "640x480"), c.cameraSizes(front));
        assertEquals(java.util.List.of(), c.cameraSizes(external));
        assertEquals(java.util.List.of("4032x3024", "3840x2160", "1920x1080", "1280x720", "3264x2448", "640x480"),
                c.cameraSizes(java.util.Optional.empty()));
    }
}
