package com.flynnxchh.scrcpygui.adb;

/** An adb call failed; the message is written for the user and can go straight to the log or a dialog. */
public class AdbException extends RuntimeException {
    public AdbException(String message) {
        super(message);
    }
}
