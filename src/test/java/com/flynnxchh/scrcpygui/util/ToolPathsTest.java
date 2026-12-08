package com.flynnxchh.scrcpygui.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ToolPathsTest {

    private static final List<String> FULL_RELEASE = List.of(
            "scrcpy.exe", "scrcpy-server", "adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll", "SDL3.dll",
            "avcodec-63.dll", "avformat-63.dll", "avutil-61.dll", "swresample-7.dll", "libusb-1.0.dll",
            "LICENSE.txt");

    @TempDir
    Path tmp;

    private Path release(Path dir, List<String> files) throws IOException {
        Files.createDirectories(dir);
        for (String f : files) {
            Files.createFile(dir.resolve(f));
        }
        return dir;
    }

    @Test
    void layoutA_filesDirectlyInDrop() throws IOException {
        Path drop = release(tmp.resolve("work/Drop"), FULL_RELEASE);

        var r = ToolPaths.resolve(Optional.empty(), tmp.resolve("app"), tmp.resolve("work")).orElseThrow();

        assertEquals(drop, r.scrcpyDir());
        assertTrue(r.isComplete(), () -> "missing: " + r.missingFiles());
        assertEquals(drop.resolve("adb.exe"), r.adb());
    }

    @Test
    void layoutB_releaseFolderInsideDrop() throws IOException {
        Path dir = release(tmp.resolve("work/Drop/scrcpy-win64-v5.0.1"), FULL_RELEASE);
        Files.createFile(tmp.resolve("work/Drop/README.md"));

        var r = ToolPaths.resolve(Optional.empty(), tmp.resolve("app"), tmp.resolve("work")).orElseThrow();

        assertEquals(dir, r.scrcpyDir());
        assertTrue(r.isComplete());
    }

    @Test
    void searchOrder_configuredThenAppDirThenWorkingDir() throws IOException {
        Path configured = release(tmp.resolve("custom"), FULL_RELEASE);
        Path appDrop = release(tmp.resolve("app/Drop"), FULL_RELEASE);
        release(tmp.resolve("work/Drop"), FULL_RELEASE);

        assertEquals(configured, ToolPaths.resolve(Optional.of(configured), tmp.resolve("app"), tmp.resolve("work"))
                .orElseThrow().scrcpyDir());
        assertEquals(appDrop, ToolPaths.resolve(Optional.of(tmp.resolve("gone")), tmp.resolve("app"), tmp.resolve("work"))
                .orElseThrow().scrcpyDir());
    }

    @Test
    void onlyOneLevelDeep() throws IOException {
        release(tmp.resolve("work/Drop/a/b"), FULL_RELEASE);

        assertTrue(ToolPaths.resolve(Optional.empty(), tmp.resolve("app"), tmp.resolve("work")).isEmpty());
    }

    @Test
    void nothingFound() {
        assertTrue(ToolPaths.resolve(Optional.empty(), tmp.resolve("app"), tmp.resolve("work")).isEmpty());
    }

    @Test
    void exeOnly_reportsEveryMissingCompanion() throws IOException {
        release(tmp.resolve("work/Drop"), List.of("scrcpy.exe"));

        var r = ToolPaths.resolve(Optional.empty(), tmp.resolve("app"), tmp.resolve("work")).orElseThrow();

        assertEquals(List.of("scrcpy-server", "adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll", "SDL3.dll",
                "libusb-1.0.dll", "avcodec-*.dll", "avformat-*.dll", "avutil-*.dll", "swresample-*.dll"),
                r.missingFiles());
    }

    @Test
    void ffmpegDllsMatchAnyVersionSuffix() throws IOException {
        List<String> otherVersions = FULL_RELEASE.stream()
                .map(f -> f.replace("avcodec-63", "avcodec-64").replace("avutil-61", "avutil-62"))
                .toList();
        Path dir = release(tmp.resolve("work/Drop"), otherVersions);

        assertTrue(ToolPaths.missingFiles(dir).isEmpty());
    }
}
