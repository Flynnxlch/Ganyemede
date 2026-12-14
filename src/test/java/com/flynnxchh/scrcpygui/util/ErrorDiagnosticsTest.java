package com.flynnxchh.scrcpygui.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyExitCode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession.State;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession.Status;
import com.flynnxchh.scrcpygui.util.ErrorDiagnostics.Diagnosis;
import com.flynnxchh.scrcpygui.util.ErrorDiagnostics.Kind;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ErrorDiagnosticsTest {

    private static final String CONFLICT = "adb server version (41) doesn't match this client (40); killing...";

    private final ErrorDiagnostics diagnostics = new ErrorDiagnostics();

    private static Status failed(int code, String... tail) {
        return new Status(State.ERROR, Optional.of(ScrcpyExitCode.fromCode(code)), OptionalInt.of(code), List.of(tail));
    }

    @Test
    void adbConflict_reportedOncePerIncident_fromAdbOrScrcpy() {
        assertEquals(Kind.ADB_CONFLICT, diagnostics.adb(CONFLICT).orElseThrow().kind());
        assertTrue(diagnostics.adb(CONFLICT).isEmpty());
        assertTrue(diagnostics.session(failed(1, CONFLICT)).isEmpty());

        diagnostics.adbRecovered();
        assertEquals(Kind.ADB_CONFLICT, diagnostics.session(failed(1, CONFLICT)).orElseThrow().kind());
    }

    @Test
    void otherAdbErrors_areNotConflicts() {
        assertTrue(diagnostics.adb("Listing devices timed out after 6 s.").isEmpty());
    }

    @Test
    void missingDll_andMissingExe() {
        assertEquals(Kind.MISSING_FILES, diagnostics.session(failed(-1073741515)).orElseThrow().kind());
        Status noExe = new Status(State.ERROR, Optional.of(ScrcpyExitCode.START_FAILURE), OptionalInt.empty(),
                List.of("Cannot run program \"scrcpy.exe\": CreateProcess error=2, The system cannot find the file"));
        Diagnosis d = diagnostics.session(noExe).orElseThrow();
        assertEquals(Kind.MISSING_FILES, d.kind());
        assertTrue(d.fix().contains("Drop/README.md"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ERROR: Video encoder 'x' for h265 not found | Encoder to Automatic",
            "[server] ERROR: Could not open camera 5     | Camera size",
            "[server] ERROR: UHID: open failed (EACCES)  | Keyboard, Mouse and Gamepad to Automatic in",
            "ERROR: Could not register AOA HID           | USB cable",
            "ERROR: Device is unauthorized               | Allow USB debugging",
            "ERROR: Server connection failed             | last lines"})
    void startFailure_namesTheCause_andKeepsTheTail(String line, String fix) {
        // The INFO line names the camera and encoder in use and must not decide the cause.
        String info = "INFO: Using camera '0', encoder 'c2.android.avc.encoder'";
        Diagnosis d = diagnostics.session(failed(1, info, line)).orElseThrow();

        assertEquals(Kind.START_FAILURE, d.kind());
        assertTrue(d.fix().contains(fix), d.fix());
        assertEquals(List.of(info, line), d.tail());
    }

    @Test
    void normalEnds_neverOpenADialog() {
        assertTrue(diagnostics.session(Status.IDLE).isEmpty());
        assertTrue(diagnostics.session(new Status(State.STOPPED, Optional.empty(), OptionalInt.empty(),
                List.of("ERROR: whatever scrcpy prints when closed"))).isEmpty(), "exit 0 or Stop");
        assertTrue(diagnostics.session(failed(2, "WARN: Device disconnected")).isEmpty(), "cable unplugged");
    }
}
