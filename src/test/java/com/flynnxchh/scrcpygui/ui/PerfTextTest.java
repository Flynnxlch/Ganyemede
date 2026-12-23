package com.flynnxchh.scrcpygui.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PerfTextTest {

    @Test
    void rate_neverRoundsTrafficDownToZero() {
        assertEquals("0 KB/s", PerfText.rate(0));
        assertEquals("300 B/s", PerfText.rate(300));
        assertEquals("1 KB/s", PerfText.rate(1024));
        assertEquals("2.0 MB/s", PerfText.rate(2 * 1024 * 1024));
    }
}
