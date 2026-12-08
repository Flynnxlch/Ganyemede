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
    private static final ToolPaths.Resolved COMPLETE = new ToolPaths.Resolved(DIR, List.of());
    private static final Path ADB = DIR.resolve("adb.exe");

    private static final ProcessResult SCRCPY_OK = new ProcessResult(0,
            "scrcpy 5.0.1 <https://github.com/Genymobile/scrcpy>\r\n\r\nDependencies (compiled / linked):\r\n", "", false);
    private static final ProcessResult ADB_OK = new ProcessResult(0, """
            Android Debug Bridge version 1.0.41
            Version 37.0.1-15733141
            Installed as C:\\project fork\\Drop\\scrcpy-win64-v5.0.1\\adb.exe
            """, "", false);

    @Test
    void pinnedVersionAndAdbOk_exactCommandsInScrcpyDir() {
        FakeProcessRunner fake = new FakeProcessRunner().on("scrcpy.exe", SCRCPY_OK).on("adb.exe", ADB_OK);

        ToolValidator.Result r = new ToolValidator(fake).validate(COMPLETE, ADB);

        assertTrue(r.ok(), () -> "problems: " + r.problems());
        assertTrue(r.versionMatchesPin());
        assertTrue(r.adbOk());
        assertEquals(List.of(
                new FakeProcessRunner.Call(List.of(DIR.resolve("scrcpy.exe").toString(), "--version"), DIR),
                new FakeProcessRunner.Call(List.of(ADB.toString(), "version"), DIR)), fake.calls);
        assertTrue(r.summaryLines().contains("adb: Version 37.0.1-15733141"));
    }

    @Test
    void wrongVersion() {
        FakeProcessRunner fake = new FakeProcessRunner()
                .on("scrcpy.exe", new ProcessResult(0, "scrcpy 5.0 <https://github.com/Genymobile/scrcpy>", "", false))
                .on("adb.exe", ADB_OK);

        ToolValidator.Result r = new ToolValidator(fake).validate(COMPLETE, ADB);

        assertFalse(r.versionMatchesPin());
        assertEquals(1, r.problems().size());
        assertTrue(r.problems().get(0).startsWith("Found scrcpy 5.0, but this app needs 5.0.1"));
    }

    @Test
    void missingDllSymptom_nonZeroExitOrGarbage() {
        // 0xC0000135 = STATUS_DLL_NOT_FOUND, what Windows returns when SDL3.dll etc. is missing.
        for (ProcessResult broken : List.of(new ProcessResult(-1073741515, "", "", false),
                new ProcessResult(0, "garbage", "", false))) {
            FakeProcessRunner fake = new FakeProcessRunner().on("scrcpy.exe", broken).on("adb.exe", ADB_OK);

            ToolValidator.Result r = new ToolValidator(fake).validate(COMPLETE, ADB);

            assertFalse(r.ok());
            assertTrue(r.problems().get(0).contains("Drop/README.md"), r.problems()::toString);
        }
    }

    @Test
    void adbFailure() {
        FakeProcessRunner fake = new FakeProcessRunner().on("scrcpy.exe", SCRCPY_OK)
                .on("adb.exe", new ProcessResult(-1, "", "CreateProcess error=2", false));

        ToolValidator.Result r = new ToolValidator(fake).validate(COMPLETE, ADB);

        assertFalse(r.adbOk());
        assertTrue(r.versionMatchesPin());
        assertEquals(1, r.problems().size());
        assertTrue(r.problems().get(0).startsWith("adb did not run"));
    }

    @Test
    void timeout() {
        FakeProcessRunner fake = new FakeProcessRunner()
                .on("scrcpy.exe", new ProcessResult(-1, "", "", true)).on("adb.exe", ADB_OK);

        ToolValidator.Result r = new ToolValidator(fake).validate(COMPLETE, ADB);

        assertTrue(r.problems().get(0).contains("did not finish within 10 s"));
    }

    @Test
    void incompleteFolder_doesNotRunScrcpy() {
        FakeProcessRunner fake = new FakeProcessRunner().on("adb.exe", ADB_OK);

        ToolValidator.Result r = new ToolValidator(fake)
                .validate(new ToolPaths.Resolved(DIR, List.of("SDL3.dll")), ADB);

        assertEquals(1, fake.calls.size(), "only adb may run");
        assertTrue(r.problems().get(0).contains("missing: SDL3.dll"));
    }

    @Test
    void notFound_pointsToReadme_andRunsNothing() {
        FakeProcessRunner fake = new FakeProcessRunner();

        ToolValidator.Result r = new ToolValidator(fake).validate(Optional.empty(), new AppConfig(Path.of("unused")));

        assertFalse(r.scrcpyFound());
        assertTrue(r.problems().get(0).contains("Drop/README.md"));
        assertTrue(fake.calls.isEmpty());
    }
}
