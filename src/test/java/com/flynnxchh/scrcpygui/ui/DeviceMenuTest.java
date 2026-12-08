package com.flynnxchh.scrcpygui.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession.State;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DeviceMenuTest {

    private static Device dev(String serial, DeviceState state) {
        return Device.listed(serial, state, Optional.empty(), Optional.empty(), Optional.empty());
    }

    private static final Device A = dev("A", DeviceState.UNAUTHORIZED);
    private static final Device B = dev("B", DeviceState.DEVICE);
    private static final Device C = dev("C", DeviceState.DEVICE);
    private static final Device D = dev("D", DeviceState.DEVICE);

    @Test
    void runningFirst_thenSelected_thenUsable_maxTwo() {
        Map<String, State> st = Map.of("D", State.RUNNING);
        assertEquals(List.of(D, C), DeviceMenu.compact(List.of(A, B, C, D), C, s -> st.getOrDefault(s, State.IDLE)));
    }

    @Test
    void noSelection_usableBeforeUnauthorized_keepsListOrder() {
        assertEquals(List.of(B, C), DeviceMenu.compact(List.of(A, B, C), null, s -> State.IDLE));
    }

    @Test
    void fewerThanTwo() {
        assertEquals(List.of(A), DeviceMenu.compact(List.of(A), null, s -> State.IDLE));
        assertEquals(List.of(), DeviceMenu.compact(List.of(), null, s -> State.IDLE));
    }
}
