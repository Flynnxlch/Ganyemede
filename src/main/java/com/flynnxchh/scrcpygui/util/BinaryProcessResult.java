package com.flynnxchh.scrcpygui.util;

/** Like {@link ProcessResult}, but stdout is kept as raw bytes (e.g. a PNG from {@code screencap}). */
public record BinaryProcessResult(int exitCode, byte[] stdout, String stderr, boolean timedOut) {
}
