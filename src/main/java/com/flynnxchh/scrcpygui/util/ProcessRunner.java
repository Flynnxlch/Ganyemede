package com.flynnxchh.scrcpygui.util;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Runs external tools. An interface so services can be tested with a fake (CLAUDE.md §8). */
public interface ProcessRunner {

    /**
     * Runs {@code command} to completion and captures its output. Blocking: never call on the FX thread.
     * Never throws for process failures; a process that can't start gives exit code -1 and the reason in stderr.
     *
     * @param env extra environment variables added to the inherited ones
     */
    ProcessResult run(List<String> command, Path workingDir, Map<String, String> env, Duration timeout);

    /**
     * Like {@link #run}, but stdout is returned as raw bytes, never decoded as text, so binary output survives.
     * stderr is still text (UTF-8).
     */
    BinaryProcessResult runBinary(List<String> command, Path workingDir, Map<String, String> env, Duration timeout);

    /**
     * Starts a long-running {@code command} (scrcpy) and returns at once. stdin is closed and stderr is merged
     * into {@link RunningProcess#output()}.
     *
     * @param env extra environment variables added to the inherited ones
     * @throws IOException if the process can't be started (missing exe, missing DLL…)
     */
    RunningProcess start(List<String> command, Path workingDir, Map<String, String> env) throws IOException;

    /** Like {@link #start}, but stdin stays open for the caller to write to. */
    InteractiveProcess startInteractive(List<String> command, Path workingDir, Map<String, String> env)
            throws IOException;
}
