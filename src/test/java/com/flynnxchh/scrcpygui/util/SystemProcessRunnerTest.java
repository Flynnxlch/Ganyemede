package com.flynnxchh.scrcpygui.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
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
    void runBinary_keepsRawBytes() {
        byte[] want = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, (byte) 0xFF};
        // Writes the bytes straight to the stdout stream, so no console encoding touches them.
        BinaryProcessResult r = runner.runBinary(List.of("powershell", "-NoProfile", "-Command",
                "$b=[byte[]](0x89,0x50,0x4E,0x47,0x0D,0x0A,0x1A,0x0A,0x00,0xFF);"
                        + "$o=[Console]::OpenStandardOutput();$o.Write($b,0,$b.Length);$o.Flush()"),
                here, Map.of(), Duration.ofSeconds(30));

        assertEquals(0, r.exitCode(), r.stderr());
        assertArrayEquals(want, r.stdout());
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

    @Test
    void start_mergesStderr_passesEnv_andReportsExit() throws Exception {
        RunningProcess p = runner.start(List.of("cmd", "/c", "echo %ADB% 1>&2"), here, Map.of("ADB", "C:/x/adb.exe"));

        String out = new String(p.output().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals("C:/x/adb.exe", out.strip());
        assertEquals(0, p.onExit().get(10, TimeUnit.SECONDS));
        assertFalse(p.isAlive());
    }

    @Test
    void start_destroyEndsALongProcess() throws Exception {
        RunningProcess p = runner.start(List.of("ping", "-n", "30", "127.0.0.1"), here, Map.of());
        assertTrue(p.isAlive());

        p.destroy();

        p.onExit().get(10, TimeUnit.SECONDS);
        assertFalse(p.isAlive());
    }

    @Test
    void startInteractive_answersOverStdin_andEndsWhenItCloses() throws Exception {
        InteractiveProcess p = runner.startInteractive(List.of("findstr", "x"), here, Map.of());
        p.input().write("ax\nb\n".getBytes(StandardCharsets.UTF_8));
        p.input().close();

        assertEquals("ax", new String(p.output().readAllBytes(), StandardCharsets.UTF_8).strip());
        assertEquals(0, p.onExit().get(10, TimeUnit.SECONDS));
    }

    @Test
    void start_missingExecutable_throws() {
        assertThrows(IOException.class,
                () -> runner.start(List.of(here.resolve("no such tool.exe").toString()), here, Map.of()));
    }
}
