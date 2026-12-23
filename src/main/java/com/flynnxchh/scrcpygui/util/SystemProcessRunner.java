package com.flynnxchh.scrcpygui.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** {@link ProcessRunner} backed by {@link ProcessBuilder}. */
public final class SystemProcessRunner implements ProcessRunner {

    private static final System.Logger LOG = System.getLogger(SystemProcessRunner.class.getName());

    // Virtual threads don't keep the JVM alive, so this never needs closing.
    private static final ExecutorService READERS = Executors.newVirtualThreadPerTaskExecutor();

    @Override
    public ProcessResult run(List<String> command, Path workingDir, Map<String, String> env, Duration timeout) {
        BinaryProcessResult r = runBinary(command, workingDir, env, timeout);
        return new ProcessResult(r.exitCode(), new String(r.stdout(), StandardCharsets.UTF_8), r.stderr(),
                r.timedOut());
    }

    @Override
    public BinaryProcessResult runBinary(List<String> command, Path workingDir, Map<String, String> env,
                                         Duration timeout) {
        LOG.log(System.Logger.Level.INFO, "Run: " + command + " in " + workingDir);
        ProcessBuilder pb = new ProcessBuilder(command).directory(workingDir.toFile());
        pb.environment().putAll(env);
        Process p;
        try {
            p = pb.start();
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not start " + command.get(0) + ": " + e.getMessage());
            return new BinaryProcessResult(-1, new byte[0], e.getMessage(), false);
        }
        try {
            p.getOutputStream().close(); // no stdin: a tool waiting for input would otherwise hang until the timeout
        } catch (IOException ignored) {
            // the process may already have exited; nothing to close
        }
        // Both pipes are drained concurrently, or a full buffer on one blocks the process (§8).
        CompletableFuture<byte[]> out = CompletableFuture.supplyAsync(() -> read(p.getInputStream()), READERS);
        CompletableFuture<byte[]> err = CompletableFuture.supplyAsync(() -> read(p.getErrorStream()), READERS);

        boolean exited;
        try {
            exited = p.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            exited = false;
        }
        if (!exited) {
            // Children (e.g. under cmd /c) keep the pipes open, so kill them too or the readers never finish.
            p.descendants().forEach(ProcessHandle::destroyForcibly);
            p.destroyForcibly();
        }
        int code = exited ? p.exitValue() : -1;
        BinaryProcessResult result = new BinaryProcessResult(code, collect(out),
                new String(collect(err), StandardCharsets.UTF_8), !exited);
        LOG.log(System.Logger.Level.INFO, "Exit " + code + (exited ? "" : " (timed out after " + timeout + ")")
                + ": " + command.get(0));
        return result;
    }

    @Override
    public RunningProcess start(List<String> command, Path workingDir, Map<String, String> env) throws IOException {
        Process p = launch(command, workingDir, env);
        try {
            p.getOutputStream().close();
        } catch (IOException ignored) {
            // already exited; nothing to close
        }
        return new Started(p) {
            @Override public void destroy() {
                if (!closeWindows(p)) {
                    p.destroy();
                }
            }
        };
    }

    @Override
    public InteractiveProcess startInteractive(List<String> command, Path workingDir, Map<String, String> env)
            throws IOException {
        return new Started(launch(command, workingDir, env));
    }

    private static Process launch(List<String> command, Path workingDir, Map<String, String> env) throws IOException {
        LOG.log(System.Logger.Level.INFO, "Start: " + command + " in " + workingDir);
        ProcessBuilder pb = new ProcessBuilder(command).directory(workingDir.toFile()).redirectErrorStream(true);
        pb.environment().putAll(env);
        Process p = pb.start();
        p.onExit().thenAccept(done -> LOG.log(System.Logger.Level.INFO,
                "Exit " + done.exitValue() + ": " + command.get(0) + " (pid " + done.pid() + ")"));
        return p;
    }

    private static class Started implements InteractiveProcess {
        private final Process p;

        Started(Process p) {
            this.p = p;
        }

        @Override public InputStream output() { return p.getInputStream(); }
        @Override public OutputStream input() { return p.getOutputStream(); }
        @Override public CompletableFuture<Integer> onExit() { return p.onExit().thenApply(Process::exitValue); }
        @Override public boolean isAlive() { return p.isAlive(); }
        @Override public void destroy() { p.destroy(); }
        @Override public void destroyForcibly() { p.destroyForcibly(); }
    }

    /**
     * Windows only: asks the process to close its windows ({@code taskkill} without {@code /F} sends WM_CLOSE), the
     * same as clicking X. Java's own destroy() is TerminateProcess there, which would cut off an MP4 recording
     * before scrcpy writes its index. False when there's no window to close (e.g. {@code --no-window}).
     */
    private static boolean closeWindows(Process p) {
        if (Os.current() != Os.WINDOWS) {
            return false; // destroy() is already SIGTERM, which scrcpy handles as a clean quit
        }
        try {
            Process kill = new ProcessBuilder("taskkill", "/PID", Long.toString(p.pid()))
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            return kill.waitFor(3, TimeUnit.SECONDS) && kill.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static byte[] read(InputStream in) {
        try (in) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] collect(CompletableFuture<byte[]> f) {
        try {
            return f.get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            return new byte[0]; // stream broke or never closed after a kill; the exit code/timeout already tells the story
        }
    }
}
