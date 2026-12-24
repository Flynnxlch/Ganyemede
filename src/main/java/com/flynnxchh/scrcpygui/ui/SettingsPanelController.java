package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.controls.ToggleSwitch;
import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.scrcpy.DeviceCapabilities;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.AudioCodec;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.AudioSource;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.CameraFacing;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.RecordFormat;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.CaptureOrientation;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.GamepadMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.KeyboardMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.MouseMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.TextInputMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoCodec;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoSource;
import com.flynnxchh.scrcpygui.settings.Preset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.css.PseudoClass;
import javafx.scene.Node;
import javafx.beans.value.ObservableValue;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.SpinnerValueFactory.IntegerSpinnerValueFactory;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.StringConverter;

/**
 * Wiring for settings.fxml: controls ⇄ {@link ScrcpyOptions} (CLAUDE.md §10). Holds no device logic; MainController
 * loads a device's saved options with {@link #load} and listens to {@link #optionsProperty()}. The dashboard's stream
 * card shows some of the same controls through {@link #mirror}, and the quick actions card the Behaviour toggles
 * through {@link #mirrorBehaviour}. The page is either a device's settings or the shared ones ({@link #open}), one
 * section at a time, picked in its side list.
 */
public class SettingsPanelController {

    static final String AUTOMATIC = "Automatic";
    private static final int CUSTOM_QUALITY = -1;
    private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");

    @FXML private HBox deviceBar;
    @FXML private Button settingsBack;
    @FXML private Label deviceLabel;
    @FXML private Button navVideo;
    @FXML private Button navAudio;
    @FXML private Button navInput;
    @FXML private Button navWindow;
    @FXML private Button navRecording;
    @FXML private Button navApp;
    @FXML private StackPane sections;
    @FXML private VBox videoCard;
    @FXML private VBox audioCard;
    @FXML private VBox inputCard;
    @FXML private VBox windowCard;
    @FXML private VBox recordingCard;
    @FXML private VBox appCard;
    @FXML private TextField command;
    @FXML private Button copyCommand;
    @FXML private Button apply;
    @FXML private Label pendingHint;
    @FXML private ComboBox<Preset> preset;
    @FXML private Button refreshCaps;
    @FXML private Button reset;
    @FXML private ComboBox<Integer> resolution;
    @FXML private Label resolutionHint;
    @FXML private ComboBox<Integer> fps;
    @FXML private ComboBox<Integer> quality;
    @FXML private HBox customBitRateRow;
    @FXML private Slider bitRateSlider;
    @FXML private Label bitRateLabel;
    @FXML private ComboBox<VideoCodec> codec;
    @FXML private ComboBox<String> encoder;
    @FXML private ComboBox<VideoSource> source;
    @FXML private Label cameraHint;
    @FXML private VBox cameraBox;
    @FXML private ComboBox<Optional<CameraFacing>> cameraFacing;
    @FXML private ComboBox<String> cameraSize;
    @FXML private ComboBox<Integer> cameraFps;
    @FXML private ComboBox<Integer> display;
    @FXML private ComboBox<CaptureOrientation> orientation;
    @FXML private CheckBox orientationLock;
    @FXML private Label audioHint;
    @FXML private VBox audioSection;
    @FXML private ToggleSwitch audio;
    @FXML private VBox audioOptions;
    @FXML private ComboBox<AudioSource> audioSource;
    @FXML private ComboBox<AudioCodec> audioCodec;
    @FXML private ComboBox<Integer> audioBitRate;
    @FXML private CheckBox alwaysOnTop;
    @FXML private CheckBox fullscreen;
    @FXML private CheckBox borderless;
    @FXML private CheckBox customPosition;
    @FXML private Spinner<Integer> windowX;
    @FXML private Spinner<Integer> windowY;
    @FXML private Button placeNextToApp;
    @FXML private Spinner<Integer> windowWidth;
    @FXML private Spinner<Integer> windowHeight;
    // Behaviour: shown and clicked in the quick actions card (mirrorBehaviour), saved with the other options here.
    private final BooleanProperty control = new SimpleBooleanProperty(true);
    private final BooleanProperty stayAwake = new SimpleBooleanProperty();
    private final BooleanProperty showTouches = new SimpleBooleanProperty();
    private final BooleanProperty turnScreenOff = new SimpleBooleanProperty();
    private final BooleanProperty powerOffOnClose = new SimpleBooleanProperty();
    private List<ToggleButton> behaviourViews = List.of();
    @FXML private ComboBox<RecordFormat> recordFormat;
    @FXML private CheckBox recordWithoutWindow;
    @FXML private Button toolPaths;
    @FXML private Button saveFolders;
    @FXML private ToggleSwitch darkTheme;
    @FXML private ToggleSwitch reducedMotion;
    @FXML private ToggleSwitch perfMonitor;
    @FXML private ComboBox<KeyboardMode> keyboard;
    @FXML private Label keyboardHint;
    @FXML private ComboBox<MouseMode> mouse;
    @FXML private Label mouseHint;
    @FXML private ComboBox<GamepadMode> gamepad;
    @FXML private Label aoaHint;
    @FXML private ComboBox<TextInputMode> textInput;
    @FXML private CheckBox clipboardAutosync;
    @FXML private CheckBox legacyPaste;

    private final ReadOnlyObjectWrapper<ScrcpyOptions> options = new ReadOnlyObjectWrapper<>(ScrcpyOptions.defaults());
    /** The record file isn't a control (MainController adds it per launch), so it's carried over from here. */
    private ScrcpyOptions base = ScrcpyOptions.defaults();
    private DeviceCapabilities caps = DeviceCapabilities.EMPTY;
    private OptionalInt sdk = OptionalInt.empty();
    private boolean loading; // guard: programmatic changes must not count as user edits (no listener loops)
    private Runnable onEdited = () -> { };
    private Runnable onShared = () -> { };
    private Preset committedPreset;

    @FXML
    private void initialize() {
        preset.getItems().setAll(Preset.values());
        resolution.getItems().setAll(0, 1920, 1600, 1280, 1024, 720);
        resolution.setConverter(labels(v -> v == 0 ? "Native" : Integer.toString(v)));
        fps.getItems().setAll(0, 30, 60, 90, 120);
        fps.setConverter(labels(v -> v == 0 ? "Unlimited" : Integer.toString(v)));
        Map<Integer, String> q = new LinkedHashMap<>();
        q.put(2, "Low (2M)");
        q.put(4, "Standard (4M)");
        q.put(8, "Medium (8M)");
        q.put(16, "High (16M)");
        q.put(32, "Ultra (32M)");
        q.put(CUSTOM_QUALITY, "Custom");
        quality.getItems().setAll(q.keySet());
        quality.setConverter(labels(q::get));
        codec.getItems().setAll(VideoCodec.values());
        codec.setConverter(labels(c -> switch (c) {
            case H264 -> "H.264";
            case H265 -> "H.265";
            case AV1 -> "AV1";
        }));
        source.setConverter(labels(s -> s == VideoSource.DISPLAY ? "Display" : "Camera"));
        cameraFacing.getItems().setAll(Optional.empty(), Optional.of(CameraFacing.BACK),
                Optional.of(CameraFacing.FRONT), Optional.of(CameraFacing.EXTERNAL));
        cameraFacing.setConverter(labels(f -> f.map(c -> switch (c) {
            case BACK -> "Back camera";
            case FRONT -> "Front camera";
            case EXTERNAL -> "External camera";
        }).orElse("Default (first camera)")));
        cameraFps.getItems().setAll(0, 15, 24, 30, 60);
        cameraFps.setConverter(labels(v -> v == 0 ? "Default" : v + " fps"));
        recordFormat.getItems().setAll(RecordFormat.values());
        recordFormat.setConverter(labels(f -> f.name()));
        display.setConverter(labels(id -> caps.displays().stream().filter(d -> d.id() == id).findFirst()
                .map(Object::toString).orElse(Integer.toString(id))));
        orientation.getItems().setAll(CaptureOrientation.values());
        orientation.setConverter(labels(o -> (o.flag().startsWith("flip") ? "Flip " : "")
                + o.flag().replace("flip", "") + "°"));
        audioSource.getItems().setAll(AudioSource.values());
        audioSource.setConverter(labels(s -> switch (s) {
            case OUTPUT -> "Output";
            case PLAYBACK -> "Playback";
            case MIC -> "Mic";
        }));
        audioCodec.getItems().setAll(AudioCodec.values());
        audioCodec.setConverter(labels(c -> switch (c) {
            case OPUS -> "Opus";
            case AAC -> "AAC";
            case FLAC -> "FLAC";
            case RAW -> "Raw";
        }));
        keyboard.getItems().setAll(KeyboardMode.values());
        mouse.getItems().setAll(MouseMode.values());
        gamepad.getItems().setAll(GamepadMode.values());
        keyboard.setConverter(labels(m -> inputMode(m.name(), "keyboard")));
        mouse.setConverter(labels(m -> inputMode(m.name(), "mouse")));
        gamepad.setConverter(labels(m -> inputMode(m.name(), "gamepad")));
        textInput.getItems().setAll(TextInputMode.values());
        textInput.setConverter(labels(m -> switch (m) {
            case AUTOMATIC -> AUTOMATIC;
            case PREFER_TEXT -> "Prefer text";
            case RAW_KEY_EVENTS -> "Raw key events";
        }));
        audioBitRate.getItems().setAll(64, 128, 192, 256);
        audioBitRate.setConverter(labels(k -> k + "K"));
        spinner(windowX, -10000, 10000);
        spinner(windowY, -10000, 10000);
        spinner(windowWidth, 0, 10000);
        spinner(windowHeight, 0, 10000);

        bitRateSlider.valueProperty().addListener((o, a, b) -> bitRateLabel.setText(Math.round(b.doubleValue()) + "M"));
        preset.valueProperty().addListener((o, a, p) -> presetChosen(p));
        // These two run before the generic edit listener below, so the edit already sees consistent values.
        codec.valueProperty().addListener((o, a, b) -> quietly(() -> fillEncoders(currentEncoder())));
        cameraFacing.valueProperty().addListener((o, a, b) -> quietly(() -> fillCameraSizes(currentCameraSize())));
        quality.valueProperty().addListener((o, a, chosen) -> {
            if (chosen != null && chosen == CUSTOM_QUALITY) { // start the slider at the bitrate in use, not an old value
                quietly(() -> bitRateSlider.setValue(options.get().videoBitRateM()));
            }
        });
        List<ObservableValue<?>> edits = List.of(resolution.valueProperty(), fps.valueProperty(),
                quality.valueProperty(), bitRateSlider.valueProperty(), codec.valueProperty(),
                encoder.valueProperty(), source.valueProperty(), display.valueProperty(),
                orientation.valueProperty(), orientationLock.selectedProperty(), audio.selectedProperty(),
                audioSource.valueProperty(), audioCodec.valueProperty(), audioBitRate.valueProperty(),
                alwaysOnTop.selectedProperty(), fullscreen.selectedProperty(), borderless.selectedProperty(),
                customPosition.selectedProperty(), windowX.valueProperty(), windowY.valueProperty(),
                windowWidth.valueProperty(), windowHeight.valueProperty(), cameraFacing.valueProperty(), cameraSize.valueProperty(),
                cameraFps.valueProperty());
        edits.forEach(v -> v.addListener((o, a, b) -> userEdit()));
        List<ObservableValue<?>> sharedEdits = List.of(recordFormat.valueProperty(),
                recordWithoutWindow.selectedProperty(), keyboard.valueProperty(), mouse.valueProperty(),
                gamepad.valueProperty(), textInput.valueProperty(), clipboardAutosync.selectedProperty(),
                legacyPaste.selectedProperty());
        sharedEdits.forEach(v -> v.addListener((o, a, b) -> {
            if (!loading) {
                updateEnabled();
                options.set(read());
                onShared.run();
            }
        }));
        reset.setOnAction(e -> {
            load(ScrcpyOptions.defaults(), Preset.CUSTOM);
            onEdited.run();
        });
        placeNextToApp.setOnAction(e -> {
            Window w = placeNextToApp.getScene().getWindow();
            // shortcut: JavaFX coordinates are DPI-scaled; check scrcpy lands in the same spot at 150 % in Phase 8.
            loading = true;
            customPosition.setSelected(true);
            windowX.getValueFactory().setValue((int) Math.round(w.getX() + w.getWidth()));
            windowY.getValueFactory().setValue((int) Math.round(w.getY()));
            loading = false;
            userEdit();
        });
        Map<Button, Node> pages = Map.of(navVideo, videoCard, navAudio, audioCard, navInput, inputCard,
                navWindow, windowCard, navRecording, recordingCard, navApp, appCard);
        pages.forEach((nav, page) -> nav.setOnAction(e -> pages.forEach((n, p) -> {
            boolean shown = n == nav;
            p.setVisible(shown);
            p.setManaged(shown); // the page is as tall as the section shown, not the tallest one
            n.pseudoClassStateChanged(ACTIVE, shown);
        })));
        open(true);
        loadShared(ScrcpyOptions.defaults());
        load(ScrcpyOptions.defaults(), Preset.CUSTOM);
    }

    /** The page has two uses: one device's own settings (with Back and Apply), or the ones all devices share. */
    void open(boolean device) {
        show(deviceBar, device);
        List.of(navVideo, navAudio, navWindow).forEach(b -> show(b, device));
        List.of(navInput, navRecording, navApp).forEach(b -> show(b, !device));
        (device ? navVideo : navInput).fire();
    }

    /** The page is on one device's settings, not the shared ones. */
    boolean forDevice() {
        return deviceBar.isVisible();
    }

    void setOnBack(Runnable r) {
        settingsBack.setOnAction(e -> r.run());
    }

    /** Fires after an Input or Recording setting changed. They're saved at once, without Apply. */
    void setOnShared(Runnable r) {
        onShared = r;
    }

    /** Makes the given controls a second view of this panel's: same choices, value and disabled state, both ways. */
    void mirror(ComboBox<Preset> presetView, ComboBox<Integer> resolutionView, ComboBox<Integer> fpsView,
                ComboBox<Integer> qualityView, ToggleSwitch audioView, Button applyView) {
        mirror(presetView, preset);
        mirror(resolutionView, resolution);
        mirror(fpsView, fps);
        mirror(qualityView, quality);
        audioView.selectedProperty().bindBidirectional(audio.selectedProperty());
        audioView.disableProperty().bind(audioSection.disableProperty());
        applyView.disableProperty().bind(apply.disableProperty());
        applyView.setOnAction(e -> apply.fire());
    }

    private static <T> void mirror(ComboBox<T> view, ComboBox<T> source) {
        view.setConverter(source.getConverter());
        view.setItems(source.getItems());
        view.valueProperty().bindBidirectional(source.valueProperty());
        view.disableProperty().bind(source.disableProperty());
    }

    /** Whose settings the page shows; null = no device, so they can't be applied. */
    void setDeviceName(String name) {
        deviceLabel.setText(name == null ? "Select a device on the Devices page to apply settings"
                : "Settings for " + name);
    }

    /** The Behaviour toggles, in the order control, stay awake, show touches, screen off, power off on close. */
    void mirrorBehaviour(List<ToggleButton> views) {
        List<BooleanProperty> values = List.of(control, stayAwake, showTouches, turnScreenOff, powerOffOnClose);
        for (int i = 0; i < values.size(); i++) {
            views.get(i).selectedProperty().bindBidirectional(values.get(i));
        }
        behaviourViews = views;
    }

    /** Fires when a Behaviour toggle is clicked. They apply at once, so they aren't edits waiting for Apply. */
    void setOnBehaviour(Runnable r) {
        for (ToggleButton b : behaviourViews) {
            b.setOnAction(e -> {
                options.set(read());
                r.run();
            });
        }
    }

    /** The App card: not per device, applied at once. */
    void setAppActions(Runnable onToolPaths, Runnable onSaveFolders, Consumer<Boolean> onDarkTheme,
                       Consumer<Boolean> onReducedMotion, Consumer<Boolean> onPerfMonitor) {
        toolPaths.setOnAction(e -> onToolPaths.run());
        saveFolders.setOnAction(e -> onSaveFolders.run());
        darkTheme.selectedProperty().addListener((o, a, on) -> onDarkTheme.accept(on));

        reducedMotion.selectedProperty().addListener((o, a, on) -> onReducedMotion.accept(on));
        perfMonitor.selectedProperty().addListener((o, a, on) -> onPerfMonitor.accept(on));
    }

    void setOnCopyCommand(Runnable r) {
        copyCommand.setOnAction(e -> r.run());
    }

    /** @param preview the full scrcpy command, or empty when there is none */
    void showCommand(String preview) {
        // Without the folder, so the flags fit; Copy takes the full command.
        String shown = withoutFolder(preview);
        if (!command.getText().equals(shown)) {
            command.setText(shown);
        }
        copyCommand.setDisable(preview.isEmpty());
    }

    static String withoutFolder(String preview) {
        return preview.replaceFirst("^(?:\"[^\"]*[\\\\/]([^\"]+)\"|\\S*[\\\\/](\\S+))", "$1$2");
    }

    void showAppSettings(boolean dark, boolean reduced, boolean monitor) {
        darkTheme.setSelected(dark);
        reducedMotion.setSelected(reduced);
        perfMonitor.setSelected(monitor);
    }

    void setOnApply(Runnable r) {
        apply.setOnAction(e -> r.run());
    }

    void fireApply() {
        apply.fire();
    }

    /** @param pending there are edits not applied yet (shows the hint); {@code canApply} also needs a device */
    void setApplyState(boolean pending, boolean canApply) {
        apply.setDisable(!(pending && canApply));
        pendingHint.setVisible(pending);
        pendingHint.setManaged(pending);
    }

    /** Fires after every user change (not after {@link #load}); MainController saves there. */
    void setOnEdited(Runnable r) {
        onEdited = r;
    }

    void setOnRefreshCapabilities(Runnable r) {
        refreshCaps.setOnAction(e -> r.run());
    }

    void setRefreshCapabilitiesEnabled(boolean enabled) {
        refreshCaps.setDisable(!enabled);
    }

    /** The options as the user set them (before Android-version gating). */
    ReadOnlyObjectProperty<ScrcpyOptions> optionsProperty() {
        return options.getReadOnlyProperty();
    }

    Preset preset() {
        return preset.getValue();
    }

    /** Shows the Input and Recording settings of {@code o} without counting it as an edit. */
    void loadShared(ScrcpyOptions o) {
        quietly(() -> {
            recordFormat.setValue(o.recordFormat());
            recordWithoutWindow.setSelected(o.recordWithoutWindow());
            keyboard.setValue(o.keyboard());
            mouse.setValue(o.mouse());
            gamepad.setValue(o.gamepad());
            textInput.setValue(o.textInput());
            clipboardAutosync.setSelected(o.clipboardAutosync());
            legacyPaste.setSelected(o.legacyPaste());
        });
        updateEnabled();
        options.set(read());
    }

    /** Shows a device's settings {@code o} without counting it as an edit. Input and Recording stay as they are. */
    void load(ScrcpyOptions o, Preset p) {
        loading = true;
        try {
            base = o;
            preset.setValue(p);
            select(resolution, o.maxSize());
            select(fps, o.maxFps());
            boolean known = quality.getItems().contains(o.videoBitRateM());
            quality.setValue(known ? o.videoBitRateM() : CUSTOM_QUALITY);
            bitRateSlider.setValue(o.videoBitRateM());
            codec.setValue(o.videoCodec());
            fillEncoders(o.videoEncoder().orElse(AUTOMATIC));
            fillSources(o.videoSource());
            fillDisplays(o.displayId());
            cameraFacing.setValue(o.cameraFacing());
            fillCameraSizes(o.cameraSize().orElse(AUTOMATIC));
            select(cameraFps, o.cameraFps());
            orientation.setValue(o.orientation());
            orientationLock.setSelected(o.orientationLock());
            audio.setSelected(o.audioEnabled());
            audioSource.setValue(o.audioSource());
            audioCodec.setValue(o.audioCodec());
            select(audioBitRate, o.audioBitRateK());
            alwaysOnTop.setSelected(o.alwaysOnTop());
            fullscreen.setSelected(o.fullscreen());
            borderless.setSelected(o.borderless());
            customPosition.setSelected(o.windowX().isPresent() || o.windowY().isPresent());
            windowX.getValueFactory().setValue(o.windowX().orElse(0));
            windowY.getValueFactory().setValue(o.windowY().orElse(0));
            windowWidth.getValueFactory().setValue(o.windowWidth());
            windowHeight.getValueFactory().setValue(o.windowHeight());
            control.set(o.control());
            stayAwake.set(o.stayAwake());
            showTouches.set(o.showTouches());
            turnScreenOff.set(o.turnScreenOff());
            powerOffOnClose.set(o.powerOffOnClose());
        } finally {
            loading = false;
        }
        options.set(read());
        committedPreset = p;
        updateEnabled();
    }

    /**
     * Device lists and Android version of the selected device. Doesn't count as an edit, so the saved file only
     * changes when the user does something. Skipped when nothing changed, so an open dropdown isn't disturbed.
     */
    void setCapabilities(DeviceCapabilities c, Device d) {
        if (c.equals(caps) && d.sdkInt().equals(sdk)) {
            return;
        }
        caps = c;
        sdk = d.sdkInt();
        loading = true;
        try {
            fillEncoders(currentEncoder());
            fillSources(source.getValue());
            fillDisplays(display.getValue() == null ? 0 : display.getValue());
            fillCameraSizes(currentCameraSize());
        } finally {
            loading = false;
        }
        options.set(read());
        updateEnabled();
    }

    private void presetChosen(Preset p) {
        if (loading || p == null) {
            return;
        }
        if (p != Preset.CUSTOM) {
            loading = true;
            try {
                select(resolution, p.maxSize());
                select(fps, p.maxFps());
                quality.setValue(p.videoBitRateM());
                bitRateSlider.setValue(p.videoBitRateM());
            } finally {
                loading = false;
            }
        }
        commit();
    }

    /** §10: editing any control turns the preset into Custom. */
    private void userEdit() {
        if (loading) {
            return;
        }
        if (preset.getValue() != Preset.CUSTOM) {
            loading = true;
            preset.setValue(Preset.CUSTOM);
            loading = false;
        }
        commit();
    }

    private void commit() {
        ScrcpyOptions now = read();
        updateEnabled();
        if (now.equals(options.get()) && preset.getValue() == committedPreset) {
            return; // e.g. a slider drag within the same whole megabit: nothing to save
        }
        committedPreset = preset.getValue();
        options.set(now);
        onEdited.run();
    }

    /** The controls as options; camera and record fields come from {@link #base}. */
    private ScrcpyOptions read() {
        int bitRate = quality.getValue() == null || quality.getValue() == CUSTOM_QUALITY
                ? (int) Math.round(bitRateSlider.getValue()) : quality.getValue();
        String enc = currentEncoder();
        boolean pos = customPosition.isSelected();
        String camSize = currentCameraSize();
        return base.toBuilder()
                .maxSize(orZero(resolution.getValue()))
                .maxFps(orZero(fps.getValue()))
                .videoBitRateM(bitRate)
                .videoCodec(Objects.requireNonNullElse(codec.getValue(), VideoCodec.H264))
                .videoEncoder(AUTOMATIC.equals(enc) ? null : enc)
                .videoSource(Objects.requireNonNullElse(source.getValue(), VideoSource.DISPLAY))
                .displayId(orZero(display.getValue()))
                .orientation(Objects.requireNonNullElse(orientation.getValue(), CaptureOrientation.DEG_0),
                        orientationLock.isSelected())
                .audioEnabled(audio.isSelected())
                .audioSource(Objects.requireNonNullElse(audioSource.getValue(), AudioSource.OUTPUT))
                .audioCodec(Objects.requireNonNullElse(audioCodec.getValue(), AudioCodec.OPUS))
                .audioBitRateK(Objects.requireNonNullElse(audioBitRate.getValue(),
                        ScrcpyOptions.DEFAULT_AUDIO_BIT_RATE_K))
                .alwaysOnTop(alwaysOnTop.isSelected())
                .fullscreen(fullscreen.isSelected())
                .borderless(borderless.isSelected())
                .windowPosition(pos ? OptionalInt.of(windowX.getValue()) : OptionalInt.empty(),
                        pos ? OptionalInt.of(windowY.getValue()) : OptionalInt.empty())
                .windowSize(windowWidth.getValue(), windowHeight.getValue())
                .control(control.get())
                .stayAwake(stayAwake.get())
                .showTouches(showTouches.get())
                .turnScreenOff(turnScreenOff.get())
                .powerOffOnClose(powerOffOnClose.get())
                .cameraFacing(Objects.requireNonNullElse(cameraFacing.getValue(), Optional.<CameraFacing>empty())
                        .orElse(null))
                .cameraSize(AUTOMATIC.equals(camSize) ? null : camSize)
                .cameraFps(orZero(cameraFps.getValue()))
                .record(base.recordFile().orElse(null),
                        Objects.requireNonNullElse(recordFormat.getValue(), RecordFormat.MP4),
                        recordWithoutWindow.isSelected())
                .keyboard(Objects.requireNonNullElse(keyboard.getValue(), KeyboardMode.AUTOMATIC))
                .mouse(Objects.requireNonNullElse(mouse.getValue(), MouseMode.AUTOMATIC))
                .gamepad(Objects.requireNonNullElse(gamepad.getValue(), GamepadMode.AUTOMATIC))
                .textInput(Objects.requireNonNullElse(textInput.getValue(), TextInputMode.AUTOMATIC))
                .clipboardAutosync(clipboardAutosync.isSelected())
                .legacyPaste(legacyPaste.isSelected())
                .build();
    }

    private void updateEnabled() {
        boolean customQuality = quality.getValue() != null && quality.getValue() == CUSTOM_QUALITY;
        customBitRateRow.setVisible(customQuality);
        customBitRateRow.setManaged(customQuality);
        boolean camera = source.getValue() == VideoSource.CAMERA;
        display.setDisable(camera);
        cameraBox.setVisible(camera);
        cameraBox.setManaged(camera);
        // §10: an explicit camera size and --max-size both pick the size; the builder keeps the camera size.
        boolean sizeWins = camera && !AUTOMATIC.equals(currentCameraSize());
        resolution.setDisable(sizeWins);
        resolutionHint.setVisible(sizeWins);
        resolutionHint.setManaged(sizeWins);
        show(keyboardHint, keyboard.getValue() == KeyboardMode.UHID || keyboard.getValue() == KeyboardMode.AOA);
        show(mouseHint, mouse.getValue() == MouseMode.UHID || mouse.getValue() == MouseMode.AOA);
        show(aoaHint, keyboard.getValue() == KeyboardMode.AOA || mouse.getValue() == MouseMode.AOA
                || gamepad.getValue() == GamepadMode.AOA);
        boolean audioOk = DeviceCapabilities.audioAllowed(sdk);
        // Tooltips don't show on disabled controls in JavaFX, so the reason is a visible hint instead.
        audioHint.setVisible(!audioOk);
        audioHint.setManaged(!audioOk);
        audioSection.setDisable(!audioOk);
        audioOptions.setDisable(!audio.isSelected());
        boolean cameraOk = DeviceCapabilities.cameraAllowed(sdk);
        cameraHint.setVisible(!cameraOk);
        cameraHint.setManaged(!cameraOk);
        boolean pos = customPosition.isSelected();
        windowX.setDisable(!pos);
        windowY.setDisable(!pos);
    }

    /** Automatic + the device's encoders for the chosen codec. Keeps {@code wanted} if still valid. */
    private void fillEncoders(String wanted) {
        List<String> items = new ArrayList<>();
        items.add(AUTOMATIC);
        VideoCodec c = Objects.requireNonNullElse(codec.getValue(), VideoCodec.H264);
        if (caps.encoders().isEmpty()) {
            // Device not queried (yet): keep the saved choice rather than silently dropping it.
            if (!AUTOMATIC.equals(wanted)) {
                items.add(wanted);
            }
        } else {
            items.addAll(caps.encoderNames(c));
        }
        encoder.getItems().setAll(items);
        encoder.setValue(items.contains(wanted) ? wanted : AUTOMATIC);
    }

    /**
     * Automatic + the sizes of the cameras with the chosen facing. Keeps {@code wanted} while the device hasn't
     * been queried, like the encoder list, so a saved size isn't dropped.
     */
    private void fillCameraSizes(String wanted) {
        List<String> items = new ArrayList<>();
        items.add(AUTOMATIC);
        List<String> sizes = caps.cameraSizes(Objects.requireNonNullElse(cameraFacing.getValue(), Optional.empty()));
        if (caps.cameras().isEmpty()) {
            if (!AUTOMATIC.equals(wanted)) {
                items.add(wanted);
            }
        } else {
            items.addAll(sizes);
        }
        cameraSize.getItems().setAll(items);
        cameraSize.setValue(items.contains(wanted) ? wanted : AUTOMATIC);
    }

    private String currentCameraSize() {
        return Objects.requireNonNullElse(cameraSize.getValue(), AUTOMATIC);
    }

    /** Camera only when the device's Android version allows it; otherwise back to Display. */
    private void fillSources(VideoSource wanted) {
        boolean cameraOk = DeviceCapabilities.cameraAllowed(sdk);
        source.getItems().setAll(cameraOk ? List.of(VideoSource.DISPLAY, VideoSource.CAMERA)
                : List.of(VideoSource.DISPLAY));
        source.setValue(cameraOk && wanted != null ? wanted : VideoSource.DISPLAY);
    }

    /** Display 0 + the device's displays, plus the saved id so it isn't lost before the device answers. */
    private void fillDisplays(int wanted) {
        List<Integer> ids = new ArrayList<>(List.of(0));
        caps.displays().forEach(d -> {
            if (!ids.contains(d.id())) {
                ids.add(d.id());
            }
        });
        if (!ids.contains(wanted) && caps.displays().isEmpty()) {
            ids.add(wanted);
        }
        display.getItems().setAll(ids);
        display.setValue(ids.contains(wanted) ? wanted : 0);
    }

    private static String inputMode(String mode, String device) {
        return switch (mode) {
            case "SDK" -> "Android API";
            case "UHID" -> "Physical " + device + " (UHID)";
            case "AOA" -> "USB " + device + " (AOA)";
            case "DISABLED" -> "Disabled";
            default -> AUTOMATIC;
        };
    }

    private static void show(Node n, boolean visible) {
        n.setVisible(visible);
        n.setManaged(visible);
    }

    /** Runs {@code r} with the guard on, unless a load is already in progress (then it isn't needed). */
    private void quietly(Runnable r) {
        if (loading) {
            return;
        }
        loading = true;
        try {
            r.run();
        } finally {
            loading = false;
        }
    }

    private String currentEncoder() {
        return Objects.requireNonNullElse(encoder.getValue(), AUTOMATIC);
    }

    private static void select(ComboBox<Integer> box, int v) {
        if (!box.getItems().contains(v)) {
            box.getItems().add(v); // a value from an older or hand-edited file still shows
        }
        box.setValue(v);
    }

    private static int orZero(Integer v) {
        return v == null ? 0 : v;
    }

    private static void spinner(Spinner<Integer> s, int min, int max) {
        s.setValueFactory(new IntegerSpinnerValueFactory(min, max, 0));
        // An editable Spinner only commits typed text on Enter; also commit when focus leaves.
        s.focusedProperty().addListener((o, was, now) -> {
            if (!now) {
                try {
                    s.getValueFactory().setValue(Integer.parseInt(s.getEditor().getText().strip()));
                } catch (NumberFormatException e) {
                    s.getEditor().setText(String.valueOf(s.getValue()));
                }
            }
        });
    }

    private static <T> StringConverter<T> labels(Function<T, String> f) {
        return new StringConverter<>() {
            @Override
            public String toString(T v) {
                return v == null ? "" : f.apply(v);
            }

            @Override
            public T fromString(String s) {
                return null; // the combos aren't editable
            }
        };
    }
}
