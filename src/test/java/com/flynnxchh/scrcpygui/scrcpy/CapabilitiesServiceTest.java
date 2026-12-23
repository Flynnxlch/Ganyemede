package com.flynnxchh.scrcpygui.scrcpy;

import static com.flynnxchh.scrcpygui.scrcpy.CapabilitiesParserTest.sample;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoSource;
import com.flynnxchh.scrcpygui.util.FakeProcessRunner;
import com.flynnxchh.scrcpygui.util.ProcessResult;
import com.flynnxchh.scrcpygui.util.ToolPaths;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class CapabilitiesServiceTest {

    static final Path DIR = Path.of("C:/Tools/scrcpy dir").toAbsolutePath();
    static final Path ADB = DIR.resolve("adb.exe");

    private final ScrcpyLauncherTest.RecordingLog log = new ScrcpyLauncherTest.RecordingLog();
    private final FakeProcessRunner fake = new FakeProcessRunner();
    private final CapabilitiesService service =
            new CapabilitiesService(fake, new ToolPaths.Resolved(DIR.resolve("scrcpy.exe"), DIR.resolve("adb.exe"), List.of()), ADB, log);

    static Device device(String serial, DeviceState state, int sdk) {
        return Device.listed(serial, state, Optional.of("Phone"), Optional.empty(), Optional.empty())
                .withDetails(Optional.empty(), Optional.empty(), Optional.empty(),
                        sdk < 0 ? OptionalInt.empty() : OptionalInt.of(sdk));
    }

    private void stubAll() throws IOException {
        fake.when(a -> a.contains("--list-encoders"), FakeProcessRunner.ok(sample("scrcpy-list-encoders.txt")))
                .when(a -> a.contains("--list-displays"), FakeProcessRunner.ok(sample("scrcpy-list-displays.txt")))
                .when(a -> a.contains("--list-cameras"), FakeProcessRunner.ok(sample("scrcpy-list-cameras.txt")))
                .when(a -> a.contains("--list-camera-sizes"),
                        FakeProcessRunner.ok(sample("scrcpy-list-camera-sizes.txt")));
    }

    @Test
    void queriesAllFour_fromScrcpyDir_withAbsoluteAdbEnv() throws IOException {
        stubAll();
        DeviceCapabilities c = service.get(device("ABC", DeviceState.DEVICE, 33));

        assertEquals(List.of(
                List.of(DIR.resolve("scrcpy.exe").toString(), "--serial=ABC", "--list-encoders"),
                List.of(DIR.resolve("scrcpy.exe").toString(), "--serial=ABC", "--list-displays"),
                List.of(DIR.resolve("scrcpy.exe").toString(), "--serial=ABC", "--list-cameras"),
                List.of(DIR.resolve("scrcpy.exe").toString(), "--serial=ABC", "--list-camera-sizes")),
                fake.calls.stream().map(FakeProcessRunner.Call::command).toList());
        assertTrue(fake.calls.stream().allMatch(call -> call.workingDir().equals(DIR)));
        assertTrue(fake.envs.stream().allMatch(e -> e.equals(Map.of("ADB", ADB.toString()))));
        assertEquals(4, c.encoders().size());
        assertEquals(2, c.displays().size());
        assertEquals(2, c.cameras().size());
        assertEquals(2, c.cameraSizes().size());
    }

    @Test
    void cachedPerSerial_untilRefresh() throws IOException {
        stubAll();
        Device d = device("ABC", DeviceState.DEVICE, 33);
        DeviceCapabilities first = service.get(d);

        assertSame(first, service.get(d));
        assertEquals(4, fake.calls.size());
        assertEquals(Optional.of(first), service.cached("ABC"));

        service.refresh(d);
        assertEquals(8, fake.calls.size());

        service.evict("ABC");
        assertEquals(Optional.empty(), service.cached("ABC"));
    }

    @Test
    void cameraQueriesSkipped_belowAndroid12() throws IOException {
        stubAll();
        DeviceCapabilities c = service.get(device("OLD", DeviceState.DEVICE, 30));

        assertEquals(2, fake.calls.size());
        assertTrue(c.cameras().isEmpty());
    }

    @Test
    void notReadyDevice_isNotQueried() {
        assertSame(DeviceCapabilities.EMPTY, service.get(device("U", DeviceState.UNAUTHORIZED, 33)));
        assertTrue(fake.calls.isEmpty());
        assertEquals(Optional.empty(), service.cached("U"));
    }

    @Test
    void failure_warnsAndFallsBack() {
        fake.on("scrcpy.exe", new ProcessResult(1, "", "ERROR: Server connection failed", false));
        DeviceCapabilities c = service.get(device("ABC", DeviceState.DEVICE, 33));

        assertEquals(DeviceCapabilities.EMPTY, c);
        assertTrue(log.lines.stream().anyMatch(l -> l.startsWith("WARN") && l.contains("--list-encoders")));
    }

    @Test
    void sdkGating() {
        ScrcpyOptions camera = ScrcpyOptions.defaults().toBuilder().videoSource(VideoSource.CAMERA).build();

        ScrcpyOptions g29 = DeviceCapabilities.gate(camera, OptionalInt.of(29));
        assertFalse(g29.audioEnabled());
        assertEquals(VideoSource.DISPLAY, g29.videoSource());

        ScrcpyOptions g30 = DeviceCapabilities.gate(camera, OptionalInt.of(30));
        assertTrue(g30.audioEnabled());
        assertEquals(VideoSource.DISPLAY, g30.videoSource());

        assertEquals(camera, DeviceCapabilities.gate(camera, OptionalInt.of(31)));
        assertEquals(camera, DeviceCapabilities.gate(camera, OptionalInt.empty()));
    }

    @Test
    void aoaInput_gatedToAutomaticOverWifi_keptOverUsb() {
        ScrcpyOptions aoa = ScrcpyOptions.defaults().toBuilder().keyboard(ScrcpyOptions.KeyboardMode.AOA)
                .mouse(ScrcpyOptions.MouseMode.AOA).gamepad(ScrcpyOptions.GamepadMode.AOA).build();
        ScrcpyOptions uhid = ScrcpyOptions.defaults().toBuilder().keyboard(ScrcpyOptions.KeyboardMode.UHID)
                .mouse(ScrcpyOptions.MouseMode.UHID).gamepad(ScrcpyOptions.GamepadMode.UHID).build();

        assertEquals(aoa, DeviceCapabilities.gate(aoa, device("R58N12ABCDE", DeviceState.DEVICE, 34)));
        for (String wifi : List.of("192.168.1.25:5555", "adb-R58-x._adb-tls-connect._tcp")) {
            Device d = device(wifi, DeviceState.DEVICE, 34);
            assertEquals(ScrcpyOptions.defaults(), DeviceCapabilities.gate(aoa, d));
            assertEquals(uhid, DeviceCapabilities.gate(uhid, d));
        }
        // The Android-version rules still apply.
        assertFalse(DeviceCapabilities.gate(aoa, device("R58N12ABCDE", DeviceState.DEVICE, 29)).audioEnabled());
    }
}
