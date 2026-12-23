package com.flynnxchh.scrcpygui.util;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Returns canned results and records every call. Rules match by executable file name ({@link #on}) or by the
 * arguments after it ({@link #when}); the most recently added matching rule wins, so a test can re-stub between polls.
 */
public class FakeProcessRunner implements ProcessRunner {

    public record Call(List<String> command, Path workingDir) {
    }

    /** One {@link #start} call. */
    public record Started(List<String> command, Path workingDir, Map<String, String> env) {
    }

    private record Rule(Predicate<List<String>> matches, ProcessResult result) {
    }

    public final List<Call> calls = new ArrayList<>();
    /** The env of each {@link #run} call, same order as {@link #calls}. */
    public final List<Map<String, String>> envs = new ArrayList<>();
    public final List<Started> started = new ArrayList<>();
    /** Handed out by {@link #start} in order; an {@link IOException} entry is thrown instead. */
    private final Deque<Object> toStart = new ArrayDeque<>();
    private final List<Rule> rules = new ArrayList<>();
    private final List<BinaryRule> binaryRules = new ArrayList<>();

    private record BinaryRule(Predicate<List<String>> matches, BinaryProcessResult result) {
    }

    /** Any call to the executable named {@code exeName} (e.g. "adb.exe"). */
    public FakeProcessRunner on(String exeName, ProcessResult result) {
        rules.add(new Rule(cmd -> Path.of(cmd.get(0)).getFileName().toString().equals(exeName), result));
        return this;
    }

    /** Calls whose arguments (everything after the executable) satisfy {@code args}. */
    public FakeProcessRunner when(Predicate<List<String>> args, ProcessResult result) {
        rules.add(new Rule(cmd -> args.test(cmd.subList(1, cmd.size())), result));
        return this;
    }

    /** Calls whose arguments are exactly {@code args}. */
    public FakeProcessRunner whenArgs(List<String> args, ProcessResult result) {
        return when(args::equals, result);
    }

    public static ProcessResult ok(String stdout) {
        return new ProcessResult(0, stdout, "", false);
    }

    @Override
    public synchronized ProcessResult run(List<String> command, Path workingDir, Map<String, String> env,
                                          Duration timeout) {
        calls.add(new Call(List.copyOf(command), workingDir));
        envs.add(Map.copyOf(env));
        for (int i = rules.size() - 1; i >= 0; i--) {
            if (rules.get(i).matches().test(command)) {
                return rules.get(i).result();
            }
        }
        return new ProcessResult(-1, "", "not stubbed: " + command, false);
    }

    /** {@link #runBinary} calls whose arguments (everything after the executable) satisfy {@code args}. */
    public FakeProcessRunner whenBinary(Predicate<List<String>> args, BinaryProcessResult result) {
        binaryRules.add(new BinaryRule(cmd -> args.test(cmd.subList(1, cmd.size())), result));
        return this;
    }

    /** Recorded in {@link #calls} and {@link #envs} like {@link #run}. */
    @Override
    public synchronized BinaryProcessResult runBinary(List<String> command, Path workingDir,
                                                      Map<String, String> env, Duration timeout) {
        calls.add(new Call(List.copyOf(command), workingDir));
        envs.add(Map.copyOf(env));
        for (int i = binaryRules.size() - 1; i >= 0; i--) {
            if (binaryRules.get(i).matches().test(command)) {
                return binaryRules.get(i).result();
            }
        }
        return new BinaryProcessResult(-1, new byte[0], "not stubbed: " + command, false);
    }

    /** Shells for {@link #startInteractive}, by its command; null fails like a missing exe. */
    public Function<List<String>, InteractiveProcess> shells = command -> null;

    @Override
    public InteractiveProcess startInteractive(List<String> command, Path workingDir, Map<String, String> env)
            throws IOException {
        InteractiveProcess p = shells.apply(command);
        if (p == null) {
            throw new IOException("not stubbed: " + command);
        }
        return p;
    }

    /** Queues the next process {@link #start} returns. */
    public synchronized FakeProcessRunner nextStart(FakeProcess p) {
        toStart.add(p);
        return this;
    }

    /** Makes the next {@link #start} fail, like a missing exe. */
    public synchronized FakeProcessRunner nextStartFails(IOException e) {
        toStart.add(e);
        return this;
    }

    @Override
    public synchronized RunningProcess start(List<String> command, Path workingDir, Map<String, String> env)
            throws IOException {
        started.add(new Started(List.copyOf(command), workingDir, Map.copyOf(env)));
        Object next = toStart.poll();
        if (next instanceof IOException e) {
            throw e;
        }
        return next != null ? (FakeProcess) next : new FakeProcess("");
    }
}
