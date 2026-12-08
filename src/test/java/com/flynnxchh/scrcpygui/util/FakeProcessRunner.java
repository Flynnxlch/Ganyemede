package com.flynnxchh.scrcpygui.util;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Returns canned results keyed by the executable's file name, and records every call. */
class FakeProcessRunner implements ProcessRunner {

    record Call(List<String> command, Path workingDir) {
    }

    final List<Call> calls = new ArrayList<>();
    private final Map<String, ProcessResult> results = new HashMap<>();

    FakeProcessRunner on(String exeName, ProcessResult result) {
        results.put(exeName, result);
        return this;
    }

    @Override
    public ProcessResult run(List<String> command, Path workingDir, Map<String, String> env, Duration timeout) {
        calls.add(new Call(command, workingDir));
        String exe = Path.of(command.get(0)).getFileName().toString();
        return results.getOrDefault(exe, new ProcessResult(-1, "", "not stubbed: " + exe, false));
    }
}
