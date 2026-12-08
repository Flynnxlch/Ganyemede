package com.flynnxchh.scrcpygui.util;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

/**
 * A scripted {@link RunningProcess}: prints {@code output}, then stays alive until the test calls {@link #exit}
 * or the session destroys it. With {@code ignoresDestroy}, only {@link #destroyForcibly()} ends it.
 */
public final class FakeProcess implements RunningProcess {

    /** Exit code Windows reports after TerminateProcess, as the real scrcpy gives when killed. */
    public static final int KILLED = 1;

    private final InputStream output;
    private final CompletableFuture<Integer> exit = new CompletableFuture<>();
    public boolean ignoresDestroy;
    public volatile boolean destroyCalled;
    public volatile boolean destroyForciblyCalled;

    public FakeProcess(String output) {
        this.output = new ByteArrayInputStream(output.getBytes(StandardCharsets.UTF_8));
    }

    /** Ends the process on its own with {@code code}, as if the user closed the window or the phone dropped. */
    public void exit(int code) {
        exit.complete(code);
    }

    @Override public InputStream output() { return output; }
    @Override public CompletableFuture<Integer> onExit() { return exit; }
    @Override public boolean isAlive() { return !exit.isDone(); }

    @Override
    public void destroy() {
        destroyCalled = true;
        if (!ignoresDestroy) {
            exit.complete(KILLED);
        }
    }

    @Override
    public void destroyForcibly() {
        destroyForciblyCalled = true;
        exit.complete(KILLED);
    }
}
