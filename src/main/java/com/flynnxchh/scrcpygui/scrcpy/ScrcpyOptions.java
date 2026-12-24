package com.flynnxchh.scrcpygui.scrcpy;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Every setting the GUI can pass to scrcpy (CLAUDE.md §10). {@code 0} means "not set" for the size, fps, display and
 * window-size fields. {@code printFps} is the app's own (performance monitor), never saved per device.
 * Change it with {@link #toBuilder()}; {@link ScrcpyCommandBuilder} turns it into flags.
 */
public record ScrcpyOptions(
        int maxSize, int maxFps, int videoBitRateM, VideoCodec videoCodec, Optional<String> videoEncoder,
        VideoSource videoSource, int displayId, CaptureOrientation orientation, boolean orientationLock,
        boolean audioEnabled, AudioSource audioSource, AudioCodec audioCodec, int audioBitRateK,
        boolean control, boolean stayAwake, boolean showTouches, boolean turnScreenOff, boolean powerOffOnClose,
        boolean alwaysOnTop, boolean fullscreen, boolean borderless,
        OptionalInt windowX, OptionalInt windowY, int windowWidth, int windowHeight,
        Optional<CameraFacing> cameraFacing, Optional<String> cameraSize, int cameraFps,
        Optional<Path> recordFile, RecordFormat recordFormat, boolean recordWithoutWindow,
        KeyboardMode keyboard, MouseMode mouse, GamepadMode gamepad, TextInputMode textInput,
        boolean clipboardAutosync, boolean legacyPaste, boolean printFps) {

    /** scrcpy 5.0.1 defaults (from its --help). */
    public static final int DEFAULT_VIDEO_BIT_RATE_M = 8;
    public static final int DEFAULT_AUDIO_BIT_RATE_K = 128;

    public enum VideoCodec { H264, H265, AV1;
        public String flag() { return name().toLowerCase(Locale.ROOT); } }

    public enum VideoSource { DISPLAY, CAMERA;
        public String flag() { return name().toLowerCase(Locale.ROOT); } }

    public enum AudioSource { OUTPUT, PLAYBACK, MIC;
        public String flag() { return name().toLowerCase(Locale.ROOT); } }

    public enum AudioCodec { OPUS, AAC, FLAC, RAW;
        public String flag() { return name().toLowerCase(Locale.ROOT); } }

    public enum CameraFacing { FRONT, BACK, EXTERNAL;
        public String flag() { return name().toLowerCase(Locale.ROOT); } }

    public enum RecordFormat { MP4, MKV;
        public String flag() { return name().toLowerCase(Locale.ROOT); } }

    /** AUTOMATIC sends no flag: the help names no default for the input modes. */
    public enum KeyboardMode { AUTOMATIC, SDK, UHID, AOA, DISABLED;
        public String flag() { return name().toLowerCase(Locale.ROOT); } }

    public enum MouseMode { AUTOMATIC, SDK, UHID, AOA, DISABLED;
        public String flag() { return name().toLowerCase(Locale.ROOT); } }

    /** No SDK mode: scrcpy only simulates physical gamepads. */
    public enum GamepadMode { AUTOMATIC, UHID, AOA, DISABLED;
        public String flag() { return name().toLowerCase(Locale.ROOT); } }

    /** One choice because scrcpy rejects both flags together. */
    public enum TextInputMode { AUTOMATIC, PREFER_TEXT, RAW_KEY_EVENTS }

    public enum CaptureOrientation {
        DEG_0("0"), DEG_90("90"), DEG_180("180"), DEG_270("270"),
        FLIP_0("flip0"), FLIP_90("flip90"), FLIP_180("flip180"), FLIP_270("flip270");

        private final String flag;

        CaptureOrientation(String flag) {
            this.flag = flag;
        }

        public String flag() {
            return flag;
        }
    }

    /** Everything at scrcpy's default, so the command carries only serial and window title. */
    public static ScrcpyOptions defaults() {
        return new Builder().build();
    }

    /** These options with the Behaviour settings of {@code o}, which apply on click while other edits wait. */
    public ScrcpyOptions withBehaviourOf(ScrcpyOptions o) {
        return toBuilder().control(o.control).stayAwake(o.stayAwake).showTouches(o.showTouches)
                .turnScreenOff(o.turnScreenOff).powerOffOnClose(o.powerOffOnClose).build();
    }

    /** These options with the settings of {@code o} that all devices share: Input and Recording. */
    public ScrcpyOptions withSharedOf(ScrcpyOptions o) {
        return toBuilder().record(recordFile.orElse(null), o.recordFormat, o.recordWithoutWindow)
                .keyboard(o.keyboard).mouse(o.mouse).gamepad(o.gamepad).textInput(o.textInput)
                .clipboardAutosync(o.clipboardAutosync).legacyPaste(o.legacyPaste).build();
    }

    public Builder toBuilder() {
        return new Builder(this);
    }

    /** Mutable copy for changing a few fields; each setter returns the builder so calls can be chained. */
    public static final class Builder {
        private int maxSize;
        private int maxFps;
        private int videoBitRateM = DEFAULT_VIDEO_BIT_RATE_M;
        private VideoCodec videoCodec = VideoCodec.H264;
        private Optional<String> videoEncoder = Optional.empty();
        private VideoSource videoSource = VideoSource.DISPLAY;
        private int displayId;
        private CaptureOrientation orientation = CaptureOrientation.DEG_0;
        private boolean orientationLock;
        private boolean audioEnabled = true;
        private AudioSource audioSource = AudioSource.OUTPUT;
        private AudioCodec audioCodec = AudioCodec.OPUS;
        private int audioBitRateK = DEFAULT_AUDIO_BIT_RATE_K;
        private boolean control = true;
        private boolean stayAwake;
        private boolean showTouches;
        private boolean turnScreenOff;
        private boolean powerOffOnClose;
        private boolean alwaysOnTop;
        private boolean fullscreen;
        private boolean borderless;
        private OptionalInt windowX = OptionalInt.empty();
        private OptionalInt windowY = OptionalInt.empty();
        private int windowWidth;
        private int windowHeight;
        private Optional<CameraFacing> cameraFacing = Optional.empty();
        private Optional<String> cameraSize = Optional.empty();
        private int cameraFps;
        private Optional<Path> recordFile = Optional.empty();
        // MKV stays playable if scrcpy is killed mid-recording (e.g. --no-window has no window to close politely).
        private RecordFormat recordFormat = RecordFormat.MKV;
        private boolean recordWithoutWindow;
        private KeyboardMode keyboard = KeyboardMode.AUTOMATIC;
        private MouseMode mouse = MouseMode.AUTOMATIC;
        private GamepadMode gamepad = GamepadMode.AUTOMATIC;
        private TextInputMode textInput = TextInputMode.AUTOMATIC;
        private boolean clipboardAutosync = true;
        private boolean legacyPaste;
        private boolean printFps;

        public Builder() {
        }

        private Builder(ScrcpyOptions o) {
            maxSize = o.maxSize; maxFps = o.maxFps; videoBitRateM = o.videoBitRateM; videoCodec = o.videoCodec;
            videoEncoder = o.videoEncoder; videoSource = o.videoSource; displayId = o.displayId;
            orientation = o.orientation; orientationLock = o.orientationLock;
            audioEnabled = o.audioEnabled; audioSource = o.audioSource; audioCodec = o.audioCodec;
            audioBitRateK = o.audioBitRateK;
            control = o.control; stayAwake = o.stayAwake; showTouches = o.showTouches;
            turnScreenOff = o.turnScreenOff; powerOffOnClose = o.powerOffOnClose;
            alwaysOnTop = o.alwaysOnTop; fullscreen = o.fullscreen; borderless = o.borderless;
            windowX = o.windowX; windowY = o.windowY; windowWidth = o.windowWidth; windowHeight = o.windowHeight;
            cameraFacing = o.cameraFacing; cameraSize = o.cameraSize; cameraFps = o.cameraFps;
            recordFile = o.recordFile; recordFormat = o.recordFormat; recordWithoutWindow = o.recordWithoutWindow;
            keyboard = o.keyboard; mouse = o.mouse; gamepad = o.gamepad; textInput = o.textInput;
            clipboardAutosync = o.clipboardAutosync; legacyPaste = o.legacyPaste; printFps = o.printFps;
        }

        public Builder maxSize(int v) { maxSize = v; return this; }
        public Builder maxFps(int v) { maxFps = v; return this; }
        public Builder videoBitRateM(int v) { videoBitRateM = v; return this; }
        public Builder videoCodec(VideoCodec v) { videoCodec = v; return this; }
        public Builder videoEncoder(String v) { videoEncoder = blankToEmpty(v); return this; }
        public Builder videoSource(VideoSource v) { videoSource = v; return this; }
        public Builder displayId(int v) { displayId = v; return this; }
        public Builder orientation(CaptureOrientation v, boolean lock) {
            orientation = v; orientationLock = lock; return this; }
        public Builder audioEnabled(boolean v) { audioEnabled = v; return this; }
        public Builder audioSource(AudioSource v) { audioSource = v; return this; }
        public Builder audioCodec(AudioCodec v) { audioCodec = v; return this; }
        public Builder audioBitRateK(int v) { audioBitRateK = v; return this; }
        public Builder control(boolean v) { control = v; return this; }
        public Builder stayAwake(boolean v) { stayAwake = v; return this; }
        public Builder showTouches(boolean v) { showTouches = v; return this; }
        public Builder turnScreenOff(boolean v) { turnScreenOff = v; return this; }
        public Builder powerOffOnClose(boolean v) { powerOffOnClose = v; return this; }
        public Builder alwaysOnTop(boolean v) { alwaysOnTop = v; return this; }
        public Builder fullscreen(boolean v) { fullscreen = v; return this; }
        public Builder borderless(boolean v) { borderless = v; return this; }
        public Builder windowPosition(OptionalInt x, OptionalInt y) { windowX = x; windowY = y; return this; }
        public Builder windowSize(int width, int height) { windowWidth = width; windowHeight = height; return this; }
        public Builder cameraFacing(CameraFacing v) { cameraFacing = Optional.ofNullable(v); return this; }
        public Builder cameraSize(String v) { cameraSize = blankToEmpty(v); return this; }
        public Builder cameraFps(int v) { cameraFps = v; return this; }
        public Builder record(Path file, RecordFormat format, boolean withoutWindow) {
            recordFile = Optional.ofNullable(file); recordFormat = format; recordWithoutWindow = withoutWindow;
            return this; }

        public Builder keyboard(KeyboardMode v) { keyboard = v; return this; }
        public Builder mouse(MouseMode v) { mouse = v; return this; }
        public Builder gamepad(GamepadMode v) { gamepad = v; return this; }
        public Builder textInput(TextInputMode v) { textInput = v; return this; }
        public Builder clipboardAutosync(boolean v) { clipboardAutosync = v; return this; }
        public Builder legacyPaste(boolean v) { legacyPaste = v; return this; }
        public Builder printFps(boolean v) { printFps = v; return this; }

        public ScrcpyOptions build() {
            return new ScrcpyOptions(maxSize, maxFps, videoBitRateM, videoCodec, videoEncoder, videoSource,
                    displayId, orientation, orientationLock, audioEnabled, audioSource, audioCodec, audioBitRateK,
                    control, stayAwake, showTouches, turnScreenOff, powerOffOnClose, alwaysOnTop, fullscreen,
                    borderless, windowX, windowY, windowWidth, windowHeight, cameraFacing, cameraSize, cameraFps,
                    recordFile, recordFormat, recordWithoutWindow, keyboard, mouse, gamepad, textInput,
                    clipboardAutosync, legacyPaste, printFps);
        }

        private static Optional<String> blankToEmpty(String v) {
            return v == null || v.isBlank() ? Optional.empty() : Optional.of(v.strip());
        }
    }
}
