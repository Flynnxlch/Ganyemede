package com.flynnxchh.scrcpygui.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MediaLibraryTest {

    @TempDir Path dir;

    private void file(String name, long time) throws IOException {
        Files.setLastModifiedTime(Files.write(dir.resolve(name), new byte[3]), FileTime.fromMillis(time));
    }

    @Test
    void scan_newestFirst_onlyTheWantedTypes() throws IOException {
        file("old.mkv", 1_000_000);
        file("new.MP4", 3_000_000);
        file("shot.png", 2_000_000);
        file("notes.txt", 4_000_000);
        Files.createDirectory(dir.resolve("folder.mp4"));
        List<MediaLibrary.MediaFile> found = MediaLibrary.scan(dir, MediaLibrary.RECORDINGS);
        assertEquals(List.of("new.MP4", "old.mkv"), found.stream().map(f -> f.path().getFileName().toString()).toList());
        assertEquals(3, found.get(0).size());
        assertEquals(1, MediaLibrary.scan(dir, MediaLibrary.SCREENSHOTS).size());
    }

    @Test
    void scan_folderNotCreatedYet_isEmpty() throws IOException {
        assertEquals(List.of(), MediaLibrary.scan(dir.resolve("none"), MediaLibrary.RECORDINGS));
    }
}
