package com.flynnxchh.scrcpygui.adb;

import java.util.Optional;

/** Device states reported by {@code adb devices -l}, with the text the UI shows for each (§9, §14). */
public enum DeviceState {
    DEVICE("Connected", null),
    UNAUTHORIZED("Unauthorized", "Unlock your phone and allow USB debugging."),
    OFFLINE("Offline", "Reconnect the USB cable or toggle USB debugging off and on."),
    NO_PERMISSIONS("No permissions", "Check USB permissions / driver on the PC and reconnect."),
    // recovery, bootloader, sideload, authorizing, connecting…: transient or not usable for mirroring.
    UNKNOWN("Unknown", "Wait a moment, or reconnect the device.");

    private final String label;
    private final String hint;

    DeviceState(String label, String hint) {
        this.label = label;
        this.hint = hint;
    }

    /** Maps the state word from {@code adb devices}; "no permissions" is two words, handled by the parser. */
    public static DeviceState parse(String word) {
        return switch (word) {
            case "device" -> DEVICE;
            case "unauthorized" -> UNAUTHORIZED;
            case "offline" -> OFFLINE;
            default -> UNKNOWN;
        };
    }

    public String label() {
        return label;
    }

    /** What the user should do; empty when the device is usable. */
    public Optional<String> hint() {
        return Optional.ofNullable(hint);
    }
}
