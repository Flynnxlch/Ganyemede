package com.flynnxchh.scrcpygui.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

@EnabledOnOs(OS.WINDOWS)
class SystemProcessRunnerTest {

    private final SystemProcessRunner runner = new SystemProcessRunner();
    private final Path here = Path.of("").toAbsolutePath();

    @Test
    void capturesStdoutAndExitCode() {
        ProcessResult r = runner.run(List.of("cmd", "/c", "echo hi"), here, Map.of(), Duration.ofSeconds(10));

        assertEquals(0, r.exitCode());
        assertEquals("hi", r.stdout().strip());
        assertFalse(r.timedOut());
    }

    @Test
    void killsOnTimeout_includingChildren() {
        long start = System.nanoTime();
        // ping runs ~30 s as a child of cmd; both must die or the output readers never finish.
        ProcessResult r = runner.run(List.of("cmd", "/c", "ping -n 30 127.0.0.1"), here, Map.of(),
                Duration.ofMillis(500));

        assertTrue(r.timedOut());
        assertEquals(-1, r.exitCode());
        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 10, "returned promptly");
    }

    @Test
    void missingExecutable_returnsMinusOne() {
        ProcessResult r = runner.run(List.of(here.resolve("no such tool.exe").toString()), here, Map.of(),
                Duration.ofSeconds(5));

        assertEquals(-1, r.exitCode());
        assertFalse(r.stderr().isEmpty());
    }
}
