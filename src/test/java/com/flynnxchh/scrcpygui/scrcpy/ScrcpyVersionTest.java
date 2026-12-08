package com.flynnxchh.scrcpygui.scrcpy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class ScrcpyVersionTest {

    // Real output of Drop\scrcpy-win64-v5.0.1\scrcpy.exe --version (captured in Phase 0).
    private static final String REAL_OUTPUT = """
            scrcpy 5.0.1 <https://github.com/Genymobile/scrcpy>

            Dependencies (compiled / linked):
             - SDL: 3.4.18 / 3.4.18
             - libavcodec: 63.1.102 / 63.1.102
            """;

    @Test
    void parsesRealOutput() {
        assertEquals(Optional.of("5.0.1"), ScrcpyVersion.parse(REAL_OUTPUT));
        assertTrue(ScrcpyVersion.matchesPin(REAL_OUTPUT));
    }

    @Test
    void rejectsOtherVersions() {
        assertFalse(ScrcpyVersion.matchesPin("scrcpy 5.0 <https://github.com/Genymobile/scrcpy>"));
        assertFalse(ScrcpyVersion.matchesPin("scrcpy 5.0.10"));
    }

    @Test
    void handlesGarbageAndNull() {
        assertEquals(Optional.empty(), ScrcpyVersion.parse("The code execution cannot proceed because SDL3.dll was not found."));
        assertEquals(Optional.empty(), ScrcpyVersion.parse(""));
        assertEquals(Optional.empty(), ScrcpyVersion.parse(null));
        assertFalse(ScrcpyVersion.matchesPin(null));
    }
}
