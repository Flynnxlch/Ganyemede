package com.flynnxchh.scrcpygui.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.settings.AppConfig;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ToolValidatorTest {

    private static final Path DIR = Path.of("C:/project fork/Drop/scrcpy-win64-v5.0.1");
    private static final ToolPaths.Resolved COMPLETE = new ToolPaths.Resolved(DIR.resolve("scrcpy.exe"), DIR.resolve("adb.exe"),
            List.of());
    private static final Path ADB = DIR.resolve("adb.exe");

    private static final ProcessResult SCRCPY_OK = new ProcessResult(0,
            "scrcpy 5.0.1 <https://github.com/Genymobile/scrcpy>\r\n\r\nDependencies (compiled / linked):\r\n", "", false);
    private static final ProcessResult ADB_OK = new ProcessResult(0, """
            Android Debug Bridge version 1.0.41
            Version 37.0.1-15733141
            Installed as C:\\project fork\\Drop\\scrcpy-win64-v5.0.1\\adb.exe
            """, "", false);

    private static ToolValidator windows(ProcessRunner runner) {
        return new ToolValidator(Os.WINDOWS, runner, p -> true); // the bit doesn't exist on Windows, so it's ignored
    }

    @Test
    void pinnedVersionAndAdbOk_exactCommandsInScrcpyDir() {
        FakeProcessRunner fake = new FakeProcessRunner().on("scrcpy.exe", SCRCPY_OK).on("adb.exe", ADB_OK);

        ToolValidator.Result r = windows(fake).validate(COMPLETE, ADB);

        assertTrue(r.ok(), () -> "problems: " + r.problems());
        assertTrue(r.versionMatchesPin());
        assertTrue(r.adbOk());
        assertEquals(List.of(
                new FakeProcessRunner.Call(List.of(DIR.resolve("scrcpy.exe").toString(), "--version"), DIR),
                new FakeProcessRunner.Call(List.of(ADB.toString(), "version"), DIR)), fake.calls);
        assertTrue(r.summaryLines().contains("adb: Version 37.0.1-15733141"));
    }

    @Test
    void otherVersion_isAWarningOnly() {
        FakeProcessRunner fake = new FakeProcessRunner()
                .on("scrcpy.exe", new ProcessResult(0, "scrcpy 5.0 <https://github.com/Genymobile/scrcpy>", "", false))
                .on("adb.exe", ADB_OK);

        ToolValidator.Result r = windows(fake).validate(COMPLETE, ADB);

        assertFalse(r.versionMatchesPin());
        assertTrue(r.ok(), r.problems()::toString);
        assertEquals(1, r.warnings().size());
        assertTrue(r.warnings().get(0).startsWith("Found scrcpy 5.0, but this app is tested with 5.0.1"));
    }

    @Test
    void missingDllSymptom_nonZeroExitOrGarbage() {
        // 0xC0000135 = STATUS_DLL_NOT_FOUND, what Windows returns when SDL3.dll etc. is missing.
        for (ProcessResult broken : List.of(new ProcessResult(-1073741515, "", "", false),
                new ProcessResult(0, "garbage", "", false))) {
            FakeProcessRunner fake = new FakeProcessRunner().on("scrcpy.exe", broken).on("adb.exe", ADB_OK);

            ToolValidator.Result r = windows(fake).validate(COMPLETE, ADB);

            assertFalse(r.ok());
            assertTrue(r.problems().get(0).contains("Drop/README.md"), r.problems()::toString);
        }
    }

    @Test
    void adbFailure() {
        FakeProcessRunner fake = new FakeProcessRunner().on("scrcpy.exe", SCRCPY_OK)
                .on("adb.exe", new ProcessResult(-1, "", "CreateProcess error=2", false));

        ToolValidator.Result r = windows(fake).validate(COMPLETE, ADB);

        assertFalse(r.adbOk());
        assertTrue(r.versionMatchesPin());
        assertEquals(1, r.problems().size());
        assertTrue(r.problems().get(0).startsWith("adb did not run"));
    }

    @Test
    void timeout() {
        FakeProcessRunner fake = new FakeProcessRunner()
                .on("scrcpy.exe", new ProcessResult(-1, "", "", true)).on("adb.exe", ADB_OK);

        ToolValidator.Result r = windows(fake).validate(COMPLETE, ADB);

        assertTrue(r.problems().get(0).contains("did not finish within 10 s"));
    }

    @Test
    void incompleteFolder_doesNotRunScrcpy() {
        FakeProcessRunner fake = new FakeProcessRunner().on("adb.exe", ADB_OK);

        ToolValidator.Result r = windows(fake)
                .validate(new ToolPaths.Resolved(DIR.resolve("scrcpy.exe"), ADB, List.of("SDL3.dll")), ADB);

        assertEquals(1, fake.calls.size(), "only adb may run");
        assertTrue(r.problems().get(0).contains("missing: SDL3.dll"));
    }

    @Test
    void linux_filesWithoutTheExecutableBit_showChmodAndDontRun() {
        FakeProcessRunner fake = new FakeProcessRunner();
        Path scrcpy = Path.of("/home/me/it's here/scrcpy");
        Path adb = scrcpy.resolveSibling("adb");

        ToolValidator.Result r = new ToolValidator(Os.LINUX, fake, p -> true)
                .validate(new ToolPaths.Resolved(scrcpy, adb, List.of()), adb);

        assertFalse(r.ok());
        assertTrue(fake.calls.isEmpty());
        assertEquals(2, r.problems().size());
        String quoted = scrcpy.toString().replace("'", "'\\''");
        assertTrue(r.problems().get(0).endsWith("chmod +x '" + quoted + "'"), r.problems()::toString);
        assertTrue(r.problems().get(1).startsWith("adb isn't marked as executable"));
    }

    @Test
    void notFound_namesTheProgramOfThisOs() {
        assertTrue(ToolValidator.notFound(Os.WINDOWS).problems().get(0).startsWith("scrcpy.exe was not found"));
        String linux = ToolValidator.notFound(Os.LINUX).problems().get(0);
        assertTrue(linux.startsWith("scrcpy was not found") && linux.contains("package"), linux);
    }

    @Test
    void notFound_pointsToReadme_andRunsNothing() {
        FakeProcessRunner fake = new FakeProcessRunner();

        ToolValidator.Result r = windows(fake).validate(Optional.empty(), new AppConfig(Path.of("unused")));

        assertFalse(r.scrcpyFound());
        assertTrue(r.problems().get(0).contains("Drop/README.md"));
        assertTrue(fake.calls.isEmpty());
    }
}
