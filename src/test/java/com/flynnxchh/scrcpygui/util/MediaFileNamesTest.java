package com.flynnxchh.scrcpygui.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MediaFileNamesTest {

    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 9, 7, 5, 3);

    @Test
    void modelAndTimestamp_forEachExtension() {
        assertEquals("Pixel_7_20261209_070503.mp4", MediaFileNames.name(Optional.of("Pixel_7"), "X", T, "mp4"));
        assertEquals("Pixel_7_20261209_070503.mkv", MediaFileNames.name(Optional.of("Pixel_7"), "X", T, "mkv"));
        assertEquals("Pixel_7_20261209_070503.png", MediaFileNames.name(Optional.of("Pixel_7"), "X", T, "png"));
    }

    @Test
    void illegalCharactersAndSpaces_becomeOneUnderscore() {
        assertEquals("Galaxy_A52_5G_x_20261209_070503.png",
                MediaFileNames.name(Optional.of("  Galaxy  A52 <5G>/\\x?* "), "X", T, "png"));
        assertEquals("a_b_20261209_070503.png", MediaFileNames.name(Optional.of("a:\"|b."), "X", T, "png"));
    }

    @Test
    void noOrBlankModel_fallsBackToSerial() {
        assertEquals("192.168.1.5_5555_20261209_070503.mp4",
                MediaFileNames.name(Optional.empty(), "192.168.1.5:5555", T, "mp4"));
        assertEquals("R58N12ABCDE_20261209_070503.mp4",
                MediaFileNames.name(Optional.of(" ?* "), "R58N12ABCDE", T, "mp4"));
        assertEquals("adb-XYZ-abc._adb-tls-connect._tcp_20261209_070503.mp4",
                MediaFileNames.name(Optional.empty(), "adb-XYZ-abc._adb-tls-connect._tcp", T, "mp4"));
    }

    @Test
    void unique_addsNumberWhenTaken(@TempDir Path dir) throws IOException {
        assertEquals(dir.resolve("a_1.png"), MediaFileNames.unique(dir, "a_1.png"));
        Files.createFile(dir.resolve("a_1.png"));
        assertEquals(dir.resolve("a_1_2.png"), MediaFileNames.unique(dir, "a_1.png"));
        Files.createFile(dir.resolve("a_1_2.png"));
        assertEquals(dir.resolve("a_1_3.png"), MediaFileNames.unique(dir, "a_1.png"));
        assertEquals(dir.resolve("missing").resolve("x"), MediaFileNames.unique(dir.resolve("missing"), "x"),
                "a folder that doesn't exist yet, and a name without extension");
    }
}
