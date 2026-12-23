package com.flynnxchh.scrcpygui.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpenCommandTest {

    @Test
    void linuxOpensTheAbsolutePathAsOneArgument() {
        Path dir = Path.of("my recordings");
        assertEquals(List.of("xdg-open", dir.toAbsolutePath().toString()), Dialogs.openCommand(dir));
    }

    @Test
    void previewWithoutFolder_onBothSystems() {
        assertEquals("scrcpy.exe --serial=A --record=D:\\v\\a.mkv", SettingsPanelController.withoutFolder(
                "\"C:\\project fork\\Drop\\scrcpy.exe\" --serial=A --record=D:\\v\\a.mkv"));
        assertEquals("scrcpy.exe --serial=A", SettingsPanelController.withoutFolder("C:\\Drop\\scrcpy.exe --serial=A"));
        assertEquals("scrcpy --serial=A --record=/home/me/a.mkv", SettingsPanelController.withoutFolder(
                "/opt/scrcpy-linux-x86_64-v5.0.1/scrcpy --serial=A --record=/home/me/a.mkv"));
        assertEquals("", SettingsPanelController.withoutFolder(""));
    }
}
