package com.flynnxchh.scrcpygui.util;

/** Outcome of one finished (or killed) external process. {@code exitCode} is -1 if it never exited on its own. */
public record ProcessResult(int exitCode, String stdout, String stderr, boolean timedOut) {
}
