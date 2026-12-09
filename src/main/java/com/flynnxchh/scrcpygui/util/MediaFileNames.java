package com.flynnxchh.scrcpygui.util;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/** File names for recordings and screenshots: {@code <model>_<yyyyMMdd_HHmmss>.<ext>}. Pure. */
public final class MediaFileNames {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private MediaFileNames() {
    }

    /**
     * @param model  the device model; blank or empty falls back to {@code serial}
     * @param ext    without the dot, e.g. {@code mp4}
     */
    public static String name(Optional<String> model, String serial, LocalDateTime time, String ext) {
        String base = sanitize(model.filter(m -> !sanitize(m).isEmpty()).orElse(serial));
        return (base.isEmpty() ? "device" : base) + "_" + STAMP.format(time) + "." + ext;
    }

    /** Characters Windows forbids in names, control characters and whitespace runs become one {@code _}. */
    static String sanitize(String s) {
        return s.strip()
                .replaceAll("[<>:\"/\\\\|?*\\p{Cntrl}\\s]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^[_.]+|[_.]+$", ""); // Windows also drops trailing dots
    }
}
