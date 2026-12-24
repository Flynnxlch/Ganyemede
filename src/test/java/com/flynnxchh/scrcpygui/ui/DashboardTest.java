package com.flynnxchh.scrcpygui.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import atlantafx.base.controls.ToggleSwitch;
import com.flynnxchh.scrcpygui.App;
import com.flynnxchh.scrcpygui.adb.AdbService;
import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.adb.DeviceWatcher;
import com.flynnxchh.scrcpygui.scrcpy.CapabilitiesService;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyLauncher;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.KeyboardMode;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.settings.Preset;
import com.flynnxchh.scrcpygui.settings.SettingsStore;
import com.flynnxchh.scrcpygui.settings.Theme;
import com.flynnxchh.scrcpygui.util.FakeProcess;
import com.flynnxchh.scrcpygui.util.FakeProcessRunner;
import com.flynnxchh.scrcpygui.util.FakeShell;
import com.flynnxchh.scrcpygui.util.NetworkInfoService;
import com.flynnxchh.scrcpygui.util.Os;
import com.flynnxchh.scrcpygui.util.ToolPaths;
import com.flynnxchh.scrcpygui.util.ToolValidator;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The real main.fxml and controllers with a fake process runner; no window, no phone. */
class DashboardTest {

    private static final Device A = phone("SERIAL_A", DeviceState.DEVICE);
    private static final Device B = phone("10.0.0.5:5555", DeviceState.DEVICE);

    @TempDir Path dir;
    private final FakeProcessRunner fake = new FakeProcessRunner();
    private MainController main;
    private Parent root;
    private SetupController setupController;
    private ScrcpyLauncher launcher;
    private SettingsStore store;

    private static Device phone(String serial, DeviceState state) {
        return Device.listed(serial, state, Optional.of("Pixel_7"), Optional.empty(), Optional.empty())
                .withDetails(Optional.empty(), Optional.empty(), Optional.of("14"), OptionalInt.of(34));
    }

    @BeforeAll
    static void startToolkit() {
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyRunning) {
            // another test class started it
        }
        Platform.setImplicitExit(false);
    }

    private static <T> T fx(Callable<T> body) throws Exception {
        CompletableFuture<T> done = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                done.complete(body.call());
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        return done.get(10, TimeUnit.SECONDS);
    }

    @BeforeEach
    void load() throws Exception {
        fx(() -> {
            FXMLLoader loader = new FXMLLoader(App.class.getResource("main.fxml"));
            root = loader.load();
            main = loader.getController();
            setupController = (SetupController) loader.getNamespace().get("setupController");
            Scene scene = new Scene(root, 1180, 660);
            scene.getStylesheets().setAll(ThemeManager.stylesheets(Theme.DARK));
            AppConfig config = new AppConfig(dir);
            store = new SettingsStore(dir);
            main.init(new Dialogs(null, config, new ToolValidator(fake), main.log(), () -> { }), () -> { }, store, config);
            ToolPaths.Resolved tools = new ToolPaths.Resolved(dir.resolve("scrcpy.exe"), dir.resolve("adb.exe"), List.of());
            Path adb = dir.resolve("adb.exe");
            AdbService service = new AdbService(fake, adb, dir);
            main.attachAdb(service, new DeviceWatcher(service, main.log(), Platform::runLater, l -> { }),
                    new NetworkInfoService(Os.WINDOWS, fake, (host, port, timeout) -> false), config);
            launcher = new ScrcpyLauncher(fake, tools, adb, main.log(), Platform::runLater, main::onSessionStatus);
            main.attachLauncher(launcher, new CapabilitiesService(fake, tools, adb, main.log()));
            main.showDevices(List.of(A, B));
            root.applyCss();
            root.layout();
            return null;
        });
    }

    @AfterEach
    void stop() throws Exception {
        main.closeMonitors();
        launcher.stopAll();
        fx(() -> {
            main.stopTimers();
            return null;
        });
    }

    private List<DeviceRow> rows() {
        return root.lookupAll(".device-row").stream().map(DeviceRow.class::cast).toList();
    }

    private static Button start(DeviceRow row) {
        return (Button) row.lookup(".btn-icon");
    }

    private static String status(DeviceRow row) {
        return ((Label) row.lookup(".status-label")).getText();
    }

    @SuppressWarnings("unchecked")
    private <T extends Node> T node(String id) {
        T n = (T) root.lookup("#" + id);
        assertNotNull(n, id);
        return n;
    }

    /** Polls because results come from virtual threads. */
    private static void await(String what, Callable<Boolean> condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (!fx(condition)) {
            assertTrue(System.nanoTime() < end, "timed out waiting for: " + what);
            Thread.sleep(20);
        }
    }

    @Test
    void startAndStop_reactAtOnce_andUpdateTheSameRow() throws Exception {
        fake.nextStart(new FakeProcess(""));
        DeviceRow row = fx(() -> {
            DeviceRow r = rows().get(0);
            start(r).fire();
            assertEquals("Starting", status(r), "in the same frame");
            Button cta = node("main");
            assertEquals("Stop", cta.getText(), "the row's device was selected");
            assertTrue(cta.getStyleClass().contains("pending"));
            start(r).fire(); // ignored while starting
            return r;
        });
        await("mirroring", () -> status(row).equals("Mirroring"));
        fx(() -> {
            assertEquals(1, fake.started.size());
            assertSame(row, rows().get(0));
            assertEquals(1, root.lookupAll(".session-row").size());
            assertTrue(((ToggleButton) node("record")).isDisabled(), "recording can't change while mirroring");
            main.showDevices(List.of(B, A));
            assertTrue(rows().contains(row), "rows are kept by serial");

            start(row).fire();
            assertEquals("Stopping", status(row));
            return null;
        });
        await("ready", () -> status(row).equals("Ready"));
        assertFalse(launcher.isRunning(A.serial()));
    }

    @Test
    void failedStart_showsErrorThenRollsBack_andKeepsTheReason() throws Exception {
        fake.nextStartFails(new IOException("no such file"));
        DeviceRow row = fx(() -> {
            start(rows().get(0)).fire();
            return rows().get(0);
        });
        await("error", () -> status(row).equals("Error"));
        fx(() -> {
            List<Window> dialogs = errorDialogs();
            assertEquals(1, dialogs.size(), "the dialog explains it, so no toast");
            dialogs.get(0).hide();
            return null;
        });
        await("rolled back", () -> status(row).equals("Ready"));
        fx(() -> {
            assertTrue(((Label) node("hint")).getText().contains("no such file"));
            assertFalse(start(row).isDisabled());
            return null;
        });
    }

    @Test
    void dashboardEdits_waitForApply_perDevice() throws Exception {
        fx(() -> {
            select(0);
            ComboBox<Preset> preset = node("preset");
            TextField command = node("command");
            Button apply = node("apply");
            assertTrue(apply.isDisabled());
            preset.setValue(Preset.SMOOTH);
            assertTrue(command.getText().contains("--max-size=1280"), command.getText());
            assertFalse(apply.isDisabled());
            assertEquals(Preset.CUSTOM, store.load(A.serial()).preset(), "not saved yet");

            select(1);
            assertFalse(command.getText().contains("--max-size"), "another device, its own settings");
            select(0);
            assertEquals(Preset.SMOOTH, preset.getValue(), "the edit is still there");
            apply.fire();
            assertTrue(apply.isDisabled());
            assertEquals(Preset.SMOOTH, store.load(A.serial()).preset());

            ComboBox<Integer> resolution = node("resolution");
            resolution.setValue(1920);
            assertEquals(Preset.CUSTOM, preset.getValue());
            return null;
        });
    }

    @Test
    void behaviourButton_appliesOnClick_otherEditsKeepWaiting() throws Exception {
        fx(() -> {
            select(0);
            ((ComboBox<Integer>) node("resolution")).setValue(1600);
            ((ToggleButton) node("stayAwake")).fire();
            var saved = store.load(A.serial()).options();
            assertTrue(saved.stayAwake());
            assertEquals(0, saved.maxSize());
            assertFalse(((Button) node("apply")).isDisabled());
            return null;
        });
    }

    @Test
    void recordToggle_addsTheFileToTheCommand() throws Exception {
        fx(() -> {
            select(0);
            ((ToggleButton) node("record")).fire();
            assertTrue(((TextField) node("command")).getText().contains("--record="));
            select(1);
            assertFalse(((ToggleButton) node("record")).isSelected(), "per device");
            return null;
        });
    }

    @Test
    void searchAndArrowKeys() throws Exception {
        fx(() -> {
            select(0);
            DeviceRow first = rows().get(0);
            first.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.DOWN, false, false, false, false));
            assertTrue(rows().get(1).getPseudoClassStates().stream().anyMatch(p -> p.getPseudoClassName().equals("selected")));
            ((TextField) node("search")).setText("serial_a");
            assertEquals(List.of(first), rows());
            ((TextField) node("search")).setText("nothing");
            assertTrue(((Label) node("noMatch")).isVisible());
            main.showDevices(List.of());
            assertTrue(((Parent) node("empty")).isVisible());
            return null;
        });
    }

    @Test
    void sharedSettings_areSavedAtOnce_forEveryDevice() throws Exception {
        fx(() -> {
            select(0);
            ComboBox<KeyboardMode> keyboard = node("keyboard");
            TextField command = node("command");
            ((ComboBox<Integer>) node("resolution")).setValue(1600);
            keyboard.setValue(KeyboardMode.AOA);
            ((CheckBox) node("legacyPaste")).setSelected(true);
            assertTrue(((Label) node("keyboardHint")).isVisible());
            assertTrue(((Label) node("aoaHint")).isVisible());
            assertTrue(command.getText().contains("--keyboard=aoa"), command.getText());
            assertEquals(KeyboardMode.AOA, new AppConfig(dir).load().shared().keyboard());
            assertEquals(0, store.load(A.serial()).options().maxSize(), "device edits still wait for Apply");
            assertFalse(((Button) node("apply")).isDisabled());

            select(1);
            assertEquals(KeyboardMode.AOA, keyboard.getValue());
            assertTrue(command.getText().contains("--legacy-paste"));
            assertFalse(command.getText().contains("--keyboard"), "Wi-Fi: " + command.getText());
            assertTrue(((Button) node("apply")).isDisabled(), "a shared setting isn't an edit");

            ((ComboBox<Integer>) node("resolution")).setValue(1280);
            ((Button) node("reset")).fire();
            assertEquals(KeyboardMode.AOA, keyboard.getValue(), "Reset is for the device only");
            select(0);
            ((ToggleButton) node("control")).fire();
            assertFalse(command.getText().contains("--keyboard"), command.getText());
            return null;
        });
    }

    @Test
    void deviceSettings_andSharedSettings_showTheirOwnSections() throws Exception {
        fx(() -> {
            Node page = node("deviceBar").getParent();
            ((Button) rows().get(1).lookupAll(".btn-icon").stream().skip(1).findFirst().orElseThrow()).fire();
            assertTrue(page.isVisible());
            assertSections(true);
            assertTrue(((Label) node("deviceLabel")).getText().contains(B.displayName()));
            press(KeyCode.ESCAPE, false, false);
            assertTrue(((Node) node("devicesPage")).isVisible());

            ((Button) node("navSettings")).fire();
            assertSections(false);
            ((Button) node("navApp")).fire();
            assertTrue(((Node) node("appCard")).isVisible());
            press(KeyCode.ESCAPE, false, false);
            assertTrue(page.isVisible(), "a page of the sidebar");
            ((Button) node("navDevices")).fire();
            ((Hyperlink) node("more")).fire();
            assertSections(true);
            ((Button) node("settingsBack")).fire();
            assertFalse(page.isVisible());
            return null;
        });
    }

    private void assertSections(boolean device) {
        for (String id : List.of("deviceBar", "navVideo", "navAudio", "navWindow", "videoCard")) {
            assertEquals(device, ((Node) node(id)).isVisible(), id);
        }
        for (String id : List.of("navInput", "navRecording", "navApp", "inputCard")) {
            assertEquals(!device, ((Node) node(id)).isVisible(), id);
        }
    }

    @Test
    void shortcuts_fireTheButtons_butNotWhileTyping() throws Exception {
        fake.nextStart(new FakeProcess(""));
        fx(() -> {
            press(KeyCode.ENTER, true, false);
            assertTrue(fake.started.isEmpty(), "no device selected");
            select(0);
            ToggleButton record = node("record");
            press(KeyCode.R, true, false);
            assertTrue(record.isSelected());
            key(KeyEvent.KEY_PRESSED, KeyCode.R, true, false);
            key(KeyEvent.KEY_PRESSED, KeyCode.R, true, false); // held down: Windows repeats it
            key(KeyEvent.KEY_RELEASED, KeyCode.R, true, false);
            assertFalse(record.isSelected(), "a held key counts once");

            ((ComboBox<Integer>) node("resolution")).setValue(1600);
            TextField search = node("search");
            search.requestFocus();
            press(KeyCode.S, true, false);
            assertEquals(0, store.load(A.serial()).options().maxSize(), "typing");
            press(KeyCode.L, true, false);
            assertEquals("Logs", ((Label) node("pageTitle")).getText(), "works while typing");
            ((Button) node("navDevices")).requestFocus();
            press(KeyCode.S, true, false);
            assertEquals(1600, store.load(A.serial()).options().maxSize());
            press(KeyCode.ENTER, true, false);
            assertEquals("Starting", status(rows().get(0)));
            return null;
        });
        await("mirroring", () -> status(rows().get(0)).equals("Mirroring"));
        fx(() -> {
            press(KeyCode.R, true, false);
            assertFalse(((ToggleButton) node("record")).isSelected(), "locked while mirroring");
            press(KeyCode.ENTER, true, false);
            assertEquals("Stopping", status(rows().get(0)));
            return null;
        });
        await("ready", () -> status(rows().get(0)).equals("Ready"));
    }

    private void press(KeyCode code, boolean ctrl, boolean shift) {
        key(KeyEvent.KEY_PRESSED, code, ctrl, shift);
        key(KeyEvent.KEY_RELEASED, code, ctrl, shift);
    }

    /** To the focused node, like a real key. */
    private void key(EventType<KeyEvent> type, KeyCode code, boolean ctrl, boolean shift) {
        Scene scene = root.getScene();
        Event.fireEvent(scene.getFocusOwner() == null ? scene : scene.getFocusOwner(),
                new KeyEvent(type, "", "", code, shift, ctrl, false, false));
    }

    @Test
    void reducedMotion_isSavedAtOnce() throws Exception {
        fx(() -> {
            ((ToggleSwitch) node("reducedMotion")).setSelected(true);
            assertTrue(Motion.reduced());
            assertTrue(new AppConfig(dir).load().reducedMotion());
            Motion.setReduced(false);
            return null;
        });
    }

    /** A phone that only reports its battery; everything else is blocked. */
    private static FakeShell shell(boolean charging, int level) {
        return new FakeShell(c -> !c.equals("dumpsys battery") ? "Permission denied\n"
                : "  USB powered: " + charging + "\n  level: " + level + "\n");
    }

    private static void doubleClick(Node target) {
        target.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, MouseButton.PRIMARY, 2, false, false,
                false, false, true, false, false, true, false, true, null));
    }

    @Test
    void monitor_followsTheMirror_andTheSetting() throws Exception {
        List<FakeShell> shells = new CopyOnWriteArrayList<>();
        fake.shells = c -> {
            assertEquals(List.of("-s", A.serial(), "shell"), c.subList(1, c.size()));
            FakeShell s = shell(true, 84);
            shells.add(s);
            return s;
        };
        fake.nextStart(new FakeProcess("INFO: 58 fps\n"));
        fx(() -> {
            select(0);
            assertTrue(((TextField) node("command")).getText().contains("--print-fps"));
            assertEquals("Start mirroring to see performance", ((Label) node("perfIdleText")).getText());
            start(rows().get(0)).fire();
            return null;
        });
        await("battery", () -> ((Label) node("perfBattery")).getText().equals("84%"));
        fx(() -> {
            assertTrue(((Node) node("perfLive")).isVisible());
            assertEquals("—", ((Label) node("perfCpu")).getText(), "blocked, never 0");
            ((Hyperlink) node("perfDetails")).fire();
            assertTrue(((Node) node("detailsCharts")).isVisible());
            assertEquals("84%", ((Label) node("powerBattery")).getText());
            assertEquals("—", ((Label) node("detailsCpu")).getText(), "blocked, never 0");
            ((Button) node("detailsBack")).fire();
            select(1);
            assertTrue(((Node) node("perfIdle")).isVisible(), "the other phone isn't mirroring");
            select(0);
            assertTrue(((Node) node("perfLive")).isVisible());
            ((ToggleSwitch) node("perfMonitor")).setSelected(false);
            assertTrue(((Label) node("perfIdleText")).getText().contains("is off"));
            assertFalse(new AppConfig(dir).load().perfMonitorEnabled());
            assertFalse(((TextField) node("command")).getText().contains("--print-fps"));
            return null;
        });
        await("shells closed", () -> shells.stream().noneMatch(FakeShell::isAlive));
        assertTrue(launcher.isRunning(A.serial()), "mirroring goes on");
        fx(() -> {
            ((ToggleSwitch) node("perfMonitor")).setSelected(true);
            return null;
        });
        await("monitoring again", () -> shells.stream().anyMatch(FakeShell::isAlive));
        fx(() -> {
            start(rows().get(0)).fire();
            return null;
        });
        await("stopped with the mirror", () -> shells.stream().noneMatch(FakeShell::isAlive));
    }

    @Test
    void suggestion_appliesOnlyItsOwnChanges() throws Exception {
        fake.shells = c -> shell(false, 15);
        fake.nextStart(new FakeProcess(""));
        fake.nextStart(new FakeProcess(""));
        fx(() -> {
            select(0);
            start(rows().get(0)).fire();
            return null;
        });
        SuggestionBox box = fx(() -> node("perfSuggestion"));
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20); // it must last 10 s first
        while (!fx(box::isVisible) && System.nanoTime() < end) {
            Thread.sleep(50);
        }
        fx(() -> {
            assertTrue(box.isVisible());
            ((CheckBox) node("fullscreen")).setSelected(true);
            box.applyButton().fire();
            var saved = store.load(A.serial());
            assertEquals(Preset.LOW_BANDWIDTH, saved.preset());
            assertEquals(1024, saved.options().maxSize());
            assertTrue(saved.options().turnScreenOff());
            assertFalse(saved.options().fullscreen(), "still waiting for Apply");
            assertTrue(((CheckBox) node("fullscreen")).isSelected());
            assertFalse(((Button) node("apply")).isDisabled());
            assertFalse(box.isVisible());
            return null;
        });
        await("restarted", () -> fake.started.size() == 2);
        assertTrue(fake.started.get(1).command().containsAll(List.of("--max-size=1024", "--turn-screen-off")));
    }

    @Test
    void details_openOnDoubleClick_andCloseWithEscOrUnplug() throws Exception {
        fx(() -> {
            Node page = node("detailsBack").getParent().getParent();
            select(0);
            assertFalse(page.isVisible(), "one click only selects");
            doubleClick(start(rows().get(0)));
            assertFalse(page.isVisible(), "a button in the row");
            doubleClick(rows().get(0));
            assertTrue(page.isVisible());
            assertEquals(A.serial(), ((Label) node("detailsSerial")).getText());
            assertTrue(((Node) node("detailsIdle")).isVisible(), "not mirroring");
            assertFalse(((Node) node("detailsCharts")).isVisible());
            press(KeyCode.ESCAPE, false, false);
            assertFalse(page.isVisible());
            assertTrue(((Node) node("devicesPage")).isVisible());

            ((Hyperlink) node("perfDetails")).fire();
            assertTrue(page.isVisible());
            main.showDevices(List.of(B));
            assertFalse(page.isVisible(), "its phone is gone");
            return null;
        });
    }

    @Test
    void setup_opensForMissingTools_andKeepsOnlyAWorkingFolder() throws Exception {
        AppConfig config = new AppConfig(dir);
        int[] checks = {0};
        fake.on("scrcpy.exe", FakeProcessRunner.ok("scrcpy 5.0.1 <https://github.com/Genymobile/scrcpy>\n"))
                .on("adb.exe", FakeProcessRunner.ok("Android Debug Bridge version 1.0.41\nVersion 37.0.1-1\n"));
        SetupController setup = fx(() -> {
            SetupController c = setupController;
            c.init(new ToolValidator(fake), config, () -> checks[0]++, url -> { }, () -> { });
            assertFalse(((Node) node("setupRoot")).isVisible());
            main.showToolStatus(ToolValidator.notFound(Os.WINDOWS));
            assertTrue(((Node) node("setupRoot")).isVisible());
            assertFalse(((Node) node("shell")).isVisible());
            assertTrue(((Button) node("setupContinue")).isDisabled());
            press(KeyCode.L, true, false);
            assertEquals("Devices", ((Label) node("pageTitle")).getText(), "no shortcuts yet");
            c.choose(java.nio.file.Files.createFile(dir.resolve("scrcpy.zip")));
            assertTrue(hint().contains("Extract"), hint());
            return c;
        });
        Path tools = java.nio.file.Files.createDirectories(dir.resolve("my tools/scrcpy"));
        fx(() -> {
            setup.choose(tools);
            return null;
        });
        await("nothing there", () -> hint().contains("There is no"));

        java.nio.file.Files.createFile(tools.resolve(Os.current().exe("scrcpy")));
        fx(() -> {
            setup.choose(tools);
            return null;
        });
        await("incomplete", () -> ((Label) node("setupFiles")).getText().startsWith("Missing: scrcpy-server"));
        assertEquals(Optional.empty(), config.scrcpyDir(), "not kept");

        for (String f : List.of("scrcpy-server", Os.current().exe("adb"), "AdbWinApi.dll", "AdbWinUsbApi.dll", "SDL3.dll",
                "libusb-1.0.dll", "avcodec-63.dll", "avformat-63.dll", "avutil-61.dll", "swresample-7.dll")) {
            java.nio.file.Files.createFile(tools.resolve(f));
        }
        fx(() -> {
            setup.choose(tools.resolve("scrcpy-server")); // a file from the folder counts as the folder
            return null;
        });
        await("complete", () -> !((Button) node("setupContinue")).isDisabled());
        assertEquals(tools, new AppConfig(dir).load().scrcpyDir().orElseThrow());
        assertEquals("Everything is ready.", fx(this::hint));
        assertEquals(1, checks[0], "the app checks again and starts watching");
    }

    private String hint() {
        return ((Label) node("setupHint")).getText();
    }

    @Test
    void adbConflict_opensOneDialog() throws Exception {
        fx(() -> {
            String message = "adb server version (41) doesn't match this client (39); killing...";
            main.onAdbError(message);
            main.onAdbError(message);
            List<Window> dialogs = errorDialogs();
            assertEquals(1, dialogs.size());
            dialogs.get(0).hide();
            return null;
        });
    }

    private static List<Window> errorDialogs() {
        return Window.getWindows().stream()
                .filter(w -> w.getScene().getRoot().getStyleClass().contains("app-dialog")).toList();
    }

    private void select(int row) {
        DeviceRow r = rows().get(row);
        r.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.SPACE, false, false, false, false));
    }
}
