package com.flynnxchh.scrcpygui.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class ElapsedTest {

    @Test
    void minutesSeconds_thenHours() {
        assertEquals("00:00", SessionPanelController.elapsed(Duration.ZERO));
        assertEquals("00:00", SessionPanelController.elapsed(Duration.ofMillis(-500)), "clock skew never shows -");
        assertEquals("01:05", SessionPanelController.elapsed(Duration.ofSeconds(65)));
        assertEquals("59:59", SessionPanelController.elapsed(Duration.ofSeconds(3599)));
        assertEquals("01:05:12", SessionPanelController.elapsed(Duration.ofSeconds(3912)));
    }
}
