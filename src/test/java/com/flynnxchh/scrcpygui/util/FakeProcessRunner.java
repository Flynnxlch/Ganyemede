package com.flynnxchh.scrcpygui.util;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Returns canned results and records every call. Rules match by executable file name ({@link #on}) or by the
 * arguments after it ({@link #when}); the most recently added matching rule wins, so a test can re-stub between polls.
 */
public class FakeProcessRunner implements ProcessRunner {

    public record Call(List<String> command, Path workingDir) {
    }

    private record Rule(Predicate<List<String>> matches, ProcessResult result) {
    }

    public final List<Call> calls = new ArrayList<>();
    private final List<Rule> rules = new ArrayList<>();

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
        for (int i = rules.size() - 1; i >= 0; i--) {
            if (rules.get(i).matches().test(command)) {
                return rules.get(i).result();
            }
        }
        return new ProcessResult(-1, "", "not stubbed: " + command, false);
    }
}
