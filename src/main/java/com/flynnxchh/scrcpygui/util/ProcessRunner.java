package com.flynnxchh.scrcpygui.util;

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
}
