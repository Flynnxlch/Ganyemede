package com.flynnxchh.scrcpygui.util;

import java.io.InputStream;
import java.util.concurrent.CompletableFuture;

/** A long-running child process (scrcpy). An interface so sessions can be tested with a fake (CLAUDE.md §8). */
public interface RunningProcess {

    /** stdout and stderr merged; the caller must read it to the end or the process may block. */
    InputStream output();

    /** Completes with the exit code when the process ends, for any reason. */
    CompletableFuture<Integer> onExit();

    boolean isAlive();

    /** Polite termination request (closes the window on Windows, so scrcpy can finish its recording). */
    void destroy();

    void destroyForcibly();
}
