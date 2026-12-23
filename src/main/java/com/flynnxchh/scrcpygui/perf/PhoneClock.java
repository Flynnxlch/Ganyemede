package com.flynnxchh.scrcpygui.perf;

/**
 * "Now" on the clock of the frame times. {@code /proc/uptime} also counts sleep and the frame clock doesn't, so the
 * two differ by a constant that is learned from the freshest frame seen.
 */
final class PhoneClock {

    /** Reads are at most ~2.5 s apart (a timeout), so a new frame that looks older means the phone slept. */
    private static final long MAX_FRAME_AGE = 3_000_000_000L;

    private long offset;
    private long lastFrame; // 0 = nothing learned yet

    /** @param newestFrame the newest frame of a read that ended at {@code uptime} (ns); 0 if it had none */
    long now(long uptime, long newestFrame) {
        if (newestFrame > lastFrame) {
            long measured = uptime - newestFrame;
            if (lastFrame == 0 || measured < offset || measured - offset > MAX_FRAME_AGE) {
                offset = measured;
            }
            lastFrame = newestFrame;
        }
        return uptime - offset;
    }
}
