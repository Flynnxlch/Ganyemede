package com.flynnxchh.scrcpygui.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** CLAUDE.md §6/§15: custom CSS must use AtlantaFX looked-up colors, never hard-coded ones. */
class StylesCssTest {

    @Test
    void noHardCodedColors() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/com/flynnxchh/scrcpygui/styles.css"));

        assertFalse(Pattern.compile("#[0-9a-fA-F]{3,8}\\b").matcher(css).find(), "hex color in styles.css");
        assertFalse(css.contains("rgb("), "rgb() in styles.css");
    }
}
