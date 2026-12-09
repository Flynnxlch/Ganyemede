package com.flynnxchh.scrcpygui.adb;

/** Quick-action keys sent with {@code adb shell input keyevent} (CLAUDE.md §9). */
public enum AdbKeyEvent {
    BACK("KEYCODE_BACK", "Back"),
    HOME("KEYCODE_HOME", "Home"),
    RECENTS("KEYCODE_APP_SWITCH", "Recent apps"),
    VOLUME_DOWN("KEYCODE_VOLUME_DOWN", "Volume down"),
    VOLUME_UP("KEYCODE_VOLUME_UP", "Volume up"),
    // Wake only turns the screen on (Power toggles it), so it's safe to press when unsure whether it sleeps.
    WAKE("KEYCODE_WAKEUP", "Wake screen"),
    POWER("KEYCODE_POWER", "Power");

    private final String keycode;
    private final String label;

    AdbKeyEvent(String keycode, String label) {
        this.keycode = keycode;
        this.label = label;
    }

    public String keycode() {
        return keycode;
    }

    public String label() {
        return label;
    }
}
