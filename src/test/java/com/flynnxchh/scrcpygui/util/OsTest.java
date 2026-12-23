package com.flynnxchh.scrcpygui.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class OsTest {

    @Test
    void fromOsName() {
        assertEquals(Os.WINDOWS, Os.from("Windows 10"));
        assertEquals(Os.WINDOWS, Os.from("Windows 11"));
        assertEquals(Os.LINUX, Os.from("Linux"));
        assertEquals(Os.OTHER, Os.from("Mac OS X"));
        assertEquals(Os.OTHER, Os.from("Darwin")); // contains "win"
        assertEquals(Os.OTHER, Os.from(""));
    }

    @Test
    void executableNames() {
        assertEquals("adb.exe", Os.WINDOWS.exe("adb"));
        assertEquals("adb", Os.LINUX.exe("adb"));
    }
}
