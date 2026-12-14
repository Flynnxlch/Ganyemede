package com.flynnxchh.scrcpygui.ui;

import java.util.Locale;

/**
 * Which log lines the log panel shows. Kept apart from {@link LogPanel} so it can be tested without JavaFX.
 *
 * @param tag    the level tag a line must have ({@code [WARN]} …), or empty for all levels
 * @param serial the device a line must mention, or empty for all; lines about a device contain its serial
 * @param query  text the line must contain, case-insensitive; blank matches everything
 */
record LogFilter(String tag, String serial, String query) {

    static final LogFilter ALL = new LogFilter("", "", "");
    /** Lines look like {@code HH:mm:ss  [TAG] message}, so the tag starts after the time and two spaces. */
    static final int TAG_START = "HH:mm:ss  ".length();

    boolean matches(String line) {
        return hasTag(line, tag) && line.contains(serial)
                && (query.isBlank() || line.toLowerCase(Locale.ROOT).contains(query.strip().toLowerCase(Locale.ROOT)));
    }

    static boolean hasTag(String line, String tag) {
        return line.startsWith(tag, TAG_START) || tag.isEmpty();
    }
}
