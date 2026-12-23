package com.flynnxchh.scrcpygui.perf;

import com.flynnxchh.scrcpygui.util.InteractiveProcess;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * One long-running {@code adb shell} that answers one command at a time; starting adb for every read would be too
 * slow. A marker line ends each answer. A command that times out kills the shell, and the next one opens a new shell.
 */
public final class AdbShellSession implements AutoCloseable {

    /** Opens the shell process. */
    @FunctionalInterface
    public interface Opener {
        InteractiveProcess open() throws IOException;
    }

    /** Don't start adb over and over while the phone is gone. */
    static final Duration REOPEN_DELAY = Duration.ofSeconds(2);
    private static final long CLOSE_WAIT_MS = 1000;

    private record Shell(InteractiveProcess process, BlockingQueue<Optional<String>> lines) { // empty = end of output
    }

    private final Opener opener;
    private volatile Shell shell;
    private volatile boolean closed;
    private long reopenAt = System.nanoTime();
    private int count;

    public AdbShellSession(Opener opener) {
        this.opener = opener;
    }

    /** The command's stdout and stderr, or empty if the shell is gone or took too long. Blocking. */
    public synchronized Optional<String> run(String command, Duration timeout) {
        Shell s = open();
        if (s == null) {
            return Optional.empty();
        }
        String marker = "__end_" + ++count + "__";
        try {
            // Without /dev/null a command that reads stdin would swallow the marker line.
            s.process().input().write(("{ " + command + "\n} </dev/null 2>&1\necho " + marker + "\n")
                    .getBytes(StandardCharsets.UTF_8));
            s.process().input().flush();
            StringBuilder out = new StringBuilder();
            long end = System.nanoTime() + timeout.toNanos();
            while (true) {
                Optional<String> line = s.lines().poll(end - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (line == null || line.isEmpty()) {
                    break; // timed out, or the shell ended
                }
                String text = line.get();
                if (text.endsWith(marker)) { // output without a final newline shares the marker's line
                    return Optional.of(out.append(text, 0, text.length() - marker.length()).toString());
                }
                out.append(text).append('\n');
            }
        } catch (IOException e) {
            // the shell is gone; handled below
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        s.process().destroyForcibly();
        shell = null;
        reopenAt = System.nanoTime() + REOPEN_DELAY.toNanos();
        return Optional.empty();
    }

    private Shell open() {
        if (shell != null) {
            return shell;
        }
        if (closed || System.nanoTime() - reopenAt < 0) {
            return null;
        }
        try {
            InteractiveProcess p = opener.open();
            Shell s = new Shell(p, new LinkedBlockingQueue<>());
            Thread.ofVirtual().name("adb-shell").start(() -> read(s));
            shell = s;
            if (closed) { // close() ran while adb was starting and saw no shell
                p.destroyForcibly();
                return null;
            }
            return s;
        } catch (IOException e) {
            reopenAt = System.nanoTime() + REOPEN_DELAY.toNanos();
            return null;
        }
    }

    private static void read(Shell s) {
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(s.process().output(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                s.lines().add(Optional.of(line));
            }
        } catch (IOException e) {
            // killed; the end marker below tells the caller
        }
        s.lines().add(Optional.empty());
    }

    /** Safe single argument for the phone's shell; layer names come from the phone and may contain anything. */
    static String quote(String arg) {
        return "'" + arg.replace("'", "'\\''") + "'";
    }

    /** Ends the shell, also while a command is running. Not synchronized, so it never waits for that command. */
    @Override
    public void close() {
        closed = true;
        Shell s = shell;
        if (s == null) {
            return;
        }
        try {
            s.process().input().close(); // end of input: the phone's shell exits and runs its exit trap
            s.process().onExit().get(CLOSE_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // still alive or already gone; the kill below covers both
        }
        s.process().destroyForcibly();
    }
}
