package com.flynnxchh.scrcpygui.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class DialogsTest {

    @Test
    void aboutVersion_matchesThePom() throws IOException {
        String pom = Files.readString(Path.of("pom.xml"));
        assertTrue(pom.contains("<version>" + Dialogs.APP_VERSION + "-SNAPSHOT</version>")
                || pom.contains("<version>" + Dialogs.APP_VERSION + "</version>"));
    }

    @Test
    void sessionFlags_leaveOutThePathToScrcpy() {
        assertEquals("--serial=A --no-audio", SessionsController.flags("\"C:\\my tools\\scrcpy.exe\" --serial=A --no-audio"));
        assertEquals("--serial=A", SessionsController.flags("C:\\tools\\scrcpy.exe --serial=A"));
    }
}
