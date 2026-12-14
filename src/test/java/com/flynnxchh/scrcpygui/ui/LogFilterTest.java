package com.flynnxchh.scrcpygui.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LogFilterTest {

    static final String OK = "10:15:02  [OK]    Device found: Galaxy A52 (R58N12ABCDE, USB) is Connected.";
    static final String ERROR = "10:15:09  [ERROR] Could not connect to 192.168.1.99:5555: [OK] in text";

    @Test
    void all_matchesEverything() {
        assertTrue(LogFilter.ALL.matches(OK));
        assertTrue(LogFilter.ALL.matches(ERROR));
    }

    @Test
    void level_checksTheTagPosition_notTheMessage() {
        LogFilter okOnly = new LogFilter("[OK]", "", "");
        assertTrue(okOnly.matches(OK));
        assertFalse(okOnly.matches(ERROR), "[OK] inside the message must not count");
        assertTrue(new LogFilter("[ERROR]", "", "").matches(ERROR));
    }

    @Test
    void text_isCaseInsensitive_andCombinesWithLevel() {
        assertTrue(new LogFilter("", "", "  galaxy ").matches(OK));
        assertFalse(new LogFilter("", "", "pixel").matches(OK));
        assertFalse(new LogFilter("[ERROR]", "", "galaxy").matches(OK));
    }

    @Test
    void serialFilter_keepsOnlyThatPhonesLines() {
        LogFilter f = new LogFilter("", "SERIAL_A", "");
        assertTrue(f.matches("10:00:00  [INFO]  [SERIAL_A] scrcpy started"));
        assertFalse(f.matches("10:00:00  [INFO]  [SERIAL_B] scrcpy started"));
    }
}
