package com.flynnxchh.scrcpygui.util;

import com.flynnxchh.scrcpygui.adb.AdbService;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyExitCode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Decides which failures deserve an error dialog, and what to tell the user (CLAUDE.md §14). No I/O and no JavaFX.
 * Its only state is whether the current adb conflict was already reported; use it from one thread.
 */
public final class ErrorDiagnostics {

    public enum Kind { ADB_CONFLICT, MISSING_FILES, START_FAILURE }

    /** @param tail the last scrcpy or adb output lines, for the copyable details */
    public record Diagnosis(Kind kind, String title, String cause, String fix, List<String> tail) {
    }

    /** Windows STATUS_DLL_NOT_FOUND (0xC0000135), as the signed exit code Java reports. */
    static final int DLL_NOT_FOUND = 0xC0000135;
    /** Starting a process failed: file, path or working folder not found. Newer JDKs on Linux write "error: 2". */
    private static final Pattern NOT_FOUND = Pattern.compile("error(?:=|: )(2|3|267)\\b");

    private boolean conflictReported;

    /** An adb error message or output. Empty unless it's a version conflict that wasn't reported yet. */
    public Optional<Diagnosis> adb(String output) {
        if (!AdbService.isVersionConflict(output)) {
            return Optional.empty();
        }
        return conflict(output.lines().toList());
    }

    /**
     * The user acted on it (pressed Refresh), so a later conflict is a new incident. Not called when a poll happens to
     * work: two adb versions take turns, which would bring the dialog back every few seconds.
     */
    public void adbRecovered() {
        conflictReported = false;
    }

    /** A session's status. Empty when nothing is wrong, the user stopped it, or the device just disconnected. */
    public Optional<Diagnosis> session(ScrcpySession.Status st) {
        if (st.state() != ScrcpySession.State.ERROR) {
            return Optional.empty();
        }
        List<String> tail = st.tail();
        if (st.code().orElse(0) == DLL_NOT_FOUND
                || st.code().isEmpty() && tail.stream().anyMatch(l -> NOT_FOUND.matcher(l).find())) {
            return Optional.of(new Diagnosis(Kind.MISSING_FILES, "scrcpy files are missing",
                    "scrcpy can't run because a file it needs isn't in its folder.", ToolValidator.FIX, tail));
        }
        if (st.exit().filter(ScrcpyExitCode.START_FAILURE::equals).isEmpty()) {
            return Optional.empty();
        }
        if (tail.stream().anyMatch(AdbService::isVersionConflict)) {
            return conflict(tail);
        }
        return Optional.of(startFailure(tail));
    }

    private Optional<Diagnosis> conflict(List<String> tail) {
        if (conflictReported) {
            return Optional.empty();
        }
        conflictReported = true;
        return Optional.of(new Diagnosis(Kind.ADB_CONFLICT, "Another adb is running",
                "A different adb version (for example Android Studio's) keeps replacing the one this app uses.",
                "Close Android Studio and other adb tools, then refresh the devices.", tail));
    }

    private static Diagnosis startFailure(List<String> tail) {
        // Only error lines: normal output also names the camera, encoder or keyboard in use.
        String errors = String.join("\n", tail.stream().map(l -> l.toLowerCase(Locale.ROOT))
                .filter(l -> l.contains("error") || l.contains("exception")).toList());
        String cause;
        String fix;
        if (errors.contains("unauthorized")) {
            cause = "The phone hasn't allowed this PC to debug it.";
            fix = "Unlock the phone, accept \"Allow USB debugging\", then start again.";
        } else if (errors.contains("camera")) {
            cause = "The phone's camera couldn't be opened with these settings.";
            fix = "Close other camera apps, or set Camera size and Camera frame rate back to their defaults.";
        } else if (errors.contains("uhid")) {
            cause = "The phone doesn't accept simulated physical (UHID) input devices.";
            fix = "Set Keyboard, Mouse and Gamepad to Automatic in the Input settings.";
        } else if (errors.contains("aoa")) {
            cause = "USB (AOA) input couldn't be started.";
            fix = "Connect the phone by USB cable, or set Keyboard, Mouse and Gamepad to Automatic.";
        } else if (errors.contains("encoder") || errors.contains("codec")) {
            cause = "The phone can't encode with the chosen codec or encoder.";
            fix = "Set Codec to H.264 and Encoder to Automatic, or choose a lower resolution.";
        } else {
            cause = "scrcpy stopped before mirroring started.";
            fix = "Check the last lines below, or reset the settings and start again.";
        }
        return new Diagnosis(Kind.START_FAILURE, "Mirroring couldn't start", cause, fix, tail);
    }
}
