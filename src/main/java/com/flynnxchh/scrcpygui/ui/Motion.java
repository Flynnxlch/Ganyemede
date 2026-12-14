package com.flynnxchh.scrcpygui.ui;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.util.Duration;

/** Animation lengths (DESIGN-GUI.md §3.6: all under 300 ms, none looping) and the reduced-motion switch. */
public final class Motion {

    static final Duration SEGMENT = Duration.millis(150);
    static final Duration BASE = Duration.millis(160);
    static final Duration STATUS = Duration.millis(260);

    private static final BooleanProperty REDUCED = new SimpleBooleanProperty();

    private Motion() {
    }

    /** On = every change is instant. FX thread. */
    public static void setReduced(boolean on) {
        REDUCED.set(on);
    }

    static boolean reduced() {
        return REDUCED.get();
    }

    static BooleanProperty reducedProperty() {
        return REDUCED;
    }
}
