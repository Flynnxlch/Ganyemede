package com.flynnxchh.scrcpygui.scrcpy;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The scrcpy release this app is built and tested against (CLAUDE.md §4). */
public final class ScrcpyVersion {

    public static final String PINNED = "5.0.1";

    // First line of `scrcpy --version`, e.g. "scrcpy 5.0.1 <https://github.com/Genymobile/scrcpy>".
    private static final Pattern VERSION_LINE = Pattern.compile("^scrcpy (\\S+)", Pattern.MULTILINE);

    private ScrcpyVersion() {
    }

    /** Extracts the version from {@code scrcpy --version} output, or empty if it isn't recognised. */
    public static Optional<String> parse(String versionOutput) {
        if (versionOutput == null) {
            return Optional.empty();
        }
        Matcher m = VERSION_LINE.matcher(versionOutput);
        return m.find() ? Optional.of(m.group(1)) : Optional.empty();
    }

    /** True only if the output reports exactly {@link #PINNED}. */
    public static boolean matchesPin(String versionOutput) {
        return parse(versionOutput).filter(PINNED::equals).isPresent();
    }
}
