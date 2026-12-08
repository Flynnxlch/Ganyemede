package com.flynnxchh.scrcpygui.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.flynnxchh.scrcpygui.util.ToolPaths;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AppConfigTest {

    @TempDir
    Path tmp;

    @Test
    void defaultsWhenNoFile() {
        AppConfig c = new AppConfig(tmp.resolve("ScrcpyGUI")).load();

        assertEquals(Optional.empty(), c.scrcpyDir());
        assertEquals(Optional.empty(), c.adbOverride());
        assertEquals(Theme.LIGHT, c.theme());
    }

    @Test
    void roundTrip_withSpacesInPaths_createsFolder() {
        Path base = tmp.resolve("App Data/ScrcpyGUI");
        AppConfig c = new AppConfig(base);
        c.scrcpyDir(Path.of("C:/Users/x/project fork/Drop/scrcpy-win64-v5.0.1"));
        c.adbOverride(Path.of("C:/My Tools/adb.exe"));
        c.recordDir(Path.of("D:/Videos/scrcpy recordings"));
        c.screenshotDir(Path.of("D:/Pictures/scrcpy shots"));
        c.theme(Theme.DARK);
        c.save();

        AppConfig loaded = new AppConfig(base).load();

        assertEquals(c.scrcpyDir(), loaded.scrcpyDir());
        assertEquals(c.adbOverride(), loaded.adbOverride());
        assertEquals(c.recordDir(), loaded.recordDir());
        assertEquals(c.screenshotDir(), loaded.screenshotDir());
        assertEquals(Theme.DARK, loaded.theme());
    }

    @Test
    void corruptFile_givesDefaults() throws IOException {
        for (String corrupt : List.of("scrcpyDir=C:/x\ntheme=PURPLE\n", "scrcpyDir=\\uZZZZ\n", "scrcpyDir=C:/a\u0000b\n")) {
            Files.writeString(tmp.resolve("config.properties"), corrupt);

            AppConfig c = new AppConfig(tmp).load();

            assertEquals(Optional.empty(), c.scrcpyDir(), corrupt);
            assertEquals(Theme.LIGHT, c.theme(), corrupt);
        }
    }

    @Test
    void adbOverrideWinsOverBundled() {
        Path dir = Path.of("C:/project fork/Drop/scrcpy-win64-v5.0.1");
        ToolPaths.Resolved resolved = new ToolPaths.Resolved(dir, List.of());
        AppConfig c = new AppConfig(tmp);

        assertEquals(dir.resolve("adb.exe"), c.effectiveAdb(resolved));
        c.adbOverride(Path.of("C:/Other/adb.exe"));
        assertEquals(Path.of("C:/Other/adb.exe"), c.effectiveAdb(resolved));
    }
}
