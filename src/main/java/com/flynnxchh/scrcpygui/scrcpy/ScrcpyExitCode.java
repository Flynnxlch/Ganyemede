package com.flynnxchh.scrcpygui.scrcpy;

/** scrcpy's exit status, as listed under "Exit status" in docs/scrcpy-help-v5.0.1.txt. */
public enum ScrcpyExitCode {
    NORMAL(0, "Mirror window closed."),
    START_FAILURE(1, "scrcpy failed to start. Check the log for the reason (unsupported option, encoder or codec, "
            + "or the phone refused the connection)."),
    DEVICE_DISCONNECTED(2, "The device disconnected while mirroring. Check the cable or Wi-Fi and start again."),
    UNKNOWN(-1, "scrcpy stopped unexpectedly. Check the log for details.");

    private final int code;
    private final String message;

    ScrcpyExitCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public static ScrcpyExitCode fromCode(int code) {
        for (ScrcpyExitCode c : values()) {
            if (c.code == code) {
                return c;
            }
        }
        return UNKNOWN;
    }

    public int code() {
        return code;
    }

    /** What happened, for the user. */
    public String message() {
        return message;
    }
}
