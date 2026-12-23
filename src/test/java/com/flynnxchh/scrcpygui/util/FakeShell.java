package com.flynnxchh.scrcpygui.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** An {@code adb shell} that answers each command from {@code answers}; a null answer hangs. */
public final class FakeShell implements InteractiveProcess {

    private static final Pattern REQUEST = Pattern.compile("(?s)\\{ (.*)\n} </dev/null 2>&1\necho (\\S+)\n");

    public final List<String> commands = new CopyOnWriteArrayList<>();
    private final CompletableFuture<Integer> exit = new CompletableFuture<>();
    private final PipedInputStream output = new PipedInputStream(1 << 20);
    private final PipedOutputStream toOutput;
    private final OutputStream input;

    public FakeShell(Function<String, String> answers) {
        try {
            toOutput = new PipedOutputStream(output);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        input = new OutputStream() {
            private final ByteArrayOutputStream pending = new ByteArrayOutputStream();

            @Override public synchronized void write(int b) {
                pending.write(b);
            }

            @Override public synchronized void flush() throws IOException {
                Matcher m = REQUEST.matcher(pending.toString(StandardCharsets.UTF_8));
                if (!m.matches()) {
                    return;
                }
                pending.reset();
                commands.add(m.group(1));
                String answer = answers.apply(m.group(1));
                if (answer != null) {
                    toOutput.write((answer + m.group(2) + "\n").getBytes(StandardCharsets.UTF_8));
                    toOutput.flush();
                }
            }

            @Override public void close() {
                end(0);
            }
        };
    }

    public void end(int code) {
        if (exit.complete(code)) {
            try {
                toOutput.close();
            } catch (IOException e) {
                // the reader is gone
            }
        }
    }

    @Override public InputStream output() { return output; }
    @Override public OutputStream input() { return input; }
    @Override public CompletableFuture<Integer> onExit() { return exit; }
    @Override public boolean isAlive() { return !exit.isDone(); }
    @Override public void destroy() { end(1); }
    @Override public void destroyForcibly() { end(1); }
}
