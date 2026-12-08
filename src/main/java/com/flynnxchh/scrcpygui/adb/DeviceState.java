package com.flynnxchh.scrcpygui.adb;

import java.util.Optional;

/** Device states reported by {@code adb devices -l}, with the text and badge style the UI shows for each (§9, §14). */
public enum DeviceState {
    DEVICE("Connected", "badge-success", null),
    UNAUTHORIZED("Unauthorized", "badge-warning", "Unlock your phone and allow USB debugging."),
    OFFLINE("Offline", "badge-danger", "Reconnect the USB cable or toggle USB debugging off and on."),
    NO_PERMISSIONS("No permissions", "badge-danger", "Check USB permissions / driver on the PC and reconnect."),
    // recovery, bootloader, sideload, authorizing, connecting…: transient or not usable for mirroring.
    UNKNOWN("Unknown", "badge-neutral", "Wait a moment, or reconnect the device.");

    private final String label;
    private final String badgeClass;
    private final String hint;

    DeviceState(String label, String badgeClass, String hint) {
        this.label = label;
        this.badgeClass = badgeClass;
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

    /** Extra CSS class for the {@code status-badge} label. */
    public String badgeClass() {
        return badgeClass;
    }

    /** What the user should do; empty when the device is usable. */
    public Optional<String> hint() {
        return Optional.ofNullable(hint);
    }
}
