package com.flynnxchh.scrcpygui.util;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyVersion;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Checks that scrcpy and the bundled adb are present and runnable. No JavaFX; blocking, so call off the FX thread. */
public final class ToolValidator {

    static final Duration TIMEOUT = Duration.ofSeconds(10);
    static final String FIX = "Extract the full scrcpy " + ScrcpyVersion.PINNED
            + " release into Drop/ (see Drop/README.md).";

    private final ProcessRunner runner;

    public ToolValidator(ProcessRunner runner) {
        this.runner = runner;
    }

    /**
     * @param scrcpyDir   folder holding scrcpy.exe, or empty if {@link ToolPaths#resolve} found nothing
     * @param versionLine scrcpy's version as parsed from {@code --version}, empty if it didn't run or was unreadable
     * @param problems    human-readable issues; empty means everything is usable
     */
    public record Result(Optional<Path> scrcpyDir, List<String> missingFiles,
                         String scrcpyVersionOutput, Optional<String> versionLine, boolean versionMatchesPin,
                         String adbVersionOutput, boolean adbOk, List<String> problems) {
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
                    ? " (matches pin)" : " (needs " + ScrcpyVersion.PINNED + ")")).orElse("not available"));
            lines.add("adb: " + (adbOk ? adbVersionOutput.lines()
                    .filter(l -> l.startsWith("Version")).findFirst().orElse("OK") : "not working"));
            return lines;
        }
    }

    /** Validates what {@link ToolPaths} found, using the config's adb override if set; not found → {@link #notFound()}. */
    public Result validate(Optional<ToolPaths.Resolved> resolved, AppConfig config) {
        return resolved.map(r -> validate(r, config.effectiveAdb(r))).orElseGet(ToolValidator::notFound);
    }

    /** Result for "no scrcpy.exe anywhere in the search order". */
    public static Result notFound() {
        return new Result(Optional.empty(), List.of(), "", Optional.empty(), false, "", false,
                List.of("scrcpy.exe was not found in Drop/ or the configured folder. " + FIX));
    }

    /** Runs {@code scrcpy.exe --version} (in the scrcpy folder) and {@code <adb> version}, 10 s timeout each. */
    public Result validate(ToolPaths.Resolved resolved, Path adb) {
        List<String> problems = new ArrayList<>();
        Path dir = resolved.scrcpyDir();

        String scrcpyOut = "";
        Optional<String> version = Optional.empty();
        if (!resolved.isComplete()) {
            // Don't run the exe: a missing DLL makes Windows show a blocking system error popup.
            problems.add("The scrcpy folder is incomplete, missing: " + String.join(", ", resolved.missingFiles())
                    + ". " + FIX);
        } else {
            ProcessResult r = runner.run(List.of(resolved.scrcpyExe().toString(), "--version"), dir, Map.of(), TIMEOUT);
            scrcpyOut = r.stdout() + r.stderr();
            version = ScrcpyVersion.parse(r.stdout());
            if (r.timedOut()) {
                problems.add("scrcpy.exe --version did not finish within " + TIMEOUT.toSeconds() + " s.");
            } else if (r.exitCode() != 0 || version.isEmpty()) {
                problems.add("scrcpy.exe did not start correctly (exit code " + r.exitCode()
                        + "); a DLL is probably missing. " + FIX);
            } else if (!version.get().equals(ScrcpyVersion.PINNED)) {
                problems.add("Found scrcpy " + version.get() + ", but this app needs " + ScrcpyVersion.PINNED + ". "
                        + FIX);
            }
        }

        ProcessResult a = runner.run(List.of(adb.toString(), "version"), dir, Map.of(), TIMEOUT);
        String adbOut = a.stdout() + a.stderr();
        boolean adbOk = !a.timedOut() && a.exitCode() == 0 && a.stdout().contains("Android Debug Bridge version");
        if (!adbOk) {
            problems.add("adb did not run (" + adb + ", exit code " + a.exitCode()
                    + (a.timedOut() ? ", timed out" : "") + "). " + FIX);
        }

        return new Result(Optional.of(dir), resolved.missingFiles(), scrcpyOut, version,
                version.filter(ScrcpyVersion.PINNED::equals).isPresent(), adbOut, adbOk, List.copyOf(problems));
    }
}
