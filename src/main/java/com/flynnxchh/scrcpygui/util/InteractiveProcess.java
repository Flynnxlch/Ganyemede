package com.flynnxchh.scrcpygui.util;

import java.io.OutputStream;

/** A {@link RunningProcess} whose stdin stays open, e.g. one {@code adb shell} that answers many commands. */
public interface InteractiveProcess extends RunningProcess {

    /** The process's stdin. Closing it asks a shell to exit. */
    OutputStream input();
}
