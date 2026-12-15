package com.flynnxchh.scrcpygui.ui;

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

}
