package com.flynnxchh.scrcpygui.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.util.Os;
import com.flynnxchh.scrcpygui.util.ToolPaths;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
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
        assertEquals(Theme.DARK, c.theme());
        assertFalse(c.reducedMotion());
        assertTrue(c.perfMonitorEnabled());
    }

    @Test
    void roundTrip_withSpacesInPaths_createsFolder() {
        Path base = tmp.resolve("App Data/ScrcpyGUI");
        AppConfig c = new AppConfig(base);
        c.scrcpyDir(Path.of("C:/Users/x/project fork/Drop/scrcpy-win64-v5.0.1"));
        c.adbOverride(Path.of("C:/My Tools/adb.exe"));
        c.recordDir(Path.of("D:/Videos/scrcpy recordings"));
        c.screenshotDir(Path.of("D:/Pictures/scrcpy shots"));
        c.theme(Theme.LIGHT); // a saved choice wins over the dark default
        c.reducedMotion(true);
        c.perfMonitorEnabled(false);
        c.save();

        AppConfig loaded = new AppConfig(base).load();

        assertEquals(c.scrcpyDir(), loaded.scrcpyDir());
        assertEquals(c.adbOverride(), loaded.adbOverride());
        assertEquals(c.recordDir(), loaded.recordDir());
        assertEquals(c.screenshotDir(), loaded.screenshotDir());
        assertEquals(Theme.LIGHT, loaded.theme());
        assertTrue(loaded.reducedMotion());
        assertFalse(loaded.perfMonitorEnabled());
    }

    @Test
    void wifiOptions_offByDefault_andRoundTrip() {
        AppConfig c = new AppConfig(tmp).load();
        assertFalse(c.wifiAutoReconnect());
        assertEquals(List.of(), c.wifiAddresses());

        c.wifiAutoReconnect(true);
        c.rememberWifiAddress("192.168.1.25:5555", "R58N12ABCDE");
        c.rememberWifiAddress("192.168.1.30:5555", "");
        c.rememberWifiAddress("192.168.1.25:5555", ""); // no duplicate, keeps the known serial
        c.forgetWifiAddress("192.168.1.30:5555");
        c.rememberWifiAddress("[fe80::1]:5555", "");
        c.save();

        AppConfig loaded = new AppConfig(tmp).load();
        assertTrue(loaded.wifiAutoReconnect());
        assertEquals(List.of("192.168.1.25:5555", "[fe80::1]:5555"), loaded.wifiAddresses());
        assertEquals("R58N12ABCDE", loaded.wifiSerial("192.168.1.25:5555"));
        assertEquals("", loaded.wifiSerial("[fe80::1]:5555"));
    }

    @Test
    void wifiAddresses_oldFormatWithoutSerialsStillLoads() throws IOException {
        Files.writeString(tmp.resolve("config.properties"), "wifi.addresses=192.168.1.25:5555,[fe80::1]:5555\n");

        AppConfig c = new AppConfig(tmp).load();

        assertEquals(List.of("192.168.1.25:5555", "[fe80::1]:5555"), c.wifiAddresses());
        assertEquals("", c.wifiSerial("192.168.1.25:5555"));
    }

    @Test
    void corruptFile_givesDefaults() throws IOException {
        for (String corrupt : List.of("scrcpyDir=C:/x\ntheme=PURPLE\n", "scrcpyDir=\\uZZZZ\n", "scrcpyDir=C:/a\u0000b\n")) {
            Files.writeString(tmp.resolve("config.properties"), corrupt);

            AppConfig c = new AppConfig(tmp).load();

            assertEquals(Optional.empty(), c.scrcpyDir(), corrupt);
            assertEquals(Theme.DARK, c.theme(), corrupt);
        }
    }

    @Test
    void adbOverrideWinsOverBundled() {
        Path dir = Path.of("C:/project fork/Drop/scrcpy-win64-v5.0.1");
        ToolPaths.Resolved resolved = new ToolPaths.Resolved(dir.resolve("scrcpy.exe"), dir.resolve("adb.exe"), List.of());
        AppConfig c = new AppConfig(tmp);

        assertEquals(dir.resolve("adb.exe"), c.effectiveAdb(resolved));
        c.adbOverride(Path.of("C:/Other/adb.exe"));
        assertEquals(Path.of("C:/Other/adb.exe"), c.effectiveAdb(resolved));
    }

    @Test
    void settingsFolder_perOs() {
        Path home = tmp.resolve("home");
        Path set = tmp.resolve("set");
        assertEquals(set.resolve("ScrcpyGUI"),
                AppConfig.dirFor(Os.WINDOWS, Map.of("APPDATA", set.toString(), "XDG_CONFIG_HOME", "x"), home));
        assertEquals(home.resolve("ScrcpyGUI"), AppConfig.dirFor(Os.WINDOWS, Map.of(), home));

        Path fallback = home.resolve(".config").resolve("ScrcpyGUI");
        assertEquals(set.resolve("ScrcpyGUI"),
                AppConfig.dirFor(Os.LINUX, Map.of("XDG_CONFIG_HOME", set.toString()), home));
        for (Map<String, String> env : List.of(Map.<String, String>of(), Map.of("XDG_CONFIG_HOME", ""),
                Map.of("XDG_CONFIG_HOME", "relative/dir"))) {
            assertEquals(fallback, AppConfig.dirFor(Os.LINUX, env, home), env::toString);
        }
    }

    @Test
    void mediaFolders_defaultUnderUserHome_untilChosen() {
        AppConfig c = new AppConfig(tmp);
        Path home = Path.of(System.getProperty("user.home"));
        assertEquals(home.resolve("Videos").resolve("ScrcpyGUI"), c.effectiveRecordDir());
        assertEquals(home.resolve("Pictures").resolve("ScrcpyGUI"), c.effectiveScreenshotDir());

        c.recordDir(tmp.resolve("my videos"));
        c.screenshotDir(tmp.resolve("my shots"));
        c.save();
        AppConfig back = new AppConfig(tmp).load();
        assertEquals(tmp.resolve("my videos"), back.effectiveRecordDir());
        assertEquals(tmp.resolve("my shots"), back.effectiveScreenshotDir());
    }
}
