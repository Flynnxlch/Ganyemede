package com.flynnxchh.scrcpygui.util;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyVersion;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** Checks that scrcpy and the bundled adb are present and runnable. No JavaFX; blocking, so call off the FX thread. */
public final class ToolValidator {

    static final Duration TIMEOUT = Duration.ofSeconds(10);
    static final String FIX = "Extract the full scrcpy " + ScrcpyVersion.PINNED
            + " release into Drop/ (see Drop/README.md).";

    private final Os os;
    private final ProcessRunner runner;
    private final Predicate<Path> notExecutable;

    public ToolValidator(ProcessRunner runner) {
        this(Os.current(), runner, p -> Files.isRegularFile(p) && !Files.isExecutable(p));
    }

    /** Tests pass the OS and the file check, since Windows has no executable bit. */
    ToolValidator(Os os, ProcessRunner runner, Predicate<Path> notExecutable) {
        this.os = os;
        this.runner = runner;
        this.notExecutable = notExecutable;
    }

    /**
     * @param scrcpyDir   folder holding scrcpy, or empty if {@link ToolPaths#resolve} found nothing
     * @param versionLine scrcpy's version as parsed from {@code --version}, empty if it didn't run or was unreadable
     * @param warnings    worth knowing, but the tools can be used
     * @param problems    human-readable issues; empty means everything is usable
     */
    public record Result(Optional<Path> scrcpyDir, List<String> missingFiles,
                         String scrcpyVersionOutput, Optional<String> versionLine, boolean versionMatchesPin,
                         String adbVersionOutput, boolean adbOk, List<String> warnings, List<String> problems) {
        public boolean scrcpyFound() {
            return scrcpyDir.isPresent();
        }

        public boolean ok() {
            return problems.isEmpty();
        }

        /** Status lines (folder, scrcpy version, adb) for the log and the Tool paths dialog; {@link #problems} not included. */
        public List<String> summaryLines() {
            List<String> lines = new ArrayList<>();
            lines.add("scrcpy folder: " + scrcpyDir.map(Path::toString).orElse("not found"));
            lines.add("scrcpy version: " + versionLine.map(v -> v + (versionMatchesPin
                    ? " (matches pin)" : " (tested with " + ScrcpyVersion.PINNED + ")")).orElse("not available"));
            lines.add("adb: " + (adbOk ? adbVersionOutput.lines()
                    .filter(l -> l.startsWith("Version")).findFirst().orElse("OK") : "not working"));
            return lines;
        }
    }

    /** Validates what {@link ToolPaths} found, using the config's adb override if set; not found → {@link #notFound(Os)}. */
    public Result validate(Optional<ToolPaths.Resolved> resolved, AppConfig config) {
        return resolved.map(r -> validate(r, config.effectiveAdb(r))).orElseGet(() -> notFound(os));
    }

    /** Result for "no scrcpy anywhere in the search order". */
    public static Result notFound(Os os) {
        return new Result(Optional.empty(), List.of(), "", Optional.empty(), false, "", false, List.of(),
                List.of(os.exe("scrcpy") + " was not found in the configured folder, Drop/ or the PATH. " + FIX
                        + (os == Os.LINUX ? " Or install your distribution's scrcpy package if it is recent enough."
                        : "")));
    }

    /** Runs {@code scrcpy --version} (in the scrcpy folder) and {@code <adb> version}, 10 s timeout each. */
    public Result validate(ToolPaths.Resolved resolved, Path adb) {
        List<String> warnings = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        String exe = os.exe("scrcpy");
        Path dir = resolved.scrcpyDir();

        String scrcpyOut = "";
        Optional<String> version = Optional.empty();
        if (!resolved.isComplete()) {
            // Don't run the exe: a missing DLL makes Windows show a blocking system error popup.
            problems.add("The scrcpy folder is incomplete, missing: " + String.join(", ", resolved.missingFiles())
                    + ". " + FIX);
        } else if (cannotRun(resolved.scrcpyExe())) {
            problems.add(chmodHint(resolved.scrcpyExe()));
        } else {
            ProcessResult r = runner.run(List.of(resolved.scrcpyExe().toString(), "--version"), dir, Map.of(), TIMEOUT);
            scrcpyOut = r.stdout() + r.stderr();
            version = ScrcpyVersion.parse(r.stdout());
            if (r.timedOut()) {
                problems.add(exe + " --version did not finish within " + TIMEOUT.toSeconds() + " s.");
            } else if (r.exitCode() != 0 || version.isEmpty()) {
                problems.add(exe + " did not start correctly (exit code " + r.exitCode()
                        + "); " + (os == Os.WINDOWS ? "a DLL" : "a library") + " is probably missing. " + FIX);
            } else if (!version.get().equals(ScrcpyVersion.PINNED)) {
                warnings.add("Found scrcpy " + version.get() + ", but this app is tested with " + ScrcpyVersion.PINNED
                        + ". Some options may not work.");
            }
        }

        if (cannotRun(adb)) {
            problems.add(chmodHint(adb));
            return new Result(Optional.of(dir), resolved.missingFiles(), scrcpyOut, version,
                    version.filter(ScrcpyVersion.PINNED::equals).isPresent(), "", false, List.copyOf(warnings),
                    List.copyOf(problems));
        }
        ProcessResult a = runner.run(List.of(adb.toString(), "version"), dir, Map.of(), TIMEOUT);
        String adbOut = a.stdout() + a.stderr();
        boolean adbOk = !a.timedOut() && a.exitCode() == 0 && a.stdout().contains("Android Debug Bridge version");
        if (!adbOk) {
            problems.add("adb did not run (" + adb + ", exit code " + a.exitCode()
                    + (a.timedOut() ? ", timed out" : "") + "). " + FIX);
        }

        return new Result(Optional.of(dir), resolved.missingFiles(), scrcpyOut, version,
                version.filter(ScrcpyVersion.PINNED::equals).isPresent(), adbOut, adbOk, List.copyOf(warnings),
                List.copyOf(problems));
    }

    private boolean cannotRun(Path file) {
        return os == Os.LINUX && notExecutable.test(file);
    }

    /** The path is quoted for a POSIX shell, so the command can be pasted as it is. */
    private static String chmodHint(Path file) {
        return file.getFileName() + " isn't marked as executable. Run this in a terminal, then try again: chmod +x '"
                + file.toString().replace("'", "'\\''") + "'";
    }
}
