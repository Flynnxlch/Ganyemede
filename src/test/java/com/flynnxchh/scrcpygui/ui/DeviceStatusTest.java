package com.flynnxchh.scrcpygui.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession.State;
import com.flynnxchh.scrcpygui.ui.DeviceStatus.Filter;
import com.flynnxchh.scrcpygui.ui.DeviceStatus.Filter.Connection;
import com.flynnxchh.scrcpygui.ui.DeviceStatus.Pending;
import com.flynnxchh.scrcpygui.ui.StatusText.Tone;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DeviceStatusTest {

    private static Device device(String serial, DeviceState state) {
        return Device.listed(serial, state, Optional.of("Pixel_7"), Optional.empty(), Optional.empty());
    }

    private static final Device USB = device("SER123", DeviceState.DEVICE);
    private static final Device LOCKED_WIFI = device("10.0.0.5:5555", DeviceState.UNAUTHORIZED);

    private static DeviceStatus of(State session, Pending pending, boolean failed) {
        return DeviceStatus.of(USB, session, pending, failed);
    }

    @Test
    void aClickShowsItsTargetBeforeTheProcessAnswers() {
        assertEquals(new DeviceStatus(Tone.BUSY, "Starting", true, true), of(State.IDLE, Pending.STARTING, false));
        assertEquals(new DeviceStatus(Tone.BUSY, "Stopping", false, true), of(State.RUNNING, Pending.STOPPING, false));
        assertEquals(new DeviceStatus(Tone.BUSY, "Starting", true, true), of(State.RUNNING, Pending.STARTING, false),
                "a restart");
    }

    @Test
    void sessionStates() {
        assertEquals("Ready", of(State.IDLE, null, false).text());
        assertEquals("Ready", of(State.STOPPED, null, false).text());
        assertEquals("Ready", of(State.ERROR, null, false).text(), "rolled back");
        assertEquals(new DeviceStatus(Tone.ERROR, "Error", false, false), of(State.ERROR, null, true));
        assertEquals(new DeviceStatus(Tone.RUNNING, "Mirroring", true, false), of(State.RUNNING, null, false));
    }

    @Test
    void unusableDevices() {
        assertEquals(new DeviceStatus(Tone.ERROR, "Unauthorized", false, false),
                DeviceStatus.of(LOCKED_WIFI, State.IDLE, null, false));
        assertEquals(Tone.BUSY, DeviceStatus.of(device("X", DeviceState.OFFLINE), State.IDLE, null, false).tone());
        assertTrue(DeviceStatus.of(device("X", DeviceState.OFFLINE), State.RUNNING, null, false).showStop(),
                "a mirror can still be stopped after the phone drops");
    }

    private static boolean matches(String query, Connection c, Filter.State s, Device d, State session) {
        return new Filter(query, c, s).matches(d, DeviceStatus.of(d, session, null, false));
    }

    @Test
    void filter() {
        assertTrue(matches(" pixel 7 ", Connection.ALL, Filter.State.ALL, USB, State.IDLE), "shown name, any case");
        assertTrue(matches("ser1", Connection.USB, Filter.State.READY, USB, State.IDLE));
        assertFalse(matches("galaxy", Connection.ALL, Filter.State.ALL, USB, State.IDLE));
        assertFalse(matches("", Connection.WIFI, Filter.State.ALL, USB, State.IDLE));
        assertTrue(matches("", Connection.WIFI, Filter.State.ATTENTION, LOCKED_WIFI, State.IDLE));
        assertFalse(matches("", Connection.ALL, Filter.State.READY, LOCKED_WIFI, State.IDLE));
        assertFalse(matches("", Connection.ALL, Filter.State.READY, USB, State.RUNNING));
        assertTrue(matches("", Connection.ALL, Filter.State.RUNNING, USB, State.RUNNING));
    }

    @Test
    void settingsSummary() {
        ScrcpyOptions o = ScrcpyOptions.defaults();
        assertEquals("Native · Any fps · 8 Mbps", SessionPanelController.summary(o));
        assertEquals("1920 · 60 fps · 4 Mbps", SessionPanelController.summary(
                o.toBuilder().maxSize(1920).maxFps(60).videoBitRateM(4).build()));
        assertEquals("1280x720 · Any fps · 8 Mbps", SessionPanelController.summary(o.toBuilder().maxSize(1920)
                .videoSource(ScrcpyOptions.VideoSource.CAMERA).cameraSize("1280x720").build()));
    }

    @Test
    void adbVersion() {
        assertEquals("37.0.1", MainController.adbVersion(
                "Android Debug Bridge version 1.0.41\r\nVersion 37.0.1-15733141\r\nInstalled as C:\\adb.exe"));
        assertEquals("ready", MainController.adbVersion(""));
    }
}
