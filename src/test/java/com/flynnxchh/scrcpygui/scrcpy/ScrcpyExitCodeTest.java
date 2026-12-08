package com.flynnxchh.scrcpygui.scrcpy;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ScrcpyExitCodeTest {

    @Test
    void mapsDocumentedCodes() {
        assertEquals(ScrcpyExitCode.NORMAL, ScrcpyExitCode.fromCode(0));
        assertEquals(ScrcpyExitCode.START_FAILURE, ScrcpyExitCode.fromCode(1));
        assertEquals(ScrcpyExitCode.DEVICE_DISCONNECTED, ScrcpyExitCode.fromCode(2));
    }

    @Test
    void anythingElseIsUnknown() {
        assertEquals(ScrcpyExitCode.UNKNOWN, ScrcpyExitCode.fromCode(3));
        assertEquals(ScrcpyExitCode.UNKNOWN, ScrcpyExitCode.fromCode(-1));
        assertEquals(ScrcpyExitCode.UNKNOWN, ScrcpyExitCode.fromCode(-1073741515)); // Windows: missing DLL
    }
}
