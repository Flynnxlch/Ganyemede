package com.flynnxchh.scrcpygui.util;

/** Where services report user-visible events. {@code ui.LogPanel} implements it; tests use a recording fake. */
public interface LogSink {
    void info(String line);

    void ok(String line);

    void warn(String line);

    void error(String line);
}
